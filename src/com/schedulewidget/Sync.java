package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Общее расписание. Автор (телефон с токеном GitHub) жмёт «Опубликовать» — расписание уходит
 * в файл sync/schedule.json в репозитории. Остальные телефоны сами его скачивают и применяют.
 */
public class Sync {
    static final String REPO = "Ne-collab228/peremena-app";
    static final String PATH = "sync/schedule.json";
    static final String RAW = "https://raw.githubusercontent.com/" + REPO + "/main/" + PATH;
    static final String API = "https://api.github.com/repos/" + REPO + "/contents/" + PATH;
    static final long STALE_MS = 30 * 60 * 1000L;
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

    /** Телефон автора: есть токен, значит расписание правится здесь и не перезаписывается с сервера. */
    public static boolean isAuthor(Context c) { return !token(c).isEmpty(); }

    public static boolean enabled(Context c) { return sp(c).getBoolean("on", true); }

    public static void setEnabled(Context c, boolean on) { sp(c).edit().putBoolean("on", on).apply(); }

    public static long appliedVersion(Context c) { return sp(c).getLong("v", 0); }

    public static String status(Context c) { return sp(c).getString("status", ""); }

    public static long lastCheck(Context c) { return sp(c).getLong("try_at", 0); }

    public static boolean stale(Context c, long ms) {
        return enabled(c) && !isAuthor(c) && System.currentTimeMillis() - lastCheck(c) > ms;
    }

    // ---------- фоновая проверка раз в 5 минут ----------
    static final long BG_MS = 5 * 60 * 1000L;

    static android.app.PendingIntent bgIntent(Context c) {
        return android.app.PendingIntent.getBroadcast(c, 5, new android.content.Intent(c, SyncReceiver.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
    }

    /** Поставить следующую проверку через 5 минут (Android может чуть сдвинуть в режиме сна). */
    static void scheduleNext(Context c) {
        long at = System.currentTimeMillis() + BG_MS;
        sp(c).edit().putLong("next_at", at).apply();
        ((android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE))
                .setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, bgIntent(c));
    }

    /** Запустить цепочку проверок, если она не идёт (после перезагрузки, обновления приложения, сбоя). */
    static void ensureAlarm(Context c) {
        if (!enabled(c) || isAuthor(c)) return;
        long next = sp(c).getLong("next_at", 0);
        if (next == 0 || System.currentTimeMillis() > next + 2 * BG_MS) scheduleNext(c);
    }

    // ---------- получить ----------
    /** Скачать общее расписание и применить, если оно новее. Возвращает текст для пользователя. */
    public static String pull(Context c) {
        SharedPreferences s = sp(c);
        s.edit().putLong("try_at", System.currentTimeMillis()).apply();
        try {
            String body = new String(get(RAW + "?t=" + System.currentTimeMillis(), null), "UTF-8");
            JSONObject o = new JSONObject(body);
            long v = o.getLong("v");
            if (v <= appliedVersion(c)) return done(c, "Расписание актуально", false);
            SharedPreferences.Editor e = Schedule.sp(c).edit();
            for (String k : KEYS) {
                if (o.has(k) && !o.isNull(k)) e.putString(k, o.getString(k)); else e.remove(k);
            }
            e.putBoolean("vac_seed1", true);
            e.apply();
            s.edit().putLong("v", v).apply();
            ScheduleWidget.updateAll(c);
            return done(c, "Получено новое расписание", true);
        } catch (java.io.FileNotFoundException e) {
            return done(c, "Автор ещё не опубликовал расписание", false);
        } catch (Exception e) {
            return done(c, "Нет связи: " + e.getClass().getSimpleName(), false);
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
            return "Опубликовано. У остальных появится в течение получаса";
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("401") || m.contains("403") || m.contains("404"))
                return "GitHub не принял токен (нужен доступ Contents: Read and write к репозиторию)";
            return "Не удалось опубликовать: " + m;
        } catch (Exception e) {
            return "Не удалось опубликовать: " + e.getClass().getSimpleName();
        }
    }

    // ---------- сеть ----------
    static byte[] get(String url, String token) throws Exception {
        return send("GET", url, token, null);
    }

    static byte[] send(String method, String url, String token, String body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setRequestMethod(method);
        h.setRequestProperty("User-Agent", "Peremena");
        h.setRequestProperty("Accept", "application/vnd.github+json");
        if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = h.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
        }
        int code = h.getResponseCode();
        if (code == 404) throw new java.io.FileNotFoundException("HTTP 404");
        if (code >= 400) throw new java.io.IOException("HTTP " + code);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }
}
