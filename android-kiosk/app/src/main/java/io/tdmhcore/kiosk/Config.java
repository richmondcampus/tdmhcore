package io.tdmhcore.kiosk;

import android.content.Context;
import android.content.SharedPreferences;

/** The few things a technician can change on the terminal itself. */
public class Config {

    public static final String DEFAULT_URL = "https://tdmhcore.io/q?kiosk=1";
    public static final String DEFAULT_PIN = "1234";

    private final SharedPreferences prefs;

    public Config(Context c) {
        prefs = c.getApplicationContext()
                 .getSharedPreferences("kiosk", Context.MODE_PRIVATE);
    }

    public String url() {
        return prefs.getString("url", DEFAULT_URL);
    }

    public void setUrl(String url) {
        prefs.edit().putString("url", url.trim()).apply();
    }

    public String pin() {
        return prefs.getString("pin", DEFAULT_PIN);
    }

    public void setPin(String pin) {
        prefs.edit().putString("pin", pin.trim()).apply();
    }

    public boolean printingOn() {
        return prefs.getBoolean("printing", true);
    }

    public void setPrintingOn(boolean on) {
        prefs.edit().putBoolean("printing", on).apply();
    }
}
