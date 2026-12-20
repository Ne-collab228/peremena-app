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
            if (it.hasFile()) card.addView(Ui.text(this, "📎 " + it.file + (it.fsize > 0 ? " · " + size(it.fsize) : ""), 13, Ui.ACCENT_TEXT, true), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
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
        final Runnable[] redraw = {null};   // перерисовка файла при смене размера шрифта
        minus.setOnClickListener(v -> { readSize = Math.max(12, readSize - 2); txt.setTextSize(readSize * Ui.SCALE); ans.setTextSize(readSize * Ui.SCALE); if (redraw[0] != null) redraw[0].run(); });
        plus.setOnClickListener(v -> { readSize = Math.min(34, readSize + 2); txt.setTextSize(readSize * Ui.SCALE); ans.setTextSize(readSize * Ui.SCALE); if (redraw[0] != null) redraw[0].run(); });
        tools.addView(minus, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 6, 0));
        tools.addView(plus);
        root.addView(tools);
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 40));
        txt.setLineSpacing(0, 1.25f);
        txt.setTextIsSelectable(true);
        if (!parts[0].isEmpty()) body.addView(txt);
        if (it.hasFile()) {
            final LinearLayout fileBox = new LinearLayout(this);
            fileBox.setOrientation(LinearLayout.VERTICAL);
            body.addView(fileBox, Ui.margins(this, Ui.lp(-1, -2), 0, parts[0].isEmpty() ? 0 : 16, 0, 0));
            loadFile(it, fileBox, redraw);
        }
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

    /** Файл материала: скачать (или взять из кэша) и показать в читалке — docx, текст или картинка. */
    void loadFile(final Extras.Item it, final LinearLayout box, final Runnable[] redraw) {
        box.removeAllViews();
        redraw[0] = null;
        box.addView(Ui.text(this, "Загружаю файл…", 14, Ui.MUTED, false));
        final android.content.Context app = getApplicationContext();
        final int width = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40);
        new Thread(() -> {
            String[] err = {null};
            java.io.File f = Files.obtain(app, it, err);
            Object model = null;
            String bad = err[0];
            if (f != null) {
                try {
                    if (Files.ext(it.file).equals("docx")) model = DocxReader.load(f);
                    else if (Files.ext(it.file).equals("txt")) model = readText(f);
                    else if (Files.isImage(it.file)) model = decodeImage(f);
                    else bad = "Этот формат файла в приложении не открывается";
                    if (model == null && bad == null) bad = "Не удалось открыть файл";
                } catch (Throwable t) {
                    boolean big = t instanceof OutOfMemoryError || "too big".equals(t.getMessage());
                    bad = big ? "Документ слишком большой для просмотра на телефоне" : "Не удалось открыть файл. Возможно, он повреждён";
                }
                if (bad != null) f.delete();   // битый кэш не оставляем: повторная попытка скачает заново
            }
            final Object m = model;
            final String msg = bad;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !it.id.equals(openId)) return;
                box.removeAllViews();
                if (m == null) {
                    box.addView(Ui.text(this, msg == null ? "Не удалось открыть файл" : msg, 14, Ui.MUTED, false));
                    TextView retry = Ui.pill(this, "Повторить", Ui.ACCENT, 0xFFFFFFFF);
                    retry.setOnClickListener(v -> loadFile(it, box, redraw));
                    box.addView(retry, Ui.margins(this, Ui.lp(-2, -2), 0, 12, 0, 0));
                    return;
                }
                redraw[0] = () -> {
                    box.removeAllViews();
                    try { drawFile(it, m, box, width); }
                    catch (Throwable t) { box.removeAllViews(); box.addView(Ui.text(this, "Не удалось показать файл", 14, Ui.MUTED, false)); }
                };
                redraw[0].run();
            });
        }).start();
    }

    void drawFile(Extras.Item it, Object m, LinearLayout box, int width) {
        if (m instanceof DocxReader) {
            ((DocxReader) m).build(this, box, readSize, Ui.TEXT, 0x66000000 | (Ui.MUTED & 0xFFFFFF), width);
        } else if (m instanceof String) {
            TextView t = Ui.text(this, (String) m, readSize, Ui.TEXT, false);
            t.setLineSpacing(0, 1.25f);
            t.setTextIsSelectable(true);
            box.addView(t);
        } else if (m instanceof android.graphics.Bitmap) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setImageBitmap((android.graphics.Bitmap) m);
            iv.setAdjustViewBounds(true);
            iv.setMaxWidth(width);
            box.addView(iv, Ui.lp(-2, -2));
        }
    }

    static String readText(java.io.File f) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) bo.write(buf, 0, n);
        }
        byte[] b = bo.toByteArray();
        boolean u16 = b.length >= 2 && ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE || (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF);
        String s = new String(b, u16 ? "UTF-16" : "UTF-8");
        if (s.startsWith("\uFEFF")) s = s.substring(1);
        if (!u16 && s.indexOf('\uFFFD') >= 0) s = new String(b, "windows-1251");   // старые тексты из Блокнота
        if (s.length() > 300000) s = s.substring(0, 300000) + "\n…";
        return s;
    }

    static android.graphics.Bitmap decodeImage(java.io.File f) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
        int ss = 1;
        while (Math.max(o.outWidth, o.outHeight) / (ss * 2) >= 2048) ss *= 2;
        android.graphics.BitmapFactory.Options d = new android.graphics.BitmapFactory.Options();
        d.inSampleSize = ss;
        return android.graphics.BitmapFactory.decodeFile(f.getPath(), d);
    }

    static String size(long b) {
        if (b >= 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f МБ", b / 1048576.0);
        return Math.max(1, b / 1024) + " КБ";
    }

    static String until(long ms) {
        Calendar x = Calendar.getInstance();
        x.setTimeInMillis(ms);
        return DayView.fullDate(x) + ", " + Schedule.hm(x.get(Calendar.HOUR_OF_DAY) * 60 + x.get(Calendar.MINUTE));
    }
}
