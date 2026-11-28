package com.btproto.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import com.btproto.core.BluetoothTransport;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Klasik Bluetooth (RFCOMM/SPP) taşıma katmanı.
 *
 * Tasarım notları:
 *  - Tüm paylaşılan durum tek kilit (stateLock) ile korunur.
 *  - Her bağlantı denemesi bir "generation" numarası alır; eski thread'ler
 *    (iptal edilmiş/kopmuş bağlantılar) yeni bağlantının durumunu bozamaz.
 *  - Bağlanma sırasındaki socket (connectingSocket) kaydedilir, böylece
 *    disconnect() bloklayan connect() çağrısını iptal edebilir.
 *  - Listener çağrıları kilit DIŞINDA yapılır.
 *  - SecurityException ve diğer RuntimeException'lar yakalanır.
 *  - Olay sırası ve thread modeli için {@link BluetoothTransport} belgesine bakın.
 */
public class ClassicBluetoothManager implements BluetoothTransport {

    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int WRITE_QUEUE_CAPACITY = 256;
    private static final int READ_BUFFER_SIZE = 1024;
    private static final int ANY_GENERATION = -1;

    public static class PairedDevice {
        public final String name;
        public final String address;

        public PairedDevice(String name, String address) {
            this.name = name;
            this.address = address;
        }
    }

    private final Context appContext;
    private final BluetoothAdapter adapter;
    private final BlockingQueue<byte[]> writeQueue = new ArrayBlockingQueue<>(WRITE_QUEUE_CAPACITY);

    /** Aşağıdaki "guarded by stateLock" alanları için tek kilit. */
    private final Object stateLock = new Object();

    private volatile Listener listener;
    private volatile State state = State.DISCONNECTED;
    private volatile boolean released = false;
    private volatile int generation = 0;
    private volatile String connectedAddress;

    // guarded by stateLock
    private BluetoothSocket connectingSocket;
    private BluetoothSocket socket;
    private InputStream inputStream;
    private OutputStream outputStream;
    private Thread ioThread;
    private Thread writerThread;

