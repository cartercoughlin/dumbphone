package com.carter.maps.net;

import com.carter.maps.Place;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Business and place search from Google Places API (New) Text Search. OpenStreetMap is missing
 * many small local businesses (two Charlotte shops searched for on 2026-11-23 weren't in Photon
 * at all), so this is the main search when an API key is configured; Photon is the fallback.
 *
 * Only displayName, formattedAddress and location are requested (the field mask), which keeps
 * each call in the Text Search Pro tier and inside Google's monthly free allowance for personal use.
 */
public final class GooglePlaces {
    private GooglePlaces() {}

    public static List<Place> search(String apiKey, String q, double lat, double lon) throws Exception {
        JSONObject body = new JSONObject().put("textQuery", q).put("maxResultCount", 8);
        if (!Double.isNaN(lat)) {
            // Bias, not restrict: nearby results rank first, but a named place farther away still matches.
            body.put("locationBias", new JSONObject().put("circle", new JSONObject()
                .put("center", new JSONObject().put("latitude", lat).put("longitude", lon))
                .put("radius", 50000.0)));
        }
        String json = Net.postJson("https://places.googleapis.com/v1/places:searchText", body.toString(),
            "X-Goog-Api-Key", apiKey,
            "X-Goog-FieldMask", "places.displayName,places.formattedAddress,places.location");
        JSONArray places = new JSONObject(json).optJSONArray("places");
        List<Place> out = new ArrayList<>();
        if (places == null) return out; // Google omits "places" entirely when nothing matches
        for (int i = 0; i < places.length(); i++) {
            JSONObject p = places.getJSONObject(i);
            String name = p.getJSONObject("displayName").getString("text");
            String detail = p.optString("formattedAddress", "").replaceFirst(", USA$", "");
            if (detail.startsWith(name + ", ")) detail = detail.substring(name.length() + 2);
            JSONObject loc = p.getJSONObject("location");
            out.add(new Place(name, detail, loc.getDouble("latitude"), loc.getDouble("longitude")));
        }
        return out;
    }
}
