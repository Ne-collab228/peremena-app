package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;

/** Личные настройки интерфейса приложения: размер текста, стартовая вкладка и день. Хранятся в prefs «ui». */
class AppStyle {
    static final int SCALE_MIN = 85, SCALE_MAX = 130;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE); }

    static int scale(Context c) { return Math.max(SCALE_MIN, Math.min(SCALE_MAX, sp(c).getInt("tscale", 100))); }
    static int startTab(Context c) { return Math.max(0, Math.min(1, sp(c).getInt("start_tab", 0))); }
    /** 0 — сегодня, 1..6 — пн..сб. */
    static int startDay(Context c) { return Math.max(0, Math.min(6, sp(c).getInt("start_day", 0))); }

    static void putScale(Context c, int v) { sp(c).edit().putInt("tscale", v).apply(); }
    static void putStartTab(Context c, int v) { sp(c).edit().putInt("start_tab", v).apply(); }
    static void putStartDay(Context c, int v) { sp(c).edit().putInt("start_day", v).apply(); }

    /** Сброс оформления: стиль «Стекло», тема как в системе, масштаб 100%, старт — расписание/сегодня. Виджеты не трогает. */
    static void reset(Context c) {
        sp(c).edit().putInt("mode", 0).putInt("style", 10).putInt("tscale", 100)
                .putInt("start_tab", 0).putInt("start_day", 0).apply();
    }
}
