package com.schedulewidget;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Вкладка «Настройки»: раздел «Оформление» (тема, текст, запуск, сброс) и сворачиваемые разделы. */
class SettingsUi {

    // ==================== сворачиваемые разделы ====================

    /**
     * Берёт всё, что добавлено в list начиная с индекса start, делит на разделы по заголовкам addSection
     * (view с тегом "sec"), сортирует по важности (частое — вверху, редкое — внизу) и делает заголовки
     * сворачиваемыми. view с тегом "tail" всегда остаётся в самом низу отдельным блоком.
     * Работает с любыми карточками, в том числе добавленными позже другими методами.
     */
    static void organize(final Context c, final LinearLayout list, int start) {
        List<List<View>> secs = new ArrayList<>();
        List<View> cur = null;
        for (int i = start; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            if (cur == null || "sec".equals(v.getTag()) || "tail".equals(v.getTag())) { cur = new ArrayList<>(); secs.add(cur); }
            cur.add(v);
        }
        while (list.getChildCount() > start) list.removeViewAt(start);
        Collections.sort(secs, new Comparator<List<View>>() {        // сортировка устойчивая
            @Override public int compare(List<View> a, List<View> b) { return prio(a) - prio(b); }
        });
        for (List<View> sec : secs) {
            for (View v : sec) list.addView(v);
            if ("sec".equals(sec.get(0).getTag()) && sec.size() > 1) wireFold(c, sec);
        }
    }

    static String title(List<View> sec) {
        return "sec".equals(sec.get(0).getTag()) ? ((TextView) sec.get(0)).getText().toString() : "";
    }

    static int prio(List<View> sec) {
        if ("tail".equals(sec.get(0).getTag())) return 99;
        return prio(title(sec));
    }

    /** Меньше — выше. Заголовки в addSection приходят в верхнем регистре, поэтому сравниваем в нижнем. */
    static int prio(String t) {
        String s = t.toLowerCase(new java.util.Locale("ru")).replace("▸  ", "").replace("▾  ", "");
        if (s.isEmpty()) return 40;
        if (s.contains("стиль интерфейса")) return 0;
        if (s.contains("оформлен")) return 1;
        if (s.contains("напоминан")) return 10;
        if (s.contains("замен") || s.contains("ведомл")) return 11;
        if (s.contains("виджет")) return 20;
        if (s.equals("расписание")) return 30;
        if (s.contains("контрол") || s.contains("дедлайн") || s.contains("каникул") || s.contains("отсчёт")) return 35;
        if (s.contains("общее расписание")) return 60;
        if (s.contains("дневник")) return 70;
        if (s.contains("обновлен")) return 90;
        if (s.contains("разработчик")) return 95;
        return 40;
    }

    static void wireFold(final Context c, final List<View> sec) {
        final TextView head = (TextView) sec.get(0);
        final String t = head.getText().toString();
        final String key = "fold_" + t;
        boolean defFold = prio(t) >= 90;
        final boolean[] folded = {AppStyle.sp(c).getBoolean(key, defFold)};
        final Runnable apply = new Runnable() {
            @Override public void run() {
                head.setText((folded[0] ? "▸  " : "▾  ") + t);
                for (int i = 1; i < sec.size(); i++) sec.get(i).setVisibility(folded[0] ? View.GONE : View.VISIBLE);
            }
        };
        apply.run();
        head.setOnClickListener(v -> {
            folded[0] = !folded[0];
            AppStyle.sp(c).edit().putBoolean(key, folded[0]).apply();
            apply.run();
        });
    }

    // ==================== раздел «Оформление» ====================

    static TextView hint(Context c, String s) {
        return Ui.text(c, s, 11, Ui.MUTED, false);
    }

    static TextView label(Context c, String s, float topDp) {
        TextView t = Ui.text(c, s, 15, Ui.TEXT, true);
        t.setLayoutParams(Ui.margins(c, Ui.lp(-2, -2), 0, topDp, 0, 0));
        return t;
    }

    static TextView choice(Context c, String s, boolean on) {
        return Ui.pill(c, s, on ? Ui.ACCENT : Ui.CARD_RUN, on ? 0xFFFFFFFF : Ui.ACCENT_TEXT);
    }

