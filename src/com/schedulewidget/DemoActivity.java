package com.schedulewidget;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/** Стартовый экран тестовой сборки «Перемена ТЕСТ»: быстрые входы во все новые экраны и сброс прохождения. */
public class DemoActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        LiquidBg bg = new LiquidBg(this);
        frame.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 18), Ui.dp(this, 48), Ui.dp(this, 18), Ui.dp(this, 32));
        sv.addView(col);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        col.addView(Ui.text(this, "🧪 Перемена ТЕСТ", 26, Ui.TEXT, true));
        col.addView(Ui.text(this, "Версия " + Updater.installed(this) + " · отдельное приложение со своими данными. Расписание и ДЗ берутся с GitHub, публиковать отсюда нельзя.",
                12, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 6, 0, 18));

        button(col, "▶ Открыть приложение", Ui.ACCENT, 0xFFFFFFFF, () -> startActivity(new Intent(this, MainActivity.class)));
        label(col, "Тесты");
        button(col, "🎯 Демо: проверка знаний (5 вопросов)", 0, Ui.ACCENT_TEXT, () -> openQuiz(Demo.PRACTICE));
        button(col, "⚠️ Демо: контрольная с тестом (3 вопроса)", 0, Ui.ACCENT_TEXT, () -> openQuiz(Demo.CONTROL));
        button(col, "↺ Сбросить прохождение всех тестов", 0, Ui.ACCENT_TEXT, () -> {
            Demo.resetResults(this);
            Toast.makeText(this, "Готово: все тесты можно пройти заново", Toast.LENGTH_SHORT).show();
        });
        label(col, "Напоминания");
        button(col, "🔔 Показать напоминание о контрольной", 0, Ui.ACCENT_TEXT, this::demoNotification);
        col.addView(Ui.text(this, "Те же тесты видны в основном экране под уроками истории. Сброс убирает и результаты реальных тестов в этой копии.",
                11, Ui.MUTED, false), Ui.margins(this, Ui.lp(-2, -2), 0, 18, 0, 0));
    }

    void label(LinearLayout col, String s) {
        col.addView(Ui.text(this, s, 13, Ui.MUTED, true), Ui.margins(this, Ui.lp(-2, -2), 4, 20, 0, 8));
    }

    void button(LinearLayout col, String s, int bg, int fg, Runnable r) {
        TextView t = Ui.pill(this, s, bg, fg);
        if (bg == 0) Glass.apply(t, 20);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        t.setOnClickListener(v -> r.run());
        col.addView(t, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 10));
    }

    void openQuiz(String id) { startActivity(new Intent(this, QuizActivity.class).putExtra("id", id)); }

    void demoNotification() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            Toast.makeText(this, "Разрешите уведомления и нажмите ещё раз", Toast.LENGTH_LONG).show();
            return;
        }
        Calendar d = Calendar.getInstance();
        d.add(Calendar.DAY_OF_YEAR, 1);
        Deadline.Item it = new Deadline.Item("x_demo", Schedule.dkey(d), "Демо: настоящая контрольная");
        it.subject = "История"; it.extraId = Demo.CONTROL; it.quiz = !QuizActivity.done(this, Extras.byId(this, Demo.CONTROL));
        Deadline.post(this, it, 0);
    }
}
