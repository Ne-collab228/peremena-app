package com.schedulewidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Фоновых проверок больше нет (расписание и ДЗ проверяются при входе в приложение). Класс оставлен: на него ссылается манифест. */
public class SyncReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        Sync.cancelLegacyAlarm(c.getApplicationContext());   // добить будильник старой версии
    }

    static void notifyChanged(Context c, String text, String full) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel("sync", "Изменения расписания", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, 8, new Intent(c, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            nm.notify(88, new Notification.Builder(c, "sync").setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle("Расписание изменилось").setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(full))
                    .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Exception ignored) { }
    }
}
