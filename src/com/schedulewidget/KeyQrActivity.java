package com.schedulewidget;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** QR-код с ключом GitHub для передачи на другой телефон. Только режим разработчика, закрывается через 60 секунд. */
public class KeyQrActivity extends Activity {
    static final int SECONDS = 60;
    final Handler handler = new Handler(Looper.getMainLooper());
    TextView counter;
    int left = SECONDS;
    final Runnable tick = new Runnable() {
        @Override public void run() {
            left--;
            if (left <= 0) { finish(); return; }
            counter.setText("Закроется через " + left + " с");
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        String token = Sync.token(this);
        if (!DevMode.on(this) || token.isEmpty()) { finish(); return; }
        boolean[][] qr;
        try {
            String url = "peremena://key?t=" + java.net.URLEncoder.encode(token, "UTF-8");
            qr = Qr.encode(url.getBytes("UTF-8"));
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось создать QR", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 16), Ui.dp(this, 16));

        TextView title = Ui.text(this, "Ключ GitHub", 22, Ui.TEXT, true);
        root.addView(title);
        TextView hint = Ui.text(this, "Наведите камеру другого телефона. Тот, кто увидит этот код, сможет публиковать расписание.", 13, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, Ui.margins(this, Ui.lp(-1, -2), 0, 6, 0, 16));

        int w = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32);
        int h = getResources().getDisplayMetrics().heightPixels - Ui.dp(this, 370);
        int side = Math.max(Ui.dp(this, 200), Math.min(w, h));
        root.addView(new QrView(this, qr), new LinearLayout.LayoutParams(side, side));

        counter = Ui.text(this, "Закроется через " + SECONDS + " с", 14, Ui.MUTED, true);
        root.addView(counter, Ui.margins(this, Ui.lp(-2, -2), 0, 12, 0, 6));
        TextView alt = Ui.text(this, "Если сканер не открывает ссылку: скопируйте ключ и вставьте в Настройки → «Вставить ключ автора»", 12, Ui.MUTED, false);
        alt.setGravity(Gravity.CENTER);
        root.addView(alt, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8));
        final String tok = token;
        TextView copy = Ui.pill(this, "Скопировать ключ", Ui.CARD, Ui.ACCENT_TEXT);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return;
            android.content.ClipData cd = android.content.ClipData.newPlainText("Ключ GitHub", tok);
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                android.os.PersistableBundle pb = new android.os.PersistableBundle();
                pb.putBoolean("android.content.extra.IS_SENSITIVE", true);
                cd.getDescription().setExtras(pb);
            }
            cm.setPrimaryClip(cd);
            Toast.makeText(this, "Ключ скопирован", Toast.LENGTH_SHORT).show();
        });
        root.addView(copy, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 0, 8));
        TextView close = Ui.pill(this, "Закрыть", Ui.ACCENT, 0xFFFFFFFF);
        close.setOnClickListener(v -> finish());
        root.addView(close);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(tick);
        if (counter != null) handler.postDelayed(tick, 1000);
    }

    @Override protected void onStop() {
        super.onStop();
        finish();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    /** Чёрные модули на белой подложке с тихой зоной в 4 модуля (и больше). */
    static class QrView extends View {
        final boolean[][] m;
        final Paint p = new Paint();
        QrView(Context c, boolean[][] m) { super(c); this.m = m; p.setAntiAlias(false); }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(0xFFFFFFFF);
            int n = m.length;
            int quiet = 4;
            int cell = Math.max(1, Math.min(getWidth(), getHeight()) / (n + quiet * 2));
            int total = cell * n;
            int ox = (getWidth() - total) / 2, oy = (getHeight() - total) / 2;
            p.setColor(0xFF000000);
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++)
                    if (m[y][x]) cv.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell, oy + (y + 1) * cell, p);
        }
    }
}
