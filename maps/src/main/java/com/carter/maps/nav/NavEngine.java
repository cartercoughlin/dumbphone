package com.carter.maps.nav;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java guidance core: feed it GPS fixes, get back where you are on the route,
 * what the next turn is, what to say, and whether you are off route or have arrived.
 */
public final class NavEngine {
    public static final double OFF_ROUTE_M = 50, OFF_ROUTE_MS = 5000, ARRIVE_M = 30;

    public static final class Update {
        public double lat, lon, bearing;      // snapped position and road bearing
        public double along;                  // metres travelled along the route
        public int next = -1;                 // index into route.maneuvers of the next maneuver
        public double distToNext, remaining, etaSeconds, offDist;
        public boolean offRoute, arrived;
        public int turnNow = -1;              // maneuver index whose right-at-the-turn prompt fires this update (for the buzz)
        public final List<String> speak = new ArrayList<>();
    }

    private Route route;
    private int hint;               // segment index we were last snapped to (keeps us moving forward)
    private long offSince = -1;
    private boolean started, arrived;
    private final Set<String> said = new HashSet<>();

    public NavEngine(Route r) { setRoute(r); }

    public Route route() { return route; }

    /** New route (initial or after a reroute). */
    public void setRoute(Route r) {
        route = r;
        hint = 0;
        offSince = -1;
        arrived = false;
        said.clear();
    }

    /** True for a reroute: skip the long "Drive north on…" intro and just give the next turn. */
    public void markRerouted() { started = true; said.add("0:pre"); }

