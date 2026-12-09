package com.schedulewidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Контрольные и дедлайны: свои пометки на дату + напоминания вечером накануне и утром в день. Хранятся только на телефоне. */
class Deadline {
    static final int EVE_MIN = 18 * 60, MORNING_MIN = 7 * 60 + 30;   // 18:00 накануне, 07:30 в день
    static final long LATE_MS = 6 * 3600 * 1000L;                     // опоздавшее напоминание показываем не позже чем через 6 часов

    static class Item {
        final String id, text;
        final int date;   // yyyymmdd
        Item(String id, int date, String text) { this.id = id; this.date = date; this.text = text; }
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("deadlines", Context.MODE_PRIVATE); }

    static synchronized List<Item> all(Context c) {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                r.add(new Item(o.getString("id"), o.getInt("d"), o.getString("t")));
            }
        } catch (Exception ignored) { }
        return r;
    }

    private static void save(Context c, List<Item> l) {
        try {
            JSONArray a = new JSONArray();
            for (Item it : l) a.put(new JSONObject().put("id", it.id).put("d", it.date).put("t", it.text));
            sp(c).edit().putString("items", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    static List<Item> forDate(Context c, int date) {
        List<Item> r = new ArrayList<>();
        for (Item it : all(c)) if (it.date == date) r.add(it);
        return r;
    }

    /** Добавляет пометку; уже прошедшие к этому моменту напоминания помечает показанными (чтобы не сыпать уведомлениями сразу). */
    static synchronized void add(Context c, int date, String text) {
        List<Item> l = all(c);
        int old = Schedule.dkey(daysFromNow(-14));
        List<Item> keep = new ArrayList<>();
        for (Item it : l) if (it.date >= old) keep.add(it);
        Item n = new Item("d" + System.currentTimeMillis(), date, text.trim());
        keep.add(n);
        save(c, keep);
        long now = System.currentTimeMillis();
        for (int stage = 0; stage < 2; stage++) if (stageTime(n, stage) <= now) markShown(c, n, stage);
        ScheduleWidget.updateAll(c);   // пересчитать будильник уведомлений
    }

    static synchronized void remove(Context c, String id) {
        List<Item> keep = new ArrayList<>();
        for (Item it : all(c)) if (!it.id.equals(id)) keep.add(it);
        save(c, keep);
        ScheduleWidget.updateAll(c);
    }

    // ---------- время напоминаний ----------
    static Calendar daysFromNow(int d) {
        Calendar x = Calendar.getInstance();
        x.add(Calendar.DAY_OF_YEAR, d);
        return x;
    }

    static Calendar cal(int key) {
        Calendar x = Calendar.getInstance();
        x.set(key / 10000, (key / 100) % 100 - 1, key % 100, 0, 0, 0);
        x.set(Calendar.MILLISECOND, 0);
        return x;
    }

    /** stage 0 — накануне в 18:00, stage 1 — в день в 07:30. */
    static long stageTime(Item it, int stage) {
        Calendar x = cal(it.date);
        if (stage == 0) { x.add(Calendar.DAY_OF_YEAR, -1); x.set(Calendar.HOUR_OF_DAY, EVE_MIN / 60); x.set(Calendar.MINUTE, EVE_MIN % 60); }
        else { x.set(Calendar.HOUR_OF_DAY, MORNING_MIN / 60); x.set(Calendar.MINUTE, MORNING_MIN % 60); }
        return x.getTimeInMillis();
    }

    static boolean shown(Context c, Item it, int stage) { return sp(c).getBoolean("n_" + it.id + "_" + stage, false); }

    static void markShown(Context c, Item it, int stage) { sp(c).edit().putBoolean("n_" + it.id + "_" + stage, true).apply(); }

    /** Ближайшее ещё не показанное напоминание после now (или Long.MAX_VALUE). */
    static long nextNotify(Context c, long now) {
        long best = Long.MAX_VALUE;
        for (Item it : all(c))
            for (int s = 0; s < 2; s++) {
                long t = stageTime(it, s);
                if (t > now && t < best && !shown(c, it, s)) best = t;
            }
        return best;
    }

    static boolean hasUpcoming(Context c) { return nextNotify(c, System.currentTimeMillis()) != Long.MAX_VALUE; }

    /** Показывает наступившие напоминания. Вызывается из Notifier.run. */
    static void run(Context c, long now) {
        for (Item it : all(c))
            for (int s = 0; s < 2; s++) {
                long t = stageTime(it, s);
                if (t > now || shown(c, it, s)) continue;
                markShown(c, it, s);
                if (now - t > LATE_MS) continue;   // слишком поздно — молча пропускаем
                post(c, it, s);
            }
    }

    private static void post(Context c, Item it, int stage) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("deadlines", "Контрольные и дедлайны", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent pi = PendingIntent.getActivity(c, 4, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, "deadlines")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle((stage == 0 ? "Завтра: " : "Сегодня: ") + it.text)
                .setContentText(stage == 0 ? "Не забудьте подготовиться" : "Удачи!")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try { nm.notify(2000 + (it.id.hashCode() & 0xFFFF), n); } catch (SecurityException ignored) { }
    }

    // ---------- отсчёт до каникул ----------
    /** Дней от сегодня до начала ближайших каникул (0 — начинаются сегодня); -1, если впереди каникул нет. name — через out[0]. */
    static int daysToVacation(Context c, String[] out) {
        Calendar today = Calendar.getInstance();
        int tk = Schedule.dkey(today);
        Schedule.Vac best = null;
        for (Schedule.Vac v : Schedule.vacations(c))
            if (v.start >= tk && v.name.toLowerCase(java.util.Locale.ROOT).contains("каникул") && (best == null || v.start < best.start)) best = v;
        if (best == null) return -1;
        Calendar a = cal(tk), b = cal(best.start);
        out[0] = best.name;
        return (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
    }

    static String days(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 14) return n + " дней";
        switch (n % 10) {
            case 1: return n + " день";
            case 2: case 3: case 4: return n + " дня";
            default: return n + " дней";
        }
    }
}
