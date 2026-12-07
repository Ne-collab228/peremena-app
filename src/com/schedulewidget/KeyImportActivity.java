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
        boolean dk = Ui.isDark(this);
        Uri u = getIntent() == null ? null : getIntent().getData();
        String t = null;
        if (u != null && "peremena".equals(u.getScheme()) && "key".equals(u.getHost())) t = Sync.parseKey(u.toString());
        if (t == null) {
            Toast.makeText(this, "Неверная ссылка с ключом", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        final String token = t;
        final boolean had = Sync.isAuthor(this);
        if (had && !DevMode.on(this)) {   // чужая ссылка не должна тихо заменить рабочий ключ
            Toast.makeText(this, "Ключ уже есть. Чтобы заменить, включите режим разработчика", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        new AlertDialog.Builder(this, dk ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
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
