package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/** Внешний вид виджета: тема (как стили приложения + градиенты + «Свой»), прозрачность, размер текста. */
class WStyle {
    // id темы = номер стиля приложения (Ui.STYLES), далее 11 «Ночь» и 12 «Свой»
    static final String[] NAMES = {"Обычный", "Nothing", "Чёрный", "Авиация", "Океан", "Закат", "Лес", "Сирень", "Киберпанк", "Бумага", "Стекло", "Ночь", "Свой"};
    static final int NIGHT = 11, CUSTOM = 12, DEFAULT = 10;
    /** Порядок плиток в ленте выбора. */
    static final int[] ORDER = {10, 1, 2, 3, 4, 5, 6, 7, 8, 9, 0, 11, 12};
    static final int[] NIGHT_C = {0xFF232526, 0xFF485563};

    /** Цвета текста под тему. */
    static class Tx {
        int main, sub, cap, date, div, past, hot;
        static final Tx DARK = new Tx(0xFFFFFFFF, 0xFFFFE066);   // белый текст (тёмные темы и «огненный» обед)
        Tx(int text, int hot) {
            main = text;
            boolean white = (text & 0xFFFFFF) == 0xFFFFFF;
            sub = WBg.a(text, white ? 0xD9 : 0xD0);
            cap = WBg.a(text, white ? 0xB3 : 0xA6);
            date = WBg.a(text, white ? 0xCC : 0xC0);
            div = WBg.a(text, white ? 0x40 : 0x30);
            past = WBg.a(text, 0x80);
            this.hot = hot;
        }
    }

