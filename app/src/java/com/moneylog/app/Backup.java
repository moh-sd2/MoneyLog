package com.moneylog.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Weekly automatic backup. The person picks a folder once (Android folder picker); the app keeps
 * permission to it. Once a week (checked by the evening Reminders alarm, so it works with the app
 * closed) it writes a full backup (moneylog.json, restorable in the app) and a CSV of payments
 * (backup.csv, kept up to date by the app). The newest 8 of each are kept; older ones are removed.
 * Settings live in backup_cfg.json: {uri, name, on, last}.
 */
public class Backup {
    static final int KEEP = 8;

    static JSONObject cfg(Context c) {
        try { String r = Store.read(c, "backup_cfg.json"); return r == null ? new JSONObject() : new JSONObject(r); }
        catch (Exception e) { return new JSONObject(); }
    }
    static void saveCfg(Context c, JSONObject o) { Store.write(c, "backup_cfg.json", o.toString()); }

    /** Runs the weekly backup if it is due (or now, if force). Returns "ok:<date>", "skip" or "err:<why>". */
    static synchronized String run(Context c, boolean force) {
        JSONObject o = cfg(c);
        String uri = o.optString("uri", "");
        if (uri.isEmpty()) return "err:nofolder";
        if (!force && !o.optBoolean("on", false)) return "skip";
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        String last = o.optString("last", "");
        if (!force && !last.isEmpty() && daysBetween(last, today) < 7) return "skip";
        try {
            ContentResolver cr = c.getContentResolver();
            Uri tree = Uri.parse(uri);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            String data = Store.read(c, "moneylog.json");
            if (data == null || data.isEmpty()) return "err:nodata";
            write(cr, parent, "application/json", "MoneyLog-backup-" + today + ".json", data);
            String csv = Store.read(c, "backup.csv");
            if (csv != null && !csv.isEmpty()) write(cr, parent, "text/csv", "MoneyLog-payments-" + today + ".csv", csv);
            prune(cr, tree, "MoneyLog-backup-");
            prune(cr, tree, "MoneyLog-payments-");
            o.put("last", today);
            o.put("err", "");
            saveCfg(c, o);
            return "ok:" + today;
        } catch (Exception e) {
            try { o.put("err", String.valueOf(e.getMessage())); saveCfg(c, o); } catch (Exception ignored) { }
            return "err:" + e.getMessage();
        }
    }

    static void write(ContentResolver cr, Uri parent, String mime, String name, String text) throws Exception {
        // same-day files are replaced: remove an existing one with that name first
        Uri doc = DocumentsContract.createDocument(cr, parent, mime, name);
        if (doc == null) throw new Exception("Could not create " + name);
        try (OutputStream out = cr.openOutputStream(doc, "wt")) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Keep the newest KEEP files that start with prefix; delete older ones. */
    static void prune(ContentResolver cr, Uri tree, String prefix) {
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        List<String[]> L = new ArrayList<>();
        try (Cursor q = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            while (q != null && q.moveToNext()) {
                String id = q.getString(0), name = q.getString(1);
                if (name != null && name.startsWith(prefix)) L.add(new String[]{name, id});
            }
        } catch (Exception ignored) { return; }
        Collections.sort(L, (a, b) -> b[0].compareTo(a[0]));
        for (int i = KEEP; i < L.size(); i++) {
            try { DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, L.get(i)[1])); } catch (Exception ignored) { }
        }
    }

    static int daysBetween(String a, String b) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            return (int) Math.round((f.parse(b).getTime() - f.parse(a).getTime()) / 86400000.0);
        } catch (Exception e) { return 999; }
    }
}
