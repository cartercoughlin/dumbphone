package com.carter.maps;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A destination, plus the recent-destinations list. */
public final class Place {
    public final String name, detail;
    public final double lat, lon;

    public Place(String name, String detail, double lat, double lon) {
        this.name = name; this.detail = detail == null ? "" : detail; this.lat = lat; this.lon = lon;
    }

    public Intent into(Intent i) {
        return i.putExtra("name", name).putExtra("detail", detail).putExtra("lat", lat).putExtra("lon", lon);
    }

    public static Place from(Intent i) {
        if (i == null || !i.hasExtra("lat")) return null;
        return new Place(i.getStringExtra("name"), i.getStringExtra("detail"), i.getDoubleExtra("lat", 0), i.getDoubleExtra("lon", 0));
    }

    // ---- recents
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("places", Context.MODE_PRIVATE); }

    // ---- saved places ("home", "work") and recents
    public static final String HOME = "home", WORK = "work";
    private static final int RECENT_MAX = 5;

    private JSONObject json() throws Exception {
        return new JSONObject().put("n", name).put("d", detail).put("a", lat).put("o", lon);
    }

    private static Place fromJson(JSONObject o) throws Exception {
        return new Place(o.getString("n"), o.optString("d"), o.getDouble("a"), o.getDouble("o"));
    }

    private boolean samePlace(Place o) { return o != null && Math.abs(o.lat - lat) < 1e-4 && Math.abs(o.lon - lon) < 1e-4; }

    /** Saved home or work place, or null if not set. */
    public static Place saved(Context c, String slot) {
        try {
            String s = prefs(c).getString(slot, null);
            return s == null ? null : fromJson(new JSONObject(s));
        } catch (Exception e) { return null; }
    }

    public static void save(Context c, String slot, Place p) {
        try { prefs(c).edit().putString(slot, p.json().toString()).apply(); } catch (Exception ignored) {}
    }

    /** The last places you actually drove to, newest first. */
    public static List<Place> recents(Context c) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("recents", "[]"));
            for (int i = 0; i < a.length() && out.size() < RECENT_MAX; i++) out.add(fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    /** Called when real navigation starts. Home and work already have their own rows, so they're skipped. */
    public static void remember(Context c, Place p) {
        if (p.samePlace(saved(c, HOME)) || p.samePlace(saved(c, WORK))) return;
        List<Place> list = recents(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).samePlace(p)) list.remove(i);
        list.add(0, p);
        JSONArray a = new JSONArray();
        try { for (int i = 0; i < Math.min(RECENT_MAX, list.size()); i++) a.put(list.get(i).json()); } catch (Exception ignored) {}
        prefs(c).edit().putString("recents", a.toString()).apply();
    }
}
