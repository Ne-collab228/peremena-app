package com.schedulewidget;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Вход в «Госуслуги Моя школа» внутри приложения. Пароль приложение не видит: вы вводите его на настоящей
 * странице Госуслуг. После входа ДЗ запрашиваются прямо из этой страницы, а сессия остаётся в WebView
 * для последующих фоновых обновлений.
 */
public class HomeworkLoginActivity extends Activity {
    WebView web;
    TextView info;
    volatile boolean onGosuslugi;
    volatile boolean done;
    int attempts;

    @Override protected void onCreate(Bundle b) {
        Ui.init(this);
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        info = Ui.text(this, "Войдите через Госуслуги. Когда откроется дневник, приложение само заберёт ДЗ.", 12, 0xFFFFFFFF, false);
        info.setBackgroundColor(Ui.ACCENT);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(Ui.dp(this, 14), Ui.dp(this, 36), Ui.dp(this, 14), Ui.dp(this, 10));
        root.addView(info, new LinearLayout.LayoutParams(-1, -2));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        Homework.saveUserAgent(this, s.getUserAgentString());
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "HW");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                String host = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.ROOT);
                // JS-мост HW доступен только страницам Госуслуг; всё остальное — во внешний браузер
                if ("https".equals(sc) && (host.equals("gosuslugi.ru") || host.endsWith(".gosuslugi.ru"))) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }

            @Override public void onPageStarted(WebView v, String url, Bitmap f) { onGosuslugi = false; }

            @Override public void onPageFinished(WebView v, String url) {
                Uri u = Uri.parse(url);
                String host = u.getHost() == null ? "" : u.getHost();
                String path = u.getPath() == null ? "" : u.getPath();
                CookieManager.getInstance().flush();
                if (host.equals("www.gosuslugi.ru") && path.startsWith("/school") && !done && attempts < 6) {
                    onGosuslugi = true;
                    attempts++;
                    fetchInPage();
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        web.loadUrl(Homework.PAGE);
    }

    void fetchInPage() {
        StringBuilder iv = new StringBuilder("[");
        for (String x : Homework.intervals()) iv.append(iv.length() > 1 ? "," : "").append('"').append(x).append('"');
        iv.append("]");
        String js = "(async function(){try{"
                + "var r=await fetch('/api/myschool/v2/auth/student?role=student&_='+Math.random(),{credentials:'include'});"
                + "if(!r.ok){HW.fail('auth '+r.status);return;}"
                + "var s=await r.json();if(!s.length){HW.fail('no student');return;}var id=s[0].student_id;"
                + "var iv=" + iv + ";"
                + "var body=JSON.stringify(iv.map(function(i){return {interval_id:i,obj_type:'student_homeworks_materials',student_id:id};}));"
                + "var d=await fetch('/api/myschool/v1/datamart?_='+Math.random(),{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:body});"
                + "if(!d.ok){HW.fail('datamart '+d.status);return;}"
                + "HW.ok(id,await d.text());"
                + "}catch(e){HW.fail(''+e);}})();";
        web.evaluateJavascript(js, null);
    }

    class Bridge {
        @JavascriptInterface public void ok(String studentId, String json) {
            if (!onGosuslugi || done) return;
            final int n = Homework.ingest(HomeworkLoginActivity.this, studentId, json);
            if (n < 0) { setInfo("Не удалось разобрать ответ сервера"); return; }
            done = true;
            try { String ck = CookieManager.getInstance().getCookie(Homework.HOST); if (ck != null) Homework.sp(HomeworkLoginActivity.this).edit().putString("cookie", ck).apply(); } catch (Exception ignored) { }
            if (Sync.isAuthor(HomeworkLoginActivity.this)) Sync.publishHomework(HomeworkLoginActivity.this);   // поток моста — не главный
            ScheduleWidget.updateAll(getApplicationContext());
            runOnUiThread(() -> {
                setInfo("Готово! Заданий: " + n);
                finish();
            });
        }

        @JavascriptInterface public void fail(String why) {
            // 401/403 — ещё не вошли: ждём, пока пользователь пройдёт вход; остальное показываем
            if (why != null && why.startsWith("auth 40")) return;
            setInfo("Не получилось загрузить ДЗ (" + why + ")");
        }
    }

    void setInfo(final String s) { runOnUiThread(() -> info.setText(s)); }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        CookieManager.getInstance().flush();
        if (web != null) { ((ViewGroup) web.getParent()).removeView(web); web.destroy(); }
        super.onDestroy();
    }
}
