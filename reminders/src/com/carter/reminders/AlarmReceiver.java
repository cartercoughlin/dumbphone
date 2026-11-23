package com.carter.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        Store.Item it = Store.get(c, intent.getIntExtra(Alarms.EXTRA_ID, -1));
        if (it == null) return;
        Alarms.notifyDue(c, it);
        try { // works when the app holds "display over other apps"; otherwise the full-screen notification opens it
            c.startActivity(new Intent(c, RingActivity.class).putExtra(Alarms.EXTRA_ID, it.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {}
    }
}
