package com.schedulewidget;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** Анимации интерфейса: нажатие, появление списка, плавная смена стиля. */
class Anim {
    /** Включается перед recreate(): новая Activity плавно проявляется. */
    static boolean fadeInNext;

    /** Пружинящее нажатие: кнопка чуть сжимается, при отпускании возвращается с «отскоком». */
    static void press(final View v) {
        v.setClickable(true);
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x.animate().scaleX(0.95f).scaleY(0.95f).setStartDelay(0).setDuration(90).setInterpolator(new DecelerateInterpolator()).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    x.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(220).setInterpolator(new OvershootInterpolator(2.5f)).start();
                    break;
                default: break;
            }
            return false;   // клики обрабатываются как обычно
        });
    }

    /** Дети контейнера по очереди выезжают снизу с проявлением (не больше 14 штук, чтобы не тормозить). */
    static void stagger(ViewGroup g) {
        int n = Math.min(g.getChildCount(), 14);
        float dy = 18 * g.getResources().getDisplayMetrics().density;
        for (int i = 0; i < n; i++) {
            View c = g.getChildAt(i);
            c.setAlpha(0f);
            c.setTranslationY(dy);
            c.animate().alpha(1f).translationY(0f).setStartDelay(i * 35L).setDuration(300)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
        for (int i = n; i < g.getChildCount(); i++) { g.getChildAt(i).setAlpha(1f); g.getChildAt(i).setTranslationY(0f); }
    }

    /** Содержимое вкладки въезжает со стороны направления перехода (dir: 1 — вправо, -1 — влево). */
    static void slideIn(View v, int dir) {
        float dx = dir * 40 * v.getResources().getDisplayMetrics().density;
        v.setTranslationX(dx);
        v.setAlpha(0f);
        v.animate().translationX(0f).alpha(1f).setStartDelay(0).setDuration(260).setInterpolator(new DecelerateInterpolator(1.5f)).start();
    }

    /** Смена стиля без вспышки: гасим экран, пересоздаём, новая Activity проявляется. */
    static void recreateFade(final Activity a) {
        View root = a.getWindow().getDecorView();
        root.animate().alpha(0f).setStartDelay(0).setDuration(140).withEndAction(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            fadeInNext = true;
            a.recreate();
        }).start();
    }

    /** Вызывать после setContentView: проявляет экран, если перед этим была смена стиля. */
    static void fadeInIfNeeded(Activity a) {
        if (!fadeInNext) return;
        fadeInNext = false;
        View root = a.getWindow().getDecorView();
        root.setAlpha(0f);
        root.animate().alpha(1f).setStartDelay(0).setDuration(260).start();
    }
}
