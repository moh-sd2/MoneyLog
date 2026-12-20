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
    private static final int REQ_PICK = 1, REQ_SAVE = 2, REQ_PERMS = 3, REQ_TREE = 4;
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
