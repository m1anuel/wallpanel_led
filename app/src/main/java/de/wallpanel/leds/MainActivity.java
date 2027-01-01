package de.wallpanel.leds;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private EditText host;
    private EditText port;
    private EditText user;
    private EditText password;
    private EditText prefix;
    private TextView status;
    private TextView error;
    private CompoundButton red;
    private CompoundButton green;
    private CompoundButton blue;
    private Button battery;
    private boolean updating;
    private LedMqttService service;

    private final LedMqttService.Listener listener = this::render;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((LedMqttService.LocalBinder) binder).service();
            service.addListener(listener);
            handleSetIntent(getIntent());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        host = findViewById(R.id.host);
        port = findViewById(R.id.port);
        user = findViewById(R.id.user);
        password = findViewById(R.id.password);
        prefix = findViewById(R.id.prefix);
        status = findViewById(R.id.status);
        error = findViewById(R.id.error);
        red = findViewById(R.id.red);
        green = findViewById(R.id.green);
        blue = findViewById(R.id.blue);
        battery = findViewById(R.id.battery);
        fillForm(Prefs.load(this));
        red.setOnCheckedChangeListener((button, checked) -> onSwitch(Led.RED, checked));
        green.setOnCheckedChangeListener((button, checked) -> onSwitch(Led.GREEN, checked));
        blue.setOnCheckedChangeListener((button, checked) -> onSwitch(Led.BLUE, checked));
        findViewById(R.id.save).setOnClickListener(v -> saveAndReconnect());
        findViewById(R.id.all_on).setOnClickListener(v -> setAll(true));
        findViewById(R.id.all_off).setOnClickListener(v -> setAll(false));
        battery.setOnClickListener(v -> askBatteryExemption());
        if (needsNotificationPermission()) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            LedMqttService.start(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        LedMqttService.start(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        bindService(new Intent(this, LedMqttService.class), connection, BIND_AUTO_CREATE);
        refreshBatteryButton();
    }

    @Override
    protected void onStop() {
        if (service != null) {
            service.removeListener(listener);
            service = null;
        }
        unbindService(connection);
        super.onStop();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleSetIntent(intent);
    }

    private void fillForm(Prefs.Config config) {
        host.setText(config.host);
        port.setText(Integer.toString(config.port));
        user.setText(config.user);
        password.setText(config.password);
        prefix.setText(config.prefix);
    }

    private void saveAndReconnect() {
        int portNumber;
        try {
            portNumber = Integer.parseInt(port.getText().toString().trim());
        } catch (NumberFormatException e) {
            error.setText("Port ist keine Zahl");
            return;
        }
        if (portNumber < 1 || portNumber > 65535) {
            error.setText("Port muss zwischen 1 und 65535 liegen");
            return;
        }
        String hostText = host.getText().toString().trim();
        if (hostText.isEmpty()) {
            error.setText("Host fehlt");
            return;
        }
        Prefs.save(this, new Prefs.Config(
                hostText,
                portNumber,
                user.getText().toString(),
                password.getText().toString(),
                prefix.getText().toString()));
        if (service != null) {
            service.reconnect();
        } else {
            LedMqttService.start(this);
        }
    }

    private void onSwitch(Led led, boolean checked) {
        if (updating || service == null) {
            return;
        }
        service.setLed(led, checked);
    }

    private void setAll(boolean on) {
        if (service != null) {
            service.setAll(on);
        }
    }

    private void handleSetIntent(Intent intent) {
        if (intent == null || service == null || !LedMqttService.ACTION_SET.equals(intent.getAction())) {
            return;
        }
        String color = intent.getStringExtra("color");
        Boolean on = Payloads.parseOnOff(intent.getStringExtra("value"));
        if (color == null || on == null) {
            return;
        }
        Led led = switch (color) {
            case "red" -> Led.RED;
            case "green" -> Led.GREEN;
            case "blue" -> Led.BLUE;
            default -> null;
        };
        if (led != null) {
            service.setLed(led, on);
        }
        setIntent(new Intent(this, MainActivity.class));
    }

    private void render(LedMqttService.UiState next) {
        updating = true;
        applySwitch(red, Led.RED, next);
        applySwitch(green, Led.GREEN, next);
        applySwitch(blue, Led.BLUE, next);
        updating = false;
        status.setText(next.status);
        error.setText(next.error);
        error.setVisibility(next.error.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void applySwitch(CompoundButton view, Led led, LedMqttService.UiState next) {
        Boolean on = next.value(led);
        view.setText(led.label + ": " + (on == null ? "unbekannt" : (on ? "an" : "aus")));
        boolean checked = on != null && on;
        if (view.isChecked() != checked) {
            view.setChecked(checked);
        }
    }

    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    private void refreshBatteryButton() {
        PowerManager power = getSystemService(PowerManager.class);
        boolean ignored = power != null && power.isIgnoringBatteryOptimizations(getPackageName());
        battery.setVisibility(ignored ? View.GONE : View.VISIBLE);
    }

    private void askBatteryExemption() {
        Intent intent = new Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }
}
