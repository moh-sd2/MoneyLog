package com.moneylog.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import org.json.JSONObject;

/** Home-screen widgets. The app writes widget.json each time it saves; these only draw it. */
public class Widgets {
    static int id(Context c, String name, String type) { return c.getResources().getIdentifier(name, type, c.getPackageName()); }

    static PendingIntent open(Context c, int code) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 900 + code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static JSONObject data(Context c) {
        try { String s = Store.read(c, "widget.json"); return s == null ? new JSONObject() : new JSONObject(s); } catch (Exception e) { return new JSONObject(); }
    }

    static void drawMonth(Context c, AppWidgetManager m, int[] ids) {
        JSONObject d = data(c).optJSONObject("month"); if (d == null) d = new JSONObject();
        for (int w : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), id(c, "widget_month", "layout"));
            v.setTextViewText(id(c, "w_title", "id"), d.optString("title", "MoneyLog"));
            v.setTextViewText(id(c, "w_big", "id"), d.optString("big", "—"));
            v.setTextViewText(id(c, "w_sub", "id"), d.optString("sub", "Open MoneyLog"));
            v.setProgressBar(id(c, "w_prog", "id"), 100, Math.max(0, Math.min(100, d.optInt("pct", 0))), false);
            v.setOnClickPendingIntent(id(c, "w_root", "id"), open(c, 1));
            m.updateAppWidget(w, v);
        }
    }

    static void drawNext(Context c, AppWidgetManager m, int[] ids) {
        JSONObject d = data(c).optJSONObject("next"); if (d == null) d = new JSONObject();
        for (int w : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), id(c, "widget_next", "layout"));
            v.setTextViewText(id(c, "w_h1", "id"), d.optString("h1", "NEXT PAYMENT"));
            v.setTextViewText(id(c, "w_l1", "id"), d.optString("l1", "Nothing planned"));
            v.setTextViewText(id(c, "w_l2", "id"), d.optString("l2", ""));
            v.setTextViewText(id(c, "w_h2", "id"), d.optString("h2", "ZAKAT LEFT"));
            v.setTextViewText(id(c, "w_l3", "id"), d.optString("l3", "—"));
            v.setOnClickPendingIntent(id(c, "w_root", "id"), open(c, 2));
            m.updateAppWidget(w, v);
        }
    }

    /** Redraw every MoneyLog widget on the home screen. */
    static void updateAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            drawMonth(c, m, m.getAppWidgetIds(new ComponentName(c, Month.class)));
            drawNext(c, m, m.getAppWidgetIds(new ComponentName(c, Next.class)));
        } catch (Exception ignored) { }
    }

    public static class Month extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { drawMonth(c, m, ids); }
    }

    public static class Next extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { drawNext(c, m, ids); }
    }
}
