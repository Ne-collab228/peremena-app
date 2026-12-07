package com.schedulewidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Ввод ключа GitHub вручную: вставка токена или ссылки peremena://key?t=… */
class KeyUi {
    static void showPasteDialog(Activity a, Runnable onSaved) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);

        TextView hint = Ui.text(a, "Вставьте ключ или ссылку peremena://key?t=… с другого телефона.", 13, Ui.MUTED, false);
        box.addView(hint, Ui.margins(a, Ui.lp(-1, -2), 0, 0, 0, 8));

        final EditText in = new EditText(a);
        in.setHint("Ключ GitHub");
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setTextColor(Ui.TEXT);
        in.setHintTextColor(Ui.HINT);
        box.addView(in, Ui.lp(-1, -2));

        TextView paste = Ui.pill(a, "Вставить из буфера", Ui.ACCENT, 0xFFFFFFFF);
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            CharSequence s = null;
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0)
                s = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
            if (s == null || s.toString().trim().isEmpty()) {
                Toast.makeText(a, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            in.setText(s.toString().trim());
            in.setSelection(in.length());
        });
        box.addView(paste, Ui.margins(a, Ui.lp(-2, -2), 0, 12, 0, 4));

        AlertDialog dlg = new AlertDialog.Builder(a, Ui.dialogTheme())
                .setTitle("Ключ GitHub")
                .setView(box)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null)
                .create();
        dlg.setOnShowListener(d -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = Sync.parseKey(in.getText().toString());
            if (t == null) {
                Toast.makeText(a, "Это не похоже на ключ", Toast.LENGTH_LONG).show();
                return;
            }
            Sync.setToken(a, t);
            try {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0
                        && cm.getPrimaryClip().getItemAt(0).coerceToText(a).toString().contains(t)) {
                    if (android.os.Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
                    else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""));
                }
            } catch (Exception ignored) { }
            Toast.makeText(a, "Ключ сохранён", Toast.LENGTH_LONG).show();
            dlg.dismiss();
            if (onSaved != null) onSaved.run();
        }));
        dlg.show();
    }
}
