package com.btproto.app;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import com.btproto.android.ClassicBluetoothManager;
import com.btproto.android.HidBluetoothManager;
import com.btproto.core.BluetoothTransport;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * LeiStick: arayüz (assets/index.html) bir WebView içinde çalışır.
 * Bluetooth iki modda kullanılır ve JavaScript'e "AndroidBT" köprüsüyle açılır:
 *   - "serial": ClassicBluetoothManager (RFCOMM/SPP; Arduino, ESP32, HC-05...)
 *   - "hid":    HidBluetoothManager (telefon; klavye, fare ve medya kumandası olur)
 *
 * Güvenlik: Uygulama INTERNET izni istemez ve WebView ağ yüklemeleri kapalıdır.
 *
 * Köprü → JS olayları: window.LeiNative.onEvent({t: 'state' | 'caps' | 'hidReady' |
 * 'connected' | 'disconnected' | 'rx' | 'error' | 'devices' | 'perm' | 'toast', ...})
 */
public class MainActivity extends Activity {

    private static final String TAG = "LeiStick";
    private static final String ENTRY_URL = "file:///android_asset/index.html";
    private static final String BRIDGE_NAME = "AndroidBT";
    private static final int BG_COLOR = 0xFF0B1120;

    private static final String MODE_SERIAL = "serial";
    private static final String MODE_HID = "hid";

    private static final int REQ_BT_PERMISSIONS = 1001;
    private static final int REQ_ENABLE_BT = 1002;
    private static final int REQ_SAVE_FILE = 1003;

    private ClassicBluetoothManager serialManager;
    private HidBluetoothManager hidManager; // yalnızca Android 9+ (yoksa null)
    private volatile String mode = MODE_SERIAL;

