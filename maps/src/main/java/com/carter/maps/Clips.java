package com.carter.maps;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import com.carter.maps.nav.NavEngine;
import com.carter.maps.nav.Route;
import com.carter.maps.nav.Speech;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pre-rendered voice clips. The neural voice takes about twice as long to synthesize as to speak on
 * this phone, so speaking live would announce turns seconds late. Instead, as soon as a route is
 * known, every phrase it can say is rendered to a WAV in the background and {@link Speaker} plays
 * the file instantly. "In half a mile, turn right…" is split into a distance clip (a small fixed set,
 * rendered once and kept) and the instruction clip.
 *
 * Renders one phrase at a time: Android's TTS service has a single queue shared with live speech,
 * so a long backlog would delay any phrase that still has to be spoken live.
 */
final class Clips {
    private static final String TAG = "maps";
    private static final Pattern SPLIT = Pattern.compile("^(In [^,]+), (.+)$");
    private static final int KEEP = 400;  // clip files kept on disk before the oldest are pruned

    private static Clips instance;

    static synchronized Clips get(Context c) {
        if (instance == null) instance = new Clips(c.getApplicationContext());
        return instance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Deque<String> todo = new ArrayDeque<>();
    private final File dir;
    private TextToSpeech tts;
    private boolean ready, busy;

    private Clips(Context c) {
        String engine = Speaker.engine(c);
        dir = new File(c.getFilesDir(), "voice/" + (engine == null ? "default" : engine));
        dir.mkdirs();
        prune();
        tts = new TextToSpeech(c, status -> main.post(() -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.US);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { main.post(() -> finished(id, true)); }
                @Override public void onError(String id) { main.post(() -> finished(id, false)); }
            });
            ready = true;
            List<String> base = new ArrayList<>(Speech.prefixes());
            base.add("Rerouting.");
            base.add("You have arrived.");
            want(base);
        }), engine);
    }

    /** Queue a route's phrases, in driving order, ahead of anything queued for an older route. */
    void prepare(Route r) {
        main.post(() -> {
            todo.clear();
            want(NavEngine.phrases(r));
            want(Speech.prefixes());
        });
    }

    /** The clip files that say this text, in order, or null if any isn't rendered yet. */
    List<File> files(String text) {
        List<File> out = new ArrayList<>();
        for (String part : split(text)) {
            File f = file(part);
            if (!f.exists()) return null;
            out.add(f);
        }
        return out;
    }

    static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = SPLIT.matcher(text);
        if (m.matches() && Speech.prefixes().contains(m.group(1))) { out.add(m.group(1)); out.add(m.group(2)); }
        else out.add(text);
        return out;
    }

    private void want(Collection<String> texts) {
        for (String t : texts) {
            for (String part : split(Speech.clean(t))) {
                if (part.isEmpty() || file(part).exists() || todo.contains(part)) continue;
                todo.addLast(part);
            }
        }
        pump();
    }

    private void pump() {
        if (!ready || busy || todo.isEmpty()) return;
        String text = todo.pollFirst();
        File f = file(text);
        if (f.exists()) { pump(); return; }
        busy = true;
        File tmp = new File(f.getPath() + ".tmp");
        Bundle p = new Bundle();
        int r = tts.synthesizeToFile(text, p, tmp, f.getName());
        if (r != TextToSpeech.SUCCESS) { busy = false; Log.w(TAG, "synthesizeToFile refused: " + text); }
    }

    private void finished(String id, boolean ok) {
        File f = new File(dir, id), tmp = new File(f.getPath() + ".tmp");
        if (ok && tmp.length() > 44) tmp.renameTo(f); else tmp.delete();
        busy = false;
        pump();
    }

    private File file(String text) {
        return new File(dir, key(text) + ".wav");
    }

    /** Same clip regardless of a leading capital ("Turn right" / "turn right"). */
    private static String key(String text) {
        String t = Speech.clean(text);
        if (!t.isEmpty()) t = Character.toLowerCase(t.charAt(0)) + t.substring(1);
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(t.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(t.hashCode());
        }
    }

    private void prune() {
        File[] fs = dir.listFiles();
        if (fs == null || fs.length <= KEEP) return;
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - KEEP; i++) fs[i].delete(); // prefixes get re-rendered at startup
    }
}
