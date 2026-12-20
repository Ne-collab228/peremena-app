package com.schedulewidget;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    int tab;                       // 0 — расписание, 1 — настройки
    int sel;                       // выбранный день 0..5 (пн..сб)
    int week;                      // 0 — эта неделя, 1 — следующая
    LinearLayout weekRow;
    LinearLayout head, chips, list;
    TextView tabSched, tabSet;
    TextView hLabel, hMain, hSub, hTimer, hCap;
    DotText hDots;
    ProgressBar hBar;
    FrameLayout pvBox;
    View pvView;
    String pvSig = "";
    boolean lastLunch, heroDirty;
    ObjectAnimator pulse, headPulse;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Runnable tick = new Runnable() {
        @Override public void run() { updateHeader(); handler.postDelayed(this, 1000); }
    };

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putInt("sel", sel);
        out.putInt("week", week);
    }

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        Schedule.prune(this);
        sel = Math.min(5, Schedule.dowOf(Calendar.getInstance()));
        if (AppStyle.startDay(this) > 0) sel = AppStyle.startDay(this) - 1;
        tab = AppStyle.startTab(this);
        if (b != null) { tab = b.getInt("tab", tab); sel = b.getInt("sel", sel); week = b.getInt("week", 0); }   // пересоздание (смена стиля) — остаёмся на месте

        // прозрачные системные панели: контент идёт под ними, иконки светлые/тёмные по теме
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        int sysFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!Ui.dark) sysFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(sysFlags);

        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        bg = new LiquidBg(this);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        // ----- прокручиваемая страница -----
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // большой заголовок в стиле iOS
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 16), 0);
        title = Ui.text(this, Ui.style == 1 ? "ПЕРЕМЕНА●" : "Перемена", Ui.style == 1 ? 26 : 34, Ui.TEXT, true);
        if (Ui.style == 1) {
            title.setLetterSpacing(0.08f);
            android.text.SpannableString ts = new android.text.SpannableString(title.getText());
            ts.setSpan(new android.text.style.ForegroundColorSpan(0xFFD71921), ts.length() - 1, ts.length(), 0);
            title.setText(ts);
        }
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView wid = Ui.pill(this, "＋ Виджет", Ui.ACCENT, 0xFFFFFFFF);
        wid.setOnClickListener(v -> addWidget());
        top.addView(wid);
        TextView moon = Ui.pill(this, Ui.dark ? "🌙" : "☀", Ui.ACCENT, 0xFFFFFFFF);
        moon.setOnClickListener(v -> {
            if (Ui.forcedDark(Ui.style(this)) || Ui.forcedLight(Ui.style(this))) {   // у этих стилей тема фиксирована: кнопка возвращает стиль «Стекло»
                Ui.setStyle(this, 10);
                Toast.makeText(this, "Стиль: Стекло", Toast.LENGTH_SHORT).show();
                Anim.recreateFade(this);
                return;
            }
            int m = (Ui.mode(this) + 1) % 3;
            Ui.setMode(this, m);
            Toast.makeText(this, "Тема: " + (m == 0 ? "как в системе" : m == 1 ? "светлая" : "тёмная"), Toast.LENGTH_SHORT).show();
            Anim.recreateFade(this);
        });
        top.addView(moon, Ui.margins(this, Ui.lp(-2, -2), 8, 0, 0, 0));
        topBar = top;
        page.addView(top, Ui.margins(this, Ui.lp(-1, -2), 0, 6, 0, 10));

        // карточка «что сейчас» — стеклянная
        head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        hLabel = Ui.text(this, "", 11, Ui.MUTED, true);
        head.addView(hLabel);
        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        hMain = Ui.text(this, "", 22, Ui.TEXT, true);
        hSub = Ui.text(this, "", 13, Ui.MUTED, false);
        left.addView(hMain);
        left.addView(hSub);
        mid.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        hTimer = Ui.text(this, "", 32, Ui.TEXT, true);
        hCap = Ui.text(this, "", 11, Ui.MUTED, false);
        if (Ui.style == 1) {   // Nothing: точечные цифры вместо обычного таймера
            hDots = new DotText(this);
            hDots.setDot(4.5f);
            hDots.setColor(Ui.TEXT);
            right.addView(hDots);
        } else right.addView(hTimer);
        right.addView(hCap);
        mid.addView(right);
        head.addView(mid, Ui.margins(this, Ui.lp(-1, -2), 0, 4, 0, 0));
        hBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        hBar.setMax(100);
        hBar.setProgressDrawable(getDrawable(R.drawable.bar));
        head.addView(hBar, Ui.margins(this, Ui.lp(-1, Ui.dp(this, 4)), 0, 12, 0, 0));
        styleHero(false);
        heroGlass = GlassBackdrop.create(this, bg, 28, 0, 0.6f);   // настоящее стекло: размывает живой фон за карточкой
        heroGlass.addView(head, new FrameLayout.LayoutParams(-1, -2));
        page.addView(heroGlass, Ui.margins(this, Ui.lp(-1, -2), 16, 0, 16, 0));

        // ----- переключатель недели -----
        weekRow = new LinearLayout(this);
        page.addView(weekRow, Ui.margins(this, Ui.lp(-1, -2), 16, 12, 16, 0));

        // ----- полоска дней (стеклянная капсула) -----
        chips = new LinearLayout(this);
        chips.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        chips.setBackground(Glass.panel(this, 24));
        page.addView(chips, Ui.margins(this, Ui.lp(-1, -2), 16, 8, 16, 2));

        // ----- содержимое -----
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 120));
        page.addView(list);
        sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(page);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // ----- плавающая стеклянная панель вкладок со скользящим индикатором -----
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        tabBar = new FrameLayout(this) {
            float x0, base;
            boolean moved;
            android.view.VelocityTracker tv;

            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); moved = false; }
                else if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && Math.abs(e.getRawX() - x0) > slop) {
                    base = tab * tabW;   // начинаем тащить индикатор от текущей вкладки
                    tabInd.animate().cancel();
                    tv = android.view.VelocityTracker.obtain();
                    return true;
                }
                return false;
            }

            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        if (tv == null) {
                            if (Math.abs(e.getRawX() - x0) <= slop) return true;   // дрожание пальца — это тап, а не перетаскивание
                            tv = android.view.VelocityTracker.obtain(); base = tab * tabW;
                        }
                        tv.addMovement(e);
                        moved = true;
                        float x = Math.max(0, Math.min(tabW, base + (e.getRawX() - x0)));
                        tabInd.setTranslationX(x);
                        float f = x / tabW;   // подписи плавно перекрашиваются за индикатором
                        tabSched.setTextColor(mixColor(0xFFFFFFFF, Ui.MUTED, f));
                        tabSet.setTextColor(mixColor(Ui.MUTED, 0xFFFFFFFF, f));
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        float vx = 0;
                        if (tv != null) { tv.addMovement(e); tv.computeCurrentVelocity(1000); vx = tv.getXVelocity(); tv.recycle(); tv = null; }
                        if (!moved) return true;
                        float x = tabInd.getTranslationX();
                        float fv = 900 * getResources().getDisplayMetrics().density / 2.75f;
                        int target = (vx > fv) ? 1 : (vx < -fv) ? 0 : (x > tabW / 2f ? 1 : 0);
                        if (e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) target = tab;
                        tabInd.setTag(-1);   // заставит render() доанимировать индикатор из текущей позиции
                        if (target != tab) { tab = target; render(); }
                        else updateTabs();   // вернулись на ту же вкладку: просто доанимировать индикатор, без пересборки экрана
                        return true;
                    }
                    default: return true;
                }
            }
        };
        tabInd = new View(this);
        tabInd.setBackground(Glass.panel(this, 26, Ui.ACCENT, 0.85f));
        final int tw = Ui.dp(this, 150), th = Ui.dp(this, 52), pad = Ui.dp(this, 5);
        tabBar.addView(tabInd, new FrameLayout.LayoutParams(tw, th - 2 * pad + Ui.dp(this, 2), Gravity.START));
        ((FrameLayout.LayoutParams) tabInd.getLayoutParams()).setMargins(pad, pad, 0, pad);
        LinearLayout tabs = new LinearLayout(this);
        tabSched = Ui.text(this, "📅  Расписание", 14, 0xFFFFFFFF, true);
        tabSet = Ui.text(this, "⚙  Настройки", 14, Ui.MUTED, true);
        for (TextView t : new TextView[]{tabSched, tabSet}) { t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        tabSched.setOnClickListener(v -> { if (tab != 0) { tab = 0; render(); } });
        tabSet.setOnClickListener(v -> { if (tab != 1) { tab = 1; render(); } });
        Anim.press(tabSched); Anim.press(tabSet);
        tabs.addView(tabSched, new LinearLayout.LayoutParams(tw, th - 2 * pad));
        tabs.addView(tabSet, new LinearLayout.LayoutParams(tw, th - 2 * pad));
        tabs.setPadding(pad, pad, pad, pad);
        tabBar.addView(tabs, new FrameLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams tbp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tbp.bottomMargin = Ui.dp(this, 18);
        tabGlass = GlassBackdrop.create(this, bg, 32, 0, 0.8f).addSource(sv);   // стекло размывает и контент под панелью
        tabGlass.addView(tabBar, new FrameLayout.LayoutParams(-2, -2));
        root.addView(tabGlass, tbp);
        tabW = tw;

        // подложка под строкой состояния: текст при прокрутке не налезает на часы и иконки
        scrim = new View(this);
        root.addView(scrim, root.indexOfChild(tabGlass), new FrameLayout.LayoutParams(-1, Ui.dp(this, 40), Gravity.TOP));
        updateScrim(0);
        // подложка под нижней панелью: контент гаснет и не просвечивает сквозь вкладки
        scrimBottom = new View(this);
        root.addView(scrimBottom, root.indexOfChild(tabGlass), new FrameLayout.LayoutParams(-1, Ui.dp(this, 140), Gravity.BOTTOM));
        scrimBottom.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000 | (Ui.BG & 0xFFFFFF), ((Build.VERSION.SDK_INT >= 31 ? 0x70 : 0xE8) << 24) | (Ui.BG & 0xFFFFFF)}));   // с настоящим размытием подложка слабее

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int t = ins.getSystemWindowInsetTop(), bt = ins.getSystemWindowInsetBottom();
            topBar.setPadding(Ui.dp(this, 20), t, Ui.dp(this, 16), 0);
            ((FrameLayout.LayoutParams) tabGlass.getLayoutParams()).bottomMargin = Ui.dp(this, 14) + bt;
            tabGlass.requestLayout();
            list.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 96) + bt);
            sv.setPadding(ins.getSystemWindowInsetLeft(), 0, ins.getSystemWindowInsetRight(), 0);   // в альбомной ориентации не уходим под боковые кнопки
            updateScrim(t);
            scrimBottom.getLayoutParams().height = Ui.dp(this, 130) + bt;
            scrimBottom.requestLayout();
            return ins;
        });
        if (Build.VERSION.SDK_INT >= 29) {   // свайп вправо от края — листание дня, а не системное «назад»
            sv.addOnLayoutChangeListener((v, l, t, r, b2, ol, ot, or, ob) -> {
                int ty = Math.max(0, list.getTop() - sv.getScrollY()), w = r - l;
                int h = Math.max(0, Math.min(Ui.dp(this, 200), (b2 - t) - ty)), e = Ui.dp(this, 24);
                ((View) v.getParent()).setSystemGestureExclusionRects(java.util.Arrays.asList(
                        new android.graphics.Rect(0, ty, e, ty + h), new android.graphics.Rect(w - e, ty, w, ty + h)));
            });
        }
        setContentView(root);
        Anim.fadeInIfNeeded(this);
    }

    /** Индикатор и подписи вкладок по текущему tab (без пересборки содержимого). */
    void updateTabs() {
        tabSched.setTextColor(tab == 0 ? 0xFFFFFFFF : Ui.MUTED);
        tabSet.setTextColor(tab == 1 ? 0xFFFFFFFF : Ui.MUTED);
        if (tabInd.getTag() == null || (Integer) tabInd.getTag() != tab) {
            tabInd.setTag(tab);
            tabInd.animate().translationX(tab * tabW).setDuration(520).setInterpolator(Glass.spring(0.66f)).start();
        }
    }

    View scrim, scrimBottom;

    static int mixColor(int a, int b, float f) {
        int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f), g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f),
                bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }


    void updateScrim(int inset) {
        int hpx = inset + Ui.dp(this, 14);
        scrim.getLayoutParams().height = hpx;
        scrim.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(0xD0 << 24) | (Ui.BG & 0xFFFFFF), 0x00000000 | (Ui.BG & 0xFFFFFF)}));
        scrim.requestLayout();
    }

    LiquidBg bg;
    LinearLayout page, topBar;
    ScrollView sv;
    TextView title;
    FrameLayout tabBar;
    GlassBackdrop tabGlass, heroGlass;
    View tabInd;
    int tabW;

    /** Оформление карточки «что сейчас»: стекло, а в обед — горячее оранжевое стекло с белым текстом. */
    void styleHero(boolean lunch) {
        if (lunch) head.setBackgroundResource(R.drawable.bg_fire_head); else head.setBackground(null);   // стекло рисует heroGlass
        head.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        int main = lunch ? 0xFFFFFFFF : Ui.TEXT, sub = lunch ? 0xE6FFFFFF : Ui.MUTED;
        hLabel.setTextColor(sub); hMain.setTextColor(main); hSub.setTextColor(sub); hTimer.setTextColor(main); hCap.setTextColor(sub);
        if (hDots != null) hDots.setColor(main);
        // полоса прогресса: белая на огненном фоне, акцентная на светлом и тёмном стекле
        hBar.setProgressTintList(android.content.res.ColorStateList.valueOf(lunch ? 0xFFFFFFFF : Ui.ACCENT));
        hBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(lunch ? 0x55FFFFFF : ((Ui.MUTED & 0xFFFFFF) | 0x40000000)));
    }

    static volatile boolean visible;

    // ---------- перетаскивание дней пальцем ----------
    private float downX, downY, dragDx;
    private boolean dragging, dragDecided;
    private android.view.VelocityTracker vt;

    private boolean noDrag;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && bg != null) bg.poke();   // касание будит фон
        if (tab != 0 || list == null) return super.dispatchTouchEvent(ev);
        int act = ev.getActionMasked();
        if (dragging && act != android.view.MotionEvent.ACTION_UP && act != android.view.MotionEvent.ACTION_CANCEL
                && act != android.view.MotionEvent.ACTION_MOVE) {   // второй палец во время перетаскивания игнорируем
            return true;
        }
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        switch (act) {
            case android.view.MotionEvent.ACTION_DOWN: {
                downX = ev.getRawX(); downY = ev.getRawY(); dragDx = 0; dragging = false; dragDecided = false;
                int[] loc = new int[2];
                tabBar.getLocationOnScreen(loc);
                noDrag = downX >= loc[0] && downX <= loc[0] + tabBar.getWidth() && downY >= loc[1] && downY <= loc[1] + tabBar.getHeight();
                if (vt != null) vt.recycle();
                vt = android.view.VelocityTracker.obtain();
                vt.addMovement(ev);
                break;
            }
            case android.view.MotionEvent.ACTION_MOVE: {
                if (vt != null) vt.addMovement(ev);
                if (noDrag) break;
                float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                if (!dragDecided && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    dragDecided = true;
                    dragging = Math.abs(dx) > Math.abs(dy) * 1.3f;
                    if (dragging) {   // забираем жест у детей и скролла
                        android.view.MotionEvent c = android.view.MotionEvent.obtain(ev);
                        c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(c);
                        c.recycle();
                    }
                }
                if (dragging) {
                    boolean edge = (dx > 0 && sel == 0 && week == 0) || (dx < 0 && sel == 5 && week == 1);
                    dragDx = edge ? dx * 0.25f : dx;   // на краю недели — сопротивление
                    float f = Math.min(1f, Math.abs(dragDx) / (list.getWidth() * 0.9f));
                    list.setTranslationX(dragDx);
                    list.setAlpha(1f - 0.5f * f);
                    return true;
                }
                break;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                boolean was = dragging;
                float vx = 0;
                if (vt != null) {
                    vt.addMovement(ev); vt.computeCurrentVelocity(1000); vx = vt.getXVelocity();
                    vt.recycle(); vt = null;
                }
                dragging = false;
                if (was) {
                    if (act == android.view.MotionEvent.ACTION_CANCEL) { dragDx = 0; vx = 0; }   // отмена жеста (звонок и т.п.) — просто вернуть назад
                    finishDrag(vx);
                    return true;
                }
                break;
            }
            default: break;
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Отпустили палец: листаем, если оттянули больше четверти экрана или смахнули быстро; иначе пружиним назад. */
    void finishDrag(float vx) {
        int w = Math.max(1, list.getWidth());
        int dir = 0;
        if (dragDx < -w * 0.25f || vx < -1100) dir = 1;
        else if (dragDx > w * 0.25f || vx > 1100) dir = -1;
        int nn = sel + dir, nw = week;
        if (nn > 5 && week == 0) { nn = 0; nw = 1; }          // с субботы — на следующую неделю
        else if (nn < 0 && week == 1) { nn = 5; nw = 0; }     // с понедельника следующей — назад
        final int n = nn, nweek = nw;
        if (dir == 0 || n < 0 || n > 5) {
            list.animate().translationX(0f).alpha(1f).setDuration(420).setInterpolator(Glass.spring(0.7f)).start();
            return;
        }
        final int d = dir;
        list.animate().translationX(-d * w * 0.6f).alpha(0f).setDuration(130).withEndAction(() -> {
            sel = n; week = nweek;
            render();
            list.setTranslationX(d * w * 0.5f);
            list.setAlpha(0f);
            list.animate().translationX(0f).alpha(1f).setDuration(420).setInterpolator(Glass.spring(0.72f)).start();
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        bg.setActive(true);
        bg.poke();
        ScheduleWidget.updateAll(this);   // тема виджета может зависеть от системной светлой/тёмной
        View dec = getWindow().getDecorView();   // если пересоздание после затухания не случилось — вернуть экран
        if (dec.getAlpha() < 1f && !Anim.fadeInNext) { dec.animate().cancel(); dec.setAlpha(1f); recreate(); }
        visible = true;
        Sync.onAppOpen(this, () -> runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) render(); }));
        render();
        handler.post(tick);
        if (Homework.linked(this) && Homework.stale(this, Homework.STALE_MS)) syncHomework(false);
        if (Updater.due(this, 6 * 3600 * 1000L)) checkUpdate(false);
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        bg.setActive(false);
        if (headPulse != null) { headPulse.cancel(); headPulse = null; hMain.setScaleX(1f); hMain.setScaleY(1f); }
        heroDirty = true;   // после возвращения перерисовать шапку и перезапустить пульс обеда
        handler.removeCallbacks(tick);
        stopPulse();
        DayView.cancel(this);
    }

    void stopPulse() {
        if (pulse != null) { pulse.cancel(); pulse = null; }
    }

    void addWidget() {
        final String[] names = {"Расписание 3×1 (что сейчас, таймер)", "Кабинет 2×1 (крупный номер кабинета)", "Весь день 4×3 (уроки, кабинеты, ДЗ)"};
        final Class<?>[] cls = {ScheduleWidget.class, RoomWidget.class, DayWidget.class};
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Какой виджет добавить?")
                .setItems(names, (d, i) -> pinWidget(cls[i])).setNegativeButton("Отмена", null).show();
    }

    void pinWidget(Class<?> k) {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported())
            m.requestPinAppWidget(new ComponentName(this, k), null, null);
        else Toast.makeText(this, "Удерживайте пустое место на рабочем столе → Виджеты → Перемена", Toast.LENGTH_LONG).show();
    }

    static String fmt(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, ss = sec % 60;
        if (h >= 24) return (h / 24) + " д " + (h % 24) + " ч";
        return h > 0 ? String.format("%d:%02d:%02d", h, m, ss) : String.format("%02d:%02d", m, ss);
    }

    // ---------- шапка: статус и таймер ----------
    void updateHeader() {
        long now = System.currentTimeMillis();
        Schedule.State s = Schedule.compute(this, now);
        hLabel.setText(s.label);
        hMain.setText(s.main);
        hSub.setText(s.sub);
        hCap.setText(s.cap);
        String tm = s.empty ? "" : fmt(Math.max(0, (s.target - now + 999) / 1000));
        hTimer.setText(tm);
        if (hDots != null) { hDots.setText(tm); hDots.setAccentLast(!s.empty && !s.lunch && (s.target - now) < 300000); }

        if (s.lunch != lastLunch || heroDirty) {            // ОБЕД: шапка вспыхивает
            lastLunch = s.lunch;
            heroDirty = false;
            styleHero(s.lunch);
            hMain.setTextSize(s.lunch ? 38 : 22);
            if (headPulse != null) { headPulse.cancel(); headPulse = null; hMain.setScaleX(1f); hMain.setScaleY(1f); }
            if (s.lunch) {
                hMain.setPivotX(0);
                headPulse = ObjectAnimator.ofPropertyValuesHolder(hMain,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.08f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.08f));
                headPulse.setDuration(450);
                headPulse.setRepeatCount(ObjectAnimator.INFINITE);
                headPulse.setRepeatMode(ObjectAnimator.REVERSE);
                headPulse.start();
            }
        }

        if (pvBox != null) {
            WStyle ws = WStyle.get(this);
            String sig = s.label + "|" + s.main + "|" + s.sub + "|" + s.cap + "|" + ws.c1 + "," + ws.c2 + "," + ws.alpha + "," + ws.scale + "," + ws.theme + "," + ws.light + "," + ((s.target - now) / 60000);
            if (!sig.equals(pvSig)) {
                pvSig = sig;
                RemoteViews rv = ScheduleWidget.build(this, 0, now, s);
                if (pvView == null) {
                    pvView = rv.apply(this, pvBox);
                    pvBox.addView(pvView, new FrameLayout.LayoutParams(-1, -1));
                } else rv.reapply(this, pvView);
            }
        }
        hBar.setVisibility(s.progress >= 0 ? View.VISIBLE : View.INVISIBLE);
        hBar.setProgress(Math.max(0, s.progress));
    }

    // ---------- общий рендер ----------
    void render() {
        stopPulse();
        tabSched.setTextColor(tab == 0 ? 0xFFFFFFFF : Ui.MUTED);
        tabSet.setTextColor(tab == 1 ? 0xFFFFFFFF : Ui.MUTED);
        if (tabInd.getTag() == null || (Integer) tabInd.getTag() != tab) { tabInd.setTag(tab); tabInd.animate().translationX(tab * tabW).setDuration(520).setInterpolator(Glass.spring(0.66f)).start(); }   // индикатор «перетекает» к вкладке
        chips.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        weekRow.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        list.removeAllViews();
        pvBox = null;
        pvView = null;
        pvSig = "";
        if (tab == 0) renderDay(); else renderSettings();
        updateHeader();
        String key = tab + "|" + (tab == 0 ? sel + week * 10 : 0);   // анимируем только смену вкладки или дня, не фоновые обновления
        if (!key.equals(animKey)) {
            int dir = tab != lastTab ? (tab > lastTab ? 1 : -1) : (sel + week * 10 >= lastSel ? 1 : -1);
            boolean first = animKey == null;
            animKey = key; lastTab = tab; lastSel = sel + week * 10;
            if (tab != 0) Anim.stagger(list);   // экран дня анимирует себя сам (DayView)
            else if (!first) Anim.slideIn(chips, dir);
        }
    }
    String animKey;
    int lastTab, lastSel;

    // ==================== ВКЛАДКА «РАСПИСАНИЕ» ====================
    boolean chipPop;

    void buildWeekRow() {
        weekRow.removeAllViews();
        String[] names = {"Эта неделя", "Следующая неделя"};
        for (int w = 0; w < 2; w++) {
            final int ww = w;
            boolean on = w == week;
            TextView t = Ui.text(this, names[w], 13, on ? 0xFFFFFFFF : Ui.TEXT, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            if (on) t.setBackground(Glass.panel(this, 18, Ui.ACCENT, 0.9f)); else Glass.apply(t, 18);
            t.setOnClickListener(v -> { if (week != ww) { week = ww; chipPop = true; render(); chipPop = false; } });
            Anim.press(t);
            weekRow.addView(t, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 3, 0, 3, 0));
        }
    }

    void buildChips() {
        int todayDow = Schedule.dowOf(Calendar.getInstance());
        buildWeekRow();
        chips.removeAllViews();
        for (int d = 0; d < 6; d++) {
            final int day = d;
            boolean on = d == sel;
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            if (on) chip.setBackground(Glass.panel(this, 18, Ui.ACCENT, 0.9f));
            TextView a = Ui.text(this, Schedule.DAY_SHORT[d], 13, on ? 0xFFFFFFFF : Ui.TEXT, true);
            TextView n = Ui.text(this, "" + Schedule.nextDate(d, week).get(Calendar.DAY_OF_MONTH), 11,
                    on ? 0xCCFFFFFF : (d == todayDow && week == 0 ? Ui.ACCENT_TEXT : Ui.MUTED), d == todayDow && week == 0);
            a.setGravity(Gravity.CENTER);
            n.setGravity(Gravity.CENTER);
            chip.addView(a);
            chip.addView(n);
            if (on && chipPop) {   // выбранный день «выпрыгивает» пружиной
                chip.setScaleX(0.86f); chip.setScaleY(0.86f);
                chip.animate().scaleX(1f).scaleY(1f).setDuration(480).setInterpolator(Glass.spring(0.6f)).start();
            }
            chip.setOnClickListener(v -> { sel = day; chipPop = true; render(); chipPop = false; });
            Anim.press(chip);
            chips.addView(chip, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 3, 0, 3, 0));
        }
    }

    void renderDay() { DayView.render(this); }   // экран дня: см. DayView.java

    /** ОБЕД: огромная огненная плашка между уроками. */
    void addLunchBanner(int from, int to, boolean now) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundResource(R.drawable.bg_fire);
        b.setPadding(Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16));
        b.setElevation(Ui.dp(this, 4));
        TextView big = Ui.text(this, "🍽 ОБЕД!!! 🍽", 34, 0xFFFFFFFF, true);
        big.setGravity(Gravity.CENTER);
        big.setShadowLayer(8, 0, 3, 0x88000000);
        TextView sub = Ui.text(this, (now ? "СЕЙЧАС! " : "") + Schedule.hm(from) + " – " + Schedule.hm(to)
                + " · " + (to - from) + " МИНУТ ПРАЗДНИКА", 13, 0xFFFFFFFF, true);
        sub.setGravity(Gravity.CENTER);
        b.addView(big);
        b.addView(sub);
        list.addView(b, Ui.margins(this, Ui.lp(-1, -2), 0, 2, 0, 10));
        if (now) {
            pulse = ObjectAnimator.ofPropertyValuesHolder(b,
                    android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.04f),
                    android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.06f));
            pulse.setDuration(500);
            pulse.setRepeatCount(ObjectAnimator.INFINITE);
            pulse.setRepeatMode(ObjectAnimator.REVERSE);
            pulse.start();
        }
    }

    // ==================== ВКЛАДКА «НАСТРОЙКИ» ====================
    void renderSettings() {
        int first = list.getChildCount();
        addInterfaceStyle();
        SettingsUi.appearance(this);
        addPreview();
        addNotifySettings();
        addChangeNotifySettings();
        if (DevMode.on(this)) {
            addSyncSettings();
            addHomeworkSettings();
            addUpdateSettings();
            addTools();
            addDevSettings();
        } else {
            addUserSyncSettings();
            addUpdateSettings();
            addUserTools();
            addDevEntry();
        }
        SettingsUi.organize(this, list, first);   // разделы: порядок по важности + сворачивание
    }

    // ---------- уведомление о заменах ----------
    void addChangeNotifySettings() {
        addSection("Замены в расписании");
        LinearLayout card = card();
        card.addView(GlassSwitch.row(this, "Уведомлять о заменах", Sync.notifyOn(this), c -> Sync.setNotifyOn(this, c)), Ui.lp(-1, -2));
        card.addView(Ui.text(this, "Когда автор меняет уроки на сегодня-послезавтра (замена, отмена), придёт уведомление. Проверка идёт при открытии приложения.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- режим разработчика ----------
    /** Для обычного пользователя: только переключатель получения обновлений расписания. */
    void addUserSyncSettings() {
        addSection("Общее расписание");
        LinearLayout card = card();
        final boolean on = Sync.enabled(this);
        card.addView(GlassSwitch.row(this, "Получать обновления", on, c -> Sync.setEnabled(this, c)), Ui.lp(-1, -2));
        card.addView(Ui.text(this, "Когда автор публикует изменения (звонки, уроки, кабинеты, каникулы, замены), они сами применяются здесь.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        final boolean has = Sync.isAuthor(this);
        TextView key = Ui.pill(this, has ? "🔑 Удалить ключ автора" : "🔑 Вставить ключ автора", Ui.CARD_RUN, has ? 0xFFD64545 : Ui.ACCENT_TEXT);
        key.setOnClickListener(v -> {
            if (has) new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Удалить ключ автора?")
                    .setMessage("Этот телефон перестанет публиковать расписание. Вернуть ключ можно через QR или вставкой.")
                    .setPositiveButton("Удалить", (d, w) -> { Sync.setToken(this, ""); render(); })
                    .setNegativeButton("Отмена", null).show();
            else KeyUi.showPasteDialog(this, this::render);
        });
        card.addView(key, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    /** Для обычного пользователя: звонки только для просмотра. */
    void addUserTools() {
        addSection("Расписание");
        LinearLayout card = card();
        TextView bells = Ui.pill(this, "🔔 Звонки", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        bells.setOnClickListener(v -> startActivity(new Intent(this, TimesActivity.class).putExtra("dow", sel).putExtra("week", week)));
        card.addView(bells, Ui.lp(-1, -2));
        list.addView(card);
    }

    void addDevEntry() {
        TextView dv = Ui.text(this, "Я разработчик", 12, Ui.HINT, false);
        dv.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16));
        dv.setTag("tail");
        dv.setOnClickListener(v -> passwordDialog());
        list.addView(dv, Ui.margins(this, Ui.lp(-2, -2), 0, 16, 0, 0));
    }

    void passwordDialog() {
        final EditText et = new EditText(this);
        et.setHint("Пароль");
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout v = new LinearLayout(this);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        v.addView(et, Ui.lp(-1, -2));
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Режим разработчика")
                .setView(v)
                .setPositiveButton("Войти", (d, w) -> {
                    if (DevMode.unlock(this, et.getText().toString())) render();
                    else Toast.makeText(this, "Неверный пароль", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null).show();
    }

    void addDevSettings() {
        addSection("Разработчик");
        LinearLayout card = card();
        if (Sync.isAuthor(this)) {
            TextView qr = Ui.pill(this, "📷 Поделиться ключом (QR)", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            qr.setOnClickListener(v -> startActivity(new Intent(this, KeyQrActivity.class)));
            card.addView(qr, Ui.lp(-1, -2));
        }
        TextView out = Ui.pill(this, "Выйти из режима разработчика", Ui.CARD_RUN, 0xFFD64545);
        out.setOnClickListener(v -> { DevMode.lock(this); render(); });
        card.addView(out, Ui.margins(this, Ui.lp(-1, -2), 0, Sync.isAuthor(this) ? 8 : 0, 0, 0));
        list.addView(card);
    }

    /** Стиль интерфейса приложения: горизонтальная лента карточек-превью. */
    void addInterfaceStyle() {
        addSection("Стиль интерфейса");
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        int cur = Ui.style(this);
        for (int i = 0; i < Ui.STYLES.length; i++) {
            final int st = i;
            boolean on = cur == i;
            if (i % 3 == 0) { row = new LinearLayout(this); grid.addView(row, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 8)); }
            int[] pal = Ui.palette(i, Ui.modeDark(this));
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 3));
            if (Glass.isSolidStyle()) {
                GradientDrawable cb = Ui.round(this, Ui.CARD, 14);
                if (on) cb.setStroke(Ui.dp(this, 2), Ui.ACCENT);
                else cb.setStroke(Ui.dp(this, 1), Ui.HINT);
                card.setBackground(cb);
            } else card.setBackground(Glass.panel(this, 16, on ? Ui.ACCENT : 0, on ? 0.9f : 0.4f));

            FrameLayout pv = new FrameLayout(this);
            GradientDrawable pb = Ui.round(this, pal[0], 9);
            pb.setStroke(Ui.dp(this, 1), (pal[3] & 0x00FFFFFF) | 0x33000000);
            pv.setBackground(pb);
            View bar = new View(this);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[4], pal[5]});
            float rr = Ui.dp(this, 7);
            bg.setCornerRadii(new float[]{rr, rr, rr, rr, rr * 1.6f, rr * 1.6f, rr * 1.6f, rr * 1.6f});
            bar.setBackground(bg);
            pv.addView(bar, new FrameLayout.LayoutParams(-1, Ui.dp(this, 17)));
            View cd = new View(this);
            cd.setBackground(Ui.round(this, pal[1], 4));
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 9));
            cl.leftMargin = Ui.dp(this, 7); cl.topMargin = Ui.dp(this, 23);
            pv.addView(cd, cl);
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(pal[2]);
            dot.setBackground(dg);
            FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9));
            dl.leftMargin = Ui.dp(this, 7); dl.topMargin = Ui.dp(this, 36);
            pv.addView(dot, dl);
            View line = new View(this);
            line.setBackground(Ui.round(this, pal[3] & 0x00FFFFFF | 0x88000000, 2));
            FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 3));
            ll.leftMargin = Ui.dp(this, 20); ll.topMargin = Ui.dp(this, 39);
            pv.addView(line, ll);
            card.addView(pv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));

            TextView lb = Ui.text(this, Ui.STYLES[i], 10.5f, on ? Ui.ACCENT_TEXT : Ui.MUTED, on);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(lb, Ui.margins(this, new LinearLayout.LayoutParams(-1, -2), 0, 2, 0, 0));

            card.setContentDescription(Ui.STYLES[i]);
            card.setOnClickListener(v -> { if (st != Ui.style(this)) { Ui.setStyle(this, st); Anim.recreateFade(this); } });
            row.addView(card, Ui.margins(this, new LinearLayout.LayoutParams(0, Ui.dp(this, 76), 1), i % 3 == 0 ? 0 : 4, 0, i % 3 == 2 ? 0 : 4, 0));
        }
        list.addView(grid, Ui.lp(-1, -2));
    }

    void addSection(String s) {
        TextView h = Ui.text(this, s.toUpperCase(new java.util.Locale("ru")), 12, Ui.MUTED, true);
        h.setLetterSpacing(Ui.style == 1 ? 0.12f : 0.06f);
        h.setTag("sec");
        list.addView(h, Ui.margins(this, Ui.lp(-2, -2), 14, 20, 0, 7));
    }

    /** Тонкая линия-разделитель между строками внутри группы. */
    void divider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor((Ui.TEXT & 0xFFFFFF) | 0x1F000000);
        card.addView(d, Ui.margins(this, Ui.lp(-1, 1), 0, 6, 0, 6));
    }

    LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(Glass.isSolidStyle() ? Ui.round(this, Ui.CARD, 16) : Glass.panel(this, 22));
        return card;
    }

    // ---------- виджет: превью и оформление ----------
    void addPreview() {
        addSection("Виджет 3×1 — так он выглядит");
        pvBox = new FrameLayout(this);
        list.addView(pvBox, Ui.margins(this, Ui.lp(-1, Ui.dp(this, 78)), 0, 0, 0, 10));

        final WStyle ws = WStyle.get(this);
        android.widget.HorizontalScrollView tilesScroll = new android.widget.HorizontalScrollView(this);
        tilesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tiles = new LinearLayout(this);
        int tw = Ui.dp(this, 64), thh = Ui.dp(this, 46);
        int sc1 = WStyle.sp(this).getInt("c1", 0xFF667788), sc2 = WStyle.sp(this).getInt("c2", 0xFF334455);
        for (int oi = 0; oi < WStyle.ORDER.length; oi++) {
            final int th = WStyle.ORDER[oi];
            boolean on = ws.theme == th;
            WStyle tws = th == WStyle.CUSTOM && ws.theme == WStyle.CUSTOM ? ws : WStyle.make(this, th, sc1, sc2);
            TextView d = Ui.text(this, th == WStyle.CUSTOM && !on ? "🎨" : "Aa", th == WStyle.CUSTOM && !on ? 16 : 15, tws.tx.main, true);
            d.setGravity(Gravity.CENTER);
            d.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), tws.tile(160, 112)));
            d.setContentDescription(WStyle.NAMES[th]);
            TextView nm = Ui.text(this, WStyle.NAMES[th], 10, on ? Ui.TEXT : Ui.MUTED, on);
            nm.setGravity(Gravity.CENTER);
            nm.setSingleLine();
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
            if (on) {
                GradientDrawable og = new GradientDrawable();
                og.setCornerRadius(Ui.dp(this, 14));
                og.setStroke(Ui.dp(this, 2), Ui.ACCENT_TEXT);
                cell.setBackground(og);
            }
            cell.addView(d, new LinearLayout.LayoutParams(tw, thh));
            cell.addView(nm, Ui.margins(this, new LinearLayout.LayoutParams(tw, -2), 0, 3, 0, 0));
            cell.setOnClickListener(x -> {
                if (th == WStyle.CUSTOM) { customColors(); return; }
                WStyle.putTheme(this, th);
                ScheduleWidget.updateAll(this);
                render();
            });
            tiles.addView(cell, Ui.margins(this, new LinearLayout.LayoutParams(-2, -2), 0, 0, 4, 0));
        }
        tilesScroll.addView(tiles);
        list.addView(tilesScroll, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 6));

        slider("Прозрачность фона", 30, 100, ws.alpha, "%", v -> WStyle.putAlpha(this, v));
        slider("Размер текста", 80, 130, ws.scale, "%", v -> WStyle.putScale(this, v));
    }

    void slider(final String label, final int min, int max, int val, final String unit, final java.util.function.IntConsumer save) {
        final TextView tv = Ui.text(this, label + " · " + val + unit, 13, Ui.MUTED, true);
        list.addView(tv, Ui.margins(this, Ui.lp(-2, -2), 6, 6, 0, 0));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { tv.setText(label + " · " + (p + min) + unit); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) {
                save.accept(b.getProgress() + min);
                ScheduleWidget.updateAll(MainActivity.this);
                pvSig = "";
                updateHeader();
            }
        });
        list.addView(sb, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 4));
    }

    void customColors() {
        WStyle ws = WStyle.get(this);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText e1 = new EditText(this), e2 = new EditText(this);
        e1.setHint("Цвет сверху-слева, например #1E3C72");
        e2.setHint("Цвет снизу-справа, например #2A5298");
        e1.setText(String.format("#%06X", 0xFFFFFF & ws.c1));
        e2.setText(String.format("#%06X", 0xFFFFFF & ws.c2));
        e1.setSingleLine();
        e2.setSingleLine();
        v.addView(e1);
        v.addView(e2);
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Свои цвета виджета")
                .setView(v)
                .setPositiveButton("Применить", (d, w) -> {
                    WStyle.putCustom(this, WStyle.parseHex(e1.getText().toString(), 0xFF1E3C72),
                            WStyle.parseHex(e2.getText().toString(), 0xFF2A5298));
                    ScheduleWidget.updateAll(this);
                    render();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // ---------- электронный дневник ----------
    void addHomeworkSettings() {
        addSection("Электронный дневник (ДЗ)");
        LinearLayout card = card();
        boolean on = Homework.linked(this);
        card.addView(Ui.text(this, on ? "Подключено: Госуслуги «Моя школа»" : "ДЗ из «Моей школы» подтягиваются само", 15, Ui.TEXT, true));
        String st = Homework.status(this);
        if (on && Homework.lastOk(this) > 0)
            st = (st.isEmpty() ? "" : st + " · ") + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(Homework.lastOk(this)));
        if (!st.isEmpty()) card.addView(Ui.text(this, st, 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
        LinearLayout row = new LinearLayout(this);
        TextView login = Ui.pill(this, on ? "↻ Обновить" : "Войти через Госуслуги", Ui.ACCENT, 0xFFFFFFFF);
        login.setOnClickListener(v -> {
            if (on) syncHomework(true);
            else startActivity(new Intent(this, HomeworkLoginActivity.class));
        });
        row.addView(login, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
        if (on) {
            TextView again = Ui.pill(this, "Войти заново", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            again.setOnClickListener(v -> startActivity(new Intent(this, HomeworkLoginActivity.class)));
            row.addView(again, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView out = Ui.pill(this, "Выйти", Ui.CARD_RUN, 0xFFD64545);
            out.setOnClickListener(v -> { Homework.logout(this); ScheduleWidget.updateAll(this); render(); });
            row.addView(out);
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, "Пароль вводится на настоящей странице Госуслуг, приложение его не видит. ДЗ показываются под уроками и в виджете.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- общее расписание ----------
    void addSyncSettings() {
        addSection("Общее расписание");
        LinearLayout card = card();
        final boolean author = Sync.isAuthor(this);
        card.addView(Ui.text(this, author ? "Вы автор расписания" : "Расписание приходит от автора", 15, Ui.TEXT, true));
        String st = Sync.status(this);
        long at = author ? Sync.sp(this).getLong("pub_at", 0) : Sync.lastCheck(this);
        if (at > 0) st = (st.isEmpty() ? "" : st + " · ") + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(at));
        if (!st.isEmpty()) card.addView(Ui.text(this, st, 12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
        LinearLayout row = new LinearLayout(this);
        if (author) {
            TextView pub = Ui.pill(this, "⬆ Опубликовать для всех", Ui.ACCENT, 0xFFFFFFFF);
            pub.setOnClickListener(v -> runNet("Публикую…", () -> Sync.publish(getApplicationContext())));
            row.addView(pub, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView hwp = Ui.pill(this, "⬆ ДЗ", Ui.ACCENT, 0xFFFFFFFF);
            hwp.setOnClickListener(v -> runNet("Публикую ДЗ…", () -> Sync.publishHomework(getApplicationContext())));
            row.addView(hwp, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView tk = Ui.pill(this, "Токен", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            tk.setOnClickListener(v -> tokenDialog());
            row.addView(tk);
        } else {
            card.addView(GlassSwitch.row(this, "Получать обновления", Sync.enabled(this), c -> Sync.setEnabled(this, c)), Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));
            TextView now = Ui.pill(this, "↻ Проверить", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            now.setOnClickListener(v -> runNet("Проверяю…", () -> Sync.pull(getApplicationContext())));
            row.addView(now, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
            TextView tk = Ui.pill(this, "Я автор", Ui.CARD_RUN, Ui.ACCENT_TEXT);
            tk.setOnClickListener(v -> tokenDialog());
            row.addView(tk);
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, author
                ? "Измените расписание у себя и нажмите «Опубликовать» — у остальных оно обновится само."
                : "Когда автор публикует изменения, они сами применяются здесь (звонки, уроки, кабинеты, каникулы, замены). Ваши правки при этом заменяются.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- обновление приложения ----------
    void addUpdateSettings() {
        addSection("Обновление приложения");
        LinearLayout card = card();
        card.addView(Ui.text(this, "Версия " + Updater.installed(this), 15, Ui.TEXT, true));
        TextView chk = Ui.pill(this, "↻ Проверить обновление", Ui.ACCENT, 0xFFFFFFFF);
        chk.setOnClickListener(v -> checkUpdate(true));
        card.addView(chk, Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        card.addView(Ui.text(this, "Новые версии берутся с GitHub Releases. Android спросит подтверждение установки.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    void checkUpdate(final boolean verbose) {
        if (verbose) Toast.makeText(this, "Проверяю…", Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final Updater.Info inf = Updater.check(app);
            Updater.markChecked(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inf == null) { if (verbose) Toast.makeText(this, "У вас последняя версия", Toast.LENGTH_SHORT).show(); return; }
                new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Доступна версия " + inf.version)
                        .setMessage(inf.notes == null || inf.notes.isEmpty() ? "Установить обновление?" : inf.notes)
                        .setPositiveButton("Обновить", (d, w) -> startUpdate(inf))
                        .setNegativeButton("Позже", null).show();
            });
        }).start();
    }

    void startUpdate(final Updater.Info inf) {
        if (!Updater.canInstall(this)) {
            Toast.makeText(this, "Разрешите установку из этого приложения и нажмите «Обновить» ещё раз", Toast.LENGTH_LONG).show();
            startActivity(Updater.permissionIntent(this));
            return;
        }
        Toast.makeText(this, "Скачиваю обновление…", Toast.LENGTH_LONG).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            try { Updater.download(app, inf, p -> { }); }
            catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "Не удалось обновить: " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }).start();
    }

    void tokenDialog() {
        final EditText et = new EditText(this);
        et.setHint("github_pat_…");
        et.setText(Sync.token(this));
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this, Ui.dialogTheme()).setTitle("Токен GitHub автора")
                .setMessage("Создайте на github.com → Settings → Developer settings → Fine-grained tokens: репозиторий peremena-app, доступ Contents: Read and write. Токен хранится только на этом телефоне. Пусто — выйти из режима автора.")
                .setView(et)
                .setPositiveButton("Сохранить", (d, w) -> { Sync.setToken(this, et.getText().toString()); render(); })
                .setNegativeButton("Отмена", null).show();
    }

    java.util.function.Consumer<android.net.Uri> onPick;

    /** Системный выбор файла (docx, текст, картинка); результат уйдёт в cb. */
    void pickFile(java.util.function.Consumer<android.net.Uri> cb) {
        onPick = cb;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain", "image/*", "application/octet-stream"});
        try { startActivityForResult(i, 7711); } catch (Exception e) { Toast.makeText(this, "Не найдено приложение для выбора файла", Toast.LENGTH_LONG).show(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7711) return;
        java.util.function.Consumer<android.net.Uri> cb = onPick;
        onPick = null;   // при отмене не держим диалог и Activity
        if (res == RESULT_OK && data != null && data.getData() != null && cb != null) cb.accept(data.getData());
    }

    void runNet(String start, final java.util.function.Supplier<String> job) {
        Toast.makeText(this, start, Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final String res = job.get();
            ScheduleWidget.updateAll(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, res, Toast.LENGTH_LONG).show();
                render();
            });
        }).start();
    }

    void syncHomework(final boolean verbose) {
        if (verbose) Toast.makeText(this, "Обновляю ДЗ…", Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final String res = Homework.sync(app);
            ScheduleWidget.updateAll(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (verbose) Toast.makeText(this, res, Toast.LENGTH_LONG).show();
                render();
            });
        }).start();
    }

    // ---------- напоминания ----------
    void addNotifySettings() {
        addSection("Напоминания");
        LinearLayout card = card();
        card.addView(Ui.text(this, "Напомнить перед уроком", 15, Ui.TEXT, true));
        LinearLayout row = new LinearLayout(this);
        final int cur = Notifier.remindMin(this);
        for (final int o : new int[]{0, 3, 5, 10}) {
            TextView p = Ui.pill(this, o == 0 ? "Выкл" : o + " мин", o == cur ? Ui.ACCENT : Ui.CARD_RUN, o == cur ? 0xFFFFFFFF : Ui.ACCENT_TEXT);
            p.setOnClickListener(v -> {
                Notifier.ui(this).edit().putInt("remind", o).apply();
                askNotifyPermission();
                ScheduleWidget.updateAll(this);
                render();
            });
            row.addView(p, Ui.margins(this, Ui.lp(-2, -2), 0, 0, 8, 0));
        }
        card.addView(row, Ui.margins(this, Ui.lp(-2, -2), 0, 8, 0, 8));

        divider(card);
        card.addView(GlassSwitch.row(this, "🍽 Объявлять ОБЕД уведомлением", Notifier.lunchOn(this), on -> {
            Notifier.ui(this).edit().putBoolean("lunch_on", on).apply();
            if (on) askNotifyPermission();
            ScheduleWidget.updateAll(this);
        }), Ui.lp(-1, -2));
        divider(card);
        card.addView(GlassSwitch.row(this, "Не беспокоить на уроках", Notifier.dndOn(this), on -> {
            Notifier.ui(this).edit().putBoolean("dnd", on).apply();
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (on && !nm.isNotificationPolicyAccessGranted()) {
                Toast.makeText(this, "Найдите в списке «Перемена» и разрешите доступ, затем вернитесь", Toast.LENGTH_LONG).show();
                startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            }
            ScheduleWidget.updateAll(this);
        }), Ui.lp(-1, -2));
        card.addView(Ui.text(this, "На время урока включается режим «Только важные», после урока возвращается прежний.", 11, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 4, 0, 0));
        list.addView(card);
    }

    void askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    // ---------- инструменты расписания ----------
    void addTools() {
        addSection("Расписание");
        LinearLayout card = card();
        TextView bells = Ui.pill(this, "🔔 Звонки: длительность всех уроков", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        bells.setOnClickListener(v -> startActivity(new Intent(this, TimesActivity.class).putExtra("dow", sel).putExtra("week", week)));
        card.addView(bells, Ui.lp(-1, -2));
        TextView vac = Ui.pill(this, "🏖 Выходные и каникулы", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        vac.setOnClickListener(v -> vacationList());
        card.addView(vac, Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));
        card.addView(Ui.text(this, "Время конкретного урока меняется на вкладке «Расписание»: нажмите на урок и задайте начало и конец.", 11, Ui.MUTED, false),
                Ui.margins(this, Ui.lp(-2, -2), 0, 10, 0, 0));
        list.addView(card);
    }

    // ---------- особый день: сокращённый / выходной / каникулы ----------
    void specialDay() {
        final Calendar date = Schedule.nextDate(sel, week);
        final String dl = Schedule.dateLabel(date);
        String[] items = {"Сокращённый день (" + dl + ")", "Выходной или каникулы (период)…",
                "Мои выходные и каникулы…", "Сбросить все замены на " + dl};
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle(Schedule.DAY_FULL[sel] + ", " + dl)
                .setItems(items, (d, which) -> {
                    if (which == 0) shortDay(date);
                    else if (which == 1) vacationDialog(date);
                    else if (which == 2) vacationList();
                    else { Schedule.clearDay(this, date); changed(); }
                }).show();
    }

    void shortDay(final Calendar date) {
        final List<Schedule.Lesson> ls = Schedule.forDate(this, date);
        if (ls.isEmpty()) { Toast.makeText(this, "В этот день нет уроков", Toast.LENGTH_SHORT).show(); return; }
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText n = num("Сколько уроков оставить (из " + ls.size() + ")", "" + ls.size());
        final EditText dur = num("Длительность урока, мин", "30");
        final EditText brk = num("Перемена, мин", "10");
        v.addView(n);
        v.addView(dur);
        v.addView(brk);
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Сокращённый день · " + Schedule.dateLabel(date))
                .setMessage("Только на эту дату. Начало — как у первого урока, лишние уроки отменятся.")
                .setView(v)
                .setPositiveButton("Применить", (d, w) -> {
                    try {
                        int keep = Math.max(1, Math.min(ls.size(), Integer.parseInt(n.getText().toString().trim())));
                        int du = Integer.parseInt(dur.getText().toString().trim());
                        int br = Integer.parseInt(brk.getText().toString().trim());
                        if (du < 5 || du > 120 || br < 0) throw new Exception();
                        int[][] t = Schedule.timesFor(this, date);
                        int at = ls.get(0).start;
                        for (int k = 0; k < ls.size(); k++) {
                            Schedule.Lesson l = ls.get(k);
                            if (k < keep) { t[l.num][0] = at; t[l.num][1] = at + du; at += du + br; }
                            else Schedule.setOverride(this, date, l.num, "");
                        }
                        Schedule.setTimesOverride(this, date, t);
                        changed();
                    } catch (Exception e) {
                        Toast.makeText(this, "Проверьте числа", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    EditText num(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    void vacationDialog(Calendar date) {
        final Calendar[] r = {(Calendar) date.clone(), (Calendar) date.clone()};
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);
        final EditText name = new EditText(this);
        name.setHint("Название (Каникулы, Выходной…)");
        name.setText("Каникулы");
        name.setSingleLine();
        v.addView(name);
        final TextView from = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final TextView to = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final Runnable refresh = () -> {
            from.setText("С: " + Schedule.dateLabel(r[0]));
            to.setText("По: " + Schedule.dateLabel(r[1]));
        };
        refresh.run();
        from.setOnClickListener(x -> new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
            r[0].set(y, m, d);
            if (r[1].before(r[0])) r[1] = (Calendar) r[0].clone();
            refresh.run();
        }, r[0].get(Calendar.YEAR), r[0].get(Calendar.MONTH), r[0].get(Calendar.DAY_OF_MONTH)).show());
        to.setOnClickListener(x -> new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
            r[1].set(y, m, d);
            refresh.run();
        }, r[1].get(Calendar.YEAR), r[1].get(Calendar.MONTH), r[1].get(Calendar.DAY_OF_MONTH)).show());
        v.addView(from, Ui.margins(this, Ui.lp(-1, -2), 0, 12, 0, 0));
        v.addView(to, Ui.margins(this, Ui.lp(-1, -2), 0, 8, 0, 0));
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Дни без уроков")
                .setView(v)
                .setPositiveButton("Сохранить", (d, w) -> {
                    Schedule.addVacation(this, r[0], r[1], name.getText().toString().trim());
                    changed();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    void vacationList() {
        final List<Schedule.Vac> l = Schedule.vacations(this);
        AlertDialog.Builder b = new AlertDialog.Builder(this, Ui.dialogTheme())
                .setPositiveButton("＋ Добавить", (d, w) -> vacationDialog(Calendar.getInstance()))
                .setNegativeButton("Закрыть", null);
        if (l.isEmpty()) b.setTitle("Выходные и каникулы").setMessage("Пока ничего нет.");
        else {
            String[] items = new String[l.size()];
            for (int i = 0; i < items.length; i++) {
                Schedule.Vac v = l.get(i);
                items[i] = v.name + " · " + Schedule.dkeyLabel(v.start) + (v.end != v.start ? " – " + Schedule.dkeyLabel(v.end) : "");
            }
            b.setTitle("Нажмите, чтобы удалить").setItems(items, (d, which) -> { Schedule.removeVacation(this, which); changed(); });
        }
        b.show();
    }

    // ---------- редактирование урока: название, кабинет, ВРЕМЯ ----------
    void editLesson(final int dow, final int slotIn) {
        final Calendar date = Schedule.nextDate(dow, week);
        final int[][] tt = Schedule.timesFor(this, date);
        int slot = slotIn;
        if (slot < 0) {                      // новый урок — берём свободную ячейку
            for (int i = 0; i < 8; i++)
                if (Schedule.effective(this, date, i).isEmpty() && !Schedule.hasOverride(this, date, i)) { slot = i; break; }
            if (slot < 0) { Toast.makeText(this, "Больше 8 уроков в день не помещается", Toast.LENGTH_SHORT).show(); return; }
        }
        final int num = slot;
        final boolean isNew = slotIn < 0;
        final String base = Schedule.baseName(this, dow, num);
        final String eff = Schedule.effective(this, date, num);
        final boolean ov = Schedule.hasOverride(this, date, num);
        final String dl = Schedule.dateLabel(date);

        final int[] tm = {tt[num][0], tt[num][1]};
        if (isNew) {                         // по умолчанию — сразу после последнего урока
            int last = -1;
            for (int i = 0; i < 8; i++) if (!Schedule.effective(this, date, i).isEmpty()) last = Math.max(last, tt[i][1]);
            if (last >= 0 && last + 10 < 23 * 60) { tm[0] = last + 10; tm[1] = tm[0] + 40; }
        }

        Set<String> names = new LinkedHashSet<>();
        for (String[] row : Schedule.base(this)) for (String s : row) if (!s.isEmpty()) names.add(s);
        for (String s : new String[]{"Математика", "Русский язык", "Литература", "Английский язык", "История", "Физкультура",
                "Биология", "География", "Физика", "Химия", "Информатика", "Обществознание", "Труд", "ИЗО", "Музыка", "РОВ", "Классный час"})
            names.add(s);

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), 0);

        final AutoCompleteTextView et = new AutoCompleteTextView(this);
        et.setHint("Название урока");
        et.setText(eff);
        et.setSingleLine();
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setThreshold(1);
        et.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, new ArrayList<>(names)));
        et.setSelection(et.getText().length());
        v.addView(et);
        final EditText roomEt = new EditText(this);
        roomEt.setHint("Кабинет (для этого предмета)");
        roomEt.setSingleLine();
        roomEt.setText(Schedule.room(this, eff));
        v.addView(roomEt);
        et.setOnItemClickListener((par, view, pos, id) -> roomEt.setText(Schedule.room(this, et.getText().toString())));

        // --- во сколько начинается и заканчивается ---
        final TextView stP = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final TextView enP = Ui.pill(this, "", Ui.CARD_RUN, Ui.ACCENT_TEXT);
        final Runnable ref = () -> {
            stP.setText("Начало  " + Schedule.hm(tm[0]));
            enP.setText("Конец  " + Schedule.hm(tm[1]));
        };
        ref.run();
        stP.setOnClickListener(x -> new TimePickerDialog(this, (tp, h, m) -> {
            int len = Math.max(5, tm[1] - tm[0]);          // при сдвиге начала длительность сохраняем
            tm[0] = h * 60 + m;
            tm[1] = Math.min(24 * 60 - 1, tm[0] + len);
            ref.run();
        }, tm[0] / 60, tm[0] % 60, true).show());
        enP.setOnClickListener(x -> new TimePickerDialog(this, (tp, h, m) -> {
            tm[1] = h * 60 + m;
            ref.run();
        }, Math.min(23, tm[1] / 60), tm[1] % 60, true).show());
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.addView(stP, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 0, 0, 4, 0));
        timeRow.addView(enP, Ui.margins(this, new LinearLayout.LayoutParams(0, -2, 1), 4, 0, 0, 0));
        v.addView(timeRow, Ui.margins(this, Ui.lp(-1, -2), 0, 12, 0, 0));

        final RadioGroup rg = new RadioGroup(this);
        final RadioButton always = new RadioButton(this);
        always.setText("Навсегда (каждый " + Schedule.DAY_ACC[dow] + ")");
        final RadioButton once = new RadioButton(this);
        once.setText("Только " + dl + " (на один день)");
        always.setId(View.generateViewId());
        once.setId(View.generateViewId());
        rg.addView(always);
        rg.addView(once);
        rg.check(ov ? once.getId() : always.getId());
        v.addView(rg, Ui.margins(this, Ui.lp(-1, -2), 0, 10, 0, 0));

        AlertDialog.Builder b = new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle(isNew ? "Новый урок · " + Schedule.DAY_FULL[dow] : "Изменить урок")
                .setView(v)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String nm = et.getText().toString().trim();
                    if (nm.isEmpty() && isNew) { Toast.makeText(this, "Введите название урока", Toast.LENGTH_SHORT).show(); return; }
                    if (tm[1] <= tm[0]) { Toast.makeText(this, "Конец должен быть позже начала", Toast.LENGTH_SHORT).show(); return; }
                    Schedule.setRoom(this, nm, roomEt.getText().toString().trim());
                    if (once.isChecked()) {
                        if (nm.equals(base)) Schedule.clearOverride(this, date, num);
                        else Schedule.setOverride(this, date, num, nm);
                        int[][] cur = Schedule.timesFor(this, date);
                        if (cur[num][0] != tm[0] || cur[num][1] != tm[1]) {
                            cur[num][0] = tm[0];
                            cur[num][1] = tm[1];
                            Schedule.setTimesOverride(this, date, cur);
                        }
                    } else {
                        Schedule.setBase(this, dow, num, nm);
                        Schedule.clearOverride(this, date, num);
                        Schedule.setDayTime(this, dow, num, tm[0], tm[1]);
                    }
                    changed();
                });
        if (!eff.isEmpty())
            b.setNeutralButton("Убрать урок", (d, w) -> {
                if (once.isChecked()) Schedule.setOverride(this, date, num, "");
                else { Schedule.setBase(this, dow, num, ""); Schedule.clearOverride(this, date, num); }
                changed();
            });
        b.setNegativeButton(ov ? "Как в расписании" : "Отмена", (d, w) -> {
            if (ov) { Schedule.clearOverride(this, date, num); changed(); }
        });
        b.show();
    }

    void changed() {
        ScheduleWidget.updateAll(this);
        render();
    }
}
