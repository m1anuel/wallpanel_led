package de.wallpanel.leds;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PayloadsTest {
    @Test
    public void parsesOnAndOff() {
        assertEquals(Boolean.TRUE, Payloads.parseOnOff("ON"));
        assertEquals(Boolean.TRUE, Payloads.parseOnOff(" ein "));
        assertEquals(Boolean.FALSE, Payloads.parseOnOff("OFF"));
        assertEquals(Boolean.FALSE, Payloads.parseOnOff("c"));
        assertNull(Payloads.parseOnOff(""));
        assertNull(Payloads.parseOnOff("maybe"));
    }

    @Test
    public void redAndGreenUseTheSwappedDriverFiles() {
        assertEquals("/sys/devices/virtual/adw/adwdev/adwgreen", Led.RED.path);
        assertEquals("/sys/devices/virtual/adw/adwdev/adwred", Led.GREEN.path);
        assertEquals("/sys/devices/virtual/adw/adwdev/adwblue", Led.BLUE.path);
    }

    @Test
    public void mapsSetTopics() {
        assertEquals(Led.RED, Payloads.ledFromSetTopic("wallpanel/led/red/set"));
        assertEquals(Led.GREEN, Payloads.ledFromSetTopic("haus/led/green/set"));
        assertEquals(Led.BLUE, Payloads.ledFromSetTopic("wallpanel/led/blue/set"));
        assertNull(Payloads.ledFromSetTopic("wallpanel/led/red/state"));
    }

    @Test
    public void discoveryUsesCommandAndStateTopics() {
        String json = Payloads.discovery("wallpanel", Led.RED, "1.0");
        assertTrue(json.contains("\"name\":\"Rot\""));
        assertTrue(json.contains("\"command_topic\":\"wallpanel/led/red/set\""));
        assertTrue(json.contains("\"state_topic\":\"wallpanel/led/red/state\""));
        assertTrue(json.contains("\"availability_topic\":\"wallpanel/status\""));
        assertTrue(json.contains("\"unique_id\":\"rk3566_wallpanel_led_rot\""));
        assertTrue(json.contains("\"object_id\":\"wallpanel_led_rot\""));
    }

    @Test
    public void prefixDropsSlashesAndWildcards() {
        assertEquals("wallpanel", Payloads.normalizePrefix("/wallpanel/"));
        assertEquals("wallpanel", Payloads.normalizePrefix("haus/#"));
        assertEquals("wand/leds", Payloads.normalizePrefix("wand/leds"));
    }
}
