# Wallpanel LEDs

Kleine Android-App für das rk3566-Wallpanel. Sie schaltet die drei LEDs des
Panels (rot, grün, blau) per MQTT und erscheint in Home Assistant von selbst,
sobald die Verbindung steht.

Version 1.1. Broker-Host, Port, Benutzer, Passwort und Topic-Präfix werden in
der App eingetragen. Danach legt Home Assistant die drei Leuchten an. Befehle
sind `ON` und `OFF`.

## Bauen

Voraussetzungen: OpenJDK 17, Android SDK 34, Gradle 8.9.

```bash
./build.sh
```

## Testen

```bash
./gradlew testDebugUnitTest
```

## Installieren

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Scheitert `adb install -r` mit `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, ist die
installierte App mit einem anderen Schlüssel signiert. Dann die App einmal
deinstallieren und neu installieren; die in der App gespeicherten Einstellungen
(MQTT-Zugang) müssen danach neu eingetragen werden.
