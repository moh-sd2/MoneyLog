package com.moneylog.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Offline reminders: the app writes reminders.json (date, title, text) and this receiver
 * checks it once a day in the evening, so a reminder shows even when the app is closed.
 * Used for "Has Ramadan started?" style questions and the end of the Zakat Hawl.
 */
public class Reminders extends BroadcastReceiver {
    static final String CH = "reminders";

    @Override public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) { schedule(c); }
        check(c);
        try { Backup.run(c, false); } catch (Exception ignored) { }
    }

    /** Every evening around 19:30 (inexact, so no special permission is needed). */
    static void schedule(Context c) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            Intent i = new Intent(c, Reminders.class).setAction("com.moneylog.app.REMIND");
            PendingIntent pi = PendingIntent.getBroadcast(c, 77, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, 19); t.set(Calendar.MINUTE, 30); t.set(Calendar.SECOND, 0);
            if (t.getTimeInMillis() < System.currentTimeMillis()) t.add(Calendar.DAY_OF_MONTH, 1);
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
        } catch (Exception ignored) { }
    }

    static void check(Context c) {
        try {
            String raw = Store.read(c, "reminders.json");
            if (raw == null) return;
            JSONArray L = new JSONArray(raw);
            String shownRaw = Store.read(c, "reminders_shown.json");
            JSONObject shown = shownRaw == null ? new JSONObject() : new JSONObject(shownRaw);
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            String today = f.format(new Date());
            Calendar back = Calendar.getInstance(); back.add(Calendar.DAY_OF_MONTH, -2);
            String oldest = f.format(back.getTime());
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            NotificationChannel ch = new NotificationChannel(CH, "Reminders", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Hijri month checks and the end of your Zakat year");
            nm.createNotificationChannel(ch);
            for (int k = 0; k < L.length(); k++) {
                JSONObject r = L.getJSONObject(k);
                String id = r.optString("id"), d = r.optString("date");
                if (id.isEmpty() || shown.has(id) || d.compareTo(today) > 0 || d.compareTo(oldest) < 0) continue;
                int nid = 5000 + Math.abs(id.hashCode() % 90000);
                Intent open = new Intent(c, MainActivity.class).putExtra("open", "rem").putExtra("qid", "rem:" + id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi = PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                int icon = c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName());
                Notification n = new Notification.Builder(c, CH).setSmallIcon(icon != 0 ? icon : android.R.drawable.stat_notify_more)
                        .setContentTitle(r.optString("title")).setContentText(r.optString("text"))
                        .setStyle(new Notification.BigTextStyle().bigText(r.optString("text")))
                        .setContentIntent(pi).setAutoCancel(true).build();
                nm.notify(nid, n);
                shown.put(id, today);
            }
            Store.write(c, "reminders_shown.json", shown.toString());
        } catch (Exception ignored) { }
    }
}
