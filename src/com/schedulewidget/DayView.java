package com.schedulewidget;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Экран дня: заголовок, таймлайн уроков, ДЗ, пустые состояния. Рисует в MainActivity.list. */
class DayView {
    static final int WARN = 0xFFE07B00, BAD = 0xFFD64545;
    static final String[] MONTH_GEN = {"января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа",
            "сентября", "октября", "ноября", "декабря"};
    static final int NODE_Y = 22;   // dp: центр узла от верха строки

    // ---------- плановая перерисовка на границе занятия ----------
    static Runnable pending;
    static MainActivity pendingA;

    /** Снять запланированную перерисовку (вызывать из onPause). */
    static void cancel(MainActivity a) {
        if (pending != null) {
            if (pendingA != null) pendingA.handler.removeCallbacks(pending);
            a.handler.removeCallbacks(pending);
        }
        pending = null;
        pendingA = null;
        stopPulses();
    }

    // ---------- пульс узла текущего урока ----------
    static final List<ObjectAnimator> PULSES = new ArrayList<>();
    static String animKey;   // для какого дня уже играли анимацию появления

    static void stopPulses() {
        for (ObjectAnimator o : PULSES) o.cancel();
        PULSES.clear();
    }

    static int lighter(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        r += (255 - r) * 45 / 100; g += (255 - g) * 45 / 100; b += (255 - b) * 45 / 100;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static int alpha(int c, int a) { return (a << 24) | (c & 0xFFFFFF); }

    /** Светящаяся точка: радиальный градиент от светлого центра к краю. */
    static GradientDrawable dot(Context c, int color, int sizePx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(sizePx / 2f);
        g.setColors(new int[]{lighter(color), color});
        return g;
    }

    /** Мягкое свечение вокруг точки. */
    static GradientDrawable halo(int color, int sizePx, int a) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(sizePx / 2f);
        g.setColors(new int[]{alpha(color, a), alpha(color, 0)});
        return g;
    }

    /** Карточки списка по очереди выезжают: масштаб 0.94→1 + alpha, пружина, шаг 40 мс. */
    static void appear(final LinearLayout list, final List<View> skip) {
        list.post(() -> {
            int n = list.getChildCount();
            for (int i = 0; i < n; i++) {
                View v = list.getChildAt(i);
                if (skip.contains(v)) continue;   // баннер обеда имеет свой пульс scale
                v.animate().cancel();
                v.setTranslationY(0f);
                v.setAlpha(0f);
                v.setScaleX(0.94f);
                v.setScaleY(0.94f);
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(Math.min(i, 14) * 40L)
                        .setDuration(450).setInterpolator(Glass.spring()).start();
            }
        });
    }

    /** Раскрытые блоки ДЗ (дата#номер урока): перерисовка их не сворачивает. */
    static final Set<String> OPEN = new HashSet<>();

    // ---------- отметка «ДЗ готово» ----------
    static String key(Homework.Item it) { return it.id + "|" + it.subject + "|" + it.text + "|" + it.ready; }

    static boolean isDone(Context c, Homework.Item it) {
        return c.getSharedPreferences("hwdone", Context.MODE_PRIVATE).getBoolean(key(it), false);
    }

    static void setDone(Context c, Homework.Item it, boolean v) {
        android.content.SharedPreferences.Editor e = c.getSharedPreferences("hwdone", Context.MODE_PRIVATE).edit();
        if (v) e.putBoolean(key(it), true); else e.remove(key(it));
        e.apply();
    }

    /** Чистит отметки, у которых дата (последний сегмент ключа, yyyy-MM-dd) старше ~14 дней. */
    static void pruneDone(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("hwdone", Context.MODE_PRIVATE);
        Calendar old = Calendar.getInstance();
        old.add(Calendar.DAY_OF_YEAR, -14);
        String lim = Homework.dateStr(old);
        android.content.SharedPreferences.Editor e = null;
        for (String k : sp.getAll().keySet()) {
            int i = k.lastIndexOf('|');
            String d = i >= 0 ? k.substring(i + 1) : "";
            if (d.length() == 10 && d.charAt(4) == '-' && d.compareTo(lim) < 0) {
                if (e == null) e = sp.edit();
                e.remove(k);
            }
        }
        if (e != null) e.apply();
    }

    static String plural(int n) {
        int a = n % 10, b = n % 100;
        String w = a == 1 && b != 11 ? "урок" : (a >= 2 && a <= 4 && (b < 12 || b > 14)) ? "урока" : "уроков";
        return n + " " + w;
    }

    static String fullDate(Calendar d) { return d.get(Calendar.DAY_OF_MONTH) + " " + MONTH_GEN[d.get(Calendar.MONTH)]; }

    /** Строка модели: type 0 — урок, 1 — перемена, 2 — обед. */
    static class Row {
        int type, num, from, to;
        Row(int type, int num, int from, int to) { this.type = type; this.num = num; this.from = from; this.to = to; }
    }

    // ==================== главный вход ====================
    static void render(final MainActivity a) {
        cancel(a);
        pruneDone(a);
        a.buildChips();
        final Calendar date = Schedule.nextDate(a.sel, a.week);
        final int[][] t = Schedule.timesFor(a, date);
        Calendar nowC = Calendar.getInstance();
        boolean isToday = a.week == 0 && Schedule.dowOf(nowC) == a.sel;
        int minNow = Schedule.minOf(nowC);
        final boolean dev = DevMode.on(a);
        LinearLayout list = a.list;

        String vacName = Schedule.vacationAt(a, date);

        // слоты: действующие уроки и отменённые на эту дату
        final List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String eff = Schedule.effective(a, date, i);
            if (!eff.isEmpty() || (Schedule.hasOverride(a, date, i) && !Schedule.baseName(a, a.sel, i).isEmpty())) slots.add(i);
        }
        Collections.sort(slots, (x, y) -> t[x][0] != t[y][0] ? Integer.compare(t[x][0], t[y][0]) : Integer.compare(x, y));

