package com.schedulewidget;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/**
 * Звонки. По умолчанию изменения действуют только на выбранную дату:
 * в следующий такой же день время снова как в основном расписании.
 */
public class TimesActivity extends Activity {
    LinearLayout chips, rows;
    EditText firstEt, durEt, brkEt;
    RadioButton onceRb, alwaysRb;
    TextView note, reset;
    int sel;
    LiquidBg bg;
    boolean dev;

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        dev = DevMode.on(this);        // без режима разработчика экран только для просмотра
        sel = getIntent().getIntExtra("dow", Schedule.dowOf(Calendar.getInstance()));
        week = getIntent().getIntExtra("week", 0);
        if (sel > 5) sel = 0;

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        bg = new LiquidBg(this);
        frame.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 10));
        TextView back = Ui.pill(this, "←", 0, Ui.TEXT);
        back.setTextSize(20);
        Glass.apply(back, 20);
        back.setOnClickListener(v -> finish());
        head.addView(back, Ui.margins(this, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 40)), 0, 0, 14, 0));
        head.addView(Ui.text(this, "Звонки", 28, Ui.TEXT, true));
        root.addView(head);

        chips = new LinearLayout(this);
        chips.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 4));
        root.addView(chips);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 24));

        // --- на какой период действуют изменения ---
        LinearLayout scope = card();
        RadioGroup rg = new RadioGroup(this);
        onceRb = new RadioButton(this);
        alwaysRb = new RadioButton(this);
        onceRb.setId(View.generateViewId());
        alwaysRb.setId(View.generateViewId());
        rg.addView(onceRb);
        rg.addView(alwaysRb);
        rg.check(onceRb.getId());
        rg.setOnCheckedChangeListener((g, id) -> fill());
        scope.addView(rg);
        note = Ui.text(this, "", 12, Ui.MUTED, false);
        scope.addView(note, Ui.margins(this, Ui.lp(-2, -2), 4, 6, 0, 0));
        if (dev) body.addView(scope);

        // --- быстрая настройка ---
        LinearLayout q = card();
        q.addView(Ui.text(this, "Быстрая настройка", 16, Ui.TEXT, true));
        q.addView(Ui.text(this, "Задайте длительность урока — все звонки пересчитаются.", 12, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 2, 0, 10));
        LinearLayout f = new LinearLayout(this);
        firstEt = field(f, "Первый урок", "ЧЧ:ММ");
        firstEt.setInputType(InputType.TYPE_NULL);
        firstEt.setFocusable(false);
        firstEt.setOnClickListener(v -> {
            int s = Schedule.timesFor(this, date())[0][0];
            new TimePickerDialog(this, (tp, h, m) -> firstEt.setText(Schedule.hm(h * 60 + m)), s / 60, s % 60, true).show();
        });
        durEt = field(f, "Урок, мин", "40");
        brkEt = field(f, "Перемена, мин", "10");
        q.addView(f);

        LinearLayout presets = new LinearLayout(this);
        for (final int d : new int[]{30, 35, 40, 45}) {
            TextView p = Ui.pill(this, d + " мин", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            p.setOnClickListener(v -> durEt.setText("" + d));
            presets.addView(p, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        q.addView(presets, Ui.margins(this, Ui.lp(-2, -2), 0, 8, 0, 0));
        TextView apply = Ui.pill(this, "Применить", Ui.ACCENT, 0xFFFFFFFF);
        apply.setOnClickListener(v -> applyQuick());
        q.addView(apply, Ui.margins(this, Ui.lp(-1, -2), 0, 14, 0, 0));
        if (dev) body.addView(q, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));

        body.addView(Ui.text(this, dev ? "Время каждого урока — нажмите, чтобы изменить" : "Время каждого урока", 13, Ui.MUTED, true),
                Ui.margins(this, Ui.lp(-2, -2), 6, 16, 0, 8));
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);

        reset = Ui.pill(this, "", 0, 0xFFD64545);
        Glass.apply(reset, 18);
        reset.setOnClickListener(v -> {
            if (once()) Schedule.clearTimesOverride(this, date());
            else Schedule.resetTimes(this);
            changed();
        });
        body.addView(reset, Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));

        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(frame);
        fill();
    }

    @Override protected void onResume() { super.onResume(); if (bg != null) bg.setActive(true); }
    @Override protected void onPause() { if (bg != null) bg.setActive(false); super.onPause(); }

    boolean once() { return onceRb.isChecked(); }
    int week;
    Calendar date() { return Schedule.nextDate(sel, week); }

    /** Звонки, которые сейчас редактируются: на дату или основные. */
    int[][] current() { return once() ? Schedule.timesFor(this, date()) : Schedule.times(this); }

    void save(int[][] t) {
        if (once()) {
            // совпало с основными звонками — разовая замена не нужна
            boolean same = true;
            int[][] base = Schedule.times(this);
            for (int i = 0; i < 8; i++) if (base[i][0] != t[i][0] || base[i][1] != t[i][1]) same = false;
            if (same) Schedule.clearTimesOverride(this, date());
            else Schedule.setTimesOverride(this, date(), t);
        } else Schedule.saveTimes(this, t);
        changed();
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        Glass.apply(c, 22);
        return c;
    }

    EditText field(LinearLayout parent, String label, String hint) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, label, 11, Ui.MUTED, true));
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextSize(16);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.HINT);
        col.addView(e);
        parent.addView(col, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 0, 0, 8, 0));
        return e;
    }

    void fill() {
        Calendar date = date();
        String dl = Schedule.DAY_ACC[sel] + ", " + Schedule.dateLabel(date);

        // выбор дня
        chips.removeAllViews();
        int todayDow = Schedule.dowOf(Calendar.getInstance());
        for (int d = 0; d < 6; d++) {
            final int day = d;
            boolean on = d == sel;
            Calendar dd = Schedule.nextDate(d, week);
            boolean mod = Schedule.hasTimesOverride(this, dd);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            if (on) Glass.apply(chip, 16, Ui.ACCENT, 0.8f); else Glass.apply(chip, 16);
            boolean onAcc = on;
            TextView a = Ui.text(this, Schedule.DAY_SHORT[d] + (mod ? " •" : ""), 13, on && onAcc ? 0xFFFFFFFF : (mod ? 0xFFE07B00 : Ui.TEXT), true);
            TextView n = Ui.text(this, "" + dd.get(Calendar.DAY_OF_MONTH), 11, onAcc ? 0xCCFFFFFF : Ui.MUTED, d == todayDow);
            a.setGravity(Gravity.CENTER);
            n.setGravity(Gravity.CENTER);
            chip.addView(a);
            chip.addView(n);
            chip.setOnClickListener(v -> { sel = day; fill(); });
            chips.addView(chip, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 3, 0, 3, 0));
        }

        onceRb.setText("Только на " + dl);
        alwaysRb.setText("Навсегда (для всех дней)");
        boolean has = Schedule.hasTimesOverride(this, date);
        note.setText(once()
                ? (has ? "Сейчас на эту дату действуют особые звонки. В следующий " + Schedule.DAY_ACC[sel] + " время вернётся как в расписании."
                       : "В следующий " + Schedule.DAY_ACC[sel] + " время уроков вернётся как в основном расписании.")
                : "Изменит основные звонки: так будет в каждый день, пока не поменяете снова.");
        reset.setText(once() ? "Вернуть обычные звонки на " + Schedule.dateLabel(date) : "Вернуть исходные звонки (как на фото)");
        reset.setVisibility(!dev || (once() && !has) ? View.GONE : View.VISIBLE);

        int[][] t = current();
        firstEt.setText(Schedule.hm(t[0][0]));
        durEt.setText("" + (t[1][1] - t[1][0]));
        brkEt.setText("" + Math.max(0, t[2][0] - t[1][1]));

        rows.removeAllViews();
        for (int i = 0; i < 8; i++) {
            final int n = i;
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            Glass.apply(r, 20);
            TextView num = Ui.text(this, "" + i, 15, 0xFFFFFFFF, true);
            num.setGravity(Gravity.CENTER);
            num.setBackground(Ui.round(this, Ui.ACCENT, 12));
            r.addView(num, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
            r.addView(Ui.text(this, Schedule.hm(t[i][0]) + " – " + Schedule.hm(t[i][1]), 17, Ui.TEXT, true),
                    Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 14, 0, 0, 0));
            r.addView(Ui.text(this, (t[i][1] - t[i][0]) + " мин", 12, Ui.MUTED, false));
            if (dev) r.setOnClickListener(v -> editRow(n));
            rows.addView(r, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 6));
        }
    }

    void editRow(final int n) {
        if (!dev) return;
        final int[][] t = current();
        Toast.makeText(this, "Выберите начало, затем конец урока " + n, Toast.LENGTH_SHORT).show();
        new TimePickerDialog(this, (tp, h, m) -> {
            final int s = h * 60 + m;
            new TimePickerDialog(this, (tp2, h2, m2) -> {
                int e = h2 * 60 + m2;
                if (e <= s) { Toast.makeText(this, "Конец должен быть позже начала", Toast.LENGTH_SHORT).show(); return; }
                t[n][0] = s; t[n][1] = e;
                save(t);
            }, Math.min(23, t[n][1] / 60), t[n][1] % 60, true).show();
        }, t[n][0] / 60, t[n][0] % 60, true).show();
    }

    void applyQuick() {
        if (!dev) return;
        try {
            String[] p = firstEt.getText().toString().split(":");
            int first = Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
            int dur = Integer.parseInt(durEt.getText().toString().trim());
            int brk = Integer.parseInt(brkEt.getText().toString().trim());
            if (dur < 5 || dur > 120 || brk < 0 || first + 8 * dur + 7 * brk >= 24 * 60) throw new Exception();
            int[][] t = new int[8][2];
            for (int i = 0; i < 8; i++) { t[i][0] = first + i * (dur + brk); t[i][1] = t[i][0] + dur; }
            save(t);
            Toast.makeText(this, once() ? "Звонки изменены на " + Schedule.dateLabel(date()) : "Звонки обновлены", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Проверьте значения (урок 5–120 мин, всё в пределах суток)", Toast.LENGTH_LONG).show();
        }
    }

    void changed() {
        ScheduleWidget.updateAll(this);
        fill();
    }
}
