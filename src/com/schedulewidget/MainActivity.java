package com.schedulewidget;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    int tab;                       // 0 — расписание, 1 — настройки
    int sel;                       // выбранный день 0..5 (пн..сб)
    LinearLayout head, chips, list;
    TextView tabSched, tabSet;
    TextView hLabel, hMain, hSub, hTimer, hCap;
    ProgressBar hBar;
    FrameLayout pvBox;
    View pvView;
    String pvSig = "";
    boolean lastLunch;
    ObjectAnimator pulse, headPulse;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Runnable tick = new Runnable() {
        @Override public void run() { updateHeader(); handler.postDelayed(this, 1000); }
    };

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        if (b != null) tab = b.getInt("tab", 0);
        Schedule.prune(this);
        sel = Math.min(5, Schedule.dowOf(Calendar.getInstance()));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // ----- шапка -----
        head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(ThemeBg.header(this));
        head.setPadding(Ui.dp(this, 20), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 20));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "Перемена", 24, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView wid = Ui.pill(this, "＋ Виджет", 0x33FFFFFF, 0xFFFFFFFF);
        wid.setOnClickListener(v -> addWidget());
        top.addView(wid);
        TextView moon = Ui.pill(this, Ui.dark ? "🌙" : "☀", 0x33FFFFFF, 0xFFFFFFFF);
        moon.setOnClickListener(v -> {
            if (Ui.forcedDark(Ui.style(this)) || Ui.forcedLight(Ui.style(this))) {   // у этих стилей тема фиксирована: кнопка возвращает обычный стиль
                Ui.setStyle(this, 0);
                Toast.makeText(this, "Стиль: обычный", Toast.LENGTH_SHORT).show();
                Anim.recreateFade(this);
                return;
            }
            int m = (Ui.mode(this) + 1) % 3;
            Ui.setMode(this, m);
            Toast.makeText(this, "Тема: " + (m == 0 ? "как в системе" : m == 1 ? "светлая" : "тёмная"), Toast.LENGTH_SHORT).show();
            Anim.recreateFade(this);
        });
        top.addView(moon, Ui.margins(this, Ui.lp(-2, -2), 8, 0, 0, 0));
        head.addView(top);

        hLabel = Ui.text(this, "", 11, 0xB3FFFFFF, true);
        head.addView(hLabel, Ui.margins(this, Ui.lp(-2, -2), 0, 18, 0, 0));

        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        hMain = Ui.text(this, "", 20, 0xFFFFFFFF, true);
        hSub = Ui.text(this, "", 13, 0xD9FFFFFF, false);
        left.addView(hMain);
        left.addView(hSub);
        mid.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        hTimer = Ui.text(this, "", 30, 0xFFFFFFFF, true);
        hCap = Ui.text(this, "", 11, 0xB3FFFFFF, false);
        right.addView(hTimer);
        right.addView(hCap);
        mid.addView(right);
        head.addView(mid, Ui.margins(this, Ui.lp(-1, -2), 0, 4, 0, 0));

        hBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        hBar.setMax(100);
        hBar.setProgressDrawable(getDrawable(R.drawable.bar));
        head.addView(hBar, Ui.margins(this, Ui.lp(-1, Ui.dp(this, 4)), 0, 12, 0, 0));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(head);

        // ----- вкладки -----
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), 0);
        tabSched = Ui.pill(this, "📅 Расписание", Ui.ACCENT, 0xFFFFFFFF);
        tabSet = Ui.pill(this, "⚙ Настройки", Ui.CARD, Ui.MUTED);
        tabSched.setOnClickListener(v -> { if (tab != 0) { tab = 0; render(); } });
        tabSet.setOnClickListener(v -> { if (tab != 1) { tab = 1; render(); } });
        tabs.addView(tabSched, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 0, 0, 4, 0));
        tabs.addView(tabSet, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 4, 0, 0, 0));
        page.addView(tabs);

        // ----- выбор дня (только на вкладке расписания) -----
        chips = new LinearLayout(this);
        chips.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 4));
        page.addView(chips);

        // ----- содержимое -----
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 24));
        ScrollView sv = new ScrollView(this);
        page.addView(list);
        sv.addView(page);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Anim.fadeInIfNeeded(this);
    }

    static volatile boolean visible;

    @Override protected void onResume() {
        super.onResume();
        View dec = getWindow().getDecorView();   // если пересоздание после затухания не случилось — вернуть экран
        if (dec.getAlpha() < 1f && !Anim.fadeInNext) { dec.animate().cancel(); dec.setAlpha(1f); recreate(); }
        visible = true;
        Sync.onAppOpen(this, () -> runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) render(); }));
        render();
        handler.post(tick);
        if (Homework.linked(this) && Homework.stale(this, Homework.STALE_MS)) syncHomework(false);
        if (Updater.due(this, 6 * 3600 * 1000L)) checkUpdate(false);
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        handler.removeCallbacks(tick);
        stopPulse();
    }

    void stopPulse() {
        if (pulse != null) { pulse.cancel(); pulse = null; }
    }

    void addWidget() {
        final String[] names = {"Расписание 3×1 (что сейчас, таймер)", "Кабинет 2×1 (крупный номер кабинета)", "Весь день 4×3 (уроки, кабинеты, ДЗ)"};
        final Class<?>[] cls = {ScheduleWidget.class, RoomWidget.class, DayWidget.class};
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Какой виджет добавить?")
                .setItems(names, (d, i) -> pinWidget(cls[i])).setNegativeButton("Отмена", null).show();
    }

    void pinWidget(Class<?> k) {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported())
            m.requestPinAppWidget(new ComponentName(this, k), null, null);
        else Toast.makeText(this, "Удерживайте пустое место на рабочем столе → Виджеты → Перемена", Toast.LENGTH_LONG).show();
    }

    static String fmt(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, ss = sec % 60;
        if (h >= 24) return (h / 24) + " д " + (h % 24) + " ч";
        return h > 0 ? String.format("%d:%02d:%02d", h, m, ss) : String.format("%02d:%02d", m, ss);
    }

    // ---------- шапка: статус и таймер ----------
    void updateHeader() {
        long now = System.currentTimeMillis();
        Schedule.State s = Schedule.compute(this, now);
        hLabel.setText(s.label);
        hMain.setText(s.main);
        hSub.setText(s.sub);
        hCap.setText(s.cap);
        String tm = s.empty ? "" : fmt(Math.max(0, (s.target - now + 999) / 1000));
        hTimer.setText(tm);

        if (s.lunch != lastLunch) {            // ОБЕД: шапка вспыхивает
            lastLunch = s.lunch;
            if (s.lunch) head.setBackgroundResource(R.drawable.bg_fire_head); else head.setBackground(ThemeBg.header(this));
            hMain.setTextSize(s.lunch ? 38 : 20);
            if (headPulse != null) { headPulse.cancel(); headPulse = null; hMain.setScaleX(1f); hMain.setScaleY(1f); }
            if (s.lunch) {
                hMain.setPivotX(0);
                headPulse = ObjectAnimator.ofPropertyValuesHolder(hMain,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.08f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.08f));
                headPulse.setDuration(450);
                headPulse.setRepeatCount(ObjectAnimator.INFINITE);
                headPulse.setRepeatMode(ObjectAnimator.REVERSE);
                headPulse.start();
            }
        }

        if (pvBox != null) {
            WStyle ws = WStyle.get(this);
            String sig = s.label + "|" + s.main + "|" + s.sub + "|" + s.cap + "|" + ws.c1 + "," + ws.c2 + "," + ws.alpha + "," + ws.scale;
            if (!sig.equals(pvSig)) {
                pvSig = sig;
                RemoteViews rv = ScheduleWidget.build(this, 0, now, s);
                if (pvView == null) {
                    pvView = rv.apply(this, pvBox);
                    pvBox.addView(pvView, new FrameLayout.LayoutParams(-1, -1));
                } else rv.reapply(this, pvView);
            }
        }
        hBar.setVisibility(s.progress >= 0 ? View.VISIBLE : View.INVISIBLE);
        hBar.setProgress(Math.max(0, s.progress));
    }

    // ---------- общий рендер ----------
    void render() {
        stopPulse();
        tabSched.setBackground(Ui.round(this, tab == 0 ? Ui.ACCENT : Ui.CARD, 18));
        tabSched.setTextColor(tab == 0 ? 0xFFFFFFFF : Ui.MUTED);
        tabSet.setBackground(Ui.round(this, tab == 1 ? Ui.ACCENT : Ui.CARD, 18));
        tabSet.setTextColor(tab == 1 ? 0xFFFFFFFF : Ui.MUTED);
        chips.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        list.removeAllViews();
        pvBox = null;
        pvView = null;
        pvSig = "";
        if (tab == 0) renderDay(); else renderSettings();
        updateHeader();
        String key = tab + "|" + (tab == 0 ? sel : 0);   // анимируем только смену вкладки или дня, не фоновые обновления
        if (!key.equals(animKey)) {
            int dir = tab != lastTab ? (tab > lastTab ? 1 : -1) : (sel >= lastSel ? 1 : -1);
            boolean first = animKey == null;
            animKey = key; lastTab = tab; lastSel = sel;
            if (first) Anim.stagger(list);
            else { Anim.stagger(list); if (tab == 0) Anim.slideIn(chips, dir); }
        }
    }
    String animKey;
    int lastTab, lastSel;

    // ==================== ВКЛАДКА «РАСПИСАНИЕ» ====================
    void buildChips() {
        int todayDow = Schedule.dowOf(Calendar.getInstance());
        chips.removeAllViews();
        for (int d = 0; d < 6; d++) {
            final int day = d;
            boolean on = d == sel;
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            chip.setBackground(Ui.round(this, on ? Ui.ACCENT : Ui.CARD, 14));
            TextView a = Ui.text(this, Schedule.DAY_SHORT[d], 13, on ? 0xFFFFFFFF : Ui.TEXT, true);
            TextView n = Ui.text(this, "" + Schedule.nextDate(d).get(Calendar.DAY_OF_MONTH), 11,
                    on ? 0xCCFFFFFF : Ui.MUTED, d == todayDow);
            a.setGravity(Gravity.CENTER);
            n.setGravity(Gravity.CENTER);
            chip.addView(a);
            chip.addView(n);
            chip.setOnClickListener(v -> { sel = day; render(); });
            Anim.press(chip);
            chips.addView(chip, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 3, 0, 3, 0));
        }
    }

    void renderDay() {
        buildChips();
        final Calendar date = Schedule.nextDate(sel);
        final int[][] t = Schedule.timesFor(this, date);
        Calendar nowC = Calendar.getInstance();
        boolean isToday = Schedule.dowOf(nowC) == sel;
        int minNow = Schedule.minOf(nowC);

        TextView title = Ui.text(this, Schedule.DAY_FULL[sel] + " · " + Schedule.dateLabel(date)
                + (Schedule.hasTimesOverride(this, date) ? " · звонки изменены" : ""), 14, Ui.MUTED, true);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        final boolean dev = DevMode.on(this);
        if (dev) {
            TextView special = Ui.pill(this, "Особый день…", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            special.setOnClickListener(v -> specialDay());
            titleRow.addView(special);
        }
        list.addView(titleRow, Ui.margins(this, Ui.lp(-1, -2), 6, 6, 0, 8));

        String vacName = Schedule.vacationAt(this, date);
        if (vacName != null) {
            TextView vb = Ui.text(this, "🏖 " + vacName + " — в этот день уроков нет", 13, 0xFFE07B00, true);
            vb.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            vb.setBackground(Ui.round(this, Ui.CARD, 12));
            list.addView(vb, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8));
        }

        // какие слоты показывать: действующие уроки и отменённые на эту дату
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String eff = Schedule.effective(this, date, i);
            if (!eff.isEmpty() || (Schedule.hasOverride(this, date, i) && !Schedule.baseName(this, sel, i).isEmpty())) slots.add(i);
        }
        Collections.sort(slots, (x, y) -> t[x][0] != t[y][0] ? Integer.compare(t[x][0], t[y][0]) : Integer.compare(x, y));

        final java.util.Set<Homework.Item> usedHw = new java.util.HashSet<>();
        int prevEnd = -1;
        for (final int num : slots) {
            String base = Schedule.baseName(this, sel, num);
            String eff = Schedule.effective(this, date, num);
            boolean ov = Schedule.hasOverride(this, date, num);
            boolean has = !eff.isEmpty();
            boolean running = isToday && has && minNow >= t[num][0] && minNow < t[num][1];

            if (has) {
                if (prevEnd >= 0 && t[num][0] - prevEnd >= Schedule.LUNCH_MIN)
                    addLunchBanner(prevEnd, t[num][0], isToday && minNow >= prevEnd && minNow < t[num][0]);
                prevEnd = t[num][1];
            }

            String nm, tag = null;
            int tagColor = Ui.MUTED, nameColor = Ui.TEXT;
            boolean strike = false;
            if (ov && !has) {
                nm = base; strike = true;
                tag = "Отменён " + Schedule.dateLabel(date); tagColor = 0xFFD64545; nameColor = Ui.MUTED;
            } else if (ov) {
                nm = eff;
                tag = "Замена на " + Schedule.dateLabel(date) + (base.isEmpty() ? "" : " · вместо: " + base);
                tagColor = 0xFFE07B00;
            } else nm = eff;
            if (running) { tag = "Идёт сейчас"; tagColor = Ui.ACCENT_TEXT; }

            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            card.setBackground(Ui.round(this, running ? Ui.CARD_RUN : Ui.CARD, 16));
            card.setElevation(Ui.dp(this, 1));

            LinearLayout badge = new LinearLayout(this);
            badge.setOrientation(LinearLayout.VERTICAL);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.round(this, has ? Ui.ACCENT : Ui.BADGE_OFF, 12));
            TextView bs = Ui.text(this, Schedule.hm(t[num][0]), 16, has ? 0xFFFFFFFF : Ui.MUTED, true);
            TextView be = Ui.text(this, Schedule.hm(t[num][1]), 11, has ? 0xCCFFFFFF : Ui.MUTED, false);
            bs.setGravity(Gravity.CENTER);
            be.setGravity(Gravity.CENTER);
            badge.addView(bs);
            badge.addView(be);
            card.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 52)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView tn = Ui.text(this, nm, 17, nameColor, true);
            if (strike) tn.setPaintFlags(tn.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            col.addView(tn);
            String rm = has ? Schedule.room(this, eff) : "";
            int len = t[num][1] - t[num][0];
            col.addView(Ui.text(this, len + " мин" + (rm.isEmpty() ? "" : " · каб. " + rm), 12, Ui.MUTED, false));
            if (tag != null) col.addView(Ui.text(this, tag, 12, tagColor, true));
            if (has) {
                List<Homework.Item> hws = Homework.forLesson(this, date, eff);
                if (!hws.isEmpty()) {
                    usedHw.addAll(hws);
                    TextView ht = Ui.text(this, "📝 " + Homework.join(hws), 13, Ui.ACCENT_TEXT, false);
                    col.addView(ht, Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
                }
            }
            card.addView(col, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 12, 0, 8, 0));
            if (dev) {
                card.addView(Ui.text(this, "✎", 20, Ui.MUTED, false));
                card.setOnClickListener(v -> editLesson(sel, num));
            }
            list.addView(card, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8));
        }

        if (slots.isEmpty() && vacName == null)
            list.addView(Ui.text(this, "В этот день пока нет уроков", 14, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 6, 6, 0, 8));

        List<Homework.Item> rest = new ArrayList<>();
        for (Homework.Item it : Homework.forDate(this, date)) if (!usedHw.contains(it)) rest.add(it);
        if (!rest.isEmpty()) {
            LinearLayout hc = card();
            hc.addView(Ui.text(this, "📝 ДЗ на " + Schedule.dateLabel(date) + " — остальное", 13, Ui.MUTED, true));
            for (Homework.Item it : rest)
                hc.addView(Ui.text(this, it.subject + ": " + it.text, 13, Ui.TEXT, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
            list.addView(hc, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8));
        }

        if (dev) {
            TextView add = Ui.pill(this, "＋ Добавить урок", Ui.ACCENT, 0xFFFFFFFF);
            add.setOnClickListener(v -> editLesson(sel, -1));
            list.addView(add, Ui.margins(this, Ui.lp(-1, -2), 0, 6, 0, 0));
        }
    }

    /** ОБЕД: огромная огненная плашка между уроками. */
    void addLunchBanner(int from, int to, boolean now) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundResource(R.drawable.bg_fire);
        b.setPadding(Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16));
        b.setElevation(Ui.dp(this, 4));
        TextView big = Ui.text(this, "🍽 ОБЕД!!! 🍽", 34, 0xFFFFFFFF, true);
        big.setGravity(Gravity.CENTER);
        big.setShadowLayer(8, 0, 3, 0x88000000);
        TextView sub = Ui.text(this, (now ? "СЕЙЧАС! " : "") + Schedule.hm(from) + " – " + Schedule.hm(to)
                + " · " + (to - from) + " МИНУТ ПРАЗДНИКА", 13, 0xFFFFFFFF, true);
        sub.setGravity(Gravity.CENTER);
        b.addView(big);
        b.addView(sub);
        list.addView(b, Ui.margins(this, Ui.lp(-1, -2), 0, 2, 0, 10));
        if (now) {
            pulse = ObjectAnimator.ofPropertyValuesHolder(b,
                    android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.04f),
                    android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.06f));
            pulse.setDuration(500);
            pulse.setRepeatCount(ObjectAnimator.INFINITE);
            pulse.setRepeatMode(ObjectAnimator.REVERSE);
            pulse.start();
        }
    }

    // ==================== ВКЛАДКА «НАСТРОЙКИ» ====================
    void renderSettings() {
        addInterfaceStyle();
        addPreview();
        addNotifySettings();
        if (DevMode.on(this)) {
            addSyncSettings();
            addHomeworkSettings();
            addUpdateSettings();
            addTools();
            addDevSettings();
        } else {
            addUserSyncSettings();
            addUpdateSettings();
            addUserTools();
            addDevEntry();
        }
    }

    // ---------- режим разработчика ----------
    /** Для обычного пользователя: только переключатель получения обновлений расписания. */
    void addUserSyncSettings() {
        addSection("Общее расписание");
        LinearLayout card = card();
        final boolean on = Sync.enabled(this);
        TextView sw = Ui.pill(this, on ? "✓ Получать обновления" : "Получать обновления", on ? Ui.ACCENT : Ui.CARD_RUN, on ? 0xFFFFFFFF : Ui.ACCENT_TEXT);
        sw.setOnClickListener(v -> { Sync.setEnabled(this, !Sync.enabled(this)); render(); });
        card.addView(sw, Ui.lp(-2, -2));
        card.addView(Ui.text(this, "Когда автор публикует изменения (звонки, уроки, кабинеты, каникулы, замены), они сами применяются здесь.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        final boolean has = Sync.isAuthor(this);
        TextView key = Ui.pill(this, has ? "🔑 Удалить ключ автора" : "🔑 Вставить ключ автора", Ui.CARD_RUN, has ? 0xFFD64545 : Ui.ACCENT_TEXT);
        key.setOnClickListener(v -> {
            if (has) new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Удалить ключ автора?")
                    .setMessage("Этот телефон перестанет публиковать расписание. Вернуть ключ можно через QR или вставкой.")
                    .setPositiveButton("Удалить", (d, w) -> { Sync.setToken(this, ""); render(); })
                    .setNegativeButton("Отмена", null).show();
            else KeyUi.showPasteDialog(this, this::render);
        });
        card.addView(key, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    /** Для обычного пользователя: звонки только для просмотра. */
    void addUserTools() {
        addSection("Расписание");
        LinearLayout card = card();
        TextView bells = Ui.pill(this, "🔔 Звонки", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        bells.setOnClickListener(v -> startActivity(new Intent(this, TimesActivity.class).putExtra("dow", sel)));
        card.addView(bells, Ui.lp(-1, -2));
        list.addView(card);
    }

    void addDevEntry() {
        TextView dv = Ui.text(this, "Я разработчик", 12, Ui.HINT, false);
        dv.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16));
        dv.setOnClickListener(v -> passwordDialog());
        list.addView(dv, Ui.margins(this, Ui.lp(-2, -2), 0, 16, 0, 0));
    }

    void passwordDialog() {
        final EditText et = new EditText(this);
        et.setHint("Пароль");
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout v = new LinearLayout(this);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        v.addView(et, Ui.lp(-1, -2));
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Режим разработчика")
                .setView(v)
                .setPositiveButton("Войти", (d, w) -> {
                    if (DevMode.unlock(this, et.getText().toString())) render();
                    else Toast.makeText(this, "Неверный пароль", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null).show();
    }

    void addDevSettings() {
        addSection("Разработчик");
        LinearLayout card = card();
        if (Sync.isAuthor(this)) {
            TextView qr = Ui.pill(this, "📷 Поделиться ключом (QR)", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            qr.setOnClickListener(v -> startActivity(new Intent(this, KeyQrActivity.class)));
            card.addView(qr, Ui.lp(-1, -2));
        }
        TextView out = Ui.pill(this, "Выйти из режима разработчика", Ui.CARD_RUN, 0xFFD64545);
        out.setOnClickListener(v -> { DevMode.lock(this); render(); });
        card.addView(out, Ui.margins(this, Ui.lp(-1, -2), 0, Sync.isAuthor(this) ? 8 : 0, 0, 0));
        list.addView(card);
    }

    /** Стиль интерфейса приложения: горизонтальная лента карточек-превью. */
    void addInterfaceStyle() {
        addSection("Стиль интерфейса");
        final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        View selCard = null;
        LinearLayout row = new LinearLayout(this);
        int cur = Ui.style(this);
        for (int i = 0; i < Ui.STYLES.length; i++) {
            final int st = i;
            boolean on = cur == i;
            int[] pal = Ui.palette(i, Ui.modeDark(this));
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 3));
            GradientDrawable cb = Ui.round(this, Ui.CARD, 14);
            if (on) cb.setStroke(Ui.dp(this, 2), Ui.ACCENT);
            else cb.setStroke(Ui.dp(this, 1), Ui.HINT);
            card.setBackground(cb);

            FrameLayout pv = new FrameLayout(this);
            GradientDrawable pb = Ui.round(this, pal[0], 9);
            pb.setStroke(Ui.dp(this, 1), (pal[3] & 0x00FFFFFF) | 0x33000000);
            pv.setBackground(pb);
            View bar = new View(this);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[4], pal[5]});
            float rr = Ui.dp(this, 7);
            bg.setCornerRadii(new float[]{rr, rr, rr, rr, rr * 1.6f, rr * 1.6f, rr * 1.6f, rr * 1.6f});
            bar.setBackground(bg);
            pv.addView(bar, new FrameLayout.LayoutParams(-1, Ui.dp(this, 17)));
            View cd = new View(this);
            cd.setBackground(Ui.round(this, pal[1], 4));
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 9));
            cl.leftMargin = Ui.dp(this, 7); cl.topMargin = Ui.dp(this, 23);
            pv.addView(cd, cl);
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(pal[2]);
            dot.setBackground(dg);
            FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9));
            dl.leftMargin = Ui.dp(this, 7); dl.topMargin = Ui.dp(this, 36);
            pv.addView(dot, dl);
            View line = new View(this);
            line.setBackground(Ui.round(this, pal[3] & 0x00FFFFFF | 0x88000000, 2));
            FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 3));
            ll.leftMargin = Ui.dp(this, 20); ll.topMargin = Ui.dp(this, 39);
            pv.addView(line, ll);
            card.addView(pv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));

            TextView lb = Ui.text(this, Ui.STYLES[i], 10.5f, on ? Ui.ACCENT_TEXT : Ui.MUTED, on);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(lb, Ui.margins(this, new LinearLayout.LayoutParams(-1, -2), 0, 2, 0, 0));

            card.setContentDescription(Ui.STYLES[i]);
            card.setOnClickListener(v -> { if (st != Ui.style(this)) { Ui.setStyle(this, st); Anim.recreateFade(this); } });
            if (on) selCard = card;
            row.addView(card, Ui.margins(this, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 68)), 0, 0, 8, 0));
        }
        hs.addView(row);
        list.addView(hs, Ui.lp(-1, -2));
        if (selCard != null) { final View sc = selCard; hs.post(() -> hs.scrollTo(Math.max(0, sc.getLeft() - Ui.dp(this, 16)), 0)); }
    }

    void addSection(String s) {
        list.addView(Ui.text(this, s, 14, Ui.MUTED, true), Ui.margins(this, Ui.lp(-2, -2), 6, 14, 0, 8));
    }

    LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(Ui.round(this, Ui.CARD, 16));
        return card;
    }

    // ---------- виджет: превью и оформление ----------
    void addPreview() {
        addSection("Виджет 3×1 — так он выглядит");
        pvBox = new FrameLayout(this);
        list.addView(pvBox, Ui.margins(this, Ui.lp(-1, Ui.dp(this, 78)), 0, 0, 0, 10));

        final WStyle ws = WStyle.get(this);
        android.widget.HorizontalScrollView tilesScroll = new android.widget.HorizontalScrollView(this);
        tilesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tiles = new LinearLayout(this);
        for (int i = 0; i < WStyle.NAMES.length; i++) {
            final int th = i;
            boolean on = ws.theme == i;
            TextView d = Ui.text(this, on ? "✓" : (i == WStyle.CUSTOM ? "🎨" : ""), 16, 0xFFFFFFFF, true);
            d.setGravity(Gravity.CENTER);
            int c1 = i == WStyle.CUSTOM ? (ws.theme == WStyle.CUSTOM ? ws.c1 : WStyle.sp(this).getInt("c1", 0xFF667788)) : WStyle.PRESETS[i][0];
            int c2 = i == WStyle.CUSTOM ? (ws.theme == WStyle.CUSTOM ? ws.c2 : WStyle.sp(this).getInt("c2", 0xFF334455)) : WStyle.PRESETS[i][1];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
            g.setCornerRadius(Ui.dp(this, 12));
            g.setStroke(Ui.dp(this, 1), Ui.HINT);
            d.setBackground(g);
            d.setContentDescription(WStyle.NAMES[i]);
            d.setAlpha(on ? 1f : 0.75f);
            d.setOnClickListener(x -> {
                if (th == WStyle.CUSTOM) { customColors(); return; }
                WStyle.putTheme(this, th);
                ScheduleWidget.updateAll(this);
                render();
            });
            tiles.addView(d, Ui.margins(this, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 40)), 0, 0, 6, 0));
        }
        tilesScroll.addView(tiles);
        list.addView(tilesScroll, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 6));

        slider("Прозрачность фона", 30, 100, ws.alpha, "%", v -> WStyle.putAlpha(this, v));
        slider("Размер текста", 80, 130, ws.scale, "%", v -> WStyle.putScale(this, v));
    }

    void slider(final String label, final int min, int max, int val, final String unit, final java.util.function.IntConsumer save) {
        final TextView tv = Ui.text(this, label + " · " + val + unit, 13, Ui.MUTED, true);
        list.addView(tv, Ui.margins(this, Ui.lp(-2, -2), 6, 6, 0, 0));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { tv.setText(label + " · " + (p + min) + unit); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) {
                save.accept(b.getProgress() + min);
                ScheduleWidget.updateAll(MainActivity.this);
                pvSig = "";
                updateHeader();
            }
        });
        list.addView(sb, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 4));
    }

    void customColors() {
        WStyle ws = WStyle.get(this);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText e1 = new EditText(this), e2 = new EditText(this);
        e1.setHint("Цвет сверху-слева, например #1E3C72");
        e2.setHint("Цвет снизу-справа, например #2A5298");
        e1.setText(String.format("#%06X", 0xFFFFFF & ws.c1));
        e2.setText(String.format("#%06X", 0xFFFFFF & ws.c2));
        e1.setSingleLine();
        e2.setSingleLine();
        v.addView(e1);
        v.addView(e2);
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Свои цвета виджета")
                .setView(v)
                .setPositiveButton("Применить", (d, w) -> {
                    WStyle.putCustom(this, WStyle.parseHex(e1.getText().toString(), 0xFF1E3C72),
                            WStyle.parseHex(e2.getText().toString(), 0xFF2A5298));
                    ScheduleWidget.updateAll(this);
                    render();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // ---------- электронный дневник ----------
    void addHomeworkSettings() {
        addSection("Электронный дневник (ДЗ)");
        LinearLayout card = card();
        boolean on = Homework.linked(this);
        card.addView(Ui.text(this, on ? "Подключено: Госуслуги «Моя школа»" : "ДЗ из «Моей школы» подтягиваются само", 15, Ui.TEXT, true));
        String st = Homework.status(this);
        if (on && Homework.lastOk(this) > 0)
            st = (st.isEmpty() ? "" : st + " · ") + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(Homework.lastOk(this)));
        if (!st.isEmpty()) card.addView(Ui.text(this, st, 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
        LinearLayout row = new LinearLayout(this);
        TextView login = Ui.pill(this, on ? "↻ Обновить" : "Войти через Госуслуги", Ui.ACCENT, 0xFFFFFFFF);
        login.setOnClickListener(v -> {
            if (on) syncHomework(true);
            else startActivity(new Intent(this, HomeworkLoginActivity.class));
        });
        row.addView(login, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
        if (on) {
            TextView again = Ui.pill(this, "Войти заново", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            again.setOnClickListener(v -> startActivity(new Intent(this, HomeworkLoginActivity.class)));
            row.addView(again, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView out = Ui.pill(this, "Выйти", Ui.CARD_RUN, 0xFFD64545);
            out.setOnClickListener(v -> { Homework.logout(this); ScheduleWidget.updateAll(this); render(); });
            row.addView(out);
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, "Пароль вводится на настоящей странице Госуслуг, приложение его не видит. ДЗ показываются под уроками и в виджете.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- общее расписание ----------
    void addSyncSettings() {
        addSection("Общее расписание");
        LinearLayout card = card();
        final boolean author = Sync.isAuthor(this);
        card.addView(Ui.text(this, author ? "Вы автор расписания" : "Расписание приходит от автора", 15, Ui.TEXT, true));
        String st = Sync.status(this);
        long at = author ? Sync.sp(this).getLong("pub_at", 0) : Sync.lastCheck(this);
        if (at > 0) st = (st.isEmpty() ? "" : st + " · ") + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(at));
        if (!st.isEmpty()) card.addView(Ui.text(this, st, 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
        LinearLayout row = new LinearLayout(this);
        if (author) {
            TextView pub = Ui.pill(this, "⬆ Опубликовать для всех", Ui.ACCENT, 0xFFFFFFFF);
            pub.setOnClickListener(v -> runNet("Публикую…", () -> Sync.publish(getApplicationContext())));
            row.addView(pub, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView hwp = Ui.pill(this, "⬆ ДЗ", Ui.ACCENT, 0xFFFFFFFF);
            hwp.setOnClickListener(v -> runNet("Публикую ДЗ…", () -> Sync.publishHomework(getApplicationContext())));
            row.addView(hwp, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView tk = Ui.pill(this, "Токен", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            tk.setOnClickListener(v -> tokenDialog());
            row.addView(tk);
        } else {
            TextView sw = Ui.pill(this, Sync.enabled(this) ? "✓ Получать обновления" : "Получать обновления", Sync.enabled(this) ? Ui.ACCENT : Ui.CARD_RUN, Sync.enabled(this) ? 0xFFFFFFFF : Ui.ACCENT_TEXT);
            sw.setOnClickListener(v -> { Sync.setEnabled(this, !Sync.enabled(this)); render(); });
            row.addView(sw, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView now = Ui.pill(this, "↻ Проверить", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            now.setOnClickListener(v -> runNet("Проверяю…", () -> Sync.pull(getApplicationContext())));
            row.addView(now, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView tk = Ui.pill(this, "Я автор", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            tk.setOnClickListener(v -> tokenDialog());
            row.addView(tk);
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, author
                ? "Измените расписание у себя и нажмите «Опубликовать» — у остальных оно обновится само."
                : "Когда автор публикует изменения, они сами применяются здесь (звонки, уроки, кабинеты, каникулы, замены). Ваши правки при этом заменяются.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- обновление приложения ----------
    void addUpdateSettings() {
        addSection("Обновление приложения");
        LinearLayout card = card();
        card.addView(Ui.text(this, "Версия " + Updater.installed(this), 15, Ui.TEXT, true));
        TextView chk = Ui.pill(this, "↻ Проверить обновление", Ui.ACCENT, 0xFFFFFFFF);
        chk.setOnClickListener(v -> checkUpdate(true));
        card.addView(chk, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, "Новые версии берутся с GitHub Releases. Android спросит подтверждение установки.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    void checkUpdate(final boolean verbose) {
        if (verbose) Toast.makeText(this, "Проверяю…", Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final Updater.Info inf = Updater.check(app);
            Updater.markChecked(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inf == null) { if (verbose) Toast.makeText(this, "У вас последняя версия", Toast.LENGTH_SHORT).show(); return; }
                new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Доступна версия " + inf.version)
                        .setMessage(inf.notes == null || inf.notes.isEmpty() ? "Установить обновление?" : inf.notes)
                        .setPositiveButton("Обновить", (d, w) -> startUpdate(inf))
                        .setNegativeButton("Позже", null).show();
            });
        }).start();
    }

    void startUpdate(final Updater.Info inf) {
        if (!Updater.canInstall(this)) {
            Toast.makeText(this, "Разрешите установку из этого приложения и нажмите «Обновить» ещё раз", Toast.LENGTH_LONG).show();
            startActivity(Updater.permissionIntent(this));
            return;
        }
        Toast.makeText(this, "Скачиваю обновление…", Toast.LENGTH_LONG).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            try { Updater.download(app, inf, p -> { }); }
            catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "Не удалось обновить: " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }).start();
    }

    void tokenDialog() {
        final EditText et = new EditText(this);
        et.setHint("github_pat_…");
        et.setText(Sync.token(this));
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Токен GitHub автора")
                .setMessage("Создайте на github.com → Settings → Developer settings → Fine-grained tokens: репозиторий peremena-app, доступ Contents: Read and write. Токен хранится только на этом телефоне. Пусто — выйти из режима автора.")
                .setView(et)
                .setPositiveButton("Сохранить", (d, w) -> { Sync.setToken(this, et.getText().toString()); render(); })
                .setNegativeButton("Отмена", null).show();
    }

    void runNet(String start, final java.util.function.Supplier<String> job) {
        Toast.makeText(this, start, Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final String res = job.get();
            ScheduleWidget.updateAll(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, res, Toast.LENGTH_LONG).show();
                render();
            });
        }).start();
    }

    void syncHomework(final boolean verbose) {
        if (verbose) Toast.makeText(this, "Обновляю ДЗ…", Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final String res = Homework.sync(app);
            ScheduleWidget.updateAll(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (verbose) Toast.makeText(this, res, Toast.LENGTH_LONG).show();
                render();
            });
        }).start();
    }

    // ---------- напоминания ----------
    void addNotifySettings() {
        addSection("Напоминания");
        LinearLayout card = card();
        card.addView(Ui.text(this, "Напомнить перед уроком", 15, Ui.TEXT, true));
        LinearLayout row = new LinearLayout(this);
        final int cur = Notifier.remindMin(this);
        for (final int o : new int[]{0, 3, 5, 10}) {
            TextView p = Ui.pill(this, o == 0 ? "Выкл" : o + " мин", o == cur ? Ui.ACCENT : Ui.CARD_RUN, o == cur ? 0xFFFFFFFF : Ui.ACCENT_TEXT);
            p.setOnClickListener(v -> {
                Notifier.ui(this).edit().putInt("remind", o).apply();
                askNotifyPermission();
                ScheduleWidget.updateAll(this);
                render();
            });
            row.addView(p, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 8, 0, 8));

        final android.widget.Switch lunch = new android.widget.Switch(this);
        lunch.setText("🍽 Объявлять ОБЕД уведомлением");
        lunch.setTextColor(Ui.TEXT);
        lunch.setChecked(Notifier.lunchOn(this));
        lunch.setOnCheckedChangeListener((b, on) -> {
            Notifier.ui(this).edit().putBoolean("lunch_on", on).apply();
            if (on) askNotifyPermission();
            ScheduleWidget.updateAll(this);
        });
        card.addView(lunch, Ui.margins(this, Ui.lp(-1, -2), 0, 4, 0, 8));

        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setText("Не беспокоить на уроках");
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(Notifier.dndOn(this));
        sw.setOnCheckedChangeListener((b, on) -> {
            Notifier.ui(this).edit().putBoolean("dnd", on).apply();
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (on && !nm.isNotificationPolicyAccessGranted()) {
                Toast.makeText(this, "Найдите в списке «Перемена» и разрешите доступ, затем вернитесь", Toast.LENGTH_LONG).show();
                startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            }
            ScheduleWidget.updateAll(this);
        });
        card.addView(sw);
        card.addView(Ui.text(this, "На время урока включается режим «Только важные», после урока возвращается прежний.", 11, Ui.MUTED, false));
        list.addView(card);
    }

    void askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    // ---------- инструменты расписания ----------
    void addTools() {
        addSection("Расписание");
        LinearLayout card = card();
        TextView bells = Ui.pill(this, "🔔 Звонки: длительность всех уроков", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        bells.setOnClickListener(v -> startActivity(new Intent(this, TimesActivity.class).putExtra("dow", sel)));
        card.addView(bells, Ui.lp(-1, -2));
        TextView vac = Ui.pill(this, "🏖 Выходные и каникулы", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        vac.setOnClickListener(v -> vacationList());
        card.addView(vac, Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));
        card.addView(Ui.text(this, "Время конкретного урока меняется на вкладке «Расписание»: нажмите на урок и задайте начало и конец.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- особый день: сокращённый / выходной / каникулы ----------
    void specialDay() {
        final Calendar date = Schedule.nextDate(sel);
        final String dl = Schedule.dateLabel(date);
        String[] items = {"Сокращённый день (" + dl + ")", "Выходной или каникулы (период)…",
                "Мои выходные и каникулы…", "Сбросить все замены на " + dl};
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle(Schedule.DAY_FULL[sel] + ", " + dl)
                .setItems(items, (d, which) -> {
                    if (which == 0) shortDay(date);
                    else if (which == 1) vacationDialog(date);
                    else if (which == 2) vacationList();
                    else { Schedule.clearDay(this, date); changed(); }
                }).show();
    }

    void shortDay(final Calendar date) {
        final List<Schedule.Lesson> ls = Schedule.forDate(this, date);
        if (ls.isEmpty()) { Toast.makeText(this, "В этот день нет уроков", Toast.LENGTH_SHORT).show(); return; }
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText n = num("Сколько уроков оставить (из " + ls.size() + ")", "" + ls.size());
        final EditText dur = num("Длительность урока, мин", "30");
        final EditText brk = num("Перемена, мин", "10");
        v.addView(n);
        v.addView(dur);
        v.addView(brk);
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Сокращённый день · " + Schedule.dateLabel(date))
                .setMessage("Только на эту дату. Начало — как у первого урока, лишние уроки отменятся.")
                .setView(v)
                .setPositiveButton("Применить", (d, w) -> {
                    try {
                        int keep = Math.max(1, Math.min(ls.size(), Integer.parseInt(n.getText().toString().trim())));
                        int du = Integer.parseInt(dur.getText().toString().trim());
                        int br = Integer.parseInt(brk.getText().toString().trim());
                        if (du < 5 || du > 120 || br < 0) throw new Exception();
                        int[][] t = Schedule.timesFor(this, date);
                        int at = ls.get(0).start;
                        for (int k = 0; k < ls.size(); k++) {
                            Schedule.Lesson l = ls.get(k);
                            if (k < keep) { t[l.num][0] = at; t[l.num][1] = at + du; at += du + br; }
                            else Schedule.setOverride(this, date, l.num, "");
                        }
                        Schedule.setTimesOverride(this, date, t);
                        changed();
                    } catch (Exception e) {
                        Toast.makeText(this, "Проверьте числа", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    EditText num(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    void vacationDialog(Calendar date) {
        final Calendar[] r = {(Calendar) date.clone(), (Calendar) date.clone()};
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText name = new EditText(this);
        name.setHint("Название (Каникулы, Выходной…)");
        name.setText("Каникулы");
        name.setSingleLine();
        v.addView(name);
        final TextView from = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final TextView to = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final Runnable refresh = () -> {
            from.setText("С: " + Schedule.dateLabel(r[0]));
            to.setText("По: " + Schedule.dateLabel(r[1]));
        };
        refresh.run();
        from.setOnClickListener(x -> new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
            r[0].set(y, m, d);
            if (r[1].before(r[0])) r[1] = (Calendar) r[0].clone();
            refresh.run();
        }, r[0].get(Calendar.YEAR), r[0].get(Calendar.MONTH), r[0].get(Calendar.DAY_OF_MONTH)).show());
        to.setOnClickListener(x -> new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
            r[1].set(y, m, d);
            refresh.run();
        }, r[1].get(Calendar.YEAR), r[1].get(Calendar.MONTH), r[1].get(Calendar.DAY_OF_MONTH)).show());
        v.addView(from, Ui.margins(this, Ui.lp(-1, -2), 0, 12, 0, 0));
        v.addView(to, Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Дни без уроков")
                .setView(v)
                .setPositiveButton("Сохранить", (d, w) -> {
                    Schedule.addVacation(this, r[0], r[1], name.getText().toString().trim());
                    changed();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    void vacationList() {
        final List<Schedule.Vac> l = Schedule.vacations(this);
        AlertDialog.Builder b = new AlertDialog.Builder(this, Ui.dialogTheme())
                .setPositiveButton("＋ Добавить", (d, w) -> vacationDialog(Calendar.getInstance()))
                .setNegativeButton("Закрыть", null);
        if (l.isEmpty()) b.setTitle("Выходные и каникулы").setMessage("Пока ничего нет.");
        else {
            String[] items = new String[l.size()];
            for (int i = 0; i < items.length; i++) {
                Schedule.Vac v = l.get(i);
                items[i] = v.name + " · " + Schedule.dkeyLabel(v.start) + (v.end != v.start ? " – " + Schedule.dkeyLabel(v.end) : "");
            }
            b.setTitle("Нажмите, чтобы удалить").setItems(items, (d, which) -> { Schedule.removeVacation(this, which); changed(); });
        }
        b.show();
    }

    // ---------- редактирование урока: название, кабинет, ВРЕМЯ ----------
    void editLesson(final int dow, final int slotIn) {
        final Calendar date = Schedule.nextDate(dow);
        final int[][] tt = Schedule.timesFor(this, date);
        int slot = slotIn;
        if (slot < 0) {                      // новый урок — берём свободную ячейку
            for (int i = 0; i < 8; i++)
                if (Schedule.effective(this, date, i).isEmpty() && !Schedule.hasOverride(this, date, i)) { slot = i; break; }
            if (slot < 0) { Toast.makeText(this, "Больше 8 уроков в день не помещается", Toast.LENGTH_SHORT).show(); return; }
        }
        final int num = slot;
        final boolean isNew = slotIn < 0;
        final String base = Schedule.baseName(this, dow, num);
        final String eff = Schedule.effective(this, date, num);
        final boolean ov = Schedule.hasOverride(this, date, num);
        final String dl = Schedule.dateLabel(date);

        final int[] tm = {tt[num][0], tt[num][1]};
        if (isNew) {                         // по умолчанию — сразу после последнего урока
            int last = -1;
            for (int i = 0; i < 8; i++) if (!Schedule.effective(this, date, i).isEmpty()) last = Math.max(last, tt[i][1]);
            if (last >= 0 && last + 10 < 23 * 60) { tm[0] = last + 10; tm[1] = tm[0] + 40; }
        }

        Set<String> names = new LinkedHashSet<>();
        for (String[] row : Schedule.base(this)) for (String s : row) if (!s.isEmpty()) names.add(s);
        for (String s : new String[]{"Математика", "Русский язык", "Литература", "Английский язык", "История", "Физкультура",
                "Биология", "География", "Физика", "Химия", "Информатика", "Обществознание", "Труд", "ИЗО", "Музыка", "РОВ", "Классный час"})
            names.add(s);

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);

        final AutoCompleteTextView et = new AutoCompleteTextView(this);
        et.setHint("Название урока");
        et.setText(eff);
        et.setSingleLine();
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setThreshold(1);
        et.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, new ArrayList<>(names)));
        et.setSelection(et.getText().length());
        v.addView(et);
        final EditText roomEt = new EditText(this);
        roomEt.setHint("Кабинет (для этого предмета)");
        roomEt.setSingleLine();
        roomEt.setText(Schedule.room(this, eff));
        v.addView(roomEt);
        et.setOnItemClickListener((par, view, pos, id) -> roomEt.setText(Schedule.room(this, et.getText().toString())));

        // --- во сколько начинается и заканчивается ---
        final TextView stP = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final TextView enP = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final Runnable ref = () -> {
            stP.setText("Начало  " + Schedule.hm(tm[0]));
            enP.setText("Конец  " + Schedule.hm(tm[1]));
        };
        ref.run();
        stP.setOnClickListener(x -> new TimePickerDialog(this, (tp, h, m) -> {
            int len = Math.max(5, tm[1] - tm[0]);          // при сдвиге начала длительность сохраняем
            tm[0] = h * 60 + m;
            tm[1] = Math.min(24 * 60 - 1, tm[0] + len);
            ref.run();
        }, tm[0] / 60, tm[0] % 60, true).show());
        enP.setOnClickListener(x -> new TimePickerDialog(this, (tp, h, m) -> {
            tm[1] = h * 60 + m;
            ref.run();
        }, Math.min(23, tm[1] / 60), tm[1] % 60, true).show());
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.addView(stP, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 0, 0, 4, 0));
        timeRow.addView(enP, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 4, 0, 0, 0));
        v.addView(timeRow, Ui.margins(this, Ui.lp(-1, -2), 0, 12, 0, 0));

        final RadioGroup rg = new RadioGroup(this);
        final RadioButton always = new RadioButton(this);
        always.setText("Навсегда (каждый " + Schedule.DAY_ACC[dow] + ")");
        final RadioButton once = new RadioButton(this);
        once.setText("Только " + dl + " (на один день)");
        always.setId(View.generateViewId());
        once.setId(View.generateViewId());
        rg.addView(always);
        rg.addView(once);
        rg.check(ov ? once.getId() : always.getId());
        v.addView(rg, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));

        AlertDialog.Builder b = new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle(isNew ? "Новый урок · " + Schedule.DAY_FULL[dow] : "Изменить урок")
                .setView(v)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String nm = et.getText().toString().trim();
                    if (nm.isEmpty() && isNew) { Toast.makeText(this, "Введите название урока", Toast.LENGTH_SHORT).show(); return; }
                    if (tm[1] <= tm[0]) { Toast.makeText(this, "Конец должен быть позже начала", Toast.LENGTH_SHORT).show(); return; }
                    Schedule.setRoom(this, nm, roomEt.getText().toString().trim());
                    if (once.isChecked()) {
                        if (nm.equals(base)) Schedule.clearOverride(this, date, num);
                        else Schedule.setOverride(this, date, num, nm);
                        int[][] cur = Schedule.timesFor(this, date);
                        if (cur[num][0] != tm[0] || cur[num][1] != tm[1]) {
                            cur[num][0] = tm[0];
                            cur[num][1] = tm[1];
                            Schedule.setTimesOverride(this, date, cur);
                        }
                    } else {
                        Schedule.setBase(this, dow, num, nm);
                        Schedule.clearOverride(this, date, num);
                        Schedule.setDayTime(this, dow, num, tm[0], tm[1]);
                    }
                    changed();
                });
        if (!eff.isEmpty())
            b.setNeutralButton("Убрать урок", (d, w) -> {
                if (once.isChecked()) Schedule.setOverride(this, date, num, "");
                else { Schedule.setBase(this, dow, num, ""); Schedule.clearOverride(this, date, num); }
                changed();
            });
        b.setNegativeButton(ov ? "Как в расписании" : "Отмена", (d, w) -> {
            if (ov) { Schedule.clearOverride(this, date, num); changed(); }
        });
        b.show();
    }

    void changed() {
        ScheduleWidget.updateAll(this);
        render();
    }
}
