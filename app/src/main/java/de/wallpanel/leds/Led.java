package de.wallpanel.leds;

/**
 * Panel LEDs. The driver labels are crossed: the physical red LED is {@code adwgreen}
 * and the physical green LED is {@code adwred}. Topics and names stay with the color
 * the user sees.
 */
public enum Led {
    RED("red", "Rot", "wallpanel_led_rot", "/sys/devices/virtual/adw/adwdev/adwgreen"),
    GREEN("green", "Grün", "wallpanel_led_gruen", "/sys/devices/virtual/adw/adwdev/adwred"),
    BLUE("blue", "Blau", "wallpanel_led_blau", "/sys/devices/virtual/adw/adwdev/adwblue");

    public final String wire;
    public final String label;
    public final String objectId;
    public final String path;

    Led(String wire, String label, String objectId, String path) {
        this.wire = wire;
        this.label = label;
        this.objectId = objectId;
        this.path = path;
    }

    public String prefKey() {
        return "led_" + wire;
    }
}
