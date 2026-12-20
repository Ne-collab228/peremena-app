package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Доп. материалы и контрольные, привязанные к предмету. Автор добавляет их на своём телефоне и они сразу
 * уходят в sync/extras.json; остальные телефоны скачивают файл при входе в приложение.
 * У каждой записи есть время удаления: после него она нигде не показывается.
 */
class Extras {
    /** Материал хранится столько дней после создания и пропадает в EXP_HOUR:00 (создан в четверг → следующая пятница в 20:00). */
    static final int EXP_DAYS = 8;
    static final int EXP_HOUR = 20;
    static final String KIND_MATERIAL = "m", KIND_TEST = "t";

    /** Текст материала делится строкой [ОТВЕТЫ]: часть после неё в читалке прячется за кнопкой. Возвращает {условие, ответы или ""}. */
    static String[] splitAnswers(String t) {
        int i = t.indexOf("[ОТВЕТЫ]");
        if (i < 0) return new String[]{t, ""};
        return new String[]{t.substring(0, i).trim(), t.substring(i + 8).trim()};
    }

    /** Вопрос теста: текст, варианты ответа и индекс верного. */
    static class Q {
        final String q; final String[] opts; final int correct;
        final int v;   // номер варианта теста (1, 2, …); 0 — вопрос без варианта (входит в любой)
        Q(String q, String[] opts, int correct, int v) { this.q = q; this.opts = opts; this.correct = correct; this.v = v; }
    }