        if (vacName != null) slots.clear();   // каникулы: таймлайн не строим
        int count = 0, lastEnd = -1, firstStart = -1;
        for (int num : slots) if (!Schedule.effective(a, date, num).isEmpty()) {
            count++;
            if (firstStart < 0) firstStart = t[num][0];
            lastEnd = Math.max(lastEnd, t[num][1]);
        }

        addHeader(a, date, isToday, count, firstStart, lastEnd, dev);
        addDeadlines(a, Schedule.dkey(date));
        if (isToday && vacName == null) addVacCountdown(a);

        if (vacName != null) {
            addEmpty(a, "🏖", vacName, vacUntil(a, date), dev);
        } else if (slots.isEmpty()) {
            boolean weekend = a.sel >= 5;
            addEmpty(a, weekend ? "😴" : "🌿", weekend ? "Выходной" : "Уроков нет",
                    weekend ? "Отдыхаем, школы нет" : "В этот день пока нет уроков", dev);
        }

        // модель таймлайна
        List<Row> rows = new ArrayList<>();
        int prevEnd = -1;
        for (int num : slots) {
            boolean has = !Schedule.effective(a, date, num).isEmpty();
            if (has) {
                if (prevEnd >= 0) {
                    int gap = t[num][0] - prevEnd;
                    if (gap >= Schedule.LUNCH_MIN) rows.add(new Row(2, -1, prevEnd, t[num][0]));
                    else if (gap > 0) rows.add(new Row(1, -1, prevEnd, t[num][0]));
                }
                prevEnd = t[num][1];
            }
            rows.add(new Row(0, num, t[num][0], t[num][1]));
        }

        // следующий урок сегодня
        int nextNum = -1;
        if (isToday) for (int num : slots) {
            if (!Schedule.effective(a, date, num).isEmpty() && t[num][0] > minNow) { nextNum = num; break; }
        }

        // один render() на ближайшую границу (начало/конец урока, перемены, обеда)
        if (isToday && MainActivity.visible) {
            int nb = -1;
            for (Row r : rows) {
                if (r.from > minNow && (nb < 0 || r.from < nb)) nb = r.from;
                if (r.to > minNow && (nb < 0 || r.to < nb)) nb = r.to;
            }
            if (nb >= 0) {
                final MainActivity act = a;
                long delay = ((nb - minNow) * 60L - nowC.get(Calendar.SECOND)) * 1000L + 300L;
                pendingA = a;
                pending = () -> { pending = null; if (MainActivity.visible) act.render(); };
                a.handler.postDelayed(pending, Math.max(500L, delay));
            }
        }

