package com.moneylog.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_SAVE = 2, REQ_PERMS = 3, REQ_TREE = 4, REQ_SYNC_NEW = 5, REQ_SYNC_OPEN = 6, REQ_PHOTO = 7, REQ_LOC = 8, REQ_CONTACT = 9, REQ_CONTACT_PERM = 10;
    private File camFile;
    static final String[] LOOKS = {"default", "calc", "notes", "calendar", "wallet", "music"};
    private static WeakReference<MainActivity> current = new WeakReference<>(null);
    private WebView web;
    private ValueCallback<Uri[]> pickCallback;
    private String pendingSave, pendingImport, pendingOpen;
    private boolean pageReady;

    /** Called by the SMS and notification receivers so an open app picks up new payments at once. */
    static void pokeIfOpen() {
        MainActivity a = current.get();
        if (a != null) a.runOnUiThread(a::pull);
    }

    private void bio(boolean ok) { runOnUiThread(() -> web.evaluateJavascript("window.__bioResult && window.__bioResult(" + ok + ")", null)); }

    private void pull() { if (pageReady) web.evaluateJavascript("window.__pull && window.__pull()", null); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = new WeakReference<>(this);
        Store.channels(this);
        Window w = getWindow();
        int bg = isNight() ? Color.parseColor("#0A0D0C") : Color.parseColor("#F1F4F2");
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        w.getDecorView().setBackgroundColor(bg);
        setLightBars(!isNight());

        web = new WebView(this);
        web.setBackgroundColor(bg);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                pageReady = true;
                deliverImport();
                deliverOpen();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pickCallback != null) pickCallback.onReceiveValue(null);
                pickCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                boolean img = false;
                try { for (String t : p.getAcceptTypes()) if (t != null && t.startsWith("image")) img = true; } catch (Exception ignored) { }
                i.setType(img ? "image/*" : "*/*");
                try { startActivityForResult(Intent.createChooser(i, img ? "Choose a photo" : "Choose a MoneyLog backup"), REQ_PICK); }
                catch (Exception e) { pickCallback = null; return false; }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        handleIntent(getIntent());
    }

    @Override protected void onResume() { super.onResume(); current = new WeakReference<>(this); pull(); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

    private void handleIntent(Intent i) {
        if (i == null) return;
        if (i.getStringExtra("open") != null) {
            pendingOpen = i.getStringExtra("qid") == null ? "" : i.getStringExtra("qid");
            deliverOpen();
            return;
        }
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return;
        try { pendingImport = readText(u); deliverImport(); }
        catch (Exception e) { Toast.makeText(this, "Could not read file", Toast.LENGTH_SHORT).show(); }
    }

    private void deliverOpen() {
        if (!pageReady || pendingOpen == null) return;
        web.evaluateJavascript("window.__pull && window.__pull(); window.__openSort && window.__openSort(" + JSONObject.quote(pendingOpen) + ")", null);
        pendingOpen = null;
    }

    private void deliverImport() {
        if (!pageReady || pendingImport == null) return;
        String js = "window.__importText && window.__importText(" + JSONObject.quote(pendingImport) + ")";
        pendingImport = null;
        web.evaluateJavascript(js, null);
    }

    private String readText(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void setLightBars(boolean light) {
        View d = getWindow().getDecorView();
        int f = d.getSystemUiVisibility();
        if (light) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else f &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        d.setSystemUiVisibility(f);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        web.evaluateJavascript("window.__theme && window.__theme()", null);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("(window.__back && window.__back()) ? 1 : 0", v -> {
            if (!"1".equals(v)) finish();
        });
    }

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_PERMS) web.evaluateJavascript("window.__perms && window.__perms()", null);
        if (req == REQ_CONTACT_PERM) { boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED; if (ok) launchContactPick(); else sendContact("{\"err\":\"denied\"}"); }
        if (req == REQ_LOC) { boolean ok = false; for (int r : res) if (r == PackageManager.PERMISSION_GRANTED) ok = true; if (ok) locNow(); else sendLoc(null, "denied"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK) {
            if (pickCallback != null) {
                Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
                pickCallback.onReceiveValue(u == null ? null : new Uri[]{u});
                pickCallback = null;
            }
        } else if (req == REQ_TREE) {
            String js = "null";
            if (res == RESULT_OK && data != null && data.getData() != null) {
                Uri u = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    org.json.JSONObject o = Backup.cfg(this);
                    String name = u.getLastPathSegment(); if (name == null) name = ""; int k = name.lastIndexOf(':'); if (k >= 0) name = name.substring(k + 1);
                    o.put("uri", u.toString()); o.put("name", name.isEmpty() ? "Chosen folder" : name); o.put("on", true);
                    Backup.saveCfg(this, o);
                    js = org.json.JSONObject.quote(o.toString());
                } catch (Exception e) { Toast.makeText(this, "Could not use that folder", Toast.LENGTH_LONG).show(); }
            }
            web.evaluateJavascript("window.__backupFolder && window.__backupFolder(" + js + ")", null);
        } else if (req == REQ_SYNC_NEW || req == REQ_SYNC_OPEN) {
            String js = "null";
            if (res == RESULT_OK && data != null && data.getData() != null) {
                Uri u = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    JSONObject o = new JSONObject().put("uri", u.toString()).put("name", displayName(u)).put("mode", req == REQ_SYNC_NEW ? "new" : "open");
                    Store.write(this, "sync_cfg.json", o.toString());
                    js = JSONObject.quote(o.toString());
                } catch (Exception e) { Toast.makeText(this, "That place can't keep the sync file. Try a folder in Google Drive or another cloud app.", Toast.LENGTH_LONG).show(); }
            }
            web.evaluateJavascript("window.__syncPicked && window.__syncPicked(" + js + ")", null);
        } else if (req == REQ_PHOTO) {
            File shot = new File(new File(getCacheDir(), "share"), "cam-shot.jpg"); // fixed place: still known if Android restarted MoneyLog
            final Uri u = res != RESULT_OK ? null : (data != null && data.getData() != null) ? data.getData() : (shot.exists() && shot.length() > 0 ? Uri.fromFile(shot) : null);
            new Thread(() -> {
                boolean ok = false;
                if (u != null) try {
                    String d = jpegDataUrl(u), tgt = Store.read(this, "photo_target.txt");
                    Store.write(this, "photo_pending.json", new JSONObject().put("target", tgt == null ? "" : tgt).put("data", d).toString());
                    ok = true;
                } catch (Throwable e) { ok = false; }
                final boolean fok = ok;
                runOnUiThread(() -> web.evaluateJavascript(fok ? "window.__photoReady && window.__photoReady()" : "window.__photo && window.__photo(null)", null));
            }).start();
        } else if (req == REQ_CONTACT) {
            final Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) { sendContact("null"); return; }
            new Thread(() -> sendContact(readContact(u))).start();
        } else if (req == REQ_SAVE) {
            if (res == RESULT_OK && data != null && data.getData() != null && pendingSave != null) {
                try (OutputStream o = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    o.write(pendingSave.getBytes(StandardCharsets.UTF_8));
                    Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Could not save file", Toast.LENGTH_LONG).show();
                }
            }
            pendingSave = null;
        }
    }

    private String displayName(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { }
        return "MoneyLog-sync.json";
    }

    /** A receipt photo, made smaller (longest side 1400 px), turned the right way up, as a JPEG data URL. */
    private String jpegDataUrl(Uri u) throws Exception {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(u)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
        int big = Math.max(o.outWidth, o.outHeight), sample = 1;
        while (big / (sample * 2) >= 1400) sample *= 2;
        android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
        o2.inSampleSize = sample;
        android.graphics.Bitmap bm;
        try (InputStream in = getContentResolver().openInputStream(u)) { bm = android.graphics.BitmapFactory.decodeStream(in, null, o2); }
        if (bm == null) throw new Exception("not an image");
        int rot = 0;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            int or = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            rot = or == 6 ? 90 : or == 3 ? 180 : or == 8 ? 270 : 0;
        } catch (Exception ignored) { }
        float sc = Math.min(1f, 1400f / Math.max(bm.getWidth(), bm.getHeight()));
        android.graphics.Matrix m = new android.graphics.Matrix();
        if (sc < 1f) m.postScale(sc, sc);
        if (rot != 0) m.postRotate(rot);
        if (sc < 1f || rot != 0) bm = android.graphics.Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, out);
        new File(new File(getCacheDir(), "share"), "cam-shot.jpg").delete();
        return "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private void sendContact(String json) {
        final String js = json == null || json.equals("null") ? "null" : JSONObject.quote(json);
        runOnUiThread(() -> web.evaluateJavascript("window.__contact && window.__contact(" + js + ")", null));
    }
    private void launchContactPick() {
        try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT); }
        catch (Exception e) { Toast.makeText(this, "No contacts app found", Toast.LENGTH_LONG).show(); }
    }
    /** Name, number and a small photo of the contact that was picked. */
    private String readContact(Uri u) {
        JSONObject o = new JSONObject();
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{"display_name", "data1", "photo_thumb_uri"}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                o.put("name", c.getString(0) == null ? "" : c.getString(0)).put("phone", c.getString(1) == null ? "" : c.getString(1));
                String ph = c.getString(2);
                if (ph != null) try {
                    android.graphics.Bitmap bm;
                    try (InputStream in = getContentResolver().openInputStream(Uri.parse(ph))) { bm = android.graphics.BitmapFactory.decodeStream(in, null, null); }
                    if (bm != null) {
                        int side = Math.min(bm.getWidth(), bm.getHeight());
                        android.graphics.Matrix m = new android.graphics.Matrix(); float sc = 160f / side; if (sc < 1f) m.postScale(sc, sc);
                        bm = android.graphics.Bitmap.createBitmap(bm, (bm.getWidth() - side) / 2, (bm.getHeight() - side) / 2, side, side, m, true);
                        ByteArrayOutputStream out = new ByteArrayOutputStream(); bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out);
                        o.put("photo", "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP));
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Exception e) { return "{\"err\":\"read\"}"; }
        return o.toString();
    }

    private void sendLoc(android.location.Location l, String err) {
        if (l == null) { runOnUiThread(() -> web.evaluateJavascript("window.__loc && window.__loc(" + JSONObject.quote("{\"err\":\"" + err + "\"}") + ")", null)); return; }
        new Thread(() -> {
            JSONObject o = new JSONObject();
            try {
                o.put("lat", l.getLatitude()).put("lng", l.getLongitude()).put("acc", Math.round(l.getAccuracy()));
                try { // a street name if the phone's own map service can give one; fine without it
                    java.util.List<android.location.Address> a = new android.location.Geocoder(this).getFromLocation(l.getLatitude(), l.getLongitude(), 1);
                    if (a != null && !a.isEmpty()) {
                        android.location.Address d = a.get(0);
                        String s = d.getFeatureName() != null && !d.getFeatureName().matches("[\\d+ ]+") ? d.getFeatureName() : "";
                        String area = d.getSubLocality() != null ? d.getSubLocality() : d.getLocality() != null ? d.getLocality() : "";
                        o.put("place", (s + (s.isEmpty() || area.isEmpty() ? "" : ", ") + area).trim());
                    }
                } catch (Throwable ignored) { }
            } catch (Exception ignored) { }
            final String js = JSONObject.quote(o.toString());
            runOnUiThread(() -> web.evaluateJavascript("window.__loc && window.__loc(" + js + ")", null));
        }).start();
    }

    @SuppressWarnings({"MissingPermission", "deprecation"})
    private void locNow() {
        try {
            android.location.LocationManager lm = getSystemService(android.location.LocationManager.class);
            android.location.Location best = null;
            for (String p : lm.getProviders(true)) { android.location.Location l = lm.getLastKnownLocation(p); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; }
            if (best != null && System.currentTimeMillis() - best.getTime() < 3 * 60000L) { sendLoc(best, null); return; }
            String prov = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ? android.location.LocationManager.GPS_PROVIDER
                    : lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) ? android.location.LocationManager.NETWORK_PROVIDER : null;
            final android.location.Location fb = best;
            if (prov == null) { if (fb != null) sendLoc(fb, null); else sendLoc(null, "off"); return; }
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(prov, null, getMainExecutor(), l -> { if (l != null) sendLoc(l, null); else if (fb != null) sendLoc(fb, null); else sendLoc(null, "none"); });
            } else {
                lm.requestSingleUpdate(prov, new android.location.LocationListener() {
                    @Override public void onLocationChanged(android.location.Location l) { sendLoc(l, null); }
                    @Override public void onStatusChanged(String p, int s, Bundle b) { }
                    @Override public void onProviderEnabled(String p) { }
                    @Override public void onProviderDisabled(String p) { }
                }, android.os.Looper.getMainLooper());
            }
        } catch (SecurityException e) { sendLoc(null, "denied"); } catch (Exception e) { sendLoc(null, "none"); }
    }

    class Bridge {
        @JavascriptInterface public String load() { return Store.read(MainActivity.this, "moneylog.json"); }

        @JavascriptInterface public void save(String json) { Store.write(MainActivity.this, "moneylog.json", json); }

        /** The app's shop rules, so payments can be sorted while the app is closed. */
        @JavascriptInterface public void saveRules(String json) { Store.write(MainActivity.this, "rules.json", json); }

        /** New payments the SMS receiver or a notification button left for the app. */
        @JavascriptInterface public String takeQueue() { return Store.takeQueue(MainActivity.this); }

        /** Bank SMS already on the phone, newer than `since` (milliseconds). */
        @JavascriptInterface public String scanInbox(String since) {
            if (!has(Manifest.permission.READ_SMS)) return "null";
            long s = 0;
            try { s = Long.parseLong(since); } catch (Exception ignored) { }
            return Store.scanInbox(MainActivity.this, s).toString();
        }

        /** Conversations in the phone's messages (needs Read SMS), to choose which banks to track. */
        @JavascriptInterface public String senders() {
            if (!has(Manifest.permission.READ_SMS)) return "null";
            return Store.senders(MainActivity.this).toString();
        }

        @JavascriptInterface public void email(String to) {
            try {
                Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + to));
                i.putExtra(Intent.EXTRA_SUBJECT, "MoneyLog");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                runOnUiThread(() -> { try { startActivity(i); } catch (Exception e) { Toast.makeText(MainActivity.this, to, Toast.LENGTH_LONG).show(); } });
            } catch (Exception ignored) { }
        }

        /** Read only the chosen conversation, from `since` (used when a new bank conversation is added). */
        @JavascriptInterface public String scanSender(String since, String addr) {
            if (!has(Manifest.permission.READ_SMS)) return "null";
            long s = 0;
            try { s = Long.parseLong(since); } catch (Exception ignored) { }
            return Store.scanInbox(MainActivity.this, s, addr).toString();
        }

        /** Reminders the app works out (Hijri month checks, end of Hawl); checked every evening even when closed. */
        @JavascriptInterface public void setReminders(String json) {
            Store.write(MainActivity.this, "reminders.json", json);
            Reminders.schedule(MainActivity.this);
        }

        /** App lock: is a fingerprint (or face) set up on this phone? */
        @JavascriptInterface public boolean bioAvailable() {
            if (Build.VERSION.SDK_INT < 29) return false;
            try {
                android.hardware.biometrics.BiometricManager bm = getSystemService(android.hardware.biometrics.BiometricManager.class);
                return bm != null && bm.canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            } catch (Exception e) { return false; }
        }

        /** App lock: show the phone's fingerprint prompt; the page gets __bioResult(true/false). */
        @JavascriptInterface public void bioAuth(String title, String cancel) {
            if (Build.VERSION.SDK_INT < 28) { bio(false); return; }
            runOnUiThread(() -> {
                try {
                    android.hardware.biometrics.BiometricPrompt p = new android.hardware.biometrics.BiometricPrompt.Builder(MainActivity.this)
                            .setTitle(title).setNegativeButton(cancel, getMainExecutor(), (d, w) -> bio(false)).build();
                    p.authenticate(new android.os.CancellationSignal(), getMainExecutor(), new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { bio(true); }
                        @Override public void onAuthenticationError(int code, CharSequence msg) { bio(false); }
                    });
                } catch (Exception e) { bio(false); }
            });
        }

        /** App lock on: hide the app's content in the recent-apps screen and block screenshots of it. */
        @JavascriptInterface public void setSecure(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            });
        }

        /** Bank messages between two times ("null" without permission). */
        @JavascriptInterface public String smsRange(String from, String to) {
            if (!has(Manifest.permission.READ_SMS)) return "null";
            try { return Store.smsRange(MainActivity.this, Long.parseLong(from), Long.parseLong(to)).toString(); } catch (Exception e) { return "[]"; }
        }

        /** The app's own page parts, to build the "View on a computer" file. */
        @JavascriptInterface public String asset(String name) {
            boolean pic = name != null && name.matches("tut/(en|ar)-\\d\\d\\.webp"); // pictures come back as base64
            if (!"index.html".equals(name) && !"seed.js".equals(name) && !"lang-ar.js".equals(name) && !"fonts.js".equals(name) && !"pcfont.js".equals(name) && !"tut/tut.js".equals(name) && !pic) return "";
            try (java.io.InputStream in = getAssets().open(name)) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[65536]; int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                if (pic) return android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            } catch (Exception e) { return ""; }
        }

        /** Text for the home-screen widgets. */
        @JavascriptInterface public String smsAt(String ts) { try { return Store.smsAt(MainActivity.this, Long.parseLong(ts)).toString(); } catch (Exception e) { return "[]"; } }

        /* ---------- weekly backup ---------- */
        @JavascriptInterface public String backupState() { return Backup.cfg(MainActivity.this).toString(); }
        @JavascriptInterface public void backupPick() {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            runOnUiThread(() -> { try { startActivityForResult(i, REQ_TREE); } catch (Exception e) { Toast.makeText(MainActivity.this, "No folder picker on this phone", Toast.LENGTH_LONG).show(); } });
        }
        @JavascriptInterface public void backupOn(boolean on) {
            try { org.json.JSONObject o = Backup.cfg(MainActivity.this); o.put("on", on); Backup.saveCfg(MainActivity.this, o); } catch (Exception ignored) { }
        }
        @JavascriptInterface public String backupNow() { return Backup.run(MainActivity.this, true); }
        @JavascriptInterface public void setBackupCsv(String csv) { Store.write(MainActivity.this, "backup.csv", csv); }

        /* ---------- app icon & name (privacy) ---------- */
        @JavascriptInterface public String getLook() {
            android.content.pm.PackageManager pm = getPackageManager();
            for (String k : LOOKS) {
                int st = pm.getComponentEnabledSetting(new android.content.ComponentName(MainActivity.this, "com.moneylog.app.Look_" + k));
                boolean on = k.equals("default") ? st != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED : st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
                if (on && !k.equals("default")) return k;
            }
            return "default";
        }
        @JavascriptInterface public boolean setLook(String want) {
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                boolean known = false; for (String k : LOOKS) if (k.equals(want)) known = true;
                if (!known) return false;
                // turn the new one on first, then the others off, so there is always a launcher icon
                pm.setComponentEnabledSetting(new android.content.ComponentName(MainActivity.this, "com.moneylog.app.Look_" + want),
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                for (String k : LOOKS) if (!k.equals(want))
                    pm.setComponentEnabledSetting(new android.content.ComponentName(MainActivity.this, "com.moneylog.app.Look_" + k),
                            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public void openUrl(String url) {
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
            runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { Toast.makeText(MainActivity.this, "No browser found", Toast.LENGTH_LONG).show(); } });
        }

        @JavascriptInterface public void setWidget(String json) {
            Store.write(MainActivity.this, "widget.json", json);
            Widgets.updateAll(MainActivity.this);
        }

        @JavascriptInterface public String appVersion() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
        }

        @JavascriptInterface public String permState() {
            try {
                boolean notif = Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS");
                return new JSONObject().put("read", has(Manifest.permission.READ_SMS)).put("receive", has(Manifest.permission.RECEIVE_SMS))
                        .put("notify", notif).toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface public void requestPerms() {
            List<String> p = new ArrayList<>();
            if (!has(Manifest.permission.READ_SMS)) p.add(Manifest.permission.READ_SMS);
            if (!has(Manifest.permission.RECEIVE_SMS)) p.add(Manifest.permission.RECEIVE_SMS);
            if (Build.VERSION.SDK_INT >= 33 && !has("android.permission.POST_NOTIFICATIONS")) p.add("android.permission.POST_NOTIFICATIONS");
            if (p.isEmpty()) { runOnUiThread(() -> web.evaluateJavascript("window.__perms && window.__perms()", null)); return; }
            runOnUiThread(() -> requestPermissions(p.toArray(new String[0]), REQ_PERMS));
        }

        /** Opens this app's page in Android settings (for "Allow restricted settings"). */
        @JavascriptInterface public void openAppSettings() {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            runOnUiThread(() -> startActivity(i));
        }

        @JavascriptInterface public void cancelNotif(String qid) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(Store.notifId(qid));
        }

        @JavascriptInterface public void haptic() {
            runOnUiThread(() -> web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP));
        }

        @JavascriptInterface public void toast(String msg) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface public void shareFile(String name, String content, String mime) {
            try {
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File f = new File(dir, name);
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(content.getBytes(StandardCharsets.UTF_8)); }
                Uri u = Uri.parse("content://" + ShareProvider.AUTH + "/" + Uri.encode(name));
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(mime == null || mime.isEmpty() ? "application/json" : mime);
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.putExtra(Intent.EXTRA_SUBJECT, name);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(Intent.createChooser(i, "Share")));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Could not share", Toast.LENGTH_LONG).show());
            }
        }

        @JavascriptInterface public void saveFile(String name, String content, String mime) {
            pendingSave = content;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime == null || mime.isEmpty() ? "application/json" : mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            runOnUiThread(() -> startActivityForResult(i, REQ_SAVE));
        }

        @JavascriptInterface public boolean isNight() { return MainActivity.this.isNight(); }

        /* ---------- bank app notifications (instead of, or as well as, SMS) ---------- */
        @JavascriptInterface public boolean notifAccess() {
            String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(getPackageName());
        }
        @JavascriptInterface public void openNotifAccess() {
            runOnUiThread(() -> { try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { Toast.makeText(MainActivity.this, "Open Settings › Notifications › Notification access", Toast.LENGTH_LONG).show(); } });
        }
        @JavascriptInterface public String notifApps() { String r = Store.read(MainActivity.this, "notif_apps.json"); return r == null ? "{}" : r; }

        /* ---------- sync through one file in a cloud folder (Google Drive etc.); the cloud app does the uploading ---------- */
        @JavascriptInterface public String syncState() { String r = Store.read(MainActivity.this, "sync_cfg.json"); return r == null ? "{}" : r; }
        @JavascriptInterface public void syncPick(boolean create) {
            Intent i = new Intent(create ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(create ? "application/json" : "*/*");
            if (create) i.putExtra(Intent.EXTRA_TITLE, "MoneyLog-sync.json");
            i.putExtra("android.content.extra.SHOW_ADVANCED", true);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            runOnUiThread(() -> { try { startActivityForResult(i, create ? REQ_SYNC_NEW : REQ_SYNC_OPEN); } catch (Exception e) { Toast.makeText(MainActivity.this, "No file picker on this phone", Toast.LENGTH_LONG).show(); } });
        }
        @JavascriptInterface public void syncOff() {
            try {
                JSONObject o = new JSONObject(syncState());
                if (o.has("uri")) getContentResolver().releasePersistableUriPermission(Uri.parse(o.getString("uri")), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) { }
            new File(getFilesDir(), "sync_cfg.json").delete();
        }
        /** Reads the sync file in the background; the page gets __syncData(text) or __syncData(null). */
        @JavascriptInterface public void syncRead() {
            new Thread(() -> {
                String js = "null";
                try { JSONObject o = new JSONObject(syncState()); js = JSONObject.quote(readText(Uri.parse(o.getString("uri")))); } catch (Throwable e) { js = "null"; }
                final String f = js;
                runOnUiThread(() -> web.evaluateJavascript("window.__syncData && window.__syncData(" + f + ")", null));
            }).start();
        }
        /** Writes the sync file in the background; the page gets __syncDone("ok") or __syncDone("err:..."). */
        @JavascriptInterface public void syncWrite(String text) {
            new Thread(() -> {
                String r;
                try (OutputStream o = getContentResolver().openOutputStream(Uri.parse(new JSONObject(syncState()).getString("uri")), "wt")) {
                    o.write(text.getBytes(StandardCharsets.UTF_8)); r = "ok";
                } catch (Throwable e) { r = "err:" + e.getMessage(); }
                final String f = JSONObject.quote(r);
                runOnUiThread(() -> web.evaluateJavascript("window.__syncDone && window.__syncDone(" + f + ")", null));
            }).start();
        }

        /* ---------- receipt photos: camera or gallery only when the person taps it (no camera permission needed) ---------- */
        /** Like pickPhoto, and remembers which payment the photo is for, in case Android restarts MoneyLog while the camera is open. */
        @JavascriptInterface public void pickPhoto2(boolean camera, String target) { Store.write(MainActivity.this, "photo_target.txt", target == null ? "" : target); pickPhoto(camera); }
        /** The photo waiting from the camera or gallery ({target, data}), once. */
        @JavascriptInterface public String takePhoto() { String r = Store.read(MainActivity.this, "photo_pending.json"); new File(getFilesDir(), "photo_pending.json").delete(); return r == null ? "" : r; }
        @JavascriptInterface public void pickContact() {
            runOnUiThread(() -> { if (has(Manifest.permission.READ_CONTACTS)) launchContactPick(); else requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACT_PERM); });
        }
        @JavascriptInterface public String clipText() {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return "";
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) { return ""; }
        }
        @JavascriptInterface public void pickPhoto(boolean camera) {
            runOnUiThread(() -> {
                try {
                    if (camera) {
                        File dir = new File(getCacheDir(), "share"); dir.mkdirs();
                        camFile = new File(dir, "cam-shot.jpg"); camFile.delete(); camFile.createNewFile();
                        Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
                        i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, Uri.parse("content://" + ShareProvider.AUTH + "/cam-shot.jpg"));
                        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivityForResult(i, REQ_PHOTO);
                    } else {
                        camFile = null;
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                        startActivityForResult(Intent.createChooser(i, "Choose a photo"), REQ_PHOTO);
                    }
                } catch (Exception e) { Toast.makeText(MainActivity.this, camera ? "No camera app found" : "No photo picker found", Toast.LENGTH_LONG).show(); }
            });
        }
        @JavascriptInterface public boolean putPhoto(String id, String dataUrl) {
            try {
                if (!id.matches("[A-Za-z0-9_\\-]+")) return false;
                File d = new File(getFilesDir(), "photos"); d.mkdirs();
                byte[] b = android.util.Base64.decode(dataUrl.substring(dataUrl.indexOf(',') + 1), android.util.Base64.DEFAULT);
                try (FileOutputStream o = new FileOutputStream(new File(d, id + ".jpg"))) { o.write(b); }
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String getPhoto(String id) {
            try {
                if (!id.matches("[A-Za-z0-9_\\-]+")) return "";
                File f = new File(new File(getFilesDir(), "photos"), id + ".jpg");
                if (!f.exists()) return "";
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int off = 0, n; while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n; }
                return "data:image/jpeg;base64," + android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }
        @JavascriptInterface public void delPhoto(String id) { if (id.matches("[A-Za-z0-9_\\-]+")) new File(new File(getFilesDir(), "photos"), id + ".jpg").delete(); }

        /* ---------- where a payment was: asks for location only when the person taps "Use where I am" ---------- */
        @JavascriptInterface public void getLocation() {
            if (has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)) { runOnUiThread(MainActivity.this::locNow); return; }
            runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC));
        }

        /** Maps, WhatsApp, SMS: opens another app with a link (no internet needed by MoneyLog). */
        @JavascriptInterface public void openIntent(String uri, String text) {
            if (uri == null) return;
            if (!(uri.startsWith("geo:") || uri.startsWith("smsto:") || uri.startsWith("https://wa.me/") || uri.startsWith("https://maps.google.com/") || uri.startsWith("whatsapp:"))) return;
            runOnUiThread(() -> {
                try {
                    Intent i;
                    if (uri.startsWith("smsto:")) { i = new Intent(Intent.ACTION_SENDTO, Uri.parse(uri)); if (text != null) i.putExtra("sms_body", text); }
                    else if (uri.equals("whatsapp:share")) { i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text); i = Intent.createChooser(i, "Send"); }
                    else i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
                    startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) { Toast.makeText(MainActivity.this, "No app found for this", Toast.LENGTH_LONG).show(); }
            });
        }

        @JavascriptInterface public void setBars(String color, boolean light) {
            runOnUiThread(() -> {
                int c = Color.parseColor(color);
                getWindow().setStatusBarColor(c);
                getWindow().setNavigationBarColor(c);
                web.setBackgroundColor(c);
                getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(c)); // no flash of another colour when coming back
                setLightBars(light);
            });
        }
    }
}
