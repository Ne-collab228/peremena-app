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

    /** Режим: 0 — как в системе, 1 — светлая, 2 — тёмная. */
    static int mode(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("mode", 0); }

    static void setMode(Context c, int m) { c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("mode", m).apply(); }

    /** Вызывать в onCreate до super.onCreate: выставляет цвета и тему окна. */
    static void init(android.app.Activity a) {
        int m = mode(a);
        boolean sys = (a.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        dark = m == 2 || (m == 0 && sys);
        if (dark) {
            ACCENT = 0xFF3F6FCC; ACCENT_TEXT = 0xFF8FB4FF;
            BG = 0xFF11151C; CARD = 0xFF1C222D; CARD_RUN = 0xFF223557; BADGE_OFF = 0xFF2A3240;
            TEXT = 0xFFE9EDF5; MUTED = 0xFF93A0B8; HINT = 0xFF5B6679;
        } else {
            ACCENT = 0xFF2A5298; ACCENT_TEXT = 0xFF2A5298;
            BG = 0xFFF2F4F9; CARD = 0xFFFFFFFF; CARD_RUN = 0xFFE3ECFF; BADGE_OFF = 0xFFE6EAF2;
            TEXT = 0xFF1B2433; MUTED = 0xFF7A8499; HINT = 0xFFB0B8C8;
        }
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
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    static TextView pill(Context c, String s, int bg, int fg) {
        TextView t = text(c, s, 13, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setBackground(round(c, bg, 18));
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams margins(Context c, LinearLayout.LayoutParams p, float l, float t, float r, float b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }
}
