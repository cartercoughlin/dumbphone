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

    public static List<Place> recents(Context c) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Place(o.getString("n"), o.optString("d"), o.getDouble("a"), o.getDouble("o")));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static void remember(Context c, Place p) {
        List<Place> list = recents(c);
        for (int i = list.size() - 1; i >= 0; i--)
            if (list.get(i).name.equals(p.name) && Math.abs(list.get(i).lat - p.lat) < 1e-4) list.remove(i);
        list.add(0, p);
        JSONArray a = new JSONArray();
        try {
            for (int i = 0; i < Math.min(8, list.size()); i++) {
                Place x = list.get(i);
                a.put(new JSONObject().put("n", x.name).put("d", x.detail).put("a", x.lat).put("o", x.lon));
            }
        } catch (Exception ignored) {}
        prefs(c).edit().putString("recents", a.toString()).apply();
    }
}
