package com.schedulewidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Общее расписание. Автор (телефон с токеном GitHub) жмёт «Опубликовать» — расписание уходит
 * в файл sync/schedule.json в репозитории. Остальные телефоны сами его скачивают и применяют.
 */
public class Sync {
    static final String REPO = "Ne-collab228/peremena-app";
    static final String PATH = "sync/schedule.json";
    static final String RAW = "https://raw.githubusercontent.com/" + REPO + "/main/" + PATH;
    static final String API = "https://api.github.com/repos/" + REPO + "/contents/" + PATH;
    /** Какие данные расписания входят в общий файл (ключи SharedPreferences "sched"). */
    static final String[] KEYS = {"base", "times", "dtimes", "rooms", "vac", "ov", "tov"};

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("sync", Context.MODE_PRIVATE); }

    public static String token(Context c) {
        String t = sp(c).getString("token", "");
        if (t.isEmpty() && !Secrets.TOKEN.isEmpty()) {   // личная сборка автора: токен вшит при сборке
            t = Secrets.TOKEN;
            sp(c).edit().putString("token", t).apply();
        }
        return t;
    }

    public static void setToken(Context c, String t) { sp(c).edit().putString("token", t.trim()).apply(); }

    /** Достаёт токен из «голого» ключа или ссылки peremena://key?t=…; null, если не похоже на ключ. */
    static String parseKey(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.toLowerCase(java.util.Locale.ROOT).startsWith("peremena:")) {
            try {
                t = android.net.Uri.parse(t).getQueryParameter("t");
            } catch (Exception e) { return null; }
            if (t == null) return null;
            t = t.trim();
        }
        if (t.length() < 20 || t.length() > 300 || !t.matches("(ghp_|github_pat_|gho_|ghs_|ghu_)[A-Za-z0-9_]+")) return null;
        return t;
    }

    /** Телефон автора: есть токен, значит расписание правится здесь и не перезаписывается с сервера. */
    public static boolean isAuthor(Context c) { return !token(c).isEmpty(); }

    public static boolean enabled(Context c) { return sp(c).getBoolean("on", true); }

    public static void setEnabled(Context c, boolean on) { sp(c).edit().putBoolean("on", on).apply(); }

    public static long appliedVersion(Context c) { return sp(c).getLong("v", 0); }

    public static boolean notifyOn(Context c) { return sp(c).getBoolean("notify_changes", true); }

    public static void setNotifyOn(Context c, boolean on) { sp(c).edit().putBoolean("notify_changes", on).apply(); }

    public static String status(Context c) { return sp(c).getString("status", ""); }

    public static long lastCheck(Context c) { return sp(c).getLong("try_at", 0); }

    // ---------- проверка только при входе в приложение ----------
    static final String HW_PATH = "sync/homework.json";
    static final String HW_RAW = "https://raw.githubusercontent.com/" + REPO + "/main/" + HW_PATH;
    static final String HW_API = "https://api.github.com/repos/" + REPO + "/contents/" + HW_PATH;
    static final String EX_PATH = "sync/extras.json";
    static final String EX_RAW = "https://raw.githubusercontent.com/" + REPO + "/main/" + EX_PATH;
    static final String EX_API = "https://api.github.com/repos/" + REPO + "/contents/" + EX_PATH;
    static final long OPEN_GAP_MS = 20 * 1000L;
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static volatile long lastOpen = 0;

    /** Отменить будильник фоновой проверки, оставшийся от старых версий. */
    public static void cancelLegacyAlarm(Context c) {
        try {
            PendingIntent pi = PendingIntent.getBroadcast(c, 5, new Intent(c, SyncReceiver.class),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) {
                ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi);
                pi.cancel();
            }
            sp(c).edit().remove("next_at").apply();
        } catch (Exception ignored) { }
    }

    /** Заглушка для совместимости со старым кодом: фоновых будильников больше нет. */
    public static void ensureAlarm(Context c) { }

    /** Однократная миграция: не-разработчик и не автор получает расписание только из общего файла. */
    static void migrate(Context c) {
        SharedPreferences s = sp(c);
        if (s.getBoolean("migr1", false)) return;
        s.edit().putBoolean("migr1", true).apply();
        if (DevMode.on(c) || isAuthor(c)) return;
        SharedPreferences.Editor e = Schedule.sp(c).edit();
        for (String k : KEYS) e.remove(k);
        e.remove("vac_seed1");   // без сети снова подставятся встроенные каникулы; уроки и звонки встроенные по умолчанию
        e.apply();
        s.edit().putLong("v", 0).remove("etag").apply();
    }

    public static void onAppOpen(Context c) { onAppOpen(c, null); }

    /**
     * Вызывать при входе в приложение (onResume). Один фоновый поток: общее расписание и ДЗ (не автор)
     * либо загрузка ДЗ из Госуслуг и публикация (автор). onChanged (может быть null) вызывается
     * в фоновом потоке, если что-то поменялось и стоит перерисовать экран.
     */
    public static void onAppOpen(Context c, final Runnable onChanged) {
        final Context app = c.getApplicationContext();
        cancelLegacyAlarm(app);
        if (!enabled(app)) return;
        migrate(app);
        long now = System.currentTimeMillis();
        if (now - lastOpen < OPEN_GAP_MS) return;
        lastOpen = now;
        new Thread(() -> {
            boolean changed = false;
            try {
                boolean editor = isAuthor(app) && DevMode.on(app);   // телефон, где правят и публикуют
                if (isAuthor(app) && Homework.linked(app)) {
                    if (Homework.stale(app, Homework.STALE_MS)) {
                        String hr = Homework.sync(app);   // сам публикует ДЗ, если оно изменилось
                        if (!hr.startsWith("Обновлено")) publishHomework(app);   // не вышло обновить — всё равно догнать публикацию своих ДЗ
                        changed = true;
                    } else {
                        publishHomework(app); // догнать публикацию (если ДЗ загрузил виджет); без изменений — ничего не отправит
                    }
                }
                if (!editor) {
                    changed |= pull(app).startsWith("Получено");
                    changed |= pullHomework(app);
                }
                try {
                    if (!isAuthor(app)) changed |= pullExtras(app);
                    else if (Extras.dirty(app)) publishExtras(app);   // догнать публикацию, если раньше не было сети
                    else {   // свои правки уже опубликованы: подтянуть то, что автор добавил с другого устройства (например, с ПК)
                        try {   // только свежий успешный ответ; офлайн, 304 и 404 ничего не трогают
                            Object[] r = fetch(EX_RAW + "?t=" + System.currentTimeMillis(), null, null);
                            if ((Integer) r[0] == 200) {
                                JSONObject o = new JSONObject(new String((byte[]) r[1], "UTF-8"));
                                if (o.has("items")) changed |= Extras.adoptRemote(app, o.optLong("v", 0), o.optJSONArray("items"));
                            }
                        } catch (Exception ignored) { }
                    }
                } catch (Exception ignored) { }
            } catch (Exception ignored) { }
            if (changed) {
                ScheduleWidget.updateAll(app);
                if (onChanged != null) onChanged.run();
            }
        }).start();
    }

    // ---------- получить ----------
    /** Скачать общее расписание и применить, если оно новее. Возвращает текст для пользователя. */
    public static String pull(Context c) {
        if (!busy.compareAndSet(false, true)) return "Проверка уже идёт";
        try { return pullNow(c); } finally { busy.set(false); }
    }

    private static String pullNow(Context c) {
        SharedPreferences s = sp(c);
        s.edit().putLong("try_at", System.currentTimeMillis()).apply();
        try {
            String et = appliedVersion(c) > 0 ? s.getString("etag", null) : null;
            Object[] r = fetch(RAW + "?t=" + System.currentTimeMillis(), null, et);
            if ((Integer) r[0] == 304) return done(c, "Расписание актуально", false);
            JSONObject o = new JSONObject(new String((byte[]) r[1], "UTF-8"));
            long v = o.getLong("v");
            if (v <= appliedVersion(c)) {
                if (r[2] != null) s.edit().putString("etag", (String) r[2]).apply();
                return done(c, "Расписание актуально", false);
            }
            final boolean first = appliedVersion(c) == 0;
            final String[][][] before = first ? null : snapshot(c);
            final String roomsBefore = Schedule.sp(c).getString("rooms", "");
            SharedPreferences.Editor e = Schedule.sp(c).edit();
            for (String k : KEYS) {
                if (o.has(k) && !o.isNull(k)) e.putString(k, o.getString(k)); else e.remove(k);
            }
            e.putBoolean("vac_seed1", true);
            e.apply();
            if (!first) notifyIfChanged(c, before, roomsBefore);
            SharedPreferences.Editor se = s.edit().putLong("v", v);
            if (r[2] != null) se.putString("etag", (String) r[2]); else se.remove("etag");
            se.apply();
            ScheduleWidget.updateAll(c);
            return done(c, "Получено новое расписание", true);
        } catch (java.io.FileNotFoundException e) {
            return done(c, "Автор ещё не опубликовал расписание", false);
        } catch (Exception e) {
            return done(c, "Нет связи: " + e.getClass().getSimpleName(), false);
        }
    }

    // ---------- уведомление об изменениях ----------
    static final int NOTIFY_DAYS = 3;   // сегодня, завтра, послезавтра

    /** Уроки на ближайшие дни: [день][номер урока] = название ("" — нет урока / каникулы). */
    private static String[][][] snapshot(Context c) {
        String[][][] r = new String[NOTIFY_DAYS][1][8];
        for (int i = 0; i < NOTIFY_DAYS; i++) {
            java.util.Calendar d = java.util.Calendar.getInstance();
            d.add(java.util.Calendar.DAY_OF_MONTH, i);
            boolean vac = Schedule.vacationAt(c, d) != null;
            for (int n = 0; n < 8; n++) r[i][0][n] = vac ? "" : Schedule.effective(c, d, n);
        }
        return r;
    }

    private static String low(String s) { return s.toLowerCase(new java.util.Locale("ru")); }

    /** Сравнить расписание до и после применения общего файла и показать одно сводное уведомление. */
    private static void notifyIfChanged(Context c, String[][][] before, String roomsBefore) {
        try {
            if (!notifyOn(c) || before == null) return;
            String[][][] after = snapshot(c);
            java.util.List<String> lines = new java.util.ArrayList<>();
            for (int i = 0; i < NOTIFY_DAYS; i++) {
                java.util.Calendar d = java.util.Calendar.getInstance();
                d.add(java.util.Calendar.DAY_OF_MONTH, i);
                String day = i == 0 ? "Сегодня" : i == 1 ? "Завтра" : Schedule.DAY_FULL[Schedule.dowOf(d)];
                for (int n = 0; n < 8; n++) {
                    String o = before[i][0][n], w = after[i][0][n];
                    if (o.equals(w)) continue;
                    if (w.isEmpty()) lines.add(day + " отменён урок: " + low(o));
                    else if (o.isEmpty()) lines.add(day + " добавлен урок: " + low(w));
                    else lines.add(day + " замена: вместо " + low(o) + " — " + low(w));
                }
            }
            if (lines.isEmpty()) {
                if (roomsBefore.equals(Schedule.sp(c).getString("rooms", ""))) return;
                lines.add("Изменились кабинеты");
            }
            StringBuilder all = new StringBuilder();
            for (String l : lines) all.append(all.length() == 0 ? "" : "\n").append(l);
            String fp = Schedule.dkey(java.util.Calendar.getInstance()) + "|" + all;
            if (fp.equals(sp(c).getString("notif_fp", ""))) return;
            sp(c).edit().putString("notif_fp", fp).apply();
            SyncReceiver.notifyChanged(c, lines.get(0) + (lines.size() > 1 ? " (и ещё " + (lines.size() - 1) + ")" : ""), all.toString());
        } catch (Exception ignored) { }
    }

    /** Не автор: скачать общий файл ДЗ (с ETag). Возвращает true, если данные изменились. */
    static boolean pullHomework(Context c) {
        SharedPreferences s = sp(c);
        try {
            String et = Homework.hasShared(c) ? s.getString("hw_etag", null) : null;
            Object[] r = fetch(HW_RAW + "?t=" + System.currentTimeMillis(), null, et);
            if ((Integer) r[0] == 304) return false;
            JSONObject o = new JSONObject(new String((byte[]) r[1], "UTF-8"));
            boolean ch = Homework.saveShared(c, o.optLong("v", 0), o.optJSONArray("items"));
            if (r[2] != null) s.edit().putString("hw_etag", (String) r[2]).apply();
            return ch;
        } catch (Exception e) {
            return false;
        }
    }

    /** Не автор: скачать общий файл доп. материалов и контрольных (с ETag). true, если данные изменились. */
    static boolean pullExtras(Context c) {
        SharedPreferences s = sp(c);
        try {
            String et = Extras.hasShared(c) ? s.getString("ex_etag", null) : null;
            Object[] r = fetch(EX_RAW + "?t=" + System.currentTimeMillis(), null, et);
            if ((Integer) r[0] == 304) return false;
            JSONObject o = new JSONObject(new String((byte[]) r[1], "UTF-8"));
            if (!o.has("items")) return false;   // не тот файл — не трогаем то, что есть
            boolean ch = Extras.saveShared(c, o.optLong("v", 0), o.optJSONArray("items"));
            Files.cleanCache(c, Extras.active(c));
            if (r[2] != null) s.edit().putString("ex_etag", (String) r[2]).apply();
            return ch;
        } catch (java.io.FileNotFoundException e) {
            Extras.saveShared(c, 0, null);   // файла ещё нет — значит материалов нет
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Автор: выложить свои доп. материалы и контрольные (только не истёкшие) в sync/extras.json. */
    public static synchronized String publishExtras(Context c) {
        String tok = token(c);
        if (tok.isEmpty()) return "Нет токена автора, материал сохранён только у вас";
        try {
            String sha = null;
            try {
                JSONObject cur = new JSONObject(new String(get(EX_API + "?ref=main", tok), "UTF-8"));
                sha = cur.optString("sha", null);
                if (!Extras.seeded(c)) {   // этот телефон ещё не видел файл: сначала берём чужое, потом дописываем своё
                    String b64 = cur.optString("content", "").replace("\n", "");
                    JSONArray ra = null;
                    if (!b64.isEmpty()) ra = new JSONObject(new String(Base64.decode(b64, Base64.DEFAULT), "UTF-8")).optJSONArray("items");
                    Extras.seed(c, ra);
                }
            } catch (java.io.FileNotFoundException ignored) { Extras.setSeeded(c); }   // файла ещё нет — создадим
            long now = System.currentTimeMillis();
            final String snap = Extras.mineSp(c).getString("items", "[]");
            java.util.List<Extras.Item> l = new java.util.ArrayList<>();
            for (Extras.Item it : Extras.mine(c)) if (it.exp > now) l.add(it);
            JSONObject o = new JSONObject().put("v", now).put("items", Extras.toJson(l));
            String content = Base64.encodeToString(o.toString().getBytes("UTF-8"), Base64.NO_WRAP);
            JSONObject put = new JSONObject().put("message", "Доп. материалы обновлены").put("content", content).put("branch", "main");
            if (sha != null) put.put("sha", sha);
            send("PUT", EX_API, tok, put.toString());
            Extras.markPublished(c, snap, now);
            Files.cleanCache(c, l);
            Files.prune(c, l);
            return "Опубликовано. У остальных появится при ближайшем входе в приложение";
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("401") || m.contains("403") || m.contains("404"))
                return "GitHub не принял токен (нужен доступ Contents: Read and write)";
            return "Не удалось опубликовать: " + m;
        } catch (Exception e) {
            return "Не удалось опубликовать: " + e.getClass().getSimpleName();
        }
    }

    private static String done(Context c, String msg, boolean ok) {
        sp(c).edit().putString("status", msg).apply();
        if (ok) sp(c).edit().putLong("ok_at", System.currentTimeMillis()).apply();
        return msg;
    }

    // ---------- опубликовать ----------
    public static String publish(Context c) {
        String tok = token(c);
        if (tok.isEmpty()) return "Сначала вставьте токен GitHub";
        try {
            long v = System.currentTimeMillis();
            SharedPreferences ss = Schedule.sp(c);
            JSONObject o = new JSONObject().put("v", v);
            for (String k : KEYS) { String x = ss.getString(k, null); if (x != null) o.put(k, x); }
            String content = Base64.encodeToString(o.toString().getBytes("UTF-8"), Base64.NO_WRAP);

            String sha = null;
            try {
                JSONObject cur = new JSONObject(new String(get(API + "?ref=main", tok), "UTF-8"));
                sha = cur.optString("sha", null);
            } catch (java.io.FileNotFoundException ignored) { }   // файла ещё нет — создадим

            JSONObject put = new JSONObject()
                    .put("message", "Расписание обновлено")
                    .put("content", content)
                    .put("branch", "main");
            if (sha != null) put.put("sha", sha);
            send("PUT", API, tok, put.toString());
            sp(c).edit().putLong("v", v).putString("status", "Опубликовано").putLong("pub_at", v).apply();
            return "Опубликовано. У остальных появится при ближайшем входе в приложение";
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("401") || m.contains("403") || m.contains("404"))
                return "GitHub не принял токен (нужен доступ Contents: Read and write к репозиторию)";
            return "Не удалось опубликовать: " + m;
        } catch (Exception e) {
            return "Не удалось опубликовать: " + e.getClass().getSimpleName();
        }
    }

    /** Автор: опубликовать ДЗ из Госуслуг и добавленные вручную (предмет/текст/даты, без личных данных), только если содержимое изменилось. */
    public static synchronized String publishHomework(Context c) {
        String tok = token(c);
        if (tok.isEmpty()) return "Нет токена автора";
        if (!Homework.linked(c)) return "Сначала войдите через Госуслуги";
        try {
            java.util.List<Homework.Item> list = new java.util.ArrayList<>(Homework.own(c));
            java.util.Calendar old = java.util.Calendar.getInstance();
            old.add(java.util.Calendar.DAY_OF_YEAR, -45);
            String lim = Homework.dateStr(old);
            for (Homework.Item m : Homework.manual(c)) if (m.ready.compareTo(lim) >= 0) list.add(m);   // свои ДЗ автора тоже уходят всем, но не старше 45 дней
            java.util.Set<String> seen = new java.util.HashSet<>();
            java.util.List<String> rows = new java.util.ArrayList<>();
            java.util.Map<String, JSONObject> by = new java.util.HashMap<>();
            for (Homework.Item it : list) {
                if (!seen.add(it.subject + "|" + it.text + "|" + it.ready)) continue;   // одинаковые не дублируем
                JSONObject j = new JSONObject().put("s", it.subject).put("t", it.text).put("i", it.issue).put("r", it.ready);
                String k = j.toString();
                rows.add(k); by.put(k, j);
            }
            java.util.Collections.sort(rows);
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String k : rows) arr.put(by.get(k));
            String hash = sha256(arr.toString());
            if (hash.equals(sp(c).getString("hw_pub_hash", ""))) return "ДЗ без изменений";
            long v = System.currentTimeMillis();
            JSONObject o = new JSONObject().put("v", v).put("items", arr);
            String content = Base64.encodeToString(o.toString().getBytes("UTF-8"), Base64.NO_WRAP);
            String sha = null;
            try {
                JSONObject cur = new JSONObject(new String(get(HW_API + "?ref=main", tok), "UTF-8"));
                sha = cur.optString("sha", null);
            } catch (java.io.FileNotFoundException ignored) { }
            JSONObject put = new JSONObject().put("message", "ДЗ обновлено").put("content", content).put("branch", "main");
            if (sha != null) put.put("sha", sha);
            send("PUT", HW_API, tok, put.toString());
            sp(c).edit().putString("hw_pub_hash", hash).apply();
            return "ДЗ опубликовано";
        } catch (Exception e) {
            return "ДЗ не опубликовано: " + e.getClass().getSimpleName();
        }
    }

    private static String sha256(String x) throws Exception {
        byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(x.getBytes("UTF-8"));
        StringBuilder b = new StringBuilder();
        for (byte y : d) b.append(String.format("%02x", y));
        return b.toString();
    }

    // ---------- сеть ----------
    static byte[] get(String url, String token) throws Exception {
        return send("GET", url, token, null);
    }

    static byte[] send(String method, String url, String token, String body) throws Exception {
        return (byte[]) request(method, url, token, body, null)[1];
    }

    /** GET с ETag: {код, тело, etag}. Код 304 — не менялось (тело null). */
    static Object[] fetch(String url, String token, String etag) throws Exception {
        return request("GET", url, token, null, etag);
    }

    private static Object[] request(String method, String url, String token, String body, String etag) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(8000);
            h.setReadTimeout(body != null && body.length() > 100000 ? 60000 : 8000);   // большой файл дольше принимается
            h.setRequestMethod(method);
            h.setRequestProperty("User-Agent", "Peremena");
            h.setRequestProperty("Accept", "application/vnd.github+json");
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (etag != null && !etag.isEmpty()) h.setRequestProperty("If-None-Match", etag);
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream os = h.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
            }
            int code = h.getResponseCode();
            if (code == 304) return new Object[]{304, null, etag};
            if (code == 404) throw new java.io.FileNotFoundException("HTTP 404");
            if (code >= 400) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) bo.write(buf, 0, n);
                return new Object[]{code, bo.toByteArray(), h.getHeaderField("ETag")};
            }
        } finally { h.disconnect(); }
    }
}
