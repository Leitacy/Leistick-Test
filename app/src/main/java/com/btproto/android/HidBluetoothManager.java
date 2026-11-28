package com.btproto.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import com.btproto.core.BluetoothTransport;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bluetooth HID (Klavye + Medya Kumandası) taşıma katmanı.
 * Android 9 (API 28) ve üzeri cihazlarda çalışır.
 */
public class HidBluetoothManager implements BluetoothTransport {

    public interface RegistrationListener {
        void onRegistrationChanged(boolean registered);
    }

    private static final int REPORT_ID_KEYBOARD = 1;
    private static final int REPORT_ID_CONSUMER = 2;
    private static final int WRITE_QUEUE_CAPACITY = 256;
    private static final long TAP_DURATION_MS = 25L;
    private static final int ANY_GENERATION = -1;

    private static final byte[] EMPTY_KEYBOARD_REPORT = new byte[8];
    private static final byte[] EMPTY_CONSUMER_REPORT = new byte[2];

    private static final byte[] HID_REPORT_DESCRIPTOR = new byte[]{
            // --- Report ID 1: Klavye ---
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

            // --- Report ID 2: Medya / TV Kumandası (Consumer Control) ---
            (byte) 0x05, (byte) 0x0C,
            (byte) 0x09, (byte) 0x01,
            (byte) 0xA1, (byte) 0x01,
            (byte) 0x85, (byte) REPORT_ID_CONSUMER,
            (byte) 0x15, (byte) 0x00,
            (byte) 0x26, (byte) 0xFF, 0x03,
            (byte) 0x19, (byte) 0x00,
            (byte) 0x2A, (byte) 0xFF, 0x03,
            (byte) 0x75, (byte) 0x10,
            (byte) 0x95, (byte) 0x01,
            (byte) 0x81, (byte) 0x00,
            (byte) 0xC0
    };

    private static final Map<String, Byte> KEY_CODES = new HashMap<>();
    private static final Map<String, Integer> MEDIA_CODES = new HashMap<>();

    static {
        for (char c = 'A'; c <= 'Z'; c++) {
            KEY_CODES.put(String.valueOf(c), (byte) (0x04 + (c - 'A')));
        }
        for (char c = '1'; c <= '9'; c++) {
            KEY_CODES.put(String.valueOf(c), (byte) (0x1E + (c - '1')));
        }
        KEY_CODES.put("0", (byte) 0x27);
        KEY_CODES.put("ENTER", (byte) 0x28);
        KEY_CODES.put("ESC", (byte) 0x29);
        KEY_CODES.put("BACKSPACE", (byte) 0x2A);
        KEY_CODES.put("TAB", (byte) 0x2B);
        KEY_CODES.put("SPACE", (byte) 0x2C);
        KEY_CODES.put("F5", (byte) 0x3E);
        KEY_CODES.put("F11", (byte) 0x44);
        KEY_CODES.put("RIGHT", (byte) 0x4F);
        KEY_CODES.put("LEFT", (byte) 0x50);
        KEY_CODES.put("DOWN", (byte) 0x51);
        KEY_CODES.put("UP", (byte) 0x52);
        KEY_CODES.put("PAGE_UP", (byte) 0x4B);
        KEY_CODES.put("PAGE_DOWN", (byte) 0x4E);

        MEDIA_CODES.put("POWER", 0x0030);
        MEDIA_CODES.put("MENU", 0x0040);
        MEDIA_CODES.put("NEXT", 0x00B5);
        MEDIA_CODES.put("PREV", 0x00B6);
        MEDIA_CODES.put("STOP", 0x00B7);
        MEDIA_CODES.put("PLAY_PAUSE", 0x00CD);
        MEDIA_CODES.put("MUTE", 0x00E2);
        MEDIA_CODES.put("VOL_UP", 0x00E9);
        MEDIA_CODES.put("VOL_DOWN", 0x00EA);
        MEDIA_CODES.put("HOME", 0x0223);
        MEDIA_CODES.put("BACK", 0x0224);
    }