    public ClassicBluetoothManager(Context context) {
        this.appContext = Objects.requireNonNull(context, "context null olamaz").getApplicationContext();
        BluetoothManager manager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = (manager != null) ? manager.getAdapter() : null;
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
    public List<PairedDevice> getPairedDevices() {
        List<PairedDevice> result = new ArrayList<>();
        if (adapter == null || !adapter.isEnabled() || !hasConnectPermission()) {
            return result;
        }
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice device : bonded) {
                    String name = device.getName(); // Binder çağrısı: bir kez al
                    if (name == null || name.isEmpty()) {
                        name = "Bilinmeyen Cihaz";
                    }
                    result.add(new PairedDevice(name, device.getAddress()));
                }
            }
        } catch (SecurityException e) {
            // İzin çalışma sırasında geri alınmış olabilir: boş liste dön.
        }
        return result;
    }

    @Override
    public void connect(String address) {
        if (released) return;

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

        Thread toStart = null;
        synchronized (stateLock) {
            if (state == State.DISCONNECTED) {
                state = State.CONNECTING;
                connectedAddress = address;
                final int gen = ++generation;
                toStart = new Thread(() -> runConnectionAndReadLoop(gen, address), "BT-IO-" + address);
                ioThread = toStart;
            }
        }
        if (toStart == null) {
            notifyError(ErrorCode.INVALID_STATE, "Zaten bağlı veya bağlanıyor/kapanıyor.");
            return;
        }
        notifyState(State.CONNECTING);
        // Thread, CONNECTING bildirimi gittikten sonra başlar: olay sırası korunur.
        toStart.start();
    }

    @Override
    public boolean send(byte[] data) {
        if (data == null || data.length == 0) {
            return false;
        }
        if (state != State.CONNECTED) {
            notifyError(ErrorCode.NOT_CONNECTED, "Bağlı değil, veri gönderilemedi.");
            return false;
        }
        byte[] copy = Arrays.copyOf(data, data.length);
        boolean queued = writeQueue.offer(copy);
        if (!queued) {
            notifyError(ErrorCode.QUEUE_FULL,
                    "Gönderim kuyruğu dolu (" + WRITE_QUEUE_CAPACITY + " paket).");
        }
        return queued;
    }

    @Override
    public void disconnect() {
        teardown(ANY_GENERATION, DisconnectReason.USER_REQUESTED, null, "Kullanıcı bağlantıyı kesti.");
    }

    @Override
    public void release() {
        released = true;
        listener = null;   // release sonrası bildirim gönderilmez
        disconnect();
    }

    // ------------------------------------------------------------------
    // Bağlantı ve okuma döngüsü
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private void runConnectionAndReadLoop(final int gen, final String address) {
        try {
            BluetoothDevice device = adapter.getRemoteDevice(address);

            if (hasScanPermission() && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }

            BluetoothSocket opened = openSocketWithFallback(gen, device);

            final InputStream in;
            final OutputStream out;
            synchronized (stateLock) {
                if (gen != generation || state != State.CONNECTING || released) {
                    closeQuietly(opened);
                    return;
                }
                in = opened.getInputStream();
                out = opened.getOutputStream();
                socket = opened;
                connectingSocket = null;
                inputStream = in;
                outputStream = out;
                state = State.CONNECTED;

                writeQueue.clear();
                Thread w = new Thread(() -> writeLoop(gen, out), "BT-Writer-" + address);
                writerThread = w;
                w.start();
            }
            notifyState(State.CONNECTED);

            notifyConnected(safeName(device, address), address);

            readLoop(gen, in);

        } catch (SecurityException e) {
            teardown(gen, DisconnectReason.ERROR, ErrorCode.PERMISSION_DENIED,
                    "Bluetooth izni geri alındı: " + e.getMessage());
        } catch (IOException e) {
            teardown(gen, DisconnectReason.ERROR, ErrorCode.CONNECTION_FAILED,
                    "Bağlantı kurulamadı: " + e.getMessage());
        } catch (RuntimeException e) {
            teardown(gen, DisconnectReason.ERROR, ErrorCode.INTERNAL_ERROR,
                    "Beklenmeyen hata: " + e);
        }
    }

    @SuppressLint("MissingPermission")
    private BluetoothSocket openSocketWithFallback(int gen, BluetoothDevice device) throws IOException {
        BluetoothSocket primary = null;
        try {
            primary = device.createRfcommSocketToServiceRecord(SPP_UUID);
            registerConnectingSocket(gen, primary);
            primary.connect();
            return primary;
        } catch (IOException primaryError) {
            closeQuietly(primary);
            if (gen != generation) {
                throw primaryError; // iptal edildi, fallback deneme
            }
            BluetoothSocket fallback = null;
            try {
                fallback = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
                registerConnectingSocket(gen, fallback);
                fallback.connect();
                return fallback;
            } catch (IOException fallbackError) {
                closeQuietly(fallback);
                throw fallbackError;
            }
        }
    }

    /** Bağlanma iptal edilebilsin diye socket'i kaydeder; iptal edilmişse fırlatır. */
    private void registerConnectingSocket(int gen, BluetoothSocket s) throws IOException {
        synchronized (stateLock) {
            if (gen != generation || state != State.CONNECTING || released) {
                closeQuietly(s);
                throw new IOException("Bağlantı iptal edildi.");
            }
            connectingSocket = s;
        }
    }

    private void writeLoop(final int gen, final OutputStream os) {
        while (gen == generation && !Thread.currentThread().isInterrupted()) {
            try {
                byte[] payload = writeQueue.take();
                if (gen != generation) {
                    break;
                }
                long startNs = System.nanoTime();
                os.write(payload);
                os.flush();
                long durationMicros = (System.nanoTime() - startNs) / 1000L;

                notifySendComplete(payload.length, durationMicros);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (IOException e) {
                teardown(gen, DisconnectReason.ERROR, ErrorCode.WRITE_FAILED,
                        "Veri gönderilemedi: " + e.getMessage());
                break;
            }
        }
    }

    private void readLoop(final int gen, final InputStream is) {
        byte[] buffer = new byte[READ_BUFFER_SIZE];
        while (gen == generation) {
            try {
                int bytesRead = is.read(buffer);
                if (bytesRead == -1) {
                    teardown(gen, DisconnectReason.REMOTE_CLOSED, ErrorCode.CONNECTION_LOST,
                            "Karşı cihaz bağlantıyı kapattı.");
                    break;
                }
                if (bytesRead > 0) {
                    notifyDataReceived(Arrays.copyOf(buffer, bytesRead));
                }
            } catch (IOException e) {
                // generation değiştiyse bu kasıtlı kapatmadır; teardown zaten sessizce döner.
                teardown(gen, DisconnectReason.CONNECTION_LOST, ErrorCode.CONNECTION_LOST,
                        "Bağlantı koptu: " + e.getMessage());
                break;
            }
        }
    }

    // ------------------------------------------------------------------
    // Kapatma
    // ------------------------------------------------------------------

    /**
     * Tek kapatma yolu. expectedGen eşleşmezse (eski thread) hiçbir şey yapmaz.
     * errorCode null ise hata bildirimi yapılmaz (kullanıcı kaynaklı kapatma).
     */
    private void teardown(int expectedGen, DisconnectReason reason, ErrorCode errorCode, String message) {
        BluetoothSocket pendingSocket;
        BluetoothSocket activeSocket;
        InputStream in;
        OutputStream out;
        Thread writer;

        synchronized (stateLock) {
            if (expectedGen != ANY_GENERATION && expectedGen != generation) return;
            if (state == State.DISCONNECTED || state == State.DISCONNECTING) return;

            state = State.DISCONNECTING;
            generation++; // eski thread'leri geçersiz kıl

            pendingSocket = connectingSocket;
            activeSocket = socket;
            in = inputStream;
            out = outputStream;
            writer = writerThread;

            connectingSocket = null;
            socket = null;
            inputStream = null;
            outputStream = null;
            writerThread = null;
            ioThread = null;
        }
        notifyState(State.DISCONNECTING);

        writeQueue.clear();
        if (writer != null) {
            writer.interrupt();
        }
        // Kapatma, bloklanmış connect()/read()/write() çağrılarını IOException ile uyandırır.
        closeQuietly(in);
        closeQuietly(out);
        closeQuietly(pendingSocket);
        closeQuietly(activeSocket);

        synchronized (stateLock) {
            state = State.DISCONNECTED;
            connectedAddress = null;
        }
        notifyState(State.DISCONNECTED);

        if (errorCode != null) {
            notifyError(errorCode, message);
        }
        notifyDisconnected(reason, message);
    }

    private static void closeQuietly(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    // ------------------------------------------------------------------
    // Yardımcılar
    // ------------------------------------------------------------------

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

    private boolean hasScanPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        return appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED;
    }

    // Listener bildirimleri: asla stateLock altında çağrılmaz.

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

    private void notifyDataReceived(byte[] data) {
        Listener l = this.listener;
        if (l != null) l.onDataReceived(data);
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
