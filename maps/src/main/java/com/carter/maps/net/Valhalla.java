package com.carter.maps.net;

import com.carter.maps.nav.Route;

import org.json.JSONArray;
import org.json.JSONObject;

/** Driving directions from the public FOSSGIS Valhalla server (OpenStreetMap data). */
public final class Valhalla {
    private static final String URL = "https://valhalla1.openstreetmap.de/route";
    private Valhalla() {}

    /** @param heading current travel direction in degrees, or NaN if unknown (used when rerouting). */
    public static Route route(double fromLat, double fromLon, double heading, double toLat, double toLon) throws Exception {
        JSONObject from = new JSONObject().put("lat", fromLat).put("lon", fromLon);
        if (!Double.isNaN(heading)) from.put("heading", Math.round(heading)).put("heading_tolerance", 45);
        JSONObject req = new JSONObject()
            .put("locations", new JSONArray().put(from).put(new JSONObject().put("lat", toLat).put("lon", toLon)))
            .put("costing", "auto")
            .put("units", "miles")
            .put("directions_options", new JSONObject().put("language", "en-US"));
        return Route.parse(Net.postJson(URL, req.toString()));
    }
}
