# TDMH Queue Kiosk — SUNMI T2s

Ticket dispenser for the TDMH queuing system. The terminal shows
`tdmhcore.io/q?kiosk=1` full screen and prints a slip on the T2s built-in
80mm printer every time a patient takes a number.

The app is deliberately thin. All the patient sees is the queuing web page,
so services, colours and wording keep coming from `q.html` — **no new APK is
needed when that page changes.** The only thing the app adds is the printer,
which a web page cannot reach on its own, plus the kiosk lockdown.

## Building the APK

No Android Studio needed. The project lives inside the `tdmhcore` repo, under
`android-kiosk/`, and builds itself on GitHub.

1. GitHub → **Actions** → **Kiosk APK** → the newest run → wait ~4 minutes.
2. Download the **tdmh-queue-kiosk-apk** artifact at the bottom of that page.

It runs by itself whenever anything under `android-kiosk/` changes, and never
for an ordinary edit to one of the hospital's pages. You can also start it by
hand: Actions → Kiosk APK → *Run workflow*.

The APK is signed with the standard debug key, which is fine for sideloading
and means there is no keystore to lose. It is not for the Play Store.

## Installing on the T2s

1. On the terminal: **Settings → Security → Unknown sources** (allow the file
   manager or the browser to install).
2. Copy the APK over by USB stick or download it on the terminal itself, then
   tap it to install.
3. Open **TDMH Queue** once.
4. Press the Home key. Android asks which launcher to use — pick **TDMH Queue**
   and **Always**. The terminal now comes back to the queue after a reboot and
   the Home key cannot leave it.

To get out later: seven taps in the **top-left corner** within five seconds,
then the PIN.

## Settings (behind the PIN)

Default PIN **1234** — change it on the first visit.

| Setting | What it does |
|---|---|
| Queue page address | Defaults to `https://tdmhcore.io/q?kiosk=1` |
| Technician PIN | Four digits or more |
| Print a ticket for every number | Turn off to use the terminal as a screen only |
| Test print | Prints a sample slip and shows the printer's model, serial and firmware |

If the printer box says it did not answer, the terminal is either not a SUNMI
device or its printer service is missing — everything else still works, the
patient just gets no paper.

## What gets printed

```
        [ TDMH logo ]
       TAYTAY DOCTORS
   MULTISPECIALTY HOSPITAL
  ------------------------
         LABORATORY
    ┌────────────────┐
    │    LAB007      │     <- drawn as an image, so it is
    └────────────────┘        as large as the paper allows
  ------------------------
     Dec 29, 2026  1:42 PM

  Please keep this ticket until
  your transaction is finished.
  Watch the screen and listen
  for your number.
```

Then it feeds and cuts.

## How the printing is triggered

`app/src/main/assets/bridge.js` is injected into the page after every load. It
watches for the `issue_ticket` call the kiosk already makes, and when a number
comes back it looks up the service name and hands the slip to the printer.

That means **`q.html` needs no change at all**. It also means the page keeps
working normally in an ordinary browser — the script does nothing when the
native bridge is absent.

If you ever want to print from the page explicitly, the app also exposes:

```js
window.tdmhPrint({ number: 'LAB007', service: 'Laboratory' })
```

## Two things to watch on first run

- **First paint.** `q.html` compiles its own JSX in the browser with Babel
  (about 2.8 MB) every time it loads, which is slow on kiosk hardware.
  `qk.html` in this repo is the same page compiled ahead of time — about four
  times faster to first paint, and free of the `?.` / `??` syntax that needs a
  recent WebView. See `tools/` for how it is produced.
- **The printer binding was written against SUNMI's own library**
  (`com.sunmi:printerlibrary:1.0.24`), not hand-copied AIDL files, because the
  AIDL interface differs between SUNMI models and the library picks the right
  one at runtime. The first test print on the actual terminal is still the real
  proof — there is no Android emulator in the loop here.

## Layout

```
app/src/main/
  java/io/tdmhcore/kiosk/
    MainActivity.java     full-screen WebView, hidden corner taps, JS bridge
    TicketPrinter.java    binds the SUNMI printer service, lays out the slip
    SettingsActivity.java URL, PIN, test print, printer status
    Config.java           the handful of stored settings
    BootReceiver.java     restart after a power cut
  assets/
    bridge.js             catches a new ticket and sends it to the printer
    logo_print.png        the TDMH logo, 480 dots wide, dithered for thermal
```
