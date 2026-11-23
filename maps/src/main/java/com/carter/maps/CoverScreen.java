package com.carter.maps;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.carter.maps.nav.Glance;

/**
 * Next turn on the outside (closed-flip) screen while navigating: arrow, distance, street.
 *
 * The T408DL's outside screen is a 128x128 "Sub Screen" (display 1, FLAG_PRESENTATION). With the flip
 * closed it normally shows the Dumb Down launcher's clock, an ordinary app window of type PRESENTATION
 * (checked with `dumpsys window windows` on 2026-11-23). Our window is TYPE_APPLICATION_OVERLAY, which
 * stacks above it, so it covers the clock until navigation ends. Opened from NavService, which has no
 * activity window token, so it needs "display over other apps":
 *   adb shell appops set com.carter.maps SYSTEM_ALERT_WINDOW allow
 * Without that (or on a phone with no second screen) it logs and does nothing.
 */
final class CoverScreen {
    private static final String TAG = "MapsCover";
    private final WindowManager wm;
    private final LinearLayout root;
    private final TurnArrowView arrow;
    private final TextView dist, street, thenText, corner;
    private final TurnArrowView thenArrow;
    private final LinearLayout thenRow;
    private final View barFill, barTrack;
    private final int distWidth; // px beside the arrow

    private CoverScreen(Context c, WindowManager wm, int screenWidth) {
        this.wm = wm;
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF000000);
        int pad = px(c, 2);
        root.setPadding(pad, pad, pad, pad);
        // The screen is only 128x128 px (about 96 dp), and this phone's font size is 130%. Text here is
        // sized in dp, not sp, so the font setting can't push it off the screen (at 130%, "50 ft" and
        // "Freedom Dr" were both cut to "..." on 2026-11-23).
        // Top row: arrow beside the distance, like a car's instrument cluster. The distance shrinks to
        // whatever fits beside the arrow ("400 ft", "12.4 mi").
        // Arrival time, small, top-right; INVISIBLE rather than GONE so the layout doesn't jump when it toggles
        corner = label(c, 10, 0xFF8E8E93, Typeface.BOLD);
        corner.setHorizontallyScrolling(false);
        corner.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        corner.setVisibility(View.INVISIBLE);
        root.addView(corner, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER);
        arrow = new TurnArrowView(c, 0xFFFFFFFF);
        top.addView(arrow, new LinearLayout.LayoutParams(px(c, 34), px(c, 34)));
        dist = label(c, 28, 0xFFFFFFFF, Typeface.BOLD);
        dist.setHorizontallyScrolling(false); // fitted by fitDistance, never scrolls
        // screenWidth comes from the outside display itself: the display context's DisplayMetrics still
        // reported the main screen's 240 px, so "60 ft" was sized for twice the room and ran off the edge.
        distWidth = screenWidth - 2 * pad - px(c, 34) - px(c, 3) - px(c, 6); // 6 dp spare so the group centres
        // wrap_content so arrow + distance centre together as one group (fitDistance keeps it within distWidth)
        LinearLayout.LayoutParams distLp = new LinearLayout.LayoutParams(-2, px(c, 36));
        distLp.leftMargin = px(c, 3);
        top.addView(dist, distLp);
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        // Street and "then" scroll sideways (marquee) when the name is longer than the screen.
        street = label(c, 15, 0xFFE5E5EA, Typeface.NORMAL);
        root.addView(street, new LinearLayout.LayoutParams(-1, -2));

        // "then <turn>" row for back-to-back turns
        thenRow = new LinearLayout(c);
        thenRow.setGravity(Gravity.CENTER);
        thenArrow = new TurnArrowView(c, 0xFFC7C7CC);
        thenRow.addView(thenArrow, new LinearLayout.LayoutParams(px(c, 14), px(c, 14)));
        thenText = label(c, 12, 0xFFC7C7CC, Typeface.NORMAL);
        LinearLayout.LayoutParams thenLp = new LinearLayout.LayoutParams(0, -2, 1);
        thenLp.leftMargin = px(c, 2);
        thenRow.addView(thenText, thenLp);
        thenRow.setVisibility(View.GONE);
        root.addView(thenRow, new LinearLayout.LayoutParams(-1, -2));

