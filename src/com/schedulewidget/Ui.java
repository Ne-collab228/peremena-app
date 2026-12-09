package com.schedulewidget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Мелкие помощники для программной вёрстки. */
class Ui {
    static int ACCENT = 0xFF2A5298, ACCENT_TEXT = 0xFF2A5298;
    static int BG = 0xFFF2F4F9, CARD = 0xFFFFFFFF, CARD_RUN = 0xFFE3ECFF, BADGE_OFF = 0xFFE6EAF2;
    static int TEXT = 0xFF1B2433, MUTED = 0xFF7A8499, HINT = 0xFFB0B8C8;
    static boolean dark;
    static float SCALE = 1f;   // масштаб текста приложения (настройка «Размер текста»)
    static int style;   // 0 обычный, 1 Nothing, 2 чёрный (AMOLED), 3 авиация, 4 океан, 5 закат, 6 лес, 7 сирень, 8 киберпанк, 9 бумага
    static final String[] STYLES = {"Обычный", "Nothing", "Чёрный", "Авиация", "Океан", "Закат", "Лес", "Сирень", "Киберпанк", "Бумага", "Стекло"};

    /** Стиль всегда тёмный (чёрный, авиация, киберпанк). */
    /** Тёмная ли тема по режиму и системе, без учёта стиля (для превью стилей). */
    static boolean modeDark(Context c) {
        int m = mode(c);
        boolean sys = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return m == 2 || (m == 0 && sys);
    }

    static boolean forcedDark(int st) { return st == 2 || st == 3 || st == 8; }

    /** Стиль всегда светлый (бумага). */
    static boolean forcedLight(int st) { return st == 9; }

