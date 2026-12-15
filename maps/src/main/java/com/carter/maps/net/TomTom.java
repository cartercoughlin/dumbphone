package com.carter.maps.net;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Traffic-aware driving route from the TomTom Routing API (live traffic and incidents). We take only
 * the path and the travel time; Valhalla turns the path into spoken turn-by-turn (see {@link Router}).
 */
public final class TomTom {
    private TomTom() {}

    public static final class Path {
        public final double[] lat, lon;
        public final double seconds;       // travel time including current traffic
        public final double delaySeconds;  // of which traffic delay
        Path(double[] lat, double[] lon, double seconds, double delaySeconds) {
            this.lat = lat; this.lon = lon; this.seconds = seconds; this.delaySeconds = delaySeconds;
        }
    }

    /** @param heading current travel direction in degrees, or NaN if unknown (used when rerouting). */
    public static Path route(String key, double fromLat, double fromLon, double heading, double toLat, double toLon) throws Exception {
        StringBuilder u = new StringBuilder("https://api.tomtom.com/routing/1/calculateRoute/")
            .append(String.format(Locale.US, "%.6f,%.6f:%.6f,%.6f", fromLat, fromLon, toLat, toLon))
            .append("/json?travelMode=car&routeType=fastest&traffic=true&key=").append(key);
        if (!Double.isNaN(heading)) u.append("&vehicleHeading=").append(Math.floorMod(Math.round(heading), 360));
        return parse(Net.get(u.toString()));
    }

    static Path parse(String json) throws Exception {
        JSONObject route = new JSONObject(json).getJSONArray("routes").getJSONObject(0);
        JSONObject sum = route.getJSONObject("summary");
        JSONArray legs = route.getJSONArray("legs");
        int n = 0;
        for (int i = 0; i < legs.length(); i++) n += legs.getJSONObject(i).getJSONArray("points").length();
        double[] lat = new double[n], lon = new double[n];
        int k = 0;
        for (int i = 0; i < legs.length(); i++) {
            JSONArray pts = legs.getJSONObject(i).getJSONArray("points");
            for (int j = 0; j < pts.length(); j++, k++) {
                lat[k] = pts.getJSONObject(j).getDouble("latitude");
                lon[k] = pts.getJSONObject(j).getDouble("longitude");
            }
        }
        if (n < 2) throw new Exception("TomTom route has no shape");
        return new Path(lat, lon, sum.getDouble("travelTimeInSeconds"), sum.optDouble("trafficDelayInSeconds", 0));
    }
}