    public Update update(double lat, double lon, double speed, long timeMs) {
        Update u = new Update();
        Route r = route;
        int n = r.size();
        if (n < 2) { u.arrived = true; return u; }

        // --- snap: search forward from the last segment, wider if we seem lost
        int bestSeg = -1; double bestD = Double.MAX_VALUE, bestT = 0;
        int from = Math.max(0, hint - 3);
        double limit = r.cum[Math.min(hint, n - 1)] + 3000;
        for (int pass = 0; pass < 2 && (bestSeg < 0 || bestD > OFF_ROUTE_M); pass++) {
            int start = pass == 0 ? from : 0;
            for (int i = start; i < n - 1; i++) {
                if (pass == 0 && r.cum[i] > limit) break;
                double[] p = Geo.project(lat, lon, r.lat[i], r.lon[i], r.lat[i + 1], r.lon[i + 1]);
                if (p[1] < bestD - 0.01) { bestD = p[1]; bestSeg = i; bestT = p[0]; }
            }
        }
        hint = bestSeg;
        double segLen = r.cum[bestSeg + 1] - r.cum[bestSeg];
        u.along = r.cum[bestSeg] + bestT * segLen;
        u.lat = r.lat[bestSeg] + bestT * (r.lat[bestSeg + 1] - r.lat[bestSeg]);
        u.lon = r.lon[bestSeg] + bestT * (r.lon[bestSeg + 1] - r.lon[bestSeg]);
        u.bearing = Geo.bearing(r.lat[bestSeg], r.lon[bestSeg], r.lat[bestSeg + 1], r.lon[bestSeg + 1]);
        u.offDist = bestD;
        u.remaining = Math.max(0, r.length - u.along);

        // --- off route (debounced)
        if (bestD > OFF_ROUTE_M) {
            if (offSince < 0) offSince = timeMs;
            u.offRoute = timeMs - offSince >= OFF_ROUTE_MS;
        } else offSince = -1;

        // --- next maneuver and ETA
        List<Route.Maneuver> ms = r.maneuvers;
        int cur = 0;
        for (int i = 0; i < ms.size(); i++) if (ms.get(i).beginDist <= u.along + 5) cur = i;
        u.next = Math.min(cur + 1, ms.size() - 1);
        Route.Maneuver nx = ms.get(u.next);
        u.distToNext = Math.max(0, nx.beginDist - u.along);
        double eta = 0;
        Route.Maneuver cm = ms.get(cur);
        double stretch = (cur + 1 < ms.size() ? ms.get(cur + 1).beginDist : r.length) - cm.beginDist;
        if (stretch > 0) eta += cm.time * Math.max(0, Math.min(1, (cm.beginDist + stretch - u.along) / stretch));
        for (int i = cur + 1; i < ms.size(); i++) eta += ms.get(i).time;
        u.etaSeconds = eta;

        // --- arrival
        if (!arrived && (u.remaining <= ARRIVE_M || (nx.isArrival() && u.distToNext <= ARRIVE_M && cur == ms.size() - 1))) {
            arrived = true;
            if (!said.contains((ms.size() - 1) + ":pre")) u.speak.add(arrivalLine(ms.get(ms.size() - 1)));
            said.add((ms.size() - 1) + ":pre");
        }
        u.arrived = arrived;
        if (u.offRoute || arrived) return u;
        if (bestD > OFF_ROUTE_M) return u; // probably drifting off; stay quiet until it settles

        // --- announcements
        if (!started) {
            started = true;
            Route.Maneuver s = ms.get(0);
            if (s.isStart()) { say(u, "0:pre", s.pre); }
        }
        double fin = Math.max(60, speed * 7);
        double early = speed >= 20 ? 1609 : speed >= 11 ? 650 : 400;
        int j = u.next;
        Route.Maneuver m = ms.get(j);
        Route.Maneuver prev = ms.get(j - 1 < 0 ? 0 : j - 1);
        double sincePrev = u.along - prev.beginDist;
        double gap = m.beginDist - prev.beginDist;

        if (u.distToNext <= fin) {
            if (m.isArrival()) say(u, j + ":pre", m.pre.isEmpty() ? "You have arrived." : m.pre);
            else {
                if (!said.contains(j + ":pre")) u.turnNow = j; // once per turn, with its final prompt
                say(u, j + ":pre", m.pre);
            }
            said.add(j + ":early"); said.add((j - 1) + ":post");
        } else if (u.distToNext <= early && sincePrev > 60 && gap > fin + 150) {
            String text = m.alert.isEmpty() ? m.pre : m.alert;
            say(u, j + ":early", Speech.inDistance(u.distToNext) + ", " + Speech.lowerFirst(Speech.clean(text)));
            said.add((j - 1) + ":post");
        } else if (j - 1 > 0 && sincePrev > 40 && u.distToNext > early + 300 && !prev.post.isEmpty()) {
            say(u, (j - 1) + ":post", prev.post);
        }
        return u;
    }

    /**
     * Everything {@link #update} can say for this route, in driving order, with early warnings
     * minus their "In half a mile, " prefix (see {@link Speech#prefixes()}). Used to pre-render voice.
     */
    public static List<String> phrases(Route r) {
        List<String> out = new ArrayList<>();
        List<Route.Maneuver> ms = r.maneuvers;
        for (int j = 0; j < ms.size(); j++) {
            Route.Maneuver m = ms.get(j);
            if (m.isStart()) { add(out, m.pre); add(out, m.post); continue; }
            add(out, Speech.lowerFirst(Speech.clean(m.alert.isEmpty() ? m.pre : m.alert)));
            add(out, m.isArrival() ? arrivalLine(m) : m.pre);
            add(out, m.post);
        }
        return out;
    }

    private static void add(List<String> out, String s) {
        String c = Speech.clean(s);
        if (!c.isEmpty() && !out.contains(c)) out.add(c);
    }

    private static String arrivalLine(Route.Maneuver m) {
        return m.isArrival() && !m.pre.isEmpty() ? m.pre : "You have arrived.";
    }

    private void say(Update u, String key, String text) {
        if (said.add(key) && text != null && !text.isEmpty()) u.speak.add(Speech.clean(text));
    }
}
