package io.github.bassim32.twa;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.Calendar;
import java.util.Map;

public class ReminderReceiver extends BroadcastReceiver {
    static final String CH = "study_reminders";
    static final String PREF = "study_notif";

    @Override public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        if (i != null && i.hasExtra("oid")) { fireOnce(c, i.getStringExtra("oid")); return; }
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)) {
            rearmOnce(c);
            SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (sp.getBoolean("on", false)) schedule(c, sp.getInt("h", 17), sp.getInt("m", 0), sp.getString("t", "دراسة حول العالم"), sp.getString("x", "حان وقت الدراسة"));
            return;
        }
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (!sp.getBoolean("on", false)) return;
        show(c, sp.getString("t", "دراسة حول العالم"), sp.getString("x", "حان وقت الدراسة"));
        schedule(c, sp.getInt("h", 17), sp.getInt("m", 0), sp.getString("t", "دراسة حول العالم"), sp.getString("x", "حان وقت الدراسة"));
    }

    static void show(Context c, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CH, "تذكير الدراسة", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int fl = Build.VERSION.SDK_INT >= 23 ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(c, 7, open, fl);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true);
        nm.notify(4242, b.build());
    }

    /** Schedules the next occurrence of hour:min (one alarm; re-armed each time it fires). */
    static void schedule(Context c, int h, int m, String title, String text) {
        SharedPreferences.Editor e = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        e.putBoolean("on", true).putInt("h", h).putInt("m", m).putString("t", title).putString("x", text).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, m); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 30000) cal.add(Calendar.DAY_OF_YEAR, 1);
        Intent in = new Intent(c, ReminderReceiver.class);
        int fl = Build.VERSION.SDK_INT >= 23 ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, in, fl);
        am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
    }

    static void cancel(Context c) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("on", false).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        int fl = Build.VERSION.SDK_INT >= 23 ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : PendingIntent.FLAG_UPDATE_CURRENT;
        am.cancel(PendingIntent.getBroadcast(c, 1, new Intent(c, ReminderReceiver.class), fl));
    }

    // ---- one-off reminders for calendar events/exams (value "when|title|text" per id) ----
    static final String PREF1 = "study_once";
    static PendingIntent oncePi(Context c, String id) {
        Intent in = new Intent(c, ReminderReceiver.class).putExtra("oid", id);
        int fl = Build.VERSION.SDK_INT >= 23 ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : PendingIntent.FLAG_UPDATE_CURRENT;
        return PendingIntent.getBroadcast(c, 100000 + (id.hashCode() & 0xffff), in, fl);
    }
    static void arm(Context c, String id, long when) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = oncePi(c, id);
        if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        else am.set(AlarmManager.RTC_WAKEUP, when, pi);
    }
    static void scheduleOnce(Context c, String id, long when, String title, String text) {
        if (id == null || id.length() == 0 || when <= System.currentTimeMillis()) return;
        c.getSharedPreferences(PREF1, Context.MODE_PRIVATE).edit().putString(id, when + "|" + title.replace("|", "/") + "|" + text.replace("|", "/")).apply();
        arm(c, id, when);
    }
    static void cancelOnce(Context c, String id) {
        c.getSharedPreferences(PREF1, Context.MODE_PRIVATE).edit().remove(id).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(oncePi(c, id));
    }
    static void fireOnce(Context c, String id) {
        SharedPreferences sp = c.getSharedPreferences(PREF1, Context.MODE_PRIVATE);
        String v = sp.getString(id, null);
        if (v == null) return;
        String[] p = v.split("\\|", 3);
        sp.edit().remove(id).apply();
        if (p.length < 3) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "تذكير الدراسة", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int fl = Build.VERSION.SDK_INT >= 23 ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(c, 8, open, fl);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(p[1]).setContentText(p[2]).setContentIntent(pi).setAutoCancel(true);
        nm.notify(5000 + (id.hashCode() & 0xfff), b.build());
    }
    static void rearmOnce(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF1, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            try {
                long w = Long.parseLong(String.valueOf(e.getValue()).split("\\|", 3)[0]);
                if (w > now) arm(c, e.getKey(), w); else sp.edit().remove(e.getKey()).apply();
            } catch (Exception x) { sp.edit().remove(e.getKey()).apply(); }
        }
    }
}