    private WebView webView;
    private Vibrator vibrator;
    private String pendingSaveContent;

    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setBackgroundDrawable(new ColorDrawable(BG_COLOR));
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        serialManager = new ClassicBluetoothManager(this);
        serialManager.setListener(new TransportListener(MODE_SERIAL));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            hidManager = new HidBluetoothManager(this);
            hidManager.setListener(new TransportListener(MODE_HID));
            hidManager.setRegistrationListener(registered -> {
                if (MODE_HID.equals(mode)) {
                    emit(obj("t", "hidReady", "ready", registered));
                }
            });
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG_COLOR);
        applyInsets(root);

        webView = new WebView(this);
        webView.setBackgroundColor(BG_COLOR);
        configureWebView();
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        webView.loadUrl(ENTRY_URL);
    }

    @SuppressWarnings({"deprecation", "SetJavaScriptEnabled"})
    private void configureWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);       // localStorage: kontroller ve şablonlar burada saklanır
        s.setAllowFileAccess(false);        // android_asset yine de okunur
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setBlockNetworkLoads(true);       // arayüz tamamen çevrimdışı çalışır
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(true);

        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setLongClickable(false);
        webView.setOnLongClickListener(v -> true);
        webView.setHapticFeedbackEnabled(false);
        webView.setKeepScreenOn(true);      // kumanda kullanılırken ekran kapanmasın

        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true); // chrome://inspect
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true; // sayfanın dışına çıkışı engelle
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.d(TAG, m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });

        webView.addJavascriptInterface(new LeiBridge(), BRIDGE_NAME);
    }

    /** targetSdk 35+: kenardan kenara çizim; sistem çubukları ve klavye payı eklenir. */
    @SuppressWarnings("deprecation")
    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft();
                t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight();
                b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, b);
            return insets;
        });
    }

    // ------------------------------------------------------------------
    // Aktif taşıma (moda göre)
    // ------------------------------------------------------------------

    private BluetoothTransport activeTransport() {
        HidBluetoothManager h = hidManager;
        return (MODE_HID.equals(mode) && h != null) ? h : serialManager;
    }

    /** Yalnızca aktif moddaki yöneticinin olaylarını arayüze iletir. */
    private final class TransportListener implements BluetoothTransport.Listener {
        private final String tag;

        TransportListener(String tag) {
            this.tag = tag;
        }

        private boolean isActiveTag() {
            return tag.equals(mode);
        }

        @Override
        public void onStateChanged(BluetoothTransport.State newState) {
            if (isActiveTag()) emitState(); // gerçek durum UI thread'inde okunur (sıra dışı olaylara karşı)
        }

        @Override
        public void onConnected(String deviceName, String address) {
            if (isActiveTag()) emit(obj("t", "connected", "name", deviceName, "address", address));
        }

        @Override
        public void onDisconnected(BluetoothTransport.DisconnectReason reason, String message) {
            if (isActiveTag()) {
                emit(obj("t", "disconnected", "reason", reason.name(), "message", message == null ? "" : message));
            }
        }

        @Override
        public void onDataReceived(byte[] data) {
            if (isActiveTag()) emit(obj("t", "rx", "b64", Base64.encodeToString(data, Base64.NO_WRAP)));
        }

        @Override
        public void onError(BluetoothTransport.ErrorCode code, String message) {
            if (!isActiveTag()) return;
            emit(obj("t", "error", "code", code.name(), "message", message == null ? "" : message));
            if (code == BluetoothTransport.ErrorCode.BLUETOOTH_DISABLED) {
                runOnUiThread(MainActivity.this::promptEnableBluetooth);
            }
        }
    }

    // ------------------------------------------------------------------
    // JavaScript köprüsü (JS → Android). Bu metotlar WebView'in kendi
    // thread'inde çalışır, ana thread'de değil.
    // ------------------------------------------------------------------

    public final class LeiBridge {

        /** Sayfa açılışında çağrılır: yetenekleri, durumu ve cihaz listesini gönderir. */
        @JavascriptInterface
        public void syncState() {
            emit(obj("t", "caps", "hid", hidManager != null));
            emitState();
            emitHidReady();
            if (hasBtPermissions()) {
                emitDevices();
            } else {
                emit(obj("t", "perm", "granted", false));
            }
        }

        /**
         * "serial" veya "hid". Bağlıyken mod değiştirilemez (false döner).
         * HID moduna geçince servis kaydedilir (bilgisayar eşleştirme sırasında görebilsin).
         */
        @JavascriptInterface
        public boolean setMode(String newMode) {
            final String target = MODE_HID.equals(newMode) ? MODE_HID : MODE_SERIAL;

            if (!target.equals(mode)) {
                if (activeTransport().getState() != BluetoothTransport.State.DISCONNECTED) {
                    return false;
                }
                if (MODE_HID.equals(target) && hidManager == null) {
                    emit(obj("t", "error", "code", "ADAPTER_UNAVAILABLE",
                            "message", "Bluetooth HID için Android 9 veya üzeri gerekir."));
                    return false;
                }
                mode = target;
                if (MODE_SERIAL.equals(target) && hidManager != null) {
                    hidManager.suspend();
                }
            }

            if (MODE_HID.equals(mode)) {
                prepareHid();
            }
            emitState();
            emitHidReady();
            return true;
        }

        @JavascriptInterface
        public void requestDevices() {
            if (hasBtPermissions()) {
                emitDevices();
            } else {
                emit(obj("t", "perm", "granted", false));
                runOnUiThread(MainActivity.this::requestBtPermissions);
            }
        }

        @JavascriptInterface
        public void connect(String address) {
            if (!hasBtPermissions()) {
                emit(obj("t", "perm", "granted", false));
                runOnUiThread(MainActivity.this::requestBtPermissions);
                return;
            }
            activeTransport().connect(address);
        }

        @JavascriptInterface
        public void disconnect() {
            activeTransport().disconnect();
        }

        @JavascriptInterface
        public boolean send(String text) {
            if (text == null) return false;
            return activeTransport().send(text.getBytes(StandardCharsets.UTF_8));
        }

        @JavascriptInterface
        public String getState() {
            return activeTransport().getState().name();
        }

        /** HID eşleştirmesi için telefonun Bluetooth ayarları ekranını açar (telefon görünür olur). */
        @JavascriptInterface
        public void openBluetoothSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (ActivityNotFoundException e) {
                    emitToast("Bluetooth ayarları açılamadı.");
                }
            });
        }

        /** "20" (tek titreşim, ms) veya "25,45,25" (titreşim, bekleme, titreşim...). */
        @JavascriptInterface
        public void vibrate(String pattern) {
            doVibrate(pattern);
        }

        @JavascriptInterface
        public void saveFile(String filename, String mime, String content) {
            runOnUiThread(() -> startSaveFile(filename, mime, content));
        }
    }

    private void prepareHid() {
        HidBluetoothManager h = hidManager;
        if (h == null) return;
        if (!hasBtPermissions()) {
            runOnUiThread(this::requestBtPermissions); // izin gelince onRequestPermissionsResult hazırlar
            return;
        }
        h.prepare();
    }

    // ------------------------------------------------------------------
    // Android → JS
    // ------------------------------------------------------------------

    private static JSONObject obj(Object... keyValues) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < keyValues.length; i += 2) {
                o.put((String) keyValues[i], keyValues[i + 1]);
            }
        } catch (JSONException ignored) {
        }
        return o;
    }

    private void emit(JSONObject event) {
        runOnUiThread(() -> sendToJs(event));
    }

    private void emitState() {
        runOnUiThread(() -> {
            BluetoothTransport t = activeTransport();
            String address = t.getConnectedAddress();
            sendToJs(obj("t", "state",
                    "mode", mode,
                    "state", t.getState().name(),
                    "address", address == null ? "" : address));
        });
    }

    private void emitHidReady() {
        HidBluetoothManager h = hidManager;
        boolean ready = h != null && h.isRegistered();
        emit(obj("t", "hidReady", "ready", ready));
    }

    private void emitDevices() {
        JSONArray list = new JSONArray();
        for (ClassicBluetoothManager.PairedDevice d : serialManager.getPairedDevices()) {
            list.put(obj("name", d.name, "address", d.address));
        }
        emit(obj("t", "devices", "list", list));
    }

    private void emitToast(String message) {
        emit(obj("t", "toast", "message", message));
    }

    private void sendToJs(JSONObject event) {
        if (webView == null || isDestroyed()) return;
        webView.evaluateJavascript("window.LeiNative&&window.LeiNative.onEvent(" + event + ")", null);
    }

    // ------------------------------------------------------------------
    // İzinler, Bluetooth'u açma, dosya kaydetme, titreşim
    // ------------------------------------------------------------------

    private boolean hasBtPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBtPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMISSIONS) {
            if (hasBtPermissions()) {
                emit(obj("t", "perm", "granted", true));
                emitDevices();
                if (MODE_HID.equals(mode) && hidManager != null) {
                    hidManager.prepare();
                }
            } else {
                emit(obj("t", "perm", "granted", false));
                emitToast("Bluetooth izni reddedildi. Ayarlar > Uygulamalar > İzinler'den verin.");
            }
        }
    }

    private void promptEnableBluetooth() {
        if (!hasBtPermissions()) return;
        try {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE_BT);
        } catch (ActivityNotFoundException | SecurityException e) {
            emitToast("Bluetooth açma isteği başlatılamadı.");
        }
    }

    private void startSaveFile(String filename, String mime, String content) {
        pendingSaveContent = content == null ? "" : content;
        String type = "application/octet-stream"; // .ino gibi uzantılara ".txt" eklenmesin
        if (filename != null && filename.endsWith(".json")) {
            type = "application/json";
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(type);
        intent.putExtra(Intent.EXTRA_TITLE, filename == null ? "leistick.txt" : filename);
        try {
            startActivityForResult(intent, REQ_SAVE_FILE);
        } catch (ActivityNotFoundException e) {
            pendingSaveContent = null;
            emitToast("Dosya kaydedilemedi: dosya yöneticisi bulunamadı.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ENABLE_BT && resultCode == RESULT_OK) {
            emitToast("Bluetooth açıldı.");
            new Thread(() -> {
                emitDevices();
                if (MODE_HID.equals(mode) && hidManager != null) {
                    hidManager.prepare();
                }
            }, "BT-Devices").start();
        } else if (requestCode == REQ_SAVE_FILE) {
            final String content = pendingSaveContent;
            pendingSaveContent = null;
            final Uri uri = (resultCode == RESULT_OK && data != null) ? data.getData() : null;
            if (uri == null || content == null) return;
            new Thread(() -> {
                try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                    if (os == null) throw new IOException("Dosya açılamadı");
                    os.write(content.getBytes(StandardCharsets.UTF_8));
                    emitToast("Dosya kaydedildi.");
                } catch (IOException | RuntimeException e) {
                    emitToast("Kaydedilemedi: " + e.getMessage());
                }
            }, "LeiStick-Save").start();
        }
    }

    @SuppressWarnings("deprecation")
    private void doVibrate(String pattern) {
        if (vibrator == null || pattern == null || !vibrator.hasVibrator()) return;
        try {
            String[] parts = pattern.split(",");
            if (parts.length == 1) {
                long ms = clampMs(Long.parseLong(parts[0].trim()));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(ms);
                }
            } else {
                long[] timings = new long[parts.length + 1]; // başa 0 ms bekleme
                for (int i = 0; i < parts.length; i++) {
                    timings[i + 1] = clampMs(Long.parseLong(parts[i].trim()));
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, -1));
                } else {
                    vibrator.vibrate(timings, -1);
                }
            }
        } catch (NumberFormatException | SecurityException ignored) {
        }
    }

    private static long clampMs(long v) {
        return Math.max(1L, Math.min(500L, v));
    }

    // ------------------------------------------------------------------
    // Yaşam döngüsü
    // ------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Önce arayüz kendi katmanlarını (modal, çekmece) kapatır; kapatacak bir şey yoksa çık.
        webView.evaluateJavascript(
                "(window.LeiNative&&window.LeiNative.handleBack&&window.LeiNative.handleBack())===true",
                value -> {
                    if (!"true".equals(value)) {
                        finish();
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override
    protected void onPause() {
        webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        // Bağlantılar Activity ile birlikte kapanır. Ekran döndürme yeniden oluşturmaya
        // yol açmaz (manifestte configChanges tanımlı).
        final ClassicBluetoothManager serial = serialManager;
        final HidBluetoothManager hid = hidManager;
        if (serial != null) serial.setListener(null);
        if (hid != null) {
            hid.setListener(null);
            hid.setRegistrationListener(null);
        }
        // Socket/profil kapatma ana thread'i bloklayabilir; arka planda yap.
        new Thread(() -> {
            if (serial != null) serial.release();
            if (hid != null) hid.release();
        }, "BT-Release").start();

        if (webView != null) {
            webView.removeJavascriptInterface(BRIDGE_NAME);
            ((ViewGroup) webView.getParent()).removeView(webView);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
