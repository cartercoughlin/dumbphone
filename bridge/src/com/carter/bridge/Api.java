package com.carter.bridge;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** One POST to the Twilio Function. Run off the main thread. */
final class Api {
    private Api() {}

    /** Returns null on success, or a short lowercase reason to show. */
    static String requestCall(android.content.Context ctx, String url, String secret, String ten, String name) {
        HttpURLConnection c = null;
        try {
            String body = "secret=" + enc(secret) + "&to=" + enc(ten) + "&name=" + enc(name == null ? "" : name);
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
            String err = null, from = null;
            try {
                JSONObject o = new JSONObject(text);
                err = o.optString("error", null);
                from = o.optString("from", null);
            } catch (Exception ignored) {}
            if (code == 200) {
                if (from != null && from.startsWith("+")) Store.prefs(ctx).edit().putString("iphone", from).apply();
                return null;
            }
            return err != null ? err.toLowerCase() : "server said " + code;
        } catch (java.net.UnknownHostException e) {
            return "no connection";
        } catch (java.net.SocketTimeoutException e) {
            return "timed out";
        } catch (Exception e) {
            return e.getClass().getSimpleName().toLowerCase();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String enc(String s) throws java.io.UnsupportedEncodingException { return URLEncoder.encode(s, "UTF-8"); }

    private static String read(InputStream in) throws java.io.IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = i.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}
