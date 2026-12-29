package io.tdmhcore.kiosk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.RemoteException;
import android.util.Log;

import com.sunmi.peripheral.printer.InnerPrinterCallback;
import com.sunmi.peripheral.printer.InnerPrinterManager;
import com.sunmi.peripheral.printer.SunmiPrinterService;

import java.io.IOException;
import java.io.InputStream;

/**
 * Talks to the printer built into the SUNMI terminal.
 *
 * The printer is not reachable from a web page; it is an Android service that
 * an app binds to. This class is the whole of that native part: everything
 * else about the kiosk is the ordinary queuing page running in the WebView.
 */
public class TicketPrinter {

    private static final String TAG = "TDMHPrinter";

    /** 80mm paper: 576 dots across on the T2 family. */
    private static final int PAPER_DOTS = 576;

    private static TicketPrinter instance;

    private final Context context;
    private SunmiPrinterService service;
    private Bitmap logo;
    private volatile String lastError = null;

    private TicketPrinter(Context context) {
        this.context = context.getApplicationContext();
    }

    /** One binding, shared by the kiosk screen and the settings screen. */
    public static synchronized TicketPrinter get(Context c) {
        if (instance == null) instance = new TicketPrinter(c);
        return instance;
    }

    private final InnerPrinterCallback connection = new InnerPrinterCallback() {
        @Override
        protected void onConnected(SunmiPrinterService s) {
            service = s;
            Log.i(TAG, "printer service connected");
        }

        @Override
        protected void onDisconnected() {
            service = null;
            Log.w(TAG, "printer service disconnected");
        }
    };

    public void connect() {
        try {
            InnerPrinterManager.getInstance().bindService(context, connection);
        } catch (Exception e) {
            lastError = "bindService: " + e.getMessage();
            Log.e(TAG, "bindService failed", e);
        }
    }

    public boolean isReady() {
        return service != null;
    }

    public String lastError() {
        return lastError;
    }

    /** Model, serial and firmware, for the hidden settings screen. */
    public String describe() {
        if (service == null) return "Printer service not connected";
        StringBuilder sb = new StringBuilder();
        try { sb.append("Model: ").append(service.getPrinterModal()).append('\n'); } catch (Throwable ignored) {}
        try { sb.append("Serial: ").append(service.getPrinterSerialNo()).append('\n'); } catch (Throwable ignored) {}
        try { sb.append("Firmware: ").append(service.getPrinterVersion()).append('\n'); } catch (Throwable ignored) {}
        try { sb.append("Service: ").append(service.getServiceVersion()); } catch (Throwable ignored) {}
        if (sb.length() == 0) sb.append("Connected, but the printer did not answer.");
        return sb.toString();
    }

    /**
     * Prints one queue ticket. Returns null when it printed, or a message
     * saying what went wrong, which the kiosk page shows to the patient.
     */
    public synchronized String printTicket(Ticket t) {
        SunmiPrinterService p = service;
        if (p == null) {
            connect();                       // the service may have died; try again
            p = service;
            if (p == null) return "Printer is not connected";
        }
        try {
            p.printerInit(null);

            p.setAlignment(1, null);         // centre
            Bitmap mark = logo();
            if (mark != null) p.printBitmap(mark, null);
            p.lineWrap(1, null);

            // the logo already carries the hospital's name
            p.printTextWithFont(rule(), null, 22, null);

            if (t.service != null && !t.service.isEmpty()) {
                p.printTextWithFont(t.service.toUpperCase() + "\n", null, 30, null);
            }

            // The number is drawn rather than typed: the font size the printer
            // accepts tops out well below what a waiting room needs.
            p.printBitmap(numberBitmap(t.number), null);
            p.lineWrap(1, null);

            if (t.window != null && !t.window.isEmpty()) {
                p.printTextWithFont("Proceed to " + t.window + "\n", null, 26, null);
            }
            p.printTextWithFont(rule(), null, 22, null);

            p.printTextWithFont(t.issued + "\n", null, 24, null);
            p.lineWrap(1, null);
            p.printTextWithFont("Please keep this ticket until\n", null, 22, null);
            p.printTextWithFont("your transaction is finished.\n", null, 22, null);
            p.printTextWithFont("Watch the screen and listen\n", null, 22, null);
            p.printTextWithFont("for your number.\n", null, 22, null);

            p.lineWrap(3, null);
            cut(p);
            lastError = null;
            return null;
        } catch (RemoteException e) {
            lastError = e.getMessage();
            Log.e(TAG, "print failed", e);
            service = null;                  // force a rebind next time
            return "Printer error: " + e.getMessage();
        } catch (Throwable e) {
            lastError = String.valueOf(e.getMessage());
            Log.e(TAG, "print failed", e);
            return "Printer error: " + e.getMessage();
        }
    }

    /** A test slip for the settings screen. */
    public String printTest() {
        Ticket t = new Ticket();
        t.number = "TEST01";
        t.service = "Printer test";
        t.issued = new java.text.SimpleDateFormat("MMM d, yyyy  h:mm a",
                java.util.Locale.ENGLISH).format(new java.util.Date());
        return printTicket(t);
    }

    private void cut(SunmiPrinterService p) {
        try {
            p.cutPaper(null);
        } catch (Throwable first) {
            try {   // ESC/POS partial cut — GS V 66 0
                p.sendRAWData(new byte[]{0x1D, 0x56, 0x42, 0x00}, null);
            } catch (Throwable e) {
                Log.w(TAG, "cut failed", e);
            }
        }
    }

    private String rule() {
        return "--------------------------------\n";
    }

    private Bitmap logo() {
        if (logo != null) return logo;
        InputStream in = null;
        try {
            in = context.getAssets().open("logo_print.png");
            logo = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            Log.w(TAG, "no print logo", e);
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
        return logo;
    }

    /**
     * Draws the queue number as large as the paper allows, in a box, so it
     * can be read from a seat across the room.
     */
    private Bitmap numberBitmap(String number) {
        final int height = 170;
        Bitmap bmp = Bitmap.createBitmap(PAPER_DOTS, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.WHITE);

        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setColor(Color.BLACK);
        box.setStyle(Paint.Style.STROKE);
        box.setStrokeWidth(5);
        canvas.drawRect(14, 10, PAPER_DOTS - 14, height - 10, box);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.BLACK);
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);

        // shrink to fit, so a long number never runs off the paper
        float size = 128;
        text.setTextSize(size);
        float max = PAPER_DOTS - 70;
        while (text.measureText(number) > max && size > 28) {
            size -= 4;
            text.setTextSize(size);
        }

        Paint.FontMetrics fm = text.getFontMetrics();
        float baseline = (height - (fm.ascent + fm.descent)) / 2f;
        canvas.drawText(number, PAPER_DOTS / 2f, baseline, text);
        return bmp;
    }

    /** What the kiosk page hands over for one ticket. */
    public static class Ticket {
        public String number = "";
        public String service = "";
        public String window = "";
        public String issued = "";
    }
}
