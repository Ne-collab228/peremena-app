package com.schedulewidget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.Interpolator;

/**
 * «Жидкое стекло» в духе Apple Liquid Glass: полупрозрачная панель, преломлённая подсветка у кромки («ободок»-линза),
 * скользящий зеркальный блик (направление света задаётся setLight), лёгкая внутренняя тень и тонкая «толщина» стекла снизу.
 * Реальное размытие фона даёт GlassBackdrop; этот Drawable — только сам материал и работает поверх чего угодно.
 */
class Glass {
    /** Стили без стекла: 0 «Обычный», 1 Nothing, 9 «Бумага» (по просьбе автора остаются классическими). */
    static boolean isSolidStyle() { return Ui.style == 0 || Ui.style == 1 || Ui.style == 9; }

    /** Стеклянная панель с радиусом в dp. tint — цвет подкраски (0 — без подкраски), strength 0..1 — насколько плотная. */
    static Drawable panel(Context c, float radiusDp, int tint, float strength) {
        if (isSolidStyle()) return solid(c, radiusDp, tint, strength);   // «Обычный», Nothing и «Бумага» остаются плотными, как были
        return new GlassDrawable(Ui.dp(c, radiusDp), tint, strength, c.getResources().getDisplayMetrics().density, GlassDrawable.PLAIN);
    }

    static Drawable panel(Context c, float radiusDp) { return panel(c, radiusDp, 0, 0.5f); }

