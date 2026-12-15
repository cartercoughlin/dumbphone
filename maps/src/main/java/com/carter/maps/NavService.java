package com.carter.maps;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.carter.maps.nav.Geo;
import com.carter.maps.nav.NavEngine;
import com.carter.maps.nav.Route;
import com.carter.maps.net.Router;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground navigation session: GPS (or a simulated drive) -> NavEngine -> voice + UI listeners.
 * Keeps guiding with the screen off or the flip closed.
 */
public class NavService extends Service implements LocationListener {
    public interface Listener {
        void onNav(NavEngine.Update u, Location raw, Route route);
        void onRerouting();
        void onEnded();
    }

    static final String EXTRA_SIM = "sim";
    private static final String CHANNEL = "nav";
    private static final long REROUTE_GAP_MS = 10000;

    // ---- single in-process session, shared with MapActivity
    static Route pendingRoute;
    static Place pendingDest;
    private static NavService instance;
    private static Listener listener;

    static boolean running() { return instance != null; }
    static void setListener(Listener l) { listener = l; if (l != null && instance != null && instance.last != null) l.onNav(instance.last, instance.lastRaw, instance.engine.route()); }
    static Speaker speaker() { return instance == null ? null : instance.speaker; }
    static Place destination() { return instance == null ? null : instance.dest; }
    static void stop(Context c) { c.stopService(new Intent(c, NavService.class)); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private NavEngine engine;
    private Place dest;
    private Speaker speaker;
    private LocationManager lm;
    private PowerManager.WakeLock wake;
    private NavEngine.Update last;
    private Location lastRaw;
    private long lastReroute;
    private boolean rerouting, sim, ended;
    private double simAlong;
    private int ticks;

    @Override public IBinder onBind(Intent i) { return null; }

    @SuppressLint("MissingPermission")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (pendingRoute == null || pendingDest == null) { stopSelf(); return START_NOT_STICKY; }
        engine = new NavEngine(pendingRoute);
        Clips.get(this).prepare(pendingRoute);
        dest = pendingDest;
        pendingRoute = null;
        sim = intent != null && intent.getBooleanExtra(EXTRA_SIM, false);
        instance = this;
        if (speaker == null) speaker = new Speaker(this);
        startForeground(1, notification("Starting…"));
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "maps:nav");
        wake.acquire(6 * 60 * 60 * 1000L);

        lm = getSystemService(LocationManager.class);
        if (sim) { simAlong = 0; main.postDelayed(simTick, 1500); }
        else lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper());
        return START_NOT_STICKY;
    }

    // ---- simulated drive along the current route (~30 mph, slowing for turns)
    private final Runnable simTick = new Runnable() {
        @Override public void run() {
            if (ended || engine == null) return;
            Route r = engine.route();
            double speed = 13.4;
            for (Route.Maneuver m : r.maneuvers) {
                double d = m.beginDist - simAlong;
                if (d > -20 && d < 60) { speed = 6; break; }
            }
            simAlong = Math.min(r.length, simAlong + speed);
            int i = 0;
            while (i < r.size() - 2 && r.cum[i + 1] < simAlong) i++;
            double seg = r.cum[i + 1] - r.cum[i], t = seg == 0 ? 0 : (simAlong - r.cum[i]) / seg;
            Location l = new Location("sim");
            l.setLatitude(r.lat[i] + t * (r.lat[i + 1] - r.lat[i]));
            l.setLongitude(r.lon[i] + t * (r.lon[i + 1] - r.lon[i]));
            l.setBearing((float) Geo.bearing(r.lat[i], r.lon[i], r.lat[i + 1], r.lon[i + 1]));
            l.setSpeed((float) speed);
            l.setAccuracy(5);
            l.setTime(System.currentTimeMillis());
            onLocationChanged(l);
            main.postDelayed(this, 1000);
        }
    };

    @Override public void onLocationChanged(Location l) {
        if (ended || engine == null) return;
        lastRaw = l;
        if (BuildConfig.DEBUG && ++ticks % 15 == 0)
            android.util.Log.i("MapsData", "t=" + ticks + "s rx=" + android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
                + " tx=" + android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid()));
        NavEngine.Update u = engine.update(l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0, System.currentTimeMillis());
        last = u;
        for (String s : u.speak) speaker.say(s);
        if (u.offRoute && !rerouting && System.currentTimeMillis() - lastReroute > REROUTE_GAP_MS) reroute(l);
        if (listener != null) listener.onNav(u, l, engine.route());
        updateNotification(u);
        if (u.arrived) main.postDelayed(this::finish, 8000);
    }

    private void reroute(Location from) {
        rerouting = true;
        lastReroute = System.currentTimeMillis();
        speaker.say("Rerouting.");
        if (listener != null) listener.onRerouting();
        double heading = from.hasBearing() && from.getSpeed() > 2 ? from.getBearing() : Double.NaN;
        net.execute(() -> {
            try {
                Route r = Router.route(from.getLatitude(), from.getLongitude(), heading, dest.lat, dest.lon);
                main.post(() -> { Clips.get(this).prepare(r); engine.setRoute(r); engine.markRerouted(); rerouting = false; });
            } catch (Exception e) {
                main.post(() -> rerouting = false); // try again after REROUTE_GAP_MS
            }
        });
    }

    private void finish() {
        if (ended) return;
        ended = true;
        if (listener != null) listener.onEnded();
        stopSelf();
    }

    private Notification notification(String text) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Navigation", NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MapActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav)
            .setContentTitle(dest == null ? "Navigating" : dest.name)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .build();
    }

    private long lastNotif;
    private void updateNotification(NavEngine.Update u) {
        if (System.currentTimeMillis() - lastNotif < 15000) return;
        lastNotif = System.currentTimeMillis();
        getSystemService(NotificationManager.class).notify(1, notification(Fmt.eta(u.etaSeconds) + " · " + Fmt.miles(u.remaining)));
    }

    @Override public void onDestroy() {
        ended = true;
        main.removeCallbacksAndMessages(null);
        if (lm != null) lm.removeUpdates(this);
        if (speaker != null) speaker.shutdown();
        if (wake != null && wake.isHeld()) wake.release();
        net.shutdownNow();
        instance = null;
        if (listener != null) listener.onEnded();
        super.onDestroy();
    }

    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, android.os.Bundle b) {}
}
