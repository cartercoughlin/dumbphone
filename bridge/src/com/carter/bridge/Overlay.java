package com.carter.bridge;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Draws the dialed name and number over the top of the call screen, on the main screen and the
 * outer screen, while a bridge call
 * is up. The window can't take focus or touches, so the keypad, soft keys and flip still go to the
 * call screen underneath. Held in a static field rather than a service (background service starts
 * are blocked); a visible overlay keeps the process alive. Needs "display over other apps" (granted by build.sh via appops).
 */
public final class Overlay {
    private static final String TAG = "bridge";
    private static final long CHECK_MS = 5_000;

    /** One panel per screen: the main screen and the outer (sub) screen. */
    private static final java.util.List<View> views = new java.util.ArrayList<>();
    private static Context app;
    private static final Handler h = new Handler(Looper.getMainLooper());
    // Backstop for a missed IDLE broadcast: hide once there's no call.
    private static final Runnable check = new Runnable() {
        @Override public void run() {
            TelephonyManager tm = app.getSystemService(TelephonyManager.class);
            if (tm != null && tm.getCallState() == TelephonyManager.CALL_STATE_IDLE) { hide(app); return; }
            h.postDelayed(this, CHECK_MS);
        }
    };

    private Overlay() {}

    /** Main thread only (a receiver's onReceive is). */
    static void show(Context c, String name, String ten) {
        app = c.getApplicationContext();
        if (!Settings.canDrawOverlays(app)) { Log.w(TAG, "no overlay permission; call screen unchanged"); return; }
        hide(app);
        boolean named = name != null && !name.isEmpty();
        String title = named ? name : Numbers.pretty(ten), sub = named ? Numbers.pretty(ten) : null;
        DisplayManager dm = app.getSystemService(DisplayManager.class);
        for (Display d : dm.getDisplays()) {
            boolean outer = d.getDisplayId() != Display.DEFAULT_DISPLAY;
            if (outer && (d.getFlags() & Display.FLAG_PRESENTATION) == 0) continue;
            add(app.createDisplayContext(d), title, sub, outer);
        }
        if (!views.isEmpty()) h.postDelayed(check, CHECK_MS * 2);
    }

    private static void add(Context ctx, String title, String sub, boolean outer) {
        View view = build(ctx, title, sub, outer);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP;
        lp.y = outer ? 0 : statusBarHeight();
        try {
            ctx.getSystemService(WindowManager.class).addView(view, lp);
            views.add(view);
        } catch (Exception e) {
            Log.w(TAG, "could not show overlay on display " + ctx.getDisplay().getDisplayId(), e);
        }
    }

    static void hide(Context c) {
        h.removeCallbacks(check);
        for (View v : views) {
            try { v.getContext().getSystemService(WindowManager.class).removeView(v); } catch (Exception ignored) {}
        }
        views.clear();
    }

    private static View build(Context ctx, String title, String sub, boolean outer) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundColor(Ui.BG);
        int pad = Math.round((outer ? 4 : 10) * d), vpad = Math.round((outer ? 6 : 14) * d);
        box.setPadding(pad, vpad, pad, vpad);
        box.addView(label(ctx, "bridge call", outer ? 8 : 12, Ui.HL));
        TextView t = label(ctx, title, outer ? 14 : 22, Ui.FG);
        t.setPadding(0, Math.round((outer ? 2 : 6) * d), 0, 0);
        box.addView(t);
        if (sub != null) {
            TextView n = label(ctx, sub, outer ? 9 : 15, Ui.DIM);
            n.setMaxLines(1);
            box.addView(n);
        }
        return box;
    }

    private static TextView label(Context ctx, String s, int sp, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    private static int statusBarHeight() {
        int res = app.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return res > 0 ? app.getResources().getDimensionPixelSize(res) : 0;
    }
}
