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
        if (a != null && !a.startsWith("android.appwidget.action.") && Homework.linked(c) && Homework.stale(c, Homework.STALE_MS)) {
            final PendingResult pr = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> {
                try { Homework.sync(app); updateAll(app); } finally { pr.finish(); }
            }).start();
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }
    @Override public void onEnabled(Context c) { updateAll(c); }
    @Override public void onDisabled(Context c) { cancelAlarm(c); }

    static PendingIntent tickIntent(Context c) {
        Intent i = new Intent(c, ScheduleWidget.class).setAction(TICK);
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancelAlarm(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(tickIntent(c));
    }

    static void schedule(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = tickIntent(c);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    /** Перерисовать все виджеты и поставить будильник на ближайшую смену состояния. */
    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, ScheduleWidget.class));
        long now = System.currentTimeMillis();
        Schedule.State st = Schedule.compute(c, now);
        for (int id : ids) m.updateAppWidget(id, build(c, id, now, st));
        Notifier.run(c, st, now);
        if (ids.length == 0 && !Notifier.wanted(c)) { cancelAlarm(c); return; }
        long at = Math.min(st.nextEvent, Notifier.nextNotify(c, now));
        schedule(c, at + 500);
    }

    static RemoteViews build(Context c, int id, long now, Schedule.State st) {
        WStyle ws = WStyle.get(c);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (st.lunch) {
            rv.setImageViewBitmap(R.id.bg, WStyle.gradient(0xFFFF2D00, 0xFFFFB300));   // ОБЕД = огонь
            rv.setInt(R.id.bg, "setImageAlpha", 255);
        } else {
            rv.setImageViewBitmap(R.id.bg, ws.bitmap());
            rv.setInt(R.id.bg, "setImageAlpha", 255 * ws.alpha / 100);
        }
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
        if (!hw.isEmpty()) rv.setTextViewText(R.id.hw, "📝 " + hw);

        if (st.progress >= 0 && hw.isEmpty()) {
            rv.setViewVisibility(R.id.bar, View.VISIBLE);
            rv.setProgressBar(R.id.bar, 100, Math.max(0, Math.min(100, st.progress)), false);
        } else rv.setViewVisibility(R.id.bar, View.INVISIBLE);

        boolean hideTimer = st.empty || st.noTimer;
        rv.setViewVisibility(R.id.timer, hideTimer ? View.GONE : View.VISIBLE);
        long base = SystemClock.elapsedRealtime() + (st.target - now);
        rv.setChronometerCountDown(R.id.timer, true);
        rv.setChronometer(R.id.timer, base, null, !hideTimer);

        Intent open = new Intent(c, MainActivity.class);
        rv.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }
}
