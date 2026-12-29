package io.tdmhcore.kiosk;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * The kiosk itself: one full-screen WebView showing the queuing page, plus a
 * bridge the page uses to print. Everything the patient sees is the web app,
 * so the ticket screens can change without a new APK.
 */
public class MainActivity extends AppCompatActivity {

    private WebView web;
    private View offline;
    private TextView offlineText;
    private TicketPrinter printer;
    private Config config;

    private final Handler main = new Handler(Looper.getMainLooper());
    private int cornerTaps = 0;
    private long firstTap = 0;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        config = new Config(this);
        printer = TicketPrinter.get(this);
        printer.connect();

        web = findViewById(R.id.web);
        offline = findViewById(R.id.offline);
        offlineText = findViewById(R.id.offline_text);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setLongClickable(false);
        web.setOnLongClickListener(v -> true);          // no text selection popups
        WebView.setWebContentsDebuggingEnabled(true);

        web.addJavascriptInterface(new Bridge(), "TDMHKiosk");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                inject(view);
                offline.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    showOffline(String.valueOf(error != null ? error.getDescription() : ""));
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;   // the kiosk only ever shows its own page
            }
        });

        findViewById(R.id.corner).setOnClickListener(v -> onCornerTap());
        findViewById(R.id.retry).setOnClickListener(v -> load());

        load();
    }

    private void load() {
        offline.setVisibility(View.GONE);
        web.loadUrl(config.url());
    }

    private void showOffline(String why) {
        offlineText.setText(why == null || why.isEmpty()
                ? getString(R.string.offline_body)
                : getString(R.string.offline_body) + "\n\n" + why);
        offline.setVisibility(View.VISIBLE);
        main.postDelayed(() -> {                 // keep trying by itself
            if (offline.getVisibility() == View.VISIBLE) load();
        }, 15000);
    }

    /** Hands the page the small script that routes new tickets to the printer. */
    private void inject(WebView view) {
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(getAssets().open("bridge.js"), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            view.evaluateJavascript(sb.toString(), null);
        } catch (Exception e) {
            android.util.Log.e("TDMHKiosk", "could not inject bridge.js", e);
        }
    }

    /** Seven taps in the top-left corner within five seconds opens settings. */
    private void onCornerTap() {
        long now = SystemClock.elapsedRealtime();
        if (now - firstTap > 5000) { cornerTaps = 0; firstTap = now; }
        if (++cornerTaps < 7) return;
        cornerTaps = 0;
        askPin();
    }

    private void askPin() {
        EditText in = new EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle(R.string.pin_title)
                .setView(in)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    if (config.pin().equals(in.getText().toString().trim())) {
                        startActivity(new Intent(this, SettingsActivity.class));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        if (!printer.isReady()) printer.connect();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    private void immersive() {
        View d = getWindow().getDecorView();
        d.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onBackPressed() {
        // a patient cannot navigate away from the queue
    }

    /** What the queuing page can call. Runs on a binder thread, not the UI one. */
    private class Bridge {

        @JavascriptInterface
        public String version() {
            return "1.0";
        }

        @JavascriptInterface
        public boolean printerReady() {
            return printer.isReady();
        }

        @JavascriptInterface
        public boolean printingEnabled() {
            return config.printingOn();
        }

        /**
         * Prints one ticket. Returns an empty string when the slip came out,
         * otherwise a short reason the page can show on screen.
         */
        @JavascriptInterface
        public String printTicket(String json) {
            if (!config.printingOn()) return "";
            try {
                JSONObject o = new JSONObject(json);
                TicketPrinter.Ticket t = new TicketPrinter.Ticket();
                t.number  = o.optString("number", "");
                t.service = o.optString("service", "");
                t.window  = o.optString("window", "");
                t.issued  = o.optString("issued", "");
                if (t.number.isEmpty()) return "No number to print";
                String err = printer.printTicket(t);
                return err == null ? "" : err;
            } catch (Exception e) {
                return "Bad ticket data: " + e.getMessage();
            }
        }

        @JavascriptInterface
        public void reload() {
            main.post(MainActivity.this::load);
        }
    }
}
