package de.wallpanel.leds;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LedMqttService extends Service {
    public static final String TAG = "WallpanelLeds";
    public static final String ACTION_SET = "de.wallpanel.leds.SET";
    private static final String CHANNEL = "leds";
    private static final int NOTIF_ID = 7;

    public interface Listener {
        void onState(UiState state);
    }

    public static final class UiState {
        public final String status;
        public final String error;
        public final Boolean red;
        public final Boolean green;
        public final Boolean blue;
        public final boolean connected;

        UiState(String status, String error, Boolean red, Boolean green, Boolean blue, boolean connected) {
            this.status = status;
            this.error = error == null ? "" : error;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.connected = connected;
        }

        Boolean value(Led led) {
            return switch (led) {
                case RED -> red;
                case GREEN -> green;
                case BLUE -> blue;
            };
        }
    }

    public final class LocalBinder extends Binder {
        public LedMqttService service() {
            return LedMqttService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "wallpanel-mqtt");
        thread.setDaemon(true);
        return thread;
    });
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Boolean[] known = new Boolean[Led.values().length];

    private MqttAsyncClient client;
    private volatile boolean running;
    private volatile int generation;
    private volatile UiState state = new UiState("Startet", "", null, null, null, false);
    private boolean restored;

    private final MqttCallbackExtended callback = new MqttCallbackExtended() {
        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            io.execute(LedMqttService.this::onConnected);
        }

        @Override
        public void connectionLost(Throwable cause) {
            String detail = cause == null || cause.getMessage() == null
                    ? "Verbindung verloren"
                    : cause.getMessage();
            Log.w(TAG, "connection lost: " + detail);
            io.execute(() -> publishUi("Getrennt", detail, false));
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            String body = new String(message.getPayload(), StandardCharsets.UTF_8);
            Led led = Payloads.ledFromSetTopic(topic);
            Boolean on = Payloads.parseOnOff(body);
            if (led == null || on == null) {
                Log.w(TAG, "ignoriere " + topic + " = " + body);
                return;
            }
            boolean value = on;
            io.execute(() -> apply(led, value));
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createChannel();
        try {
            Notification notification = buildNotification("Starte");
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, notification);
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Vordergrunddienst nicht erlaubt", e);
        }
        io.execute(() -> {
            restoreSaved();
            connectNow();
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_SET.equals(intent.getAction())) {
            queueSet(intent.getStringExtra("color"), intent.getStringExtra("value"));
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        running = false;
        generation++;
        main.removeCallbacksAndMessages(null);
        closeClient();
        io.shutdownNow();
        super.onDestroy();
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
        listener.onState(state);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public UiState state() {
        return state;
    }

    public void reconnect() {
        generation++;
        closeClient();
        io.execute(this::connectNow);
    }

    public void setLed(Led led, boolean on) {
        io.execute(() -> apply(led, on));
    }

    public void setAll(boolean on) {
        io.execute(() -> {
            for (Led led : Led.values()) {
                apply(led, on);
            }
        });
    }

    private void queueSet(String color, String value) {
        if (color == null || value == null) {
            return;
        }
        Led led = switch (color) {
            case "red" -> Led.RED;
            case "green" -> Led.GREEN;
            case "blue" -> Led.BLUE;
            default -> null;
        };
        Boolean on = Payloads.parseOnOff(value);
        if (led != null && on != null) {
            boolean valueOn = on;
            io.execute(() -> apply(led, valueOn));
        }
    }

    private void restoreSaved() {
        if (restored) {
            return;
        }
        restored = true;
        for (Led led : Led.values()) {
            Boolean on = Prefs.loadLed(this, led);
            if (on != null) {
                apply(led, on);
            }
        }
    }

    private void apply(Led led, boolean on) {
        boolean ok = LedController.write(led, on);
        Log.i(TAG, "write " + led.path + " " + (on ? "o" : "c") + " ok=" + ok
                + (ok ? "" : " " + LedController.lastError));
        if (ok) {
            known[led.ordinal()] = on;
            Prefs.saveLed(this, led, on);
            publishState(led, on);
            publishUi(state.status, "", clientConnected());
        } else {
            publishUi(state.status, LedController.lastError, clientConnected());
        }
    }

    private void connectNow() {
        if (!running) {
            return;
        }
        final int gen = generation;
        Prefs.Config cfg = Prefs.load(this);
        if (cfg.host.isEmpty()) {
            publishUi("Kein Broker", "Host fehlt", false);
            return;
        }
        closeClient();
        String uri = "tcp://" + cfg.host + ":" + cfg.port;
        try {
            MqttAsyncClient created = new MqttAsyncClient(uri, clientId(), new MemoryPersistence());
            created.setCallback(callback);
            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(true);
            options.setAutomaticReconnect(true);
            options.setConnectionTimeout(10);
            options.setKeepAliveInterval(30);
            options.setMaxReconnectDelay(30_000);
            options.setWill(
                    Payloads.availabilityTopic(cfg.prefix),
                    "offline".getBytes(StandardCharsets.UTF_8),
                    1,
                    true);
            if (!cfg.user.isEmpty()) {
                options.setUserName(cfg.user);
                options.setPassword(cfg.password.toCharArray());
            }
            client = created;
            publishUi("Verbinde mit " + cfg.host + ":" + cfg.port, "", false);
            created.connect(options).waitForCompletion(15_000);
        } catch (Exception e) {
            if (gen != generation || !running) {
                return;
            }
            Log.w(TAG, "connect failed", e);
            publishUi("Getrennt", explain(e), false);
            scheduleRetry(gen);
        }
    }

    private void onConnected() {
        MqttAsyncClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        Prefs.Config cfg = Prefs.load(this);
        try {
            for (Led led : Led.values()) {
                current.subscribe(Payloads.commandTopic(cfg.prefix, led), 1);
            }
            for (Led led : Led.values()) {
                publish(current, Payloads.discoveryTopic(led), Payloads.discovery(cfg.prefix, led, BuildConfig.VERSION_NAME), true);
            }
            publish(current, Payloads.availabilityTopic(cfg.prefix), "online", true);
            for (Led led : Led.values()) {
                Boolean on = known[led.ordinal()];
                if (on != null) {
                    publish(current, Payloads.stateTopic(cfg.prefix, led), Payloads.statePayload(on), true);
                }
            }
            Log.i(TAG, "MQTT bereit, Präfix " + cfg.prefix);
            publishUi("Verbunden mit " + cfg.host, "", true);
        } catch (Exception e) {
            Log.w(TAG, "setup failed", e);
            publishUi("Verbunden, Einrichtung fehlgeschlagen", explain(e), true);
        }
    }

    private void publishState(Led led, boolean on) {
        MqttAsyncClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        Prefs.Config cfg = Prefs.load(this);
        try {
            publish(current, Payloads.stateTopic(cfg.prefix, led), Payloads.statePayload(on), true);
        } catch (Exception e) {
            Log.w(TAG, "state publish failed", e);
            publishUi(state.status, explain(e), true);
        }
    }

    private void publish(MqttAsyncClient current, String topic, String payload, boolean retain) throws MqttException {
        MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
        message.setQos(1);
        message.setRetained(retain);
        current.publish(topic, message);
    }

    private void scheduleRetry(int gen) {
        main.postDelayed(() -> {
            if (!running || gen != generation) {
                return;
            }
            io.execute(this::connectNow);
        }, 5_000);
    }

    private void publishUi(String status, String error, boolean connected) {
        UiState next = new UiState(status, error, known[0], known[1], known[2], connected);
        state = next;
        String text = status + "\n" + summary();
        if (error != null && !error.isEmpty()) {
            text = text + "\n" + error;
        }
        Notification notification = buildNotification(text);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            try {
                manager.notify(NOTIF_ID, notification);
            } catch (SecurityException e) {
                Log.w(TAG, "notify failed", e);
            }
        }
        main.post(() -> {
            for (Listener listener : listeners) {
                listener.onState(next);
            }
        });
    }

    private String summary() {
        StringBuilder text = new StringBuilder();
        for (Led led : Led.values()) {
            if (text.length() > 0) {
                text.append(", ");
            }
            Boolean on = known[led.ordinal()];
            text.append(led.label).append(' ');
            text.append(on == null ? "—" : (on ? "an" : "aus"));
        }
        return text.toString();
    }

    private boolean clientConnected() {
        MqttAsyncClient current = client;
        return current != null && current.isConnected();
    }

    private void closeClient() {
        MqttAsyncClient current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            current.disconnectForcibly(200, 200, false);
        } catch (Exception ignored) {
        }
        try {
            current.close();
        } catch (Exception ignored) {
        }
    }

    private String clientId() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.isEmpty()) {
            androidId = "panel";
        }
        String suffix = androidId.length() > 12 ? androidId.substring(androidId.length() - 12) : androidId;
        return "wpled-" + suffix;
    }

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, "LED-Steuerung", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("MQTT-Verbindung für die Panel-LEDs");
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Wallpanel LEDs")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setContentIntent(pending)
                .build();
    }

    static String explain(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof MqttException mqtt) {
                int code = mqtt.getReasonCode();
                if (code == 4 || code == 5) {
                    return "Anmeldung abgelehnt. Der Broker verlangt Benutzer und Passwort.";
                }
                String message = mqtt.getMessage() == null ? "" : mqtt.getMessage();
                return "MQTT " + code + (message.isEmpty() ? "" : ": " + message);
            }
            current = current.getCause();
        }
        if (error.getMessage() == null || error.getMessage().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return error.getMessage();
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, LedMqttService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }
}
