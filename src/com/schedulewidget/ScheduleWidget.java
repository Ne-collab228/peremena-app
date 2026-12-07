package com.schedulewidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Calendar;

public class ScheduleWidget extends AppWidgetProvider {
    static final String TICK = "com.schedulewidget.TICK";
    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (a != null && !a.startsWith("android.appwidget.action.")) updateAll(c);
        boolean ours = a != null && !a.startsWith("android.appwidget.action.");
        final boolean hw = ours && Homework.linked(c) && Homework.stale(c, Homework.STALE_MS);
        if (hw) {
            final PendingResult pr = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> {
                try {
                    if (hw) Homework.sync(app, false);
                    updateAll(app);
                } finally { pr.finish(); }
            }).start();
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }
    @Override public void onEnabled(Context c) { updateAll(c); }
    @Override public void onDisabled(Context c) { updateAll(c); }

    static PendingIntent tickIntent(Context c) {
        Intent i = new Intent(c, ScheduleWidget.class).setAction(TICK);
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Отдельный (не будящий) будильник на смену минуты точечного таймера Nothing; свой requestCode, чтобы не трогать tickIntent. */
    static PendingIntent dotIntent(Context c) {
        Intent i = new Intent(c, ScheduleWidget.class).setAction(TICK);
        return PendingIntent.getBroadcast(c, 2, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancelDotAlarm(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(dotIntent(c));
    }

    static void scheduleDot(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = dotIntent(c);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi);
        else am.set(AlarmManager.RTC, at, pi);
    }

    static void cancelAlarm(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(tickIntent(c));
        cancelDotAlarm(c);
    }

    static void schedule(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = tickIntent(c);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    static int[] ids(Context c, Class<?> k) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, k));
    }

    /** Перерисовать все виджеты и поставить будильник на ближайшую смену состояния. */
    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] a = ids(c, ScheduleWidget.class), b = ids(c, RoomWidget.class), d = ids(c, DayWidget.class);
        long now = System.currentTimeMillis();
        Schedule.State st = Schedule.compute(c, now);
        for (int id : a) m.updateAppWidget(id, build(c, id, now, st));
        for (int id : b) m.updateAppWidget(id, buildRoom(c, id, now, st));
        for (int id : d) m.updateAppWidget(id, buildDay(c, id, now, st));
        Notifier.run(c, st, now);
        if (a.length + b.length + d.length == 0 && !Notifier.wanted(c)) { cancelAlarm(c); return; }
        long at = Math.min(Math.min(st.nextEvent, Notifier.nextNotify(c, now)), Schedule.atMinute(st.cal, 1, 0));
        schedule(c, at + 500);
        // точечный таймер Nothing меняется раз в минуту, а не на конец урока
        if (a.length > 0 && WStyle.get(c).theme == 1 && !st.lunch && !st.empty && !st.noTimer) {
            long rem = Math.max(1, st.target - now);
            scheduleDot(c, now + ((rem - 1) % 60000) + 1);
        } else cancelDotAlarm(c);
    }

    static PendingIntent openApp(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void timer(RemoteViews rv, long now, Schedule.State st) {
        boolean hide = st.empty || st.noTimer;
        rv.setViewVisibility(R.id.timer, hide ? View.GONE : View.VISIBLE);
        rv.setChronometerCountDown(R.id.timer, true);
        rv.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + (st.target - now), null, !hide);
    }

    static final int SP = android.util.TypedValue.COMPLEX_UNIT_SP;

    /** Виджет «Кабинет» 2×1: огромный номер кабинета текущего/следующего урока. */
    static RemoteViews buildRoom(Context c, int id, long now, Schedule.State st) {
        WStyle ws = WStyle.get(c);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_room);
        if (st.lunch) { rv.setImageViewBitmap(R.id.bg, WStyle.gradient(0xFFFF2D00, 0xFFFFB300)); rv.setInt(R.id.bg, "setImageAlpha", 255); }
        else { rv.setImageViewBitmap(R.id.bg, ws.bitmap(c, id, 320, 160)); rv.setInt(R.id.bg, "setImageAlpha", ws.bgAlpha()); }
        WStyle.Tx t = st.lunch ? WStyle.Tx.DARK : ws.tx;
        rv.setTextColor(R.id.roomcap, st.lunch ? t.cap : t.hot);
        rv.setTextColor(R.id.room, t.main);
        rv.setTextColor(R.id.main, t.main);
        rv.setTextColor(R.id.timer, t.main);
        rv.setTextColor(R.id.cap, t.cap);
        rv.setInt(R.id.div, "setBackgroundColor", t.div);
        float k = ws.scale / 100f;
        String room = st.empty ? "—" : st.lunch ? "🍽" : st.focusRoom.isEmpty() ? "—" : st.focusRoom;
        rv.setTextViewText(R.id.room, room);
        rv.setTextViewTextSize(R.id.room, SP, (room.length() > 3 ? 26 : 34) * k);
        rv.setTextViewText(R.id.roomcap, st.lunch ? "ОБЕД!!!" : "КАБИНЕТ");
        rv.setTextViewText(R.id.main, st.empty ? "Добавьте уроки" : st.lunch ? "Потом: " + st.focusName : st.focusName);
        rv.setTextViewTextSize(R.id.main, SP, 13 * k);
        rv.setTextViewTextSize(R.id.timer, SP, 18 * k);
        rv.setTextViewText(R.id.cap, st.cap);
        timer(rv, now, st);
        rv.setOnClickPendingIntent(R.id.root, openApp(c));
        return rv;
    }

    /** Виджет «Весь день»: уроки с временем, кабинетами и ДЗ; идущий урок подсвечен. */
    static RemoteViews buildDay(Context c, int id, long now, Schedule.State st) {
        WStyle ws = WStyle.get(c);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_day);
        rv.setImageViewBitmap(R.id.bg, ws.bitmap(c, id, 360, 300));
        WStyle.Tx t = ws.tx;
        rv.setTextColor(R.id.title, t.main);
        rv.setTextColor(R.id.cap, t.cap);
        rv.setTextColor(R.id.timer, t.main);
        rv.setInt(R.id.div, "setBackgroundColor", t.div);
        rv.setInt(R.id.bg, "setImageAlpha", ws.bgAlpha());
        float k = ws.scale / 100f;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int minNow = Schedule.minOf(cal);
        Calendar day = null;
        int off = 0;
        java.util.List<Schedule.Lesson> ls = new java.util.ArrayList<>();
        for (; off <= 130; off++) {
            Calendar d = (Calendar) cal.clone();
            d.add(Calendar.DAY_OF_YEAR, off);
            java.util.List<Schedule.Lesson> l = Schedule.forDate(c, d);
            boolean over = off == 0 && !l.isEmpty() && l.get(l.size() - 1).end <= minNow;
            if (!l.isEmpty() && !over) { day = d; ls = l; break; }
        }
        String title;
        if (day == null) title = "Расписание пусто";
        else {
            String dn = Schedule.DAY_FULL[Schedule.dowOf(day)];
            title = (off == 0 ? "Сегодня" : off == 1 ? "Завтра" : dn) + " · " + Schedule.dateLabel(day);
        }
        rv.setTextViewText(R.id.title, title);
        rv.setTextViewTextSize(R.id.title, SP, 14 * k);
        rv.setTextViewText(R.id.cap, st.empty ? "" : st.cap);
        rv.setTextViewTextSize(R.id.timer, SP, 16 * k);
        timer(rv, now, st);
        int[] rows = {R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5, R.id.r6, R.id.r7};
        for (int i = 0; i < rows.length; i++) {
            if (i >= ls.size()) { rv.setViewVisibility(rows[i], View.GONE); continue; }
            Schedule.Lesson l = ls.get(i);
            boolean cur = off == 0 && minNow >= l.start && minNow < l.end;
            boolean past = off == 0 && minNow >= l.end;
            StringBuilder sb = new StringBuilder();
            sb.append(Schedule.hm(l.start)).append("  ").append(l.name);
            if (!l.room.isEmpty()) sb.append(" · ").append(l.room);
            String hw = Homework.join(Homework.forLesson(c, day, l.name));
            if (!hw.isEmpty()) sb.append("  📝 ").append(hw);
            rv.setTextViewText(rows[i], sb.toString());
            rv.setTextViewTextSize(rows[i], SP, 12 * k);
            rv.setTextColor(rows[i], cur ? t.hot : past ? t.past : t.main);
            rv.setViewVisibility(rows[i], View.VISIBLE);
        }
        rv.setOnClickPendingIntent(R.id.root, openApp(c));
        return rv;
    }

    static RemoteViews build(Context c, int id, long now, Schedule.State st) {
        WStyle ws = WStyle.get(c);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (st.lunch) {
            rv.setImageViewBitmap(R.id.bg, WStyle.gradient(0xFFFF2D00, 0xFFFFB300));   // ОБЕД = огонь
            rv.setInt(R.id.bg, "setImageAlpha", 255);
        } else {
            rv.setImageViewBitmap(R.id.bg, ws.bitmap(c, id, 480, 150));
            rv.setInt(R.id.bg, "setImageAlpha", ws.bgAlpha());
        }
        WStyle.Tx t = st.lunch ? WStyle.Tx.DARK : ws.tx;
        boolean lightBar = !st.lunch && ws.light;
        rv.setTextColor(R.id.day, t.main);
        rv.setTextColor(R.id.date, t.date);
        rv.setTextColor(R.id.label, st.lunch ? t.cap : t.hot);
        rv.setTextColor(R.id.main, t.main);
        rv.setTextColor(R.id.sub, t.sub);
        rv.setTextColor(R.id.hw, t.main);
        rv.setTextColor(R.id.timer, t.main);
        rv.setTextColor(R.id.cap, t.cap);
        rv.setInt(R.id.div, "setBackgroundColor", t.div);
        float k = ws.scale / 100f;
        rv.setTextViewTextSize(R.id.day, android.util.TypedValue.COMPLEX_UNIT_SP, 20 * k);
        rv.setTextViewTextSize(R.id.date, android.util.TypedValue.COMPLEX_UNIT_SP, 10 * k);
        rv.setTextViewTextSize(R.id.label, android.util.TypedValue.COMPLEX_UNIT_SP, 9 * k);
        rv.setTextViewTextSize(R.id.main, android.util.TypedValue.COMPLEX_UNIT_SP, (st.lunch ? 24 : 15) * k);
        rv.setTextViewTextSize(R.id.sub, android.util.TypedValue.COMPLEX_UNIT_SP, 11 * k);
        rv.setTextViewTextSize(R.id.timer, android.util.TypedValue.COMPLEX_UNIT_SP, 20 * k);
        rv.setTextViewTextSize(R.id.cap, android.util.TypedValue.COMPLEX_UNIT_SP, 9 * k);

        Calendar cal = st.cal;
        rv.setTextViewText(R.id.day, Schedule.DAY_SHORT[Schedule.dowOf(cal)]);
        rv.setTextViewText(R.id.date, Schedule.dateLabel(cal));
        rv.setTextViewText(R.id.label, st.label);
        rv.setTextViewText(R.id.main, st.main);
        rv.setTextViewText(R.id.sub, st.sub);
        rv.setTextViewText(R.id.cap, st.cap);

        String hw = "";
        if (st.focusDate != null && !st.focusName.isEmpty())
            hw = Homework.join(Homework.forLesson(c, st.focusDate, st.focusName));
        rv.setTextViewTextSize(R.id.hw, android.util.TypedValue.COMPLEX_UNIT_SP, 10 * k);
        rv.setViewVisibility(R.id.hw, hw.isEmpty() ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.sub, hw.isEmpty() ? View.VISIBLE : View.GONE);   // на 1 ряд ДЗ и «далее» вместе не помещаются
        if (!hw.isEmpty()) rv.setTextViewText(R.id.hw, "📝 " + hw);

        // полоска: RemoteViews не умеет красить ProgressBar до API 31, поэтому два готовых варианта (белый/тёмный)
        boolean showBar = st.progress >= 0 && hw.isEmpty();
        int pr = Math.max(0, Math.min(100, st.progress));
        rv.setViewVisibility(R.id.bar, showBar && !lightBar ? View.VISIBLE : View.INVISIBLE);
        rv.setViewVisibility(R.id.barDk, showBar && lightBar ? View.VISIBLE : View.INVISIBLE);
        rv.setProgressBar(R.id.bar, 100, pr, false);
        rv.setProgressBar(R.id.barDk, 100, pr, false);

        boolean hideTimer = st.empty || st.noTimer;
        // тема Nothing: «до конца урока» точечными цифрами (минуты, обновляется раз в минуту)
        boolean dot = ws.theme == 1 && !st.lunch && !hideTimer;
        rv.setViewVisibility(R.id.timer, hideTimer || dot ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.timerDot, dot ? View.VISIBLE : View.GONE);
        if (dot) {
            long mins = Math.max(0, (st.target - now + 59999) / 60000);
            String ts = mins >= 60 ? (mins / 60) + ":" + (mins % 60 < 10 ? "0" : "") + (mins % 60) : String.valueOf(mins);
            float dpx = c.getResources().getDisplayMetrics().density * 3f * k;
            rv.setImageViewBitmap(R.id.timerDot, DotText.render(ts, dpx, mins <= 1 ? 0xFFD71921 : t.main));
        }
        long base = SystemClock.elapsedRealtime() + (st.target - now);
        rv.setChronometerCountDown(R.id.timer, true);
        rv.setChronometer(R.id.timer, base, null, !hideTimer && !dot);

        Intent open = new Intent(c, MainActivity.class);
        rv.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }
}
