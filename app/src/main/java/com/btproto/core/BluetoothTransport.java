package com.btproto.core;

/**
 * Bluetooth taşıma katmanı sözleşmesi.
 *
 * <h3>Thread modeli</h3>
 * Tüm {@link Listener} callback'leri arka plan thread'lerinden gelir ve farklı
 * callback'ler farklı thread'lerden çağrılabilir. UI'a dokunmadan önce ana
 * thread'e geçmek uygulayıcının sorumluluğundadır. Listener'lar kısa sürmeli ve
 * bloklamamalıdır; callback içinden {@link #connect}/{@link #disconnect}
 * çağırmak güvenlidir.
 *
 * <h3>Olay sırası</h3>
 * <ul>
 *   <li>Başarılı bağlantı: {@code onStateChanged(CONNECTING)} →
 *       {@code onStateChanged(CONNECTED)} → {@code onConnected}.</li>
 *   <li>Kullanıcı kaynaklı kesme: {@code onStateChanged(DISCONNECTING)} →
 *       {@code onStateChanged(DISCONNECTED)} → {@code onDisconnected(USER_REQUESTED, ...)}.</li>
 *   <li>Beklenmedik kopma veya hata: {@code onStateChanged(DISCONNECTING)} →
 *       {@code onStateChanged(DISCONNECTED)} → {@code onError} →
 *       {@code onDisconnected}. Yani hata her zaman {@code onDisconnected}'tan önce gelir;
 *       aynı olayı iki kez işlememek için uygulama birini "asıl" kabul etmelidir.</li>
 *   <li>Bağlantı kurulamazsa {@code onConnected} hiç çağrılmaz.</li>
 * </ul>
 */
public interface BluetoothTransport extends AutoCloseable {

    enum State {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        DISCONNECTING
    }

    enum ErrorCode {
        ADAPTER_UNAVAILABLE,
        BLUETOOTH_DISABLED,
        PERMISSION_DENIED,
        INVALID_ADDRESS,
        /** connect() DISCONNECTED dışında bir durumda çağrıldı. */
        INVALID_STATE,
        /** send() bağlı değilken çağrıldı. */
        NOT_CONNECTED,
        CONNECTION_FAILED,
        CONNECTION_LOST,
        WRITE_FAILED,
        QUEUE_FULL,
        /** Beklenmeyen çalışma zamanı hatası. */
        INTERNAL_ERROR
    }

    /** Bağlantının neden kapandığı. */
    enum DisconnectReason {
        /** disconnect() veya release() çağrıldı. */
        USER_REQUESTED,
        /** Karşı cihaz bağlantıyı kapattı. */
        REMOTE_CLOSED,
        /** Bağlantı okuma sırasında koptu. */
        CONNECTION_LOST,
        /** Bağlanma, yazma veya beklenmeyen bir hata. */
        ERROR
    }

    /**
     * Callback'ler için varsayılan boş uygulamalar vardır; yalnızca ihtiyacınız
     * olanları geçersiz kılın. Thread modeli için sınıf belgesine bakın.
     */
    interface Listener {
        default void onStateChanged(State newState) {}

        default void onConnected(String deviceName, String address) {}

        /**
         * @param reason  kapanma nedeni (koda göre karar vermek için)
         * @param message insan tarafından okunabilir açıklama (kullanıcıya gösterilebilir)
         */
        default void onDisconnected(DisconnectReason reason, String message) {}

        /**
         * Alıcıya her seferinde yeni bir dizi verilir; alıcı dilediği gibi saklayabilir.
         */
        default void onDataReceived(byte[] data) {}

        /**
         * @param durationMicros yalnızca {@code write + flush} süresi (mikrosaniye).
         *                       Verinin karşı tarafa ulaşma süresi DEĞİLDİR.
         */
        default void onSendComplete(int byteCount, long durationMicros) {}

        default void onError(ErrorCode code, String message) {}
    }

    /** Listener'ı ayarlar; {@code null} bildirimleri durdurur. */
    void setListener(Listener listener);

    /**
     * Asenkron bağlanır. Sonuç {@link Listener#onConnected} (başarı) veya
     * {@link Listener#onError} (başarısızlık) ile bildirilir.
     * Durum DISCONNECTED değilse {@link ErrorCode#INVALID_STATE} bildirilir ve
     * mevcut bağlantı etkilenmez. {@link #release()} sonrası çağrı yok sayılır.
     */
    void connect(String address);

    /**
     * Bağlantıyı keser; devam eden bir bağlanma denemesini de iptal eder.
     * Tekrar çağrılması güvenlidir (idempotent).
     */
    void disconnect();

    /**
     * Veriyi asenkron gönderim kuyruğuna ekler; {@code data} kopyalanır, çağıran
     * diziyi sonra değiştirebilir.
     *
     * @return kuyruğa alındıysa {@code true}. Bağlı değilse
     *         ({@link ErrorCode#NOT_CONNECTED}) veya kuyruk doluysa
     *         ({@link ErrorCode#QUEUE_FULL}) {@code false} döner ve ilgili hata
     *         {@link Listener#onError} ile de bildirilir.
     */
    boolean send(byte[] data);

    State getState();

    default boolean isConnected() {
        return getState() == State.CONNECTED;
    }

    /** Bağlıysa (veya bağlanıyorsa) cihaz adresi, aksi halde {@code null}. */
    String getConnectedAddress();

    /**
     * Arka plan iş parçacıklarını ve kaynakları kalıcı olarak kapatır.
     * Çağrıdan sonra listener temizlenir (artık bildirim gelmez) ve
     * {@link #connect} yok sayılır.
     */
    void release();

    /** try-with-resources için {@link #release()} ile aynıdır. */
    @Override
    default void close() {
        release();
    }
}
