package com.carter.maps.net;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TomTomTest {
    @Test public void parsesPathAndTrafficTime() throws Exception {
        String json = "{\"routes\":[{\"summary\":{\"lengthInMeters\":1200,\"travelTimeInSeconds\":300,\"trafficDelayInSeconds\":45},"
            + "\"legs\":[{\"points\":[{\"latitude\":37.1,\"longitude\":-122.1},{\"latitude\":37.2,\"longitude\":-122.2}]},"
            + "{\"points\":[{\"latitude\":37.3,\"longitude\":-122.3}]}]}]}";
        TomTom.Path p = TomTom.parse(json);
        assertEquals(3, p.lat.length);
        assertEquals(37.3, p.lat[2], 0);
        assertEquals(-122.2, p.lon[1], 0);
        assertEquals(300, p.seconds, 0);
        assertEquals(45, p.delaySeconds, 0);
    }
}
