package de.wallpanel.leds;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "leds";
    public static final String DEFAULT_HOST = "192.168.1.15";
    public static final int DEFAULT_PORT = 1883;
    public static final String DEFAULT_PREFIX = "wallpanel";

    private Prefs() {}

    public static final class Config {
        public final String host;
        public final int port;
        public final String user;
        public final String password;
        public final String prefix;

        public Config(String host, int port, String user, String password, String prefix) {
            this.host = host;
            this.port = port;
            this.user = user;
            this.password = password;
            this.prefix = prefix;
        }
    }

    private static SharedPreferences sp(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static Config load(Context context) {
        SharedPreferences p = sp(context);
        return new Config(
                p.getString("host", DEFAULT_HOST),
                p.getInt("port", DEFAULT_PORT),
                p.getString("user", ""),
                p.getString("pass", ""),
                normalizePrefix(p.getString("prefix", DEFAULT_PREFIX)));
    }

    public static void save(Context context, Config config) {
        sp(context).edit()
                .putString("host", config.host.trim())
                .putInt("port", config.port)
                .putString("user", config.user.trim())
                .putString("pass", config.password)
                .putString("prefix", normalizePrefix(config.prefix))
                .commit();
    }

    public static Boolean loadLed(Context context, Led led) {
        String value = sp(context).getString(led.prefKey(), null);
        if (value == null) {
            return null;
        }
        return Payloads.parseOnOff(value);
    }

    public static void saveLed(Context context, Led led, boolean on) {
        sp(context).edit().putString(led.prefKey(), on ? "on" : "off").apply();
    }

    public static String normalizePrefix(String raw) {
        return Payloads.normalizePrefix(raw);
    }
}
