package com.carter.maps.net;

import android.util.Log;

import com.carter.maps.BuildConfig;
import com.carter.maps.nav.Route;

/**
 * Picks the route. With a TomTom key: TomTom chooses the path using live traffic, Valhalla's
 * map matching (trace_route) turns that path into the usual spoken maneuvers, and the times are
 * scaled to TomTom's traffic-aware total. Without a key, or if either step fails: plain Valhalla.
 */
public final class Router {
    private static final String TAG = "maps";
    private Router() {}

    public static boolean traffic() { return !BuildConfig.TOMTOM_KEY.isEmpty(); }

    /** @param heading current travel direction in degrees, or NaN if unknown (used when rerouting). */
    public static Route route(double fromLat, double fromLon, double heading, double toLat, double toLon) throws Exception {
        if (traffic()) {
            try {
                TomTom.Path p = TomTom.route(BuildConfig.TOMTOM_KEY, fromLat, fromLon, heading, toLat, toLon);
                Route r = Valhalla.trace(p.lat, p.lon);
                return r.withTraffic(p.seconds, p.delaySeconds);
            } catch (Exception e) {
                Log.w(TAG, "traffic route failed, using Valhalla alone", e);
            }
        }
        return Valhalla.route(fromLat, fromLon, heading, toLat, toLon);
    }
}
