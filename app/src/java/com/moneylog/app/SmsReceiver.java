package com.moneylog.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import org.json.JSONObject;

/** Runs for every incoming SMS, even when the app is closed. Only bank messages are kept. */
public class SmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0) return;
        String from = parts[0].getDisplayOriginatingAddress();
        JSONObject rules = Store.rules(c);
        if (rules.optBoolean("off")) return; // the person chose not to read bank messages yet
        String bank = Store.bankOf(from, rules);
        if (bank == null) return;
        StringBuilder body = new StringBuilder();
        for (SmsMessage m : parts) body.append(m.getMessageBody());
        long ts = parts[0].getTimestampMillis();
        if (ts <= 0) ts = System.currentTimeMillis();
        JSONObject it = Store.categorize(c, body.toString(), ts, rules, bank);
        if (it == null) return;
        Store.enqueue(c, it);
        Store.notifyItem(c, it, rules);
        MainActivity.pokeIfOpen();
    }
}
