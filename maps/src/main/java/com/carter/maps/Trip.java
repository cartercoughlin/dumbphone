package com.carter.maps;

import android.content.Context;
import android.content.SharedPreferences;

import com.carter.maps.nav.Route;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A saved trip: a destination plus the exact Valhalla route that was previewed, so it can be opened
 * and driven later with no network. Its map is saved separately as an offline region tied to `id`
 * (see Offline.saveTrip). The route starts where you were when you saved it; starting elsewhere
 * makes navigation reroute once, which needs data.
 */
public final class Trip {
    public final String id;
    public final Place dest;
    public final String routeJson;    // raw Valhalla /route response, parsed again with Route.parse
    public final double time, length; // seconds, metres: shown in the list without re-parsing the route

    Trip(String id, Place dest, String routeJson, double time, double length) {
        this.id = id; this.dest = dest; this.routeJson = routeJson; this.time = time; this.length = length;
    }

    public Route route() throws Exception { return Route.parse(routeJson); }

    // ---- JSON (pure; unit-tested in TripTest)
    JSONObject json() throws Exception {
        return new JSONObject().put("id", id).put("n", dest.name).put("d", dest.detail).put("a", dest.lat).put("o", dest.lon)
            .put("route", routeJson).put("time", time).put("len", length);
    }

    static Trip fromJson(JSONObject o) throws Exception {
        return new Trip(o.getString("id"), new Place(o.getString("n"), o.optString("d"), o.getDouble("a"), o.getDouble("o")),
            o.getString("route"), o.getDouble("time"), o.getDouble("len"));
    }

    // ---- storage: one JSON array in SharedPreferences, newest first
    // ponytail: no cap; each trip is ~20-60 KB of route JSON, so dozens are fine. Add a limit if the list gets long.
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("trips", Context.MODE_PRIVATE); }

    public static List<Trip> list(Context c) {
        List<Trip> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("trips", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(fromJson(a.getJSONObject(i)));
        } catch (Exception e) { android.util.Log.w("maps", "saved trips unreadable", e); }
        return out;
    }

    public static Trip find(Context c, String id) {
        for (Trip t : list(c)) if (t.id.equals(id)) return t;
        return null;
    }

    /** Saves the trip and returns it; the caller also saves its map (Offline.saveTrip). */
    public static Trip save(Context c, Place dest, Route route) throws Exception {
        Trip t = new Trip(Long.toString(System.currentTimeMillis()), dest, route.json, route.time, route.length);
        List<Trip> all = list(c);
        all.add(0, t);
        write(c, all);
        return t;
    }

    public static void remove(Context c, String id) throws Exception {
        List<Trip> all = list(c);
        all.removeIf(t -> t.id.equals(id));
        write(c, all);
    }

    private static void write(Context c, List<Trip> all) throws Exception {
        JSONArray a = new JSONArray();
        for (Trip t : all) a.put(t.json());
        // commit, not apply: the caller tells the user "saved" right after this returns
        if (!prefs(c).edit().putString("trips", a.toString()).commit()) throw new Exception("couldn't write saved trips");
    }
}
