package com.schedulewidget;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Файлы доп. материалов (docx, txt, картинки). Автор загружает файл в sync/files/<id>.<расширение> публичного репозитория,
 * остальные телефоны скачивают его при первом открытии и кэшируют в filesDir/extras_files.
 */
class Files {
    static final long MAX_BYTES = 8L * 1024 * 1024;   // один файл: GitHub API принимает больше, но телефону и сети хватит этого
    static final String DIR = "sync/files";
    static final String[] EXTS = {"docx", "txt", "png", "jpg", "jpeg", "webp", "gif"};

    static String ext(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.');
        if (i < 0) return "";
        return name.substring(i + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static boolean supported(String name) {
        String e = ext(name);
        for (String x : EXTS) if (x.equals(e)) return true;
        return false;
    }

    static boolean isImage(String name) {
        String e = ext(name);
        return e.equals("png") || e.equals("jpg") || e.equals("jpeg") || e.equals("webp") || e.equals("gif");
    }

    /** Имя файла в репозитории и в кэше: id записи + расширение (id состоит из букв и цифр). */
    static String storeName(Extras.Item it) { return it.id.replaceAll("[^A-Za-z0-9_-]", "") + "." + ext(it.file); }

    static File cacheFile(Context c, Extras.Item it) {
        File d = new File(c.getFilesDir(), "extras_files");
        d.mkdirs();
        return new File(d, storeName(it));
    }

    static void saveCache(Context c, Extras.Item it, byte[] data) throws Exception {
        File f = cacheFile(c, it), tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(data); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("cache"); }
    }

    /** Файл записи: из кэша или скачать с GitHub. Вызывать не из главного потока. null — не удалось (причина в err[0]). */
    static synchronized File obtain(Context c, Extras.Item it, String[] err) {
        File f = cacheFile(c, it);
        if (f.length() > 0 && (it.fsize <= 0 || f.length() == it.fsize)) return f;   // размер не совпал — кэш битый, качаем заново
        try {
            String url = "https://raw.githubusercontent.com/" + Sync.REPO + "/main/" + DIR + "/" + storeName(it) + "?t=" + System.currentTimeMillis();
            byte[] data = download(url);
            saveCache(c, it, data);
            return f;
        } catch (java.io.FileNotFoundException e) {
            err[0] = "Файл ещё не появился на сервере. Попробуйте через пару минут";
        } catch (Exception e) {
            err[0] = "Не удалось скачать файл. Проверьте интернет";
        }
        return null;
    }

    private static byte[] download(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        try {
            h.setConnectTimeout(10000);
            h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent", "Peremena");
            int code = h.getResponseCode();
            if (code == 404) throw new java.io.FileNotFoundException("404");
            if (code >= 400) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) {
                    bo.write(buf, 0, n);
                    if (bo.size() > MAX_BYTES + 1024) throw new java.io.IOException("too big");
                }
                return bo.toByteArray();
            }
        } finally { h.disconnect(); }
    }

    /** Автор: выложить файл в репозиторий. null — готово, иначе текст ошибки. */
    static String upload(Context c, Extras.Item it, byte[] data) {
        String tok = Sync.token(c);
        if (tok.isEmpty()) return "Нет токена автора";
        try {
            String api = "https://api.github.com/repos/" + Sync.REPO + "/contents/" + DIR + "/" + storeName(it);
            String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
            JSONObject put = new JSONObject().put("message", "Файл материала").put("content", b64).put("branch", "main");
            Sync.send("PUT", api, tok, put.toString());
            return null;
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("401") || m.contains("403") || m.contains("404")) return "GitHub не принял токен (нужен доступ Contents: Read and write)";
            return "Не удалось загрузить файл: " + m;
        } catch (Throwable e) {
            return "Не удалось загрузить файл: " + e.getClass().getSimpleName();
        }
    }

    /** Убрать из кэша телефона файлы истёкших и удалённых материалов. */
    static void cleanCache(Context c, java.util.List<Extras.Item> alive) {
        try {
            Set<String> keep = new HashSet<>();
            for (Extras.Item it : alive) if (it.hasFile()) keep.add(storeName(it));
            File[] fs = new File(c.getFilesDir(), "extras_files").listFiles();
            if (fs != null) for (File f : fs) if (!keep.contains(f.getName())) f.delete();
        } catch (Exception ignored) { }
    }

    /**
     * Автор: убрать из репозитория файлы, на которые не ссылается ни одна запись (материал удалён или истёк).
     * Файлы моложе суток не трогаем: запись про них могла быть ещё не опубликована. Любые ошибки молча игнорируем.
     */
    static void prune(Context c, java.util.List<Extras.Item> alive) {
        String tok = Sync.token(c);
        if (tok.isEmpty()) return;
        try {
            Set<String> keep = new HashSet<>();
            for (Extras.Item it : alive) if (it.hasFile()) keep.add(storeName(it));
            String api = "https://api.github.com/repos/" + Sync.REPO + "/contents/" + DIR;
            JSONArray l = new JSONArray(new String(Sync.get(api + "?ref=main", tok), "UTF-8"));
            long minAge = System.currentTimeMillis() - 24L * 3600 * 1000;
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.getJSONObject(i);
                String name = o.optString("name");
                if (keep.contains(name) || !name.startsWith("e")) continue;
                String digits = name.substring(1).replaceAll("[^0-9].*$", "");
                long born;
                try { born = Long.parseLong(digits); } catch (Exception e) { continue; }
                if (born > minAge) continue;
                try {
                    JSONObject del = new JSONObject().put("message", "Удалён устаревший файл").put("sha", o.getString("sha")).put("branch", "main");
                    Sync.send("DELETE", api + "/" + name, tok, del.toString());
                } catch (Exception ignored) { }   // один неудачный файл не мешает остальным
            }
        } catch (Exception ignored) { }
    }
}
