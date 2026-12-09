package com.schedulewidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.List;

/** Напоминания перед уроком и режим "не беспокоить" на время урока. */
class Notifier {
    static SharedPreferences ui(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE); }

    static int remindMin(Context c) { return ui(c).getInt("remind", 0); }
    static boolean dndOn(Context c) { return ui(c).getBoolean("dnd", false); }
    static boolean lunchOn(Context c) { return ui(c).getBoolean("lunch_on", true); }
    static boolean wanted(Context c) { return remindMin(c) > 0 || dndOn(c) || lunchOn(c) || Deadline.hasUpcoming(c); }

    /** Ближайший момент, когда нужно отправить напоминание (или Long.MAX_VALUE). */
    static long nextNotify(Context c, long now) {
        int rm = remindMin(c);
        if (rm <= 0) return Deadline.nextNotify(c, now);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        long best = Long.MAX_VALUE;
        for (int off = 0; off <= 1; off++) {
            Calendar d = (Calendar) cal.clone();
            d.add(Calendar.DAY_OF_YEAR, off);
            for (Schedule.Lesson l : Schedule.forDate(c, d)) {
                long t = Schedule.atMinute(d, 0, l.start) - rm * 60000L;
                if (t > now && t < best) best = t;
            }
        }
        return Math.min(best, Deadline.nextNotify(c, now));
    }

    static void run(Context c, Schedule.State st, long now) {
        remind(c, now);
        Deadline.run(c, now);
        dnd(c, st);
        lunch(c, st, now);
    }

    /** ОБЕД: одно громкое уведомление в начале большой перемены. */
    static void lunch(Context c, Schedule.State st, long now) {
        if (!st.lunch || !lunchOn(c)) return;
        String key = Schedule.dkey(st.cal) + "L" + st.target;
        if (key.equals(ui(c).getString("last_lunch", ""))) return;
        ui(c).edit().putString("last_lunch", key).apply();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("lunch", "Обед", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent pi = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, "lunch")
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(0xFFFF6B00)
                .setColorized(true)
                .setContentTitle("🍽 ОБЕД!!! ПРАЗДНИК НАСТАЛ 🍽")
                .setContentText(st.label.replace("🍽", "").trim() + " · " + st.sub)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try { nm.notify(1002, n); } catch (SecurityException ignored) { }
    }

    static void remind(Context c, long now) {
        int rm = remindMin(c);
        if (rm <= 0) return;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        List<Schedule.Lesson> ls = Schedule.forDate(c, cal);
        for (Schedule.Lesson l : ls) {
            long start = Schedule.atMinute(cal, 0, l.start);
            long from = start - rm * 60000L;
            String key = Schedule.dkey(cal) + "#" + l.num;
            if (now >= from && now < start && !key.equals(ui(c).getString("last_notified", ""))) {
                ui(c).edit().putString("last_notified", key).apply();
                post(c, l, (int) Math.max(1, (start - now + 30000) / 60000));
                return;
            }
        }
    }

    static void post(Context c, Schedule.Lesson l, int minutes) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("lessons", "Напоминания об уроках", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent pi = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title = "Через " + minutes + " мин — " + l.name;
        String text = "Начало в " + Schedule.hm(l.start) + (l.room.isEmpty() ? "" : " · каб. " + l.room);
        Notification n = new Notification.Builder(c, "lessons")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try { nm.notify(1001, n); } catch (SecurityException ignored) { }
    }

    /** На время урока включаем "Только важные", после урока возвращаем прежний режим. */
    static void dnd(Context c, Schedule.State st) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        SharedPreferences p = ui(c);
        boolean set = p.getBoolean("dnd_set", false);
        boolean can = nm.isNotificationPolicyAccessGranted();
        boolean inLesson = st.progress >= 0 && !st.lunch;
        if (dndOn(c) && can && inLesson) {
            if (!set) {
                p.edit().putBoolean("dnd_set", true).putInt("dnd_prev", nm.getCurrentInterruptionFilter()).apply();
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            }
        } else if (set) {
            if (can) {
                int prev = p.getInt("dnd_prev", NotificationManager.INTERRUPTION_FILTER_ALL);
                if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) prev = NotificationManager.INTERRUPTION_FILTER_ALL;
                // возвращаем, только если пользователь сам не поменял режим
                if (nm.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    nm.setInterruptionFilter(prev);
            }
            p.edit().putBoolean("dnd_set", false).apply();
        }
    }
}