    // Полная палитра: BG, CARD, ACCENT, TEXT, шапка1, шапка2, ACCENT_TEXT, CARD_RUN, BADGE_OFF, MUTED, HINT
    private static int[] full(int st, boolean dk) {
        if (st < 0 || st >= STYLES.length) st = 0;
        if (forcedDark(st)) dk = true;
        if (forcedLight(st)) dk = false;
        switch (st) {
            case 1:
                return dk ? new int[]{0xFF000000, 0xFF101010, 0xFFD71921, 0xFFFFFFFF, 0xFF000000, 0xFF1A1A1A, 0xFFFF4D55, 0xFF2A1214, 0xFF1C1C1C, 0xFF8C8C8C, 0xFF555555}
                          : new int[]{0xFFF2F2F2, 0xFFFFFFFF, 0xFFD71921, 0xFF000000, 0xFF000000, 0xFF1A1A1A, 0xFFD71921, 0xFFFBE4E5, 0xFFE4E4E4, 0xFF6E6E6E, 0xFFB0B0B0};
            case 2:
                return new int[]{0xFF000000, 0xFF0B0B0B, 0xFF3F6FCC, 0xFFEDEDED, 0xFF000000, 0xFF0B0B0B, 0xFF8FB4FF, 0xFF14233F, 0xFF1A1A1A, 0xFF8A8A8A, 0xFF6A6A6A};
            case 3:
                return new int[]{0xFF070D18, 0xFF0F1828, 0xFF946000, 0xFFE6F0FF, 0xFF070D18, 0xFF14284A, 0xFFFFC233, 0xFF1B2A47, 0xFF16233A, 0xFF7F9BBF, 0xFF5F7597};
            case 4:
                return dk ? new int[]{0xFF0A1620, 0xFF11232F, 0xFF1673A8, 0xFFE4F1F8, 0xFF06223B, 0xFF0E6A99, 0xFF5CC0F0, 0xFF143E58, 0xFF1B3342, 0xFF8FA9BA, 0xFF52697A}
                          : new int[]{0xFFF0F6FA, 0xFFFFFFFF, 0xFF0E6BA8, 0xFF0F2233, 0xFF0A2E5C, 0xFF0F6E9C, 0xFF0E6BA8, 0xFFD8EBF7, 0xFFE1EBF2, 0xFF52677A, 0xFFA9B9C6};
            case 5:
                return dk ? new int[]{0xFF1A0F12, 0xFF2A1A1D, 0xFFB83A28, 0xFFF7E8E2, 0xFF8E2A1A, 0xFF7A1850, 0xFFFF8A65, 0xFF4A2420, 0xFF38252A, 0xFFB99A93, 0xFF74605C}
                          : new int[]{0xFFFFF5EF, 0xFFFFFFFF, 0xFFB83A28, 0xFF2B1712, 0xFFB83A1E, 0xFFA3195B, 0xFFB83A28, 0xFFFFE3D6, 0xFFF6E5DC, 0xFF7A5A50, 0xFFC9AFA5};
            case 6:
                return dk ? new int[]{0xFF0C1510, 0xFF15231A, 0xFF2E7D4F, 0xFFE3F1E7, 0xFF0F3A24, 0xFF23704A, 0xFF7FD39B, 0xFF1D4029, 0xFF203327, 0xFF8FAA98, 0xFF58705F}
                          : new int[]{0xFFF1F6F1, 0xFFFFFFFF, 0xFF276F47, 0xFF14261B, 0xFF164E32, 0xFF2A7A50, 0xFF276F47, 0xFFDCEFE1, 0xFFE3ECE4, 0xFF55695B, 0xFFAEBFB3};
            case 7:
                return dk ? new int[]{0xFF130F1C, 0xFF1E1830, 0xFF7048C0, 0xFFEEE8F8, 0xFF3A1F78, 0xFF6B3A9E, 0xFFC4A8FF, 0xFF35285A, 0xFF2B2340, 0xFFA196BA, 0xFF6A6080}
                          : new int[]{0xFFF6F3FB, 0xFFFFFFFF, 0xFF6A3FB5, 0xFF211633, 0xFF4B2A8C, 0xFF7B3FA8, 0xFF6A3FB5, 0xFFE7DDF8, 0xFFEAE5F3, 0xFF665C7E, 0xFFB8B0CB};
            case 8:
                return new int[]{0xFF0A0612, 0xFF150D24, 0xFFB0127A, 0xFFF2EAFF, 0xFF1B0B3A, 0xFF9C1070, 0xFF00E5FF, 0xFF2A0F3D, 0xFF1F1433, 0xFF9F8FC0, 0xFF62558A};
            case 9:
                return new int[]{0xFFF6EFE2, 0xFFFFFBF2, 0xFF8A4B14, 0xFF2E2417, 0xFF6B3F18, 0xFF94592A, 0xFF8A4B14, 0xFFF0E1C6, 0xFFEADFCB, 0xFF6E5E48, 0xFFBFB197};
            case 10:
                return dk ? new int[]{0xFF0A0E24, 0xFF161B3A, 0xFF0A74E8, 0xFFEAF0FF, 0xFF1A2260, 0xFF2D3A9A, 0xFF64D2FF, 0xFF1E2A5E, 0xFF1C2347, 0xFF9AA7CC, 0xFF5F6B94}
                          : new int[]{0xFFEAF0FB, 0xFFFFFFFF, 0xFF0A6FE8, 0xFF0B1426, 0xFF1D6FE0, 0xFF5AA8FF, 0xFF0A63D1, 0xFFDCEBFF, 0xFFDDE6F5, 0xFF55637D, 0xFFA3B0C6};
            default:
                return dk ? new int[]{0xFF11151C, 0xFF1C222D, 0xFF3F6FCC, 0xFFE9EDF5, 0xFF16305F, 0xFF2F5AA8, 0xFF8FB4FF, 0xFF223557, 0xFF2A3240, 0xFF93A0B8, 0xFF5B6679}
                          : new int[]{0xFFF2F4F9, 0xFFFFFFFF, 0xFF2A5298, 0xFF1B2433, 0xFF1E3C72, 0xFF3A6BC4, 0xFF2A5298, 0xFFE3ECFF, 0xFFE6EAF2, 0xFF7A8499, 0xFFB0B8C8};
        }
    }

