package com.carter.maps;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.carter.maps.nav.NavEngine;
import com.carter.maps.nav.Route;
import com.carter.maps.nav.Speech;
import com.carter.maps.net.Router;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.location.LocationComponent;
import org.maplibre.android.location.LocationComponentActivationOptions;
import org.maplibre.android.location.LocationComponentOptions;
import org.maplibre.android.location.modes.CameraMode;
import org.maplibre.android.location.modes.RenderMode;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.offline.OfflineManager;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MapActivity extends Activity implements NavService.Listener, LocationListener {
    private static final int REQ_SEARCH = 2;
    private enum Mode { BROWSE, PREVIEW, DRIVE }

    private Mode mode = Mode.BROWSE;
    private static final long STAR_HOLD_MS = 400;
    private boolean starTap; // * is down and hasn't been held long enough to count as a hold
    private final Runnable starHold = () -> { starTap = false; openSearch(true); };
    private MapView mapView;
    private MapLibreMap map;
    private Style style;
    private LocationComponent puck;
    private LocationManager lm;
    private Location here;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();

    // overlay views
    private LinearLayout banner, card;
    private TurnArrowView arrow;
    private TextView bannerDist, bannerStreet, cardTitle, cardSub, cardNote, softL, softC, softR, credit;

    // preview / drive state
    private Place dest;
    private Route previewRoute;
    private boolean overview;
    private float zoomBucket = -1;
    private boolean areaChecked;
    private String tripId; // the saved trip being previewed, or null

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Clips.get(this); // starts rendering the distance phrases ("In half a mile") in the background
        MapLibre.getInstance(this);
        OfflineManager.getInstance(this).setMaximumAmbientCacheSize(200L * 1024 * 1024, null);
        Offline.resumeUnfinished(this); // finish any map save cut short by leaving the app
        // adb: am start -n com.carter.maps/.MapActivity --es save_box "west,south,east,north" (see docs/maps.md)
        String box = getIntent().getStringExtra("save_box");
        if (box != null) {
            String[] v = box.split(",");
            Offline.saveBox(this, Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]));
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF6F3EE);
        mapView = new MapView(this);
        mapView.setFocusable(false);
        root.addView(mapView, new FrameLayout.LayoutParams(-1, -1));
        buildOverlay(root);
        setContentView(root);
        Look.edgeToEdge(this, root, 0x00000000);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        Look.hideTclMenuBar(this);

        mapView.onCreate(b);
        mapView.getMapAsync(m -> {
            map = m;
            map.getUiSettings().setLogoEnabled(false);
            map.getUiSettings().setAttributionEnabled(false);
            map.getUiSettings().setCompassEnabled(false);
            map.setMinZoomPreference(3);
            // --- data saving: no speculative downloads, and coarser tiles toward the horizon when tilted
            map.setPrefetchesTiles(false);
            map.setTileLodPitchThreshold(Math.toRadians(25));
            map.setTileLodScale(1.6);
            map.setTileLodMinRadius(2);
            map.setStyle(new Style.Builder().fromUri("asset://style.json"), s -> { style = s; onStyle(); });
        });

        lm = getSystemService(LocationManager.class);
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.RECORD_AUDIO);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    // ================================================================ overlay UI
    private void buildOverlay(FrameLayout root) {
        int p = Look.dp(this, 10);

        banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackground(Look.roundedBottom(Look.BANNER, Look.dp(this, 16)));
        banner.setPadding(p, Look.dp(this, 26), p, p);
        arrow = new TurnArrowView(this, 0xFFFFFFFF);
        banner.addView(arrow, new LinearLayout.LayoutParams(Look.dp(this, 56), Look.dp(this, 56)));
        LinearLayout bt = new LinearLayout(this);
        bt.setOrientation(LinearLayout.VERTICAL);
        bt.setPadding(Look.dp(this, 8), 0, 0, 0);
        bannerDist = Look.text(this, "", 28, 0xFFFFFFFF, Look.BOLD);
        bannerStreet = Look.text(this, "", 16, Look.BANNER_DIM, Look.BOLD);
        bannerStreet.setMaxLines(2);
        bannerStreet.setPadding(0, Look.dp(this, 3), 0, 0);
        bt.addView(bannerDist);
        bt.addView(bannerStreet);
        banner.addView(bt, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(banner, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        credit = Look.text(this, "© OpenStreetMap", 9, Look.DIM, Look.MEDIUM);
        credit.setPadding(Look.dp(this, 8), 0, 0, Look.dp(this, 3));
        bottom.addView(credit);

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(Look.roundedTop(Look.SHEET, Look.dp(this, 16)));
        sheet.setElevation(Look.dp(this, 6));

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Look.dp(this, 14), Look.dp(this, 10), Look.dp(this, 14), Look.dp(this, 2));
        cardTitle = Look.text(this, "", 20, Look.INK, Look.BOLD);
        cardTitle.setMaxLines(1);
        cardTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cardSub = Look.text(this, "", 14, Look.DIM, Look.MEDIUM);
        cardSub.setPadding(0, Look.dp(this, 3), 0, 0);
        cardNote = Look.text(this, "", 12, Look.FAINT, Look.MEDIUM);
        cardNote.setPadding(0, Look.dp(this, 2), 0, 0);
        card.addView(cardTitle);
        card.addView(cardSub);
        card.addView(cardNote);
        sheet.addView(card);

        LinearLayout soft = new LinearLayout(this);
        soft.setPadding(Look.dp(this, 14), Look.dp(this, 6), Look.dp(this, 14), Look.dp(this, 7));
        softL = soft(Gravity.START); softC = soft(Gravity.CENTER); softR = soft(Gravity.END);
        soft.addView(softL, new LinearLayout.LayoutParams(0, -2, 1));
        soft.addView(softC, new LinearLayout.LayoutParams(0, -2, 1));
        soft.addView(softR, new LinearLayout.LayoutParams(0, -2, 1));
        sheet.addView(soft);
        bottom.addView(sheet);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    private TextView soft(int gravity) {
        TextView t = Look.text(this, "", 15, Look.BLUE, Look.BOLD);
        t.setGravity(gravity);
        return t;
    }

    private void softKeys(String l, String c, String r) { softL.setText(l); softC.setText(c); softR.setText(r); }

    private void cardText(String title, String sub, String note) {
        cardTitle.setText(title);
        cardTitle.setVisibility(title == null ? View.GONE : View.VISIBLE);
        cardSub.setText(sub);
        cardSub.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        cardNote.setText(note);
        cardNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        card.setVisibility(title == null && sub == null && note == null ? View.GONE : View.VISIBLE);
    }

    // ================================================================ map + location
    @SuppressLint("MissingPermission")
    private void onStyle() {
        Bitmap pin = bitmap(R.drawable.ic_pin);
        style.addImage("pin", pin);
        style.addSource(new GeoJsonSource("route"));
        style.addSource(new GeoJsonSource("dest"));
        style.addLayerBelow(new LineLayer("route-case", "route").withProperties(
            PropertyFactory.lineColor(Look.BLUE_DARK),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineWidth(Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(),
                Expression.stop(8, 4f), Expression.stop(13, 7f), Expression.stop(16, 13f), Expression.stop(19, 26f)))), "road-label");
        style.addLayerBelow(new LineLayer("route-line", "route").withProperties(
            PropertyFactory.lineColor(0xFF3B8CF7),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineWidth(Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(),
                Expression.stop(8, 2.5f), Expression.stop(13, 5f), Expression.stop(16, 9f), Expression.stop(19, 19f)))), "road-label");
        style.addLayer(new SymbolLayer("dest-pin", "dest").withProperties(
            PropertyFactory.iconImage("pin"), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)));

        LocationComponentOptions opts = LocationComponentOptions.builder(this)
            .gpsDrawable(R.drawable.car)
            .accuracyAlpha(0.12f)
            .accuracyColor(Look.BLUE)
            .pulseEnabled(false)
            .elevation(2f)
            .trackingGesturesManagement(true)
            .build();
        puck = map.getLocationComponent();
        puck.activateLocationComponent(LocationComponentActivationOptions.builder(this, style)
            .locationComponentOptions(opts).useDefaultLocationEngine(false).build());
        if (hasLocationPermission()) puck.setLocationComponentEnabled(true);
        puck.setMaxAnimationFps(30);

        here = bestLastKnown();
        if (here != null) {
            puck.forceLocationUpdate(here);
            map.moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder()
                .target(new LatLng(here.getLatitude(), here.getLongitude())).zoom(15).build()));
        } else {
            map.moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder()
                .target(new LatLng(39.5, -98.35)).zoom(3).build()));
        }
        if (NavService.running()) enterDrive(); else enterBrowse();
    }

    private Bitmap bitmap(int res) {
        Drawable d = getDrawable(res);
        Bitmap b = Bitmap.createBitmap(d.getIntrinsicWidth(), d.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, c.getWidth(), c.getHeight());
        d.draw(c);
        return b;
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private Location bestLastKnown() {
        if (!hasLocationPermission()) return null;
        Location best = null;
        for (String p : lm.getProviders(true)) {
            Location l = lm.getLastKnownLocation(p);
            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
        }
        return best;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (hasLocationPermission() && puck != null && style != null) {
            puck.setLocationComponentEnabled(true);
            startBrowseLocation();
        }
    }

    @SuppressLint("MissingPermission")
    private void startBrowseLocation() {
        if (!hasLocationPermission()) return;
        lm.removeUpdates(this);
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER})
            if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 2000, 3, this, Looper.getMainLooper());
    }

    @Override public void onLocationChanged(Location l) {
        if (here != null && LocationManager.NETWORK_PROVIDER.equals(l.getProvider())
            && LocationManager.GPS_PROVIDER.equals(here.getProvider()) && l.getTime() - here.getTime() < 10000) return;
        boolean first = here == null;
        here = l;
        if (!areaChecked && l.getAccuracy() < 200) { areaChecked = true; Offline.ensureArea(this, l.getLatitude(), l.getLongitude()); }
        if (mode == Mode.DRIVE || puck == null) return;
        puck.forceLocationUpdate(l);
        if (first && mode == Mode.BROWSE) recenter();
        if (mode == Mode.BROWSE) cardText(null, null, l.getAccuracy() > 50 ? "finding you…" : null);
    }

    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle e) {}

    // ================================================================ modes
    private void enterBrowse() {
        mode = Mode.BROWSE;
        dest = null; previewRoute = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        banner.setVisibility(View.GONE);
        credit.setVisibility(View.VISIBLE);
        setRoute(null, null);
        softKeys("search", "◎", "speak");
        cardText(null, null, here == null ? "finding you…" : null);
        if (puck != null) {
            puck.setRenderMode(RenderMode.NORMAL);
            puck.setCameraMode(CameraMode.NONE);
            map.moveCamera(CameraUpdateFactory.paddingTo(0, 0, 0, 0));
            map.easeCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder().tilt(0).bearing(0).build()), 600);
            if (here != null) puck.forceLocationUpdate(here);
        }
        startBrowseLocation();
    }

    private void recenter() {
        if (puck == null || here == null) return;
        puck.setCameraMode(CameraMode.TRACKING, 600, Math.max(15, map.getCameraPosition().zoom), 0.0, 0.0, null);
    }

    private void openSearch(boolean voice) {
        Intent i = new Intent(this, SearchActivity.class).putExtra("voice", voice);
        if (here != null) i.putExtra("here_lat", here.getLatitude()).putExtra("here_lon", here.getLongitude());
        startActivityForResult(i, REQ_SEARCH);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SEARCH && res == RESULT_OK) {
            Trip t = data != null && data.hasExtra("trip") ? Trip.find(this, data.getStringExtra("trip")) : null;
            if (t != null) { enterTrip(t); return; }
            Place p = Place.from(data);
            if (p != null) enterPreview(p);
        }
    }

    private void previewScreen(Place p, String status) {
        mode = Mode.PREVIEW;
        dest = p;
        previewRoute = null;
        banner.setVisibility(View.GONE);
        credit.setVisibility(View.VISIBLE);
        softKeys("back", "", "");
        cardText(p.name, status, p.detail.isEmpty() ? null : p.detail);
        ((GeoJsonSource) style.getSource("dest")).setGeoJson(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)));
    }

    /** Opens a saved trip: its stored route, no network needed. */
    private void enterTrip(Trip t) {
        previewScreen(t.dest, "opening saved trip…");
        tripId = t.id;
        try { showPreview(t.dest, t.route()); }
        catch (Exception e) { cardText(t.dest.name, "saved trip is unreadable", "unsave it and save it again"); softKeys("back", "", "unsave"); }
    }

    private void enterPreview(Place p) {
        previewScreen(p, "finding a route…");
        tripId = null;
        Location from = here;
        if (from == null) {
            cardText(p.name, "waiting for your location…", "go outside or near a window for GPS");
            map.easeCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(p.lat, p.lon), 14), 600);
            main.postDelayed(() -> { if (mode == Mode.PREVIEW && dest == p && here != null) enterPreview(p); }, 3000);
            return;
        }
        net.execute(() -> {
            try {
                Route r = Router.route(from.getLatitude(), from.getLongitude(), Double.NaN, p.lat, p.lon);
                main.post(() -> showPreview(p, r));
            } catch (Exception e) {
                main.post(() -> { if (mode == Mode.PREVIEW && dest == p) { cardText(p.name, "couldn't get directions", "check your data connection"); softKeys("back", "retry", ""); } });
            }
        });
    }

    private void showPreview(Place p, Route r) {
        if (mode != Mode.PREVIEW || dest != p) return;
        previewRoute = r;
        Clips.get(this).prepare(r); // render the voice while you look at the preview
        String arrive = "arrive " + Fmt.arrival(r.time);
        if (r.trafficDelay >= 60) arrive += " · +" + Math.round(r.trafficDelay / 60) + " min traffic";
        cardText(p.name, Fmt.eta(r.time) + " · " + Fmt.miles(r.length), arrive);
        softKeys("back", "go", tripId == null ? "save" : "unsave");
        setRoute(r, null);
        fitRoute(r, 0);
        if (tripId == null) Offline.saveRoute(this, r); // a saved trip already has its own map
    }

    /** Right soft key in preview: keep this route (and its map) as a saved trip, or remove it. */
    private void toggleSaved() {
        try {
            if (tripId == null) {
                if (previewRoute == null) return;
                Trip t = Trip.save(this, dest, previewRoute);
                tripId = t.id;
                Offline.saveTrip(this, t.id, previewRoute);
                softR.setText("unsave");
                cardNote.setText(Offline.unmetered(this) ? "saved: find it in search" : "saved: map downloads next time on Wi-Fi");
            } else {
                Trip.remove(this, tripId);
                Offline.deleteTrip(this, tripId);
                tripId = null;
                softR.setText(previewRoute == null ? "" : "save");
                cardNote.setText("removed from saved trips");
            }
            cardNote.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            cardNote.setText("couldn't save: " + e.getMessage());
            cardNote.setVisibility(View.VISIBLE);
        }
    }

    private void fitRoute(Route r, int fromIndex) {
        LatLngBounds.Builder bb = new LatLngBounds.Builder();
        int step = Math.max(1, (r.size() - fromIndex) / 200);
        for (int i = fromIndex; i < r.size(); i += step) bb.include(new LatLng(r.lat[i], r.lon[i]));
        bb.include(new LatLng(r.lat[r.size() - 1], r.lon[r.size() - 1]));
        if (here != null) bb.include(new LatLng(here.getLatitude(), here.getLongitude()));
        int pad = Look.dp(this, 24);
        int top = banner.getVisibility() == View.VISIBLE ? banner.getHeight() + pad : pad * 2;
        int bottom = ((View) card.getParent()).getHeight() + pad;
        try {
            map.easeCamera(CameraUpdateFactory.newLatLngBounds(bb.build(), pad, top, pad, bottom), 700);
        } catch (Exception ignored) {}
    }

    private void startNav(boolean sim) {
        if (previewRoute == null || dest == null) return;
        NavService.pendingRoute = previewRoute;
        NavService.pendingDest = dest;
        if (!sim) Place.remember(this, dest); // recents are places you've driven to, not browsed or demoed
        startForegroundService(new Intent(this, NavService.class).putExtra(NavService.EXTRA_SIM, sim));
        enterDrive();
    }

    private void enterDrive() {
        mode = Mode.DRIVE;
        overview = false;
        zoomBucket = -1;
        lm.removeUpdates(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        credit.setVisibility(View.GONE);
        banner.setVisibility(View.VISIBLE);
        bannerDist.setText("starting…");
        bannerStreet.setText(dest != null ? dest.name : "");
        arrow.setType(1);
        Speaker sp = NavService.speaker();
        softKeys(sp != null && sp.isMuted() ? "unmute" : "mute", "overview", "end");
        if (dest == null) dest = NavService.destination();
        cardText("", "", null);
        if (puck != null) {
            puck.setRenderMode(RenderMode.GPS);
            follow();
        }
        NavService.setListener(this);
    }

    private void follow() {
        overview = false;
        softC.setText("overview");
        int h = mapView.getHeight();
        puck.setCameraMode(CameraMode.TRACKING_GPS, 800, 17.0, null, 45.0, null);
        puck.paddingWhileTracking(new double[]{0, h * 0.42, 0, 0});
    }

    // ================================================================ NavService.Listener
    @Override public void onNav(NavEngine.Update u, Location raw, Route route) {
        runOnUiThread(() -> {
            if (mode != Mode.DRIVE || puck == null) return;
            lastRouteSeen = route;
            Location show = new Location(raw);
            if (u.offDist < 35) { show.setLatitude(u.lat); show.setLongitude(u.lon); show.setBearing((float) u.bearing); }
            puck.forceLocationUpdate(show);
            here = raw;

            Route.Maneuver m = route.maneuvers.get(Math.max(0, u.next));
            arrow.setType(u.arrived ? 4 : m.type);
            if (u.arrived) {
                bannerDist.setText("arrived");
                bannerStreet.setText(dest != null ? dest.name : "");
            } else {
                bannerDist.setText(Speech.shortDistance(u.distToNext));
                bannerStreet.setText(m.isArrival() ? (dest != null ? dest.name : "destination") : (m.street.isEmpty() ? m.instruction : m.street));
            }
            cardText(Fmt.arrival(u.etaSeconds), Fmt.eta(u.etaSeconds) + " · " + Fmt.miles(u.remaining), NavService.buzzOn(this) ? null : "turn buzz off · 0 to turn on");
            cardTitle.append("  arrival");

            // remaining route only
            int idx = 0;
            while (idx < route.size() - 1 && route.cum[idx + 1] <= u.along) idx++;
            setRoute(route, u.offDist < 35 ? new double[]{u.lat, u.lon, idx} : null);

            // zoom out on faster roads
            float speed = raw.hasSpeed() ? raw.getSpeed() : 0;
            float bucket = speed > 24 ? 15f : speed > 14 ? 16f : 17f;
            if (!overview && bucket != zoomBucket) { zoomBucket = bucket; puck.zoomWhileTracking(bucket, 1500); }
        });
    }

    @Override public void onRerouting() {
        runOnUiThread(() -> { if (mode == Mode.DRIVE) { bannerDist.setText("rerouting…"); bannerStreet.setText(""); } });
    }

    @Override public void onEnded() {
        runOnUiThread(() -> { if (mode == Mode.DRIVE) enterBrowse(); });
    }

    // ================================================================ route drawing
    /** Draws the route; if `from` = {lat, lon, index} only the part ahead of you is drawn. */
    private void setRoute(Route r, double[] from) {
        if (style == null) return;
        GeoJsonSource src = (GeoJsonSource) style.getSource("route");
        GeoJsonSource dst = (GeoJsonSource) style.getSource("dest");
        if (r == null) {
            src.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(new ArrayList<>())));
            dst.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(new ArrayList<>())));
            return;
        }
        List<Point> pts = new ArrayList<>();
        int start = 0;
        if (from != null) { pts.add(Point.fromLngLat(from[1], from[0])); start = (int) from[2] + 1; }
        for (int i = start; i < r.size(); i++) pts.add(Point.fromLngLat(r.lon[i], r.lat[i]));
        if (pts.size() < 2) pts.add(Point.fromLngLat(r.lon[r.size() - 1], r.lat[r.size() - 1]));
        src.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts)));
        dst.setGeoJson(Feature.fromGeometry(Point.fromLngLat(r.lon[r.size() - 1], r.lat[r.size() - 1])));
    }

    // ================================================================ keys
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (map == null) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode();
        // On the map, tap * zooms out (on release) and hold * opens voice search, matching the
        // phone's hold-* voice typing everywhere else.
        // A timer decides tap vs hold because this phone doesn't deliver * auto-repeats to the app
        // (an injected long-press arrived as just down + up when tested on the T408DL).
        if (k == KeyEvent.KEYCODE_STAR && mode == Mode.BROWSE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                starTap = true;
                main.removeCallbacks(starHold);
                main.postDelayed(starHold, STAR_HOLD_MS);
            } else if (e.getAction() == KeyEvent.ACTION_UP && starTap) {
                starTap = false;
                main.removeCallbacks(starHold);
                zoom(k);
            }
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        // Holding a key auto-repeats ACTION_DOWN. A held speak key opened a new voice search per
        // repeat, each grabbing the mic, which made it flicker in and out.
        if ((k == KeyEvent.KEYCODE_SOFT_LEFT || k == KeyEvent.KEYCODE_SOFT_RIGHT) && e.getRepeatCount() > 0) return true;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        switch (mode) {
            case BROWSE:
                if (k == KeyEvent.KEYCODE_SOFT_LEFT) { openSearch(false); return true; }
                if (k == KeyEvent.KEYCODE_SOFT_RIGHT) { openSearch(true); return true; }
                if (ok) { recenter(); return true; }
                if (pan(k) || zoom(k)) return true;
                break;
            case PREVIEW:
                if (k == KeyEvent.KEYCODE_SOFT_LEFT || k == KeyEvent.KEYCODE_BACK) { enterBrowse(); return true; }
                if (ok && previewRoute == null && dest != null) { enterPreview(dest); return true; }
                if (ok) { startNav(false); return true; }
                if (k == KeyEvent.KEYCODE_SOFT_RIGHT) { toggleSaved(); return true; }
                if (k == KeyEvent.KEYCODE_0) { startNav(true); return true; } // demo (simulated drive)
                if (pan(k) || zoom(k)) return true;
                break;
            case DRIVE:
                if (k == KeyEvent.KEYCODE_SOFT_RIGHT) { NavService.stop(this); enterBrowse(); return true; }
                if (k == KeyEvent.KEYCODE_SOFT_LEFT) {
                    Speaker sp = NavService.speaker();
                    if (sp != null) { sp.setMuted(!sp.isMuted()); softL.setText(sp.isMuted() ? "unmute" : "mute"); }
                    return true;
                }
                if (ok) {
                    if (overview) follow();
                    else {
                        overview = true;
                        softC.setText("follow");
                        puck.setCameraMode(CameraMode.NONE);
                        map.easeCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder().tilt(0).bearing(0).build()), 300);
                        main.postDelayed(() -> { Route r = currentRoute(); if (r != null) fitRoute(r, 0); }, 350);
                    }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_BACK) { moveTaskToBack(true); return true; }
                if (k == KeyEvent.KEYCODE_0) { // turn buzz on/off, takes effect at the next turn
                    boolean on = !NavService.buzzOn(this);
                    NavService.setBuzz(this, on);
                    cardNote.setText(on ? "turn buzz on" : "turn buzz off · 0 to turn on");
                    cardNote.setVisibility(View.VISIBLE);
                    return true;
                }
                if (zoom(k)) return true;
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    private Route lastRouteSeen;
    private Route currentRoute() { return lastRouteSeen != null ? lastRouteSeen : previewRoute; }

    private boolean pan(int k) {
        float d = Look.dp(this, 70);
        float dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? d : k == KeyEvent.KEYCODE_DPAD_RIGHT ? -d : 0;
        float dy = k == KeyEvent.KEYCODE_DPAD_UP ? d : k == KeyEvent.KEYCODE_DPAD_DOWN ? -d : 0;
        if (dx == 0 && dy == 0) return false;
        if (puck != null) puck.setCameraMode(CameraMode.NONE);
        map.scrollBy(dx, dy, 200);
        return true;
    }

    private boolean zoom(int k) {
        if (k == KeyEvent.KEYCODE_POUND || k == KeyEvent.KEYCODE_3) { map.animateCamera(CameraUpdateFactory.zoomIn(), 250); return true; }
        if (k == KeyEvent.KEYCODE_STAR || k == KeyEvent.KEYCODE_1) { map.animateCamera(CameraUpdateFactory.zoomOut(), 250); return true; }
        return false;
    }

    // ================================================================ lifecycle
    @Override protected void onStart() {
        super.onStart();
        mapView.onStart();
        if (style != null && mode != Mode.DRIVE) startBrowseLocation();
    }
    @Override protected void onResume() {
        super.onResume();
        mapView.onResume();
        if (mode == Mode.DRIVE && !NavService.running()) enterBrowse();
        else if (mode == Mode.DRIVE) NavService.setListener(this);
    }
    @Override protected void onPause() { super.onPause(); mapView.onPause(); }
    @Override protected void onStop() {
        super.onStop();
        mapView.onStop();
        if (mode != Mode.DRIVE) lm.removeUpdates(this);
    }
    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); mapView.onSaveInstanceState(o); }
    @Override public void onLowMemory() { super.onLowMemory(); mapView.onLowMemory(); }
    @Override protected void onDestroy() {
        NavService.setListener(null);
        lm.removeUpdates(this);
        net.shutdownNow();
        mapView.onDestroy();
        super.onDestroy();
    }
}
