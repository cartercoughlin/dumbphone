package com.carter.maps.nav;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class RouteTest {
    @Test public void polylineRoundTrips() {
        double[] lat = {37.774929, 37.775001, 37.770000, -33.868820}, lon = {-122.419416, -122.418000, -122.430001, 151.209290};
        List<double[]> back = Route.decode(Route.encode(lat, lon));
        assertEquals(lat.length, back.size());
        for (int i = 0; i < lat.length; i++) {
            assertEquals(lat[i], back.get(i)[0], 1e-6);
            assertEquals(lon[i], back.get(i)[1], 1e-6);
        }
    }

    @Test public void trafficScalesManeuverTimesToTotal() throws Exception {
        Route r;
        try (InputStream in = getClass().getResourceAsStream("/route_sf.json")) {
            r = Route.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertEquals(-1, r.trafficDelay, 0);
        Route t = r.withTraffic(r.time * 1.5, 120);
        double sum = 0;
        for (Route.Maneuver m : t.maneuvers) sum += m.time;
        assertEquals(r.time * 1.5, t.time, 1e-6);
        assertEquals(t.time, sum, 1e-3);
        assertEquals(120, t.trafficDelay, 0);
    }
}
