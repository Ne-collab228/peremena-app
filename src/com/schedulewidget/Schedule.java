package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;

/** Данные расписания (хранятся в SharedPreferences) и расчёт "что сейчас". */
public class Schedule {
    public static final String[] DAY_SHORT = {"ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС"};
    public static final String[] DAY_FULL = {"Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"};
    public static final String[] DAY_ACC = {"понедельник", "вторник", "среду", "четверг", "пятницу", "субботу", "воскресенье"};
    public static final String[] MONTHS = {"янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"};

    static final int[] DEF_START = {11 * 60 + 20, 12 * 60 + 20, 13 * 60 + 10, 14 * 60, 15 * 60, 15 * 60 + 50, 16 * 60 + 40, 17 * 60 + 30};
    static final int[] DEF_END = {12 * 60 + 10, 13 * 60, 13 * 60 + 50, 14 * 60 + 40, 15 * 60 + 40, 16 * 60 + 30, 17 * 60 + 20, 18 * 60 + 10};
    static final String[][] DEF_LESSONS = {
        {"", "", "РОВ", "История", "Русский язык", "Музыка", "Литература", ""},
        {"Физкультура", "Математика", "Русский язык", "Английский язык", "Труд", "Труд", "Русский язык", ""},
        {"", "Математика", "Русский язык", "Литература", "ИЗО", "Биология", "", ""},
        {"", "Литература", "Русский язык", "Английский язык", "Математика", "Математика", "История", "География"},
        {"Математика", "История", "Русский язык", "Математика", "Английский язык", "Физкультура", "", ""},
        {"", "", "", "", "", "", "", ""},
        {"", "", "", "", "", "", "", ""},
    };

    public static class Lesson {
        public final int num, start, end;
        public final String name, room;
        Lesson(int num, String name, int start, int end, String room) {
            this.num = num; this.name = name; this.start = start; this.end = end; this.room = room;
        }
    }

    // ---------- кабинеты (по предмету) ----------
    static final String[][] DEF_ROOMS = {
        {"Математика", "308"}, {"Русский язык", "401"}, {"Литература", "401"}, {"География", "404"},
        {"Английский язык", "202"}, {"Труд", "205"}, {"ИЗО", "208"}, {"Музыка", "208"},
        {"Биология", "402"}, {"История", "405"}};

    static JSONObject rooms(Context c) {
        JSONObject o = new JSONObject();
        try {
            for (String[] r : DEF_ROOMS) o.put(r[0], r[1]);
            String s = sp(c).getString("rooms", null);
            if (s != null) { JSONObject u = new JSONObject(s); for (Iterator<String> it = u.keys(); it.hasNext(); ) { String k = it.next(); o.put(k, u.getString(k)); } }
        } catch (Exception ignored) { }
        return o;
    }

    public static String room(Context c, String subject) { return rooms(c).optString(subject, ""); }

    /** Пустая строка = "у этого предмета нет кабинета". */
    public static void setRoom(Context c, String subject, String room) {
        if (subject.isEmpty()) return;
        JSONObject o = rooms(c);
        try { o.put(subject, room); } catch (Exception ignored) { }
        sp(c).edit().putString("rooms", o.toString()).apply();
    }

