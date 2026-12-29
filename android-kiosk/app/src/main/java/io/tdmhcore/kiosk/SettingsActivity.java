package io.tdmhcore.kiosk;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** Hidden behind seven corner taps and a PIN: for the technician, not the patient. */
public class SettingsActivity extends AppCompatActivity {

    private TicketPrinter printer;
    private Config config;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_settings);
        setTitle(R.string.settings_title);

        config = new Config(this);
        printer = TicketPrinter.get(this);
        printer.connect();

        EditText url = findViewById(R.id.url);
        EditText pin = findViewById(R.id.pin);
        CheckBox printing = findViewById(R.id.printing);
        status = findViewById(R.id.status);

        url.setText(config.url());
        pin.setText(config.pin());
        printing.setChecked(config.printingOn());

        ((Button) findViewById(R.id.save)).setOnClickListener(v -> {
            config.setUrl(url.getText().toString());
            String p = pin.getText().toString().trim();
            if (p.length() >= 4) config.setPin(p);
            config.setPrintingOn(printing.isChecked());
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
            finish();
        });

        ((Button) findViewById(R.id.test)).setOnClickListener(v -> {
            String err = printer.printTest();
            Toast.makeText(this, err == null ? getString(R.string.printed) : err,
                    Toast.LENGTH_LONG).show();
            refresh();
        });

        ((Button) findViewById(R.id.close)).setOnClickListener(v -> finish());

        new Handler(Looper.getMainLooper()).postDelayed(this::refresh, 900);
    }

    private void refresh() {
        status.setText(printer.isReady()
                ? printer.describe()
                : getString(R.string.printer_missing));
    }

}
