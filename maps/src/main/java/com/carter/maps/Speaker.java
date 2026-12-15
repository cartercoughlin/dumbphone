package com.carter.maps;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Spoken directions. Uses the navigation-guidance audio stream, which Android routes to a connected
 * Bluetooth car/speaker, and briefly ducks music (e.g. Spotify) while speaking.
 *
 * Plays pre-rendered clips from {@link Clips} when they're ready (instant), otherwise speaks live.
 * Main thread only.
 */
public final class Speaker {
    private static final String TAG = "maps";
    private static final AudioAttributes ATTRS = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    /**
     * Neural Piper voice (sherpa-onnx "Next-gen Kaldi" engine, offline) when installed; it sounds far
     * more natural than Pico. Null means the system default engine.
     */
    static final String NEURAL = "com.k2fsa.sherpa.onnx.tts.engine";

    static String engine(Context c) {
        try { c.getPackageManager().getPackageInfo(NEURAL, 0); return NEURAL; }
        catch (Exception e) { return null; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final Clips clips;
    /** Phrases waiting their turn; clips and live speech never talk over each other. */
    private final Deque<String> queue = new ArrayDeque<>();
    private TextToSpeech tts;
    private MediaPlayer player;
    private boolean ready, muted, talking;

    public Speaker(Context c) {
        audio = c.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(ATTRS).build();
        clips = Clips.get(c);
        tts = new TextToSpeech(c.getApplicationContext(), status -> main.post(() -> {
            if (status != TextToSpeech.SUCCESS || tts == null) return;
            tts.setLanguage(Locale.US);
            tts.setAudioAttributes(ATTRS);
            tts.setSpeechRate(1.0f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { main.post(Speaker.this::next); }
                @Override public void onError(String id) { main.post(Speaker.this::next); }
            });
            ready = true;
            if (!talking) next();
        }), engine(c));
    }

    public void setMuted(boolean m) {
        muted = m;
        if (!m) return;
        queue.clear();
        if (tts != null) tts.stop();
        stopPlayer();
        talking = false;
        audio.abandonAudioFocusRequest(focus);
    }

    public boolean isMuted() { return muted; }

    public void say(String text) {
        if (muted || text == null || text.isEmpty()) return;
        queue.addLast(text);
        if (!talking) next();
    }

    /** Starts the next queued phrase, or lets go of audio focus when there's nothing left. */
    private void next() {
        stopPlayer();
        String text = queue.pollFirst();
        if (text == null) { talking = false; audio.abandonAudioFocusRequest(focus); return; }
        List<File> files = clips.files(text);
        if (files == null && !ready) { queue.addFirst(text); talking = false; return; } // engine still starting
        if (!talking) audio.requestAudioFocus(focus);
        talking = true;
        if (files != null) { play(new ArrayDeque<>(files)); return; }
        Bundle p = new Bundle();
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
        tts.speak(text, TextToSpeech.QUEUE_ADD, p, "u" + System.nanoTime());
    }

    private void play(Deque<File> files) {
        stopPlayer();
        File f = files.pollFirst();
        if (f == null) { next(); return; }
        try {
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setAudioAttributes(ATTRS);
            mp.setDataSource(f.getPath());
            mp.setOnCompletionListener(x -> play(files));
            mp.setOnErrorListener((x, what, extra) -> { f.delete(); play(files); return true; });
            mp.prepare();
            mp.start();
        } catch (Exception e) {
            Log.w(TAG, "clip failed: " + f, e);
            f.delete();
            play(files);
        }
    }

    private void stopPlayer() {
        if (player == null) return;
        try { player.release(); } catch (Exception ignored) {}
        player = null;
    }

    public void shutdown() {
        queue.clear();
        stopPlayer();
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        audio.abandonAudioFocusRequest(focus);
    }
}
