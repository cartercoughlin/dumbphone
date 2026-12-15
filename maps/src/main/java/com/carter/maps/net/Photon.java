package com.carter.maps.net;

import com.carter.maps.Place;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Place search from komoot's public Photon geocoder (OpenStreetMap data), biased to where you are. */
public final class Photon {
    private Photon() {}

    public static List<Place> search(String q, double lat, double lon) throws Exception {
        StringBuilder url = new StringBuilder("https://photon.komoot.io/api/?limit=10&lang=en&q=")
            .append(URLEncoder.encode(q, "UTF-8"));
        if (!Double.isNaN(lat)) url.append(String.format(Locale.US, "&lat=%.5f&lon=%.5f&zoom=14&location_bias_scale=0.3", lat, lon));
        JSONArray fs = new JSONObject(getWithRetry(url.toString())).getJSONArray("features");
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < fs.length(); i++) {
            JSONObject f = fs.getJSONObject(i);
            JSONObject p = f.getJSONObject("properties");
            JSONArray c = f.getJSONObject("geometry").getJSONArray("coordinates");
            String street = (p.optString("housenumber", "") + " " + p.optString("street", "")).trim();
            String name = p.optString("name", street);
            if (name.isEmpty()) continue;
            StringBuilder detail = new StringBuilder();
            if (!street.isEmpty() && !street.equals(name)) detail.append(street);
            String city = p.optString("city", p.optString("county", ""));
            if (!city.isEmpty()) { if (detail.length() > 0) detail.append(", "); detail.append(city); }
            if (detail.length() == 0) detail.append(p.optString("state", ""));
            Place place = new Place(name, detail.toString(), c.getDouble(1), c.getDouble(0));
            boolean dup = false;
            for (Place o : out) if (o.name.equalsIgnoreCase(name) && Math.abs(o.lat - place.lat) < 0.003 && Math.abs(o.lon - place.lon) < 0.003) dup = true;
            if (!dup) out.add(place);
        }
        return out;
    }

    /** The state you're in ("North Carolina"), which the Census address lookup needs. Null if unknown. */
    public static String state(double lat, double lon) throws Exception {
        String url = String.format(Locale.US, "https://photon.komoot.io/reverse?lat=%.4f&lon=%.4f", lat, lon);
        JSONArray fs = new JSONObject(getWithRetry(url)).getJSONArray("features");
        return fs.length() == 0 ? null : fs.getJSONObject(0).getJSONObject("properties").optString("state", null);
    }

    // The public server intermittently answers 503 "Service Temporarily Unavailable" (seen 2026-11-23
    // after a dozen quick queries); one retry after a short pause usually gets through.
    private static String getWithRetry(String url) throws Exception {
        try { return Net.get(url); }
        catch (Exception first) { Thread.sleep(1500); return Net.get(url); }
    }
}
