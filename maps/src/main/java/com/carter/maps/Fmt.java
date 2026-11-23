package com.carter.maps;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Display formatting for times and distances. */
final class Fmt {
    private Fmt() {}

    static String eta(double seconds) {
        long m = Math.max(1, Math.round(seconds / 60));
        if (m < 60) return m + " min";
        return (m / 60) + " hr " + (m % 60) + " min";
    }

    static String arrival(double seconds) {
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(System.currentTimeMillis() + (long) (seconds * 1000))).toLowerCase(Locale.US);
    }

    static String miles(double metres) {
        double mi = metres / 1609.344;
        return mi < 10 ? String.format(Locale.US, "%.1f mi", mi) : Math.round(mi) + " mi";
    }
}
