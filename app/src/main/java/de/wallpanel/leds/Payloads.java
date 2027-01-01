package de.wallpanel.leds;

import java.util.Locale;

/** MQTT payloads and Home Assistant discovery documents. No Android dependencies. */
public final class Payloads {
    private Payloads() {}

    public static Boolean parseOnOff(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "on", "o", "1", "true", "an", "ein" -> true;
            case "off", "c", "0", "false", "aus" -> false;
            default -> null;
        };
    }

    public static Led ledFromSetTopic(String topic) {
        if (topic == null) {
            return null;
        }
        for (Led led : Led.values()) {
            if (topic.endsWith("/led/" + led.wire + "/set")) {
                return led;
            }
        }
        return null;
    }

    public static String commandTopic(String prefix, Led led) {
        return prefix + "/led/" + led.wire + "/set";
    }

    public static String stateTopic(String prefix, Led led) {
        return prefix + "/led/" + led.wire + "/state";
    }

    public static String availabilityTopic(String prefix) {
        return prefix + "/status";
    }

    public static String discoveryTopic(Led led) {
        return "homeassistant/light/" + led.objectId + "/config";
    }

    public static String statePayload(boolean on) {
        return on ? "ON" : "OFF";
    }

    public static String normalizePrefix(String raw) {
        if (raw == null) {
            return "wallpanel";
        }
        String prefix = raw.trim();
        while (prefix.startsWith("/")) {
            prefix = prefix.substring(1);
        }
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        if (prefix.isEmpty() || prefix.indexOf('+') >= 0 || prefix.indexOf('#') >= 0 || prefix.indexOf(' ') >= 0) {
            return "wallpanel";
        }
        return prefix;
    }

    public static String discovery(String prefix, Led led, String version) {
        return "{"
                + "\"name\":" + js(led.label)
                + ",\"unique_id\":" + js("rk3566_" + led.objectId)
                + ",\"object_id\":" + js(led.objectId)
                + ",\"command_topic\":" + js(commandTopic(prefix, led))
                + ",\"state_topic\":" + js(stateTopic(prefix, led))
                + ",\"availability_topic\":" + js(availabilityTopic(prefix))
                + ",\"payload_on\":\"ON\""
                + ",\"payload_off\":\"OFF\""
                + ",\"state_on\":\"ON\""
                + ",\"state_off\":\"OFF\""
                + ",\"payload_available\":\"online\""
                + ",\"payload_not_available\":\"offline\""
                + ",\"qos\":1"
                + ",\"retain\":true"
                + ",\"icon\":\"mdi:led-on\""
                + ",\"device\":{"
                + "\"identifiers\":[\"rk3566-wallpanel-leds\"]"
                + ",\"name\":\"Wallpanel LEDs\""
                + ",\"model\":\"rk3566\""
                + ",\"manufacturer\":\"Rockchip\""
                + ",\"sw_version\":" + js(version)
                + "}}";
    }

    static String js(String s) {
        StringBuilder out = new StringBuilder(s.length() + 2);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                default -> out.append(c);
            }
        }
        out.append('"');
        return out.toString();
    }
}
