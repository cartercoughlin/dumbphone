package com.carter.maps;

import static org.junit.Assert.assertEquals;

import com.carter.maps.nav.Route;

import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class TripTest {
    @Test public void savedTripReopensToTheSameRoute() throws Exception {
        String json;
        try (InputStream in = getClass().getResourceAsStream("/route_sf.json")) {
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Route original = Route.parse(json);
        Trip saved = new Trip("1", new Place("Ferry Building", "San Francisco", 37.7955, -122.3937), original.json, original.time, original.length);

        // Through the stored JSON form and back, as SharedPreferences would hold it
        Trip reopened = Trip.fromJson(new JSONObject(saved.json().toString()));
        Route route = reopened.route();

        assertEquals("trip name lost in storage", "Ferry Building", reopened.dest.name);
        assertEquals("route shape changed after reopening a saved trip", original.size(), route.size());
        assertEquals("turn list changed after reopening a saved trip", original.maneuvers.size(), route.maneuvers.size());
        assertEquals("route length changed after reopening a saved trip", original.length, route.length, 0.01);
        assertEquals("list summary time doesn't match the route", original.time, reopened.time, 0.01);
    }
}
