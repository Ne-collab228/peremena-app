package com.schedulewidget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** iOS-переключатель: капсула 51×31dp, бегунок-круг, пружинная анимация. Цвет включённого — Ui.ACCENT. */
class GlassSwitch extends View {
    interface OnChange { void on(boolean checked); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private boolean checked;
    private float pos;   // 0..1 (может чуть вылетать за границы из-за пружины)
    private OnChange listener;
    private ValueAnimator anim;

    GlassSwitch(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        super.setOnClickListener(v -> toggle());
    }

    @Override public CharSequence getAccessibilityClassName() { return android.widget.Switch.class.getName(); }

    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(checked);
        info.setText(checked ? "Включено" : "Выключено");
    }

    @Override public boolean onKeyUp(int code, android.view.KeyEvent e) {
        if (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER || code == android.view.KeyEvent.KEYCODE_SPACE) {
            toggle();
            return true;
        }
        return super.onKeyUp(code, e);
    }

    void setOnChange(OnChange l) { listener = l; }

    boolean isChecked() { return checked; }

    /** Без анимации и без колбэка. */
    void setChecked(boolean c) {
        checked = c; pos = c ? 1 : 0; setSelected(c);
        if (anim != null) anim.cancel();
        invalidate();
    }

    void toggle() {
        checked = !checked;
        setSelected(checked);
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, checked ? 1f : 0f);
        anim.setDuration(380);
        anim.setInterpolator(Glass.spring(0.7f));
        anim.addUpdateListener(a -> { pos = (Float) a.getAnimatedValue(); invalidate(); });
        anim.start();
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        if (listener != null) listener.on(checked);
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension((int) (51 * d), (int) (31 * d)); }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float t = Math.max(0f, Math.min(1f, pos));
        int off = Ui.dark ? 0x4DFFFFFF : 0x40788090;
        int on = Ui.ACCENT;
        int col = blend(off, on, t);
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        r.set(0, 0, w, h);
        cv.drawRoundRect(r, h / 2, h / 2, p);
        float m = 2 * d, k = h - 2 * m, x = m + (w - 2 * m - k) * pos;
        if (!Glass.isSolidStyle()) {   // мягкая тень и лёгкий блик у бегунка
            p.setColor(0x33000000);
            cv.drawCircle(x + k / 2, m + k / 2 + d, k / 2, p);
        }
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(x + k / 2, m + k / 2, k / 2, p);
        if (!Glass.isSolidStyle()) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, d * 0.5f));
            p.setColor(0x22000000);
            cv.drawCircle(x + k / 2, m + k / 2, k / 2, p);
        }
    }

    private static int blend(int a, int b, float t) {
        int r = 0;
        for (int s = 24; s >= 0; s -= 8) r |= ((int) (((a >>> s) & 255) * (1 - t) + ((b >>> s) & 255) * t) & 255) << s;
        return r;
    }

    /** Строка настроек: слева подпись, справа переключатель. */
    static LinearLayout row(Context c, String label, boolean on, OnChange l) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, label, 15, Ui.TEXT, false);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final GlassSwitch s = new GlassSwitch(c);
        s.setChecked(on);
        s.setOnChange(l);
        t.setOnClickListener(v -> s.toggle());
        s.setContentDescription(label);
        row.addView(s, new LinearLayout.LayoutParams(-2, -2));
        row.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6));
        return row;
    }
}
