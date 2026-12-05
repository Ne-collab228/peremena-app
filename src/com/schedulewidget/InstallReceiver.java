package com.schedulewidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Результат установки обновления из PackageInstaller. */
public class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm == null) return;
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(confirm); } catch (Exception ignored) { }
            // из фона система может молча заблокировать окно — дублируем уведомлением
            try {
                android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                nm.createNotificationChannel(new android.app.NotificationChannel("upd", "Обновления", android.app.NotificationManager.IMPORTANCE_HIGH));
                android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 7, confirm,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
                nm.notify(77, new android.app.Notification.Builder(c, "upd").setSmallIcon(R.drawable.ic_launcher)
                        .setContentTitle("Обновление «Перемены» скачано").setContentText("Нажмите, чтобы установить")
                        .setContentIntent(pi).setAutoCancel(true).build());
            } catch (Exception ignored) { }
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            String m = in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(c, "Обновление не установлено" + (m == null ? "" : ": " + m), Toast.LENGTH_LONG).show();
        }
    }
}
