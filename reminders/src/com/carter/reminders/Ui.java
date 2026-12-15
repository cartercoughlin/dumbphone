package com.carter.reminders;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Theme + view builders matching the Dumb Down launcher: black, bold lowercase, pale-yellow focus pill. */
final class Ui {
    static final int BG = 0xFF000000, FG = 0xFFFFFFFF, DIM = 0xFF8C8C8C, FAINT = 0xFF3A3A3A;
    static final int HL = 0xFFFAF594, HL_FG = 0xFF15130C, HL_DIM = 0xFF5E5A33, SOFT = 0xFFD6D07C, DANGER = 0xFFFF8A7A;
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    final Activity a;
    final float d;
    private boolean menuBarWatched;
    Ui(Activity a) { this.a = a; d = a.getResources().getDisplayMetrics().density; }

    int dp(float v) { return Math.round(v * d); }

    /** Full screen: header, scrolling body, soft-key bar. Returns the body column to fill. */
    LinearLayout screen(String title, String aside, String softL, String softC, String softR) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // Draw edge to edge like the launcher; reserve only the status bar and a *visible* keyboard.
        // getInsetsController() throws (not returns null) until the decor view exists. MainActivity
        // created it earlier via getDecorView(); RingActivity didn't, so every due reminder crashed
        // with "Reminders keeps stopping", including when the notification was tapped.
        a.getWindow().getDecorView();
        a.getWindow().setDecorFitsSystemWindows(false);
        a.getWindow().setNavigationBarColor(0);
        a.getWindow().setNavigationBarContrastEnforced(false);
        if (a.getWindow().getInsetsController() != null) {
            a.getWindow().getInsetsController().hide(android.view.WindowInsets.Type.navigationBars());
            a.getWindow().getInsetsController().setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top = ins.getInsets(android.view.WindowInsets.Type.statusBars()).top;
            int bottom = ins.isVisible(android.view.WindowInsets.Type.ime()) ? ins.getInsets(android.view.WindowInsets.Type.ime()).bottom : 0;
            v.setPadding(0, top, 0, bottom);
            return android.view.WindowInsets.CONSUMED;
        });

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(4));
        TextView t = text(title, 22, FG, BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (aside != null) head.addView(text(aside, 13, DIM, BOLD));
        root.addView(head);

        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(6), 0, dp(6), dp(8));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = new LinearLayout(a);
        bar.setPadding(dp(10), dp(4), dp(10), dp(6));
        bar.addView(soft(softL, Gravity.START), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(soft(softC, Gravity.CENTER), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(soft(softR, Gravity.END), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);

        a.setContentView(root);
        hideTclMenuBar();
        return body;
    }

    /** TCL firmware injects a grey soft-key strip (android:id/decor_menu_bar) into every window; we draw our own. */
    private void hideTclMenuBar() {
        int id = a.getResources().getIdentifier("decor_menu_bar", "id", "android");
        if (id == 0) return;
        View decor = a.getWindow().getDecorView();
        Runnable hide = () -> {
            View mb = decor.findViewById(id);
            if (mb != null && mb.getVisibility() != View.GONE) mb.setVisibility(View.GONE);
        };
        hide.run();
        decor.post(hide);
        if (!menuBarWatched) {
            menuBarWatched = true;
            decor.getViewTreeObserver().addOnGlobalLayoutListener(hide::run);
        }
    }

    private TextView soft(String s, int gravity) {
        TextView t = text(s == null ? "" : s, 15, SOFT, BOLD);
        t.setGravity(gravity);
        return t;
    }

    TextView text(String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Small lowercase section label. */
    TextView section(LinearLayout parent, String s) {
        TextView t = text(s, 13, DIM, BOLD);
        t.setPadding(dp(8), dp(10), dp(8), dp(2));
        parent.addView(t);
        return t;
    }

    static ColorStateList focusColors(int normal, int focused) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
            new int[]{focused, focused, normal});
    }

    Drawable pill() {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = new GradientDrawable();
        on.setColor(HL);
        on.setCornerRadius(dp(10));
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{android.R.attr.state_pressed}, on);
        s.addState(new int[]{}, new ColorDrawable(0));
        return s;
    }

    /** Focusable row: optional leading glyph, primary line, optional secondary line. */
    LinearLayout row(LinearLayout parent, String glyph, String primary, String secondary, int primaryColor, Runnable onClick) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackground(pill());
        r.setPadding(dp(8), dp(7), dp(8), dp(7));
        if (glyph != null) {
            TextView g = text(glyph, 20, primaryColor, BOLD);
            g.setTextColor(focusColors(primaryColor, HL_FG));
            g.setDuplicateParentStateEnabled(true);
            g.setGravity(Gravity.CENTER);
            r.addView(g, new LinearLayout.LayoutParams(dp(26), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        LinearLayout lines = new LinearLayout(a);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setDuplicateParentStateEnabled(true);
        TextView p = text(primary, 18, primaryColor, BOLD);
        p.setTextColor(focusColors(primaryColor, HL_FG));
        p.setDuplicateParentStateEnabled(true);
        p.setMaxLines(2);
        p.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(p);
        if (secondary != null) {
            TextView s = text(secondary, 13, DIM, MEDIUM);
            s.setTextColor(focusColors(DIM, HL_DIM));
            s.setDuplicateParentStateEnabled(true);
            s.setPadding(0, dp(2), 0, 0);
            lines.addView(s);
        }
        r.addView(lines, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (onClick != null) r.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        parent.addView(r, lp);
        return r;
    }

    /** Text-field background: thin underline, yellow when focused. */
    Drawable underline() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, line(HL, 2));
        s.addState(new int[]{}, line(FAINT, 1));
        return s;
    }

    private Drawable line(int color, int px) {
        LayerDrawable l = new LayerDrawable(new Drawable[]{new ColorDrawable(color), new InsetDrawable(new ColorDrawable(BG), 0, 0, 0, dp(px))});
        return l;
    }

    View spacer(LinearLayout parent, int h) {
        View v = new View(a);
        parent.addView(v, new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }
}
