package com.schedulewidget;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/** Доп. материалы по предмету: список и чтение выбранного текста на весь экран. */
public class ExtrasActivity extends Activity {
    String subject;
    String openId;       // id читаемого материала; null — виден список
    float readSize = 18;
    LinearLayout root;
    LiquidBg bg;

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        subject = getIntent().getStringExtra("subject");
        if (subject == null) subject = "";
        if (b != null) { openId = b.getString("open"); readSize = b.getFloat("size", 18); }
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        bg = new LiquidBg(this);
        frame.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        show();
    }

    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        if (openId != null) o.putString("open", openId);
        o.putFloat("size", readSize);
    }

    @Override protected void onResume() { super.onResume(); if (bg != null) bg.setActive(true); if (openId == null) show(); }
    @Override protected void onPause() { if (bg != null) bg.setActive(false); super.onPause(); }

    @Override public void onBackPressed() {
        if (openId != null) { openId = null; show(); } else super.onBackPressed();
    }

    void header(String title, final Runnable onBack) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 10));
        TextView back = Ui.pill(this, "←", 0, Ui.TEXT);
        back.setTextSize(20);
        Glass.apply(back, 20);
        back.setOnClickListener(v -> onBack.run());
        head.addView(back, Ui.margins(this, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 40)), 0, 0, 14, 0));
        TextView t = Ui.text(this, title, 22, Ui.TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head);
    }

    void show() {
        root.removeAllViews();
        Extras.Item open = openId == null ? null : Extras.byId(this, openId);
        if (open == null) { openId = null; showList(); } else showReader(open);
    }

    void showList() {
        header("📚 " + subject, this::finish);
        List<Extras.Item> l = Extras.materials(this, subject, getIntent().getIntExtra("date", 0));
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 24));
        if (l.isEmpty()) {
            body.addView(Ui.text(this, "Материалов по этому предмету сейчас нет", 15, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 4, 20, 0, 0));
        }
        final boolean dev = DevMode.on(this) && Sync.isAuthor(this);
        for (final Extras.Item it : l) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            Glass.apply(card, 20);
            card.addView(Ui.text(this, it.title.isEmpty() ? "Без названия" : it.title, 17, Ui.TEXT, true));
            String prev = Extras.splitAnswers(it.text)[0].replace('\n', ' ');
            if (prev.length() > 110) prev = prev.substring(0, 110) + "…";
            if (!prev.isEmpty()) card.addView(Ui.text(this, prev, 13, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
            card.addView(Ui.text(this, "Доступно до " + until(it.exp), 11, Ui.ACCENT_TEXT, true), Ui.margins(this, Ui.lp(-2, -2), 0, 6, 0, 0));
            card.setOnClickListener(v -> { openId = it.id; show(); });
            if (dev) card.setOnLongClickListener(v -> {
                new android.app.AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Удалить материал?").setMessage(it.title)
                        .setPositiveButton("Удалить", (d, w) -> {
                            Extras.remove(this, it.id);
                            final android.content.Context app = getApplicationContext();
                            new Thread(() -> {
                                final String res = Sync.publishExtras(app);
                                runOnUiThread(() -> android.widget.Toast.makeText(this, res, android.widget.Toast.LENGTH_LONG).show());
                            }).start();
                            show();
                        }).setNegativeButton("Отмена", null).show();
                return true;
            });
            body.addView(card, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 10));
        }
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    void showReader(final Extras.Item it) {
        header(it.title.isEmpty() ? subject : it.title, () -> { openId = null; show(); });
        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        tools.addView(Ui.text(this, subject + " · до " + until(it.exp), 12, Ui.MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        final String[] parts = Extras.splitAnswers(it.text);
        final TextView txt = Ui.text(this, parts[0], readSize, Ui.TEXT, false);
        final TextView ans = Ui.text(this, parts[1], readSize, Ui.TEXT, false);
        TextView minus = Ui.pill(this, "A−", 0, Ui.ACCENT_TEXT), plus = Ui.pill(this, "A+", 0, Ui.ACCENT_TEXT);
        minus.setOnClickListener(v -> { readSize = Math.max(12, readSize - 2); txt.setTextSize(readSize * Ui.SCALE); ans.setTextSize(readSize * Ui.SCALE); });
        plus.setOnClickListener(v -> { readSize = Math.min(34, readSize + 2); txt.setTextSize(readSize * Ui.SCALE); ans.setTextSize(readSize * Ui.SCALE); });
        tools.addView(minus, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 6, 0));
        tools.addView(plus);
        root.addView(tools);
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 40));
        txt.setLineSpacing(0, 1.25f);
        txt.setTextIsSelectable(true);
        body.addView(txt);
        if (!parts[1].isEmpty()) {   // ответы прячем: сначала решаешь сам
            ans.setLineSpacing(0, 1.25f);
            ans.setTextIsSelectable(true);
            ans.setVisibility(View.GONE);
            final TextView show = Ui.pill(this, "👁 Показать ответы", Ui.ACCENT, 0xFFFFFFFF);
            show.setOnClickListener(v -> { show.setVisibility(View.GONE); ans.setVisibility(View.VISIBLE); });
            body.addView(show, Ui.margins(this, Ui.lp(-1, -2), 0, 24, 0, 0));
            body.addView(ans, Ui.margins(this, Ui.lp(-1, -2), 0, 16, 0, 0));
        }
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    static String until(long ms) {
        Calendar x = Calendar.getInstance();
        x.setTimeInMillis(ms);
        return DayView.fullDate(x) + ", " + Schedule.hm(x.get(Calendar.HOUR_OF_DAY) * 60 + x.get(Calendar.MINUTE));
    }
}
