package com.schedulewidget;

import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.util.ArrayList;

/**
 * Стекло с настоящим размытием того, что лежит ПОД ним (копия Apple Liquid Glass в пределах Android без библиотек).
 *
 * API 31+: источники (например LiquidBg и ScrollView) перерисовываются в маленький RenderNode (1/2–1/4 разрешения)
 * со сдвигом под положение панели; на узел вешается цепочка RenderEffect: размытие → насыщенность (ColorMatrix) →
 * на API 33+ линза AGSL (кромка преломляет и чуть «стягивает» фон из-за края, лёгкая дисперсия). Сверху — материал
 * Glass.GlassDrawable (OVER_BLUR): вуаль/тинт, блик, ободок, зеркальная кромка. Форма — капсула/скруглённый прямоугольник
 * (clipToOutline; в программной отрисовке — clipPath), снизу мягкая тень (elevation).
 * API 26–30, режим энергосбережения или программный Canvas: размытия нет — почти непрозрачная матовая панель (FROSTED),
 * текст под ней не просвечивает. Стили 0, 1, 9 (Glass.isSolidStyle) — как прежде, плотная карточка без размытия.
 *
 * Перезапись размытия — только когда за панелью что-то реально поменялось: сдвиг панели или источника (скролл, layout),
 * либо источник помечен грязным (тик LiquidBg, смена дня) — не чаще 15 раз в секунду. Проверка идёт в OnPreDraw,
 * т.е. только в кадрах, которые и так рисуются: в фоне и в покое работы нет. onDraw ничего не выделяет.
 *
 * Это FrameLayout: в него можно класть содержимое (вкладки, текст) — оно рисуется поверх стекла.
 */
