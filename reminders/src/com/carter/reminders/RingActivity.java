package com.carter.reminders;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.app.NotificationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen "reminder due" screen: done or snooze 10 min. */
public class RingActivity extends Activity {
    private int id;
    private ObjectAnimator pulse;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable buzz = new Runnable() {
        int count = 0;
        @Override public void run() {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 500, 250, 500}, -1));
            if (++count < 6) h.postDelayed(this, 10000); // re-buzz every 10s for a minute
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Ui.BG);
        id = getIntent().getIntExtra(Alarms.EXTRA_ID, -1);
        Store.Item it = Store.get(this, id);
        if (it == null) {
            // Already done or deleted: tapping its notification should still land in the app.
            startActivity(new android.content.Intent(this, MainActivity.class));
            finish();
            return;
        }

        Ui ui = new Ui(this);
        LinearLayout body = ui.screen("reminder", Alarms.timeLabel(it.when), "snooze", "select", "done");
        body.setGravity(Gravity.CENTER_HORIZONTAL);

        ui.spacer(body, 10);
        ImageView bell = new ImageView(this);
        bell.setImageResource(R.drawable.ic_launcher);
        body.addView(bell, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
        pulse = ObjectAnimator.ofPropertyValuesHolder(bell,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f));
        pulse.setDuration(550);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.start();

        TextView title = ui.text(it.title, 22, Ui.FG, Ui.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
        body.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View done = ui.row(body, "✓", "done", null, Ui.HL, this::done);
        ui.row(body, "⏱", "snooze 10 min", null, Ui.FG, this::snooze);
        done.requestFocus();
        h.post(buzz);
    }

    private void done() {
        Alarms.cancel(this, id);
        Store.remove(this, id);
        finish();
    }

    private void snooze() {
        Store.Item s = Store.get(this, id);
        if (s != null) {
            s.when = System.currentTimeMillis() + 10 * 60 * 1000L;
            Store.update(this, s);
            getSystemService(NotificationManager.class).cancel(id);
            Alarms.schedule(this, s);
        }
        finish();
    }

    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        if (ev.getRepeatCount() > 0) return true; // a held key must not snooze/dismiss more than once
        if (code == KeyEvent.KEYCODE_SOFT_LEFT) { snooze(); return true; }
        if (code == KeyEvent.KEYCODE_SOFT_RIGHT) { done(); return true; }
        return super.onKeyDown(code, ev);
    }

    @Override public void onBackPressed() { snooze(); }

    @Override protected void onDestroy() {
        h.removeCallbacks(buzz);
        if (pulse != null) pulse.cancel();
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null) v.cancel();
        super.onDestroy();
    }
}
