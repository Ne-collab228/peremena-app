package com.schedulewidget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.HashMap;

/** Точечный шрифт 5×7 в стиле Nothing: текст рисуется кружками. */
class DotText extends View {
    private static final HashMap<Character, String> G = new HashMap<>();
    private static void g(char ch, String rows) { G.put(ch, rows); }
    static {
        g('0', "01110100011001110101110011000101110"); g('1', "00100011000010000100001000010001110");
        g('2', "01110100010000100010001000100011111"); g('3', "11110000010000101110000010000111110".substring(0, 35));
        g('4', "00010001100101010010111110001000010"); g('5', "11111100001111000001000011000101110");
        g('6', "00110010001000011110100011000101110"); g('7', "11111000010001000100010000100001000");
        g('8', "01110100011000101110100011000101110"); g('9', "01110100011000101111000010001001100");
        g(':', "00000001100011000000001100011000000"); g('-', "00000000000000011111000000000000000");
        g('.', "00000000000000000000000000110001100");
        g('A', "01110100011000111111100011000110001"); g('B', "11110100011000111110100011000111110");
        g('C', "01110100011000010000100001000101110"); g('D', "11110100011000110001100011000111110");
        g('E', "11111100001000011110100001000011111"); g('F', "11111100001000011110100001000010000");
        g('G', "01110100011000010111100011000101111"); g('H', "10001100011000111111100011000110001");
        g('I', "01110001000010000100001000010001110"); g('J', "00111000100001000010000101001001100");
        g('K', "10001100101010011000101001001010001"); g('L', "10000100001000010000100001000011111");
        g('M', "10001110111010110101100011000110001"); g('N', "10001110011010110011100011000110001");
        g('O', "01110100011000110001100011000101110"); g('P', "11110100011000111110100001000010000");
        g('Q', "01110100011000110001101011001001101"); g('R', "11110100011000111110101001001010001");
        g('S', "01111100000100000110000010000111110"); g('T', "11111001000010000100001000010000100");
        g('U', "10001100011000110001100011000101110"); g('V', "10001100011000110001100010101000100");
        g('W', "10001100011000110001101011101110001"); g('X', "10001100010101000100010101000110001");
        g('Y', "10001100010101000100001000010000100"); g('Z', "11111000010001000100010001000011111");
        g('Д', "00110010101001010010100101111110001"); g('Ч', "10001100011000101111000010000100001");
        g('Л', "00111010011001010010100101001010001"); g('П', "11111100011000110001100011000110001");
        g('Е', "11111100001000011110100001000011111"); g('Р', "11110100011000111110100001000010000");
    }
    private static final char[] LAT = "AaBCcEeHKMOoPpTXxy".toCharArray();

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private String text = "";
    private int color = 0xFFFFFFFF;
    private float dot;   // шаг сетки, px
    private boolean accent;

    DotText(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        dot = 5 * density;
    }

    void setText(String s) {
        if (s == null) s = "";
        if (s.equals(text)) return;
        boolean len = s.length() != text.length();
        text = s;
        if (len) requestLayout();
        invalidate();
    }

    void setColor(int c) { color = c; invalidate(); }

    /** Шаг точечной сетки в dp. */
    void setDot(float dp) { dot = dp * density; requestLayout(); invalidate(); }

    /** true — текст красным акцентом Nothing (последние секунды). */
    void setAccentLast(boolean a) { if (accent != a) { accent = a; invalidate(); } }

    private String glyph(char ch) {
        ch = Character.toUpperCase(ch);
        switch (ch) { case 'А': ch = 'A'; break; case 'С': ch = 'C'; break; case 'М': ch = 'M'; break; case 'О': ch = 'O'; break; case 'Т': ch = 'T'; break; case 'Н': ch = 'H'; break; case 'К': ch = 'K'; break; case 'В': ch = 'B'; break; case 'Х': ch = 'X'; break; }
        return G.get(ch);
    }

    @Override protected void onMeasure(int w, int h) {
        int n = text.length();
        setMeasuredDimension((int) Math.ceil(Math.max(0, n * 6 - 1) * dot) + 1, (int) Math.ceil(7 * dot) + 1);
    }

    @Override protected void onDraw(Canvas cv) {
        p.setColor(accent ? 0xFFD71921 : color);
        float r = dot * 0.4f;
        for (int i = 0; i < text.length(); i++) {
            String gl = glyph(text.charAt(i));
            if (gl == null) continue;
            for (int k = 0; k < 35; k++)
                if (gl.charAt(k) == '1') cv.drawCircle((i * 6 + k % 5 + 0.5f) * dot, (k / 5 + 0.5f) * dot, r, p);
        }
    }

    /** Готовый Bitmap с точечным текстом (цифры и «:») для виджетов; шаг сетки dot — px. */
    static android.graphics.Bitmap render(String text, float dot, int color) {
        int n = Math.max(1, text.length());
        int w = (int) Math.ceil((n * 6 - 1) * dot) + 2, h = (int) Math.ceil(7 * dot) + 2;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float r = dot * 0.4f;
        for (int i = 0; i < text.length(); i++) {
            String gl = G.get(text.charAt(i));
            if (gl == null) continue;
            for (int q = 0; q < 35; q++)
                if (gl.charAt(q) == '1') cv.drawCircle(1 + (i * 6 + q % 5 + 0.5f) * dot, 1 + (q / 5 + 0.5f) * dot, r, p);
        }
        return b;
    }
}
