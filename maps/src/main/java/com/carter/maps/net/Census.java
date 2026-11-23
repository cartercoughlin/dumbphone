package com.carter.maps.net;

import com.carter.maps.Place;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * US street-address lookup from the Census Bureau geocoder (free, no key). OpenStreetMap is
 * missing many house numbers on residential streets: for a real Charlotte address Photon
 * returned only the street, while this service matched the house (checked 2026-11-23).
 * It needs a state or ZIP in the query, so the caller appends the state you're in.
 */
public final class Census {
    private Census() {}

    public static List<Place> search(String address) throws Exception {
        String url = "https://geocoding.geo.census.gov/geocoder/locations/onelineaddress?benchmark=Public_AR_Current&format=json&address="
            + URLEncoder.encode(address, "UTF-8");
        JSONArray matches = new JSONObject(Net.get(url)).getJSONObject("result").getJSONArray("addressMatches");
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < matches.length(); i++) {
            JSONObject m = matches.getJSONObject(i);
            // matchedAddress looks like "123 EXAMPLE DR, CITY, ST, 00000"
            String[] parts = m.getString("matchedAddress").split(",\\s*");
            String detail = parts.length >= 4 ? title(parts[1]) + ", " + parts[2] + " " + parts[3] : "";
            JSONObject c = m.getJSONObject("coordinates");
            out.add(new Place(title(parts[0]), detail, c.getDouble("y"), c.getDouble("x")));
        }
        return out;
    }

    private static String title(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(Locale.US).split(" ")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }
}
