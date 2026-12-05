package com.schedulewidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Каждые ~5 минут в фоне проверяет общее расписание; если автор его изменил — присылает уведомление. */
public class SyncReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        final Context app = c.getApplicationContext();
        Sync.scheduleNext(app);
        if (!Sync.enabled(app) || Sync.isAuthor(app)) return;
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                String r = Sync.pull(app);
                if (r.startsWith("Получено") && !MainActivity.visible) notifyChanged(app);
            } finally { pr.finish(); }
        }).start();
    }

    static void notifyChanged(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel("sync", "Изменения расписания", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, 8, new Intent(c, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            nm.notify(88, new Notification.Builder(c, "sync").setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle("Расписание изменилось").setContentText("Автор обновил расписание — оно уже применено")
                    .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Exception ignored) { }
    }
}