    /** Палитра стиля без смены глобальных Ui.*: {BG, CARD, ACCENT, TEXT, шапка1, шапка2}. */
    static int[] palette(int style, boolean systemDark) {
        int[] f = full(style, systemDark);
        return new int[]{f[0], f[1], f[2], f[3], f[4], f[5]};
    }

    static int style(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
        if (!p.getBoolean("glass1", false)) {   // один раз переводим всех со стилем «Обычный» на «Стекло»
            int old = p.getInt("style", 10);
            p.edit().putBoolean("glass1", true).putInt("style", old == 0 ? 10 : old).apply();
            return old == 0 ? 10 : old;
        }
        return p.getInt("style", 10);
    }

    static void setStyle(Context c, int s) { c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("style", s).apply(); }

    /** Шрифты стилей: res/font/f_*.ttf (обычный, жирный); у стиля 0 — системный. */
    private static final int[][] FONTS = {
        {0, 0},
        {R.font.f_nothing, R.font.f_nothing_bold},
        {R.font.f_black, R.font.f_black_bold},
        {R.font.f_aviation, R.font.f_aviation_bold},
        {R.font.f_ocean, R.font.f_ocean_bold},
        {R.font.f_sunset, R.font.f_sunset_bold},
        {R.font.f_forest, R.font.f_forest_bold},
        {R.font.f_lilac, R.font.f_lilac_bold},
        {R.font.f_cyber, R.font.f_cyber_bold},
        {R.font.f_paper, R.font.f_paper_bold},
        {R.font.f_glass, R.font.f_glass_bold},
    };
    private static final android.graphics.Typeface[][] FONT_CACHE = new android.graphics.Typeface[FONTS.length][2];

    /** Шрифт текущего стиля; при любой ошибке — системный (синтетическая жирность). */
    static synchronized android.graphics.Typeface typeface(Context c, boolean bold) {
        int s = (style >= 0 && style < FONTS.length) ? style : 0, b = bold ? 1 : 0;
        android.graphics.Typeface tf = FONT_CACHE[s][b];
        if (tf == null) {
            try {
                if (FONTS[s][b] != 0) tf = c.getApplicationContext().getResources().getFont(FONTS[s][b]);
            } catch (Throwable e) { tf = null; }
            if (tf == null) tf = bold ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT;
            FONT_CACHE[s][b] = tf;
        }
        return tf;
    }

    /** Режим: 0 — как в системе, 1 — светлая, 2 — тёмная. */
    static int mode(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("mode", 0); }

    static void setMode(Context c, int m) { c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("mode", m).apply(); }

    /** Тёмная ли тема с учётом режима, системы и стиля (чёрный и авиация всегда тёмные). */
    static boolean isDark(Context c) {
        int m = mode(c), st = style(c);
        boolean sys = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (forcedLight(st)) return false;
        return m == 2 || (m == 0 && sys) || forcedDark(st);
    }

    /** Вызывать в onCreate до super.onCreate: выставляет цвета и тему окна. */
    static void init(android.app.Activity a) {
        style = style(a);
        SCALE = AppStyle.scale(a) / 100f;
        dark = isDark(a);
        int[] f = full(style, dark);
        BG = f[0]; CARD = f[1]; ACCENT = f[2]; TEXT = f[3];
        ACCENT_TEXT = f[6]; CARD_RUN = f[7]; BADGE_OFF = f[8]; MUTED = f[9]; HINT = f[10];
        a.setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
    }

    static int dialogTheme() {
        return dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp * SCALE);
        t.setTextColor(color);
        t.setTypeface(typeface(c, bold));
        return t;
    }

    static TextView pill(Context c, String s, int bg, int fg) {
        TextView t = text(c, s, 13, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setBackground(!Glass.isSolidStyle() ? Glass.panel(c, 18, bg, fg == 0xFFFFFFFF ? 0.9f : 0.6f) : round(c, bg, 18));
        Anim.press(t);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams margins(Context c, LinearLayout.LayoutParams p, float l, float t, float r, float b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }
}
