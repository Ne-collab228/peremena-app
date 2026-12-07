package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/** Внешний вид виджета: цвета, прозрачность, размер текста. */
class WStyle {
    static final String[] NAMES = {"Океан", "Закат", "Лес", "Ночь", "Сирень", "Nothing", "Чёрный", "Авиация", "Киберпанк", "Бумага", "Свой"};
    static final int[][] PRESETS = {
        {0xFF1E3C72, 0xFF2A5298}, {0xFFFF512F, 0xFFDD2476}, {0xFF134E5E, 0xFF4C9A6A},
        {0xFF232526, 0xFF485563}, {0xFF667EEA, 0xFF764BA2},
        {0xFF000000, 0xFF2B2B2B}, {0xFF000000, 0xFF000000}, {0xFF0A1F3D, 0xFF1F4E8C},
        {0xFF1B0B3A, 0xFF9C1070}, {0xFF6B3F18, 0xFF94592A}};
    static final int CUSTOM = 10;

    int theme, c1, c2, alpha, scale;   // alpha 30..100 %, scale 80..130 %

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("w", Context.MODE_PRIVATE); }

    static WStyle get(Context c) {
        SharedPreferences p = sp(c);
        WStyle s = new WStyle();
        if (!p.contains("v2")) {   // в старых версиях «Свой» имел номер 5
            if (p.getInt("theme_all", 0) == 5) p.edit().putInt("theme_all", 8).apply();   // тогда «Свой» = 8
            p.edit().putBoolean("v2", true).apply();
        }
        if (!p.contains("v3")) {   // до v3 «Свой» имел номер 8, теперь CUSTOM
            if (p.getInt("theme_all", 0) == 8) p.edit().putInt("theme_all", CUSTOM).apply();
            p.edit().putBoolean("v3", true).apply();
        }
        s.theme = Math.max(0, Math.min(CUSTOM, p.getInt("theme_all", 0)));
        s.alpha = p.getInt("alpha", 100);
        s.scale = p.getInt("scale", 100);
        if (s.theme == CUSTOM) { s.c1 = p.getInt("c1", 0xFF1E3C72); s.c2 = p.getInt("c2", 0xFF2A5298); }
        else { s.c1 = PRESETS[s.theme][0]; s.c2 = PRESETS[s.theme][1]; }
        return s;
    }

    static void putTheme(Context c, int t) { sp(c).edit().putInt("theme_all", t).apply(); }
    static void putCustom(Context c, int c1, int c2) { sp(c).edit().putInt("theme_all", CUSTOM).putInt("c1", c1).putInt("c2", c2).apply(); }
    static void putAlpha(Context c, int a) { sp(c).edit().putInt("alpha", a).apply(); }
    static void putScale(Context c, int a) { sp(c).edit().putInt("scale", a).apply(); }

    private static final java.util.HashMap<Long, Bitmap> CACHE = new java.util.HashMap<>();

    /** Скруглённый градиент для фона виджета. */
    Bitmap bitmap() { return gradient(c1, c2); }
    Bitmap bitmap(int w, int h) { return gradient(c1, c2, w, h); }

    static Bitmap gradient(int c1, int c2) { return gradient(c1, c2, 480, 150); }

    static synchronized Bitmap gradient(int c1, int c2, int w, int h) {
        long key = (((long) c1 << 32) ^ (c2 & 0xFFFFFFFFL)) * 31 + w * 1000L + h;
        Bitmap hit = CACHE.get(key);
        if (hit != null) return hit;
        if (CACHE.size() > 8) CACHE.clear();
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