    int theme, c1, c2, alpha, scale;   // alpha 30..100 %, scale 80..130 %
    boolean light;                     // светлый фон: тёмный текст и полоска
    Tx tx = Tx.DARK;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("w", Context.MODE_PRIVATE); }

    static synchronized WStyle get(Context c) {
        SharedPreferences p = sp(c);
        final boolean upgrade = p.contains("v3");   // v3 есть только у обновившихся: прежнее умолчание было «Океан»
        SharedPreferences.Editor ed = p.edit();
        int t = p.contains("theme_all") ? p.getInt("theme_all", 0) : -1;
        boolean dirty = false;
        if (!p.contains("v2")) {   // в старых версиях «Свой» имел номер 5
            if (t == 5) t = 8;     // тогда «Свой» = 8
            ed.putBoolean("v2", true); dirty = true;
        }
        if (!p.contains("v3")) {   // до v3 «Свой» имел номер 8, теперь 10
            if (t == 8) t = 10;
            ed.putBoolean("v3", true); dirty = true;
        }
        if (!p.contains("v4")) {   // v4: темы = стили приложения. Старые: 0 Океан 1 Закат 2 Лес 3 Ночь 4 Сирень 5 Nothing 6 Чёрный 7 Авиация 8 Киберпанк 9 Бумага 10 Свой
            if (t >= 0) {
                int[] map = {4, 5, 6, NIGHT, 7, 1, 2, 3, 8, 9, CUSTOM};
                t = map[Math.max(0, Math.min(10, t))];
            } else if (upgrade) t = 4;   // прежнее умолчание 1.9 — «Океан»
            ed.putBoolean("v4", true); dirty = true;
        }
        if (dirty) {
            if (t >= 0) ed.putInt("theme_all", t);
            ed.apply();
        }
        int th = Math.max(0, Math.min(CUSTOM, t < 0 ? DEFAULT : t));
        WStyle s = make(c, th, p.getInt("c1", 0xFF1E3C72), p.getInt("c2", 0xFF2A5298));
        s.alpha = p.getInt("alpha", 100);
        s.scale = p.getInt("scale", 100);
        return s;
    }

    /** Прозрачность фона для RemoteViews (0..255); светлым темам не даём уйти ниже 75 %: тёмный текст не должен лежать на обоях. */
    int bgAlpha() { return 255 * (light ? Math.max(alpha, 75) : alpha) / 100; }

    /** Относительная яркость WCAG (линейный sRGB). */
    private static double rel(double r, double g, double b) {
        return 0.2126 * lin(r / 255) + 0.7152 * lin(g / 255) + 0.0722 * lin(b / 255);
    }
    private static double lin(double v) { return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    /** Тема целиком (цвета, светлая ли, палитра текста) без сохранения; cc1/cc2 — цвета «Своей». */
    static WStyle make(Context c, int th, int cc1, int cc2) {
        WStyle s = new WStyle();
        s.theme = th;
        s.alpha = 100;
        s.scale = 100;
        boolean dk = Ui.modeDark(c);
        if (th == CUSTOM) {
            s.c1 = cc1; s.c2 = cc2;
            // WCAG: смесь цветов + блики градиента (около 15 % белого); тёмный текст, если он контрастнее белого
            double mr = ((cc1 >> 16 & 255) + (cc2 >> 16 & 255)) / 2.0, mg = ((cc1 >> 8 & 255) + (cc2 >> 8 & 255)) / 2.0, mb = ((cc1 & 255) + (cc2 & 255)) / 2.0;
            double L = rel(mr + (255 - mr) * 0.15, mg + (255 - mg) * 0.15, mb + (255 - mb) * 0.15);
            double cDark = (L + 0.05) / (rel(0x1B, 0x24, 0x33) + 0.05), cWhite = 1.05 / (L + 0.05);
            s.light = cDark > cWhite;
            s.tx = s.light ? new Tx(0xFF1B2433, 0xFF08408F) : Tx.DARK;
        } else if (th == NIGHT) {
            s.c1 = NIGHT_C[0]; s.c2 = NIGHT_C[1];
        } else {
            int[] p = Ui.palette(th, dk);
            s.light = th == 9 || ((th == 0 || th == 1 || th == 10) && !dk);
            s.c1 = s.light ? p[0] : p[4];
            s.c2 = s.light ? p[1] : p[5];
            int hot;
            switch (th) {
                case 1: hot = s.light ? 0xFFD71921 : 0xFFFF4D55; break;
                case 2: hot = 0xFF8FB4FF; break;
                case 3: hot = 0xFFFFC233; break;
                case 8: hot = 0xFF00E5FF; break;
                case 9: hot = 0xFF8A4B14; break;
                case 10: hot = s.light ? 0xFF0A63D1 : 0xFF64D2FF; break;
                case 0: hot = s.light ? 0xFF2A5298 : 0xFF8FB4FF; break;
                default: hot = 0xFFFFE066;
            }
            s.tx = s.light ? new Tx(p[3] | 0xFF000000, hot) : new Tx(0xFFFFFFFF, hot);
        }
        return s;
    }

    static void putTheme(Context c, int t) { sp(c).edit().putInt("theme_all", t).apply(); }
    static void putCustom(Context c, int c1, int c2) { sp(c).edit().putInt("theme_all", CUSTOM).putInt("c1", c1).putInt("c2", c2).apply(); }
    static void putAlpha(Context c, int a) { sp(c).edit().putInt("alpha", a).apply(); }
    static void putScale(Context c, int a) { sp(c).edit().putInt("scale", a).apply(); }

    private static final java.util.HashMap<String, Bitmap> CACHE = new java.util.HashMap<>();
    private static final java.util.HashMap<String, Bitmap> TILES = new java.util.HashMap<>();

    /** Фон виджета 3×1 (480×150 = 288 КБ). */
    Bitmap bitmap() { return bitmap(480, 150); }
    /** Фон темы под размер виджета; кэшируется. */
    Bitmap bitmap(int w, int h) { return cached(CACHE, 14, theme, light, c1, c2, w, h); }
    /** Мини-фон для плитки выбора темы (отдельный кэш). */
    Bitmap tile(int w, int h) { return cached(TILES, 16, theme, light, c1, c2, w, h, true); }

    /** Фон под реальный размер виджета id (по AppWidgetOptions); для превью/неизвестного id и при сбое — размеры по умолчанию. До ≈500 КБ. */
    Bitmap bitmap(Context c, int id, int defW, int defH) {
        int w = defW, h = defH;
        if (id != 0) {
            try {
                android.os.Bundle o = android.appwidget.AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
                float d = c.getResources().getDisplayMetrics().density;
                int wd = o.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
                int hd = o.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
                if (wd > 0 && hd > 0) { w = Math.round(wd * d); h = Math.round(hd * d); }
            } catch (Exception e) { w = defW; h = defH; }
        }
        double f = Math.sqrt(500000.0 / (4.0 * w * h));
        if (f < 1) { w = (int) (w * f); h = (int) (h * f); }
        w = Math.max(64, w / 8 * 8);   // шаг 8 px: меньше разных ключей кэша
        h = Math.max(48, h / 8 * 8);
        return bitmap(w, h);
    }

    private static Bitmap cached(java.util.HashMap<String, Bitmap> cache, int max, int th, boolean light, int c1, int c2, int w, int h) {
        return cached(cache, max, th, light, c1, c2, w, h, false);
    }

    private static synchronized Bitmap cached(java.util.HashMap<String, Bitmap> cache, int max, int th, boolean light, int c1, int c2, int w, int h, boolean lite) {
        // цвета влияют на вид только у градиентных тем и «Свой»
        boolean useC = th != 1 && th != 2 && th != 3 && th != 8 && th != 9 && th != 10;
        String key = th + "|" + light + "|" + (useC ? c1 + "," + c2 : "") + "|" + w + "x" + h;
        Bitmap hit = cache.get(key);
        if (hit != null) return hit;
        if (cache.size() >= max) cache.clear();
        Bitmap b = WBg.draw(th, light, c1, c2, w, h, lite);
        cache.put(key, b);
        return b;
    }

    static Bitmap gradient(int c1, int c2) { return gradient(c1, c2, 480, 150); }

    /** Простой скруглённый градиент (обед — «огонь»). */
    static synchronized Bitmap gradient(int c1, int c2, int w, int h) {
        String key = "g" + c1 + "," + c2 + "|" + w + "x" + h;
        Bitmap hit = CACHE.get(key);
        if (hit != null) return hit;
        if (CACHE.size() >= 14) CACHE.clear();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, h, w, 0, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, w, h), 44, 44, p);
        CACHE.put(key, b);
        return b;
    }

    static int parseHex(String s, int def) {
        try {
            s = s.trim();
            if (!s.startsWith("#")) s = "#" + s;
            return 0xFF000000 | (0xFFFFFF & android.graphics.Color.parseColor(s));
        } catch (Exception e) { return def; }
    }
}
