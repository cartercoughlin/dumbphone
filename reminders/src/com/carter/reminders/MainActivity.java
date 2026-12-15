package com.carter.reminders;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private Ui ui;
    private SpeechRecognizer recognizer;
    private enum Mode { LIST, LISTEN, MESSAGE, EDIT }
    private Mode mode = Mode.LIST;
    private static final long HOLD_MS = 400;
    private long talkKeyDownAt; // event time of the * / speak press that started listening; 0 = none

    // listen state
    private TextView heard, status;
    private ImageView mic;

    // edit state
    private EditText titleField;
    private LocalDateTime editWhen;
    private int editingId = -1;
    private TextView dayVal, hourVal, minVal, summary;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        Alarms.ensureChannel(this);
    }

    @Override protected void onResume() { super.onResume(); if (mode == Mode.LIST || mode == Mode.LISTEN) showList(); }
    @Override protected void onPause() { super.onPause(); stopListening(); }
    @Override protected void onDestroy() { stopListening(); super.onDestroy(); }

    // ================================================================ list
    private void hideKeyboard() {
        View f = getCurrentFocus();
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(f != null ? f.getWindowToken() : getWindow().getDecorView().getWindowToken(), 0);
    }

    private void showList() {
        hideKeyboard();
        stopListening();
        mode = Mode.LIST;
        List<Store.Item> items = Store.all(this);
        LinearLayout body = ui.screen("reminders", items.isEmpty() ? null : String.valueOf(items.size()), "type", "select", "speak");

        View first = ui.row(body, "+", "new reminder", "ok to speak · left key to type", Ui.FG, this::startListening);

        if (items.isEmpty()) {
            ui.spacer(body, 36);
            TextView e = ui.text("nothing to remember", 16, Ui.DIM, Ui.BOLD);
            e.setGravity(Gravity.CENTER);
            body.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView h = ui.text("try “call mom tomorrow at 5”", 13, 0xFF5A5A5A, Ui.MEDIUM);
            h.setGravity(Gravity.CENTER);
            h.setPadding(0, ui.dp(6), 0, 0);
            body.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        String lastSection = null;
        long now = System.currentTimeMillis();
        for (Store.Item it : items) {
            int days = Alarms.daysFromToday(it.when);
            String sec = it.when < now ? "past due" : days == 0 ? "today" : days == 1 ? "tomorrow" : days < 7 ? "this week" : "later";
            if (!sec.equals(lastSection)) { ui.section(body, sec); lastSection = sec; }
            String when = days <= 1 ? Alarms.timeLabel(it.when) : Alarms.label(it.when);
            ui.row(body, null, it.title, when, it.when < now ? Ui.DIM : Ui.FG,
                () -> showEdit(it.title, LocalDateTime.ofInstant(Instant.ofEpochMilli(it.when), ZoneId.systemDefault()), it.id, false));
        }
        first.requestFocus();
    }

    // ================================================================ voice
    private void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { message("voice isn't available", "type it instead"); return; }
        hideKeyboard();
        stopListening();
        mode = Mode.LISTEN;
        LinearLayout body = ui.screen("listening", null, "type", "done", "cancel");
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        ui.spacer(body, 18);
        mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        body.addView(mic, new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88)));
        status = ui.text("say what and when", 14, Ui.DIM, Ui.BOLD);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, ui.dp(14), 0, 0);
        body.addView(status);
        heard = ui.text("", 19, Ui.FG, Ui.BOLD);
        heard.setGravity(Gravity.CENTER);
        heard.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), 0);
        body.addView(heard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float db) {
                if (mic == null) return;
                float s = 1f + Math.max(0f, Math.min(1f, (db + 2f) / 12f)) * 0.22f;
                mic.animate().scaleX(s).scaleY(s).setDuration(90).start();
            }
            @Override public void onBufferReceived(byte[] bytes) {}
            @Override public void onEndOfSpeech() {
                if (status != null) status.setText("got it…");
                if (mic != null) mic.animate().scaleX(1f).scaleY(1f).alpha(0.5f).setDuration(200).start();
            }
            @Override public void onEvent(int t, Bundle p) {}
            @Override public void onPartialResults(Bundle r) {
                String s = first(r);
                if (s != null && heard != null) heard.setText(s);
            }
            @Override public void onResults(Bundle r) {
                if (mode != Mode.LISTEN) return;
                String s = first(r);
                if (s == null || s.trim().isEmpty()) { message("didn't catch that", "press ok to try again"); return; }
                Parser.Result p = Parser.parse(s, LocalDateTime.now());
                showEdit(p.title, p.when, -1, p.timeGuessed);
            }
            @Override public void onError(int e) {
                if (mode != Mode.LISTEN) return;
                boolean quiet = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
                message(quiet ? "didn't catch that" : "voice error " + e, "press ok to try again");
            }
        });
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName()));
        finishing = false;
        h.postDelayed(maxListen, MAX_LISTEN_MS);
        h.postDelayed(voiceTimeout, VOICE_TIMEOUT_MS);
    }

    // The phone's recognizer (com.offlineinc.voicetotext, on-device Whisper) never ends a recording
    // on its own: in go!, a tapped speak recorded for 17 s with speech and returned nothing
    // (logcat, 2026-11-23). TT9's hold-* works only because it stops on release. So the app ends
    // it: on a second press of speak / * / OK, on releasing a held key, or after MAX_LISTEN_MS.
    private static final long MAX_LISTEN_MS = 10000;
    // Fed only silence, the recognizer crashed after ~22 s with no callback; don't hang forever.
    private static final long VOICE_TIMEOUT_MS = 30000;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean finishing;
    private final Runnable maxListen = this::finishListening;
    private final Runnable voiceTimeout = () -> { if (mode == Mode.LISTEN) message("voice didn't answer", "press ok to try again"); };

    private void finishListening() {
        h.removeCallbacks(maxListen);
        if (mode != Mode.LISTEN || recognizer == null || finishing) return;
        finishing = true;
        recognizer.stopListening();
        if (status != null) status.setText("got it… working it out");
    }

    private static String first(Bundle r) {
        ArrayList<String> l = r == null ? null : r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    private void stopListening() {
        h.removeCallbacks(maxListen);
        h.removeCallbacks(voiceTimeout);
        if (recognizer != null) { try { recognizer.cancel(); recognizer.destroy(); } catch (Exception ignored) {} recognizer = null; }
        mic = null; heard = null; status = null;
    }

    private void message(String title, String hint) {
        stopListening();
        mode = Mode.MESSAGE;
        LinearLayout body = ui.screen("reminders", null, "back", "select", "type");
        ui.spacer(body, 8);
        TextView t = ui.text(title, 18, Ui.FG, Ui.BOLD);
        t.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(2));
        body.addView(t);
        TextView h = ui.text(hint, 13, Ui.DIM, Ui.MEDIUM);
        h.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(10));
        body.addView(h);
        View again = ui.row(body, "↻", "try again", null, Ui.FG, this::startListening);
        ui.row(body, "✎", "type it instead", null, Ui.FG, this::newTyped);
        again.requestFocus();
    }

    private void newTyped() { showEdit("", defaultTime(), -1, false); }

    /** Listening → typing: keep whatever was already heard so it isn't lost. */
    private void typeInstead() {
        String partial = heard != null ? heard.getText().toString().trim() : "";
        if (partial.isEmpty()) { newTyped(); return; }
        Parser.Result p = Parser.parse(partial, LocalDateTime.now());
        showEdit(p.title, p.when, -1, p.timeGuessed);
    }

    // ================================================================ edit + time selector
    private void showEdit(String title, LocalDateTime when, int id, boolean guessed) {
        stopListening();
        mode = Mode.EDIT;
        editingId = id;
        editWhen = when.withSecond(0).withNano(0);
        LinearLayout body = ui.screen(id < 0 ? "new reminder" : "edit", null, "cancel", "select", "save");

        titleField = new EditText(this);
        titleField.setText(title);
        titleField.setSelection(titleField.getText().length());
        titleField.setHint("what to remember");
        titleField.setTextColor(Ui.FG);
        titleField.setHintTextColor(0xFF5A5A5A);
        titleField.setTextSize(20);
        titleField.setTypeface(Ui.BOLD);
        titleField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        titleField.setMaxLines(3);
        titleField.setBackground(ui.underline());
        titleField.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(8));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(4));
        body.addView(titleField, tlp);

        summary = ui.text("", 13, guessed ? Ui.HL : Ui.DIM, Ui.BOLD);
        summary.setPadding(ui.dp(10), ui.dp(2), ui.dp(8), ui.dp(4));
        body.addView(summary);
        final boolean[] guessFlag = {guessed};

        Runnable after = () -> { guessFlag[0] = false; refreshTime(false); };
        dayVal = stepper(body, "day", dd -> { editWhen = editWhen.plusDays(dd); after.run(); });
        hourVal = stepper(body, "hour", dd -> { editWhen = editWhen.plusHours(dd); after.run(); });
        minVal = stepper(body, "minute", dd -> {
            int m = editWhen.getMinute();
            int target = dd > 0 ? (m / 5 + 1) * 5 : (m % 5 == 0 ? m - 5 : m / 5 * 5);
            editWhen = editWhen.plusMinutes(target - m);
            after.run();
        });
        refreshTime(guessed);

        ui.spacer(body, 6);
        View save = ui.row(body, "✓", "save", null, Ui.HL, this::save);
        if (id < 0) ui.row(body, "↻", "speak again", null, Ui.FG, this::startListening);
        else ui.row(body, "×", "delete", null, Ui.DANGER, () -> {
            Alarms.cancel(this, id);
            Store.remove(this, id);
            showList();
        });
        (title.isEmpty() ? titleField : save).requestFocus();
    }

    private interface Step { void by(int d); }

    private TextView stepper(LinearLayout parent, String label, Step step) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackground(ui.pill());
        r.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));

        TextView l = ui.text(label, 13, Ui.DIM, Ui.BOLD);
        l.setTextColor(Ui.focusColors(Ui.DIM, Ui.HL_DIM));
        l.setDuplicateParentStateEnabled(true);
        r.addView(l, new LinearLayout.LayoutParams(ui.dp(58), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView left = ui.text("‹", 22, 0, Ui.BOLD);
        left.setTextColor(Ui.focusColors(0x00000000, Ui.HL_FG));
        left.setDuplicateParentStateEnabled(true);
        TextView val = ui.text("", 19, Ui.FG, Ui.BOLD);
        val.setTextColor(Ui.focusColors(Ui.FG, Ui.HL_FG));
        val.setDuplicateParentStateEnabled(true);
        val.setGravity(Gravity.CENTER);
        TextView right = ui.text("›", 22, 0, Ui.BOLD);
        right.setTextColor(Ui.focusColors(0x00000000, Ui.HL_FG));
        right.setDuplicateParentStateEnabled(true);
        r.addView(left);
        r.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(right);

        r.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            int d = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (d == 0) return false;
            step.by(d);
            return true;
        });
        r.setOnClickListener(v -> step.by(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(2);
        parent.addView(r, lp);
        return val;
    }

    private void refreshTime(boolean guessed) {
        long ms = millis(editWhen);
        dayVal.setText(Alarms.dayLabel(ms));
        hourVal.setText(editWhen.format(DateTimeFormatter.ofPattern("h a", Locale.US)).toLowerCase(Locale.US));
        minVal.setText(editWhen.format(DateTimeFormatter.ofPattern(":mm", Locale.US)));
        long diff = ms - System.currentTimeMillis();
        if (diff <= 0) { summary.setText("that time has passed"); summary.setTextColor(Ui.DANGER); }
        else if (guessed) { summary.setText("no time heard — pick one"); summary.setTextColor(Ui.HL); }
        else { summary.setText("rings " + Alarms.label(ms) + "  ·  in " + until(diff)); summary.setTextColor(Ui.DIM); }
    }

    private static String until(long ms) {
        long m = (ms + 59999) / 60000;
        if (m < 60) return m + " min";
        long h = m / 60;
        if (h < 24) return h + " hr" + (m % 60 >= 1 && h < 6 ? " " + m % 60 + " min" : "");
        long dd = Math.round(h / 24.0);
        return dd + (dd == 1 ? " day" : " days");
    }

    private void save() {
        String title = titleField.getText().toString().trim().replaceAll("\\s+", " ");
        if (title.isEmpty()) title = "Reminder";
        long ms = millis(editWhen);
        if (ms <= System.currentTimeMillis()) { refreshTime(false); return; }
        Store.Item it;
        if (editingId >= 0 && (it = Store.get(this, editingId)) != null) {
            Alarms.cancel(this, it.id);
            it.title = title;
            it.when = ms;
            Store.update(this, it);
        } else {
            it = Store.add(this, title, ms);
        }
        Alarms.schedule(this, it);
        showList();
    }

    private static long millis(LocalDateTime t) { return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); }
    private static LocalDateTime defaultTime() { return LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0); }

    // ================================================================ keys
    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        boolean left = code == KeyEvent.KEYCODE_SOFT_LEFT, right = code == KeyEvent.KEYCODE_SOFT_RIGHT;
        // In the edit screen * belongs to the T9 keyboard, which has its own hold-* voice typing.
        boolean star = code == KeyEvent.KEYCODE_STAR && mode != Mode.EDIT;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        // While listening, * / OK mean "done talking" (the listening screen has no rows);
        // left switches to typing (same side as "type" on the list), right cancels.
        if (mode == Mode.LISTEN && (star || ok)) {
            if (ev.getRepeatCount() == 0) finishListening();
            return true;
        }
        if (!left && !right && !star) return super.onKeyDown(code, ev);
        // Holding a key auto-repeats ACTION_DOWN. Acting on every repeat chained
        // speak → type → save → speak, flickering the mic and saving a pile of empty reminders.
        if (ev.getRepeatCount() > 0) return true;
        if (star || (right && mode == Mode.LIST)) {
            talkKeyDownAt = ev.getEventTime();
            startListening();
            return true;
        }
        switch (mode) {
            case LIST: newTyped(); return true;
            case LISTEN: if (left) typeInstead(); else showList(); return true;
            case MESSAGE: if (left) showList(); else newTyped(); return true;
            case EDIT: if (left) showList(); else save(); return true;
        }
        return super.onKeyDown(code, ev);
    }

    // Push-to-talk, matching the phone's hold-* convention: releasing a held * (or speak key)
    // ends the recording and transcribes it. A quick tap keeps listening until silence.
    @Override public boolean onKeyUp(int code, KeyEvent ev) {
        if (talkKeyDownAt == 0 || (code != KeyEvent.KEYCODE_STAR && code != KeyEvent.KEYCODE_SOFT_RIGHT))
            return super.onKeyUp(code, ev);
        boolean held = ev.getEventTime() - talkKeyDownAt >= HOLD_MS;
        talkKeyDownAt = 0;
        if (held) finishListening();
        return true;
    }

    @Override public void onBackPressed() {
        if (mode == Mode.LIST) { super.onBackPressed(); return; }
        showList();
    }
}
