package com.schedulewidget;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Автообновление: новая версия берётся из GitHub Releases публичного репозитория. */
class Updater {
    static final String API = "https://api.github.com/repos/Ne-collab228/peremena-app/releases/latest";

    static class Info { String version, url, notes; long size; }

    interface ProgressCb { void progress(int percent); }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("upd", Context.MODE_PRIVATE); }

    static String installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    static int[] num(String v) {
        String[] p = v.replaceFirst("^[vV]", "").split("\\.");
        int[] r = new int[4];
        for (int i = 0; i < p.length && i < 4; i++) {
            try { r[i] = Integer.parseInt(p[i].replaceAll("[^0-9]", "")); } catch (Exception ignored) { }
        }
        return r;
    }

    /** a новее b (по числам, а не по строке: 1.10 > 1.9). */
    static boolean newer(String a, String b) {
        int[] x = num(a), y = num(b);
        for (int i = 0; i < 4; i++) if (x[i] != y[i]) return x[i] > y[i];
        return false;
    }

    static boolean due(Context c, long ms) { return System.currentTimeMillis() - sp(c).getLong("checked", 0) > ms; }

    static void markChecked(Context c) { sp(c).edit().putLong("checked", System.currentTimeMillis()).apply(); }

    /** Есть ли новая версия. Блокирует (сеть): звать из потока. При любой ошибке — null. */
    static Info check(Context c) {
        if (Flavor.TEST) return null;   // тестовая копия не обновляется из Releases (другой пакет)
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(API).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(10000);
            h.setRequestProperty("User-Agent", "Peremena");
            h.setRequestProperty("Accept", "application/vnd.github+json");
            if (h.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) sb.append(new String(buf, 0, n, "UTF-8"));
            }
            JSONObject o = new JSONObject(sb.toString());
            String tag = o.getString("tag_name").replaceFirst("^[vV]", "");
            if (!newer(tag, installed(c))) return null;
            JSONArray as = o.getJSONArray("assets");
            for (int i = 0; i < as.length(); i++) {
                JSONObject a = as.getJSONObject(i);
                if (a.getString("name").toLowerCase().endsWith(".apk")) {
                    Info r = new Info();
                    r.version = tag; r.url = a.getString("browser_download_url");
                    r.size = a.optLong("size", 0); r.notes = o.optString("body", "");
                    return r;
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    static boolean canInstall(Context c) { return c.getPackageManager().canRequestPackageInstalls(); }

    static Intent permissionIntent(Context c) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()));
    }

    /** Скачать APK и сразу запустить установку. Звать из потока. */
    static void download(Context c, Info i, ProgressCb cb) throws Exception {
        File f = new File(c.getCacheDir(), "update.apk");
        String url = i.url;
        HttpURLConnection h = null;
        for (int hop = 0; hop < 6; hop++) {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "Peremena");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                if (loc == null) throw new java.io.IOException("redirect без Location");
                url = new URL(new URL(url), loc).toString();
                h.disconnect();
                h = null;
                continue;
            }
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            break;
        }
        if (h == null) throw new java.io.IOException("слишком много перенаправлений");
        long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : i.size, got = 0;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[16384];
            int last = -1;
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                got += n;
                if (total > 0 && cb != null) { int p = (int) (100 * got / total); if (p != last) { last = p; cb.progress(p); } }
            }
        }
        if (i.size > 0 && f.length() != i.size) { f.delete(); throw new java.io.IOException("файл скачан не полностью"); }
        install(c, f);
    }

    static void install(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            try (OutputStream out = s.openWrite("update", 0, apk.length()); InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent it = new Intent(c, InstallReceiver.class).setPackage(c.getPackageName());
            android.app.PendingIntent p = android.app.PendingIntent.getBroadcast(c, id, it,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_MUTABLE);
            s.commit(p.getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally { s.close(); }
    }
}
