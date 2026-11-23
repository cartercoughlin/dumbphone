package com.carter.maps;

import android.content.Context;
import android.net.ConnectivityManager;
import android.util.Log;

import com.carter.maps.nav.Route;

import org.json.JSONObject;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.offline.OfflineGeometryRegionDefinition;
import org.maplibre.android.offline.OfflineManager;
import org.maplibre.android.offline.OfflineRegion;
import org.maplibre.android.offline.OfflineRegionDefinition;
import org.maplibre.android.offline.OfflineRegionError;
import org.maplibre.android.offline.OfflineRegionStatus;
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Data saving: on Wi-Fi (unmetered) networks, quietly saves the map around you and along a previewed
 * route, so driving on cellular mostly reads tiles from storage instead of downloading them.
 */
final class Offline {
    // Offline regions need a web style URL: with asset://style.json MapLibre logs "Unable to parse resourceUrl
    // asset://style.json" and saves nothing (seen in logcat 2026-11-23). OpenFreeMap's liberty style reads the
    // same "https://tiles.openfreemap.org/planet" tiles as our asset style, so the saved tiles are the ones the map
    // draws. It also pulls a few low-zoom raster tiles and its sprite, which we don't use.
    private static final String TAG = "MapsOffline", STYLE = "https://tiles.openfreemap.org/styles/liberty";
    private static final double AREA_KM = 25;      // radius saved around you
    private static final int MAX_AREAS = 4, MAX_ROUTES = 3;
    private Offline() {}

    static boolean unmetered(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() != null && !cm.isActiveNetworkMetered();
    }

