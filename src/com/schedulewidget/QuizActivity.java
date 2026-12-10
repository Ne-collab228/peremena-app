package com.schedulewidget;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** «Подготовка к контрольной»: тест из вопросов с вариантами ответа. Вопрос → выбор → сразу видно верный → итог и разбор ошибок. */
public class QuizActivity extends Activity {
    static final int OK = 0xFF2E9E5B, BAD = 0xFFD64545;

    String id;
    List<Extras.Q> qs = new ArrayList<>();   // вопросы в текущем порядке прохождения
    int pos;                                  // номер текущего вопроса; == qs.size() — показан итог
    int[] chosen;                             // выбранный вариант по каждому вопросу, -1 — не отвечено
    LinearLayout root;
    LiquidBg bg;
    Extras.Item item;

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        id = getIntent().getStringExtra("id");
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        bg = new LiquidBg(this);
        frame.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        item = id == null ? null : Extras.byId(this, id);
        load();
        show();
    }

    @Override protected void onResume() { super.onResume(); if (bg != null) bg.setActive(true); }
    @Override protected void onPause() { if (bg != null) bg.setActive(false); super.onPause(); }

    // ---------- состояние: хранится на телефоне, тест проходится один раз ----------
    static android.content.SharedPreferences sp(android.content.Context c) { return c.getSharedPreferences("quiz", MODE_PRIVATE); }

    /** {отвечено, всего, верно}; всего 0 — теста нет. */
    static int[] progress(android.content.Context c, Extras.Item it) {
        List<Extras.Q> all = Extras.quiz(it);
        if (all.isEmpty()) return new int[]{0, 0, 0};
        int[] ord = parse(sp(c).getString("o_" + it.id, ""), all.size()), ch = parse(sp(c).getString("c_" + it.id, ""), all.size());
        if (ord == null || ch == null) return new int[]{0, all.size(), 0};
        for (int o : ord) if (o < 0 || o >= all.size()) return new int[]{0, all.size(), 0};
        int ans = 0, right = 0;
        for (int i = 0; i < ch.length; i++) if (ch[i] >= 0) { ans++; if (ch[i] == all.get(ord[i]).correct) right++; }
        return new int[]{ans, all.size(), right};
    }

    static boolean done(android.content.Context c, Extras.Item it) {
        int[] p = progress(c, it);
        return p[1] > 0 && p[0] == p[1];
    }

    /** Разбор «1,0,2»; null, если длина не совпадает или числа вне границ (значит вопросы изменились). */
    static int[] parse(String s, int n) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split(",");
        if (p.length != n) return null;
        int[] r = new int[n];
        try { for (int i = 0; i < n; i++) { r[i] = Integer.parseInt(p[i]); if (r[i] < -1 || r[i] >= 100) return null; } }
        catch (NumberFormatException e) { return null; }
        return r;
    }

    static String join(int[] a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]);
        return b.toString();
    }

    /** Загрузить сохранённый порядок и ответы или начать новый (вопросы перемешиваются один раз и запоминаются). */
    void load() {
        qs = new ArrayList<>();
        if (item == null) return;
        List<Extras.Q> all = Extras.quiz(item);
        if (all.isEmpty()) return;
        int[] ord = parse(sp(this).getString("o_" + id, ""), all.size()), ch = parse(sp(this).getString("c_" + id, ""), all.size());
        boolean ok = ord != null && ch != null;
        if (ok) for (int o : ord) if (o < 0 || o >= all.size()) ok = false;
        if (!ok) {
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) idx.add(i);
            Collections.shuffle(idx);
            ord = new int[all.size()];
            for (int i = 0; i < ord.length; i++) ord[i] = idx.get(i);
            ch = new int[all.size()];
            java.util.Arrays.fill(ch, -1);
            sp(this).edit().putString("o_" + id, join(ord)).putString("c_" + id, join(ch)).apply();
        }
        for (int o : ord) qs.add(all.get(o));
        chosen = ch;
        pos = 0;
        while (pos < chosen.length && chosen[pos] >= 0) pos++;   // продолжить с первого без ответа
        // чистка: результаты тестов, которых уже нет
        if (Extras.active(this).isEmpty()) return;   // список ещё не скачан или пуст: результаты не трогаем, иначе тест можно было бы пройти заново
        android.content.SharedPreferences.Editor e = sp(this).edit();
        for (String k : new ArrayList<>(sp(this).getAll().keySet())) {
            String tid = k.length() > 2 ? k.substring(2) : "";
            if (Extras.byId(this, tid) == null) e.remove(k);
        }
        e.apply();
    }

    void saveAnswers() { sp(this).edit().putString("c_" + id, join(chosen)).apply(); }

    void header(String title) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 10));
        TextView back = Ui.pill(this, "←", 0, Ui.TEXT);
        back.setTextSize(20);
        Glass.apply(back, 20);
        back.setOnClickListener(v -> finish());
        head.addView(back, Ui.margins(this, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 40)), 0, 0, 14, 0));
        head.addView(Ui.text(this, title, 20, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head);
    }

    /** «Математика · до контрольной 3 дня» (или «сегодня» / «прошла»). */
    String sub() {
        if (item.practice) return item.subject + " · проверка знаний";
        int today = Schedule.dkey(Calendar.getInstance());
        String when;
        if (item.date == today) when = "контрольная сегодня";
        else if (item.date < today) when = "контрольная прошла";
        else {
            long d = Math.round((Deadline.cal(item.date).getTimeInMillis() - Deadline.cal(today).getTimeInMillis()) / 86400000.0);
            when = "до контрольной " + Deadline.days((int) d);
        }
        return item.subject + " · " + when;
    }

    void show() {
        root.removeAllViews();
        if (item == null || qs.isEmpty()) {
            header("🎯 Подготовка");
            root.addView(Ui.text(this, "Тест недоступен: контрольная уже прошла или тест удалён", 15, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 20, 20, 20, 0));
            return;
        }
        if (pos >= qs.size()) showResult(); else showQuestion();
    }

    void showQuestion() {
        header("🎯 " + (item.title.isEmpty() ? "Подготовка" : item.title));
        final Extras.Q q = qs.get(pos);
        root.addView(Ui.text(this, sub(), 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 4));
        root.addView(Ui.text(this, "Вопрос " + (pos + 1) + " из " + qs.size(), 13, Ui.ACCENT_TEXT, true), Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 8));
        ScrollView sv = new ScrollView(this);
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 24));
        TextView qt = Ui.text(this, q.q, 19, Ui.TEXT, true);
        qt.setLineSpacing(0, 1.15f);
        body.addView(qt, Ui.margins(this, Ui.lp(-1, -2), 4, 0, 4, 16));
        final TextView[] cards = new TextView[q.opts.length];
        final TextView next = Ui.pill(this, pos + 1 < qs.size() ? "Дальше →" : "Результат", Ui.ACCENT, 0xFFFFFFFF);
        next.setVisibility(android.view.View.GONE);
        next.setOnClickListener(v -> { pos++; show(); });
        for (int i = 0; i < q.opts.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, q.opts[i], 16, Ui.TEXT, false);
            c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            Glass.apply(c, 18);
            cards[i] = c;
            c.setOnClickListener(v -> {
                if (chosen[pos] >= 0) return;   // ответ уже дан
                chosen[pos] = idx;
                saveAnswers();
                reveal(cards, q, idx);
                next.setVisibility(android.view.View.VISIBLE);
            });
            body.addView(c, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 10));
        }
        if (chosen[pos] >= 0) { reveal(cards, q, chosen[pos]); next.setVisibility(android.view.View.VISIBLE); }   // после поворота экрана
        body.addView(next, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    /** Подсветить верный вариант зелёным, а неверный выбранный — красным. */
    void reveal(TextView[] cards, Extras.Q q, int picked) {
        for (int i = 0; i < cards.length; i++) {
            if (i == q.correct) { Glass.apply(cards[i], 18, OK, 0.55f); cards[i].setText("✓  " + q.opts[i]); }
            else if (i == picked) { Glass.apply(cards[i], 18, BAD, 0.55f); cards[i].setText("✗  " + q.opts[i]); }
            else cards[i].setAlpha(0.55f);
            cards[i].setClickable(false);
        }
    }

    void showResult() {
        header("🎯 Результат");
        int right = 0;
        List<Extras.Q> wrong = new ArrayList<>();
        for (int i = 0; i < qs.size(); i++) {
            if (chosen[i] == qs.get(i).correct) right++; else wrong.add(qs.get(i));
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 32));
        int pct = Math.round(100f * right / qs.size());
        String verdict = pct == 100 ? "Отлично, ошибок нет!" : pct >= 80 ? "Хорошо, осталось повторить немного" : pct >= 50 ? "Неплохо, но есть что повторить" : "Стоит ещё подготовиться";
        TextView big = Ui.text(this, right + " из " + qs.size(), 34, pct >= 80 ? OK : pct >= 50 ? Ui.ACCENT_TEXT : BAD, true);
        body.addView(big, Ui.margins(this, Ui.lp(-2, -2), 4, 4, 0, 0));
        body.addView(Ui.text(this, verdict + " · " + sub(), 14, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 4, 2, 4, 16));
        if (!wrong.isEmpty()) {
            body.addView(Ui.text(this, "Над чем ошибся", 16, Ui.TEXT, true), Ui.margins(this, Ui.lp(-2, -2), 4, 0, 0, 8));
            for (Extras.Q q : wrong) {
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
                Glass.apply(card, 18);
                card.addView(Ui.text(this, q.q, 15, Ui.TEXT, true));
                card.addView(Ui.text(this, "✓ " + q.opts[q.correct], 14, OK, true), Ui.margins(this, Ui.lp(-2, -2), 0, 6, 0, 0));
                body.addView(card, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8));
            }
        }
        body.addView(Ui.text(this, "✅ Тест пройден. Второй раз его проходить не нужно: лучше перечитай материалы по ошибкам.", 13, Ui.MUTED, false), Ui.margins(this, Ui.lp(-1, -2), 4, 12, 4, 0));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    }
}
