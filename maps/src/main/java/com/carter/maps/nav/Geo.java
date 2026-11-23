package com.carter.maps.nav;

/** Small spherical-geometry helpers. Coordinates are degrees, distances metres. */
public final class Geo {
    public static final double R = 6371008.8;
    private Geo() {}

    public static double dist(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Initial bearing in degrees 0..360. */
    public static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** Smallest absolute difference between two bearings, 0..180. */
    public static double angleDiff(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 540) % 360 - 180);
        return d;
    }

    /**
     * Projects P onto segment AB using a local flat approximation (fine for segments < a few km).
     * Returns {t in [0,1], distance from P to the projected point in metres}.
     */
    public static double[] project(double plat, double plon, double alat, double alon, double blat, double blon) {
        double k = Math.cos(Math.toRadians(alat));
        double ax = 0, ay = 0;
        double bx = (blon - alon) * k, by = blat - alat;
        double px = (plon - alon) * k, py = plat - alat;
        double len2 = bx * bx + by * by;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * bx + (py - ay) * by) / len2));
        double qx = t * bx, qy = t * by;
        double d = Math.sqrt((px - qx) * (px - qx) + (py - qy) * (py - qy)) * Math.toRadians(1) * R;
        return new double[]{t, d};
    }
}
