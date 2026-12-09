package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Домашние задания из «Госуслуги Моя школа»: загрузка, хранение, поиск по дате и предмету. */
public class Homework {
    static final String HOST = "https://www.gosuslugi.ru";
    static final String PAGE = HOST + "/school/homework";
    static final long STALE_MS = 30 * 60 * 1000L;

    public static class Item {
        public final String id, subject, text, issue, ready;   // даты как yyyy-MM-dd
        Item(String id, String subject, String text, String issue, String ready) {
            this.id = id; this.subject = subject; this.text = text; this.issue = issue; this.ready = ready;
        }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Item)) return false;
            Item x = (Item) o;
            return id.equals(x.id) && subject.equals(x.subject) && text.equals(x.text) && ready.equals(x.ready);
        }
        @Override public int hashCode() { return java.util.Objects.hash(id, subject, text, ready); }
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hw", Context.MODE_PRIVATE); }

    public static boolean linked(Context c) { return !sp(c).getString("student", "").isEmpty(); }

    public static String status(Context c) { return sp(c).getString("status", ""); }

    public static long lastOk(Context c) { return sp(c).getLong("ok_at", 0); }

    /** Давно не пробовали обновить (успешно или нет). */
    public static boolean stale(Context c, long ms) {
        return System.currentTimeMillis() - sp(c).getLong("try_at", 0) > ms;
    }

    static void saveUserAgent(Context c, String ua) { sp(c).edit().putString("ua", ua).apply(); }

    /** Выйти: забыть ученика, ДЗ и сессию Госуслуг (свои вручную добавленные ДЗ остаются). */
    public static void logout(Context c) {
        sp(c).edit().clear().apply();
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) { }
    }

    // ---------- даты ----------
    public static String dateStr(Calendar d) {
        return String.format("%04d-%02d-%02d", d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH));
    }

    /** Идентификаторы недель для запроса: прошлая, эта и ещё две следующие, всего 4 (формат «неделя+год», например 492026; недели 1–9 без ведущего нуля). */
    static List<String> intervals() {
        List<String> r = new ArrayList<>();
        Calendar c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.setMinimalDaysInFirstWeek(4);
        c.add(Calendar.WEEK_OF_YEAR, -1);
        for (int i = 0; i < 4; i++) {
            r.add(c.get(Calendar.WEEK_OF_YEAR) + "" + c.getWeekYear());
            c.add(Calendar.WEEK_OF_YEAR, 1);
        }
        return r;
    }

    // ---------- хранение ----------
    static SharedPreferences shared(Context c) { return c.getSharedPreferences("hwshared", Context.MODE_PRIVATE); }

    /** Есть ли общие ДЗ, скачанные с GitHub. */
    public static boolean hasShared(Context c) { return shared(c).contains("items"); }

    /** Сохранить общие ДЗ из файла sync/homework.json. Возвращает true, если данные поменялись. */
    static boolean saveShared(Context c, long v, JSONArray items) {
        String x = items == null ? "[]" : items.toString();
        boolean same = x.equals(shared(c).getString("items", null));
        shared(c).edit().putString("items", x).putLong("v", v).apply();
        return !same;
    }

    /** ДЗ: свои из Госуслуг, а если входа нет и есть общие данные — общие. */
    public static List<Item> all(Context c) {
        List<Item> r = new ArrayList<>((!linked(c) && hasShared(c)) ? read(shared(c).getString("items", "[]")) : own(c));
        r.addAll(manual(c));
        return r;
    }

    // ---------- ДЗ, добавленные вручную ----------
    static SharedPreferences mine(Context c) { return c.getSharedPreferences("hwmine", Context.MODE_PRIVATE); }

    public static List<Item> manual(Context c) { return read(mine(c).getString("items", "[]")); }

    public static boolean isManual(Item it) { return it.id.startsWith("my_"); }

    /** Добавить своё ДЗ к уроку (subject) на дату ready (yyyy-MM-dd). */
    public static synchronized void addManual(Context c, String subject, String text, String ready) {
        try {
            JSONArray a = new JSONArray(mine(c).getString("items", "[]"));
            Calendar old = Calendar.getInstance();
            old.add(Calendar.DAY_OF_YEAR, -45);
            String lim = dateStr(old);
            JSONArray out = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("r").compareTo(lim) >= 0) out.put(a.getJSONObject(i));
            out.put(new JSONObject().put("id", "my_" + System.currentTimeMillis()).put("s", subject).put("t", text.trim())
                    .put("i", dateStr(Calendar.getInstance())).put("r", ready));
            mine(c).edit().putString("items", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static synchronized void removeManual(Context c, String id) {
        try {
            JSONArray a = new JSONArray(mine(c).getString("items", "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("id").equals(id)) out.put(a.getJSONObject(i));
            mine(c).edit().putString("items", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Только свои ДЗ из Госуслуг. */
    static List<Item> own(Context c) { return read(sp(c).getString("items", "[]")); }

    private static List<Item> read(String json) {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                r.add(new Item(o.optString("id"), o.optString("s"), o.optString("t"), o.optString("i"), o.optString("r")));
            }
        } catch (Exception ignored) { }
        return r;
    }

    /** Разбирает ответ datamart, сохраняет ДЗ. Возвращает число заданий или -1 при ошибке разбора. */
    static int ingest(Context c, String studentId, String datamartJson) {
        try {
            JSONArray blocks = new JSONArray(datamartJson);
            Set<String> seen = new HashSet<>();
            JSONArray out = new JSONArray();
            for (int b = 0; b < blocks.length(); b++) {
                JSONArray data = blocks.getJSONObject(b).optJSONArray("data");
                if (data == null) continue;
                for (int i = 0; i < data.length(); i++) {
                    JSONObject o = data.getJSONObject(i);
                    String id = o.optString("id", o.optString("homeworks_id", ""));
                    String text = o.optString("description", "").trim();
                    String subj = o.optString("subject_name", "").trim();
                    String ready = o.optString("plan_ready_date", "");
                    if (text.isEmpty() || ready.isEmpty()) continue;
                    if (!seen.add(id + "|" + subj + "|" + text + "|" + ready)) continue;
                    out.put(new JSONObject().put("id", id).put("s", subj).put("t", text)
                            .put("i", o.optString("issue_date", "")).put("r", ready));
                }
            }
            sp(c).edit().putString("student", studentId).putString("items", out.toString())
                    .putLong("ok_at", System.currentTimeMillis()).putLong("try_at", System.currentTimeMillis())
                    .putString("status", "Обновлено · заданий: " + out.length()).apply();
            return out.length();
        } catch (Exception e) {
            return -1;
        }
    }

    static void fail(Context c, String why) {
        sp(c).edit().putLong("try_at", System.currentTimeMillis()).putString("status", why).apply();
    }

    // ---------- загрузка (фоновый поток!) ----------
    /** Запрашивает ДЗ с сервера, используя сессию Госуслуг из WebView. Возвращает текст статуса. */
    public static String sync(Context c) { return sync(c, true); }

    /** publish=false — из виджета (лимит времени goAsync): публикацию догонит приложение при входе. */
    public static String sync(Context c, boolean publish) {
        if (!busy.compareAndSet(false, true)) return status(c);
        try {
            String r = syncNow(c);
            if (publish && Sync.isAuthor(c) && r.startsWith("Обновлено")) Sync.publishHomework(c);   // только если содержимое изменилось
            return r;
        } finally { busy.set(false); }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();

    private static String syncNow(Context c) {
        String cookie = null;
        try { cookie = CookieManager.getInstance().getCookie(HOST); } catch (Exception ignored) { }
        // WebView мог потерять сессионные cookie (перезапуск, чистка памяти) — вернём сохранённую копию
        if ((cookie == null || cookie.isEmpty()) && !sp(c).getString("cookie", "").isEmpty()) {
            cookie = sp(c).getString("cookie", "");
            try {
                CookieManager cm = CookieManager.getInstance();
                for (String part : cookie.split(";\\s*")) cm.setCookie(HOST, part + "; Max-Age=2592000; Path=/; Secure");
                cm.flush();
            } catch (Exception ignored) { }
        }
        if (cookie == null || cookie.isEmpty()) { fail(c, "Нужно войти через Госуслуги"); return status(c); }
        try {
            String[] r = http(c, "GET", "/api/myschool/v2/auth/student?role=student&_=" + Math.random(), null, cookie);
            if (r[0].equals("401") || r[0].equals("403")) { sp(c).edit().remove("cookie").apply(); fail(c, "Сессия истекла — войдите снова"); return status(c); }
            if (!r[0].equals("200")) { fail(c, "Ошибка сервера (" + r[0] + ") при входе"); return status(c); }
            JSONArray st = new JSONArray(r[1]);
            if (st.length() == 0) { fail(c, "В аккаунте не найден ученик"); return status(c); }
            String sid = st.getJSONObject(0).getString("student_id");

            JSONArray body = new JSONArray();
            for (String iv : intervals())
                body.put(new JSONObject().put("interval_id", iv).put("obj_type", "student_homeworks_materials").put("student_id", sid));
            r = http(c, "POST", "/api/myschool/v1/datamart?_=" + Math.random(), body.toString(), cookie);
            if (r[0].equals("401") || r[0].equals("403")) { sp(c).edit().remove("cookie").apply(); fail(c, "Сессия истекла — войдите снова"); return status(c); }
            if (!r[0].equals("200")) { fail(c, "Ошибка сервера (" + r[0] + ") при загрузке ДЗ"); return status(c); }
            if (ingest(c, sid, r[1]) < 0) fail(c, "Не удалось разобрать ответ сервера");
            else {
                // успешный запрос продлевает сессию на сервере; копию cookie держим про запас
                try { String fresh = CookieManager.getInstance().getCookie(HOST); if (fresh != null && !fresh.isEmpty()) sp(c).edit().putString("cookie", fresh).apply(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            fail(c, "Нет связи с сервером");
        }
        return status(c);
    }

    private static String[] http(Context c, String method, String path, String body, String cookie) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(HOST + path).openConnection();
        h.setRequestMethod(method);
        h.setConnectTimeout(15000);
        h.setReadTimeout(20000);
        String ua = sp(c).getString("ua", "");
        if (ua.isEmpty()) ua = System.getProperty("http.agent", "Mozilla/5.0 (Linux; Android 14)");
        h.setRequestProperty("User-Agent", ua);
        h.setRequestProperty("Accept", "application/json, text/plain, */*");
        h.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9");
        h.setRequestProperty("Referer", PAGE);
        h.setRequestProperty("Cookie", cookie);
        if (body != null) {
            h.setRequestProperty("Origin", HOST);
            h.setRequestProperty("Content-Type", "application/json");
            h.setDoOutput(true);
            OutputStream os = h.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
        }
        int code = h.getResponseCode();
        try {   // сервер может обновить сессию через Set-Cookie — кладём в общее хранилище WebView
            java.util.List<String> sc = h.getHeaderFields().get("Set-Cookie");
            if (sc != null) { CookieManager cm = CookieManager.getInstance(); for (String x : sc) cm.setCookie(HOST, x); cm.flush(); }
        } catch (Exception ignored) { }
        InputStream is = code >= 400 ? h.getErrorStream() : h.getInputStream();
        String text = "";
        if (is != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
            text = bo.toString("UTF-8");
        }
        h.disconnect();
        return new String[]{"" + code, text};
    }

    // ---------- поиск ----------
    /** Приводит названия предметов к общему виду («Англ. яз.» = «Английский язык» и т.п.). */
    static String norm(String s) {
        String x = s.toLowerCase().trim().replace('ё', 'е');
        x = x.replace("англ. яз.", "английский язык").replace("англ.яз.", "английский язык")
                .replace("физическая культура", "физкультура").replace("технология", "труд")
                .replace("изобразительное искусство", "изо")
                .replace("рус. яз.", "русский язык").replace("русск. яз.", "русский язык").replace("рус.яз.", "русский язык")
                .replace("лит-ра", "литература").replace("лит.", "литература")
                .replace("матем.", "математика").replace("информ.", "информатика").replace("разговоры о важном", "ров");
        return x;
    }

    static boolean sameSubject(String a, String b) {
        String x = norm(a), y = norm(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        return x.equals(y);
    }

    /** Все ДЗ, заданные на эту дату (то есть к уроку в этот день). */
    public static List<Item> forDate(Context c, Calendar d) {
        String k = dateStr(d);
        List<Item> r = new ArrayList<>();
        for (Item it : all(c)) if (it.ready.equals(k)) r.add(it);
        return r;
    }

    /** ДЗ по предмету на дату. */
    public static List<Item> forLesson(Context c, Calendar d, String subject) {
        List<Item> r = new ArrayList<>();
        for (Item it : forDate(c, d)) if (sameSubject(it.subject, subject)) r.add(it);
        return r;
    }

    public static String join(List<Item> l) {
        StringBuilder sb = new StringBuilder();
        for (Item it : l) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(it.text.replace('\n', ' '));
        }
        return sb.toString();
    }
}
