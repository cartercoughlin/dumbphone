package com.carter.maps.nav;

/**
 * What the 128x128 outside screen shows for one navigation update, modelled on Apple Maps' glance
 * screens (Watch, CarPlay cluster): only the next decision, with one extra line when it earns its place.
 *
 * Precedence, first match wins:
 *   1. arrived                       -> pin, "arrived", destination
 *   2. next turn more than 2 mi away -> its arrow and distance, "arrive 11:42" instead of the street
 *   3. otherwise                     -> arrow, distance, street; plus "then <turn>" when the turn after
 *                                       it comes within 1,000 ft (back-to-back turns)
 * A countdown bar fills over the last 1,000 ft before any turn (not shown when arrived).
 * The arrival time sits small in the top-right corner whenever case 3 applies, so it's always somewhere
 * on screen until you arrive.
 * Pure Java so it's unit-tested (GlanceTest); CoverScreen only draws it.
 */
public final class Glance {
    public static final double LONG_STRETCH_M = 2 * Speech.MI; // beyond this, arrival time beats the street name
    public static final double THEN_GAP_M = 1000 * Speech.FT;  // two turns this close are shown together
    public static final double BAR_M = 1000 * Speech.FT;       // countdown bar length before a turn

    public int arrow;                // Valhalla maneuver type, drawn by TurnArrowView
    public String distance = "", line = "";
    public int thenArrow = -1;       // -1: no "then" row
    public String thenText = "";
    public float bar = -1;           // 0..1 filled toward the turn; -1: hidden
    public String corner = "";       // small arrival time, top-right; "" when the main lines already show it

    /** @param arrivalClock e.g. "11:42 am", formatted by the caller (clock time is Android-side) */
    public static Glance of(Route r, NavEngine.Update u, String destName, String arrivalClock) {
        Glance g = new Glance();
        if (u.arrived) { g.arrow = 4; g.distance = "arrived"; g.line = destName; return g; }

        Route.Maneuver m = r.maneuvers.get(Math.max(0, u.next));
        g.arrow = m.type;
        g.distance = Speech.shortDistance(u.distToNext);
        if (u.distToNext <= BAR_M) g.bar = (float) (1 - u.distToNext / BAR_M);

        if (u.distToNext > LONG_STRETCH_M) { g.line = "arrive " + arrivalClock; return g; }

        g.line = label(m, destName);
        g.corner = arrivalClock;
        int after = u.next + 1;
        if (!m.isArrival() && after < r.maneuvers.size()) {
            Route.Maneuver n = r.maneuvers.get(after);
            if (n.beginDist - m.beginDist <= THEN_GAP_M) { g.thenArrow = n.type; g.thenText = "then " + label(n, destName); }
        }
        return g;
    }

    /** Driving-banner wording (street, else the instruction; destination for arrival), with street types shortened. */
    public static String label(Route.Maneuver m, String destName) {
        if (m.isArrival()) return destName;
        return m.street.isEmpty() ? m.instruction : shorten(m.street);
    }

    // At 128 px wide about 12 characters fit per line; "then Freedom Drive" was cut to "then Free…" on the phone.
    private static final String[][] STREET_TYPES = {
        {"Street", "St"}, {"Avenue", "Ave"}, {"Road", "Rd"}, {"Drive", "Dr"}, {"Boulevard", "Blvd"}, {"Lane", "Ln"},
        {"Parkway", "Pkwy"}, {"Highway", "Hwy"}, {"Court", "Ct"}, {"Place", "Pl"}, {"Circle", "Cir"}, {"Expressway", "Expy"}};

    /** "Freedom Drive" -> "Freedom Dr". Whole words only, so "Streetsboro Road" keeps "Streetsboro". */
    static String shorten(String street) {
        String s = street;
        for (String[] t : STREET_TYPES) s = s.replaceAll("\\b" + t[0] + "\\b", t[1]);
        return s;
    }
}
