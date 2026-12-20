package com.moneylog.app;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/** A category button on a "which category?" notification. */
public class ActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String qid = i.getStringExtra("qid"), cat = i.getStringExtra("cat");
        int nid = i.getIntExtra("nid", 0);
        if (qid == null || cat == null) return;
        try {
            Store.enqueue(c, new JSONObject().put("type", "assign").put("qid", qid).put("cat", cat).put("learn", true));
        } catch (Exception ignored) { }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(nid);
        MainActivity.pokeIfOpen();
    }
}
