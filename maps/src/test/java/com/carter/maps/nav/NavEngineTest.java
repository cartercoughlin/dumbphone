package com.carter.maps.nav;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class NavEngineTest {
    private Route route;

    @Before public void load() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/route_sf.json")) {
            route = Route.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** Point at a given distance along the route. */
    private double[] at(double d) {
        int i = 0;
        while (i < route.size() - 2 && route.cum[i + 1] < d) i++;
        double seg = route.cum[i + 1] - route.cum[i];
        double t = seg == 0 ? 0 : Math.max(0, Math.min(1, (d - route.cum[i]) / seg));
        return new double[]{route.lat[i] + t * (route.lat[i + 1] - route.lat[i]), route.lon[i] + t * (route.lon[i + 1] - route.lon[i])};
    }

    /** Drives the whole route at a fixed speed with 1 s fixes; returns "metres:text" for every prompt. */
    private List<String> drive(NavEngine e, double speed) {
        List<String> out = new ArrayList<>();
        long t = 0;
        for (double d = 0; d <= route.length + 20; d += speed, t += 1000) {
            double[] p = at(Math.min(d, route.length));
            NavEngine.Update u = e.update(p[0], p[1], speed, t);
            for (String s : u.speak) out.add(Math.round(d) + ":" + s);
            assertFalse("never off route while on the line (at " + d + ")", u.offRoute);
            if (u.arrived) break;
        }
        return out;
    }

    @Test public void parsesRoute() {
        assertEquals(6, route.maneuvers.size());
        assertEquals(3.06 * 1609.344, route.length, 120);           // Valhalla says 3.064 mi
        assertEquals("Bay Street", route.maneuvers.get(1).street);
        assertTrue(route.maneuvers.get(5).isArrival());
        for (int i = 1; i < route.maneuvers.size(); i++)
            assertTrue(route.maneuvers.get(i).beginDist >= route.maneuvers.get(i - 1).beginDist);
    }

    @Test public void cleansVerbalText() {
        assertEquals("Drive north on U.S. 1 oh 1 North, Van Ness Avenue.", Speech.clean("Drive north on U.S. 1 o1 North, Van Ness Avenue."));
    }

    @Test public void distanceWords() {
        assertEquals("In 500 feet", Speech.inDistance(152));
        assertEquals("In a quarter mile", Speech.inDistance(400));
        assertEquals("In half a mile", Speech.inDistance(800));
        assertEquals("In 1 mile", Speech.inDistance(1609));
        assertEquals("450 ft", Speech.shortDistance(137));
        assertEquals("0.3 mi", Speech.shortDistance(480));
    }

    @Test public void announcesEveryTurnOnceInOrder() {
        List<String> said = drive(new NavEngine(route), 13.4); // ~30 mph
        System.out.println(String.join("\n", said));
        String all = String.join("\n", said);
        assertTrue(all, said.get(0).contains("Drive north"));
        String[] turns = {"Turn right onto Bay Street", "Turn right onto Columbus Avenue", "Bear left onto Lombard Street", "Bear right onto Telegraph Hill Boulevard"};
        int lastIdx = -1;
        for (String turn : turns) {
            int final_ = -1, count = 0;
            for (int i = 0; i < said.size(); i++) if (said.get(i).endsWith(":" + turn + ".")) { final_ = i; count++; }
            assertEquals("final prompt once: " + turn + "\n" + all, 1, count);
            assertTrue("in order: " + turn, final_ > lastIdx);
            lastIdx = final_;
        }
        // the long first stretch gets an early warning before Bay Street
        assertTrue(all, all.contains(", turn right onto Bay Street"));
        // arrival spoken last
        assertTrue(all, said.get(said.size() - 1).contains("destination"));
        // no duplicates at all
        assertEquals(said.size(), said.stream().map(s -> s.substring(s.indexOf(':') + 1)).distinct().count());
    }

    @Test public void finalPromptIsCloseToTheTurn() {
        List<String> said = drive(new NavEngine(route), 13.4);
        double bay = route.maneuvers.get(1).beginDist;
        for (String s : said) if (s.endsWith(":Turn right onto Bay Street.")) {
            double at = Double.parseDouble(s.substring(0, s.indexOf(':')));
            assertTrue("said " + (bay - at) + " m before the turn", bay - at <= 110 && bay - at >= 0);
        }
    }

    @Test public void flagsOffRouteAfterFiveSeconds() {
        NavEngine e = new NavEngine(route);
        double[] p = at(500);
        e.update(p[0], p[1], 13, 0);
        // 0.001 deg longitude ≈ 88 m east of Van Ness (a north-south street)
        assertFalse(e.update(p[0], p[1] + 0.001, 13, 1000).offRoute);
        assertFalse(e.update(p[0], p[1] + 0.001, 13, 4000).offRoute);
        assertTrue(e.update(p[0], p[1] + 0.001, 13, 6100).offRoute);
        // back on the line clears it
        assertFalse(e.update(p[0], p[1], 13, 7000).offRoute);
    }

    @Test public void etaAndRemainingShrink() {
        NavEngine e = new NavEngine(route);
        double[] a = at(100), b = at(2000);
        NavEngine.Update ua = e.update(a[0], a[1], 13, 0), ub = e.update(b[0], b[1], 13, 1000);
        assertTrue(ub.remaining < ua.remaining);
        assertTrue(ub.etaSeconds < ua.etaSeconds);
        assertEquals(route.length - 2000, ub.remaining, 5);
    }

    @Test public void rerouteSkipsIntro() {
        NavEngine e = new NavEngine(route);
        e.markRerouted();
        double[] p = at(10);
        assertTrue(e.update(p[0], p[1], 13, 0).speak.isEmpty());
    }

    /** Every prompt at any speed must be a pre-rendered phrase, or a distance prefix plus one. */
    @Test public void everyPromptIsPreRendered() {
        List<String> phrases = NavEngine.phrases(route);
        for (String s : phrases) assertTrue("cleaned: " + s, s.equals(Speech.clean(s)));
        for (double speed : new double[]{6, 13, 22, 31}) {
            for (String line : drive(new NavEngine(route), speed)) {
                String text = line.substring(line.indexOf(':') + 1);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(In [^,]+), (.+)$").matcher(text);
                if (m.matches()) {
                    assertTrue("prefix " + m.group(1), Speech.prefixes().contains(m.group(1)));
                    text = m.group(2);
                }
                String t = text;
                assertTrue("not pre-rendered at " + speed + " m/s: " + text,
                    phrases.stream().anyMatch(x -> x.equalsIgnoreCase(t)));
            }
        }
    }

    @Test public void distancePrefixesCoverEarlyWarnings() {
        for (double d = 0; d <= 1609; d += 5) assertTrue(Speech.inDistance(d), Speech.prefixes().contains(Speech.inDistance(d)));
    }

    @Test public void turnBuzzFiresOnceAtEachTurnWithItsFinalPrompt() {
        NavEngine e = new NavEngine(route);
        List<Integer> buzzed = new ArrayList<>();
        long t = 0;
        for (double d = 0; d <= route.length + 20; d += 13, t += 1000) {
            double[] p = at(Math.min(d, route.length));
            NavEngine.Update u = e.update(p[0], p[1], 13, t);
            if (u.turnNow >= 0) buzzed.add(u.turnNow);
        }
        // Fixture turns are maneuvers 1-4; 0 is the start and 5 the arrival, which don't buzz.
        assertEquals("each turn should buzz exactly once, in order", List.of(1, 2, 3, 4), buzzed);
    }
}
