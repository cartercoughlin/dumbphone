package com.carter.maps.nav;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Outside-screen content rules (Glance). Fixture route_sf.json: maneuver 1 is "Turn right onto Bay Street". */
public class GlanceTest {
    private Route route;

    @Before public void load() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/route_sf.json")) {
            route = Route.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static NavEngine.Update approaching(int next, double distToNext) {
        NavEngine.Update u = new NavEngine.Update();
        u.next = next;
        u.distToNext = distToNext;
        return u;
    }

    @Test public void farTurnShowsArrivalTimeInsteadOfStreet() {
        Glance g = Glance.of(route, approaching(1, 4000), "Coit Tower", "11:42 am"); // 2.5 mi out
        assertEquals("over 2 mi from the turn, the second line should be the arrival time", "arrive 11:42 am", g.line);
        assertEquals("no countdown bar this far out", -1f, g.bar, 0);
        assertEquals("arrival is already the main line, so not repeated in the corner", "", g.corner);
    }

    @Test public void nearTurnShowsStreetAndFillsCountdownBar() {
        Glance g = Glance.of(route, approaching(1, Glance.BAR_M / 4), "Coit Tower", "11:42 am");
        assertEquals("Bay St", g.line);
        assertEquals("bar should be three quarters full a quarter of the way out", 0.75f, g.bar, 0.001);
        assertEquals("turns 1,355 ft apart are not back-to-back", -1, g.thenArrow);
        assertEquals("arrival time moves to the corner while the street is shown", "11:42 am", g.corner);
    }

    @Test public void backToBackTurnsShowThenRow() {
        // Pull Columbus Avenue to 600 ft after Bay Street (fixture has them 2,277 ft apart).
        route.maneuvers.get(2).beginDist = route.maneuvers.get(1).beginDist + 600 * Speech.FT;
        Glance g = Glance.of(route, approaching(1, 500), "Coit Tower", "11:42 am");
        assertEquals("Bay St", g.line);
        assertEquals("then row should carry the following turn's arrow", route.maneuvers.get(2).type, g.thenArrow);
        assertEquals("then Columbus Ave", g.thenText);
    }

    @Test public void arrivedShowsDestination() {
        NavEngine.Update u = approaching(5, 0);
        u.arrived = true;
        Glance g = Glance.of(route, u, "Coit Tower", "11:42 am");
        assertEquals("arrived", g.distance);
        assertEquals("Coit Tower", g.line);
        assertEquals("no countdown bar once arrived", -1f, g.bar, 0);
    }

    @Test public void streetTypesAreShortenedOnWholeWordsOnly() {
        assertEquals("Freedom Dr", Glance.shorten("Freedom Drive"));
        assertEquals("Streetsboro Rd", Glance.shorten("Streetsboro Road"));
        assertEquals("E Blvd", Glance.shorten("E Boulevard"));
    }
}
