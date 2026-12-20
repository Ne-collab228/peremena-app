package com.schedulewidget;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Демо-данные для тестовой сборки (Flavor.TEST): два теста по предмету «История», видны под её уроками и открываются с экрана DemoActivity. */
final class Demo {
    static final String PRACTICE = "demo_practice", CONTROL = "demo_control";
    private Demo() { }

    private static final String[][] Q = {
        {"Какой океан самый большой?", "Тихий", "Атлантический", "Индийский", "0"},
        {"Какую часть поверхности Земли занимает вода?", "Около четверти", "Около половины", "Более двух третей", "2"},
        {"Как называется самое глубокое место Мирового океана?", "Марианская впадина", "Жёлоб Атакама", "Байкальская котловина", "0"},
        {"Где находится больше всего ледяных запасов суши?", "В Гренландии", "В Антарктиде", "На Памире", "1"},
        {"Что выбрасывает гейзер?", "Горячую воду и пар", "Расплавленную лаву", "Холодный газ", "0"},
    };

    private static String quizJson(int n) {
        JSONArray a = new JSONArray();
        try {
            for (int i = 0; i < Math.min(n, Q.length); i++) {
                String[] q = Q[i];
                JSONArray o = new JSONArray();
                for (int j = 1; j <= 3; j++) o.put(q[j]);
                a.put(new JSONObject().put("q", q[0]).put("o", o).put("a", Integer.parseInt(q[4])));
            }
        } catch (Exception ignored) { }
        return a.toString();
    }

    static List<Extras.Item> items() {
        Calendar d = Calendar.getInstance();
        d.add(Calendar.DAY_OF_YEAR, 7);
        int dk = Schedule.dkey(d);
        long exp = System.currentTimeMillis() + 365L * 86400000L;
        List<Extras.Item> r = new ArrayList<>();
        Extras.Item p = new Extras.Item(PRACTICE, Extras.KIND_TEST, "История", "Демо: проверка знаний", quizJson(5), dk, exp);
        p.practice = true;
        r.add(p);
        r.add(new Extras.Item(CONTROL, Extras.KIND_TEST, "История", "Демо: настоящая контрольная", quizJson(3), dk, exp));
        return r;
    }

    /** Сбросить прохождение всех тестов на этом телефоне (в тестовой сборке данные отдельные от основного приложения). */
    static void resetResults(android.content.Context c) { QuizActivity.sp(c).edit().clear().apply(); }
}
