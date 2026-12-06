package com.schedulewidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/** Приём ключа GitHub по ссылке peremena://key?t=… Ничего не сохраняется без подтверждения. */
public class KeyImportActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);       // без Ui.init: тема прозрачная из манифеста
        int m = Ui.mode(this);
        boolean sys = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        Ui.dark = m == 2 || (m == 0 && sys);
        Uri u = getIntent() == null ? null : getIntent().getData();
        String t = null;
        if (u != null && "peremena".equals(u.getScheme()) && "key".equals(u.getHost())) t = u.getQueryParameter("t");
        if (t != null) t = t.trim();
        if (t == null || t.length() < 20 || t.length() > 300 || !t.matches("[-A-Za-z0-9_]+")) {
            Toast.makeText(this, "Неверная ссылка с ключом", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        final String token = t;
        if (!DevMode.on(this)) {
            Toast.makeText(this, "Сначала включите режим разработчика в настройках", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        final boolean had = Sync.isAuthor(this);
        new AlertDialog.Builder(this, Ui.dialogTheme())
                .setTitle("Сохранить ключ GitHub?")
                .setMessage(had ? "На этом телефоне уже есть ключ, он будет заменён. Этот телефон сможет публиковать расписание."
                        : "Этот телефон сможет публиковать расписание.")
                .setPositiveButton("Да", (d, w) -> {
                    Sync.setToken(this, token);
                    Toast.makeText(this, "Ключ сохранён", Toast.LENGTH_LONG).show();
                    finish();
                })
                .setNegativeButton("Нет", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }
}
