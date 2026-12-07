package com.schedulewidget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

/**
 * Живой фон. Аврора (стили 3–8, 10), «Обычный» и «Бумага» рисуются в маленький Bitmap (1/8 размера) и растягиваются с фильтрацией;
 * Nothing — статичная сетка точек в Bitmap плюс бегущие блики и красный пульс. «Чёрный» (2) — ровный Ui.BG без анимации.
 * Кадры идут через postDelayed (аврора 15 fps, Nothing ~11, «Обычный»/«Бумага» 8) и только пока вью видимо, окно в фокусе и
 * последнее касание/poke() было не более 25 с назад; после этого остаётся статичный кадр до следующего poke().
 */
class LiquidBg extends View {
    private static final int N = 5, SCALE = 8;
    private static final long IDLE_MS = 25000;
    private final Paint base = new Paint(), vign = new Paint(), grad = new Paint(), paper = new Paint(), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG), mask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] blob = new Paint[N];
    private final float[] fx = {0.00031f, 0.00042f, 0.00027f, 0.00037f, 0.00023f};   // частоты, рад/мс
    private final float[] fy = {0.00026f, 0.00035f, 0.00044f, 0.00029f, 0.00033f};
    private final float[] ph = {0f, 1.7f, 3.1f, 4.4f, 5.6f};
    private final float[] cx = {0.2f, 0.8f, 0.5f, 0.15f, 0.85f}, cy = {0.15f, 0.25f, 0.55f, 0.8f, 0.85f};
    private final Rect dst = new Rect();
    private Bitmap small, grid;
    private Canvas sc;
    private float radius;
    private boolean active = true, attached, focused = true, idle;
    private int mode;   // 0 обычный, 1 Nothing, 2 чёрный, 9 бумага, 100 аврора
    private int nb = N, frameMs = 66;
    private float[] dx, dy;
    private int dcols, drows;
    private float dotR;
    private long t0, lastPoke;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running()) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastPoke > IDLE_MS) { idle = true; return; }   // статичный кадр остаётся
            renderSmall(now - t0);
            invalidate();
            postDelayed(this, frameMs);
        }
    };

    LiquidBg(Context c) {
        super(c);
        for (int i = 0; i < N; i++) blob[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        t0 = lastPoke = android.os.SystemClock.uptimeMillis();
        setWillNotDraw(false);
        refreshStyle();
    }

    /** Разбудить анимацию (вызывать при касании и в onResume). */
    void poke() {
        lastPoke = android.os.SystemClock.uptimeMillis();
        if (idle) { idle = false; update(); }
    }

    void setActive(boolean a) { active = a; if (a) lastPoke = android.os.SystemClock.uptimeMillis(); idle = false; update(); }

    private void refreshStyle() {
        mode = Ui.style == 0 || Ui.style == 1 || Ui.style == 2 || Ui.style == 9 ? Ui.style : 100;
        nb = mode == 0 || mode == 9 ? 2 : N;
        frameMs = mode == 1 ? 90 : mode == 100 ? 66 : 125;
        base.setColor(Ui.BG);
    }

    private boolean running() { return active && attached && focused && mode != 2 && getVisibility() == VISIBLE && getWindowVisibility() == VISIBLE; }

    private void update() {
        removeCallbacks(tick);
        if (running()) { idle = false; postDelayed(tick, frameMs); }
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; lastPoke = android.os.SystemClock.uptimeMillis(); update(); }
    @Override protected void onDetachedFromWindow() { attached = false; removeCallbacks(tick); super.onDetachedFromWindow(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); focused = f; if (f) lastPoke = android.os.SystemClock.uptimeMillis(); update(); }
    @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); update(); }
    @Override protected void onWindowVisibilityChanged(int vis) { super.onWindowVisibilityChanged(vis); update(); }

    private static int mix(int c, int to, float t) {
        int r = (int) (((c >> 16) & 255) * (1 - t) + ((to >> 16) & 255) * t);
        int g = (int) (((c >> 8) & 255) * (1 - t) + ((to >> 8) & 255) * t);
        int b = (int) ((c & 255) * (1 - t) + (to & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        refreshStyle();
        small = null; grid = null; dx = null;
        if (w <= 0 || h <= 0 || mode == 2) return;
        int[] pal = Ui.palette(Ui.style, Ui.dark);
        boolean dk = Ui.dark;
        if (mode == 1) { buildGrid(w, h); renderSmall(0); return; }
        int sw = Math.max(2, w / SCALE), sh = Math.max(2, h / SCALE);
        small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        sc = new Canvas(small);
        radius = Math.max(sw, sh) * 0.55f;
        vign.setShader(null);
        if (mode == 0) {
            int lt = mix(Ui.BG, 0xFFFFFFFF, dk ? 0.06f : 0.5f), dkc = mix(Ui.BG, 0xFF000000, dk ? 0.3f : 0.05f);
            grad.setShader(new android.graphics.LinearGradient(0, 0, sw, sh, lt, dkc, Shader.TileMode.CLAMP));
            int c = mix(Ui.ACCENT, dk ? 0xFF000000 : 0xFFFFFFFF, dk ? 0.1f : 0.35f);
            for (int i = 0; i < 2; i++)
                blob[i].setShader(new RadialGradient(0, 0, radius, ((dk ? 0x38 : 0x30) << 24) | (c & 0xFFFFFF), c & 0xFFFFFF, Shader.TileMode.CLAMP));
        } else if (mode == 9) {   // бумага: зерно (полный размер, одна плитка) + тёплые блики
            if (paper.getShader() == null) {
                int n = 160;
                int[] px = new int[n * n];
                java.util.Random rnd = new java.util.Random(7);
                for (int i = 0; i < px.length; i++) {
                    int v = rnd.nextInt(100);
                    px[i] = v < 22 ? ((8 + rnd.nextInt(14)) << 24) | 0x5A3C14 : v < 40 ? ((10 + rnd.nextInt(16)) << 24) | 0xFFFFFF : 0;
                }
                paper.setShader(new android.graphics.BitmapShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            }
            for (int i = 0; i < 2; i++)
                blob[i].setShader(new RadialGradient(0, 0, radius, 0x50FFE2A8, 0x00FFE2A8, Shader.TileMode.CLAMP));
        } else {
            // тёплый и холодный акценты смешиваются с палитрой стиля, чтобы не размывать её
            int warm = mix(pal[2], 0xFFFF8A5C, 0.3f), cool = mix(pal[5], 0xFF3CC8FF, 0.3f);
            int[] cols = {pal[2], pal[4], pal[5], warm, cool};
            for (int i = 0; i < N; i++) {
                int c = dk ? mix(cols[i], 0xFF000000, 0.25f) : mix(cols[i], 0xFFFFFFFF, 0.45f);
                int a = dk ? 0xA0 : 0x88;
                blob[i].setShader(new RadialGradient(0, 0, radius, (a << 24) | (c & 0xFFFFFF), c & 0xFFFFFF, Shader.TileMode.CLAMP));
            }
            vign.setShader(new RadialGradient(sw / 2f, sh / 2f, Math.max(sw, sh) * 0.8f, 0x00000000, dk ? 0x66000000 : 0x14102040, Shader.TileMode.CLAMP));
        }
        renderSmall(android.os.SystemClock.uptimeMillis() - t0);
    }

    private void buildGrid(int w, int h) {
        float d = getResources().getDisplayMetrics().density;
        float gap = 14 * d;
        dotR = 1.5f * d;
        dcols = (int) (w / gap) + 1; drows = (int) (h / gap) + 1;
        dx = new float[dcols * drows]; dy = new float[dcols * drows];
        float ox = (w - (dcols - 1) * gap) / 2, oy = (h - (drows - 1) * gap) / 2;
        grid = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);   // одна статичная сетка, красится цветом Paint
        Canvas gc = new Canvas(grid);
        Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        gp.setColor(0xFF000000);
        for (int j = 0; j < drows; j++) for (int i = 0; i < dcols; i++) {
            int k = j * dcols + i;
            dx[k] = ox + i * gap; dy[k] = oy + j * gap;
            gc.drawCircle(dx[k], dy[k], dotR, gp);
        }
    }

    /** Рисует кадр в маленький Bitmap (аврора, «Обычный», «Бумага»). Для Nothing/«Чёрного» ничего не делает. */
    private void renderSmall(long t) {
        if (small == null || mode == 1 || mode == 2) return;
        int sw = small.getWidth(), sh = small.getHeight();
        if (mode == 0) sc.drawRect(0, 0, sw, sh, grad); else sc.drawRect(0, 0, sw, sh, base);
        float slow = mode == 100 ? 1f : 0.5f;
        for (int i = 0; i < nb; i++) {
            float x = sw * (cx[i] + 0.28f * (float) Math.sin(t * fx[i] * slow + ph[i]));
            float y = sh * (cy[i] + 0.22f * (float) Math.cos(t * fy[i] * slow + ph[i] * 1.3f));
            sc.save();
            sc.translate(x, y);
            sc.drawCircle(0, 0, radius, blob[i]);
            sc.restore();
        }
        if (mode == 100) sc.drawRect(0, 0, sw, sh, vign);
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (mode == 1) { drawDots(cv, w, h, android.os.SystemClock.uptimeMillis() - t0); return; }
        if (mode == 2 || small == null) { cv.drawRect(0, 0, w, h, base); return; }
        dst.set(0, 0, w, h);
        cv.drawBitmap(small, null, dst, blit);
        if (mode == 9) cv.drawRect(0, 0, w, h, paper);
    }

    private void drawDots(Canvas cv, int w, int h, float t) {
        cv.drawRect(0, 0, w, h, base);
        if (dx == null || grid == null) return;
        boolean dk = Ui.dark;
        int fg = dk ? 0xFFFFFF : 0x000000;
        mask.setColor((dk ? 0x2E : 0x26) << 24 | fg);
        cv.drawBitmap(grid, 0, 0, mask);   // статичная сетка
        // бегущая волна: яркие только точки в полосе, остальные не рисуются
        float tt = t * 0.0011f;
        dot.setColor(0xFF000000 | fg);
        for (int j = 0; j < drows; j++) for (int i = 0; i < dcols; i++) {
            float v = 0.5f + 0.5f * (float) Math.sin(i * 0.33f + j * 0.21f - tt) * (0.6f + 0.4f * (float) Math.sin(j * 0.17f - i * 0.11f + tt * 0.6f));
            if (v < 0.55f) continue;
            int k = j * dcols + i;
            dot.setAlpha((int) ((v - 0.55f) / 0.45f * (dk ? 150 : 110)));
            cv.drawCircle(dx[k], dy[k], dotR, dot);
        }
        // редкий красный акцент: точка меняется каждые ~6 с, мягкий пульс 1.2 с (яркость 40–100%)
        int period = (int) (t / 6000f);
        int k = (int) ((period * 2654435761L >>> 4) % dx.length);
        float p6 = (t % 6000f) / 6000f, env = (float) Math.sin(Math.PI * p6);
        float a = env * (0.7f + 0.3f * (float) Math.sin(t * (float) (2 * Math.PI / 1200)));
        dot.setColor(0xFFD71921);
        dot.setAlpha((int) (255 * a));
        cv.drawCircle(dx[k], dy[k], dotR * (1.2f + 1.3f * a), dot);
    }
}