    /** Вопросы теста из поля x контрольной (JSON [{"q","o":[..],"a":индекс}]). Битые вопросы пропускаются; обычная контрольная вернёт пустой список. */
    static List<Q> quiz(Item it) {
        List<Q> r = new ArrayList<>();
        if (it == null || !it.isTest() || it.text.isEmpty()) return r;
        try {
            JSONArray a = new JSONArray(it.text);
            for (int i = 0; i < a.length(); i++) {
                try {
                    JSONObject o = a.getJSONObject(i);
                    JSONArray oa = o.getJSONArray("o");
                    String[] opts = new String[oa.length()];
                    for (int j = 0; j < opts.length; j++) opts[j] = oa.getString(j);
                    int c = o.getInt("a");
                    String q = o.getString("q");
                    if (q.trim().isEmpty() || opts.length < 2 || c < 0 || c >= opts.length) continue;
                    r.add(new Q(q, opts, c, Math.max(0, o.optInt("v", 0))));
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        return r;
    }

    static boolean hasQuiz(Item it) { return !quiz(it).isEmpty(); }

    /** Номера вариантов теста по возрастанию; пусто, если вариантов меньше двух (обычный тест). */
    static List<Integer> variants(Item it) {
        java.util.TreeSet<Integer> s = new java.util.TreeSet<>();
        for (Q q : quiz(it)) if (q.v > 0) s.add(q.v);
        return s.size() >= 2 ? new ArrayList<>(s) : new ArrayList<Integer>();
    }

    /** Вопросы одного варианта (плюс вопросы без номера варианта); v == 0 — все вопросы теста. */
    static List<Q> quiz(Item it, int v) {
        List<Q> all = quiz(it);
        if (v <= 0) return all;
        List<Q> r = new ArrayList<>();
        for (Q q : all) if (q.v == 0 || q.v == v) r.add(q);
        return r;
    }

    static class Item {
        final String id, kind, subject, title, text;
        final int date;      // yyyymmdd контрольной (для материала 0)
        final long exp;      // когда запись исчезает, мс
        String file = "";    // имя прикреплённого файла (docx, txt, картинка); пусто — материал без файла
        long fsize;          // размер файла в байтах
        boolean practice;    // «проверка знаний»: тест без настоящей контрольной (без плашки «Контрольная» и без напоминаний)
        Item(String id, String kind, String subject, String title, String text, int date, long exp) {
            this.id = id; this.kind = kind; this.subject = subject; this.title = title; this.text = text; this.date = date; this.exp = exp;
        }
        boolean isTest() { return KIND_TEST.equals(kind); }
        boolean hasFile() { return !isTest() && !file.isEmpty(); }
    }

    static SharedPreferences mineSp(Context c) { return c.getSharedPreferences("extras_mine", Context.MODE_PRIVATE); }
    static SharedPreferences sharedSp(Context c) { return c.getSharedPreferences("extras_shared", Context.MODE_PRIVATE); }

    // ---------- чтение ----------
    static List<Item> read(String json) {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                try {
                    JSONObject o = a.getJSONObject(i);
                    Item it = new Item(o.optString("id"), o.optString("k", KIND_MATERIAL), o.optString("s"), o.optString("h"),
                            o.optString("x"), o.optInt("d", 0), o.optLong("e", 0));
                    it.practice = o.optInt("p", 0) == 1;
                    it.file = o.optString("f", "");
                    it.fsize = o.optLong("fz", 0);
                    r.add(it);
                } catch (Exception ignored) { }   // битая запись не должна ронять остальные
            }
        } catch (Exception ignored) { }
        return r;
    }

    static JSONArray toJson(List<Item> l) {
        JSONArray a = new JSONArray();
        try {
            for (Item it : l)
            {
                JSONObject o = new JSONObject().put("id", it.id).put("k", it.kind).put("s", it.subject).put("h", it.title)
                        .put("x", it.text).put("d", it.date).put("e", it.exp);
                if (it.practice) o.put("p", 1);
                if (!it.file.isEmpty()) o.put("f", it.file).put("fz", it.fsize);
                a.put(o);
            }
        } catch (Exception ignored) { }
        return a;
    }

    static final int MAX_TEXT = 30000;   // символов в одном материале

    private static String cacheRaw;
    private static List<Item> cacheList;

    /** Разбор с кэшем: render() вызывает active() на каждой карточке урока. */
    private static synchronized List<Item> readCached(String raw) {
        if (raw.equals(cacheRaw) && cacheList != null) return cacheList;
        cacheList = read(raw);
        cacheRaw = raw;
        return cacheList;
    }

    static List<Item> mine(Context c) { return new ArrayList<>(readCached(mineSp(c).getString("items", "[]"))); }

    /** Все записи, которые видны сейчас (не истёк срок). У автора — свои, у остальных — скачанные. */
    static List<Item> active(Context c) {
        List<Item> src = Sync.isAuthor(c) ? mine(c) : readCached(sharedSp(c).getString("items", "[]"));
        long now = System.currentTimeMillis();
        List<Item> r = new ArrayList<>();
        for (Item it : src) if (it.exp > now) r.add(it);
        if (Flavor.TEST) r.addAll(Demo.items());   // тестовая сборка: демо-тесты
        return r;
    }

    /** Материалы по предмету для конкретного дня: с датой — только в этот день, без даты — всегда. */
    static List<Item> materials(Context c, String subject, int dateKey) {
        List<Item> r = new ArrayList<>();
        for (Item it : materials(c, subject)) if (it.date == 0 || dateKey == 0 || it.date == dateKey) r.add(it);
        return r;
    }

    /**
     * Автор без неотправленных правок: взять свежий общий файл (например, правки с ПК) как свой список.
     * Не трогает список, если есть неотправленное или скачанная копия старее нашей последней публикации.
     */
    static synchronized boolean adoptRemote(Context c, long remoteV, JSONArray items) {
        if (dirty(c) || items == null || remoteV < mineSp(c).getLong("pubv", 0)) return false;
        String sh = items.toString();
        if (sh.equals(mineSp(c).getString("items", "[]"))) return false;
        mineSp(c).edit().putString("items", sh).putBoolean("seeded", true).apply();
        return true;
    }

    /** После успешной публикации: сбросить «есть неотправленное», только если список не менялся с момента чтения. */
    static synchronized void markPublished(Context c, String snapshot, long v) {
        SharedPreferences.Editor e = mineSp(c).edit().putLong("pubv", v);
        if (snapshot.equals(mineSp(c).getString("items", "[]"))) e.putBoolean("dirty", false);
        e.apply();
    }

    static List<Item> materials(Context c, String subject) {
        List<Item> r = new ArrayList<>();
        for (Item it : active(c)) if (!it.isTest() && Homework.sameSubject(it.subject, subject)) r.add(it);
        return r;
    }

    /** Контрольные по предмету, которые ещё впереди (или сегодня) относительно показываемой даты. */
    static List<Item> tests(Context c, String subject, int dateKey) {
        List<Item> r = new ArrayList<>();
        int today = Schedule.dkey(Calendar.getInstance());
        for (Item it : active(c)) if (it.isTest() && it.date >= today && (it.date >= dateKey || dateKey == today) && Homework.sameSubject(it.subject, subject)) r.add(it);
        java.util.Collections.sort(r, (x, y) -> Integer.compare(x.date, y.date));
        return r;
    }

    static Item byId(Context c, String id) {
        for (Item it : active(c)) if (it.id.equals(id)) return it;
        return null;
    }

    // ---------- сроки ----------
    /** Время удаления материала, созданного в момент now: через EXP_DAYS дней в EXP_HOUR:00. */
    static long expForMaterial(long now) {
        Calendar x = Calendar.getInstance();
        x.setTimeInMillis(now);
        x.add(Calendar.DAY_OF_YEAR, EXP_DAYS);
        x.set(Calendar.HOUR_OF_DAY, EXP_HOUR); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }

    /** Контрольная с тестом подготовки живёт как материал (EXP_DAYS дней, исчезает в EXP_HOUR:00), но не короче самой контрольной. */
    static long expForQuiz(long now, int dateKey) { return Math.max(expForMaterial(now), expForTest(dateKey)); }

    /** Контрольная исчезает на следующий день после даты в EXP_HOUR:00. */
    static long expForTest(int dateKey) {
        Calendar x = Deadline.cal(dateKey);
        x.add(Calendar.DAY_OF_YEAR, 1);
        x.set(Calendar.HOUR_OF_DAY, EXP_HOUR);
        return x.getTimeInMillis();
    }

    // ---------- запись (только автор) ----------
    private static synchronized void save(Context c, List<Item> l) {
        mineSp(c).edit().putString("items", toJson(l).toString()).putBoolean("dirty", true).apply();
    }

    static boolean dirty(Context c) { return mineSp(c).getBoolean("dirty", false); }
    static void setDirty(Context c, boolean v) { mineSp(c).edit().putBoolean("dirty", v).apply(); }
    static boolean seeded(Context c) { return mineSp(c).getBoolean("seeded", false); }
    static void setSeeded(Context c) { mineSp(c).edit().putBoolean("seeded", true).apply(); }
    /** Первый запуск у автора: взять то, что уже лежит на GitHub, чтобы не затереть чужое при публикации. */
    static synchronized void seed(Context c, JSONArray remote) {
        if (mineSp(c).contains("items") && !mine(c).isEmpty()) { setSeeded(c); return; }
        mineSp(c).edit().putString("items", remote == null ? "[]" : remote.toString()).putBoolean("seeded", true).apply();
    }

    static synchronized void addMaterial(Context c, String subject, String title, String text) {
        long now = System.currentTimeMillis();
        List<Item> l = pruned(c);
        String tx = text.trim();
        if (tx.length() > MAX_TEXT) tx = tx.substring(0, MAX_TEXT);
        l.add(new Item("e" + now, KIND_MATERIAL, subject, title.trim(), tx, 0, expForMaterial(now)));
        save(c, l);
    }

    /** Материал с файлом: id задан заранее (по нему называется файл в репозитории). */
    static synchronized void addFileMaterial(Context c, String id, long now, String subject, String title, String note, String fileName, long size) {
        List<Item> l = pruned(c);
        String tx = note.trim();
        if (tx.length() > MAX_TEXT) tx = tx.substring(0, MAX_TEXT);
        Item it = new Item(id, KIND_MATERIAL, subject, title.trim(), tx, 0, expForMaterial(now));
        it.file = fileName;
        it.fsize = size;
        l.add(it);
        save(c, l);
    }

    static synchronized void addTest(Context c, String subject, String topic, int dateKey) {
        long now = System.currentTimeMillis();
        List<Item> l = pruned(c);
        l.add(new Item("e" + now, KIND_TEST, subject, topic.trim(), "", dateKey, expForTest(dateKey)));
        save(c, l);
    }

    static synchronized void remove(Context c, String id) {
        List<Item> l = new ArrayList<>();
        for (Item it : mine(c)) if (!it.id.equals(id)) l.add(it);
        save(c, l);
    }

    private static List<Item> pruned(Context c) {
        long now = System.currentTimeMillis();
        List<Item> l = new ArrayList<>();
        for (Item it : mine(c)) if (it.exp > now) l.add(it);
        return l;
    }

    // ---------- получено с GitHub ----------
    static boolean hasShared(Context c) { return sharedSp(c).contains("items"); }

    /** Сохранить скачанный файл. true, если содержимое изменилось. */
    static boolean saveShared(Context c, long v, JSONArray items) {
        String x = items == null ? "[]" : items.toString();
        boolean same = x.equals(sharedSp(c).getString("items", null));
        sharedSp(c).edit().putString("items", x).putLong("v", v).apply();
        return !same;
    }
}