    /** Плотная карточка для стилей 0, 1, 9 (как было раньше). */
    static Drawable solid(Context c, float radiusDp, int tint, float strength) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(c, Ui.style == 1 ? Math.min(radiusDp, 10) : radiusDp));
        g.setColor(tint != 0 && strength >= 0.7f ? tint : Ui.CARD);
        if (Ui.style == 1) g.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.dark ? 0xFF2A2A2A : 0xFFE5E7EB);
        return g;
    }

    /** Ставит стеклянный фон на вью. */
    static void apply(View v, float radiusDp) { v.setBackground(panel(v.getContext(), radiusDp)); }

    static void apply(View v, float radiusDp, int tint, float strength) { v.setBackground(panel(v.getContext(), radiusDp, tint, strength)); }

    /** Пружинный интерполятор: быстро летит, перелетает цель и затухающими колебаниями садится (как у iOS). */
    static Interpolator spring() { return spring(0.62f); }

    static Interpolator spring(final float damping) {
        return t -> (float) (1 - Math.exp(-6 * t) * Math.cos(t * (Math.PI * 2) * (0.5 + (1 - damping) * 2.2)));
    }

    static int mix(int c, int to, float t) {
        int r = (int) (((c >> 16) & 255) * (1 - t) + ((to >> 16) & 255) * t);
        int g = (int) (((c >> 8) & 255) * (1 - t) + ((to >> 8) & 255) * t);
        int b = (int) ((c & 255) * (1 - t) + (to & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    static int withAlpha(int c, float a) { return ((int) (Math.max(0f, Math.min(1f, a)) * 255) << 24) | (c & 0xFFFFFF); }

    /**
     * Материал стекла. Слои (снизу вверх): «толщина» — тёмный серп под нижней кромкой; тонкая внешняя линия; заливка;
     * блик-градиент со стороны света; тень в нижней части; внутренняя тень у нижней кромки; широкий мягкий «ободок»-линза
     * (преломлённая подсветка, ярче со стороны света и с противоположной стороны); тонкая зеркальная кромка (specular).
     * Все шейдеры создаются в onBoundsChange, свет двигается только матрицами — draw() ничего не выделяет.
     */
    static final class GlassDrawable extends Drawable {
        /** PLAIN — обычная панель поверх LiquidBg; OVER_BLUR — поверх настоящего размытия (GlassBackdrop, API 31+);
         *  FROSTED — почти непрозрачная матовая панель, когда размытия нет (API 26–30): контент под ней гаснет. */
        static final int PLAIN = 0, OVER_BLUR = 1, FROSTED = 2;

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG),
                shade = new Paint(Paint.ANTI_ALIAS_FLAG), inner = new Paint(Paint.ANTI_ALIAS_FLAG),
                rim = new Paint(Paint.ANTI_ALIAS_FLAG), spec = new Paint(Paint.ANTI_ALIAS_FLAG),
                outer = new Paint(Paint.ANTI_ALIAS_FLAG), thick = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), tmp = new RectF();
        private final Path thickPath = new Path(), a1 = new Path();
        private final Matrix sheenM = new Matrix(), sweepM = new Matrix();
        private final float radius, density;
        private final int tint, mode;
        private final float strength;
        private final boolean solidTint;
        private float lx = 0.2f, ly = 0f;   // откуда светит: доли ширины/высоты панели (0,0 — левый верхний угол)
        private float rad, rimW, sheenLen = 1f;
        private SweepGradient rimSh, specSh;
        private LinearGradient sheenSh;

        GlassDrawable(float radius, int tint, float strength, float density) { this(radius, tint, strength, density, PLAIN); }

        GlassDrawable(float radius, int tint, float strength, float density, int mode) {
            this.radius = radius; this.tint = tint; this.strength = strength; this.density = density; this.mode = mode;
            solidTint = tint != 0 && strength >= 0.8f;   // кнопка/вкладка с белым текстом: тинт непрозрачный ради контраста
            outer.setStyle(Paint.Style.STROKE);
            spec.setStyle(Paint.Style.STROKE);
            rim.setStyle(Paint.Style.STROKE);
            inner.setStyle(Paint.Style.STROKE);
            outer.setStrokeWidth(Math.max(1f, density * 0.75f));
            spec.setStrokeWidth(Math.max(1f, density * 0.9f));
        }

        /**
         * Направление света: точка в долях панели (0..1, можно за пределами), откуда приходит свет.
         * Сдвигает зеркальный блик кромки и блик-градиент заливки. Без аллокаций — можно звать каждый кадр.
         */
        void setLight(float x, float y) {
            lx = x; ly = y;
            applyLight();
            invalidateSelf();
        }

        float lightX() { return lx; }
        float lightY() { return ly; }

        private void applyLight() {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0 || sheenSh == null) return;
            // блик заливки: градиент в «единичном» пространстве панели от точки света к противоположной точке
            float dx = 1 - 2 * lx, dy = 1 - 2 * ly;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 0.001f) { dx = 0; dy = 1; len = 1; }
            sheenM.setScale(len * sheenLen, len * sheenLen);
            sheenM.postRotate((float) Math.toDegrees(Math.atan2(dy, dx)));
            sheenM.postTranslate(lx, ly);
            sheenM.postScale(w, h);
            sheenM.postTranslate(b.left, b.top);
            sheenSh.setLocalMatrix(sheenM);
            // кромка: максимум блика смотрит на свет, второй (слабее) — с противоположной стороны
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            float ang = (float) Math.toDegrees(Math.atan2(b.top + ly * h - cy, b.left + lx * w - cx));
            sweepM.setRotate(ang, cx, cy);
            rimSh.setLocalMatrix(sweepM);
            specSh.setLocalMatrix(sweepM);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            float h = b.height(), w = b.width();
            if (w <= 0 || h <= 0) return;
            boolean dk = Ui.dark;
            float minSide = Math.min(w, h);
            float th = Math.max(1f, Math.min(density * 1.2f, minSide * 0.04f));   // «толщина» стекла
            float hair = outer.getStrokeWidth() / 2;
            r.set(b.left + hair, b.top + hair, b.right - hair, b.bottom - hair - th);
            rad = Math.min(radius, Math.min(r.width(), r.height()) / 2);
            rimW = Math.max(density, Math.min(minSide * 0.10f, density * 4.5f));

            // ---- заливка ----
            int col;
            if (solidTint) {
                col = 0xFF000000 | (tint & 0xFFFFFF);   // белый текст на тинте: ≥4.5:1 только на непрозрачном акценте
            } else {
                if (mode == FROSTED) {   // нет размытия: плотная матовая панель цвета фона, контент под ней «гаснет»
                    int base = dk ? mix(Ui.BG, 0xFFFFFFFF, 0.07f) : mix(Ui.BG, 0xFFFFFFFF, 0.62f);
                    col = withAlpha(base, 0.90f + 0.04f * strength);
                } else if (mode == OVER_BLUR) {   // размытие уже матовое: лёгкая вуаль, в тёмной теме — затемняющая
                    col = dk ? withAlpha(Ui.BG, 0.34f + 0.30f * strength) : withAlpha(0xFFFFFFFF, 0.26f + 0.34f * strength);
                } else {
                    col = withAlpha(0xFFFFFFFF, dk ? 0.07f + 0.10f * strength : 0.38f + 0.40f * strength);
                }
                if (tint != 0) {   // подкраска: смешиваем цвет в заливку
                    int ta = (int) (0x55 * (0.5f + strength));
                    col = blend(col, (ta << 24) | (tint & 0xFFFFFF));
                }
            }
            fill.setColor(col);

            // ---- блик заливки (сторона света светлее) ----
            int sTop = solidTint ? 0x22FFFFFF : dk ? 0x2EFFFFFF : mode == FROSTED ? 0x66FFFFFF : 0x80FFFFFF;
            sheenLen = solidTint ? 0.45f : 1f;   // на тинте блик не доходит до текста в середине
            sheenSh = new LinearGradient(0, 0, 1, 0, new int[]{sTop, sTop & 0x40FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            sheen.setShader(sheenSh);
            // ---- тень в нижней трети: ощущение объёма ----
            shade.setShader(new LinearGradient(0, b.top + h * 0.55f, 0, b.bottom, 0x00000000, dk ? 0x30000000 : 0x120B1A33, Shader.TileMode.CLAMP));
            // ---- внутренняя тень у нижней кромки ----
            inner.setStrokeWidth(rimW * 1.4f);
            inner.setShader(new LinearGradient(0, b.top + h * 0.45f, 0, r.bottom, 0x00000000, dk ? 0x38000000 : 0x160B1A33, Shader.TileMode.CLAMP));

            // ---- линза-ободок и зеркальная кромка: угловые градиенты с двумя пиками (к свету и напротив) ----
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            float k = solidTint ? 0.6f : 1f;
            int rb = withAlpha(0xFFFFFFFF, (dk ? 0.30f : 0.62f) * k), ro = withAlpha(0xFFFFFFFF, (dk ? 0.16f : 0.34f) * k),
                rs = withAlpha(0xFFFFFFFF, (dk ? 0.03f : 0.08f) * k);
            float[] pos = {0f, 0.07f, 0.19f, 0.40f, 0.5f, 0.60f, 0.81f, 0.93f, 1f};
            rimSh = new SweepGradient(cx, cy, new int[]{rb, mid(rb, rs), rs, rs, ro, rs, rs, mid(rb, rs), rb}, pos);
            rim.setShader(rimSh);
            int sb = withAlpha(0xFFFFFFFF, (dk ? 0.85f : 1f) * k), so = withAlpha(0xFFFFFFFF, (dk ? 0.42f : 0.70f) * k),
                ss = withAlpha(0xFFFFFFFF, (dk ? 0.10f : 0.30f) * k);
            specSh = new SweepGradient(cx, cy, new int[]{sb, mid(sb, ss), ss, ss, so, ss, ss, mid(sb, ss), sb}, pos);
            spec.setShader(specSh);

            // ---- внешняя линия и «толщина» (серп под нижней кромкой) ----
            outer.setColor(dk ? 0x70000000 : 0x1E0B1A33);
            thick.setColor(dk ? 0x66000000 : 0x240B1A33);
            thickPath.reset(); a1.reset();
            tmp.set(r); tmp.offset(0, th);
            thickPath.addRoundRect(tmp, rad, rad, Path.Direction.CW);
            a1.addRoundRect(r, rad, rad, Path.Direction.CW);
            thickPath.op(a1, Path.Op.DIFFERENCE);
            applyLight();
        }

        private static int mid(int a, int b) {
            int aa = ((a >>> 24) + (b >>> 24)) / 2;
            return (aa << 24) | (a & 0xFFFFFF);
        }

        private static int blend(int bottom, int top) {
            float ta = (top >>> 24) / 255f, ba = (bottom >>> 24) / 255f;
            float oa = ta + ba * (1 - ta);
            if (oa <= 0) return 0;
            int rr = (int) ((((top >> 16) & 255) * ta + ((bottom >> 16) & 255) * ba * (1 - ta)) / oa);
            int gg = (int) ((((top >> 8) & 255) * ta + ((bottom >> 8) & 255) * ba * (1 - ta)) / oa);
            int bb = (int) (((top & 255) * ta + (bottom & 255) * ba * (1 - ta)) / oa);
            return ((int) (oa * 255) << 24) | (rr << 16) | (gg << 8) | bb;
        }

        @Override public void draw(Canvas cv) {
            if (sheenSh == null) return;
            cv.drawPath(thickPath, thick);
            cv.drawRoundRect(r, rad, rad, outer);
            cv.drawRoundRect(r, rad, rad, fill);
            cv.drawRoundRect(r, rad, rad, sheen);
            cv.drawRoundRect(r, rad, rad, shade);
            // внутренняя тень и ободок — штрихи, вписанные внутрь формы
            float in = inner.getStrokeWidth() / 2;
            tmp.set(r); tmp.inset(in, in);
            float rr = Math.max(0, rad - in);
            cv.drawRoundRect(tmp, rr, rr, inner);
            // ободок-линза: широкая мягкая полоса + узкая яркая — подсветка, «собранная» краем стекла
            rim.setStrokeWidth(rimW * 2f);
            rim.setAlpha(110);
            in = rimW;
            tmp.set(r); tmp.inset(in, in); rr = Math.max(0, rad - in);
            cv.drawRoundRect(tmp, rr, rr, rim);
            rim.setStrokeWidth(rimW);
            rim.setAlpha(255);
            in = rimW / 2;
            tmp.set(r); tmp.inset(in, in); rr = Math.max(0, rad - in);
            cv.drawRoundRect(tmp, rr, rr, rim);
            // тонкая зеркальная кромка
            in = spec.getStrokeWidth() / 2 + outer.getStrokeWidth() / 2;
            tmp.set(r); tmp.inset(in, in); rr = Math.max(0, rad - in);
            cv.drawRoundRect(tmp, rr, rr, spec);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
