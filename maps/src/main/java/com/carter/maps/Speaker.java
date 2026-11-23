package com.carter.maps;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Spoken directions. Uses the navigation-guidance audio stream, which Android routes to a connected
 * Bluetooth car/speaker, and briefly ducks music (e.g. Spotify) while speaking.
 */
public final class Speaker {
    private static final AudioAttributes ATTRS = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final AtomicInteger pending = new AtomicInteger();
    private TextToSpeech tts;
    private boolean ready, muted;

    public Speaker(Context c) {
        audio = c.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(ATTRS).build();
        tts = new TextToSpeech(c.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.US);
            tts.setAudioAttributes(ATTRS);
            tts.setSpeechRate(1.0f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { release(); }
                @Override public void onError(String id) { release(); }
            });
            ready = true;
        });
    }

    private void release() { if (pending.decrementAndGet() <= 0) { pending.set(0); audio.abandonAudioFocusRequest(focus); } }

    public void setMuted(boolean m) { muted = m; if (m && tts != null) tts.stop(); }
    public boolean isMuted() { return muted; }

    public void say(String text) {
        if (muted || !ready || text == null || text.isEmpty()) return;
        audio.requestAudioFocus(focus);
        pending.incrementAndGet();
        Bundle p = new Bundle();
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
        tts.speak(text, TextToSpeech.QUEUE_ADD, p, "u" + System.nanoTime());
    }

    public void shutdown() {
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        audio.abandonAudioFocusRequest(focus);
    }
}
