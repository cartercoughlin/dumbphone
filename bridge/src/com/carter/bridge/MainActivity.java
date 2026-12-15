package com.carter.bridge;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Call anyone through the Twilio bridge so they see your iPhone number. */
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 1, MAX_ROWS = 40;
    private enum Mode { HOME, SETUP, RINGING, MESSAGE }
    private Mode mode = Mode.HOME;
    private Ui ui;

    // home
    private EditText query;
    private LinearLayout results;
    private final List<Contact> contacts = new ArrayList<>();

    // setup
    private EditText urlField, secretField;

    // in-flight request; bumped to ignore a stale result
    private int requestId;

    private static final class Contact {
        final String name, label, ten;
        Contact(String name, String label, String ten) { this.name = name; this.label = label; this.ten = ten; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.ANSWER_PHONE_CALLS})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override protected void onResume() {
        super.onResume();
        // Coming back after the call: go home instead of the "your phone will ring" screen.
        if (mode == Mode.RINGING) mode = Mode.HOME;
        if (mode == Mode.HOME) { if (Store.configured(this)) showHome(); else showSetup(); }
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (mode == Mode.HOME && Store.configured(this)) showHome();
    }

    private void hideKeyboard() {
        View f = getCurrentFocus();
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(f != null ? f.getWindowToken() : getWindow().getDecorView().getWindowToken(), 0);
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Ui.FG);
        e.setHintTextColor(0xFF5A5A5A);
        e.setTextSize(19);
        e.setTypeface(Ui.BOLD);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setBackground(ui.underline());
        e.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(8));
        return e;
    }

    private LinearLayout.LayoutParams fieldLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(4));
        return lp;
    }

    // ================================================================ home
    private void showHome() {
        mode = Mode.HOME;
        loadContacts();
        String keep = query == null ? "" : query.getText().toString();
        LinearLayout body = ui.screen("bridge", "as iphone", "setup", "call", "");
        query = field("name or number", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setText(keep);
        query.setSelection(keep.length());
        body.addView(query, fieldLp());
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { fillResults(); }
        });
        query.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_CALL) {
                callTyped();
                return true;
            }
            return false;
        });
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results);
        fillResults();
        query.requestFocus();
    }

    private void fillResults() {
        results.removeAllViews();
        String q = query.getText().toString().trim();
        String typed = Numbers.usTen(q);
        if (typed != null) ui.row(results, "☏", "call " + Numbers.pretty(typed), "through the bridge", Ui.HL, () -> call(null, typed));
        else if (!q.isEmpty() && Numbers.digits(q).length() == q.replaceAll("[\\s()+.-]", "").length())
            ui.row(results, null, Numbers.pretty(Numbers.digits(q)), Numbers.mustDialDirect(q) ? "dial short codes from the phone app" : "keep typing — 10 digits", Ui.DIM, null);

        if (q.isEmpty()) {
            List<Store.Recent> rec = Store.recents(this);
            if (!rec.isEmpty()) ui.section(results, "recent");
            for (Store.Recent r : rec) {
                String name = r.name.isEmpty() ? nameFor(r.ten) : r.name;
                ui.row(results, null, name == null ? Numbers.pretty(r.ten) : name, name == null ? null : Numbers.pretty(r.ten), Ui.FG, () -> call(name, r.ten));
            }
        }

        String lq = q.toLowerCase(Locale.US);
        String qd = Numbers.digits(q);
        int shown = 0;
        boolean header = false;
        for (Contact c : contacts) {
            boolean match = lq.isEmpty() || matchesName(c.name.toLowerCase(Locale.US), lq) || (qd.length() >= 3 && qd.equals(q.replaceAll("\\s", "")) && c.ten.contains(qd));
            if (!match) continue;
            if (!header) { ui.section(results, "contacts"); header = true; }
            ui.row(results, null, c.name, c.label + " · " + Numbers.pretty(c.ten), Ui.FG, () -> call(c.name, c.ten));
            if (++shown >= MAX_ROWS) break;
        }
        if (contacts.isEmpty() && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            ui.section(results, "contacts");
            ui.row(results, null, "allow contacts", "so you can pick people by name", Ui.DIM,
                () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_PERMS));
        }
    }

    /** Match from the start of any word: "jo" finds "Mary Jones". */
    private static boolean matchesName(String name, String q) {
        if (name.startsWith(q)) return true;
        for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1))
            if (name.startsWith(q, i + 1)) return true;
        return false;
    }

    private String nameFor(String ten) {
        for (Contact c : contacts) if (c.ten.equals(ten)) return c.name;
        return null;
    }

    private void loadContacts() {
        contacts.clear();
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return;
        String[] cols = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.LABEL};
        try (Cursor cur = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, cols, null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE")) {
            if (cur == null) return;
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            while (cur.moveToNext()) {
                String name = cur.getString(0), ten = Numbers.usTen(cur.getString(1));
                if (name == null || ten == null || !seen.add(name + ten)) continue;
                CharSequence label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(getResources(), cur.getInt(2), cur.getString(3));
                contacts.add(new Contact(name, label.toString().toLowerCase(Locale.US), ten));
            }
        } catch (RuntimeException ignored) {}
    }

    private void callTyped() {
        String ten = Numbers.usTen(query.getText().toString());
        if (ten != null) { call(nameFor(ten), ten); return; }
        View f = results.getChildCount() > 0 ? results.getChildAt(0) : null;
        if (f != null && f.isClickable()) f.performClick();
    }

    private void call(String name, String ten) {
        if (!Store.configured(this)) { showSetup(); return; }
        hideKeyboard();
        Store.addRecent(this, name, ten);
        String who = name != null ? name : Numbers.pretty(ten);
        mode = Mode.RINGING;
        LinearLayout body = ui.screen("calling", null, "back", "", "");
        ui.spacer(body, 30);
        TextView t = ui.text(who, 22, Ui.FG, Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        body.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView st = ui.text("asking the bridge…", 14, Ui.DIM, Ui.BOLD);
        st.setGravity(Gravity.CENTER);
        st.setPadding(0, ui.dp(10), 0, 0);
        body.addView(st, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int id = ++requestId;
        final String url = Store.url(this), secret = Store.secret(this);
        new Thread(() -> {
            String err = Api.requestCall(getApplicationContext(), url, secret, ten, name);
            if (err == null) Callback.arm(getApplicationContext(), name, ten);
            runOnUiThread(() -> {
                if (id != requestId || mode != Mode.RINGING) return;
                if (err == null) {
                    boolean auto = Store.autoAnswer(this) && !Store.iphone(this).isEmpty()
                            && checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED;
                    st.setText(auto ? "connecting…" : "your phone will ring.\nanswer and it calls them.");
                    st.setTextColor(Ui.HL);
                } else {
                    message("call didn't start", err);
                }
            });
        }, "bridge-call").start();
    }

    // ================================================================ setup
    private void showSetup() {
        mode = Mode.SETUP;
        LinearLayout body = ui.screen("setup", null, Store.configured(this) ? "cancel" : "", "select", "save");

        ui.section(body, "function url");
        urlField = field("https://….twil.io/callback", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlField.setText(Store.url(this).isEmpty() ? "https://" : Store.url(this));
        urlField.setSelection(urlField.getText().length());
        body.addView(urlField, fieldLp());

        ui.section(body, "secret (BRIDGE_SECRET)");
        secretField = field("16+ characters", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secretField.setText(Store.secret(this));
        body.addView(secretField, fieldLp());

        TextView help = ui.text("pick someone and your phone rings from your iphone number. answer and it calls them. they see your iphone number.", 12, Ui.DIM, Ui.MEDIUM);
        help.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), 0);
        body.addView(help);
        urlField.requestFocus();
    }

    private void saveSetup() {
        String url = urlField.getText().toString().trim();
        if (!url.startsWith("https://") || url.length() < 12) { urlField.setError("https url of the function"); return; }
        String secret = secretField.getText().toString().trim();
        if (secret.length() < 16) { secretField.setError("at least 16 characters"); return; }
        Store.save(this, url, secret);
        hideKeyboard();
        showHome();
    }

    // ================================================================ message
    private void message(String title, String detail) {
        mode = Mode.MESSAGE;
        LinearLayout body = ui.screen("bridge", null, "back", "", "");
        ui.spacer(body, 36);
        TextView t = ui.text(title, 17, Ui.FG, Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        body.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView d = ui.text(detail, 13, Ui.DIM, Ui.MEDIUM);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, ui.dp(6), 0, 0);
        body.addView(d, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ================================================================ keys
    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        boolean left = code == KeyEvent.KEYCODE_SOFT_LEFT, right = code == KeyEvent.KEYCODE_SOFT_RIGHT;
        if (mode == Mode.HOME && code == KeyEvent.KEYCODE_CALL) { callFocusedOrTyped(); return true; }
        if (!left && !right) return super.onKeyDown(code, ev);
        if (mode == Mode.RINGING) requestId++;
        switch (mode) {
            case HOME: if (left) { hideKeyboard(); showSetup(); } return true;
            case SETUP: if (right) saveSetup(); else if (Store.configured(this)) { hideKeyboard(); showHome(); } return true;
            case RINGING: case MESSAGE: if (left) showHome(); return true;
        }
        return super.onKeyDown(code, ev);
    }

    private void callFocusedOrTyped() {
        View f = getCurrentFocus();
        if (f != null && f != query && f.isClickable()) f.performClick();
        else callTyped();
    }

    @Override public void onBackPressed() {
        if (mode == Mode.HOME) { super.onBackPressed(); return; }
        if (mode == Mode.SETUP && !Store.configured(this)) { super.onBackPressed(); return; }
        hideKeyboard();
        showHome();
    }
}
