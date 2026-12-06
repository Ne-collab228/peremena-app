package com.schedulewidget;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.MessageDigest;

/** Режим разработчика: пароль хранится только как SHA-256, режим запоминается на телефоне. */
public final class DevMode {
    private static final String HASH = "4b3b5497bce8b695f9cd1efb500d37af2c66e9f5431d02f2ed532846ae135c50";
    private DevMode() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("dev", Context.MODE_PRIVATE); }

    public static boolean on(Context c) { return sp(c).getBoolean("on", false); }

    /** @return true, если пароль верный (режим включён). */
    public static boolean unlock(Context c, String pass) {
        if (pass == null || !HASH.equals(sha256(pass))) return false;
        sp(c).edit().putBoolean("on", true).apply();
        return true;
    }

    public static void lock(Context c) { sp(c).edit().putBoolean("on", false).apply(); }

    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { return ""; }
    }
}