        final List<View> lunchViews = new ArrayList<>();
        final Set<Homework.Item> usedHw = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            boolean hasPrev = i > 0 && rows.get(i - 1).type != 2;
            boolean hasNext = i + 1 < rows.size() && rows.get(i + 1).type != 2;
            if (r.type == 2) {
                int before = list.getChildCount();
                a.addLunchBanner(r.from, r.to, isToday && minNow >= r.from && minNow < r.to);
                for (int k = before; k < list.getChildCount(); k++) lunchViews.add(list.getChildAt(k));
            } else if (r.type == 1) {
                addBreak(a, r, isToday && minNow >= r.from && minNow < r.to, hasPrev, hasNext);
            } else {
                addLesson(a, date, t, r.num, isToday, minNow, r.num == nextNum, hasPrev, hasNext, dev, usedHw);
            }
        }

        // остальное ДЗ на дату
        List<Homework.Item> rest = new ArrayList<>();
        for (Homework.Item it : Homework.forDate(a, date)) if (!usedHw.contains(it)) rest.add(it);
        if (!rest.isEmpty()) {
            LinearLayout hc = new LinearLayout(a);
            hc.setOrientation(LinearLayout.VERTICAL);
            hc.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            Glass.apply(hc, 22);
            hc.addView(Ui.text(a, "📝 Остальное ДЗ на " + fullDate(date), 13, Ui.MUTED, true));
            LinearLayout items = new LinearLayout(a);
            items.setOrientation(LinearLayout.VERTICAL);
            hc.addView(items, Ui.margins(a, Ui.lp(-1, -2), 0, 6, 0, 0));
            addHwItems(a, items, rest, true, null);
            list.addView(hc, Ui.margins(a, Ui.lp(-1, -2), 0, 4, 0, 8));
        }

        TextView addDl = Ui.pill(a, "📌 Контрольная или дедлайн", 0, Ui.ACCENT_TEXT);
        Glass.apply(addDl, 18, Ui.ACCENT, 0.3f);
        final int dlKey = Schedule.dkey(date);
        addDl.setOnClickListener(v -> deadlineDialog(a, dlKey));
        list.addView(addDl, Ui.margins(a, Ui.lp(-1, -2), 0, 6, 0, 0));

        if (dev) {
            TextView add = Ui.pill(a, "＋ Добавить урок", Ui.ACCENT, 0xFFFFFFFF);
            add.setOnClickListener(v -> a.editLesson(a.sel, -1));
            list.addView(add, Ui.margins(a, Ui.lp(-1, -2), 0, 6, 0, 0));
        }

        String ak = a.week + "" + a.sel + "|" + Homework.dateStr(date);
        if (!ak.equals(animKey)) { animKey = ak; appear(list, lunchViews); }
    }

    // ==================== контрольные, дедлайны, отсчёт до каникул ====================
    /** Карточка «📌 …» с пометками на эту дату; долгое нажатие на строку удаляет. */
    static void addDeadlines(final MainActivity a, int dateKey) {
        List<Deadline.Item> l = Deadline.forDate(a, dateKey);
        if (l.isEmpty()) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        Glass.apply(box, 18, WARN, 0.25f);
        for (final Deadline.Item it : l) {
            TextView tv = Ui.text(a, "📌 " + it.text, 14, Ui.TEXT, true);
            tv.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 3));
            tv.setOnLongClickListener(v -> {
                new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("Удалить пометку?").setMessage(it.text)
                        .setPositiveButton("Удалить", (d, w) -> { Deadline.remove(a, it.id); a.render(); })
                        .setNegativeButton("Отмена", null).show();
                return true;
            });
            box.addView(tv);
        }
        a.list.addView(box, Ui.margins(a, Ui.lp(-1, -2), 0, 0, 0, 10));
    }

    static void deadlineDialog(final MainActivity a, final int dateKey) {
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setHint("Например: контрольная по физике");
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("На " + fullDate(Deadline.cal(dateKey)))
                .setMessage("Напомню вечером накануне (18:00) и утром в день (7:30). Пометка только на этом телефоне. Удалить: долгое нажатие на пометку.")
                .setView(et)
                .setPositiveButton("Добавить", (d, w) -> {
                    String t = et.getText().toString().trim();
                    if (t.isEmpty()) return;
                    Deadline.add(a, dateKey, t);
                    a.render();
                })
                .setNegativeButton("Отмена", null).show();
    }

    /** «🏖 До каникул: 12 дней» — строка под заголовком сегодняшнего дня. */
    static void addVacCountdown(MainActivity a) {
        String[] nm = new String[1];
        int n = Deadline.daysToVacation(a, nm);
        if (n < 0) return;
        String s = n == 0 ? "🏖 " + nm[0] + " начинаются сегодня после уроков" : "🏖 До каникул: " + Deadline.days(n);
        TextView tv = Ui.text(a, s, 13, Ui.ACCENT_TEXT, true);
        a.list.addView(tv, Ui.margins(a, Ui.lp(-2, -2), 6, 0, 0, 10));
    }

    // ==================== заголовок дня ====================
    static void addHeader(final MainActivity a, Calendar date, boolean isToday, int count, int start, int end, boolean dev) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout tr = new LinearLayout(a);
        tr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(a, Schedule.DAY_FULL[a.sel], 28, Ui.TEXT, true);
        tr.addView(title);
        if (isToday) {
            TextView td = Ui.text(a, "сегодня", 11, 0xFFFFFFFF, true);
            td.setPadding(Ui.dp(a, 9), Ui.dp(a, 3), Ui.dp(a, 9), Ui.dp(a, 3));
            Glass.apply(td, 12, Ui.ACCENT, 1f);
            tr.addView(td, Ui.margins(a, Ui.lp(-2, -2), 10, 0, 0, 0));
        }
        col.addView(tr);

        String sub = fullDate(date) + " · " + (count == 0 ? "уроков нет"
                : plural(count) + " · до " + Schedule.hm(end));
        TextView st = Ui.text(a, sub, 15, Ui.MUTED, false);
        col.addView(st, Ui.margins(a, Ui.lp(-2, -2), 0, 2, 0, 0));
        if (Schedule.hasTimesOverride(a, date))
            col.addView(Ui.text(a, "🔔 звонки изменены на эту дату", 11, WARN, true), Ui.margins(a, Ui.lp(-2, -2), 0, 2, 0, 0));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        if (dev) {
            TextView special = Ui.pill(a, "Особый день…", 0, Ui.ACCENT_TEXT);
            Glass.apply(special, 18, Ui.ACCENT, 0.4f);
            special.setOnClickListener(v -> a.specialDay());
            row.addView(special);
        }
        a.list.addView(row, Ui.margins(a, Ui.lp(-1, -2), 4, 6, 0, 14));
    }

    // ==================== пустое состояние ====================
    static void addEmpty(MainActivity a, String emoji, String title, String sub, boolean dev) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setPadding(Ui.dp(a, 20), Ui.dp(a, 32), Ui.dp(a, 20), Ui.dp(a, 32));
        Glass.apply(b, 24, 0, 0.6f);
        TextView em = Ui.text(a, emoji, 56, Ui.TEXT, false);
        em.setGravity(Gravity.CENTER);
        TextView tt = Ui.text(a, title, 20, Ui.TEXT, true);
        tt.setGravity(Gravity.CENTER);
        TextView ss = Ui.text(a, sub, 14, Ui.MUTED, false);
        ss.setGravity(Gravity.CENTER);
        b.addView(em);
        b.addView(tt, Ui.margins(a, Ui.lp(-2, -2), 0, 10, 0, 0));
        b.addView(ss, Ui.margins(a, Ui.lp(-2, -2), 0, 4, 0, 0));
        if (dev) {
            TextView hint = Ui.text(a, "Урок можно добавить кнопкой ниже", 12, Ui.MUTED, false);
            hint.setGravity(Gravity.CENTER);
            b.addView(hint, Ui.margins(a, Ui.lp(-2, -2), 0, 10, 0, 0));
        }
        a.list.addView(b, Ui.margins(a, Ui.lp(-1, -2), 0, 8, 0, 12));
    }

    static String vacUntil(Context c, Calendar d) {
        int k = Schedule.dkey(d);
        for (Schedule.Vac v : Schedule.vacations(c)) {
            if (k >= v.start && k <= v.end) {
                int e = v.end;
                int m = (e / 100) % 100;
                if (m < 1 || m > 12) return "Уроков нет";
                return "до " + (e % 100) + " " + MONTH_GEN[m - 1] + " включительно";
            }
        }
        return "Уроков нет";
    }

    // ==================== таймлайн ====================
    /** Колонка с вертикальной линией и узлом. state: 0 впереди, 1 идёт, 2 прошёл, 3 отменён, 4 без узла (перемена). */
    static FrameLayout timeline(Context c, int state, boolean lineTop, boolean lineBottom) {
        FrameLayout f = new FrameLayout(c);
        f.setClipChildren(false);
        int ny = Ui.dp(c, NODE_Y);
        int top = (lineTop || state == 4) ? 0 : ny;
        int h = (lineBottom || state == 4) ? -1 : ny - top;
        if (h != 0 && !(state != 4 && !lineTop && !lineBottom)) {
            View line = new View(c);
            GradientDrawable lg = new GradientDrawable();
            lg.setColor(alpha(Ui.HINT, 0x99));
            lg.setCornerRadius(Ui.dp(c, 1));
            line.setBackground(lg);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(c, 2), h);
            lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
            lp.topMargin = top;
            f.addView(line, lp);
        }
        if (state != 4) {
            int sz = Ui.dp(c, state == 1 ? 16 : 11);
            int col = state == 2 ? Ui.HINT : state == 3 ? BAD : Ui.ACCENT;
            int hz = Ui.dp(c, state == 1 ? 30 : 22);
            if (state == 0 || state == 1) {
                final View hv = new View(c);
                hv.setBackground(halo(col, hz, state == 1 ? 0xB0 : 0x60));
                FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(hz, hz);
                hp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
                hp.topMargin = ny - hz / 2;
                f.addView(hv, hp);
                if (state == 1) {
                    final ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(hv,
                            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.35f, 1f),
                            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.35f, 1f),
                            PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.4f, 1f));
                    pulse.setDuration(1300);
                    pulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                    // одна вспышка раз в ~4 с, только пока окно активно
                    final Runnable loop = new Runnable() {
                        @Override public void run() {
                            if (!hv.isAttachedToWindow() || !MainActivity.visible) return;
                            if (hv.hasWindowFocus() && !pulse.isStarted()) pulse.start();
                            hv.postDelayed(this, 4000);
                        }
                    };
                    hv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override public void onViewAttachedToWindow(View v) {
                            if (MainActivity.visible) { PULSES.add(pulse); v.postDelayed(loop, 1500); }
                        }
                        @Override public void onViewDetachedFromWindow(View v) {
                            v.removeCallbacks(loop); pulse.cancel(); PULSES.remove(pulse);
                        }
                    });
                }
            }
            View node = new View(c);
            GradientDrawable g = dot(c, col, sz);
            if (state == 3) g.setAlpha(150);
            node.setBackground(g);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sz, sz);
            lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
            lp.topMargin = ny - sz / 2;
            f.addView(node, lp);
        }
        return f;
    }

    static void addBreak(MainActivity a, Row r, boolean now, boolean hasPrev, boolean hasNext) {
        LinearLayout row = new LinearLayout(a);
        row.setClipChildren(false);
        row.addView(new View(a), new LinearLayout.LayoutParams(Ui.dp(a, 52), 1));
        row.addView(timeline(a, 4, hasPrev, hasNext), new LinearLayout.LayoutParams(Ui.dp(a, 24), -1));
        String s = "перемена " + (r.to - r.from) + " мин";
        TextView tv;
        if (now) {
            tv = Ui.text(a, "перемена · ещё " + (r.to - Schedule.minOf(Calendar.getInstance())) + " мин", 12, Ui.ACCENT_TEXT, true);
        } else tv = Ui.text(a, s, 11, Ui.MUTED, false);
        tv.setPadding(Ui.dp(a, 14), Ui.dp(a, 5), Ui.dp(a, 14), Ui.dp(a, 5));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        if (now) Glass.apply(tv, 14, Ui.ACCENT, 0.5f); else Glass.apply(tv, 14, 0, 0.25f);
        row.addView(tv, Ui.margins(a, new LinearLayout.LayoutParams(0, -2, 1), 0, 4, 0, 4));
        a.list.addView(row, Ui.lp(-1, -2));
    }

    static void addLesson(final MainActivity a, Calendar date, int[][] t, final int num, boolean isToday, int minNow,
                          boolean isNext, boolean hasPrev, boolean hasNext, boolean dev, Set<Homework.Item> usedHw) {
        String base = Schedule.baseName(a, a.sel, num);
        String eff = Schedule.effective(a, date, num);
        boolean ov = Schedule.hasOverride(a, date, num);
        boolean has = !eff.isEmpty();
        int st = t[num][0], en = t[num][1];
        boolean running = isToday && has && minNow >= st && minNow < en;
        boolean past = isToday && has && minNow >= en;

        // текущий урок — почти сплошной акцент (tint 0.8): текст белый
        final boolean onAcc = running;
        final int cM = onAcc ? 0xDDFFFFFF : Ui.MUTED, cA = onAcc ? 0xFFFFFFFF : Ui.ACCENT_TEXT;
        String nm, tag = null;
        int tagColor = Ui.MUTED, nameColor = onAcc ? 0xFFFFFFFF : Ui.TEXT;
        boolean strike = false;
        if (ov && !has) {
            nm = base; strike = true;
            tag = "Отменён " + Schedule.dateLabel(date); tagColor = BAD; nameColor = Ui.MUTED;
        } else if (ov) {
            nm = eff;
            tag = "Замена на " + Schedule.dateLabel(date) + (base.isEmpty() ? "" : " · вместо: " + base);
            tagColor = onAcc ? 0xFFFFFFFF : WARN;
        } else nm = eff;

        LinearLayout row = new LinearLayout(a);
        row.setClipChildren(false);

        // время
        LinearLayout tc = new LinearLayout(a);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setGravity(Gravity.CENTER_HORIZONTAL);
        tc.setPadding(0, Ui.dp(a, 10), 0, 0);
        TextView ts = Ui.text(a, Schedule.hm(st), 16, running ? Ui.ACCENT_TEXT : has ? Ui.TEXT : Ui.MUTED, true);
        TextView te = Ui.text(a, Schedule.hm(en), 11, Ui.MUTED, false);
        ts.setGravity(Gravity.CENTER);
        te.setGravity(Gravity.CENTER);
        tc.addView(ts);
        tc.addView(te);
        if (past) tc.setAlpha(0.55f);
        row.addView(tc, new LinearLayout.LayoutParams(Ui.dp(a, 52), -2));

        row.addView(timeline(a, !has ? 3 : running ? 1 : past ? 2 : 0, hasPrev, hasNext), new LinearLayout.LayoutParams(Ui.dp(a, 24), -1));

        // карточка
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        if (running) Glass.apply(card, 22, Ui.ACCENT, 0.8f); else Glass.apply(card, 20);
        if (past) card.setAlpha(0.6f);

        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tn = Ui.text(a, nm, 17, nameColor, true);
        if (strike) tn.setPaintFlags(tn.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        top.addView(tn, new LinearLayout.LayoutParams(0, -2, 1));
        if (dev) top.addView(Ui.text(a, "✎", 18, cM, false));
        card.addView(top);

        // мета: кабинет, длительность, статус
        LinearLayout meta = new LinearLayout(a);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        String rm = has ? Schedule.room(a, eff) : "";
        if (!rm.isEmpty()) {
            TextView rp = Ui.text(a, "каб. " + rm, 11, running && !onAcc ? 0xFFFFFFFF : cA, true);
            rp.setPadding(Ui.dp(a, 9), Ui.dp(a, 2), Ui.dp(a, 9), Ui.dp(a, 2));
            rp.setBackground(Ui.round(a, onAcc ? 0x33FFFFFF : running ? Ui.ACCENT : Ui.CARD_RUN, 10));
            meta.addView(rp, Ui.margins(a, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        meta.addView(Ui.text(a, (en - st) + " мин", 12, cM, false));
        if (isNext) {
            TextView nx = Ui.text(a, "дальше", 11, Ui.ACCENT_TEXT, true);
            nx.setPadding(Ui.dp(a, 9), Ui.dp(a, 2), Ui.dp(a, 9), Ui.dp(a, 2));
            nx.setBackground(Ui.round(a, Ui.CARD_RUN, 10));
            meta.addView(nx, Ui.margins(a, Ui.lp(-2, -2), 8, 0, 0, 0));
        }
        card.addView(meta, Ui.margins(a, Ui.lp(-1, -2), 0, 4, 0, 0));
        if (tag != null) card.addView(Ui.text(a, tag, 12, tagColor, true), Ui.margins(a, Ui.lp(-2, -2), 0, 3, 0, 0));

        if (running) addLive(a, card, st, en, onAcc);

        if (has) {
            List<Homework.Item> hws = Homework.forLesson(a, date, eff);
            if (!hws.isEmpty()) {
                usedHw.addAll(hws);
                addHwBlock(a, card, hws, running, Homework.dateStr(date) + "#" + num);
            }
            final String ds = Homework.dateStr(date), subj = eff;
            if (dev) {
                TextView addHw = Ui.text(a, hws.isEmpty() ? "＋ Добавить ДЗ" : "＋ ещё ДЗ", 12, onAcc ? 0xFFFFFFFF : Ui.ACCENT_TEXT, true);
                addHw.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 4));
                addHw.setOnClickListener(v -> addHomeworkDialog(a, subj, ds));
                card.addView(addHw, Ui.margins(a, Ui.lp(-2, -2), 0, hws.isEmpty() ? 6 : 0, 0, 0));
            }
        }

        if (has) addExtras(a, card, date, eff, onAcc, dev);

        if (dev) card.setOnClickListener(v -> a.editLesson(a.sel, num));
        // нижний отступ — у карточки внутри строки, чтобы колонка с линией таймлайна его покрывала
        row.addView(card, Ui.margins(a, new LinearLayout.LayoutParams(0, -2, 1), 0, 0, 0, 8));
        a.list.addView(row, Ui.lp(-1, -2));
    }

    // ==================== доп. материал и контрольные по предмету ====================
    static void addExtras(final MainActivity a, LinearLayout card, Calendar date, final String subj, boolean onAcc, final boolean dev) {
        final int fg = onAcc ? 0xFFFFFFFF : Ui.ACCENT_TEXT;
        final boolean author = dev && Sync.isAuthor(a);
        for (final Extras.Item t : Extras.tests(a, subj, Schedule.dkey(date))) {
            if (!t.practice) {   // настоящая контрольная: плашка с датой
                TextView tv = Ui.text(a, "⚠️ Контрольная " + fullDate(Deadline.cal(t.date)) + (t.title.isEmpty() ? "" : ": " + t.title), 13, onAcc ? 0xFFFFFFFF : WARN, true);
                tv.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 2));
                if (author) tv.setOnLongClickListener(v -> deleteTestDialog(a, t));
                card.addView(tv);
            }
            int[] pg = QuizActivity.progress(a, t);
            java.util.List<Integer> vars = Extras.variants(t);
            if (pg[1] > 0) {
                String label;
                if (!vars.isEmpty()) {
                    int dn = 0;
                    for (int vv : vars) if (QuizActivity.doneV(a, t, vv)) dn++;
                    label = "🎯 " + (t.practice ? "Проверка знаний" : "Тест") + (t.title.isEmpty() ? "" : ": " + t.title) + " · вариантов " + vars.size() + (dn > 0 ? ", пройдено " + dn : "");
                } else if (t.practice) label = pg[0] == pg[1] ? "✅ Проверка знаний пройдена: " + pg[2] + " из " + pg[1]
                        : pg[0] > 0 ? "▶ Продолжить проверку знаний (" + pg[0] + "/" + pg[1] + ")"
                        : "🎯 Проверка знаний" + (t.title.isEmpty() ? "" : ": " + t.title) + " · " + pg[1] + " вопр.";
                else label = pg[0] == pg[1] ? "✅ Тест пройден: " + pg[2] + " из " + pg[1]
                        : pg[0] > 0 ? "▶ Продолжить тест (" + pg[0] + "/" + pg[1] + ")" : "🎯 Подготовиться: тест, вопросов " + pg[1];
                TextView qb = Ui.text(a, label, 13, fg, true);
                qb.setPadding(0, Ui.dp(a, t.practice ? 8 : 4), Ui.dp(a, 12), Ui.dp(a, 4));
                qb.setOnClickListener(v -> a.startActivity(new android.content.Intent(a, QuizActivity.class).putExtra("id", t.id)));
                if (author && t.practice) qb.setOnLongClickListener(v -> deleteTestDialog(a, t));
                card.addView(qb);
            }
        }
        int n = Extras.materials(a, subj, Schedule.dkey(date)).size();
        if (n > 0) {
            TextView b = Ui.text(a, "📚 Доп. материал (" + n + ")", 13, fg, true);
            b.setPadding(0, Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 4));
            b.setOnClickListener(v -> a.startActivity(new android.content.Intent(a, ExtrasActivity.class).putExtra("subject", subj).putExtra("date", Schedule.dkey(date))));
            card.addView(b);
        }
        if (author) {
            LinearLayout r = new LinearLayout(a);
            TextView m = Ui.text(a, "＋ Материал", 12, fg, true), k = Ui.text(a, "＋ Контрольная", 12, fg, true);
            m.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 4));
            k.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 4));
            m.setOnClickListener(v -> materialDialog(a, subj));
            k.setOnClickListener(v -> testDialog(a, subj, Schedule.dkey(date)));
            r.addView(m);
            r.addView(k);
            card.addView(r);
        }
    }

    static boolean deleteTestDialog(final MainActivity a, final Extras.Item t) {
        new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle(t.practice ? "Удалить проверку знаний?" : "Удалить контрольную?").setMessage(t.title)
                .setPositiveButton("Удалить", (d, w) -> { Extras.remove(a, t.id); publishExtras(a); a.render(); })
                .setNegativeButton("Отмена", null).show();
        return true;
    }

    static void publishExtras(final MainActivity a) {
        a.runNet("Публикую…", () -> Sync.publishExtras(a.getApplicationContext()));
    }

    /** Черновик материала с файлом: если загрузка не удалась, при повторном открытии диалога ничего не набирать заново. */
    private static String[] draft;      // {предмет, название, текст, имя файла}
    private static byte[] draftData;

    static void materialDialog(final MainActivity a, final String subject) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        final android.widget.EditText title = new android.widget.EditText(a), text = new android.widget.EditText(a);
        title.setHint("Название, например: Краткий пересказ главы 5");
        title.setSingleLine(true);
        title.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setHint("Вставьте текст (до " + Extras.MAX_TEXT + " символов) или прикрепите файл");
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Extras.MAX_TEXT)});
        text.setMinLines(6);
        text.setGravity(Gravity.TOP);
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.addView(title);
        box.addView(text);
        // файл: Word (docx, с таблицами), текст или картинка — читается в читалке приложения
        final String[] fname = {null};
        final byte[][] fdata = {null};
        final TextView fileBtn = Ui.text(a, "📎 Прикрепить файл (docx, txt, картинка)", 14, Ui.ACCENT_TEXT, true);
        fileBtn.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 6));
        fileBtn.setOnClickListener(v -> a.pickFile(uri -> new Thread(() -> {
            String name = "file";
            try (android.database.Cursor cur = a.getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cur != null && cur.moveToFirst() && cur.getString(0) != null) name = cur.getString(0);
            } catch (Exception ignored) { }
            final String nm = name;
            String bad = null;
            byte[] data = null;
            if (!Files.supported(nm)) bad = Files.ext(nm).equals("doc") ? "Старый формат .doc не поддерживается: сохраните файл как .docx" : "Формат не поддерживается. Подходят docx, txt и картинки";
            else try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) {
                    bo.write(buf, 0, n);
                    if (bo.size() > Files.MAX_BYTES) { bad = "Файл больше " + (Files.MAX_BYTES / 1048576) + " МБ"; break; }
                }
                if (bad == null) data = bo.toByteArray();
            } catch (Exception e) { bad = "Не удалось прочитать файл"; }
            final String err = bad;
            final byte[] dd = data;
            a.runOnUiThread(() -> {
                if (err != null) { android.widget.Toast.makeText(a, err, android.widget.Toast.LENGTH_LONG).show(); return; }
                fname[0] = nm;
                fdata[0] = dd;
                fileBtn.setText("📎 " + nm + " · " + ExtrasActivity.size(dd.length) + " (нажмите, чтобы заменить)");
                if (title.getText().toString().trim().isEmpty()) title.setText(nm.replaceAll("\\.[^.]*$", ""));
            });
        }).start()));
        box.addView(fileBtn);
        if (draft != null && draft[0].equals(subject) && draftData != null) {   // вернулись после неудачной загрузки
            title.setText(draft[1]);
            text.setText(draft[2]);
            fname[0] = draft[3];
            fdata[0] = draftData;
            fileBtn.setText("📎 " + draft[3] + " · " + ExtrasActivity.size(draftData.length) + " (нажмите, чтобы заменить)");
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("Доп. материал: " + subject)
                .setMessage("Увидят все. Исчезнет через " + Extras.EXP_DAYS + " дней в " + Extras.EXP_HOUR + ":00.")
                .setView(sv)
                .setPositiveButton("Опубликовать", (d, w) -> {
                    String x = text.getText().toString().trim();
                    if (fdata[0] != null) {
                        final String name = fname[0], ttl = title.getText().toString().trim().isEmpty() ? name : title.getText().toString();
                        final byte[] data = fdata[0];
                        draft = new String[]{subject, title.getText().toString(), x, name};
                        draftData = data;
                        a.runNet("Загружаю файл…", () -> {
                            long now = System.currentTimeMillis();
                            String id = "e" + now;
                            Extras.Item tmp = new Extras.Item(id, Extras.KIND_MATERIAL, subject, ttl, "", 0, 0);
                            tmp.file = name;
                            String err = Files.upload(a, tmp, data);
                            if (err != null) return err;
                            try { Files.saveCache(a, tmp, data); } catch (Exception ignored) { }
                            Extras.addFileMaterial(a, id, now, subject, ttl, x, name, data.length);
                            draft = null; draftData = null;   // запись сохранена (дальше при сбое сети она дойдёт позже сама)
                            return Sync.publishExtras(a.getApplicationContext());
                        });
                        return;
                    }
                    if (x.isEmpty()) return;
                    Extras.addMaterial(a, subject, title.getText().toString(), x);
                    a.render();
                    publishExtras(a);
                })
                .setNegativeButton("Отмена", (d, w) -> { draft = null; draftData = null; }).show();
    }

    static void testDialog(final MainActivity a, final String subject, final int lessonKey) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        final android.widget.EditText topic = new android.widget.EditText(a);
        topic.setHint("Тема (можно пусто)");
        topic.setSingleLine(true);
        topic.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final int[] dk = {Math.max(lessonKey, Schedule.dkey(Calendar.getInstance()))};
        final TextView dateBtn = Ui.text(a, "Дата: " + fullDate(Deadline.cal(dk[0])) + " (нажмите, чтобы изменить)", 14, Ui.ACCENT_TEXT, true);
        dateBtn.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 6));
        dateBtn.setOnClickListener(v -> {
            Calendar c = Deadline.cal(dk[0]);
            android.app.DatePickerDialog dp = new android.app.DatePickerDialog(a, Ui.dialogTheme(), (pk, y, m, dd) -> {
                dk[0] = y * 10000 + (m + 1) * 100 + dd;
                dateBtn.setText("Дата: " + fullDate(Deadline.cal(dk[0])) + " (нажмите, чтобы изменить)");
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            dp.getDatePicker().setMinDate(Deadline.cal(Schedule.dkey(Calendar.getInstance())).getTimeInMillis());   // прошлые даты нельзя: запись сразу бы исчезла
            dp.show();
        });
        box.addView(topic);
        box.addView(dateBtn);
        new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("Контрольная: " + subject)
                .setMessage("Увидят все под этим предметом. Исчезнет на следующий день после даты в " + Extras.EXP_HOUR + ":00.")
                .setView(box)
                .setPositiveButton("Опубликовать", (d, w) -> {
                    Extras.addTest(a, subject, topic.getText().toString(), dk[0]);
                    a.render();
                    publishExtras(a);
                })
                .setNegativeButton("Отмена", null).show();
    }

    // ==================== живой прогресс ====================
    static void addLive(final MainActivity a, LinearLayout card, final int st, final int en, boolean onAcc) {
        final LinearLayout bar = new LinearLayout(a);
        bar.setBackground(Ui.round(a, onAcc ? 0x40FFFFFF : alpha(Ui.MUTED, 0x38), 4));
        final View fill = new View(a);
        GradientDrawable fg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, onAcc ? new int[]{0xFFFFFFFF, 0xFFE6ECFF} : new int[]{Ui.ACCENT, lighter(Ui.ACCENT)});
        fg.setCornerRadius(Ui.dp(a, 4));
        fill.setBackground(fg);
        fill.setElevation(Ui.dp(a, 2));
        final View rest = new View(a);
        bar.addView(fill, new LinearLayout.LayoutParams(0, -1, 0f));
        bar.addView(rest, new LinearLayout.LayoutParams(0, -1, 1f));
        card.addView(bar, Ui.margins(a, Ui.lp(-1, Ui.dp(a, 7)), 0, 10, 0, 0));
        final TextView left = Ui.text(a, "", 12, onAcc ? 0xFFFFFFFF : Ui.ACCENT_TEXT, true);
        card.addView(left, Ui.margins(a, Ui.lp(-2, -2), 0, 4, 0, 0));

        final Runnable update = new Runnable() {
            @Override public void run() {
                Calendar c = Calendar.getInstance();
                float now = Schedule.minOf(c) + c.get(Calendar.SECOND) / 60f;
                float p = Math.max(0f, Math.min(1f, (now - st) / (en - st)));
                ((LinearLayout.LayoutParams) fill.getLayoutParams()).weight = p;
                ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = 1f - p;
                bar.requestLayout();
                left.setText("осталось " + (int) Math.ceil(Math.max(0f, en - now)) + " мин · " + Math.round(p * 100) + "%");
            }
        };
        update.run();
        final Runnable loop = new Runnable() {
            @Override public void run() {
                if (!MainActivity.visible || !bar.isAttachedToWindow()) return;
                Calendar c = Calendar.getInstance();
                if (Schedule.minOf(c) >= en) { a.render(); return; }   // урок закончился: перерисовать день
                update.run();
                bar.postDelayed(this, 10000);
            }
        };
        bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.postDelayed(loop, 10000); }
            @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(loop); }
        });
    }

    // ==================== ДЗ ====================
    /** Свёрнутый блок ДЗ под уроком: заголовок + превью, по нажатию раскрывается. */
    static void addHwBlock(final MainActivity a, LinearLayout card, final List<Homework.Item> hws, boolean running, final String openKey) {
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        if (Glass.isSolidStyle()) box.setBackground(Ui.round(a, running ? Ui.CARD : Ui.BG, 12));
        else Glass.apply(box, 14, 0, running ? 0.5f : 0.2f);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        final TextView icon = Ui.text(a, "📝", 14, Ui.TEXT, false);
        final TextView sum = Ui.text(a, "", 13, Ui.ACCENT_TEXT, false);
        sum.setSingleLine(true);
        sum.setEllipsize(android.text.TextUtils.TruncateAt.END);
        final TextView chev = Ui.text(a, "▾", 14, Ui.MUTED, true);
        head.addView(icon);
        head.addView(sum, Ui.margins(a, new LinearLayout.LayoutParams(0, -2, 1), 8, 0, 8, 0));
        head.addView(chev);
        box.addView(head);

        final LinearLayout items = new LinearLayout(a);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setVisibility(View.GONE);
        box.addView(items, Ui.margins(a, Ui.lp(-1, -2), 0, 6, 0, 0));

        final Runnable refresh = () -> {
            int done = 0;
            for (Homework.Item it : hws) if (isDone(a, it)) done++;
            icon.setText(done == hws.size() ? "✅" : "📝");
            sum.setText("ДЗ" + (hws.size() > 1 ? " " + done + "/" + hws.size() : "") + ": " + Homework.join(hws));
            sum.setAlpha(done == hws.size() ? 0.6f : 1f);
            sum.setPaintFlags(done == hws.size() ? sum.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                    : sum.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        };
        addHwItems(a, items, hws, false, refresh);
        refresh.run();

        final HwState hs = new HwState();
        hs.open = OPEN.contains(openKey);
        box.setTag(hs);
        if (hs.open) {
            items.setVisibility(View.VISIBLE);
            sum.setVisibility(View.GONE);
            chev.setRotation(180f);
        }
        box.setOnClickListener(v -> {
            hs.open = !hs.open;
            if (hs.open) OPEN.add(openKey); else OPEN.remove(openKey);
            chev.animate().rotation(hs.open ? 180f : 0f).setDuration(200).start();
            sum.setVisibility(hs.open ? View.GONE : View.VISIBLE);
            expand(items, hs);
        });
        Anim.press(box);
        card.addView(box, Ui.margins(a, Ui.lp(-1, -2), 0, 10, 0, 0));
    }

    /** Автор: сразу выкладывает ДЗ (в том числе вручную добавленные) в общий файл на GitHub. */
    static void publishMine(final MainActivity a) {
        if (!Sync.isAuthor(a)) return;
        if (!Homework.linked(a)) { android.widget.Toast.makeText(a, "Задание сохранено у вас. Чтобы поделиться им, войдите через Госуслуги", android.widget.Toast.LENGTH_LONG).show(); return; }
        a.runNet("Публикую ДЗ…", () -> Sync.publishHomework(a.getApplicationContext()));
    }

    /** Диалог «своё ДЗ»: для случая, когда задания нет в Госуслугах. */
    static void addHomeworkDialog(final MainActivity a, final String subject, final String date) {
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setHint("Что задали");
        et.setMinLines(2);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("ДЗ: " + subject)
                .setMessage((Sync.isAuthor(a) ? "Задание уйдёт всем через общий файл на GitHub (нужен вход через Госуслуги), иначе останется только у вас." : "Задание останется только у вас на телефоне.") + " Удалить: долгое нажатие на задание.")
                .setView(et)
                .setPositiveButton("Добавить", (d, w) -> {
                    String t = et.getText().toString().trim();
                    if (t.isEmpty()) return;
                    Homework.addManual(a, subject, t, date);
                    ScheduleWidget.updateAll(a.getApplicationContext());
                    a.render();
                    publishMine(a);
                })
                .setNegativeButton("Отмена", null).show();
    }

    /** Строки ДЗ с кружком-отметкой «готово». */
    static void addHwItems(final MainActivity a, LinearLayout into, List<Homework.Item> hws, boolean withSubject, final Runnable onChange) {
        for (final Homework.Item it : hws) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
            final TextView chk = Ui.text(a, "", 13, 0xFFFFFFFF, true);
            chk.setGravity(Gravity.CENTER);
            final TextView tx = Ui.text(a, (withSubject ? it.subject + ": " : "") + it.text, 13, Ui.TEXT, false);
            final Runnable paint = () -> {
                boolean d = isDone(a, it);
                chk.setText(d ? "✓" : "");
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                if (d) g.setColor(Ui.ACCENT); else { g.setColor(0x00000000); g.setStroke(Ui.dp(a, 2), Ui.HINT); }
                chk.setBackground(g);
                tx.setAlpha(d ? 0.55f : 1f);
                tx.setPaintFlags(d ? tx.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG : tx.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            };
            paint.run();
            row.addView(chk, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
            row.addView(tx, Ui.margins(a, new LinearLayout.LayoutParams(0, -2, 1), 10, 0, 0, 0));
            row.setOnClickListener(v -> {
                setDone(a, it, !isDone(a, it));
                paint.run();
                if (onChange != null) onChange.run();
            });
            if (Homework.isManual(it)) row.setOnLongClickListener(v -> {
                new android.app.AlertDialog.Builder(a, Ui.dialogTheme()).setTitle("Удалить это ДЗ?").setMessage(it.text)
                        .setPositiveButton("Удалить", (d, w) -> {
                            Homework.removeManual(a, it.id);
                            ScheduleWidget.updateAll(a.getApplicationContext());
                            a.render();
                            publishMine(a);
                        }).setNegativeButton("Отмена", null).show();
                return true;
            });
            into.addView(row, Ui.lp(-1, -2));
        }
    }

    /** Плавное раскрытие/сворачивание по высоте. */
    static class HwState { boolean open; ValueAnimator an; }

    /** Плавное раскрытие/сворачивание: старая анимация отменяется, новая стартует с текущей высоты. */
    static void expand(final View v, final HwState hs) {
        final boolean show = hs.open;
        int cur = v.getVisibility() == View.VISIBLE ? v.getHeight() : 0;
        final float curAlpha = v.getAlpha();
        if (hs.an != null) hs.an.cancel();
        int target = 0;
        if (show) {
            ViewGroup p = (ViewGroup) v.getParent();
            int w = Math.max(1, p.getWidth() - p.getPaddingLeft() - p.getPaddingRight());
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            target = v.getMeasuredHeight();
        }
        v.getLayoutParams().height = cur;
        v.setVisibility(View.VISIBLE);
        final ValueAnimator an = ValueAnimator.ofInt(cur, target);
        hs.an = an;
        an.setDuration(show ? 220 : 180);
        final float a0 = (show && cur == 0) ? 0f : curAlpha, a1 = show ? 1f : 0f;
        v.setAlpha(a0);
        an.addUpdateListener(x -> {
            v.getLayoutParams().height = (Integer) x.getAnimatedValue();
            v.setAlpha(a0 + (a1 - a0) * x.getAnimatedFraction());
            v.requestLayout();
        });
        an.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled) return;
                hs.an = null;
                v.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setAlpha(1f);
                v.setVisibility(show ? View.VISIBLE : View.GONE);
                v.requestLayout();
            }
        });
        an.start();
    }
}
