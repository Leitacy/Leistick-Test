package com.btproto.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.btproto.android.ClassicBluetoothManager;
import com.btproto.android.GyroController;
import com.btproto.android.HidBluetoothManager;
import com.btproto.core.BluetoothTransport;

import java.util.List;

/**
 * LeiStick — %100 Saf Java Native Gamepad Aktivitesi (WebView yok, sıfır gecikme).
 */
public class MainActivity extends Activity implements BluetoothTransport.Listener {

    private static final int REQ_BT_PERMISSIONS = 1001;

    private ClassicBluetoothManager deviceLister;
    private HidBluetoothManager hidManager;
    private GyroController gyroController;
    private GamepadView gamepadView;

    private TextView statusLabel;
    private Button btnConnect;
    private Button btnGyro;
    private Button btnEdit;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF090E1A));

        deviceLister = new ClassicBluetoothManager(this);
        hidManager = new HidBluetoothManager(this);
        hidManager.setListener(this);
        hidManager.setRegistrationListener(registered ->
            runOnUiThread(() -> updateStatusText())
        );

        gyroController = new GyroController(this, hidManager);

        buildUi();
        if (hasBtPermission()) {
            hidManager.prepare();
        } else {
            requestBtPermission();
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF090E1A);

        // Minimal üst çubuk
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(0xFF0F172A);
        topBar.setPadding(dp(10), dp(6), dp(10), dp(6));

        statusLabel = new TextView(this);
        statusLabel.setTextColor(0xFFCBD5E1);
        statusLabel.setTextSize(12);
        statusLabel.setText("HID: Hazırlanıyor...");
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        topBar.addView(statusLabel, statusLp);

        btnGyro = makeTopButton("Gyro: KAPALI", 0xFF1E293B);
        btnGyro.setOnClickListener(v -> toggleGyro());
        topBar.addView(btnGyro);

        Button btnSens = makeTopButton("Hız", 0xFF1E293B);
        btnSens.setOnClickListener(v -> showSensitivityDialog());
        topBar.addView(btnSens);

        btnEdit = makeTopButton("Düzenle", 0xFF1E293B);
        btnEdit.setOnClickListener(v -> toggleEditMode());
        topBar.addView(btnEdit);

        btnConnect = makeTopButton("Bağlan", 0xFF7C3AED);
        btnConnect.setOnClickListener(v -> onConnectButtonClicked());
        topBar.addView(btnConnect);

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        gamepadView = new GamepadView(this, hidManager);
        root.addView(gamepadView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private Button makeTopButton(String text, int bgColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);
        b.setBackgroundColor(bgColor);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private void toggleGyro() {
        if (!gyroController.isAvailable()) {
            toast("Bu cihazda jiroskop sensörü bulunamadı.");
            return;
        }
        boolean next = !gyroController.isEnabled();
        gyroController.setEnabled(next);
        btnGyro.setText(next ? "Gyro: AÇIK" : "Gyro: KAPALI");
        btnGyro.setBackgroundColor(next ? 0xFF059669 : 0xFF1E293B);
    }

    private void toggleEditMode() {
        boolean next = !gamepadView.isEditMode();
        gamepadView.setEditMode(next);
        btnEdit.setText(next ? "Tamam" : "Düzenle");
        btnEdit.setBackgroundColor(next ? 0xFF0284C7 : 0xFF1E293B);
    }

    private void showSensitivityDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(10));

        TextView t1 = new TextView(this);
        t1.setText("Touchpad Hassasiyeti: " + String.format("%.1fx", gamepadView.getTouchSensitivity()));
        box.addView(t1);

        SeekBar sbTouch = new SeekBar(this);
        sbTouch.setMax(46); // 0.4 .. 5.0
        sbTouch.setProgress(Math.round((gamepadView.getTouchSensitivity() - 0.4f) * 10f));
        sbTouch.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float val = 0.4f + (p / 10f);
                gamepadView.setTouchSensitivity(val);
                t1.setText("Touchpad Hassasiyeti: " + String.format("%.1fx", val));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sbTouch);

        TextView t2 = new TextView(this);
        t2.setPadding(0, dp(14), 0, 0);
        t2.setText("Jiroskop Hassasiyeti: " + Math.round(gyroController.getSensitivity()));
        box.addView(t2);

        SeekBar sbGyro = new SeekBar(this);
        sbGyro.setMax(38); // 2 .. 40
        sbGyro.setProgress(Math.round(gyroController.getSensitivity() - 2f));
        sbGyro.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float val = 2f + p;
                gyroController.setSensitivity(val);
                t2.setText("Jiroskop Hassasiyeti: " + Math.round(val));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sbGyro);

        new AlertDialog.Builder(this)
            .setTitle("Hassasiyet Ayarları")
            .setView(box)
            .setNeutralButton("Düzeni Sıfırla", (d, w) -> gamepadView.resetLayout())
            .setPositiveButton("Kapat", null)
            .show();
    }

    private void onConnectButtonClicked() {
        if (!hasBtPermission()) {
            requestBtPermission();
            return;
        }
        BluetoothTransport.State st = hidManager.getState();
        if (st == BluetoothTransport.State.CONNECTED || st == BluetoothTransport.State.CONNECTING) {
            hidManager.disconnect();
            return;
        }
        hidManager.prepare();
        List<ClassicBluetoothManager.PairedDevice> devices = deviceLister.getPairedDevices();
        if (devices.isEmpty()) {
            toast("Eşleşmiş cihaz yok. Önce Bluetooth ayarlarından eşleştirin.");
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            return;
        }
        String[] names = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            names[i] = devices.get(i).name + " (" + devices.get(i).address + ")";
        }
        new AlertDialog.Builder(this)
            .setTitle("HID Cihazı Seç")
            .setItems(names, (d, which) -> hidManager.connect(devices.get(which).address))
            .setNeutralButton("BT Ayarları", (d, w) ->
                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
            .setNegativeButton("İptal", null)
            .show();
    }

    private void updateStatusText() {
        BluetoothTransport.State st = hidManager.getState();
        if (st == BluetoothTransport.State.CONNECTED) {
            statusLabel.setText("HID: BAĞLI");
            statusLabel.setTextColor(0xFF34D399);
            btnConnect.setText("Kes");
            btnConnect.setBackgroundColor(0xFFE11D48);
        } else if (st == BluetoothTransport.State.CONNECTING) {
            statusLabel.setText("HID: Bağlanıyor...");
            statusLabel.setTextColor(0xFFFBBF24);
            btnConnect.setText("İptal");
            btnConnect.setBackgroundColor(0xFFD97706);
        } else {
            statusLabel.setText(hidManager.isRegistered() ? "HID: Hazır" : "HID: Hazırlanıyor...");
            statusLabel.setTextColor(hidManager.isRegistered() ? 0xFFA78BFA : 0xFF94A3B8);
            btnConnect.setText("Bağlan");
            btnConnect.setBackgroundColor(0xFF7C3AED);
        }
    }

    @Override public void onStateChanged(BluetoothTransport.State newState) {
        runOnUiThread(this::updateStatusText);
    }

    @Override public void onConnected(String deviceName, String address) {
        runOnUiThread(() -> {
            updateStatusText();
            toast("Bağlandı: " + deviceName);
        });
    }

    @Override public void onDisconnected(BluetoothTransport.DisconnectReason reason, String message) {
        runOnUiThread(() -> {
            gamepadView.releaseAllPointers();
            updateStatusText();
            toast(message);
        });
    }

    @Override public void onError(BluetoothTransport.ErrorCode code, String message) {
        runOnUiThread(() -> toast(message));
    }

    private boolean hasBtPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBtPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(new String[]{ Manifest.permission.BLUETOOTH_CONNECT }, REQ_BT_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMISSIONS && hasBtPermission()) {
            hidManager.prepare();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gyroController != null) gyroController.start();
    }

    @Override
    protected void onPause() {
        if (gyroController != null) gyroController.stop();
        if (gamepadView != null) gamepadView.releaseAllPointers();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (gyroController != null) gyroController.stop();
        if (hidManager != null) {
            hidManager.setListener(null);
            hidManager.release();
        }
        if (deviceLister != null) deviceLister.release();
        super.onDestroy();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
