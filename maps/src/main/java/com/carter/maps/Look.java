package com.carter.maps;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Light, soft visual language for the map UI, plus the TCL soft-key-strip fix. */
final class Look {
    static final int INK = 0xFF1C1C1E, DIM = 0xFF6E6E73, FAINT = 0xFFAEAEB2, CARD = 0xFFFFFFFF, SHEET = 0xF2F9F9F9;
    static final int BLUE = 0xFF0A6CFF, BLUE_DARK = 0xFF1B5FCC, BANNER = 0xFF1C1C1E, BANNER_DIM = 0xFFC7C7CC, GREEN = 0xFF2DB55D;
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Look() {}

    static int dp(Activity a, float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    static TextView text(Activity a, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    static GradientDrawable rounded(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    static GradientDrawable roundedTop(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    static GradientDrawable roundedBottom(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        return g;
    }

    static ColorStateList focus(int normal, int focused) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
            new int[]{focused, focused, normal});
    }

    static Drawable pill(Activity a) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = rounded(BLUE, dp(a, 10));
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{android.R.attr.state_pressed}, on);
        s.addState(new int[]{}, new ColorDrawable(0));
        return s;
    }

    /** TCL firmware injects a grey soft-key strip (android:id/decor_menu_bar) into every window; we draw our own. */
    static void hideTclMenuBar(Activity a) {
        int id = a.getResources().getIdentifier("decor_menu_bar", "id", "android");
        if (id == 0) return;
        View decor = a.getWindow().getDecorView();
        Runnable hide = () -> {
            View mb = decor.findViewById(id);
            if (mb != null && mb.getVisibility() != View.GONE) mb.setVisibility(View.GONE);
        };
        hide.run();
        decor.post(hide);
        decor.getViewTreeObserver().addOnGlobalLayoutListener(hide::run);
    }

    /** Edge-to-edge window; pads `root` for the status bar and a visible keyboard only. */
    static void edgeToEdge(Activity a, View root, int statusBarColor) {
        a.getWindow().setDecorFitsSystemWindows(false);
        a.getWindow().setStatusBarColor(statusBarColor);
        a.getWindow().setNavigationBarColor(0);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top = ins.getInsets(android.view.WindowInsets.Type.statusBars()).top;
            int bottom = ins.isVisible(android.view.WindowInsets.Type.ime()) ? ins.getInsets(android.view.WindowInsets.Type.ime()).bottom : 0;
            v.setPadding(0, top, 0, bottom);
            return android.view.WindowInsets.CONSUMED;
        });
    }
}
