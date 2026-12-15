package com.carter.maps.nav;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A Valhalla route: decoded shape with cumulative distances, plus maneuvers. */
public final class Route {
    public static final class Maneuver {
        public int type;
        public String instruction = "", alert = "", pre = "", post = "", street = "";
        public int begin, end;          // shape indices
        public double beginDist;        // metres from route start to where this maneuver happens
        public double length;           // metres of road after the maneuver
        public double time;             // seconds for that stretch

        public boolean isStart() { return type == 1 || type == 2 || type == 3; }
        public boolean isArrival() { return type == 4 || type == 5 || type == 6; }
    }

    public final double[] lat, lon, cum; // cum[i] = metres from start to point i
    public final List<Maneuver> maneuvers;
    public final double length, time;    // metres, seconds
    /** Seconds of traffic delay included in {@link #time}, or -1 when the route has no traffic data. */
    public final double trafficDelay;
    public final String json;            // the Valhalla response this was parsed from (kept so a trip can be saved)

    private Route(double[] lat, double[] lon, List<Maneuver> m, double time, String json) { this(lat, lon, m, time, json, -1); }

    private Route(double[] lat, double[] lon, List<Maneuver> m, double time, String json, double trafficDelay) {
        this.lat = lat; this.lon = lon; this.maneuvers = m; this.time = time; this.json = json; this.trafficDelay = trafficDelay;
        cum = new double[lat.length];
        for (int i = 1; i < lat.length; i++) cum[i] = cum[i - 1] + Geo.dist(lat[i - 1], lon[i - 1], lat[i], lon[i]);
        length = cum.length == 0 ? 0 : cum[cum.length - 1];
        for (Maneuver x : m) x.beginDist = cum[Math.min(x.begin, cum.length - 1)];
    }

    public int size() { return lat.length; }

    /** This route with every maneuver's time scaled so the total matches a traffic-aware estimate. */
    public Route withTraffic(double totalSeconds, double delaySeconds) {
        double sum = 0;
        for (Maneuver m : maneuvers) sum += m.time;
        double f = sum > 0 ? totalSeconds / sum : 1;
        for (Maneuver m : maneuvers) m.time *= f;
        return new Route(lat, lon, maneuvers, totalSeconds, json, Math.max(0, delaySeconds));
    }

    /** Parses a Valhalla /route response (single leg or multi-leg). */
    public static Route parse(String json) throws Exception {
        JSONObject trip = new JSONObject(json).getJSONObject("trip");
        JSONArray legs = trip.getJSONArray("legs");
        List<double[]> pts = new ArrayList<>();
        List<Maneuver> man = new ArrayList<>();
        for (int li = 0; li < legs.length(); li++) {
            JSONObject leg = legs.getJSONObject(li);
            int offset = pts.isEmpty() ? 0 : pts.size() - 1;
            List<double[]> shape = decode(leg.getString("shape"));
            if (!pts.isEmpty()) shape.remove(0);
            pts.addAll(shape);
            JSONArray ms = leg.getJSONArray("maneuvers");
            for (int i = 0; i < ms.length(); i++) {
                JSONObject o = ms.getJSONObject(i);
                Maneuver m = new Maneuver();
                m.type = o.optInt("type");
                if (li < legs.length() - 1 && m.isArrival()) continue;   // intermediate stops
                if (li > 0 && m.isStart()) continue;
                m.instruction = o.optString("instruction", "");
                m.alert = o.optString("verbal_transition_alert_instruction", "");
                m.pre = o.optString("verbal_pre_transition_instruction", m.instruction);
                m.post = o.optString("verbal_post_transition_instruction", "");
                JSONArray st = o.optJSONArray("street_names");
                if (st == null) st = o.optJSONArray("begin_street_names");
                m.street = st != null && st.length() > 0 ? st.getString(0) : "";
                m.begin = o.optInt("begin_shape_index") + offset;
                m.end = o.optInt("end_shape_index") + offset;
                m.length = o.optDouble("length", 0) * 1609.344; // we always request miles
                m.time = o.optDouble("time", 0);
                man.add(m);
            }
        }
        double[] la = new double[pts.size()], lo = new double[pts.size()];
        for (int i = 0; i < la.length; i++) { la[i] = pts.get(i)[0]; lo[i] = pts.get(i)[1]; }
        return new Route(la, lo, man, trip.getJSONObject("summary").optDouble("time", 0), json);
    }

    /** Google polyline algorithm, precision 6 (Valhalla). */
    static List<double[]> decode(String s) {
        List<double[]> out = new ArrayList<>();
        int i = 0, lat = 0, lon = 0;
        while (i < s.length()) {
            int[] r = next(s, i); lat += r[0]; i = r[1];
            r = next(s, i); lon += r[0]; i = r[1];
            out.add(new double[]{lat / 1e6, lon / 1e6});
        }
        return out;
    }

    /** Google polyline algorithm, precision 6 (Valhalla). */
    public static String encode(double[] lat, double[] lon) {
        StringBuilder sb = new StringBuilder();
        long pLat = 0, pLon = 0;
        for (int i = 0; i < lat.length; i++) {
            long a = Math.round(lat[i] * 1e6), b = Math.round(lon[i] * 1e6);
            put(sb, a - pLat); put(sb, b - pLon);
            pLat = a; pLon = b;
        }
        return sb.toString();
    }

    private static void put(StringBuilder sb, long v) {
        v = v < 0 ? ~(v << 1) : v << 1;
        while (v >= 0x20) { sb.append((char) ((0x20 | (v & 0x1f)) + 63)); v >>= 5; }
        sb.append((char) (v + 63));
    }

    private static int[] next(String s, int i) {
        int result = 0, shift = 0, b;
        do { b = s.charAt(i++) - 63; result |= (b & 0x1f) << shift; shift += 5; } while (b >= 0x20);
        return new int[]{(result & 1) != 0 ? ~(result >> 1) : result >> 1, i};
    }
}