    /** Светлая/тёмная/как в системе, размер текста, запуск, сброс. Стиль выбирается сеткой выше (addInterfaceStyle). */
    static void appearance(final MainActivity a) {
        a.addSection("Оформление приложения");
        LinearLayout card = a.card();

        // ----- светлая / тёмная -----
        boolean fixed = Ui.forcedDark(Ui.style(a)) || Ui.forcedLight(Ui.style(a));
        card.addView(Ui.text(a, "Светлая или тёмная", 15, Ui.TEXT, true));
        card.addView(hint(a, fixed ? "У выбранного стиля тема фиксирована. Выберите другой стиль, чтобы переключать." : "Работает для стилей, у которых есть обе версии."));
        LinearLayout modes = new LinearLayout(a);
        String[] mn = {"Как в системе", "Светлая", "Тёмная"};
        for (int m = 0; m < 3; m++) {
            final int mode = m;
            TextView p = choice(a, mn[m], Ui.mode(a) == m);
            if (fixed) p.setAlpha(0.45f);
            p.setOnClickListener(v -> {
                if (Ui.forcedDark(Ui.style(a)) || Ui.forcedLight(Ui.style(a))) {
                    android.widget.Toast.makeText(a, "У этого стиля тема фиксирована", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if (Ui.mode(a) != mode) { Ui.setMode(a, mode); Anim.recreateFade(a); }
            });
            modes.addView(p, Ui.margins(a, new LinearLayout.LayoutParams(0, -2, 1), m == 0 ? 0 : 3, 0, m == 2 ? 0 : 3, 0));
        }
        card.addView(modes, Ui.margins(a, Ui.lp(-1, -2), 0, 8, 0, 0));

        // ----- размер текста -----
        int sc = AppStyle.scale(a);
        final TextView tv = label(a, "Размер текста · " + sc + "%", 16);
        card.addView(tv);
        card.addView(hint(a, "Размер подписей во всём приложении. Виджеты настраиваются отдельно."));
        SeekBar sb = new SeekBar(a);
        sb.setMax(AppStyle.SCALE_MAX - AppStyle.SCALE_MIN);
        sb.setProgress(sc - AppStyle.SCALE_MIN);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) {
                tv.setText("Размер текста · " + (p + AppStyle.SCALE_MIN) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) {
                int v = b.getProgress() + AppStyle.SCALE_MIN;
                if (v != AppStyle.scale(a)) { AppStyle.putScale(a, v); Anim.recreateFade(a); }
            }
        });
        card.addView(sb, Ui.margins(a, Ui.lp(-1, -2), 0, 2, 0, 0));

        // ----- старт -----
        card.addView(label(a, "При запуске открывать", 14));
        LinearLayout tabRow = new LinearLayout(a);
        String[] tabs = {"📅 Расписание", "⚙ Настройки"};
        for (int i = 0; i < 2; i++) {
            final int t = i;
            TextView p = choice(a, tabs[i], AppStyle.startTab(a) == i);
            p.setOnClickListener(v -> { AppStyle.putStartTab(a, t); a.render(); });
            tabRow.addView(p, Ui.margins(a, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        card.addView(tabRow, Ui.margins(a, Ui.lp(-2, -2), 0, 6, 0, 0));

        card.addView(label(a, "Стартовый день", 14));
        card.addView(hint(a, "Какой день открывается первым на вкладке «Расписание»."));
        LinearLayout dayRow = new LinearLayout(a);
        for (int i = 0; i < 7; i++) {
            final int d = i;
            TextView p = choice(a, i == 0 ? "Сегодня" : Schedule.DAY_SHORT[i - 1], AppStyle.startDay(a) == i);
            p.setOnClickListener(v -> { AppStyle.putStartDay(a, d); a.render(); });
            dayRow.addView(p, Ui.margins(a, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        HorizontalScrollView hd = new HorizontalScrollView(a);
        hd.setHorizontalScrollBarEnabled(false);
        hd.addView(dayRow);
        card.addView(hd, Ui.margins(a, Ui.lp(-1, -2), 0, 6, 0, 0));

        // ----- сброс -----
        TextView reset = Ui.pill(a, "↺ Сбросить оформление к стандартному", Ui.CARD_RUN, 0xFFD64545);
        reset.setOnClickListener(v -> new AlertDialog.Builder(a, Ui.dialogTheme())
                .setTitle("Сбросить оформление?")
                .setMessage("Стиль (Стекло), тема, размер текста и стартовый экран вернутся к стандартным. Виджеты и расписание не изменятся.")
                .setPositiveButton("Сбросить", (d, w) -> { AppStyle.reset(a); Anim.recreateFade(a); })
                .setNegativeButton("Отмена", null)
                .show());
        card.addView(reset, Ui.margins(a, Ui.lp(-1, -2), 0, 16, 0, 0));
        a.list.addView(card);
    }
}
