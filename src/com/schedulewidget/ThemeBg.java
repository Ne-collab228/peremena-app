package com.schedulewidget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Фон шапки под текущий стиль интерфейса. Текст в шапке белый, поэтому фон всегда достаточно тёмный. */
class ThemeBg {
    static Drawable header(Context c) {
        return new Header(Ui.style, Ui.palette(Ui.style, Ui.dark), c.getResources().getDisplayMetrics().density);
    }

    private static class Header extends Drawable {
        final int style, c1, c2;
        final float d;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip = new Path();
        final RectF rf = new RectF();

        Header(int style, int[] pal, float density) {
            this.style = style;
            this.c1 = pal[4];
            this.c2 = pal[5];
            this.d = density;
        }

        @Override public void draw(Canvas cv) {
            RectF b = new RectF(getBounds());
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float r = 28 * d;
            clip.reset();
            clip.addRoundRect(b, new float[]{0, 0, 0, 0, r, r, r, r}, Path.Direction.CW);
            int save = cv.save();
            cv.clipPath(clip);

            // основа: диагональный градиент палитры
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(b.left, b.bottom, b.right, b.top, c1, c2, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(null);

            switch (style) {
                case 1: nothing(cv, b); break;
                case 3: aviation(cv, b); break;
                case 8: cyber(cv, b); break;
                default: glow(cv, b, 0x38FFFFFF, 0.85f, 0.1f, 0.9f); break;
            }
            cv.restoreToCount(save);
        }

        /** Мягкий радиальный блик. */
        void glow(Canvas cv, RectF b, int color, float fx, float fy, float radiusK) {
            float rad = Math.max(b.width(), b.height()) * radiusK;
            p.setShader(new RadialGradient(b.left + b.width() * fx, b.top + b.height() * fy, rad,
                    color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(null);
        }

        void nothing(Canvas cv, RectF b) {
            float step = 7 * d, rad = 0.9f * d;
            int cols = (int) (b.width() / step) + 1, rows = (int) (b.height() / step) + 1;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < cols; i++) {
                // точки плотнее к правому краю
                float k = 0.12f + 0.38f * i / Math.max(1, cols - 1);
                p.setColor(((int) (k * 255) << 24) | 0xFFFFFF);
                for (int j = 0; j < rows; j++) cv.drawCircle(b.left + step / 2 + i * step, b.top + step / 2 + j * step, rad, p);
            }
            p.setColor(0xFFD71921);
            cv.drawCircle(b.right - 22 * d, b.top + 52 * d, 4.5f * d, p);
        }

        void aviation(Canvas cv, RectF b) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 0.6f * d));
            p.setColor(0x1AFFC233);
            float step = 24 * d;
            for (float x = b.left + step; x < b.right; x += step) cv.drawLine(x, b.top, x, b.bottom, p);
            for (float y = b.bottom - step; y > b.top; y -= step) cv.drawLine(b.left, y, b.right, y, p);
            // янтарная линия снизу и засечки
            p.setColor(0xCCFFC233);
            p.setStrokeWidth(Math.max(1f, 1.2f * d));
            float ly = b.bottom - 6 * d;
            cv.drawLine(b.left + 20 * d, ly, b.right - 20 * d, ly, p);
            p.setStrokeWidth(Math.max(1f, 0.8f * d));
            for (float x = b.left + 20 * d; x <= b.right - 20 * d; x += 10 * d) cv.drawLine(x, ly, x, ly - 3 * d, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFC233);
            cv.drawCircle(b.right - 20 * d, b.top + 50 * d, 2.5f * d, p);
        }

        void cyber(Canvas cv, RectF b) {
            glow(cv, b, 0x55FF2BD6, 0.15f, 0.9f, 0.8f);
            glow(cv, b, 0x3300E5FF, 0.9f, 0.1f, 0.7f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 1.5f * d));
            p.setColor(0xFF00E5FF);
            float ly = b.bottom - 3 * d;
            cv.drawLine(b.left + 30 * d, ly, b.right - 30 * d, ly, p);
            p.setStrokeWidth(Math.max(1f, 0.8f * d));
            p.setColor(0x66FF2BD6);
            for (float x = b.left; x < b.right + b.height(); x += 18 * d) cv.drawLine(x, b.bottom, x + b.height() * 0.5f, b.top, p);
            p.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
