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
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class HidBluetoothManager implements BluetoothTransport {

    public interface RegistrationListener {
        void onRegistrationChanged(boolean registered);
    }

    // Doğrudan Native erişim için sabit HID tuş kodları
    public static final byte KEY_A = 0x04;
    public static final byte KEY_B = 0x05;
    public static final byte KEY_C = 0x06;
    public static final byte KEY_D = 0x07;
    public static final byte KEY_E = 0x08;
    public static final byte KEY_F = 0x09;
    public static final byte KEY_Q = 0x14;
    public static final byte KEY_R = 0x15;
    public static final byte KEY_S = 0x16;
    public static final byte KEY_W = 0x1A;
    public static final byte KEY_1 = 0x1E;
    public static final byte KEY_2 = 0x1F;
    public static final byte KEY_3 = 0x20;
    public static final byte KEY_ENTER = 0x28;
    public static final byte KEY_ESC = 0x29;
    public static final byte KEY_TAB = 0x2B;
    public static final byte KEY_SPACE = 0x2C;
    public static final byte KEY_RIGHT = 0x4F;
    public static final byte KEY_LEFT = 0x50;
    public static final byte KEY_DOWN = 0x51;
    public static final byte KEY_UP = 0x52;

    public static final byte MOD_CTRL  = 0x01;
    public static final byte MOD_SHIFT = 0x02;
    public static final byte MOD_ALT   = 0x04;

    public static final byte MOUSE_LEFT   = 0x01;
    public static final byte MOUSE_RIGHT  = 0x02;
    public static final byte MOUSE_MIDDLE = 0x04;

    private static final int REPORT_ID_KEYBOARD = 1;
    private static final int REPORT_ID_CONSUMER = 2;
    private static final int REPORT_ID_MOUSE    = 3;

    // Sabit fare gönderim ritmi (12 ms ≈ 83 Hz — Bluetooth yığınını boğmadan maksimum akıcılık)
    private static final long MOUSE_PACE_MS = 20L;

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
        for (char c = 'A'; c <= 'Z'; c++) KEY_MAP.put(String.valueOf(c), (byte) (0x04 + (c - 'A')));
        for (int i = 1; i <= 9; i++) KEY_MAP.put(String.valueOf(i), (byte) (0x1E + (i - 1)));
        KEY_MAP.put("0", (byte) 0x27);
        KEY_MAP.put("ENTER", KEY_ENTER);
        KEY_MAP.put("ESC", KEY_ESC);
        KEY_MAP.put("BACKSPACE", (byte) 0x2A);
        KEY_MAP.put("TAB", KEY_TAB);
        KEY_MAP.put("SPACE", KEY_SPACE);
        KEY_MAP.put("RIGHT", KEY_RIGHT);
        KEY_MAP.put("LEFT", KEY_LEFT);
        KEY_MAP.put("DOWN", KEY_DOWN);
        KEY_MAP.put("UP", KEY_UP);
        for (int i = 1; i <= 12; i++) KEY_MAP.put("F" + i, (byte) (0x3A + (i - 1)));

        MOD_MAP.put("CTRL", MOD_CTRL);
        MOD_MAP.put("SHIFT", MOD_SHIFT);
        MOD_MAP.put("ALT", MOD_ALT);
        MOD_MAP.put("WIN", (byte) 0x08);

        MEDIA_MAP.put("PLAY_PAUSE", 0x00CD);
        MEDIA_MAP.put("NEXT", 0x00B5);
        MEDIA_MAP.put("PREV", 0x00B6);
        MEDIA_MAP.put("MUTE", 0x00E2);
        MEDIA_MAP.put("VOL_UP", 0x00E9);
        MEDIA_MAP.put("VOL_DOWN", 0x00EA);
        MEDIA_MAP.put("HOME", 0x0223);
        MEDIA_MAP.put("BACK", 0x0224);
    }

    private final Context appContext;
    private final BluetoothAdapter btAdapter;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "BT-HID-Native");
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

    // 6-Key Rollover + Fare butonları
    private final List<Byte> activeKeys = new ArrayList<>(6);
    private byte activeModifiers = 0;
    private byte activeMouseButtons = 0;

    // Sabit ritimli fare biriktirici (Touchpad + Jiroskop ortak kullanır)
    private final Object mouseLock = new Object();
    private float accMouseX = 0f;
    private float accMouseY = 0f;
    private int accWheel = 0;
    private ScheduledFuture<?> mouseTicker;

    public HidBluetoothManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.btAdapter = BluetoothAdapter.getDefaultAdapter();
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    public void setRegistrationListener(RegistrationListener listener) { this.regListener = listener; }
    public boolean isRegistered() { return registered; }
    @Override public void setListener(Listener listener) { this.listener = listener; }
    @Override public State getState() { return state; }
    @Override public String getConnectedAddress() { return connectedAddress; }

    // ------------------------------------------------------------------
    // DOĞRUDAN NATIVE HIZLI API (Sıfır String, Sıfır Gecikme)
    // ------------------------------------------------------------------

    public void setKey(byte keyCode, boolean pressed) {
        if (state != State.CONNECTED || keyCode == 0) return;
        boolean changed = false;
        synchronized (stateLock) {
            if (pressed) {
                if (!activeKeys.contains(keyCode) && activeKeys.size() < 6) {
                    activeKeys.add(keyCode);
                    changed = true;
                }
            } else {
                changed = activeKeys.remove(Byte.valueOf(keyCode));
            }
        }
        if (changed) {
            executor.execute(this::sendCurrentKeyboardReport);
        }
    }

    public void setModifier(byte modMask, boolean pressed) {
        if (state != State.CONNECTED || modMask == 0) return;
        boolean changed;
        synchronized (stateLock) {
            byte next = pressed ? (byte) (activeModifiers | modMask) : (byte) (activeModifiers & ~modMask);
            changed = (next != activeModifiers);
            activeModifiers = next;
        }
        if (changed) {
            executor.execute(this::sendCurrentKeyboardReport);
        }
    }

    public void setMouseButton(byte buttonMask, boolean pressed) {
        if (state != State.CONNECTED || buttonMask == 0) return;
        final byte buttons;
        boolean changed;
        synchronized (stateLock) {
            byte next = pressed ? (byte) (activeMouseButtons | buttonMask) : (byte) (activeMouseButtons & ~buttonMask);
            changed = (next != activeMouseButtons);
            activeMouseButtons = next;
            buttons = activeMouseButtons;
        }
        if (changed) {
            executor.execute(() -> sendMouseReport(buttons, (byte) 0, (byte) 0, (byte) 0));
        }
    }

    /** Touchpad ve Jiroskop burayı çağırır; paketler 83 Hz ritimle birleştirilip gönderilir. */
    public void addMouseDelta(float dx, float dy) {
        if (state != State.CONNECTED) return;
        synchronized (mouseLock) {
            accMouseX += dx;
            accMouseY += dy;
        }
    }

    public void releaseAll() {
        clearAllInputs();
    }

    private void startMouseTicker() {
        stopMouseTicker();
        mouseTicker = executor.scheduleAtFixedRate(this::flushMouseTick,
                MOUSE_PACE_MS, MOUSE_PACE_MS, TimeUnit.MILLISECONDS);
    }

    private void stopMouseTicker() {
        ScheduledFuture<?> f = mouseTicker;
        mouseTicker = null;
        if (f != null) f.cancel(false);
    }

    private void flushMouseTick() {
        if (state != State.CONNECTED) return;
        int ix, iy, iw;
        synchronized (mouseLock) {
            ix = (int) accMouseX;
            iy = (int) accMouseY;
            iw = accWheel;
            if (ix == 0 && iy == 0 && iw == 0) return;
            accMouseX -= ix;
            accMouseY -= iy;
            accWheel = 0;
        }
        byte buttons;
        synchronized (stateLock) {
            buttons = activeMouseButtons;
        }
        sendMouseReport(buttons, clampByte(ix), clampByte(iy), clampByte(iw));
    }

    // ------------------------------------------------------------------
    // BluetoothTransport Yaşam Döngüsü
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    public void prepare() {
        if (!isSupported() || btAdapter == null || !btAdapter.isEnabled() || !hasConnectPermission()) return;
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
            try { hidDevice.unregisterApp(); } catch (RuntimeException ignored) { }
        }
        registered = false;
        notifyReg(false);
    }

    @SuppressLint("MissingPermission")
    public void release() {
        suspend();
        if (btAdapter != null && hidDevice != null) {
            try { btAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice); } catch (RuntimeException ignored) { }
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
            try { hidDevice.disconnect(target); } catch (RuntimeException ignored) { }
        }
        teardown(DisconnectReason.USER_REQUESTED, "Bağlantı kesildi.");
    }

    @Override
    public boolean send(byte[] data) {
        if (state != State.CONNECTED || hidDevice == null || hostDevice == null || data == null) return false;
        final String raw = new String(data, StandardCharsets.UTF_8).trim();
        if (raw.isEmpty()) return false;
        executor.execute(() -> handleStringCommand(raw));
        return true;
    }

    private void handleStringCommand(String raw) {
        String cmd = raw.toUpperCase(Locale.ROOT);
        if (cmd.startsWith("KEYDOWN:")) {
            String t = cmd.substring(8).trim();
            if (MOD_MAP.containsKey(t)) setModifier(MOD_MAP.get(t), true);
            else if (KEY_MAP.containsKey(t)) setKey(KEY_MAP.get(t), true);
        } else if (cmd.startsWith("KEYUP:")) {
            String t = cmd.substring(6).trim();
            if ("ALL".equals(t)) releaseAll();
            else if (MOD_MAP.containsKey(t)) setModifier(MOD_MAP.get(t), false);
            else if (KEY_MAP.containsKey(t)) setKey(KEY_MAP.get(t), false);
        } else if (cmd.startsWith("MEDIA:")) {
            Integer code = MEDIA_MAP.get(cmd.substring(6).trim());
            if (code != null) {
                byte[] press = new byte[] { (byte) (code & 0xFF), (byte) ((code >> 8) & 0xFF) };
                sendRawReport(REPORT_ID_CONSUMER, press);
                executor.schedule(() -> sendRawReport(REPORT_ID_CONSUMER, new byte[] { 0x00, 0x00 }),
                        18, TimeUnit.MILLISECONDS);
            }
        }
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

    private boolean sendMouseReport(byte buttons, byte dx, byte dy, byte wheel) {
        return sendRawReport(REPORT_ID_MOUSE, new byte[] { buttons, dx, dy, wheel });
    }

    @SuppressLint("MissingPermission")
    private boolean sendRawReport(int reportId, byte[] bytes) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || hidDevice == null || hostDevice == null) return false;
        try {
            return hidDevice.sendReport(hostDevice, reportId, bytes);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void clearAllInputs() {
        synchronized (mouseLock) {
            accMouseX = 0f;
            accMouseY = 0f;
            accWheel = 0;
        }
        synchronized (stateLock) {
            activeKeys.clear();
            activeModifiers = 0;
            activeMouseButtons = 0;
        }
        sendRawReport(REPORT_ID_KEYBOARD, new byte[8]);
        sendRawReport(REPORT_ID_MOUSE, new byte[4]);
    }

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
            "LeiStick Native Gamepad HID",
            "Leitacy",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HID_REPORT_DESCRIPTOR
        );
        BluetoothHidDeviceAppQosSettings outQos = new BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX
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
                    startMouseTicker();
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
        stopMouseTicker();
        boolean wasActive;
        synchronized (mouseLock) {
            accMouseX = 0f;
            accMouseY = 0f;
            accWheel = 0;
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

    private void notifyState(State s) { Listener l = listener; if (l != null) l.onStateChanged(s); }
    private void notifyError(ErrorCode c, String m) { Listener l = listener; if (l != null) l.onError(c, m); }
    private void notifyReg(boolean reg) {
        RegistrationListener rl = regListener;
        if (rl != null) mainHandler.post(() -> rl.onRegistrationChanged(reg));
    }
}
