package com.moneylog.app;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

/**
 * Optional: reads notifications from the banking apps the person picked (Settings › Bank messages ›
 * Bank app notifications), for people who don't want MoneyLog to read SMS. Each one goes through the
 * same reading and learning as a bank SMS. Notifications from any other app are not kept; for the
 * picker, only the name of apps whose notifications look like money is remembered, with one sample.
 */
public class NotifListener extends NotificationListenerService {
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            if (pkg == null || pkg.equals(getPackageName())) return;
            Notification n = sbn.getNotification();
            if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0 || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle x = n.extras;
            if (x == null) return;
            CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence b = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (b == null) b = x.getCharSequence(Notification.EXTRA_TEXT);
            String body = ((t == null ? "" : t + ". ") + (b == null ? "" : b)).replaceAll("\\s+", " ").trim();
            if (body.length() < 6) return;
            JSONObject rules = Store.rules(this);
            Store.seenApp(this, pkg, body);
            String bank = Store.appBank(pkg, rules);
            if (bank == null || rules.optBoolean("appsOff")) return;
            if (Store.dupNotif(this, pkg, body)) return;
            long ts = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
            JSONObject it = Store.categorize(this, body, ts, rules, bank);
            if (it == null) return;
            it.put("via", "app");
            Store.enqueue(this, it);
            Store.notifyItem(this, it, rules);
            MainActivity.pokeIfOpen();
        } catch (Exception ignored) { }
    }
}
