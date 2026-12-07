package com.schedulewidget;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Random;

/** Фоны виджетов: у каждой темы свой рисунок (стекло, точечная матрица, приборная панель и т.д.). */
class WBg {
    // id тем совпадают с WStyle: 0 Обычный, 1 Nothing, 2 Чёрный, 3 Авиация, 4..7 градиенты, 8 Киберпанк, 9 Бумага, 10 Стекло, 11 Ночь, 12 Свой

    static int a(int c, int alpha) { return (alpha << 24) | (c & 0xFFFFFF); }

    private static Paint paint() { return new Paint(Paint.ANTI_ALIAS_FLAG); }

    private static void radial(Canvas cv, float cx, float cy, float rad, int color, int w, int h) {
        Paint p = paint();
        p.setShader(new RadialGradient(cx, cy, rad, color, color & 0xFFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
    }

    private static void vgrad(Canvas cv, float y0, float y1, int c0, int c1, int w) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, y0, 0, y1, c0, c1, Shader.TileMode.CLAMP));
        cv.drawRect(0, Math.min(y0, y1), w, Math.max(y0, y1), p);
    }

    static Bitmap draw(int theme, boolean light, int c1, int c2, int w, int h) { return draw(theme, light, c1, c2, w, h, false); }

    /** lite — облегчённый режим для плиток выбора темы (без размытия, меньше точек). */
    static Bitmap draw(int theme, boolean light, int c1, int c2, int w, int h, boolean lite) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float r = Math.min(44f, Math.min(w, h) * 0.29f);
        RectF rf = new RectF(0, 0, w, h);
        switch (theme) {
            case 10: glass(cv, w, h, light, lite); break;
            case 1: nothing(cv, w, h, light, r); break;
            case 2: cv.drawColor(0xFF000000); break;
            case 3: aviation(cv, w, h, r); break;
            case 8: cyber(cv, w, h); break;
            case 9: paper(cv, w, h, lite); break;
            default: gradient(cv, w, h, c1, c2, light); break;
        }
        // скругление с антиалиасингом: вырезаем всё снаружи скруглённого прямоугольника
        Path clip = new Path();
        clip.addRoundRect(rf, r, r, Path.Direction.CW);
        clip.setFillType(Path.FillType.INVERSE_WINDING);
        Paint m = paint();
        m.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        cv.drawPath(clip, m);
        rim(cv, w, h, r, theme, light);
        return b;
    }

    /** Тонкая кромка поверх скругления. */
    private static void rim(Canvas cv, int w, int h, float r, int theme, boolean light) {
        Paint p = paint();
        p.setStyle(Paint.Style.STROKE);
        float sw = 1.4f, in = sw / 2 + 0.3f;
        RectF rf = new RectF(in, in, w - in, h - in);
        switch (theme) {
            case 10:   // светящаяся кромка стекла
                p.setStrokeWidth(1.8f);
                p.setShader(new LinearGradient(0, 0, w, h,
                        new int[]{a(0xFFFFFFFF, light ? 0xF0 : 0xB0), a(0xFFFFFFFF, light ? 0x50 : 0x28), a(0xFFA8D8FF, light ? 0xB0 : 0x80)},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                rf.inset(0.6f, 0.6f);
                break;
            case 1: p.setStrokeWidth(sw); p.setColor(light ? 0xFFCFCFCF : 0xFF2C2C2C); break;
            case 2: p.setStrokeWidth(sw); p.setColor(a(0xFFFFFFFF, 0x26)); break;
            case 3: p.setStrokeWidth(sw); p.setColor(a(0xFFFFC233, 0x70)); break;
            case 8: p.setStrokeWidth(1.8f); p.setColor(a(0xFF00E5FF, 0xC0)); break;
            case 9: p.setStrokeWidth(sw); p.setColor(a(0xFF6B4A2A, 0x45)); break;
            default:
                p.setStrokeWidth(sw);
                p.setColor(light ? a(0xFFFFFFFF, 0xC0) : a(0xFFFFFFFF, 0x4A));
        }
        cv.drawRoundRect(rf, r - in, r - in, p);
        if (theme == 8) {   // розовый неоновый отрезок снизу
            Paint q = paint();
            q.setColor(0xFFFF2BD6);
            q.setStrokeWidth(2.6f);
            q.setStrokeCap(Paint.Cap.ROUND);
            cv.drawLine(r, h - 2f, w * 0.42f, h - 2f, q);
        }
        if (light && theme != 1 && theme != 10 && theme != 9) {   // светлый градиент: еле заметная тёмная обводка
            Paint q = paint();
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(1f);
            q.setColor(a(0xFF1B2433, 0x1A));
            cv.drawRoundRect(new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), r, r, q);
        }
    }

    // ---- Стекло: «жидкое стекло» ----
    private static void glass(Canvas cv, int w, int h, boolean light, boolean lite) {
        cv.drawColor(light ? 0xFFEEF3FC : 0xFF0A0E26);
        float big = Math.max(w, h) * 0.75f;
        if (light) {   // светлое молочное стекло
            radial(cv, w * 0.12f, h * 0.15f, big, a(0xFF5AA8FF, 0x95), w, h);
            radial(cv, w * 0.92f, h * 0.95f, big * 0.9f, a(0xFFB69CFF, 0x75), w, h);
            radial(cv, w * 0.58f, h * 0.0f, big * 0.55f, a(0xFF7FE0FF, 0x78), w, h);
            radial(cv, w * 0.35f, h * 1.1f, big * 0.5f, a(0xFFFFB6D9, 0x55), w, h);
            cv.drawColor(a(0xFFFFFFFF, 0x38));   // молочная дымка
        } else {       // глубокое тёмное стекло
            radial(cv, w * 0.12f, h * 0.15f, big, a(0xFF3A4BD0, 0xB0), w, h);
            radial(cv, w * 0.92f, h * 0.95f, big * 0.9f, a(0xFF0A74E8, 0x90), w, h);
            radial(cv, w * 0.58f, h * 0.0f, big * 0.5f, a(0xFF64D2FF, 0x50), w, h);
            radial(cv, w * 0.3f, h * 1.1f, big * 0.5f, a(0xFF9B5CFF, 0x62), w, h);
        }
        // блик-полоса по диагонали
        Path sheen = new Path();
        sheen.moveTo(0, 0); sheen.lineTo(w * 0.6f, 0); sheen.lineTo(w * 0.3f, h); sheen.lineTo(0, h); sheen.close();
        Paint sp = paint();
        sp.setShader(new LinearGradient(0, 0, w * 0.6f, 0, a(0xFFFFFFFF, light ? 0x40 : 0x1C), 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawPath(sheen, sp);
        // блик сверху
        vgrad(cv, 0, h * 0.5f, a(0xFFFFFFFF, light ? 0xB0 : 0x42), 0x00FFFFFF, w);
        // внутренняя тень: по краям (размытый контур) и снизу
        Paint is = paint();
        is.setStyle(Paint.Style.STROKE);
        is.setStrokeWidth(Math.max(10, h * 0.08f));
        is.setColor(light ? a(0xFF1D3A70, 0x2A) : a(0xFF000000, 0x70));
        if (!lite) is.setMaskFilter(new BlurMaskFilter(Math.max(6, h * 0.05f), BlurMaskFilter.Blur.NORMAL));
        else is.setColor(light ? a(0xFF1D3A70, 0x12) : a(0xFF000000, 0x38));
        cv.drawRect(0, 0, w, h, is);
        vgrad(cv, h * 0.55f, h, 0x00000000, light ? a(0xFF1D3A70, 0x24) : a(0xFF000000, 0x55), w);
    }

    // ---- Обычные градиенты (Океан/Закат/Лес/Сирень/Ночь/Обычный/Свой) с бликом ----
    private static void gradient(Canvas cv, int w, int h, int c1, int c2, boolean light) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, h, w, 0, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        radial(cv, w * 0.1f, 0, Math.max(w, h) * 0.65f, a(0xFFFFFFFF, light ? 0x90 : 0x3A), w, h);
        vgrad(cv, 0, h * 0.5f, a(0xFFFFFFFF, light ? 0x70 : 0x22), 0x00FFFFFF, w);
        vgrad(cv, h * 0.6f, h, 0x00000000, a(0xFF000000, light ? 0x10 : 0x2C), w);
    }

    // ---- Nothing: точечная матрица и красный акцент ----
    private static void nothing(Canvas cv, int w, int h, boolean light, float r) {
        cv.drawColor(light ? 0xFFF2F2F2 : 0xFF000000);
        int dot = light ? 0xFF000000 : 0xFFFFFFFF;
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, w, 0, a(dot, 0x10), a(dot, light ? 0x44 : 0x50), Shader.TileMode.CLAMP));
        float s = Math.max(10f, Math.min(w, h) / 12f), rad = Math.max(1.1f, s * 0.11f);
        for (float y = s / 2; y < h; y += s)
            for (float x = s / 2; x < w; x += s) cv.drawCircle(x, y, rad, p);
        Paint red = paint();
        red.setColor(0xFFD71921);
        float rr = Math.max(4f, Math.min(w, h) * 0.034f);
        cv.drawCircle(w - r * 0.55f, r * 0.55f, rr, red);
    }

    // ---- Авиация: тёмная приборная панель, янтарная сетка и засечки ----
    private static void aviation(Canvas cv, int w, int h, float r) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF0B1426, 0xFF060B16, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        radial(cv, w * 0.95f, h * 1.0f, Math.max(w, h) * 0.5f, a(0xFFFFA000, 0x2A), w, h);
        Paint g = paint();
        g.setColor(a(0xFFFFC233, 0x16));
        g.setStrokeWidth(1f);
        g.setAntiAlias(false);
        float step = 30f;
        for (float x = step; x < w; x += step) cv.drawLine(x, 0, x, h, g);
        for (float y = step; y < h; y += step) cv.drawLine(0, y, w, y, g);
        Paint t = paint();
        t.setColor(a(0xFFFFC233, 0x78));
        t.setStrokeWidth(1.2f);
        int i = 0;
        for (float x = r; x <= w - r; x += 10f, i++) {
            float len = i % 5 == 0 ? 10f : 5f;
            cv.drawLine(x, 2f, x, 2f + len, t);
            cv.drawLine(x, h - 2f, x, h - 2f - len, t);
        }
    }

    // ---- Киберпанк: неон розовый и голубой ----
    private static void cyber(Canvas cv, int w, int h) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, h, w, 0, 0xFF0A0612, 0xFF1B0B3A, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        float big = Math.max(w, h);
        radial(cv, 0, h, big * 0.65f, a(0xFFFF2BD6, 0x80), w, h);
        radial(cv, w, 0, big * 0.55f, a(0xFF00E5FF, 0x55), w, h);
        Paint s = paint();
        s.setAntiAlias(false);
        s.setColor(a(0xFF000000, 0x34));
        for (float y = 0; y < h; y += 4f) cv.drawLine(0, y, w, y, s);
    }

    // ---- Бумага: тёплая, с зерном ----
    private static void paper(Canvas cv, int w, int h, boolean lite) {
        vgrad(cv, 0, h, 0xFFF8F1E4, 0xFFEADFCB, w);
        Random rnd = new Random(42);
        Paint g = paint();
        g.setAntiAlias(false);
        g.setStrokeWidth(1.4f);
        int n = w * h / (lite ? 56 : 14);
        for (int i = 0; i < n; i++) {
            g.setColor(a(rnd.nextInt(3) == 0 ? 0xFFFFFFFF : 0xFF6B4A2A, 6 + rnd.nextInt(18)));
            cv.drawPoint(rnd.nextInt(w), rnd.nextInt(h), g);
        }
        Paint f = paint();
        f.setStrokeWidth(1f);
        for (int i = 0; i < w * h / (lite ? 7200 : 1800); i++) {
            f.setColor(a(0xFF8A6A40, 0x0C + rnd.nextInt(10)));
            float x = rnd.nextInt(w), y = rnd.nextInt(h), l = 6 + rnd.nextInt(14), an = rnd.nextFloat() * 6.28f;
            cv.drawLine(x, y, x + (float) Math.cos(an) * l, y + (float) Math.sin(an) * l, f);
        }
        Paint v = paint();
        v.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(w, h) * 0.7f, 0x00000000, a(0xFF6B4A2A, 0x38), Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, v);
    }
}
