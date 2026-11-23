package com.carter.maps;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.carter.maps.nav.Geo;
import com.carter.maps.nav.Speech;
import com.carter.maps.net.Census;
import com.carter.maps.net.GooglePlaces;
import com.carter.maps.net.Photon;
import com.carter.maps.net.SpokenQuery;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Find a destination by voice or T9. Returns a Place to MapActivity. */
public class SearchActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private double hereLat = Double.NaN, hereLon = Double.NaN;
    private EditText field;
    private LinearLayout list;
    private TextView status;
    private SpeechRecognizer recognizer;
    private boolean listening;
    private int searchSeq;
    private volatile String hereState; // looked up once, on the first address search
    private boolean settingVoiceText;
    private String picking; // Place.HOME / Place.WORK while choosing that saved place, else null
    private static final long HOLD_MS = 400;
    private long talkKeyDownAt; // event time of the * / speak press that started listening; 0 = none

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        if (in.hasExtra("here_lat")) { hereLat = in.getDoubleExtra("here_lat", 0); hereLon = in.getDoubleExtra("here_lon", 0); }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF6F6F8);

        TextView title = Look.text(this, "search", 22, Look.INK, Look.BOLD);
        title.setPadding(Look.dp(this, 12), Look.dp(this, 6), Look.dp(this, 12), Look.dp(this, 6));
        root.addView(title);

        field = new EditText(this);
        field.setHint("place or address");
        field.setHintTextColor(Look.FAINT);
        field.setTextColor(Look.INK);
        field.setTextSize(17);
        field.setTypeface(Look.MEDIUM);
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setBackground(Look.rounded(0xFFE5E5EA, Look.dp(this, 10)));
        field.setPadding(Look.dp(this, 10), Look.dp(this, 7), Look.dp(this, 10), Look.dp(this, 7));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.setMargins(Look.dp(this, 10), 0, Look.dp(this, 10), Look.dp(this, 4));
        root.addView(field, flp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) {
                main.removeCallbacks(debounced);
                // Text set by voice (partials, final result) must not trigger search-as-you-type:
                // partials searched mid-sentence and the final result searched twice.
                if (settingVoiceText) return;
                if (s.toString().trim().length() >= 3) main.postDelayed(debounced, 700);
                else if (s.length() == 0) showRecents();
            }
        });
        field.setOnEditorActionListener((v, id, ev) -> { search(field.getText().toString()); return true; });

        status = Look.text(this, "", 13, Look.DIM, Look.MEDIUM);
        status.setPadding(Look.dp(this, 14), Look.dp(this, 2), Look.dp(this, 14), Look.dp(this, 2));
        root.addView(status);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Look.dp(this, 6), 0, Look.dp(this, 6), Look.dp(this, 6));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout soft = new LinearLayout(this);
        soft.setPadding(Look.dp(this, 12), Look.dp(this, 5), Look.dp(this, 12), Look.dp(this, 7));
        soft.addView(softLabel("back", Gravity.START), new LinearLayout.LayoutParams(0, -2, 1));
        soft.addView(softLabel("select", Gravity.CENTER), new LinearLayout.LayoutParams(0, -2, 1));
        soft.addView(softLabel("speak", Gravity.END), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(soft);

        setContentView(root);
        Look.edgeToEdge(this, root, 0xFFF6F6F8);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        Look.hideTclMenuBar(this);

        showRecents();
        if (in.getBooleanExtra("voice", false)) main.postDelayed(this::listen, 300);
        else field.requestFocus();
    }

    private TextView softLabel(String s, int g) {
        TextView t = Look.text(this, s, 15, Look.BLUE, Look.BOLD);
        t.setGravity(g);
        return t;
    }

    private final Runnable debounced = () -> search(field.getText().toString());

    // ---------------------------------------------------------------- results
    private void showRecents() {
        list.removeAllViews();
        savedRow(Place.HOME, "⌂");
        savedRow(Place.WORK, "▣");
        row("🎤", "speak a place", "hold * or the right key and talk", this::listen);
        // Saved trips open their stored route and map, so they work with no signal.
        List<Trip> trips = Trip.list(this);
        if (!trips.isEmpty()) section("saved trips");
        for (Trip t : trips) row("★", t.dest.name, Fmt.eta(t.time) + " · " + Fmt.miles(t.length) + " · saved route", () -> chooseTrip(t));
        List<Place> rec = Place.recents(this);
        if (!rec.isEmpty()) section("recent");
        for (Place p : rec) row(null, p.name, detail(p), () -> choose(p));
        // Changing a saved place lives at the bottom so the top rows stay one press to drive.
        boolean hasHome = Place.saved(this, Place.HOME) != null, hasWork = Place.saved(this, Place.WORK) != null;
        if (hasHome || hasWork) section("saved places");
        if (hasHome) row("✎", "change home", null, () -> startPicking(Place.HOME));
        if (hasWork) row("✎", "change work", null, () -> startPicking(Place.WORK));
        status.setText(picking != null ? "search for your " + picking + ", then select it" : "");
    }

    /** Home/work row: one press to go there, or "set home" when it isn't saved yet. */
    private void savedRow(String slot, String glyph) {
        Place p = Place.saved(this, slot);
        if (p == null) row(glyph, "set " + slot, "search for it, then select it", () -> startPicking(slot));
        else row(glyph, slot, detail(p), () -> choose(p));
    }

    private void startPicking(String slot) {
        picking = slot;
        field.setText("");
        showRecents();
        field.requestFocus();
    }

    private void search(String q) {
        final String query = SpokenQuery.normalize(q);
        if (query.isEmpty()) return;
        final int seq = ++searchSeq;
        status.setText("searching…");
        net.execute(() -> {
            // A street address goes to the Census geocoder first: OpenStreetMap (Photon) often
            // has the street but not the house number. Photon still runs for places and businesses.
            List<Place> res = new ArrayList<>();
            Exception failure = null;
            if (SpokenQuery.looksLikeAddress(query) && !Double.isNaN(hereLat)) {
                try {
                    if (hereState == null) hereState = Photon.state(hereLat, hereLon);
                    if (hereState != null) res.addAll(Census.search(query + ", " + hereState));
                } catch (Exception e) { failure = e; }
            }
            // Google Places when a key is built in (far better for local businesses), else Photon.
            // Photon is also the fallback if Google fails, so a bad key or quota still finds something.
            // A Census match is the house itself; Google returns the same address again (it listed
            // every street address twice), so skip it — that also saves a Places call and its data.
            boolean found = !res.isEmpty();
            if (!found && !BuildConfig.PLACES_API_KEY.isEmpty()) {
                try {
                    List<Place> g = GooglePlaces.search(BuildConfig.PLACES_API_KEY, query, hereLat, hereLon);
                    res.addAll(g);
                    found = true;
                } catch (Exception e) { failure = e; android.util.Log.w("maps", "Google Places search failed", e); }
            }
            if (!found) try { res.addAll(Photon.search(query, hereLat, hereLon)); } catch (Exception e) { failure = e; }
            final Exception err = failure;
            main.post(() -> {
                if (seq != searchSeq) return;
                if (res.isEmpty() && err != null) status.setText("no connection — try again");
                else showResults(query, res);
            });
        });
    }

    private void showResults(String q, List<Place> res) {
        list.removeAllViews();
        status.setText(res.isEmpty() ? "nothing found for “" + q + "”" : "");
        View first = null;
        for (Place p : res) {
            View v = row(null, p.name, detail(p), () -> choose(p));
            if (first == null) first = v;
        }
        row("🎤", "speak again", null, this::listen);
        if (first != null && !field.hasFocus()) first.requestFocus();
    }

    private String detail(Place p) {
        String d = p.detail;
        if (!Double.isNaN(hereLat)) {
            String dist = Speech.shortDistance(Geo.dist(hereLat, hereLon, p.lat, p.lon));
            d = d.isEmpty() ? dist : dist + " · " + d;
        }
        return d;
    }

    private void choose(Place p) {
        if (picking != null) {
            // Saving home/work: the selected result is stored, not navigated to.
            Place.save(this, picking, new Place(p.name, p.detail, p.lat, p.lon));
            Offline.ensureArea(this, p.lat, p.lon); // on Wi-Fi, keep the map around home/work on the phone
            String slot = picking;
            picking = null;
            field.setText("");
            showRecents();
            status.setText(slot + " saved");
            return;
        }
        setResult(RESULT_OK, p.into(new Intent()));
        finish();
    }

    private void chooseTrip(Trip t) {
        if (picking != null) { choose(t.dest); return; } // setting home/work: use the trip's destination
        setResult(RESULT_OK, new Intent().putExtra("trip", t.id));
        finish();
    }

    private void section(String s) {
        TextView t = Look.text(this, s, 12, Look.DIM, Look.BOLD);
        t.setPadding(Look.dp(this, 8), Look.dp(this, 8), Look.dp(this, 8), Look.dp(this, 2));
        list.addView(t);
    }

    private View row(String glyph, String primary, String secondary, Runnable click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackground(Look.pill(this));
        r.setPadding(Look.dp(this, 8), Look.dp(this, 7), Look.dp(this, 8), Look.dp(this, 7));
        if (glyph != null) {
            TextView g = Look.text(this, glyph, 16, Look.INK, Look.BOLD);
            g.setPadding(0, 0, Look.dp(this, 8), 0);
            r.addView(g);
        }
        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setDuplicateParentStateEnabled(true);
        TextView a = Look.text(this, primary, 17, Look.INK, Look.BOLD);
        a.setTextColor(Look.focus(Look.INK, 0xFFFFFFFF));
        a.setDuplicateParentStateEnabled(true);
        a.setMaxLines(2);
        lines.addView(a);
        if (secondary != null && !secondary.isEmpty()) {
            TextView s = Look.text(this, secondary, 13, Look.DIM, Look.MEDIUM);
            s.setTextColor(Look.focus(Look.DIM, 0xFFDCE8FF));
            s.setDuplicateParentStateEnabled(true);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, Look.dp(this, 2), 0, 0);
            lines.addView(s);
        }
        r.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Look.dp(this, 1);
        list.addView(r, lp);
        return r;
    }

    // ---------------------------------------------------------------- voice
    private void listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { status.setText("voice isn't available"); return; }
        hideKeyboard();
        stopListening();
        listening = true;
        setVoiceText("");
        status.setText("🎤 listening… say a place");
        status.setTextColor(Look.BLUE);
        heardSpeechAt = 0;
        main.removeCallbacks(voiceTimeout);
        main.postDelayed(voiceTimeout, VOICE_TIMEOUT_MS);
        main.removeCallbacks(maxListen);
        main.postDelayed(maxListen, MAX_LISTEN_MS);
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float db) {
                if (heardSpeechAt < 0) return; // already finishing
                long now = android.os.SystemClock.uptimeMillis();
                if (db > SPEECH_DB) { heardSpeechAt = now; lastLoudAt = now; }
                else if (heardSpeechAt > 0 && now - lastLoudAt > SILENCE_MS) finishListening();
            }
            @Override public void onBufferReceived(byte[] bytes) {}
            @Override public void onEndOfSpeech() { status.setText("got it… working it out"); }
            @Override public void onEvent(int t, Bundle p) {}
            @Override public void onPartialResults(Bundle r) { String s = first(r); if (s != null) setVoiceText(s); }
            @Override public void onResults(Bundle r) {
                voiceDone();
                String s = first(r);
                if (s == null || s.trim().isEmpty()) { status.setText("didn't catch that — press speak"); return; }
                // Spoken "home", "take me home", "go to work": straight to the saved place. Voice only,
                // so typing "home depot" isn't hijacked by the search-as-you-type pause.
                java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(?i)^(?:take me |go |drive |head |navigate )?(?:to )?(home|work)$").matcher(s.trim());
                if (m.matches() && picking == null) {
                    String slot = m.group(1).toLowerCase(Locale.US);
                    Place saved = Place.saved(SearchActivity.this, slot);
                    if (saved != null) choose(saved); else startPicking(slot);
                    return;
                }
                setVoiceText(s);
                field.clearFocus();
                search(s);
            }
            @Override public void onError(int e) {
                voiceDone();
                status.setText("didn't catch that — press speak");
            }
        });
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName()));
    }

    private static String first(Bundle r) {
        ArrayList<String> l = r == null ? null : r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    private void setVoiceText(String t) {
        settingVoiceText = true;
        field.setText(t);
        settingVoiceText = false;
    }

    // The phone's recognizer doesn't end the recording on its own: tapped "speak" recorded for 17 s
    // with "Starbucks" said aloud and never returned (logcat, 2026-11-23). TT9's hold-* works only
    // because it calls stopListening() on release. So we end it: after a pause in speech (if the
    // service reports levels), at MAX_LISTEN_MS, or when you press speak / OK / * again.
    private static final float SPEECH_DB = 3f;
    private static final long SILENCE_MS = 1200, MAX_LISTEN_MS = 7000;
    private long heardSpeechAt, lastLoudAt;
    private final Runnable maxListen = this::finishListening;

    private void finishListening() {
        main.removeCallbacks(maxListen);
        if (!listening || recognizer == null || heardSpeechAt < 0) return;
        heardSpeechAt = -1; // once per session
        recognizer.stopListening();
        status.setText("got it… working it out");
    }

    private void voiceDone() {
        main.removeCallbacks(maxListen);
        listening = false;
        main.removeCallbacks(voiceTimeout);
        status.setTextColor(Look.DIM);
    }

    // The phone's recognizer (com.offlineinc.voicetotext, Whisper) can crash without telling us:
    // fed only silence it segfaulted after ~22 s (logcat, 2026-11-23) and no callback arrived,
    // leaving search stuck on "listening". Give up after this long and offer a retry.
    private static final long VOICE_TIMEOUT_MS = 30000;
    private final Runnable voiceTimeout = () -> {
        stopListening();
        status.setTextColor(Look.DIM);
        status.setText("voice didn't answer — press speak to try again");
    };

    private void stopListening() {
        main.removeCallbacks(voiceTimeout);
        main.removeCallbacks(maxListen);
        if (recognizer != null) { try { recognizer.cancel(); recognizer.destroy(); } catch (Exception ignored) {} recognizer = null; }
        listening = false;
    }

    private void hideKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    // While listening, OK means "done talking"; without this it would also open the focused row.
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (listening && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) finishListening();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        // When the text field has focus the T9 keyboard sees * first and does its own hold-* voice
        // typing into the field; the activity only gets * when a result row is focused.
        boolean talk = code == KeyEvent.KEYCODE_SOFT_RIGHT || code == KeyEvent.KEYCODE_STAR;
        if (!talk && code != KeyEvent.KEYCODE_SOFT_LEFT) return super.onKeyDown(code, e);
        // Holding a key auto-repeats ACTION_DOWN; restarting the recognizer on every repeat made the mic flicker.
        if (e.getRepeatCount() > 0) return true;
        if (talk && listening) { finishListening(); return true; } // second press = done talking
        if (talk) { talkKeyDownAt = e.getEventTime(); listen(); } else finish();
        return true;
    }

    // Push-to-talk: releasing a held key ends the recording; a quick tap listens until silence.
    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (talkKeyDownAt == 0 || (code != KeyEvent.KEYCODE_SOFT_RIGHT && code != KeyEvent.KEYCODE_STAR))
            return super.onKeyUp(code, e);
        boolean held = e.getEventTime() - talkKeyDownAt >= HOLD_MS;
        talkKeyDownAt = 0;
        if (held) finishListening();
        return true;
    }

    @Override protected void onPause() { super.onPause(); stopListening(); }
    @Override protected void onDestroy() { stopListening(); net.shutdownNow(); super.onDestroy(); }
}