class GlassBackdrop extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    private static final long MIN_FRAME_MS = 66;   // ≤15 fps для «грязных» источников (LiquidBg и т.п.)
    private static final int MAX_SOURCES = 4;

    private final ArrayList<View> sources = new ArrayList<>(MAX_SOURCES);
    private final float density;
    private final float radiusDp;
    private final int tint;
    private final float strength;
    private final boolean solid;
    private final Drawable solidBg;
    private Glass.GlassDrawable overBlur, frosted;
    private Blur31 blur;   // только API 31+
    private float blurDp = 24f;
    private final Path shape = new Path();
    private final android.graphics.RectF shapeR = new android.graphics.RectF();
    private float rpx;
    private boolean needRecord = true, recording, listening;
    private long lastRecord;
    private final int[] myLoc = new int[2], tmpLoc = new int[2];
    private final int[] sig = new int[4 + MAX_SOURCES * 4];
    // касание: свечение «изнутри» под пальцем и свет, бегущий к пальцу
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float glow, gx, gy, glowR, touchLx, touchLy, fLx, fLy;   // touchL* — базовый свет, fL* — свет у пальца
    private ValueAnimator glowAnim;
    private final Runnable catchUp = () -> {
        if (isAttachedToWindow() && getWindowVisibility() == VISIBLE) { needRecord = true; invalidate(); }
    };

    /**
     * Создаёт стекло. source — что лежит под панелью (LiquidBg для карточек внутри прокрутки; для плавающей панели —
     * LiquidBg, затем addSource(ScrollView)). radiusDp — скругление (≥ половины высоты — капсула), tint — подкраска
     * (0 — без), strength 0..1 — плотность вуали, как в Glass.panel.
     */
    static GlassBackdrop create(Context c, View source, float radiusDp, int tint, float strength) {
        GlassBackdrop g = new GlassBackdrop(c, radiusDp, tint, strength);
        if (source != null) g.bind(source);
        return g;
    }

    GlassBackdrop(Context c, float radiusDp, int tint, float strength) {
        super(c);
        this.radiusDp = radiusDp; this.tint = tint; this.strength = strength;
        density = c.getResources().getDisplayMetrics().density;
        solid = Glass.isSolidStyle();
        solidBg = solid ? Glass.solid(c, radiusDp, tint, strength) : null;
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rpx);
                o.setAlpha(Ui.dark ? 0.9f : 0.55f);
            }
        });
        if (!solid) setElevation(density * (strength >= 0.6f ? 8f : 4f));
    }

    /** Источник фона (заменяет прежние). Источник не должен содержать саму панель (иначе он будет пропущен). */
    void bind(View source) {
        sources.clear();
        if (source != null) sources.add(source);
        invalidateBackdrop();
    }

    /** Добавить ещё один источник; рисуются по порядку добавления (сначала фон, потом прокрутка). */
    GlassBackdrop addSource(View source) {
        if (source != null && !sources.contains(source) && sources.size() < MAX_SOURCES) sources.add(source);
        invalidateBackdrop();
        return this;
    }

    /** Радиус размытия в dp (по умолчанию 24). */
    GlassBackdrop setBlurRadius(float dp) {
        blurDp = Math.max(4f, dp);
        if (blur != null) blur.configured = false;
        invalidateBackdrop();
        return this;
    }

    /** Свет для блика кромки (доли панели, см. GlassDrawable.setLight). */
    void setLight(float x, float y) {
        touchLx = x; touchLy = y;
        if (overBlur != null) overBlur.setLight(x, y);
        if (frosted != null) frosted.setLight(x, y);
        invalidate();
    }

    /** Попросить перерисовать размытие (например, после смены дня, если источник сам не перерисовался). */
    void invalidateBackdrop() {
        needRecord = true;
        invalidate();
    }

    private boolean blurAllowed() {
        if (solid || Build.VERSION.SDK_INT < 31) return false;
        android.os.PowerManager pm = (android.os.PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        return pm == null || !pm.isPowerSaveMode();   // в энергосбережении — матовая панель без размытия
    }

    // ---------------- жизненный цикл ----------------

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (blurAllowed()) {
            if (blur == null) blur = new Blur31();
            getViewTreeObserver().addOnPreDrawListener(this);
            listening = true;
        } else blur = null;
        needRecord = true;
    }

    @Override protected void onDetachedFromWindow() {
        if (listening) { getViewTreeObserver().removeOnPreDrawListener(this); listening = false; }
        removeCallbacks(catchUp);
        if (glowAnim != null) glowAnim.cancel();
        if (blur != null) blur.release();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rpx = Math.min(radiusDp * density, Math.min(w, h) / 2f);
        if (solid && Ui.style == 1) rpx = Math.min(rpx, 10 * density);
        shape.reset();
        shapeR.set(0, 0, w, h);
        shape.addRoundRect(shapeR, rpx, rpx, Path.Direction.CW);
        if (solid) solidBg.setBounds(0, 0, w, h);
        else {
            if (overBlur == null) {
                overBlur = new Glass.GlassDrawable(radiusDp * density, tint, strength, density, Glass.GlassDrawable.OVER_BLUR);
                frosted = new Glass.GlassDrawable(radiusDp * density, tint, strength, density, Glass.GlassDrawable.FROSTED);
                touchLx = overBlur.lightX(); touchLy = overBlur.lightY();
            }
            overBlur.setBounds(0, 0, w, h);
            frosted.setBounds(0, 0, w, h);
            glowR = Math.max(w, h) * 0.45f + Math.min(w, h);
            glowP.setShader(new RadialGradient(0, 0, Math.max(1f, glowR),
                    new int[]{Ui.dark ? 0x46FFFFFF : 0x80FFFFFF, Ui.dark ? 0x14FFFFFF : 0x26FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }
        if (blur != null) blur.configured = false;
        invalidateOutline();
        needRecord = true;
    }

    // ---------------- когда пересчитывать размытие ----------------

    @Override public boolean onPreDraw() {
        if (blur == null || !isShown() || getWidth() == 0) return true;
        getLocationInWindow(myLoc);
        boolean geo = false, dirty = false;
        int i = 0;
        geo |= put(i++, myLoc[0]); geo |= put(i++, myLoc[1]); geo |= put(i++, getWidth()); geo |= put(i++, getHeight());
        for (int k = 0; k < sources.size(); k++) {
            View s = sources.get(k);
            s.getLocationInWindow(tmpLoc);
            geo |= put(i++, tmpLoc[0]); geo |= put(i++, tmpLoc[1]); geo |= put(i++, s.getScrollX()); geo |= put(i++, s.getScrollY());
            if (s.isDirty()) dirty = true;
        }
        if (geo || needRecord) record();   // скролл/сдвиг — сразу, чтобы размытие не отставало от пальца
        else if (dirty) {                  // тик фона, смена содержимого — не чаще 15 fps
            long dt = SystemClock.uptimeMillis() - lastRecord;
            if (dt >= MIN_FRAME_MS - 8) record();   // тик LiquidBg ≈66 мс: допуск, чтобы не плодить лишний catchUp-кадр
            else { removeCallbacks(catchUp); postDelayed(catchUp, MIN_FRAME_MS - dt); }
        }
        return true;
    }

    private boolean put(int i, int v) {
        if (sig[i] == v) return false;
        sig[i] = v;
        return true;
    }

    private boolean contains(View s) {   // источник — предок панели? тогда рисовать его в себя нельзя (цикл)
        android.view.ViewParent p = getParent();
        while (p instanceof View) { if (p == s) return true; p = p.getParent(); }
        return s == this;
    }

    private void record() {
        if (blur == null || getWidth() == 0 || getHeight() == 0) return;
        recording = true;
        try {
            blur.record(this);
        } finally { recording = false; }
        needRecord = false;
        lastRecord = SystemClock.uptimeMillis();
    }

    // ---------------- отрисовка ----------------

    @Override protected void onDraw(Canvas c) {
        if (solid) { solidBg.draw(c); return; }
        if (overBlur == null) return;
        boolean hw = c.isHardwareAccelerated();
        if (!hw) { c.save(); c.clipPath(shape); }
        if (blur != null && hw && !recording) {
            if (needRecord || !blur.ready()) record();
            blur.draw(c);
            overBlur.draw(c);
        } else frosted.draw(c);
        if (glow > 0.003f) {
            int s = c.save();
            c.translate(gx, gy);
            glowP.setAlpha((int) (255 * glow));
            c.drawCircle(0, 0, glowR, glowP);
            c.restoreToCount(s);
        }
        if (!hw) c.restore();
    }

    // ---------------- касание: свет «изнутри» под пальцем ----------------

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (!solid && overBlur != null) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                if (glowAnim != null) glowAnim.cancel();
                gx = e.getX(); gy = e.getY();
                glow = 1f;
                fLx = gx / Math.max(1, getWidth()); fLy = gy / Math.max(1, getHeight());
                lightTo(fLx, fLy);   // блик кромки «бежит» к пальцу
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (glowAnim == null) {
                    glowAnim = ValueAnimator.ofFloat(1f, 0f);
                    glowAnim.setDuration(480);
                    glowAnim.addUpdateListener(an -> {
                        float f = (float) an.getAnimatedValue();
                        glow = f;   // свет возвращается от пальца к базовому направлению
                        lightTo(touchLx + (fLx - touchLx) * f, touchLy + (fLy - touchLy) * f);
                        invalidate();
                    });
                }
                glowAnim.start();
            }
        }
        return super.dispatchTouchEvent(e);
    }

    /** Свет кромки во время касания (базовое направление touchLx/touchLy не меняет). */
    private void lightTo(float x, float y) {
        overBlur.setLight(x, y);
        frosted.setLight(x, y);
    }

    // ================= API 31+: RenderNode + RenderEffect =================

    @TargetApi(31)
    private static final class Blur31 {
        final RenderNode node = new RenderNode("GlassBackdrop");
        boolean configured;
        float scale = 3f;
        int pad;

        boolean ready() { return configured && node.hasDisplayList(); }

        void release() { node.discardDisplayList(); configured = false; }

        void configure(GlassBackdrop g) {
            int w = g.getWidth(), h = g.getHeight();
            float d = g.density;
            float blurPx = g.blurDp * d;
            scale = Math.max(2f, Math.min(4f, blurPx / 12f));   // размываем в 1/2–1/4 разрешения
            float bezelPx = Math.min(Math.min(w, h) * 0.5f, Math.max(8 * d, Math.min(18 * d, g.rpx)));
            pad = (int) Math.ceil(blurPx + bezelPx * 0.6f);   // поле вокруг панели: размытию и линзе нужен фон «из-за края»
            int nw = (int) Math.ceil((w + 2f * pad) / scale), nh = (int) Math.ceil((h + 2f * pad) / scale);
            node.setPosition(0, 0, nw, nh);
            float rb = blurPx / scale;
            RenderEffect e = RenderEffect.createBlurEffect(rb, rb, Shader.TileMode.CLAMP);
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(Ui.dark ? 1.35f : 1.6f);   // «яркость» стекла: цвета фона чуть сочнее
            if (!Ui.dark) {
                ColorMatrix lift = new ColorMatrix(new float[]{
                        0.96f, 0, 0, 0, 12,
                        0, 0.96f, 0, 0, 12,
                        0, 0, 0.96f, 0, 12,
                        0, 0, 0, 1, 0});
                cm.postConcat(lift);
            }
            e = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm), e);
            if (Build.VERSION.SDK_INT >= 33) {
                RenderEffect lens = Lens33.effect(pad / scale, pad / scale, w / scale, h / scale, g.rpx / scale, bezelPx / scale);
                if (lens != null) e = RenderEffect.createChainEffect(lens, e);
            }
            node.setRenderEffect(e);
            configured = true;
        }

        void record(GlassBackdrop g) {
            if (!configured) configure(g);
            int nw = node.getWidth(), nh = node.getHeight();
            RecordingCanvas rc = node.beginRecording(nw, nh);
            try {
                rc.scale(1f / scale, 1f / scale);
                rc.translate(pad, pad);
                rc.drawColor(Ui.BG);   // непрозрачная основа (как у root): под размытием ничего «острого» не просвечивает
                g.getLocationInWindow(g.myLoc);
                for (int k = 0; k < g.sources.size(); k++) {
                    View s = g.sources.get(k);
                    if (s.getVisibility() != VISIBLE || s.getWidth() == 0 || g.contains(s)) continue;
                    s.getLocationInWindow(g.tmpLoc);
                    int save = rc.save();
                    rc.translate(g.tmpLoc[0] - g.myLoc[0], g.tmpLoc[1] - g.myLoc[1]);
                    rc.clipRect(0, 0, s.getWidth(), s.getHeight());
                    android.view.View child = null;
                    if (s instanceof android.widget.ScrollView && ((android.widget.ScrollView) s).getChildCount() == 1)
                        child = ((android.widget.ScrollView) s).getChildAt(0);
                    if (child != null) {
                        // API 31+: s.draw() рисует EdgeEffect (растяжение применяется к записываемому узлу) — рисуем только ребёнка
                        if (child.getVisibility() == VISIBLE) {
                            if (((android.view.ViewGroup) s).getClipToPadding())  // как dispatchDraw ScrollView
                                rc.clipRect(s.getPaddingLeft(), s.getPaddingTop(),
                                        s.getWidth() - s.getPaddingRight(), s.getHeight() - s.getPaddingBottom());
                            rc.translate(child.getLeft() - s.getScrollX(), child.getTop() - s.getScrollY());
                            child.draw(rc);
                        }
                    } else {
                        rc.translate(-s.getScrollX(), -s.getScrollY());   // View.draw() свою прокрутку не применяет
                        s.draw(rc);   // дети рисуются своими RenderNode: дёшево, без перерисовки контента
                    }
                    rc.restoreToCount(save);
                }
            } finally {
                node.endRecording();
            }
        }

        void draw(Canvas c) {
            int s = c.save();
            c.translate(-pad, -pad);
            c.scale(scale, scale);
            c.drawRenderNode(node);
            c.restoreToCount(s);
        }
    }

    // ================= API 33+: линза AGSL =================

    @TargetApi(33)
    private static final class Lens33 {
        /** Кромка как выпуклая линза: у края берём фон чуть снаружи (свет «загибается» внутрь), с лёгкой дисперсией R/B. */
        private static final String SRC =
                "uniform shader content;\n" +
                "uniform float2 origin;\n" +
                "uniform float2 hsize;\n" +
                "uniform float radius;\n" +
                "uniform float bezel;\n" +
                "float sdRR(float2 p, float2 b, float r) {\n" +
                "  float2 q = abs(p) - b + float2(r, r);\n" +
                "  return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;\n" +
                "}\n" +
                "half4 main(float2 xy) {\n" +
                "  float2 p = xy - origin - hsize;\n" +
                "  float d = sdRR(p, hsize, radius);\n" +
                "  if (d > 0.0 || d < -bezel) { return content.eval(xy); }\n" +
                "  float t = 1.0 + d / bezel;\n" +
                "  float k = t * t * t;\n" +
                "  float e = 0.5;\n" +
                "  float2 g = float2(sdRR(p + float2(e, 0.0), hsize, radius) - sdRR(p - float2(e, 0.0), hsize, radius),\n" +
                "                    sdRR(p + float2(0.0, e), hsize, radius) - sdRR(p - float2(0.0, e), hsize, radius));\n" +
                "  float gl = length(g);\n" +
                "  float2 n = gl > 0.0001 ? g / gl : float2(0.0, 0.0);\n" +
                "  float2 off = n * (k * bezel * 0.55);\n" +
                "  half4 c = content.eval(xy + off);\n" +
                "  half rr = content.eval(xy + off * 1.12).r;\n" +
                "  half bb = content.eval(xy + off * 0.88).b;\n" +
                "  c.r = rr;\n" +
                "  c.b = bb;\n" +
                "  half lift = half(k * 0.07);\n" +
                "  c.rgb = min(c.rgb + half3(lift, lift, lift) * c.a, half3(c.a, c.a, c.a));\n" +
                "  return c;\n" +
                "}\n";

        static RenderEffect effect(float ox, float oy, float w, float h, float radius, float bezel) {
            try {
                RuntimeShader s = new RuntimeShader(SRC);
                s.setFloatUniform("origin", ox, oy);
                s.setFloatUniform("hsize", w / 2f, h / 2f);
                s.setFloatUniform("radius", Math.min(radius, Math.min(w, h) / 2f));
                s.setFloatUniform("bezel", Math.max(1f, bezel));
                return RenderEffect.createRuntimeShaderEffect(s, "content");
            } catch (Throwable t) {   // шейдер не собрался на этом GPU/версии — остаётся размытие без линзы
                android.util.Log.w("GlassBackdrop", "lens shader off", t);
                return null;
            }
        }
    }
}
