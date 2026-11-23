package com.carter.reminders;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Scheduling (AlarmManager) and the "reminder is due" notification. */
public final class Alarms {
    static final String CHANNEL = "due";
    static final String EXTRA_ID = "id";

    static PendingIntent firePi(Context c, int id) {
        Intent i = new Intent(c, AlarmReceiver.class).putExtra(EXTRA_ID, id);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent ringPi(Context c, int id) {
        Intent i = new Intent(c, RingActivity.class).putExtra(EXTRA_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void schedule(Context c, Store.Item it) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        // setAlarmClock is exact, survives Doze, and shows the alarm icon in the status bar.
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(it.when, show), firePi(c, it.id));
    }

    public static void cancel(Context c, int id) {
        c.getSystemService(AlarmManager.class).cancel(firePi(c, id));
        c.getSystemService(NotificationManager.class).cancel(id);
    }

    public static void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Store.Item it : Store.all(c)) {
            if (it.when > now) schedule(c, it);
            else notifyDue(c, it); // missed while phone was off
        }
    }

    static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Due reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 600});
        ch.setBypassDnd(true);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    public static void notifyDue(Context c, Store.Item it) {
        ensureChannel(c);
        Notification n = new Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(it.title)
            .setContentText(label(it.when))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(ringPi(c, it.id))
            .setFullScreenIntent(ringPi(c, it.id), true)
            .setAutoCancel(true)
            .build();
        c.getSystemService(NotificationManager.class).notify(it.id, n);
    }

    /** "today 5:00 pm", "tomorrow 9:00 am", "fri, nov 27 9:30 am". */
    public static String label(long when) { return dayLabel(when) + " · " + timeLabel(when); }

    public static String timeLabel(long when) {
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(when)).toLowerCase(Locale.US);
    }

    public static String dayLabel(long when) {
        int dDay = daysFromToday(when);
        if (dDay == 0) return "today";
        if (dDay == 1) return "tomorrow";
        if (dDay == -1) return "yesterday";
        if (dDay > 1 && dDay < 7) return new SimpleDateFormat("EEEE", Locale.US).format(new Date(when)).toLowerCase(Locale.US);
        return new SimpleDateFormat("EEE, MMM d", Locale.US).format(new Date(when)).toLowerCase(Locale.US);
    }

    public static int daysFromToday(long when) {
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(when);
        return daysBetween(Calendar.getInstance(), t);
    }

    private static int daysBetween(Calendar a, Calendar b) {
        Calendar x = (Calendar) a.clone(), y = (Calendar) b.clone();
        for (Calendar k : new Calendar[]{x, y}) { k.set(Calendar.HOUR_OF_DAY, 12); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); }
        return (int) Math.round((y.getTimeInMillis() - x.getTimeInMillis()) / 86400000.0);
    }
}
