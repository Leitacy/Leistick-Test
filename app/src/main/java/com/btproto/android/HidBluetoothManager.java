package com.btproto.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class HidBluetoothManager implements BluetoothTransport {

    public interface RegistrationListener {
        void onRegistrationChanged(boolean registered);
    }

    private static final int REPORT_ID_KEYBOARD = 1;
    private static final int REPORT_ID_CONSUMER = 2;
    private static final int REPORT_ID_MOUSE    = 3;

    private static final byte[] HID_REPORT_DESCRIPTOR = new byte[] {
        // --- KEYBOARD (Report ID 1) ---
        (byte) 0x05, (byte) 0x01,
        (byte) 0x09, (byte) 0x06,
        (byte) 0xA1, (byte) 0x01,
        (byte) 0x85, (byte) REPORT_ID_KEYBOARD,
        (byte) 0x05, (byte) 0x07,
        (byte) 0x19, (byte) 0xE0,
        (byte) 0x29, (byte) 0xE7,
        (byte) 0x15, (byte) 0x00,
        (byte) 0x25, (byte) 0x01,
        (byte) 0x75, (byte) 0x01,
        (byte) 0x95, (byte) 0x08,
        (byte) 0x81, (byte) 0x02,
        (byte) 0x95, (byte) 0x01,
        (byte) 0x75, (byte) 0x08,
        (byte) 0x81, (byte) 0x01,
        (byte) 0x95, (byte) 0x06,
        (byte) 0x75, (byte) 0x08,
        (byte) 0x15, (byte) 0x00,
        (byte) 0x25, (byte) 0x65,
        (byte) 0x05, (byte) 0x07,
        (byte) 0x19, (byte) 0x00,
        (byte) 0x29, (byte) 0x65,
        (byte) 0x81, (byte) 0x00,
        (byte) 0xC0,

        // --- CONSUMER / MEDIA (Report ID 2) ---
        (byte) 0x05, (byte) 0x0C,
        (byte) 0x09, (byte) 0x01,
        (byte) 0xA1, (byte) 0x01,
        (byte) 0x85, (byte) REPORT_ID_CONSUMER,
        (byte) 0x15, (byte) 0x00,
        (byte) 0x26, (byte) 0xFF, (byte) 0x03,
        (byte) 0x19, (byte) 0x00,
        (byte) 0x2A, (byte) 0xFF, (byte) 0x03,
        (byte) 0x75, (byte) 0x10,
        (byte) 0x95, (byte) 0x01,
        (byte) 0x81, (byte) 0x00,
        (byte) 0xC0,

        // --- RELATIVE MOUSE (Report ID 3) ---
        (byte) 0x05, (byte) 0x01,
        (byte) 0x09, (byte) 0x02,
        (byte) 0xA1, (byte) 0x01,
        (byte) 0x85, (byte) REPORT_ID_MOUSE,
        (byte) 0x09, (byte) 0x01,
        (byte) 0xA1, (byte) 0x00,
        (byte) 0x05, (byte) 0x09,
        (byte) 0x19, (byte) 0x01,
        (byte) 0x29, (byte) 0x03,
        (byte) 0x15, (byte) 0x00,
        (byte) 0x25, (byte) 0x01,
        (byte) 0x95, (byte) 0x03,
        (byte) 0x75, (byte) 0x01,
        (byte) 0x81, (byte) 0x02,
        (byte) 0x95, (byte) 0x01,
        (byte) 0x75, (byte) 0x05,
        (byte) 0x81, (byte) 0x01,
        (byte) 0x05, (byte) 0x01,
        (byte) 0x09, (byte) 0x30,
        (byte) 0x09, (byte) 0x31,
        (byte) 0x09, (byte) 0x38,
        (byte) 0x15, (byte) 0x81,
        (byte) 0x25, (byte) 0x7F,
        (byte) 0x75, (byte) 0x08,
        (byte) 0x95, (byte) 0x03,
        (byte) 0x81, (byte) 0x06,
        (byte) 0xC0,
        (byte) 0xC0
    };

    private static final Map<String, Byte> KEY_MAP = new HashMap<>();
    private static final Map<String, Byte> MOD_MAP = new HashMap<>();
    private static final Map<String, Integer> MEDIA_MAP = new HashMap<>();

    static {
        for (char c = 'A'; c <= 'Z'; c++) {
            KEY_MAP.put(String.valueOf(c), (byte) (0x04 + (c - 'A')));
        }
        for (int i = 1; i <= 9; i++) {
            KEY_MAP.put(String.valueOf(i), (byte) (0x1E + (i - 1)));
        }
        KEY_MAP.put("0", (byte) 0x27);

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
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "BT-HID-Fast");
        t.setPriority(Thread.MAX_PRIORITY);
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object stateLock = new Object();

    private volatile Listener listener;
    private volatile RegistrationListener regListener;
    private volatile State state = State.DISCONNECTED;
    private volatile boolean registered = false;

    private BluetoothHidDevice hidDevice;
    private BluetoothDevice hostDevice;
    private String connectedAddress;

    // 6-Key Rollover ve Fare buton durumu
    private final List<Byte> activeKeys = new ArrayList<>(6);
    private byte activeModifiers = 0;
    private byte activeMouseButtons = 0;

    // Fare paket birleştirme (Coalescing) — kuyruk şişmesini sıfırlar
    private final Object mouseLock = new Object();
    private int pendingMouseDx = 0;
    private int pendingMouseDy = 0;
    private int pendingMouseWheel = 0;
    private boolean mouseFlushScheduled = false;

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
        final String raw = new String(data, StandardCharsets.UTF_8).trim();
        if (raw.isEmpty()) return false;

        // Hızlı yol: MOUSE:dx,dy paketlerini kuyruğa yığma, anlık birleştir
        if (raw.length() > 6 && (raw.startsWith("MOUSE:") || raw.startsWith("mouse:"))) {
            enqueueMouseMove(raw.substring(6));
            return true;
        }

        executor.execute(() -> handleCommand(raw));
        return true;
    }

    private void enqueueMouseMove(String coords) {
        String[] parts = coords.split(",");
        if (parts.length < 2) return;
        int dx, dy, wheel = 0;
        try {
            dx = Integer.parseInt(parts[0].trim());
            dy = Integer.parseInt(parts[1].trim());
            if (parts.length >= 3) wheel = Integer.parseInt(parts[2].trim());
        } catch (NumberFormatException e) {
            return;
        }

        boolean shouldSchedule;
        synchronized (mouseLock) {
            pendingMouseDx += dx;
            pendingMouseDy += dy;
            pendingMouseWheel += wheel;
            shouldSchedule = !mouseFlushScheduled;
            if (shouldSchedule) mouseFlushScheduled = true;
        }

        if (shouldSchedule) {
            executor.execute(this::flushPendingMouse);
        }
    }

    private void flushPendingMouse() {
        int dx, dy, wheel;
        synchronized (mouseLock) {
            dx = pendingMouseDx;
            dy = pendingMouseDy;
            wheel = pendingMouseWheel;
            pendingMouseDx = 0;
            pendingMouseDy = 0;
            pendingMouseWheel = 0;
            mouseFlushScheduled = false;
        }
        if (dx == 0 && dy == 0 && wheel == 0) return;

        byte buttons;
        synchronized (stateLock) {
            buttons = activeMouseButtons;
        }
        sendMouseReport(buttons, clampByte(dx), clampByte(dy), clampByte(wheel));
    }

    // ------------------------------------------------------------------
    // Komut Çözümleyici (Multi-Key + Mouse Buttons + Media)
    // ------------------------------------------------------------------
    @SuppressLint("MissingPermission")
    private boolean handleCommand(String raw) {
        String cmd = raw.toUpperCase(Locale.ROOT);

        // 1) Fare Tuşları: MOUSEBTN:LEFT_DOWN, RIGHT_UP vb.
        if (cmd.startsWith("MOUSEBTN:")) {
            String action = cmd.substring(9).trim();
            byte buttons;
            synchronized (stateLock) {
                if ("LEFT_DOWN".equals(action)) activeMouseButtons |= 0x01;
                else if ("LEFT_UP".equals(action)) activeMouseButtons &= ~0x01;
                else if ("RIGHT_DOWN".equals(action)) activeMouseButtons |= 0x02;
                else if ("RIGHT_UP".equals(action)) activeMouseButtons &= ~0x02;
                else if ("MIDDLE_DOWN".equals(action)) activeMouseButtons |= 0x04;
                else if ("MIDDLE_UP".equals(action)) activeMouseButtons &= ~0x04;
                else if ("LEFT_CLICK".equals(action)) {
                    byte b = activeMouseButtons;
                    sendMouseReport((byte) (b | 0x01), (byte) 0, (byte) 0, (byte) 0);
                    executor.schedule(() -> sendMouseReport(activeMouseButtons, (byte) 0, (byte) 0, (byte) 0),
                            15, TimeUnit.MILLISECONDS);
                    return true;
                } else if ("RIGHT_CLICK".equals(action)) {
                    byte b = activeMouseButtons;
                    sendMouseReport((byte) (b | 0x02), (byte) 0, (byte) 0, (byte) 0);
                    executor.schedule(() -> sendMouseReport(activeMouseButtons, (byte) 0, (byte) 0, (byte) 0),
                            15, TimeUnit.MILLISECONDS);
                    return true;
                }
                buttons = activeMouseButtons;
            }
            return sendMouseReport(buttons, (byte) 0, (byte) 0, (byte) 0);
        }

        // 2) Çoklu Tuş Basma (6-Key Rollover): KEYDOWN:W veya KEYDOWN:SHIFT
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

        // 3) Çoklu Tuş Bırakma: KEYUP:W veya KEYUP:ALL
        if (cmd.startsWith("KEYUP:")) {
            String token = cmd.substring(6).trim();
            synchronized (stateLock) {
                if ("ALL".equals(token)) {
                    activeKeys.clear();
                    activeModifiers = 0;
                } else if (MOD_MAP.containsKey(token)) {
                    activeModifiers &= ~MOD_MAP.get(token);
                } else if (KEY_MAP.containsKey(token)) {
                    activeKeys.remove(KEY_MAP.get(token));
                } else {
                    return false;
                }
            }
            return sendCurrentKeyboardReport();
        }

        // 4) Tek Tık Klavye (Kilitsiz bırakma): KEY:SPACE veya KEY:CTRL+C
        if (cmd.startsWith("KEY:")) {
            String[] parts = cmd.substring(4).split("\\+");
            byte mod;
            synchronized (stateLock) {
                mod = activeModifiers;
            }
            byte key = 0;
            for (String p : parts) {
                String t = p.trim();
                if (MOD_MAP.containsKey(t)) mod |= MOD_MAP.get(t);
                else if (KEY_MAP.containsKey(t)) key = KEY_MAP.get(t);
            }
            byte[] report = buildKeyboardReport(mod, key);
            boolean ok = sendRawReport(REPORT_ID_KEYBOARD, report);
            executor.schedule(this::sendCurrentKeyboardReport, 18, TimeUnit.MILLISECONDS);
            return ok;
        }

        // 5) Medya / TV Komutları (Kilitsiz bırakma)
        if (cmd.startsWith("MEDIA:")) {
            Integer code = MEDIA_MAP.get(cmd.substring(6).trim());
            if (code == null) return false;
            byte[] press = new byte[] { (byte) (code & 0xFF), (byte) ((code >> 8) & 0xFF) };
            boolean ok = sendRawReport(REPORT_ID_CONSUMER, press);
            executor.schedule(() -> sendRawReport(REPORT_ID_CONSUMER, new byte[] { 0x00, 0x00 }),
                    18, TimeUnit.MILLISECONDS);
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
        synchronized (mouseLock) {
            pendingMouseDx = 0;
            pendingMouseDy = 0;
            pendingMouseWheel = 0;
            mouseFlushScheduled = false;
        }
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
        // Düşük gecikmeli HID QoS ayarı
        BluetoothHidDeviceAppQosSettings outQos = new BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800,
            9,
            0,
            11250,
            BluetoothHidDeviceAppQosSettings.MAX
        );
        try {
            hidDevice.registerApp(sdp, null, outQos, executor, hidCallback);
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
        synchronized (mouseLock) {
            pendingMouseDx = 0;
            pendingMouseDy = 0;
            pendingMouseWheel = 0;
            mouseFlushScheduled = false;
        }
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
