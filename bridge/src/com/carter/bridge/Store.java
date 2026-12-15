package com.carter.bridge;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Settings and recent bridge calls, in SharedPreferences. */
final class Store {
    private Store() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("bridge", Context.MODE_PRIVATE); }

    /** The Twilio Function's full https URL, e.g. https://bridge-1234.twil.io/callback */
    static String url(Context c) { return prefs(c).getString("url", ""); }
    static String secret(Context c) { return prefs(c).getString("secret", ""); }
    /** Your iPhone number as E.164, learned from the Function's reply (or set over adb). */
    static String iphone(Context c) { return prefs(c).getString("iphone", ""); }
    /** Answer the callback automatically (on unless the "autoAnswer" pref is set false). */
    static boolean autoAnswer(Context c) { return prefs(c).getBoolean("autoAnswer", true); }
    static boolean configured(Context c) { return url(c).startsWith("https://") && secret(c).length() >= 16; }

    static void save(Context c, String url, String secret) {
        prefs(c).edit().putString("url", url.trim()).putString("secret", secret.trim()).apply();
    }

    static final class Recent {
        final String name, ten;
        final long at;
        Recent(String name, String ten, long at) { this.name = name; this.ten = ten; this.at = at; }
    }

    static List<Recent> recents(Context c) {
        List<Recent> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Recent(o.optString("name", ""), o.getString("ten"), o.optLong("at")));
            }
        } catch (Exception ignored) {}
        return out;
    }

    static void addRecent(Context c, String name, String ten) {
        List<Recent> old = recents(c);
        JSONArray a = new JSONArray();
        try {
            a.put(new JSONObject().put("name", name == null ? "" : name).put("ten", ten).put("at", System.currentTimeMillis()));
            for (Recent r : old) {
                if (r.ten.equals(ten)) continue;
                if (a.length() >= 8) break;
                a.put(new JSONObject().put("name", r.name).put("ten", r.ten).put("at", r.at));
            }
        } catch (Exception ignored) {}
        prefs(c).edit().putString("recents", a.toString()).apply();
    }
}