        // countdown bar to the turn: fill + track, split by layout weight
        LinearLayout bar = new LinearLayout(c);
        barFill = new View(c);
        barFill.setBackgroundColor(0xFFFFFFFF);
        barTrack = new View(c);
        barTrack.setBackgroundColor(0xFF3A3A3C);
        bar.addView(barFill, new LinearLayout.LayoutParams(0, -1, 0));
        bar.addView(barTrack, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, px(c, 4));
        barLp.topMargin = px(c, 3);
        root.addView(bar, barLp);
    }

    /** Shows the cover view, or returns null if there's no outside screen or no overlay permission. */
    static CoverScreen show(Context c) {
        Display sub = null;
        for (Display d : c.getSystemService(DisplayManager.class).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION))
            if (d.getDisplayId() != Display.DEFAULT_DISPLAY) { sub = d; break; }
        if (sub == null) { Log.i(TAG, "no outside screen"); return null; }
        if (!Settings.canDrawOverlays(c)) { Log.w(TAG, "no overlay permission; see CoverScreen for the adb grant"); return null; }
        Context dc = c.createDisplayContext(sub);
        WindowManager wm = dc.getSystemService(WindowManager.class);
        android.graphics.Point size = new android.graphics.Point();
        sub.getRealSize(size);
        CoverScreen cs = new CoverScreen(dc, wm, size.x);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE);
        try { wm.addView(cs.root, lp); }
        catch (Exception e) { Log.w(TAG, "couldn't open outside screen", e); return null; }
        Log.i(TAG, "showing on display " + sub.getDisplayId());
        return cs;
    }

    void update(Glance g) {
        arrow.setType(g.arrow);
        corner.setText(g.corner.replace(" am", "a").replace(" pm", "p")); // "11:42a": fits the corner
        corner.setVisibility(g.corner.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        fitDistance(g.distance);
        Scroller.set(street, g.line);
        boolean then = g.thenArrow >= 0;
        thenRow.setVisibility(then ? View.VISIBLE : View.GONE);
        if (then) { thenArrow.setType(g.thenArrow); Scroller.set(thenText, g.thenText); }
        ((View) barFill.getParent()).setVisibility(g.bar < 0 ? View.INVISIBLE : View.VISIBLE);
        if (g.bar >= 0) {
            ((LinearLayout.LayoutParams) barFill.getLayoutParams()).weight = g.bar;
            ((LinearLayout.LayoutParams) barTrack.getLayoutParams()).weight = 1 - g.bar;
            barFill.requestLayout();
        }
    }

    /** A plain status in place of directions (starting, rerouting). */
    void status(String big, String small) {
        Glance g = new Glance();
        g.arrow = 1;
        g.distance = big;
        g.line = small;
        update(g);
    }

    void hide() {
        try { wm.removeView(root); } catch (Exception ignored) {}
    }

    /**
     * Largest size (30 dp down to 12 dp) at which the distance fits beside the arrow. TextView's own
     * auto-size doesn't apply to single-line scrolling text, which left "0.1 mi" cut to "0.1".
     */
    private void fitDistance(String text) {
        if (text.equals(dist.getText().toString())) return;
        android.graphics.Paint p = new android.graphics.Paint(dist.getPaint());
        float density = dist.getResources().getDisplayMetrics().density, dp = 30;
        for (; dp > 12; dp -= 1) {
            p.setTextSize(dp * density);
            if (p.measureText(text) <= distWidth) break;
        }
        dist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp);
        dist.setText(text);
    }

    /** One-line label in dp, so the phone's 130% font scale can't push it off the 128 px screen. */
    private static TextView label(Context c, float dp, int color, int style) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", style));
        // Start-aligned on purpose: with horizontal scrolling on, CENTER gravity centres the text in a
        // very wide virtual line, which put names that fit off-screen (2026-11-23). Scroller centres them.
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setHorizontallyScrolling(true);
        return t;
    }

    /**
     * Back-and-forth scroll for names wider than the screen: hold 1.5 s at the start, glide to the end,
     * hold, glide back. The built-in marquee loops by jumping back to the start, which looked glitchy.
     * Names that fit are centred and don't move.
     */
    static final class Scroller implements Runnable {
        private static final int HOLD_MS = 1500, STEP_MS = 30, STEP_PX = 1;
        private final TextView t;
        private int max, dir = 1;

        private Scroller(TextView t) { this.t = t; }

        static void set(TextView t, String text) {
            if (text.equals(t.getText().toString())) return;
            Scroller s = (Scroller) t.getTag();
            if (s == null) { s = new Scroller(t); t.setTag(s); }
            t.removeCallbacks(s);
            t.setText(text);
            t.scrollTo(0, 0);
            Scroller go = s;
            t.post(() -> {
                int avail = t.getWidth() - t.getPaddingLeft() - t.getPaddingRight();
                go.max = Math.round(t.getPaint().measureText(text)) - avail;
                go.dir = 1;
                if (go.max > 0) t.postDelayed(go, HOLD_MS);
                else t.scrollTo(go.max / 2, 0); // fits: a negative scroll shifts it right, to the centre
            });
        }

        @Override public void run() {
            int x = Math.max(0, Math.min(max, t.getScrollX() + dir * STEP_PX));
            t.scrollTo(x, 0);
            if (x == max || x == 0) { dir = -dir; t.postDelayed(this, HOLD_MS); }
            else t.postDelayed(this, STEP_MS);
        }
    }

    private static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }
}
