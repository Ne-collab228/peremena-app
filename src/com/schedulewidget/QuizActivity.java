package com.schedulewidget;

import android.app.Activity;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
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
    String sid;                               // ключ результатов: id теста, для варианта — id + "#" + номер варианта
    int variant;                              // выбранный вариант; 0 — обычный тест или вариант ещё не выбран
    List<Extras.Q> qs = new ArrayList<>();   // вопросы в текущем порядке прохождения
    int pos;                                  // номер текущего вопроса; == qs.size() — показан итог
    int[] chosen;                             // выбранный вариант по каждому вопросу, -1 — не отвечено
    LinearLayout root;
    LiquidBg bg;
    Extras.Item item;
    ValueAnimator counter;   // счётчик итога: отменяется при закрытии экрана
    int lastShown;   // сколько вопросов было на полоске прогресса: от этого значения она плавно едет дальше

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
        variant = b != null ? b.getInt("v", 0) : getIntent().getIntExtra("v", 0);
        if (item != null && !Extras.variants(item).contains(variant)) variant = 0;
        sid = sidOf(id, variant);
        load();
        show();
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putInt("v", variant); }   // поворот экрана не возвращает к выбору варианта
    @Override protected void onResume() { super.onResume(); if (bg != null) bg.setActive(true); }
    @Override protected void onDestroy() { if (counter != null) counter.cancel(); super.onDestroy(); }
    @Override protected void onPause() { if (bg != null) bg.setActive(false); super.onPause(); }

    // ---------- состояние: хранится на телефоне, тест проходится один раз ----------
    static android.content.SharedPreferences sp(android.content.Context c) { return c.getSharedPreferences("quiz", MODE_PRIVATE); }

    static String sidOf(String id, int v) { return v > 0 ? id + "#" + v : id; }

    /** {отвечено, всего, верно}; всего 0 — теста нет. Для теста с вариантами — сумма по всем вариантам. */
    static int[] progress(android.content.Context c, Extras.Item it) {
        List<Integer> vs = Extras.variants(it);
        if (vs.isEmpty()) return progress(c, it, 0);
        int[] sum = new int[3];
        for (int v : vs) { int[] p = progress(c, it, v); for (int i = 0; i < 3; i++) sum[i] += p[i]; }
        return sum;
    }

    /** Прогресс одного варианта (v == 0 — обычный тест). */
    static int[] progress(android.content.Context c, Extras.Item it, int v) {
        List<Extras.Q> all = Extras.quiz(it, v);
        if (all.isEmpty()) return new int[]{0, 0, 0};
        String sid = sidOf(it.id, v);
        int[] ord = parse(sp(c).getString("o_" + sid, ""), all.size()), ch = parse(sp(c).getString("c_" + sid, ""), all.size());
        if (ord == null || ch == null) return new int[]{0, all.size(), 0};
        for (int o : ord) if (o < 0 || o >= all.size()) return new int[]{0, all.size(), 0};
        int ans = 0, right = 0;
        for (int i = 0; i < ch.length; i++) if (ch[i] >= 0) { ans++; if (ch[i] == all.get(ord[i]).correct) right++; }
        return new int[]{ans, all.size(), right};
    }

    /** Тест пройден; для теста с вариантами — пройден хотя бы один вариант (для напоминаний этого достаточно). */
    static boolean done(android.content.Context c, Extras.Item it) {
        List<Integer> vs = Extras.variants(it);
        if (vs.isEmpty()) return doneV(c, it, 0);
        for (int v : vs) if (doneV(c, it, v)) return true;
        return false;
    }

    static boolean doneV(android.content.Context c, Extras.Item it, int v) {
        int[] p = progress(c, it, v);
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
        if (variant == 0 && !Extras.variants(item).isEmpty()) return;   // сначала выбор варианта
        List<Extras.Q> all = Extras.quiz(item, variant);
        if (all.isEmpty()) return;
        int[] ord = parse(sp(this).getString("o_" + sid, ""), all.size()), ch = parse(sp(this).getString("c_" + sid, ""), all.size());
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
            sp(this).edit().putString("o_" + sid, join(ord)).putString("c_" + sid, join(ch)).apply();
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
            int hash = tid.indexOf('#');
            if (hash >= 0) tid = tid.substring(0, hash);
            if (Extras.byId(this, tid) == null) e.remove(k);
        }
        e.apply();
    }

    void saveAnswers() { sp(this).edit().putString("c_" + sid, join(chosen)).apply(); }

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
        if (item != null && variant == 0 && !Extras.variants(item).isEmpty()) { showVariants(); return; }
        if (item == null || qs.isEmpty()) {
            header("🎯 Подготовка");
            root.addView(Ui.text(this, "Тест недоступен: контрольная уже прошла или тест удалён", 15, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 20, 20, 20, 0));
            return;
        }
        if (pos >= qs.size()) showResult(); else showQuestion();
    }

    /** Выбор варианта: у каждого свои вопросы и свой результат, пройти можно все. */
    void showVariants() {
        header("🎯 " + (item.title.isEmpty() ? "Подготовка" : item.title));
        root.addView(Ui.text(this, sub(), 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 4));
        root.addView(Ui.text(this, "Выбери вариант. Вопросы в вариантах разные, результат у каждого свой.", 14, Ui.TEXT, false), Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 12));
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 24));
        for (final int v : Extras.variants(item)) {
            int[] p = progress(this, item, v);
            String st = p[0] == p[1] && p[1] > 0 ? "✅ пройден: " + p[2] + " из " + p[1] : p[0] > 0 ? "▶ продолжить (" + p[0] + "/" + p[1] + ")" : p[1] + " вопросов";
            TextView c = Ui.text(this, "Вариант " + v + "\n" + st, 17, Ui.TEXT, true);
            c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            Glass.apply(c, 18);
            c.setOnClickListener(x -> openVariant(v));
            body.addView(c, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 10));
        }
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        Anim.stagger(body);
    }

    void openVariant(int v) {
        variant = v;
        sid = sidOf(id, v);
        lastShown = 0;
        load();
        show();
    }

    void showQuestion() {
        header("🎯 " + (item.title.isEmpty() ? "Подготовка" : item.title) + (variant > 0 ? " · вариант " + variant : ""));
        final Extras.Q q = qs.get(pos);
        final TextView subT = Ui.text(this, sub(), 12, Ui.MUTED, false), cntT = Ui.text(this, "Вопрос " + (pos + 1) + " из " + qs.size(), 13, Ui.ACCENT_TEXT, true);
        root.addView(subT, Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 4));
        root.addView(cntT, Ui.margins(this, Ui.lp(-2, -2), 20, 0, 20, 6));
        progressBar();
        Anim.slideIn(subT, 1);
        Anim.slideIn(cntT, 1);
        final ScrollView sv = new ScrollView(this);
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 24));
        TextView qt = Ui.text(this, q.q, 19, Ui.TEXT, true);
        qt.setLineSpacing(0, 1.15f);
        body.addView(qt, Ui.margins(this, Ui.lp(-1, -2), 4, 0, 4, 16));
        final TextView[] cards = new TextView[q.opts.length];
        final TextView next = Ui.pill(this, pos + 1 < qs.size() ? "Дальше →" : "Результат", Ui.ACCENT, 0xFFFFFFFF);
        next.setVisibility(android.view.View.GONE);
        next.setOnClickListener(v -> {
            next.setClickable(false);
            float dx = -40 * getResources().getDisplayMetrics().density;
            sv.animate().translationX(dx).alpha(0f).setDuration(140).setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                if (isFinishing() || isDestroyed()) return;
                pos++;
                show();
            }).start();
        });
        Anim.press(next);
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
                reveal(cards, q, idx, true);
                showNext(next);
            });
            body.addView(c, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 10));
        }
        body.addView(next, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        if (chosen[pos] >= 0) { reveal(cards, q, chosen[pos], false); next.setVisibility(View.VISIBLE); next.setAlpha(1f); }   // уже отвечено (после поворота экрана): без анимации
        else Anim.stagger(body);   // вопрос и варианты по очереди выезжают снизу
    }

    /** Кнопка «Дальше» мягко выезжает снизу. */
    void showNext(TextView next) {
        next.setVisibility(View.VISIBLE);
        next.setAlpha(0f);
        next.setTranslationY(16 * getResources().getDisplayMetrics().density);
        next.animate().alpha(1f).translationY(0f).setStartDelay(180).setDuration(380).setInterpolator(Glass.spring(0.7f)).start();
    }

    /** Тонкая полоска прогресса: заполняется пружиной до номера текущего вопроса. */
    void progressBar() {
        FrameLayout track = new FrameLayout(this);
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(Ui.dp(this, 3));
        tg.setColor(Glass.withAlpha(Ui.MUTED, 0.25f));
        track.setBackground(tg);
        final View fill = new View(this);
        GradientDrawable fg = new GradientDrawable();
        fg.setCornerRadius(Ui.dp(this, 3));
        fg.setColor(Ui.ACCENT);
        fill.setBackground(fg);
        track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
        root.addView(track, Ui.margins(this, Ui.lp(-1, Ui.dp(this, 5)), 20, 0, 20, 10));
        final int n = Math.max(1, qs.size());
        fill.setPivotX(0f);
        fill.setScaleX(Math.max(0.02f, (float) Math.max(0, lastShown) / n));
        fill.animate().scaleX(Math.max(0.02f, (float) (pos + 1) / n)).setStartDelay(60).setDuration(520).setInterpolator(Glass.spring(0.7f)).start();
        lastShown = pos + 1;
    }

    /** Подсветить верный вариант зелёным, а неверный выбранный — красным; animate — «пружинка» верному и тряска неверному. */
    void reveal(TextView[] cards, Extras.Q q, int picked, boolean animate) {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < cards.length; i++) {
            final TextView c = cards[i];
            c.setClickable(false);
            if (i == q.correct) {
                Glass.apply(c, 18, OK, 0.55f);
                c.setText("✓  " + q.opts[i]);
                if (animate) c.animate().scaleX(1.04f).scaleY(1.04f).setStartDelay(0).setDuration(130).setInterpolator(new DecelerateInterpolator()).withEndAction(() ->
                        c.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(420).setInterpolator(Glass.spring(0.5f)).start()).start();
            } else if (i == picked) {
                Glass.apply(c, 18, BAD, 0.55f);
                c.setText("✗  " + q.opts[i]);
                if (animate) ObjectAnimator.ofFloat(c, "translationX", 0, -12 * d, 10 * d, -6 * d, 4 * d, 0).setDuration(380).start();
            } else if (animate) c.animate().alpha(0.55f).setStartDelay(0).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
            else c.setAlpha(0.55f);
        }
    }

    void showResult() {
        header("🎯 Результат" + (variant > 0 ? " · вариант " + variant : ""));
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
        final TextView big = Ui.text(this, "0 из " + qs.size(), 34, pct >= 80 ? OK : pct >= 50 ? Ui.ACCENT_TEXT : BAD, true);
        final int total = qs.size();
        counter = ValueAnimator.ofInt(0, right);
        final ValueAnimator cnt = counter;
        cnt.setDuration(Math.max(300, 160 * right)).setInterpolator(new DecelerateInterpolator(1.6f));
        cnt.setStartDelay(250);
        cnt.addUpdateListener(an -> big.setText(an.getAnimatedValue() + " из " + total));
        cnt.start();
        big.setText("0 из " + total);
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
        if (variant > 0) {
            body.addView(Ui.text(this, "✅ Вариант " + variant + " пройден. Заново его проходить не нужно: перечитай материалы по ошибкам или возьми другой вариант.", 13, Ui.MUTED, false), Ui.margins(this, Ui.lp(-1, -2), 4, 12, 4, 0));
            TextView other = Ui.pill(this, "Другие варианты", Ui.ACCENT, 0xFFFFFFFF);
            Anim.press(other);
            other.setOnClickListener(x -> openVariant(0));
            body.addView(other, Ui.margins(this, Ui.lp(-1, -2), 0, 14, 0, 0));
        } else
        body.addView(Ui.text(this, "✅ Тест пройден. Второй раз его проходить не нужно: лучше перечитай материалы по ошибкам.", 13, Ui.MUTED, false), Ui.margins(this, Ui.lp(-1, -2), 4, 12, 4, 0));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        Anim.stagger(body);
    }
}
