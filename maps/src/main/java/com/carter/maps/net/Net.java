package com.carter.maps.net;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Minimal blocking HTTP; call from a background thread. */
public final class Net {
    private static final String UA = "FlipMaps/1.0 (personal dumbphone navigation)";
    private Net() {}

    public static String get(String url) throws Exception { return send(url, null); }

    public static String postJson(String url, String body) throws Exception { return send(url, body); }

    private static String send(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json");
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
        String text = buf.toString("UTF-8");
        if (code >= 400) throw new Exception("HTTP " + code + ": " + text.substring(0, Math.min(200, text.length())));
        return text;
    }
}
