package com.schedulewidget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.Interpolator;

/** «Жидкое стекло» в стиле Apple: матовая полупрозрачная панель, блик сверху, светящаяся кромка. Работает поверх LiquidBg. */
class Glass {
    /** Стили без стекла: 0 «Обычный», 1 Nothing, 9 «Бумага» (по просьбе автора остаются классическими). */
    static boolean isSolidStyle() { return Ui.style == 0 || Ui.style == 1 || Ui.style == 9; }

    /** Стеклянная панель с радиусом в dp. tint — цвет подкраски (0 — без подкраски), strength 0..1 — насколько плотная. */
    static Drawable panel(Context c, float radiusDp, int tint, float strength) {
        if (isSolidStyle()) {   // «Обычный», Nothing и «Бумага» остаются плотными, как были
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(Ui.dp(c, Ui.style == 1 ? Math.min(radiusDp, 10) : radiusDp));
            g.setColor(tint != 0 && strength >= 0.7f ? tint : Ui.CARD);
            if (Ui.style == 1) g.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.dark ? 0xFF2A2A2A : 0xFFE5E7EB);
            return g;
        }
        return new GlassDrawable(Ui.dp(c, radiusDp), tint, strength, c.getResources().getDisplayMetrics().density);
    }

    static Drawable panel(Context c, float radiusDp) { return panel(c, radiusDp, 0, 0.5f); }

    /** Ставит стеклянный фон на вью. */
    static void apply(View v, float radiusDp) { v.setBackground(panel(v.getContext(), radiusDp)); }

    static void apply(View v, float radiusDp, int tint, float strength) { v.setBackground(panel(v.getContext(), radiusDp, tint, strength)); }

    /** Пружинный интерполятор: быстро летит, перелетает цель и затухающими колебаниями садится (как у iOS). */
    static Interpolator spring() { return spring(0.62f); }

    static Interpolator spring(final float damping) {
        return t -> (float) (1 - Math.exp(-6 * t) * Math.cos(t * (Math.PI * 2) * (0.5 + (1 - damping) * 2.2)));
    }

    static final class GlassDrawable extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG),
                edge = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float radius, density;
        private final int tint;
        private final float strength;

        GlassDrawable(float radius, int tint, float strength, float density) {
            this.radius = radius; this.tint = tint; this.strength = strength; this.density = density;
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, density));
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            float h = b.height(), w = b.width();
            boolean dk = Ui.dark;
            int base = dk ? 0xFFFFFFFF : 0xFFFFFFFF;
            int a = (int) ((dk ? 0.07f + 0.10f * strength : 0.38f + 0.40f * strength) * 255);
            int col = (a << 24) | (base & 0xFFFFFF);
            boolean solidTint = tint != 0 && strength >= 0.8f;   // кнопка с белым текстом: почти непрозрачный тинт
            if (solidTint) col = (0xE0 << 24) | (tint & 0xFFFFFF);
            else if (tint != 0) {   // подкраска: смешиваем цвет в заливку
                int ta = (int) (0x55 * (0.5f + strength));
                col = blend(col, (ta << 24) | (tint & 0xFFFFFF));
            }
            fill.setColor(col);
            // блик: светлее сверху, к низу гаснет
            sheen.setShader(new LinearGradient(0, 0, 0, h, solidTint ? 0x30FFFFFF : dk ? 0x30FFFFFF : 0x80FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            // тень в нижней трети даёт ощущение толщины стекла
            shade.setShader(new LinearGradient(0, h * 0.6f, 0, h, 0x00000000, dk ? 0x33000000 : 0x14102040, Shader.TileMode.CLAMP));
            // кромка: яркая сверху-слева, тусклая снизу-справа
            edge.setShader(new LinearGradient(0, 0, w, h, dk ? 0xA0FFFFFF : 0xFFFFFFFF, dk ? 0x18FFFFFF : 0x30FFFFFF, Shader.TileMode.CLAMP));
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
            r.set(getBounds());
            float in = edge.getStrokeWidth() / 2;
            r.inset(in, in);
            cv.drawRoundRect(r, radius, radius, fill);
            cv.drawRoundRect(r, radius, radius, sheen);
            cv.drawRoundRect(r, radius, radius, shade);
            cv.drawRoundRect(r, radius, radius, edge);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
