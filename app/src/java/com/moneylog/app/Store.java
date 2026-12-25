package com.moneylog.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Everything that happens without the app open: reading bank SMS, sorting them with your
 * shop rules, keeping a small queue for the app to pick up, and the notifications.
 */
public final class Store {
    private Store() { }

    static final String CH_SORT = "sort", CH_LOG = "logged";
    private static final Pattern CASH_PLACE = Pattern.compile("\\bATM\\d*\\b|QATAR ISLAMIC BANK|QATAR NATIONAL BANK|AHLI BANK|DUKHAN BANK|\\bQNB\\b");

    // ---------- files
    static synchronized String read(Context c, String name) {
        File f = new File(c.getFilesDir(), name);
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    static synchronized void write(Context c, String name, String text) {
        File tmp = new File(c.getFilesDir(), name + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        } catch (Exception e) { return; }
        File f = new File(c.getFilesDir(), name);
        if (f.exists() && name.equals("moneylog.json")) {
            File bak = new File(c.getFilesDir(), "moneylog.prev.json");
            bak.delete();
            f.renameTo(bak);
        } else if (f.exists()) f.delete();
        tmp.renameTo(f);
    }

    static JSONObject rules(Context c) {
        try { String s = read(c, "rules.json"); return s == null ? new JSONObject() : new JSONObject(s); }
        catch (Exception e) { return new JSONObject(); }
    }

    static synchronized void enqueue(Context c, JSONObject item) {
        try {
            String s = read(c, "queue.json");
            JSONArray q = s == null ? new JSONArray() : new JSONArray(s);
            q.put(item);
            write(c, "queue.json", q.toString());
        } catch (Exception ignored) { }
    }

    static synchronized String takeQueue(Context c) {
        String s = read(c, "queue.json");
        write(c, "queue.json", "[]");
        return s == null ? "[]" : s;
    }

    static String norm(String address) { return address == null ? "" : address.replaceAll("[\\s\\-_]", "").toLowerCase(Locale.ROOT); }

    /** Which bank a sender is, from the conversations chosen in the app (Settings > Bank conversations). null = not tracked. */
    static String bankOf(String address, JSONObject rules) {
        String a = norm(address);
        if (a.isEmpty()) return null;
        JSONArray s = rules.optJSONArray("senders");
        if (s == null || s.length() == 0) return a.contains("cbsms") ? "cbq" : null;
        for (int i = 0; i < s.length(); i++) {
            JSONObject o = s.optJSONObject(i);
            if (o == null) continue;
            String n = norm(o.optString("addr"));
            if (a.equals(n) || (n.equals("cbsms") && a.contains("cbsms"))) return o.optString("bank", "other");
        }
        return null;
    }

    /** Which bank an app is, from the banking apps chosen in Settings (bank app notifications). null = not tracked. */
    static String appBank(String pkg, JSONObject rules) {
        JSONArray a = rules.optJSONArray("apps");
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && pkg.equals(o.optString("pkg"))) return o.optString("bank", "other");
        }
        return null;
    }

    private static String appLabel(Context c, String pkg) {
        try { return String.valueOf(c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0))); }
        catch (Exception e) {
            String[] p = pkg.split("\\.");
            StringBuilder sb = new StringBuilder();
            for (String w : p) { if (w.equals("com") || w.equals("android") || w.equals("app") || w.equals("mobile") || w.length() < 2) continue; if (sb.length() > 0) sb.append(' '); sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); }
            return sb.length() == 0 ? pkg : sb.toString();
        }
    }

    /** Remembers apps whose notifications look like money movements (name + one sample), so they can be picked. */
    static synchronized void seenApp(Context c, String pkg, String body) {
        try {
            if (SmsParser.parse(body) == null) return;
            String r = read(c, "notif_apps.json");
            JSONObject all = r == null ? new JSONObject() : new JSONObject(r);
            JSONObject o = all.optJSONObject(pkg);
            if (o == null) {
                if (all.length() >= 25) return;
                o = new JSONObject().put("pkg", pkg).put("name", appLabel(c, pkg)).put("n", 0);
            }
            o.put("n", o.optInt("n") + 1).put("ts", System.currentTimeMillis()).put("last", body.length() > 160 ? body.substring(0, 160) + "…" : body);
            all.put(pkg, o);
            write(c, "notif_apps.json", all.toString());
        } catch (Exception ignored) { }
    }

    /** Apps re-post the same notification when it updates: skip one seen in the last 10 minutes. */
    static synchronized boolean dupNotif(Context c, String pkg, String body) {
        try {
            String k = pkg + "|" + body.hashCode();
            String r = read(c, "notif_seen.json");
            JSONObject o = r == null ? new JSONObject() : new JSONObject(r);
            long now = System.currentTimeMillis();
            if (now - o.optLong(k, 0) < 10 * 60000L) return true;
            JSONObject keep = new JSONObject();
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) { String x = it.next(); if (now - o.optLong(x) < 24 * 3600000L) keep.put(x, o.optLong(x)); }
            keep.put(k, now);
            write(c, "notif_seen.json", keep.toString());
        } catch (Exception ignored) { }
        return false;
    }

    /** The bank messages received around a time (for showing the original SMS of an older payment). */
    static JSONArray smsAt(Context c, long ts) {
        JSONArray out = new JSONArray();
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"), new String[]{"address", "body", "date"},
                "date >= ? AND date <= ?", new String[]{String.valueOf(ts - 120000), String.valueOf(ts + 120000)}, "date ASC")) {
            while (cur != null && cur.moveToNext()) out.put(new JSONObject().put("from", cur.getString(0)).put("body", cur.getString(1)).put("ts", cur.getLong(2)));
        } catch (Exception ignored) { }
        return out;
    }

    /** Messages from the chosen bank conversations between two times, to find the SMS of older payments. */
    static JSONArray smsRange(Context c, long from, long to) {
        JSONArray out = new JSONArray();
        JSONObject rules = rules(c);
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"), new String[]{"address", "body", "date"},
                "date >= ? AND date <= ?", new String[]{String.valueOf(from), String.valueOf(to)}, "date ASC")) {
            while (cur != null && cur.moveToNext()) {
                String body = cur.getString(1);
                if (body == null || bankOf(cur.getString(0), rules) == null) continue; // only the conversations the person chose
                out.put(new JSONObject().put("body", body.length() > 700 ? body.substring(0, 700) : body).put("ts", cur.getLong(2)));
            }
        } catch (Exception ignored) { }
        return out;
    }
    // ---------- sorting one SMS
    /** Returns the item for the app, or null when the SMS is not a money movement. */
    static JSONObject categorize(Context c, String body, long ts, JSONObject rules, String bank) {
        SmsParser.setRates(rules.optJSONObject("fx"));
        JSONArray ig = rules.optJSONArray("ignore"); // the person's ignore list: any message containing one of these texts
        if (ig != null && body != null) {
            String low = body.toLowerCase(Locale.ROOT);
            for (int i = 0; i < ig.length(); i++) { String t = ig.optString(i, "").trim().toLowerCase(Locale.ROOT); if (!t.isEmpty() && low.contains(t)) return null; }
        }
        JSONObject p = SmsParser.parse(body);
        if (p == null) return null;
        try {
            String kind = p.getString("kind");
            if ("unknown".equals(kind)) return unknown(body, ts, rules, bank);
            if ("acct".equals(kind) && "in".equals(p.optString("dir")) && body.matches("(?is).*(salary|راتب).*")) p.put("kind", kind = "salary");
            String party = p.optString("party", "");
            String P = party.toUpperCase(Locale.ROOT);
            double amt = p.getDouble("amt");
            boolean in = "in".equals(p.optString("dir"));
            JSONObject o = new JSONObject();
            o.put("smsKey", ts + "|" + amt + "|" + party);
            o.put("qid", "q" + ts + Math.abs(party.hashCode() % 1000));
            o.put("ts", ts);
            o.put("d", new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(ts)));
            o.put("party", party);
            o.put("amt", in ? -amt : amt);
            o.put("cur", p.optString("cur", "QAR"));
            o.put("orig", p.optDouble("orig", amt));
            o.put("key", SmsParser.key(party));
            o.put("item", SmsParser.tidy(party));
            o.put("bank", bank == null ? "cbq" : bank);
            o.put("body", body.length() > 700 ? body.substring(0, 700) : body);
            String cd = p.optString("card", "").replaceAll("\\D", "");
            if (cd.length() < 4) { java.util.regex.Matcher cm = Pattern.compile("(?i)(?:card|بطاقة)[^\\d]{0,22}?(?:ending|\\*+|x+|no\\.?|#)\\s*(?:in\\s*)?(\\d{4})\\b").matcher(body); if (cm.find()) cd = cm.group(1); }
            if (cd.length() >= 4) o.put("card4", cd.substring(cd.length() - 4));
            if ("billpay".equals(kind)) { // remember which bill it was for the "Account Debited" SMS that follows
                write(c, "lastbill.json", new JSONObject().put("amt", amt).put("ts", ts).put("party", party).toString());
                return null;
            }
            if ("acct".equals(kind) && P.matches("(AC|ACCOUNT) DEBITED")) {
                try {
                    String lb = read(c, "lastbill.json");
                    if (lb != null) {
                        JSONObject b = new JSONObject(lb);
                        if (Math.abs(b.getDouble("amt") - amt) < 0.01 && Math.abs(b.getLong("ts") - ts) < 15 * 60000L) {
                            party = b.getString("party"); P = party.toUpperCase(Locale.ROOT);
                            o.put("party", party).put("item", SmsParser.tidy(party.replace(" bill payment", "").replace(" account topup", "")))
                             .put("key", SmsParser.key(party)).put("smsKey", ts + "|" + amt + "|" + party);
                        }
                    }
                } catch (Exception ignored) { }
            }
            if ("interest".equals(kind)) return null;
            if ("salary".equals(kind)) return o.put("type", "salary").put("amt", amt);
            if ("own".equals(kind)) return o.put("type", "ignored").put("why", "Between your own accounts");
            if ("fee".equals(kind)) return o.put("type", "ignored").put("why", "Bank fee");
            if (p.optBoolean("cash") || ("card".equals(kind) && CASH_PLACE.matcher(P).find()))
                return o.put("type", "ignored").put("why", "Cash withdrawal");
            if (!SmsParser.hasRate(p.optString("cur", SmsParser.MAIN))) // no rate: 1,000 of it is not 1,000 of yours, so ask
                return o.put("type", "pending").put("why", "No rate for this currency: check the amount");

            JSONArray special = rules.optJSONArray("special");
            if (special != null) for (int i = 0; i < special.length(); i++) {
                JSONObject s = special.getJSONObject(i);
                if (!Pattern.compile(s.getString("match")).matcher(P).find()) continue;
                String act = s.optString("action");
                if ("ignore".equals(act)) return o.put("type", "ignored").put("why", s.optString("why"));
                if ("auto".equals(act)) return o.put("type", "tx").put("item", s.optString("item", o.getString("item"))).put("cat", s.optString("cat"));
                o.put("why", s.optString("why"));
                if ("share".equals(act)) o.put("share", true);
                return o.put("type", "pending").put("suggest", suggest(P, in));
            }
            JSONObject cards = rules.optJSONObject("cards"); // "everything on card ending 1234 goes to ..."
            JSONObject cr = cards == null || !o.has("card4") ? null : cards.optJSONObject(o.getString("card4"));
            if (cr != null && !in && !cr.optString("cat").isEmpty()) return o.put("type", "tx").put("cat", cr.optString("cat"));
            JSONObject payers = rules.optJSONObject("payers"); // names learned from people paying you back
            if (in && payers != null && payers.has(o.getString("key"))) return o.put("type", "repay").put("who", payers.optString(o.getString("key")));
            JSONObject shop = rules.optJSONObject("shops");
            JSONObject r = shop == null ? null : shop.optJSONObject(o.getString("key"));
            if (r != null && !in) return o.put("type", "tx").put("item", r.optString("item", o.getString("item"))).put("cat", r.getString("cat"));
            if (in) o.put("why", "Money in");
            return o.put("type", "pending").put("suggest", suggest(P, in));
        } catch (Exception e) {
            return null;
        }
    }

    /** A bank message with money in it that no format matched: use a learned rule, or ask. */
    static JSONObject unknown(String body, long ts, JSONObject rules, String bank) throws Exception {
        String sig = SmsParser.sig(body);
        JSONObject o = new JSONObject();
        String t = body.replaceAll("\\s+", " ").trim();
        o.put("qid", "q" + ts + Math.abs(sig.hashCode() % 1000)).put("ts", ts)
         .put("d", new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(ts)))
         .put("bank", bank == null ? "other" : bank).put("sig", sig).put("body", t.length() > 500 ? t.substring(0, 500) : t)
         .put("smsKey", ts + "|u|" + sig).put("cur", "QAR");
        JSONArray tp = rules.optJSONArray("templates");
        if (tp != null) for (int i = 0; i < tp.length(); i++) {
            JSONObject r = tp.getJSONObject(i);
            if (!sig.equals(r.optString("sig"))) continue;
            if ("ignore".equals(r.optString("action"))) return o.put("type", "ignored").put("why", "You chose to skip messages like this").put("amt", 0).put("party", "").put("item", "Skipped message");
            double a = SmsParser.firstAmount(t);
            if (a <= 0) break;
            boolean in = "in".equals(r.optString("dir"));
            String item = r.optString("item", "Bank payment");
            return o.put("type", "tx").put("amt", in ? -a : a).put("orig", a).put("party", item).put("item", item)
                    .put("key", SmsParser.key(item)).put("cat", r.optString("cat", "other"));
        }
        double guess = SmsParser.firstAmount(t);
        return o.put("type", "unknown").put("amt", guess).put("orig", guess).put("party", "").put("item", "Bank message").put("key", "");
    }

    static JSONArray suggest(String P, boolean in) {
        JSONArray a = new JSONArray();
        if (in) return a.put("in").put("groceries");
        if (P.matches(".*(RESTAURANT|CAFE|COFFEE|GRILL|SWEET|BURGER|PIZZA|KITCHEN|SHAWARMA|FOOD &|KARAK|TEA ).*")) a.put("eatout").put("groceries");
        else if (P.matches(".*(MARKET|HYPER|BAKER|MART|FRESH|MEERA|SPAR).*")) a.put("groceries").put("household");
        else if (P.matches(".*(PHARM|CLINIC|HOSPITAL|MEDICAL|HEALTH).*")) a.put("health").put("jodz");
        else if (P.matches(".*(BEAUTY|COSMETIC|MAKEUP|FASHION|NYX|SEPHORA).*")) a.put("hudz").put("me");
        else if (P.matches(".*(BABY|BABIES|MOTHERCARE|KIDS).*")) a.put("jodz").put("household");
        else a.put("groceries").put("eatout");
        return a;
    }

    static String catName(JSONObject rules, String id) {
        JSONArray cats = rules.optJSONArray("cats");
        if (cats != null) for (int i = 0; i < cats.length(); i++) {
            JSONObject c = cats.optJSONObject(i);
            if (c != null && id.equals(c.optString("id"))) return c.optString("name");
        }
        return id;
    }

    // ---------- notifications
    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel a = new NotificationChannel(CH_SORT, "Payments to sort", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("Asks where an unclear payment belongs");
        NotificationChannel b = new NotificationChannel(CH_LOG, "Logged payments", NotificationManager.IMPORTANCE_LOW);
        b.setDescription("A quiet note each time a payment is logged by itself");
        nm.createNotificationChannel(a);
        nm.createNotificationChannel(b);
    }

    static int notifId(String qid) { return 1000 + Math.abs(qid.hashCode() % 900000); }

    private static int smallIcon(Context c) {
        int id = c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName());
        return id != 0 ? id : android.R.drawable.stat_notify_more;
    }

    private static String money(double v) { return String.format(Locale.US, SmsParser.MAIN + " %,.2f", Math.abs(v)); }

    static void notifyItem(Context c, JSONObject it, JSONObject rules) {
        try {
            channels(c);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            String type = it.getString("type");
            String qid = it.getString("qid");
            int nid = notifId(qid);
            Intent open = new Intent(c, MainActivity.class).putExtra("open", "sort").putExtra("qid", qid)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openPi = PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            boolean in = it.optDouble("amt", 0) < 0;
            String title = (in ? "+" : "") + money(it.getDouble("amt")) + " · " + it.getString("item");
            if ("tx".equals(type)) {
                if (!rules.optBoolean("notifyAuto", true)) return;
                boolean ar = "ar".equals(rules.optString("lang"));
                Intent more = new Intent(c, MainActivity.class).putExtra("open", "tx").putExtra("qid", "tx:" + qid)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent morePi = PendingIntent.getActivity(c, nid * 4 + 3, more, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                Notification n = new Notification.Builder(c, CH_LOG).setSmallIcon(smallIcon(c)).setContentTitle(title)
                        .setContentText((ar ? "سُجّلت في " : "Logged under ") + catName(rules, it.getString("cat"))).setContentIntent(morePi).setAutoCancel(true)
                        .addAction(new Notification.Action.Builder(null, ar ? "إضافة تفاصيل؟" : "Add more info?", morePi).build()).build();
                nm.notify(nid, n);
                return;
            }
            if ("repay".equals(type)) {
                boolean ar = "ar".equals(rules.optString("lang"));
                Notification n = new Notification.Builder(c, CH_LOG).setSmallIcon(smallIcon(c)).setContentTitle(title)
                        .setContentText(ar ? it.optString("who") + " سدّد لك" : it.optString("who") + " paid you back").setContentIntent(openPi).setAutoCancel(true).build();
                nm.notify(nid, n);
                return;
            }
            if ("unknown".equals(type)) {
                String body = it.optString("body");
                Notification n = new Notification.Builder(c, CH_SORT).setSmallIcon(smallIcon(c))
                        .setContentTitle("A bank message MoneyLog couldn't read")
                        .setContentText("Tap to add it yourself").setStyle(new Notification.BigTextStyle().bigText("Tap to add it yourself.\n\n" + body))
                        .setContentIntent(openPi).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER).build();
                nm.notify(nid, n);
                return;
            }
            if (!"pending".equals(type)) return;
            String text = it.has("why") ? it.getString("why") + ". Which category?" : "Which category?";
            Notification.Builder nb = new Notification.Builder(c, CH_SORT).setSmallIcon(smallIcon(c)).setContentTitle(title)
                    .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(openPi).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER);
            JSONArray sug = it.optJSONArray("suggest");
            if (sug != null && !it.optBoolean("share")) for (int i = 0; i < sug.length() && i < 2; i++) {
                String cat = sug.getString(i);
                Intent act = new Intent(c, ActionReceiver.class).putExtra("qid", qid).putExtra("cat", cat).putExtra("nid", nid);
                PendingIntent pi = PendingIntent.getBroadcast(c, nid * 4 + i, act, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                nb.addAction(new Notification.Action.Builder(null, catName(rules, cat), pi).build());
            }
            nb.addAction(new Notification.Action.Builder(null, "Choose…", openPi).build());
            nm.notify(nid, nb.build());
        } catch (Exception ignored) { }
    }

    // ---------- reading the inbox (first run and catch-up)
    static JSONArray scanInbox(Context c, long since) { return scanInbox(c, since, null); }

    static JSONArray scanInbox(Context c, long since, String only) {
        JSONArray out = new JSONArray();
        JSONObject rules = rules(c);
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"),
                new String[]{"address", "body", "date"}, "date > ?", new String[]{String.valueOf(since)}, "date ASC")) {
            if (cur == null) return out;
            while (cur.moveToNext()) {
                if (only != null && !norm(only).equals(norm(cur.getString(0)))) continue;
                String bank = bankOf(cur.getString(0), rules);
                if (bank == null) continue;
                JSONObject it = categorize(c, cur.getString(1), cur.getLong(2), rules, bank);
                if (it != null) out.put(it);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** The conversations in the phone's messages, busiest first, so you can pick which banks to track. */
    static JSONArray senders(Context c) {
        JSONArray out = new JSONArray();
        java.util.LinkedHashMap<String, JSONObject> by = new java.util.LinkedHashMap<>();
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"),
                new String[]{"address", "body", "date"}, null, null, "date DESC")) {
            if (cur == null) return out;
            int n = 0;
            while (cur.moveToNext() && n++ < 6000) {
                String a = cur.getString(0);
                if (a == null) continue;
                String k = norm(a);
                JSONObject o = by.get(k);
                if (o == null) {
                    String b = cur.getString(1) == null ? "" : cur.getString(1).replaceAll("\\s+", " ").trim();
                    o = new JSONObject().put("addr", a).put("last", b.length() > 140 ? b.substring(0, 140) + "…" : b).put("date", cur.getLong(2)).put("n", 0).put("money", 0);
                    by.put(k, o);
                }
                o.put("n", o.getInt("n") + 1);
                if (o.getInt("money") < 50 && SmsParser.parse(cur.getString(1) == null ? "" : cur.getString(1)) != null) o.put("money", o.getInt("money") + 1);
            }
        } catch (Exception ignored) { }
        java.util.List<JSONObject> l = new java.util.ArrayList<>(by.values());
        java.util.Collections.sort(l, (x, y) -> y.optInt("money") != x.optInt("money") ? y.optInt("money") - x.optInt("money") : y.optInt("n") - x.optInt("n"));
        for (int i = 0; i < l.size() && i < 60; i++) out.put(l.get(i));
        return out;
    }
}