    /** Saves ~25 km around (lat, lon) unless an existing saved area already covers it. Wi-Fi only. */
    static void ensureArea(Context c, double lat, double lon) {
        if (!unmetered(c)) return;
        OfflineManager om = OfflineManager.getInstance(c);
        om.listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(OfflineRegion[] regions) {
                List<OfflineRegion> areas = new ArrayList<>();
                for (OfflineRegion r : regions) {
                    if (!"area".equals(kind(r))) continue;
                    areas.add(r);
                    OfflineRegionDefinition d = r.getDefinition();
                    LatLngBounds b = d.getBounds();
                    // already covered with margin? just make sure it is (still) downloading/complete
                    double m = 0.1; // ~10 km margin
                    if (b != null && lat > b.getLatSouth() + m && lat < b.getLatNorth() - m
                        && lon > b.getLonWest() + m && lon < b.getLonEast() - m) { resume(r); return; }
                }
                while (areas.size() >= MAX_AREAS) { areas.remove(0).delete(noopDelete()); }
                double dLat = AREA_KM / 111.0, dLon = AREA_KM / (111.0 * Math.cos(Math.toRadians(lat)));
                LatLngBounds bounds = new LatLngBounds.Builder()
                    .include(new LatLng(lat + dLat, lon + dLon)).include(new LatLng(lat - dLat, lon - dLon)).build();
                float ratio = c.getResources().getDisplayMetrics().density;
                create(c, new OfflineTilePyramidRegionDefinition(STYLE, bounds, 5, 14, ratio), "area");
            }
            @Override public void onError(String e) { Log.w(TAG, e); }
        });
    }

    /**
     * Saves a fixed box (west, south, east, north) at zoom 5-14, triggered by hand over adb for a region
     * bigger than the 50 km GPS area. Kind "box" is never evicted by area/route saving; a second identical
     * request only resumes the existing download. No Wi-Fi check: whoever runs the adb command chose to.
     */
    static void saveBox(Context c, double w, double s, double e, double n) {
        LatLngBounds bounds = new LatLngBounds.Builder().include(new LatLng(n, e)).include(new LatLng(s, w)).build();
        OfflineManager.getInstance(c).listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(OfflineRegion[] regions) {
                for (OfflineRegion r : regions) {
                    if ("box".equals(kind(r)) && bounds.equals(r.getDefinition().getBounds())) { resume(r); return; }
                }
                float ratio = c.getResources().getDisplayMetrics().density;
                create(c, new OfflineTilePyramidRegionDefinition(STYLE, bounds, 5, 14, ratio), "box");
            }
            @Override public void onError(String err) { Log.w(TAG, err); }
        });
    }

    /** Saves tiles along a route (the tiles the drive will touch). Wi-Fi only. */
    static void saveRoute(Context c, Route route) {
        if (!unmetered(c) || route.size() < 2) return;
        List<Point> pts = new ArrayList<>();
        int step = Math.max(1, route.size() / 400);
        for (int i = 0; i < route.size(); i += step) pts.add(Point.fromLngLat(route.lon[i], route.lat[i]));
        pts.add(Point.fromLngLat(route.lon[route.size() - 1], route.lat[route.size() - 1]));
        float ratio = c.getResources().getDisplayMetrics().density;
        OfflineManager.getInstance(c).listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(OfflineRegion[] regions) {
                List<OfflineRegion> routes = new ArrayList<>();
                for (OfflineRegion r : regions) if ("route".equals(kind(r))) routes.add(r);
                while (routes.size() >= MAX_ROUTES) routes.remove(0).delete(noopDelete());
                create(c, new OfflineGeometryRegionDefinition(STYLE, LineString.fromLngLats(pts), 10, 14, ratio), "route");
            }
            @Override public void onError(String e) { Log.w(TAG, e); }
        });
    }

    /**
     * Saves the map along a saved trip, kind "trip" tagged with the trip id. Unlike previewed routes it
     * is never evicted; it's deleted only with the trip. Wi-Fi only, like other automatic saving: on
     * cellular the trip is still saved and resumeUnfinished fills its map on the next Wi-Fi app start.
     */
    static void saveTrip(Context c, String tripId, Route route) {
        if (route.size() < 2) return;
        List<Point> pts = new ArrayList<>();
        int step = Math.max(1, route.size() / 400);
        for (int i = 0; i < route.size(); i += step) pts.add(Point.fromLngLat(route.lon[i], route.lat[i]));
        pts.add(Point.fromLngLat(route.lon[route.size() - 1], route.lat[route.size() - 1]));
        float ratio = c.getResources().getDisplayMetrics().density;
        create(c, new OfflineGeometryRegionDefinition(STYLE, LineString.fromLngLats(pts), 10, 14, ratio), "trip", tripId, unmetered(c));
    }

    static void deleteTrip(Context c, String tripId) {
        OfflineManager.getInstance(c).listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(OfflineRegion[] regions) {
                for (OfflineRegion r : regions) if ("trip".equals(kind(r)) && tripId.equals(meta(r).optString("id"))) r.delete(noopDelete());
            }
            @Override public void onError(String e) { Log.w(TAG, e); }
        });
    }

    /**
     * On Wi-Fi, restarts every saved region whose download didn't finish. MapLibre downloads only
     * while the app process is alive, so leaving the app (or the phone killing it) mid-save would
     * otherwise leave a hole forever. Called when the map opens.
     */
    static void resumeUnfinished(Context c) {
        if (!unmetered(c)) return;
        OfflineManager.getInstance(c).listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(OfflineRegion[] regions) {
                for (OfflineRegion r : regions) {
                    r.getStatus(new OfflineRegion.OfflineRegionStatusCallback() {
                        @Override public void onStatus(OfflineRegionStatus s) { if (!s.isComplete()) { Log.i(TAG, "resuming " + kind(r)); resume(r); } }
                        @Override public void onError(String e) { Log.w(TAG, e); }
                    });
                }
            }
            @Override public void onError(String e) { Log.w(TAG, e); }
        });
    }

    private static void create(Context c, OfflineRegionDefinition def, String kind) { create(c, def, kind, null, true); }

    /** @param start false defines the region without downloading yet (resumeUnfinished picks it up on Wi-Fi). */
    private static void create(Context c, OfflineRegionDefinition def, String kind, String id, boolean start) {
        byte[] meta;
        try { meta = new JSONObject().put("kind", kind).put("id", id == null ? "" : id).put("t", System.currentTimeMillis()).toString().getBytes(StandardCharsets.UTF_8); }
        catch (Exception e) { return; }
        OfflineManager.getInstance(c).createOfflineRegion(def, meta, new OfflineManager.CreateOfflineRegionCallback() {
            @Override public void onCreate(OfflineRegion r) { if (start) { Log.i(TAG, "saving " + kind); resume(r); } else Log.i(TAG, kind + " waits for Wi-Fi"); }
            @Override public void onError(String e) { Log.w(TAG, e); }
        });
    }

    private static void resume(OfflineRegion r) {
        r.setObserver(new OfflineRegion.OfflineRegionObserver() {
            @Override public void onStatusChanged(OfflineRegionStatus s) {
                if (s.isComplete()) {
                    Log.i(TAG, kind(r) + " saved: " + s.getCompletedTileCount() + " tiles, " + (s.getCompletedResourceSize() / 1024) + " KB");
                    r.setDownloadState(OfflineRegion.STATE_INACTIVE);
                    r.setObserver(null);
                }
            }
            @Override public void onError(OfflineRegionError e) { Log.w(TAG, e.getReason() + ": " + e.getMessage()); }
            @Override public void mapboxTileCountLimitExceeded(long limit) { Log.w(TAG, "tile limit " + limit); }
        });
        r.setDownloadState(OfflineRegion.STATE_ACTIVE); // only fetches what's missing
    }

    private static String kind(OfflineRegion r) { return meta(r).optString("kind"); }

    private static JSONObject meta(OfflineRegion r) {
        try { return new JSONObject(new String(r.getMetadata(), StandardCharsets.UTF_8)); }
        catch (Exception e) { return new JSONObject(); }
    }

    private static OfflineRegion.OfflineRegionDeleteCallback noopDelete() {
        return new OfflineRegion.OfflineRegionDeleteCallback() {
            @Override public void onDelete() {}
            @Override public void onError(String e) {}
        };
    }
}
