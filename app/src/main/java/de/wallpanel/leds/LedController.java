package de.wallpanel.leds;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.SyncFailedException;

/** Writes the single byte the kernel driver expects: {@code o} on, {@code c} off. */
public final class LedController {
    private LedController() {}

    public static String lastError = "";

    public static boolean write(Led led, boolean on) {
        byte[] data = new byte[] {(byte) (on ? 'o' : 'c')};
        try (FileOutputStream out = new FileOutputStream(led.path)) {
            out.write(data);
            out.flush();
            try {
                out.getFD().sync();
            } catch (SyncFailedException ignored) {
                // sysfs often rejects fsync; the write itself already went out
            }
            lastError = "";
            return true;
        } catch (IOException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            lastError = led.label + ": " + detail;
            return false;
        }
    }
}