    static String roomTag(Lesson l) { return l.room.isEmpty() ? "" : " · каб. " + l.room; }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("sched", Context.MODE_PRIVATE); }

    // ---------- даты ----------
    public static int dowOf(Calendar c) { return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7; } // пн = 0
    public static int minOf(Calendar c) { return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE); }
    public static int dkey(Calendar d) { return d.get(Calendar.YEAR) * 10000 + (d.get(Calendar.MONTH) + 1) * 100 + d.get(Calendar.DAY_OF_MONTH); }
    static String okey(Calendar d, int num) { return dkey(d) + "#" + num; }
    public static String dateLabel(Calendar d) { return d.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[d.get(Calendar.MONTH)]; }
    public static String hm(int min) { return (min / 60) + ":" + (min % 60 < 10 ? "0" : "") + (min % 60); }

    /** Ближайшая дата (сегодня или позже) с указанным днём недели. */
    public static Calendar nextDate(int dow) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, (dow - dowOf(c) + 7) % 7);
        return c;
    }

    /** Дата дня dow (пн = 0) в календарной неделе: week 0 — текущая, 1 — следующая. В воскресенье «текущая» — уже предстоящая. */
    public static Calendar nextDate(int dow, int week) {
        Calendar c = Calendar.getInstance();
        int t = dowOf(c);
        int toMonday = t == 6 ? 1 : -t;   // воскресенье: понедельник уже завтра
        c.add(Calendar.DAY_OF_YEAR, toMonday + 7 * week + dow);
        return c;
    }

    public static long atMinute(Calendar base, int dayOffset, int minute) {
        Calendar x = (Calendar) base.clone();
        x.add(Calendar.DAY_OF_YEAR, dayOffset);
        x.set(Calendar.HOUR_OF_DAY, minute / 60);
        x.set(Calendar.MINUTE, minute % 60);
        x.set(Calendar.SECOND, 0);
        x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }

    // ---------- постоянное расписание ----------
    public static String[][] base(Context c) {
        String[][] r = new String[7][8];
        for (int d = 0; d < 7; d++) r[d] = DEF_LESSONS[d].clone();
        String s = sp(c).getString("base", null);
        if (s != null) try {
            JSONArray a = new JSONArray(s);
            for (int d = 0; d < 7 && d < a.length(); d++) {
                JSONArray row = a.getJSONArray(d);
                for (int i = 0; i < 8 && i < row.length(); i++) r[d][i] = row.getString(i);
            }
        } catch (Exception ignored) { }
        return r;
    }

    public static String baseName(Context c, int dow, int num) { return base(c)[dow][num]; }

    public static void setBase(Context c, int dow, int num, String name) {
        String[][] b = base(c);
        b[dow][num] = name;
        JSONArray a = new JSONArray();
        for (String[] row : b) { JSONArray r = new JSONArray(); for (String x : row) r.put(x); a.put(r); }
        sp(c).edit().putString("base", a.toString()).apply();
    }

    // ---------- замены на конкретную дату ----------
    static JSONObject ov(Context c) {
        try { return new JSONObject(sp(c).getString("ov", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    public static boolean hasOverride(Context c, Calendar d, int num) { return ov(c).has(okey(d, num)); }

    public static String effective(Context c, Calendar d, int num) {
        JSONObject o = ov(c);
        String k = okey(d, num);
        if (o.has(k)) return o.optString(k, "");
        return base(c)[dowOf(d)][num];
    }

    /** name == "" означает "урок отменён в этот день". */
    public static void setOverride(Context c, Calendar d, int num, String name) {
        JSONObject o = ov(c);
        try { o.put(okey(d, num), name); } catch (Exception ignored) { }
        sp(c).edit().putString("ov", o.toString()).apply();
    }

    public static void clearOverride(Context c, Calendar d, int num) {
        JSONObject o = ov(c);
        o.remove(okey(d, num));
        sp(c).edit().putString("ov", o.toString()).apply();
    }

    /** Удаляет замены за прошедшие дни. */
    public static void prune(Context c) {
        JSONObject o = ov(c);
        int today = dkey(Calendar.getInstance());
        List<String> del = new ArrayList<>();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            try { if (Integer.parseInt(k.substring(0, k.indexOf('#'))) < today) del.add(k); } catch (Exception e) { del.add(k); }
        }
        if (!del.isEmpty()) {
            for (String k : del) o.remove(k);
            sp(c).edit().putString("ov", o.toString()).apply();
        }
        pruneVacs(c);
        JSONObject t = tov(c);
        List<String> old = new ArrayList<>();
        for (Iterator<String> it = t.keys(); it.hasNext(); ) {
            String k = it.next();
            try { if (Integer.parseInt(k) < today) old.add(k); } catch (Exception e) { old.add(k); }
        }
        if (!old.isEmpty()) {
            for (String k : old) t.remove(k);
            sp(c).edit().putString("tov", t.toString()).apply();
        }
    }

    // ---------- звонки ----------
    public static int[][] times(Context c) {
        int[][] t = new int[8][2];
        for (int i = 0; i < 8; i++) { t[i][0] = DEF_START[i]; t[i][1] = DEF_END[i]; }
        String s = sp(c).getString("times", null);
        if (s != null) try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < 8 && i < a.length(); i++) {
                JSONArray p = a.getJSONArray(i);
                t[i][0] = p.getInt(0); t[i][1] = p.getInt(1);
            }
        } catch (Exception ignored) { }
        return t;
    }

    public static void saveTimes(Context c, int[][] t) {
        JSONArray a = new JSONArray();
        for (int[] p : t) a.put(new JSONArray().put(p[0]).put(p[1]));
        sp(c).edit().putString("times", a.toString()).apply();
    }

    public static void resetTimes(Context c) { sp(c).edit().remove("times").apply(); }

    /** Убрать время уроков по дням недели («dtimes»), чтобы общие звонки действовали на все дни. */
    public static void clearDayTimes(Context c) { sp(c).edit().remove("dtimes").apply(); }

    // ---------- звонки на конкретную дату (разовое сокращение) ----------
    static JSONObject tov(Context c) {
        try { return new JSONObject(sp(c).getString("tov", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    public static boolean hasTimesOverride(Context c, Calendar d) { return tov(c).has("" + dkey(d)); }

    // ---------- время конкретного урока в конкретный день недели (навсегда) ----------
    static JSONObject dtv(Context c) {
        try { return new JSONObject(sp(c).getString("dtimes", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Задать время урока в этот день недели. Если совпало с общими звонками — отдельная запись не нужна. */
    public static void setDayTime(Context c, int dow, int slot, int st, int en) {
        JSONObject o = dtv(c);
        int[][] g = times(c);
        try {
            if (g[slot][0] == st && g[slot][1] == en) o.remove(dow + "#" + slot);
            else o.put(dow + "#" + slot, new JSONArray().put(st).put(en));
        } catch (Exception ignored) { }
        sp(c).edit().putString("dtimes", o.toString()).apply();
    }

    /** Звонки на дату: разовые, если заданы, иначе обычные. */
    public static int[][] timesFor(Context c, Calendar d) {
        int[][] t = times(c);
        try {
            JSONObject dv = dtv(c);
            int dw = dowOf(d);
            for (int i = 0; i < 8; i++) {
                JSONArray q = dv.optJSONArray(dw + "#" + i);
                if (q != null) { t[i][0] = q.getInt(0); t[i][1] = q.getInt(1); }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray a = tov(c).optJSONArray("" + dkey(d));
            if (a != null) for (int i = 0; i < 8 && i < a.length(); i++) {
                JSONArray p = a.getJSONArray(i);
                t[i][0] = p.getInt(0); t[i][1] = p.getInt(1);
            }
        } catch (Exception ignored) { }
        return t;
    }

    public static void setTimesOverride(Context c, Calendar d, int[][] t) {
        JSONArray a = new JSONArray();
        for (int[] p : t) a.put(new JSONArray().put(p[0]).put(p[1]));
        JSONObject o = tov(c);
        try { o.put("" + dkey(d), a); } catch (Exception ignored) { }
        sp(c).edit().putString("tov", o.toString()).apply();
    }

    public static void clearTimesOverride(Context c, Calendar d) {
        JSONObject o = tov(c);
        o.remove("" + dkey(d));
        sp(c).edit().putString("tov", o.toString()).apply();
    }

    // ---------- каникулы и выходные (периоды без уроков) ----------
    /** Перемена от стольких минут считается ОБЕДОМ. */
    public static final int LUNCH_MIN = 20;

    public static class Vac {
        public final int start, end;   // yyyymmdd включительно
        public final String name;
        Vac(int s, int e, String n) { start = s; end = e; name = n; }
    }

    // Каникулы 2026/27 из школьной таблицы (yyyymmdd)
    static final Object[][] DEF_VACS = {
        {20261005, 20261011, "Каникулы"}, {20261116, 20261122, "Каникулы"},
        {20261229, 20270110, "Каникулы"}, {20270222, 20270228, "Каникулы"},
        {20270412, 20270418, "Каникулы"}, {20270531, 20270831, "Летние каникулы"}};

    /** Один раз добавляет школьные каникулы к тем, что уже есть. */
    static void seedVacs(Context c) {
        if (sp(c).getBoolean("vac_seed1", false)) return;
        sp(c).edit().putBoolean("vac_seed1", true).apply();
        List<Vac> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("vac", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray v = a.getJSONArray(i);
                l.add(new Vac(v.getInt(0), v.getInt(1), v.getString(2)));
            }
        } catch (Exception ignored) { }
        for (Object[] d : DEF_VACS) l.add(new Vac((Integer) d[0], (Integer) d[1], (String) d[2]));
        saveVacs(c, l);
    }

    public static List<Vac> vacations(Context c) {
        seedVacs(c);
        List<Vac> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("vac", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray v = a.getJSONArray(i);
                r.add(new Vac(v.getInt(0), v.getInt(1), v.getString(2)));
            }
        } catch (Exception ignored) { }
        return r;
    }

    static void saveVacs(Context c, List<Vac> l) {
        JSONArray a = new JSONArray();
        for (Vac v : l) a.put(new JSONArray().put(v.start).put(v.end).put(v.name));
        sp(c).edit().putString("vac", a.toString()).apply();
    }

    public static void addVacation(Context c, Calendar from, Calendar to, String name) {
        List<Vac> l = vacations(c);
        int s = dkey(from), e = dkey(to);
        if (e < s) { int x = s; s = e; e = x; }
        l.add(new Vac(s, e, name.isEmpty() ? "Выходной" : name));
        saveVacs(c, l);
    }

    public static void removeVacation(Context c, int index) {
        List<Vac> l = vacations(c);
        if (index >= 0 && index < l.size()) { l.remove(index); saveVacs(c, l); }
    }

    /** Название каникул/выходного, если на эту дату уроков нет, иначе null. */
    public static String vacationAt(Context c, Calendar d) {
        int k = dkey(d);
        for (Vac v : vacations(c)) if (k >= v.start && k <= v.end) return v.name;
        return null;
    }

    static void pruneVacs(Context c) {
        int today = dkey(Calendar.getInstance());
        List<Vac> l = vacations(c), keep = new ArrayList<>();
        for (Vac v : l) if (v.end >= today) keep.add(v);
        if (keep.size() != l.size()) saveVacs(c, keep);
    }

    public static String dkeyLabel(int k) {
        return (k % 100) + " " + MONTHS[(k / 100) % 100 - 1];
    }

    /** Сбросить все разовые замены (уроки и звонки) на дату. */
    public static void clearDay(Context c, Calendar d) {
        for (int i = 0; i < 8; i++) clearOverride(c, d, i);
        clearTimesOverride(c, d);
    }

    // ---------- уроки на дату ----------
    public static List<Lesson> forDate(Context c, Calendar d) {
        List<Lesson> r = new ArrayList<>();
        if (vacationAt(c, d) != null) return r;
        int[][] t = timesFor(c, d);
        JSONObject rm = rooms(c);
        for (int i = 0; i < 8; i++) {
            String n = effective(c, d, i);
            if (!n.isEmpty()) r.add(new Lesson(i, n, t[i][0], t[i][1], rm.optString(n, "")));
        }
        java.util.Collections.sort(r, (x, y) -> x.start != y.start ? Integer.compare(x.start, y.start) : Integer.compare(x.num, y.num));
        return r;
    }

    // ---------- что показывать сейчас ----------
    public static class State {
        public String label = "", main = "", sub = "", cap = "";
        public long target, nextEvent;
        public int progress = -1;
        public boolean empty, noTimer, lunch;
        public Calendar cal;
        public String focusName = "", focusRoom = "";   // урок, о котором речь в виджете
        public Calendar focusDate;
    }

    public static State compute(Context c, long now) {
        State s = new State();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        s.cal = cal;
        int minNow = minOf(cal);
        List<Lesson> today = forDate(c, cal);
        Lesson cur = null, next = null, after = null, prev = null;
        for (int k = 0; k < today.size(); k++) {
            Lesson l = today.get(k);
            if (minNow >= l.start && minNow < l.end) {
                cur = l;
                if (k + 1 < today.size()) next = today.get(k + 1);
                break;
            }
            if (l.start > minNow) {
                next = l;
                if (k + 1 < today.size()) after = today.get(k + 1);
                break;
            }
            prev = l;
        }

        if (cur != null) {
            long start = atMinute(cal, 0, cur.start), end = atMinute(cal, 0, cur.end);
            s.target = end; s.nextEvent = end;
            s.progress = (int) (100 * (now - start) / Math.max(1, end - start));
            s.label = "ИДЁТ УРОК · " + hm(cur.start) + "–" + hm(cur.end) + roomTag(cur);
            s.main = cur.name;
            s.focusName = cur.name; s.focusRoom = cur.room; s.focusDate = cal;
            if (next == null) { s.sub = "Это последний урок"; s.cap = "до конца"; }
            else {
                int gap = next.start - cur.end;
                if (gap >= LUNCH_MIN) { s.sub = "Потом: 🍽 ОБЕД в " + hm(cur.end) + " (" + gap + " мин)"; s.cap = "до ОБЕДА"; }
                else {
                    s.sub = "Далее: " + next.name + (next.room.isEmpty() ? "" : " (" + next.room + ")") + ", " + hm(next.start);
                    s.cap = "до перемены";
                }
            }
        } else if (next != null) {
            s.target = atMinute(cal, 0, next.start); s.nextEvent = s.target;
            s.focusName = next.name; s.focusRoom = next.room; s.focusDate = cal;
            boolean lunch = prev != null && next.start - prev.end >= LUNCH_MIN;
            if (lunch) {
                s.lunch = true;
                int len = next.start - prev.end;
                long ls = atMinute(cal, 0, prev.end);
                s.progress = (int) (100 * (now - ls) / Math.max(1, s.target - ls));
                s.label = "🍽 ОБЕД · " + len + " МИН ПРАЗДНИКА 🍽";
                s.main = "ОБЕД!!!";
                s.sub = "Потом: " + next.name + (next.room.isEmpty() ? "" : " (" + next.room + ")") + ", " + hm(next.start);
                s.cap = "до конца обеда";
            } else {
                boolean first = today.get(0) == next;
                s.label = (first ? "СКОРО УРОКИ · в " : "ПЕРЕМЕНА · урок в ") + hm(next.start) + roomTag(next);
                s.main = next.name;
                s.sub = after == null ? "Это последний урок" : "Потом: " + after.name;
                s.cap = "до урока";
            }
        } else {
            int off = 1;
            List<Lesson> nd = new ArrayList<>();
            for (; off <= 130; off++) {
                Calendar d = (Calendar) cal.clone();
                d.add(Calendar.DAY_OF_YEAR, off);
                nd = forDate(c, d);
                if (!nd.isEmpty()) break;
            }
            long midnight = atMinute(cal, 1, 0);
            if (nd.isEmpty()) {
                s.empty = true;
                s.target = now; s.nextEvent = midnight;
                s.label = "РАСПИСАНИЕ ПУСТО";
                s.main = "Добавьте уроки";
                s.sub = "Откройте приложение «Перемена»";
            } else {
                Lesson f = nd.get(0);
                int nd0 = (dowOf(cal) + off) % 7;
                s.target = atMinute(cal, off, f.start);
                s.nextEvent = Math.min(midnight, s.target);
                String vac = vacationAt(c, cal);
                Calendar fd = (Calendar) cal.clone();
                fd.add(Calendar.DAY_OF_YEAR, off);
                String when = off == 1 ? "ЗАВТРА" : (vac != null ? "С " + dateLabel(fd).toUpperCase() : "В " + DAY_ACC[nd0].toUpperCase());
                s.label = (vac != null ? vac.toUpperCase() + " · УРОКИ " : today.isEmpty() ? "СЕГОДНЯ БЕЗ УРОКОВ · " : "УРОКИ ОКОНЧЕНЫ · ") + when + roomTag(f);
                s.main = f.name + ", " + hm(f.start);
                s.focusName = f.name; s.focusRoom = f.room; s.focusDate = fd;
                s.sub = nd.size() > 1 ? "Далее: " + nd.get(1).name : "Один урок";
                s.cap = "до уроков";
                long ms = s.target - now;
                if (ms > 36L * 3600000L) {   // до уроков больше суток — вместо таймера считаем дни
                    s.noTimer = true;
                    s.cap = "через " + (ms / 86400000L) + " дн.";
                }
            }
        }
        return s;
    }
}
