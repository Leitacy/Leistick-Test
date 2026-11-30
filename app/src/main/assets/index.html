package com.btproto.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.btproto.core.BluetoothTransport;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HidBluetoothManager implements BluetoothTransport {

    public interface RegistrationListener {
        void onRegistrationChanged(boolean registered);
    }

    private static final int REPORT_ID_KEYBOARD = 1;
    private static final int REPORT_ID_CONSUMER = 2;
    private static final int REPORT_ID_MOUSE    = 3;

    // Report ID 1: 8-byte Keyboard (6-Key Rollover)
    // Report ID 2: 2-byte Consumer Control (Media)
    // Report ID 3: 4-byte Relative Mouse (Buttons, X, Y, Wheel)
    private static final byte[] HID_REPORT_DESCRIPTOR = new byte[] {
        // --- KEYBOARD (Report ID 1) ---
        (byte) 0x05, (byte) 0x01, // Usage Page (Generic Desktop)
        (byte) 0x09, (byte) 0x06, // Usage (Keyboard)
        (byte) 0xA1, (byte) 0x01, // Collection (Application)
        (byte) 0x85, (byte) REPORT_ID_KEYBOARD,
        (byte) 0x05, (byte) 0x07, //   Usage Page (Key Codes)
        (byte) 0x19, (byte) 0xE0, //   Usage Minimum (224)
        (byte) 0x29, (byte) 0xE7, //   Usage Maximum (231)
        (byte) 0x15, (byte) 0x00, //   Logical Minimum (0)
        (byte) 0x25, (byte) 0x01, //   Logical Maximum (1)
        (byte) 0x75, (byte) 0x01, //   Report Size (1)
        (byte) 0x95, (byte) 0x08, //   Report Count (8)
        (byte) 0x81, (byte) 0x02, //   Input (Data, Variable, Absolute) - Modifiers
        (byte) 0x95, (byte) 0x01, //   Report Count (1)
        (byte) 0x75, (byte) 0x08, //   Report Size (8)
        (byte) 0x81, (byte) 0x01, //   Input (Constant) - Reserved
        (byte) 0x95, (byte) 0x06, //   Report Count (6)
        (byte) 0x75, (byte) 0x08, //   Report Size (8)
        (byte) 0x15, (byte) 0x00, //   Logical Minimum (0)
        (byte) 0x25, (byte) 0x65, //   Logical Maximum (101)
        (byte) 0x05, (byte) 0x07, //   Usage Page (Key Codes)
        (byte) 0x19, (byte) 0x00, //   Usage Minimum (0)
        (byte) 0x29, (byte) 0x65, //   Usage Maximum (101)
        (byte) 0x81, (byte) 0x00, //   Input (Data, Array) - 6 Keys
        (byte) 0xC0,              // End Collection

        // --- CONSUMER / MEDIA (Report ID 2) ---
        (byte) 0x05, (byte) 0x0C, // Usage Page (Consumer)
        (byte) 0x09, (byte) 0x01, // Usage (Consumer Control)
        (byte) 0xA1, (byte) 0x01, // Collection (Application)
        (byte) 0x85, (byte) REPORT_ID_CONSUMER,
        (byte) 0x15, (byte) 0x00, //   Logical Minimum (0)
        (byte) 0x26, (byte) 0xFF, (byte) 0x03, // Logical Maximum (1023)
        (byte) 0x19, (byte) 0x00, //   Usage Minimum (0)
        (byte) 0x2A, (byte) 0xFF, (byte) 0x03, // Usage Maximum (1023)
        (byte) 0x75, (byte) 0x10, //   Report Size (16)
        (byte) 0x95, (byte) 0x01, //   Report Count (1)
        (byte) 0x81, (byte) 0x00, //   Input (Data, Array)
        (byte) 0xC0,              // End Collection

        // --- RELATIVE MOUSE (Report ID 3) ---
        (byte) 0x05, (byte) 0x01, // Usage Page (Generic Desktop)
        (byte) 0x09, (byte) 0x02, // Usage (Mouse)
        (byte) 0xA1, (byte) 0x01, // Collection (Application)
        (byte) 0x85, (byte) REPORT_ID_MOUSE,
        (byte) 0x09, (byte) 0x01, //   Usage (Pointer)
        (byte) 0xA1, (byte) 0x00, //   Collection (Physical)
        (byte) 0x05, (byte) 0x09, //     Usage Page (Buttons)
        (byte) 0x19, (byte) 0x01, //     Usage Minimum (1)
        (byte) 0x29, (byte) 0x03, //     Usage Maximum (3) - Left, Right, Middle
        (byte) 0x15, (byte) 0x00, //     Logical Minimum (0)
        (byte) 0x25, (byte) 0x01, //     Logical Maximum (1)
        (byte) 0x95, (byte) 0x03, //     Report Count (3)
        (byte) 0x75, (byte) 0x01, //     Report Size (1)
        (byte) 0x81, (byte) 0x02, //     Input (Data, Variable, Absolute)
        (byte) 0x95, (byte) 0x01, //     Report Count (1)
        (byte) 0x75, (byte) 0x05, //     Report Size (5) - Padding
        (byte) 0x81, (byte) 0x01, //     Input (Constant)
        (byte) 0x05, (byte) 0x01, //     Usage Page (Generic Desktop)
        (byte) 0x09, (byte) 0x30, //     Usage (X)
        (byte) 0x09, (byte) 0x31, //     Usage (Y)
        (byte) 0x09, (byte) 0x38, //     Usage (Wheel)
        (byte) 0x15, (byte) 0x81, //     Logical Minimum (-127)
        (byte) 0x25, (byte) 0x7F, //     Logical Maximum (127)
        (byte) 0x75, (byte) 0x08, //     Report Size (8)
        (byte) 0x95, (byte) 0x03, //     Report Count (3)
        (byte) 0x81, (byte) 0x06, //     Input (Data, Variable, Relative)
        (byte) 0xC0,              //   End Collection
        (byte) 0xC0               // End Collection
    };

    private static final Map<String, Byte> KEY_MAP = new HashMap<>();
    private static final Map<String, Byte> MOD_MAP = new HashMap<>();
    private static final Map<String, Integer> MEDIA_MAP = new HashMap<>();

    static {
        // Harfler A-Z
        for (char c = 'A'; c <= 'Z'; c++) {
            KEY_MAP.put(String.valueOf(c), (byte) (0x04 + (c - 'A')));
        }
        // Rakamlar 1-9, 0
        for (int i = 1; i <= 9; i++) {
            KEY_MAP.put(String.valueOf(i), (byte) (0x1E + (i - 1)));
        }
        KEY_MAP.put("0", (byte) 0x27);

        // Fonksiyon ve kontrol tuşları
        KEY_MAP.put("ENTER", (byte) 0x28);
        KEY_MAP.put("ESC", (byte) 0x29);
        KEY_MAP.put("BACKSPACE", (byte) 0x2A);
        KEY_MAP.put("TAB", (byte) 0x2B);
        KEY_MAP.put("SPACE", (byte) 0x2C);
        KEY_MAP.put("MINUS", (byte) 0x2D);
        KEY_MAP.put("EQUAL", (byte) 0x2E);
        KEY_MAP.put("CAPSLOCK", (byte) 0x39);
        for (int i = 1; i <= 12; i++) {
            KEY_MAP.put("F" + i, (byte) (0x3A + (i - 1)));
        }
        KEY_MAP.put("RIGHT", (byte) 0x4F);
        KEY_MAP.put("LEFT", (byte) 0x50);
        KEY_MAP.put("DOWN", (byte) 0x51);
        KEY_MAP.put("UP", (byte) 0x52);

        // Modifier tuşları
        MOD_MAP.put("CTRL", (byte) 0x01);
        MOD_MAP.put("LCTRL", (byte) 0x01);
        MOD_MAP.put("SHIFT", (byte) 0x02);
        MOD_MAP.put("LSHIFT", (byte) 0x02);
        MOD_MAP.put("ALT", (byte) 0x04);
        MOD_MAP.put("LALT", (byte) 0x04);
        MOD_MAP.put("GUI", (byte) 0x08);
        MOD_MAP.put("WIN", (byte) 0x08);
        MOD_MAP.put("RCTRL", (byte) 0x10);
        MOD_MAP.put("RSHIFT", (byte) 0x20);
        MOD_MAP.put("RALT", (byte) 0x40);

        // Medya / TV tuşları
        MEDIA_MAP.put("PLAY_PAUSE", 0x00CD);
        MEDIA_MAP.put("NEXT", 0x00B5);
        MEDIA_MAP.put("PREV", 0x00B6);
        MEDIA_MAP.put("STOP", 0x00B7);
        MEDIA_MAP.put("MUTE", 0x00E2);
        MEDIA_MAP.put("VOL_UP", 0x00E9);
        MEDIA_MAP.put("VOL_DOWN", 0x00EA);
        MEDIA_MAP.put("HOME", 0x0223);
        MEDIA_MAP.put("BACK", 0x0224);
    }

    private final Context appContext;
    private final BluetoothAdapter btAdapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object stateLock = new Object();

    private volatile Listener listener;
    private volatile RegistrationListener regListener;
    private volatile State state = State.DISCONNECTED;
    private volatile boolean registered = false;

    private BluetoothHidDevice hidDevice;
    private BluetoothDevice hostDevice;
    private String connectedAddress;

    // Çoklu tuş (6-Key Rollover) ve Fare buton durumu
    private final List<Byte> activeKeys = new ArrayList<>(6);
    private byte activeModifiers = 0;
    private byte activeMouseButtons = 0;

    public HidBluetoothManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.btAdapter = BluetoothAdapter.getDefaultAdapter();
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    public void setRegistrationListener(RegistrationListener listener) {
        this.regListener = listener;
    }

    public boolean isRegistered() {
        return registered;
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public State getState() {
        return state;
    }

    @Override
    public String getConnectedAddress() {
        return connectedAddress;
    }

    @SuppressLint("MissingPermission")
    public void prepare() {
        if (!isSupported() || btAdapter == null || !btAdapter.isEnabled() || !hasConnectPermission()) {
            return;
        }
        if (hidDevice != null) {
            if (!registered) registerHidApp();
            return;
        }
        try {
            btAdapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE);
        } catch (RuntimeException e) {
            notifyError(ErrorCode.CONNECTION_FAILED, "HID profili başlatılamadı: " + e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    public void suspend() {
        disconnect();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hidDevice != null && registered) {
            try {
                hidDevice.unregisterApp();
            } catch (RuntimeException ignored) { }
        }
        registered = false;
        notifyReg(false);
    }

    @SuppressLint("MissingPermission")
    public void release() {
        suspend();
        if (btAdapter != null && hidDevice != null) {
            try {
                btAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
            } catch (RuntimeException ignored) { }
        }
        hidDevice = null;
        executor.shutdownNow();
    }

    @SuppressLint("MissingPermission")
    @Override
    public void connect(String address) {
        if (!isSupported()) {
            notifyError(ErrorCode.ADAPTER_UNAVAILABLE, "HID için Android 9+ gerekir.");
            return;
        }
        if (btAdapter == null || !btAdapter.isEnabled()) {
            notifyError(ErrorCode.BLUETOOTH_DISABLED, "Bluetooth kapalı.");
            return;
        }
        if (!hasConnectPermission()) {
            notifyError(ErrorCode.PERMISSION_DENIED, "Bluetooth izni yok.");
            return;
        }
        if (hidDevice == null || !registered) {
            prepare();
            notifyError(ErrorCode.CONNECTION_FAILED, "HID servisi hazırlanıyor, 1 saniye sonra tekrar deneyin.");
            return;
        }
        try {
            BluetoothDevice device = btAdapter.getRemoteDevice(address);
            synchronized (stateLock) {
                state = State.CONNECTING;
                connectedAddress = address;
            }
            notifyState(State.CONNECTING);
            if (!hidDevice.connect(device)) {
                teardown(DisconnectReason.ERROR, "HID bağlantısı reddedildi. Cihazı unutup yeniden eşleştirin.");
            }
        } catch (RuntimeException e) {
            teardown(DisconnectReason.ERROR, "Bağlantı hatası: " + e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public void disconnect() {
        clearAllInputs();
        BluetoothDevice target = hostDevice;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hidDevice != null && target != null) {
            try {
                hidDevice.disconnect(target);
            } catch (RuntimeException ignored) { }
        }
        teardown(DisconnectReason.USER_REQUESTED, "Bağlantı kesildi.");
    }

    @Override
    public boolean send(byte[] data) {
        if (state != State.CONNECTED || hidDevice == null || hostDevice == null || data == null) {
            return false;
        }
        final String cmd = new String(data, StandardCharsets.UTF_8).trim();
        if (cmd.isEmpty()) return false;

        executor.execute(() -> {
            long t0 = System.nanoTime();
            boolean ok = handleCommand(cmd);
            if (ok) {
                long micros = (System.nanoTime() - t0) / 1000L;
                Listener l = this.listener;
                if (l != null) l.onSendComplete(data.length, micros);
            }
        });
        return true;
    }

    // ------------------------------------------------------------------
    // Komut Çözümleyici (Multi-Key + Mouse + Media)
    // ------------------------------------------------------------------
    @SuppressLint("MissingPermission")
    private boolean handleCommand(String raw) {
        String cmd = raw.toUpperCase(Locale.ROOT);

        // 1) Göreli Fare Hareketi: MOUSE:dx,dy veya MOUSE:dx,dy,wheel
        if (cmd.startsWith("MOUSE:")) {
            String[] parts = cmd.substring(6).split(",");
            if (parts.length < 2) return false;
            try {
                byte dx = clampByte(Integer.parseInt(parts[0].trim()));
                byte dy = clampByte(Integer.parseInt(parts[1].trim()));
                byte wheel = parts.length >= 3 ? clampByte(Integer.parseInt(parts[2].trim())) : 0;
                return sendMouseReport(activeMouseButtons, dx, dy, wheel);
            } catch (NumberFormatException e) {
                return false;
            }
        }

        // 2) Fare Tuşları: MOUSEBTN:LEFT_DOWN, RIGHT_UP vb.
        if (cmd.startsWith("MOUSEBTN:")) {
            String action = cmd.substring(9).trim();
            synchronized (stateLock) {
                if ("LEFT_DOWN".equals(action)) activeMouseButtons |= 0x01;
                else if ("LEFT_UP".equals(action)) activeMouseButtons &= ~0x01;
                else if ("RIGHT_DOWN".equals(action)) activeMouseButtons |= 0x02;
                else if ("RIGHT_UP".equals(action)) activeMouseButtons &= ~0x02;
                else if ("MIDDLE_DOWN".equals(action)) activeMouseButtons |= 0x04;
                else if ("MIDDLE_UP".equals(action)) activeMouseButtons &= ~0x04;
                else if ("LEFT_CLICK".equals(action)) {
                    sendMouseReport((byte) (activeMouseButtons | 0x01), (byte) 0, (byte) 0, (byte) 0);
                    sleepQuietly(20);
                    return sendMouseReport(activeMouseButtons, (byte) 0, (byte) 0, (byte) 0);
                } else if ("RIGHT_CLICK".equals(action)) {
                    sendMouseReport((byte) (activeMouseButtons | 0x02), (byte) 0, (byte) 0, (byte) 0);
                    sleepQuietly(20);
                    return sendMouseReport(activeMouseButtons, (byte) 0, (byte) 0, (byte) 0);
                }
            }
            return sendMouseReport(activeMouseButtons, (byte) 0, (byte) 0, (byte) 0);
        }

        // 3) Çoklu Tuş Basma (6-Key Rollover): KEYDOWN:W veya KEYDOWN:SHIFT
        if (cmd.startsWith("KEYDOWN:")) {
            String token = cmd.substring(8).trim();
            synchronized (stateLock) {
                if (MOD_MAP.containsKey(token)) {
                    activeModifiers |= MOD_MAP.get(token);
                } else if (KEY_MAP.containsKey(token)) {
                    Byte code = KEY_MAP.get(token);
                    if (!activeKeys.contains(code) && activeKeys.size() < 6) {
                        activeKeys.add(code);
                    }
                } else {
                    return false;
                }
            }
            return sendCurrentKeyboardReport();
        }

        // 4) Çoklu Tuş Bırakma: KEYUP:W
        if (cmd.startsWith("KEYUP:")) {
            String token = cmd.substring(6).trim();
            synchronized (stateLock) {
                if (MOD_MAP.containsKey(token)) {
                    activeModifiers &= ~MOD_MAP.get(token);
                } else if (KEY_MAP.containsKey(token)) {
                    activeKeys.remove(KEY_MAP.get(token));
                } else {
                    return false;
                }
            }
            return sendCurrentKeyboardReport();
        }

        // 5) Tek Tık Klavye (Kombinasyon destekli): KEY:SPACE veya KEY:CTRL+C
        if (cmd.startsWith("KEY:")) {
            String[] parts = cmd.substring(4).split("\\+");
            byte mod = activeModifiers;
            byte key = 0;
            for (String p : parts) {
                String t = p.trim();
                if (MOD_MAP.containsKey(t)) mod |= MOD_MAP.get(t);
                else if (KEY_MAP.containsKey(t)) key = KEY_MAP.get(t);
            }
            byte[] report = buildKeyboardReport(mod, key);
            boolean ok = sendRawReport(REPORT_ID_KEYBOARD, report);
            sleepQuietly(25);
            sendCurrentKeyboardReport(); // Eski basılı tuşlara geri dön
            return ok;
        }

        // 6) Medya / TV Komutları: MEDIA:VOL_UP vb.
        if (cmd.startsWith("MEDIA:")) {
            Integer code = MEDIA_MAP.get(cmd.substring(6).trim());
            if (code == null) return false;
            byte[] press = new byte[] { (byte) (code & 0xFF), (byte) ((code >> 8) & 0xFF) };
            byte[] release = new byte[] { 0x00, 0x00 };
            boolean ok = sendRawReport(REPORT_ID_CONSUMER, press);
            sleepQuietly(25);
            sendRawReport(REPORT_ID_CONSUMER, release);
            return ok;
        }

        return false;
    }

    private boolean sendCurrentKeyboardReport() {
        byte[] report = new byte[8];
        synchronized (stateLock) {
            report[0] = activeModifiers;
            for (int i = 0; i < Math.min(6, activeKeys.size()); i++) {
                report[2 + i] = activeKeys.get(i);
            }
        }
        return sendRawReport(REPORT_ID_KEYBOARD, report);
    }

    private byte[] buildKeyboardReport(byte mod, byte extraKey) {
        byte[] report = new byte[8];
        synchronized (stateLock) {
            report[0] = mod;
            int idx = 0;
            for (Byte k : activeKeys) {
                if (idx < 6) report[2 + idx++] = k;
            }
            if (extraKey != 0 && idx < 6 && !activeKeys.contains(extraKey)) {
                report[2 + idx] = extraKey;
            }
        }
        return report;
    }

    private boolean sendMouseReport(byte buttons, byte dx, byte dy, byte wheel) {
        return sendRawReport(REPORT_ID_MOUSE, new byte[] { buttons, dx, dy, wheel });
    }

    @SuppressLint("MissingPermission")
    private boolean sendRawReport(int reportId, byte[] bytes) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || hidDevice == null || hostDevice == null) {
            return false;
        }
        try {
            return hidDevice.sendReport(hostDevice, reportId, bytes);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void clearAllInputs() {
        synchronized (stateLock) {
            activeKeys.clear();
            activeModifiers = 0;
            activeMouseButtons = 0;
        }
        sendRawReport(REPORT_ID_KEYBOARD, new byte[8]);
        sendRawReport(REPORT_ID_MOUSE, new byte[4]);
    }

    // ------------------------------------------------------------------
    // HID Profil Yaşam Döngüsü
    // ------------------------------------------------------------------
    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.HID_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                hidDevice = (BluetoothHidDevice) proxy;
                registerHidApp();
            }
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = null;
                registered = false;
                notifyReg(false);
                teardown(DisconnectReason.CONNECTION_LOST, "HID servisi koptu.");
            }
        }
    };

    @SuppressLint("MissingPermission")
    private void registerHidApp() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || hidDevice == null || !hasConnectPermission()) return;
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
            "LeiStick Remote",
            "LeiStick Multi-Key & Mouse HID",
            "Leitacy",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HID_REPORT_DESCRIPTOR
        );
        try {
            hidDevice.registerApp(sdp, null, null, executor, hidCallback);
        } catch (RuntimeException e) {
            notifyError(ErrorCode.CONNECTION_FAILED, "HID kaydı başarısız: " + e.getMessage());
        }
    }

    private final BluetoothHidDevice.Callback hidCallback = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        ? new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean reg) {
                registered = reg;
                notifyReg(reg);
            }

            @SuppressLint("MissingPermission")
            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int newState) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    synchronized (stateLock) {
                        hostDevice = device;
                        connectedAddress = device != null ? device.getAddress() : null;
                        state = State.CONNECTED;
                    }
                    String name = (device != null && device.getName() != null) ? device.getName() : connectedAddress;
                    notifyState(State.CONNECTED);
                    Listener l = listener;
                    if (l != null) l.onConnected(name, connectedAddress);
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    teardown(DisconnectReason.CONNECTION_LOST, "HID bağlantısı kapandı.");
                }
            }
        } : null;

    private void teardown(DisconnectReason reason, String msg) {
        boolean wasActive;
        synchronized (stateLock) {
            wasActive = (state != State.DISCONNECTED);
            state = State.DISCONNECTED;
            hostDevice = null;
            connectedAddress = null;
            activeKeys.clear();
            activeModifiers = 0;
            activeMouseButtons = 0;
        }
        if (wasActive) {
            notifyState(State.DISCONNECTED);
            Listener l = listener;
            if (l != null) l.onDisconnected(reason, msg);
        }
    }

    private static byte clampByte(int v) {
        return (byte) Math.max(-127, Math.min(127, v));
    }

    private static void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        return appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void notifyState(State s) {
        Listener l = listener;
        if (l != null) l.onStateChanged(s);
    }

    private void notifyError(ErrorCode code, String msg) {
        Listener l = listener;
        if (l != null) l.onError(code, msg);
    }

    private void notifyReg(boolean reg) {
        RegistrationListener rl = regListener;
        if (rl != null) mainHandler.post(() -> rl.onRegistrationChanged(reg));
    }
}
