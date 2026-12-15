package com.carter.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.util.Log;

/**
 * The Twilio callback rings this phone from your iPhone number. For a short window after a bridge
 * request, a call from that number is treated as the bridge calling back: the app answers it for
 * you and covers the top of the call screen with the name and number you dialed ({@link Overlay}).
 * Contacts are never touched.
 *
 * Registered in the manifest for PHONE_STATE (delivered to stopped apps), so it works even if
 * Android kills the app while the call screen is up.
 */
public class Callback extends BroadcastReceiver {
    private static final String TAG = "bridge";
    /** How long after a request a call from the iPhone number counts as the bridge calling back. */
    static final long WINDOW_MS = 60_000;

    /** Call right after the Function accepted a request. */
    static void arm(Context c, String name, String ten) {
        Store.prefs(c).edit()
                .putLong("armedUntil", System.currentTimeMillis() + WINDOW_MS)
                .putString("armedName", name == null ? "" : name)
                .putString("armedTen", ten)
                .apply();
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) return;
        String state = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            // Delivered twice on Android 10+ (once without the number); act on the one with it.
            String number = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            if (number == null || System.currentTimeMillis() > Store.prefs(c).getLong("armedUntil", 0)) return;
            if (!same(number, Store.iphone(c))) return;
            Store.prefs(c).edit().putLong("armedUntil", 0).apply();
            Overlay.show(c, Store.prefs(c).getString("armedName", ""), Store.prefs(c).getString("armedTen", ""));
            if (!Store.autoAnswer(c)) return;
            try {
                TelecomManager t = c.getSystemService(TelecomManager.class);
                if (t != null) t.acceptRingingCall();
            } catch (SecurityException e) {
                Log.w(TAG, "no ANSWER_PHONE_CALLS permission; answer by hand");
            }
        } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            Overlay.hide(c);
        }
    }

    private static boolean same(String a, String b) {
        String x = Numbers.usTen(a), y = Numbers.usTen(b);
        return x != null && x.equals(y);
    }
}