    private final Context appContext;
    private final BluetoothAdapter adapter;
    private final BlockingQueue<byte[]> writeQueue = new ArrayBlockingQueue<>(WRITE_QUEUE_CAPACITY);
    private final ExecutorService callbackExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BT-HID-Callback");
        t.setDaemon(true);
        return t;
    });

    private final Object stateLock = new Object();

    private volatile Listener listener;
    private volatile RegistrationListener registrationListener;
    private volatile State state = State.DISCONNECTED;
    private volatile boolean released = false;
    private volatile boolean appRegistered = false;
    private volatile int generation = 0;
    private volatile String connectedAddress;

    // guarded by stateLock
    private BluetoothHidDevice hidDevice;
    private boolean proxyRequested = false;
    private BluetoothDevice targetDevice;
    private Thread writerThread;

    public HidBluetoothManager(Context context) {
        this.appContext = Objects.requireNonNull(context, "context null olamaz").getApplicationContext();
        BluetoothManager manager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = (manager != null) ? manager.getAdapter() : null;
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    public void setRegistrationListener(RegistrationListener listener) {
        this.registrationListener = listener;
    }

    public boolean isRegistered() {
        return appRegistered;
    }

    /** HID moduna geçildiğinde servisi önceden kaydeder (eşleştirme için görünür yapar). */
    @SuppressLint({"MissingPermission", "NewApi"})
    public void prepare() {
        if (released || !isSupported() || adapter == null || !adapter.isEnabled() || !hasConnectPermission()) {
            return;
        }
        BluetoothHidDevice existingHid = null;
        boolean shouldRequestProxy = false;

        synchronized (stateLock) {
            if (appRegistered) return;
            if (hidDevice != null) {
                existingHid = hidDevice;
            } else if (!proxyRequested) {
                proxyRequested = true;
                shouldRequestProxy = true;
            }
        }

        if (existingHid != null) {
            registerHidApp(existingHid);
        } else if (shouldRequestProxy) {
            boolean ok = adapter.getProfileProxy(appContext, createProfileListener(), BluetoothProfile.HID_DEVICE);
            if (!ok) {
                synchronized (stateLock) {
                    proxyRequested = false;
                }
            }
        }
    }

    /** Seri (SPP) moda dönüldüğünde HID servisini geçici olarak askıya alır. */
    @SuppressLint({"MissingPermission", "NewApi"})
    public void suspend() {
        disconnect();
        BluetoothHidDevice activeHid;
        synchronized (stateLock) {
            activeHid = hidDevice;
            appRegistered = false;
        }
        if (isSupported() && activeHid != null && hasConnectPermission()) {
            try {
                activeHid.unregisterApp();
            } catch (RuntimeException ignored) {
            }
        }
        notifyRegistration(false);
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

    @Override
    @SuppressLint({"MissingPermission", "NewApi"})
    public void connect(String address) {
        if (released) return;

        if (!isSupported()) {
            notifyError(ErrorCode.ADAPTER_UNAVAILABLE, "Bluetooth HID için Android 9 (API 28) veya üzeri gerekir.");
            return;
        }
        if (adapter == null) {
            notifyError(ErrorCode.ADAPTER_UNAVAILABLE, "Cihazda Bluetooth donanımı bulunamadı.");
            return;
        }
        if (!adapter.isEnabled()) {
            notifyError(ErrorCode.BLUETOOTH_DISABLED, "Bluetooth kapalı.");
            return;
        }
        if (!hasConnectPermission()) {
            notifyError(ErrorCode.PERMISSION_DENIED, "BLUETOOTH_CONNECT izni verilmedi.");
            return;
        }
        if (address == null || !BluetoothAdapter.checkBluetoothAddress(address)) {
            notifyError(ErrorCode.INVALID_ADDRESS, "Geçersiz MAC adresi.");
            return;
        }

        final BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(address);
        } catch (IllegalArgumentException e) {
            notifyError(ErrorCode.INVALID_ADDRESS, "Geçersiz MAC adresi.");
            return;
        }

        boolean shouldConnectNow = false;
        boolean shouldRegisterExisting = false;
        boolean shouldRequestProxy = false;
        BluetoothHidDevice readyHid = null;

        synchronized (stateLock) {
            if (state != State.DISCONNECTED) {
                notifyError(ErrorCode.INVALID_STATE, "Zaten bağlı veya bağlanıyor/kapanıyor.");
                return;
            }
            state = State.CONNECTING;
            connectedAddress = address;
            targetDevice = device;
            generation++;

            if (hidDevice != null && appRegistered) {
                shouldConnectNow = true;
                readyHid = hidDevice;
            } else if (hidDevice != null) {
                shouldRegisterExisting = true;
                readyHid = hidDevice;
            } else if (!proxyRequested) {
                proxyRequested = true;
                shouldRequestProxy = true;
            }
        }

        notifyState(State.CONNECTING);

        if (shouldConnectNow) {
            initiateHidConnect(readyHid, device);
        } else if (shouldRegisterExisting) {
            registerHidApp(readyHid);
        } else if (shouldRequestProxy) {
            boolean ok = adapter.getProfileProxy(appContext, createProfileListener(), BluetoothProfile.HID_DEVICE);
            if (!ok) {
                synchronized (stateLock) {
                    proxyRequested = false;
                }
                teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.CONNECTION_FAILED,
                        "HID profili başlatılamadı.");
            }
        }
    }

    @Override
    public boolean send(byte[] data) {
        if (data == null || data.length == 0) return false;
        if (state != State.CONNECTED) {
            notifyError(ErrorCode.NOT_CONNECTED, "HID bağlı değil, komut gönderilemedi.");
            return false;
        }
        byte[] copy = Arrays.copyOf(data, data.length);
        boolean queued = writeQueue.offer(copy);
        if (!queued) {
            notifyError(ErrorCode.QUEUE_FULL, "HID gönderim kuyruğu dolu.");
        }
        return queued;
    }

    @Override
    public void disconnect() {
        teardown(ANY_GENERATION, DisconnectReason.USER_REQUESTED, null, "Kullanıcı HID bağlantısını kesti.");
    }

    @Override
    @SuppressLint({"MissingPermission", "NewApi"})
    public void release() {
        released = true;
        listener = null;
        registrationListener = null;
        disconnect();

        BluetoothHidDevice toClose;
        synchronized (stateLock) {
            toClose = hidDevice;
            hidDevice = null;
            appRegistered = false;
            proxyRequested = false;
        }

        if (isSupported() && toClose != null) {
            try {
                if (hasConnectPermission()) {
                    toClose.unregisterApp();
                }
            } catch (RuntimeException ignored) {
            }
            if (adapter != null) {
                try {
                    adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, toClose);
                } catch (RuntimeException ignored) {
                }
            }
        }
        callbackExecutor.shutdownNow();
    }

    // ------------------------------------------------------------------
    // HID Profil Yaşam Döngüsü (API 28+)
    // ------------------------------------------------------------------

    @SuppressLint({"MissingPermission", "NewApi"})
    private void registerHidApp(BluetoothHidDevice hid) {
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "LeiStick Remote",
                "LeiStick Klavye & Medya Kumandası",
                "LeiStick",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                HID_REPORT_DESCRIPTOR
        );
        try {
            boolean ok = hid.registerApp(sdp, null, null, callbackExecutor, createHidCallback());
            if (!ok) {
                notifyRegistration(false);
                if (state == State.CONNECTING) {
                    teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.CONNECTION_FAILED,
                            "HID servisi kaydedilemedi.");
                }
            }
        } catch (SecurityException e) {
            notifyRegistration(false);
            if (state == State.CONNECTING) {
                teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.PERMISSION_DENIED,
                        "HID kaydı için izin reddedildi.");
            }
        }
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    private BluetoothProfile.ServiceListener createProfileListener() {
        return new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile != BluetoothProfile.HID_DEVICE) return;
                BluetoothHidDevice hid = (BluetoothHidDevice) proxy;

                if (released) {
                    adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
                    return;
                }

                synchronized (stateLock) {
                    hidDevice = hid;
                }
                registerHidApp(hid);
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile != BluetoothProfile.HID_DEVICE) return;
                synchronized (stateLock) {
                    hidDevice = null;
                    appRegistered = false;
                    proxyRequested = false;
                }
                notifyRegistration(false);
                teardown(ANY_GENERATION, DisconnectReason.CONNECTION_LOST, ErrorCode.CONNECTION_LOST,
                        "Sistem HID servisi kapandı.");
            }
        };
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    private BluetoothHidDevice.Callback createHidCallback() {
        return new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                BluetoothHidDevice hid;
                BluetoothDevice pendingTarget = null;

                synchronized (stateLock) {
                    appRegistered = registered;
                    hid = hidDevice;
                    if (registered && state == State.CONNECTING && targetDevice != null) {
                        pendingTarget = targetDevice;
                    }
                }
                notifyRegistration(registered);

                if (!registered) {
                    teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.CONNECTION_LOST,
                            "HID uygulaması sistem tarafından kaldırıldı.");
                    return;
                }

                if (hid != null && pendingTarget != null) {
                    initiateHidConnect(hid, pendingTarget);
                }
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int newState) {
                if (device == null) return;

                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    final int gen;
                    final BluetoothHidDevice activeHid;
                    synchronized (stateLock) {
                        if (released) return;
                        if (state == State.CONNECTED) return;

                        targetDevice = device;
                        connectedAddress = device.getAddress();
                        state = State.CONNECTED;
                        gen = ++generation;
                        activeHid = hidDevice;
                        writeQueue.clear();
                        Thread w = new Thread(() -> writeLoop(gen, activeHid, device),
                                "BT-HID-Writer-" + device.getAddress());
                        writerThread = w;
                        w.start();
                    }
                    notifyState(State.CONNECTED);
                    notifyConnected(safeName(device, device.getAddress()), device.getAddress());

                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    boolean wasConnecting;
                    int currentGen;
                    synchronized (stateLock) {
                        if (targetDevice == null || !device.getAddress().equals(targetDevice.getAddress())) {
                            return;
                        }
                        wasConnecting = (state == State.CONNECTING);
                        currentGen = generation;
                    }
                    if (wasConnecting) {
                        teardown(currentGen, DisconnectReason.ERROR, ErrorCode.CONNECTION_FAILED,
                                "Karşı cihaz HID bağlantısını reddetti.");
                    } else {
                        teardown(currentGen, DisconnectReason.REMOTE_CLOSED, ErrorCode.CONNECTION_LOST,
                                "Karşı cihaz HID bağlantısını kapattı.");
                    }
                }
            }
        };
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    private void initiateHidConnect(BluetoothHidDevice hid, BluetoothDevice device) {
        try {
            boolean started = hid.connect(device);
            if (!started) {
                teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.CONNECTION_FAILED,
                        "HID bağlantısı başlatılamadı (cihazı yeniden eşleştirmeniz gerekebilir).");
            }
        } catch (SecurityException e) {
            teardown(ANY_GENERATION, DisconnectReason.ERROR, ErrorCode.PERMISSION_DENIED,
                    "Bluetooth izni geri alındı.");
        }
    }

    // ------------------------------------------------------------------
    // Yazma Döngüsü ve Komut Çözümleme
    // ------------------------------------------------------------------

    @SuppressLint({"MissingPermission", "NewApi"})
    private void writeLoop(final int gen, final BluetoothHidDevice hid, final BluetoothDevice device) {
        while (gen == generation && !Thread.currentThread().isInterrupted()) {
            try {
                byte[] payload = writeQueue.take();
                if (gen != generation) break;

                String cmd = new String(payload, StandardCharsets.UTF_8).trim();
                long startNs = System.nanoTime();
                boolean ok = dispatchCommand(hid, device, cmd);
                long durationMicros = (System.nanoTime() - startNs) / 1000L;

                if (ok) {
                    notifySendComplete(payload.length, durationMicros);
                } else {
                    notifyError(ErrorCode.WRITE_FAILED, "Bilinmeyen veya gönderilemeyen HID komutu: " + cmd);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (SecurityException e) {
                teardown(gen, DisconnectReason.ERROR, ErrorCode.PERMISSION_DENIED,
                        "HID yazma izni geri alındı.");
                break;
            }
        }
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    private boolean dispatchCommand(BluetoothHidDevice hid, BluetoothDevice device, String rawCmd)
            throws InterruptedException {
        if (rawCmd.isEmpty() || hid == null) return false;

        int sep = rawCmd.indexOf(':');
        String type = (sep > 0) ? rawCmd.substring(0, sep).toUpperCase(Locale.US) : "KEY";
        String value = (sep > 0) ? rawCmd.substring(sep + 1).toUpperCase(Locale.US) : rawCmd.toUpperCase(Locale.US);

        switch (type) {
            case "KEY": {
                byte[] report = buildKeyboardReport(value);
                if (report == null) return false;
                boolean down = hid.sendReport(device, REPORT_ID_KEYBOARD, report);
                Thread.sleep(TAP_DURATION_MS);
                boolean up = hid.sendReport(device, REPORT_ID_KEYBOARD, EMPTY_KEYBOARD_REPORT);
                return down && up;
            }
            case "KEYDOWN": {
                byte[] report = buildKeyboardReport(value);
                return report != null && hid.sendReport(device, REPORT_ID_KEYBOARD, report);
            }
            case "KEYUP":
                return hid.sendReport(device, REPORT_ID_KEYBOARD, EMPTY_KEYBOARD_REPORT);

            case "MEDIA": {
                byte[] report = buildConsumerReport(value);
                if (report == null) return false;
                boolean down = hid.sendReport(device, REPORT_ID_CONSUMER, report);
                Thread.sleep(TAP_DURATION_MS);
                boolean up = hid.sendReport(device, REPORT_ID_CONSUMER, EMPTY_CONSUMER_REPORT);
                return down && up;
            }
            case "MEDIADOWN": {
                byte[] report = buildConsumerReport(value);
                return report != null && hid.sendReport(device, REPORT_ID_CONSUMER, report);
            }
            case "MEDIAUP":
                return hid.sendReport(device, REPORT_ID_CONSUMER, EMPTY_CONSUMER_REPORT);

            default:
                return false;
        }
    }

    private byte[] buildKeyboardReport(String expr) {
        byte modifier = 0;
        byte keyCode = 0;

        String[] parts = expr.split("\\+");
        for (String part : parts) {
            String token = part.trim();
            switch (token) {
                case "CTRL":  modifier |= 0x01; break;
                case "SHIFT": modifier |= 0x02; break;
                case "ALT":   modifier |= 0x04; break;
                case "WIN":
                case "META":  modifier |= 0x08; break;
                default:
                    Byte code = KEY_CODES.get(token);
                    if (code != null) keyCode = code;
                    break;
            }
        }
        if (modifier == 0 && keyCode == 0) return null;
        return new byte[]{modifier, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00};
    }

    private byte[] buildConsumerReport(String name) {
        Integer usage = MEDIA_CODES.get(name.trim());
        if (usage == null) return null;
        return new byte[]{(byte) (usage & 0xFF), (byte) ((usage >> 8) & 0xFF)};
    }

    // ------------------------------------------------------------------
    // Kapatma ve Yardımcılar
    // ------------------------------------------------------------------

    @SuppressLint({"MissingPermission", "NewApi"})
    private void teardown(int expectedGen, DisconnectReason reason, ErrorCode errorCode, String message) {
        BluetoothHidDevice activeHid;
        BluetoothDevice deviceToDisconnect;
        Thread writer;

        synchronized (stateLock) {
            if (expectedGen != ANY_GENERATION && expectedGen != generation) return;
            if (state == State.DISCONNECTED || state == State.DISCONNECTING) return;

            state = State.DISCONNECTING;
            generation++;

            activeHid = hidDevice;
            deviceToDisconnect = targetDevice;
            writer = writerThread;

            targetDevice = null;
            writerThread = null;
        }
        notifyState(State.DISCONNECTING);

        writeQueue.clear();
        if (writer != null) writer.interrupt();
        if (isSupported() && activeHid != null && deviceToDisconnect != null && hasConnectPermission()) {
            try {
                activeHid.sendReport(deviceToDisconnect, REPORT_ID_KEYBOARD, EMPTY_KEYBOARD_REPORT);
                activeHid.sendReport(deviceToDisconnect, REPORT_ID_CONSUMER, EMPTY_CONSUMER_REPORT);
                activeHid.disconnect(deviceToDisconnect);
            } catch (RuntimeException ignored) {
            }
        }

        synchronized (stateLock) {
            state = State.DISCONNECTED;
            connectedAddress = null;
        }
        notifyState(State.DISCONNECTED);

        if (errorCode != null) notifyError(errorCode, message);
        notifyDisconnected(reason, message);
    }

    @SuppressLint("MissingPermission")
    private String safeName(BluetoothDevice device, String fallback) {
        try {
            String name = device.getName();
            return (name != null && !name.isEmpty()) ? name : fallback;
        } catch (SecurityException e) {
            return fallback;
        }
    }

    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        return appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void notifyRegistration(boolean registered) {
        RegistrationListener l = this.registrationListener;
        if (l != null) l.onRegistrationChanged(registered);
    }

    private void notifyState(State newState) {
        Listener l = this.listener;
        if (l != null) l.onStateChanged(newState);
    }

    private void notifyConnected(String name, String address) {
        Listener l = this.listener;
        if (l != null) l.onConnected(name, address);
    }

    private void notifyDisconnected(DisconnectReason reason, String message) {
        Listener l = this.listener;
        if (l != null) l.onDisconnected(reason, message);
    }

    private void notifySendComplete(int byteCount, long durationMicros) {
        Listener l = this.listener;
        if (l != null) l.onSendComplete(byteCount, durationMicros);
    }

    private void notifyError(ErrorCode code, String message) {
        Listener l = this.listener;
        if (l != null) l.onError(code, message);
    }
}
