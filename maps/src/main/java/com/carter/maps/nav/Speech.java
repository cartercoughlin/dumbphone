package com.carter.maps.nav;

import java.util.Locale;

/** Distance wording for voice and screen (US units), plus cleanup of Valhalla's verbal text. */
public final class Speech {
    private Speech() {}
    static final double FT = 0.3048, MI = 1609.344;

    /** "In a quarter mile", "In 500 feet", "In 2 miles". */
    public static String inDistance(double m) {
        double mi = m / MI;
        if (m < 0.15 * MI) {
            long ft = Math.round(m / FT / 100.0) * 100;
            return "In " + Math.max(100, ft) + " feet";
        }
        if (mi < 0.35) return "In a quarter mile";
        if (mi < 0.65) return "In half a mile";
        if (mi < 0.9) return "In three quarters of a mile";
        if (mi < 1.5) return "In 1 mile";
        return "In " + Math.round(mi) + " miles";
    }

    /** Every phrase {@link #inDistance} can produce for an early warning (at most about a mile out). */
    public static java.util.List<String> prefixes() { return PREFIXES; }

    private static final java.util.List<String> PREFIXES;
    static {
        java.util.List<String> p = new java.util.ArrayList<>();
        for (int ft = 100; ft <= 800; ft += 100) p.add("In " + ft + " feet");
        p.add("In a quarter mile"); p.add("In half a mile"); p.add("In three quarters of a mile"); p.add("In 1 mile");
        PREFIXES = java.util.Collections.unmodifiableList(p);
    }

    /** Short on-screen distance: "450 ft", "0.3 mi", "12 mi". */
    public static String shortDistance(double m) {
        double mi = m / MI;
        if (mi < 0.1) {
            long ft = m / FT < 100 ? Math.round(m / FT / 10.0) * 10 : Math.round(m / FT / 50.0) * 50;
            return ft + " ft";
        }
        if (mi < 10) return String.format(Locale.US, "%.1f mi", mi);
        return Math.round(mi) + " mi";
    }

    /** Fixes Valhalla text that reads oddly with TTS: "U.S. 1 o1" -> "U.S. 1 oh 1". */
    public static String clean(String s) {
        if (s == null) return "";
        s = s.replaceAll("\\b(\\d+) o(\\d)", "$1 oh $2");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    /** Lower-cases the first letter so it can follow "In half a mile, ". */
    static String lowerFirst(String s) {
        if (s.isEmpty()) return s;
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
