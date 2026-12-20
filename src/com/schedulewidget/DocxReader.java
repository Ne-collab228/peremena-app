package com.schedulewidget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.SubscriptSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Читалка Word (.docx) без сторонних библиотек: абзацы со стилями (жирный, курсив, подчёркнутый, заголовки),
 * списки, таблицы (в том числе с объединёнными по горизонтали ячейками и вложенные) и картинки.
 * Файл разбирается один раз (load), а views можно строить заново при смене размера шрифта (build).
 */
class DocxReader {
    private static final long MAX_XML = 15L * 1024 * 1024;     // распакованный document.xml (DOM в несколько раз больше)
    private static final long MAX_IMG = 8L * 1024 * 1024;      // одна картинка
    private static final long MAX_IMG_TOTAL = 40L * 1024 * 1024;
    private static final int MAX_PARAS = 4000;

    private Element body;
    private final Map<String, byte[]> images = new HashMap<>();      // rId → байты картинки
    private final Map<String, String> numToAbs = new HashMap<>();    // numId → abstractNumId
    private final Map<String, String> numFmt = new HashMap<>();      // "abs:ilvl" → numFmt

    // состояние одной сборки views
    private Context c;
    private float sp;
    private int color;
    private int lineColor;
    private int paras;
    private int depth;   // вложенность таблиц/контейнеров
    private Map<String, int[]> counters;

    static DocxReader load(File f) throws Exception {
        DocxReader r = new DocxReader();
        ZipFile z = new ZipFile(f);
        try {
            byte[] doc = entry(z, "word/document.xml", MAX_XML);
            if (doc == null) throw new Exception("не docx");
            Document d = parse(doc);
            NodeList bl = d.getElementsByTagName("w:body");
            if (bl.getLength() == 0) throw new Exception("пустой документ");
            r.body = (Element) bl.item(0);
            byte[] rels = entry(z, "word/_rels/document.xml.rels", 2 * 1024 * 1024);
            if (rels != null) {
                NodeList rl = parse(rels).getElementsByTagName("Relationship");
                long total = 0;
                Map<String, byte[]> byTarget = new HashMap<>();
                for (int i = 0; i < rl.getLength() && total < MAX_IMG_TOTAL; i++) {
                    Element e = (Element) rl.item(i);
                    String type = e.getAttribute("Type");
                    if (!type.endsWith("/image") || "External".equals(e.getAttribute("TargetMode"))) continue;
                    String t = e.getAttribute("Target");
                    t = t.startsWith("/") ? t.substring(1) : "word/" + t;
                    String key = norm(t);
                    byte[] img = byTarget.get(key);
                    if (img == null) {
                        try { img = entry(z, key, MAX_IMG); } catch (Exception big) { continue; }   // слишком большая картинка — пропускаем
                        if (img == null || total + img.length > MAX_IMG_TOTAL) continue;
                        total += img.length;
                        byTarget.put(key, img);
                    }
                    r.images.put(e.getAttribute("Id"), img);
                }
            }
            byte[] num = entry(z, "word/numbering.xml", 2 * 1024 * 1024);
            if (num != null) r.readNumbering(parse(num));
        } finally { z.close(); }
        return r;
    }

    private static String norm(String path) {   // "word/../media/x.png" → "media/x.png"
        List<String> out = new ArrayList<>();
        for (String p : path.split("/")) {
            if (p.equals("..")) { if (!out.isEmpty()) out.remove(out.size() - 1); }
            else if (!p.isEmpty() && !p.equals(".")) out.add(p);
        }
        StringBuilder b = new StringBuilder();
        for (String p : out) { if (b.length() > 0) b.append('/'); b.append(p); }
        return b.toString();
    }

    private static byte[] entry(ZipFile z, String name, long max) throws Exception {
        ZipEntry e = z.getEntry(name);
        if (e == null) {   // имя без учёта регистра на случай нестандартных генераторов
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) { ZipEntry x = en.nextElement(); if (x.getName().equalsIgnoreCase(name)) { e = x; break; } }
        }
        if (e == null) return null;
        try (InputStream in = z.getInputStream(e)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            long n = 0;
            for (int k; (k = in.read(buf)) > 0; ) {
                n += k;
                if (n > max) throw new Exception("too big");   // слишком большой (или «бомба»)
                bo.write(buf, 0, k);
            }
            return bo.toByteArray();
        }
    }

    private static Document parse(byte[] xml) throws Exception {
        javax.xml.parsers.DocumentBuilderFactory f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private void readNumbering(Document d) {
        NodeList abs = d.getElementsByTagName("w:abstractNum");
        for (int i = 0; i < abs.getLength(); i++) {
            Element a = (Element) abs.item(i);
            String id = a.getAttribute("w:abstractNumId");
            for (Element lvl : kids(a, "w:lvl")) {
                Element nf = first(lvl, "w:numFmt");
                if (nf != null) numFmt.put(id + ":" + lvl.getAttribute("w:ilvl"), nf.getAttribute("w:val"));
            }
        }
        NodeList nums = d.getElementsByTagName("w:num");
        for (int i = 0; i < nums.getLength(); i++) {
            Element n = (Element) nums.item(i);
            Element a = first(n, "w:abstractNumId");
            if (a != null) numToAbs.put(n.getAttribute("w:numId"), a.getAttribute("w:val"));
        }
    }

    // ---------- вспомогательное по DOM ----------
    private static List<Element> kids(Element p, String name) {
        List<Element> r = new ArrayList<>();
        for (Node n = p.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element && (name == null || name.equals(n.getNodeName()))) r.add((Element) n);
        return r;
    }

    private static Element first(Element p, String name) {
        for (Node n = p.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element && name.equals(n.getNodeName())) return (Element) n;
        return null;
    }

    private static String val(Element p, String name) {
        Element e = p == null ? null : first(p, name);
        return e == null ? "" : e.getAttribute("w:val");
    }

    private static boolean flag(Element rPr, String name) {
        Element e = rPr == null ? null : first(rPr, name);
        if (e == null) return false;
        String v = e.getAttribute("w:val");
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("none"));
    }

    // ---------- сборка views ----------
    /** Строит содержимое документа в out. maxW — доступная ширина в пикселях. Вызывать в главном потоке. */
    void build(Context ctx, LinearLayout out, float sizeSp, int textColor, int borderColor, int maxW) {
        c = ctx; sp = sizeSp; color = textColor; lineColor = borderColor; paras = 0; depth = 0; counters = new HashMap<>();
        try {
            body(body, out, maxW, false);
            if (paras >= MAX_PARAS) out.addView(Ui.text(c, "… документ слишком большой, показано начало", 13, Ui.MUTED, false));
        } finally { c = null; }
    }

    private void body(Element parent, LinearLayout out, int maxW, boolean inCell) {
        if (depth > 12) return;   // защита от бесконечно вложенных таблиц
        depth++;
        try {
            for (Element e : kids(parent, null)) {
                if (paras >= MAX_PARAS) return;
                String n = e.getNodeName();
                if (n.equals("w:p")) paragraph(e, out, maxW, inCell);
                else if (n.equals("w:tbl")) table(e, out, maxW);
                else if (n.equals("w:sdt")) { Element sc = first(e, "w:sdtContent"); if (sc != null) body(sc, out, maxW, inCell); }
            }
        } finally { depth--; }
    }

    private static class Run { String text = ""; boolean b, i, u, s; String va = ""; }

    private void paragraph(Element p, LinearLayout out, int maxW, boolean inCell) {
        paras++;
        Element pPr = first(p, "w:pPr");
        String style = val(pPr, "w:pStyle"), jc = val(pPr, "w:jc");
        float mult = 1f;
        boolean head = false;
        String sl = style.toLowerCase(java.util.Locale.ROOT);
        if (sl.startsWith("heading") || sl.startsWith("заголовок")) {
            head = true;
            char last = sl.charAt(sl.length() - 1);
            mult = last == '1' ? 1.5f : last == '2' ? 1.3f : last == '3' ? 1.15f : 1.08f;
        } else if (sl.equals("title") || sl.equals("название")) { head = true; mult = 1.6f; }
        else if (sl.equals("subtitle") || sl.equals("подзаголовок")) { head = true; mult = 1.2f; }
        if (inCell) mult *= 0.92f;

        SpannableStringBuilder sb = new SpannableStringBuilder();
        List<byte[]> pics = new ArrayList<>();
        Element numPr = pPr == null ? null : first(pPr, "w:numPr");
        int lvl = 0;
        if (numPr != null) {
            String numId = val(numPr, "w:numId");
            if (!numId.equals("0")) {
                String il = val(numPr, "w:ilvl");
                try { lvl = Math.max(0, Math.min(8, Integer.parseInt(il))); } catch (Exception ignored) { }
                sb.append(marker(numId, lvl));
            }
        }
        runs(p, sb, pics);
        boolean hasText = sb.length() > 0 && !(numPr != null && pics.isEmpty() && onlyMarker(p));
        if (!hasText && pics.isEmpty()) {
            if (!inCell) out.addView(new View(c), Ui.lp(-1, Ui.dp(c, 8)));   // пустая строка между абзацами
            return;
        }
        if (sb.length() > 0) {
            TextView tv = Ui.text(c, "", sp * mult, color, head);
            tv.setText(sb);
            tv.setLineSpacing(0, 1.2f);
            tv.setTextIsSelectable(paras <= 300);   // выделение на тысячах абзацев тормозит
            if (jc.equals("center")) tv.setGravity(Gravity.CENTER_HORIZONTAL);
            else if (jc.equals("right") || jc.equals("end")) tv.setGravity(Gravity.END);
            tv.setPadding(Ui.dp(c, 18) * lvl, 0, 0, 0);
            out.addView(tv, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, inCell ? 2 : (head ? 8 : 6)));
        }
        for (byte[] img : pics) {
            ImageView iv = image(img, maxW);
            if (iv != null) out.addView(iv, Ui.margins(c, Ui.lp(-2, -2), 0, 4, 0, 6));
        }
    }

    /** Абзац списка без текста (только маркер) не показываем. */
    private boolean onlyMarker(Element p) {
        StringBuilder t = new StringBuilder();
        for (Node n : descendants(p, "w:t")) t.append(n.getTextContent());
        return t.toString().trim().isEmpty();
    }

    private static List<Node> descendants(Element p, String name) {
        List<Node> r = new ArrayList<>();
        NodeList l = p.getElementsByTagName(name);
        for (int i = 0; i < l.getLength(); i++) r.add(l.item(i));
        return r;
    }

    private String marker(String numId, int lvl) {
        String abs = numToAbs.get(numId);
        String fmt = abs == null ? "bullet" : numFmt.get(abs + ":" + lvl);
        if (fmt == null) fmt = "bullet";
        if (fmt.equals("bullet")) return "•  ";
        if (fmt.equals("none")) return "";
        int[] cnt = counters.get(numId);
        if (cnt == null) { cnt = new int[9]; counters.put(numId, cnt); }
        cnt[lvl]++;
        for (int i = lvl + 1; i < 9; i++) cnt[i] = 0;
        int n = cnt[lvl];
        if (fmt.equals("lowerLetter") || fmt.equals("upperLetter")) {
            char ch = (char) ((fmt.equals("lowerLetter") ? 'a' : 'A') + (n - 1) % 26);
            return ch + ")  ";
        }
        if (fmt.equals("russianLower") || fmt.equals("russianUpper")) {
            String al = "абвгдежзиклмнопрстуфхцчшщэюя";
            char ch = al.charAt((n - 1) % al.length());
            return (fmt.equals("russianUpper") ? Character.toUpperCase(ch) : ch) + ")  ";
        }
        return n + ".  ";
    }

    private void runs(Element parent, SpannableStringBuilder sb, List<byte[]> pics) {
        for (Element e : kids(parent, null)) {
            String n = e.getNodeName();
            if (n.equals("w:r")) run(e, sb, pics);
            else if (n.equals("w:hyperlink") || n.equals("w:ins") || n.equals("w:smartTag") || n.equals("w:fldSimple")) runs(e, sb, pics);
            else if (n.equals("w:sdt")) { Element sc = first(e, "w:sdtContent"); if (sc != null) runs(sc, sb, pics); }
            else if (n.equals("w:r") == false && n.equals("mc:AlternateContent")) {
                Element ch = first(e, "mc:Choice");
                if (ch != null) runs(ch, sb, pics);
            }
        }
    }

    private void run(Element r, SpannableStringBuilder sb, List<byte[]> pics) {
        Element rPr = first(r, "w:rPr");
        Run st = new Run();
        st.b = flag(rPr, "w:b"); st.i = flag(rPr, "w:i"); st.s = flag(rPr, "w:strike");
        Element u = rPr == null ? null : first(rPr, "w:u");
        st.u = u != null && !u.getAttribute("w:val").equals("none");
        st.va = val(rPr, "w:vertAlign");
        StringBuilder t = new StringBuilder();
        for (Element e : kids(r, null)) {
            String n = e.getNodeName();
            if (n.equals("w:t")) t.append(e.getTextContent());
            else if (n.equals("w:tab")) t.append("    ");
            else if (n.equals("w:br") && !"page".equals(e.getAttribute("w:type"))) t.append('\n');
            else if (n.equals("w:cr")) t.append('\n');
            else if (n.equals("w:noBreakHyphen")) t.append('-');
            else if (n.equals("w:drawing") || n.equals("w:pict")) collectImages(e, pics);
            else if (n.equals("mc:AlternateContent")) { Element ch = first(e, "mc:Choice"); collectImages(ch != null ? ch : e, pics); }
        }
        if (t.length() == 0) return;
        int a = sb.length();
        sb.append(t);
        int z = sb.length();
        if (st.b && st.i) sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD_ITALIC), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        else if (st.b) sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        else if (st.i) sb.setSpan(new StyleSpan(android.graphics.Typeface.ITALIC), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (st.u) sb.setSpan(new UnderlineSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (st.s) sb.setSpan(new StrikethroughSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (st.va.equals("superscript")) { sb.setSpan(new SuperscriptSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(new RelativeSizeSpan(0.75f), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
        else if (st.va.equals("subscript")) { sb.setSpan(new SubscriptSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(new RelativeSizeSpan(0.75f), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
    }

    private void collectImages(Element holder, List<byte[]> pics) {
        List<String> ids = new ArrayList<>();
        NodeList bl = holder.getElementsByTagName("a:blip");
        for (int i = 0; i < bl.getLength(); i++) ids.add(((Element) bl.item(i)).getAttribute("r:embed"));
        NodeList vl = holder.getElementsByTagName("v:imagedata");
        for (int i = 0; i < vl.getLength(); i++) ids.add(((Element) vl.item(i)).getAttribute("r:id"));
        for (String id : ids) {
            byte[] b = images.get(id);
            if (b != null && !containsSame(pics, b)) pics.add(b);   // mc:AlternateContent дублирует картинку в Choice и Fallback
        }
    }

    private static boolean containsSame(List<byte[]> l, byte[] b) {
        for (byte[] x : l) if (x == b) return true;
        return false;
    }

    private ImageView image(byte[] data, int maxW) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int ss = 1;
            while (Math.max(o.outWidth, o.outHeight) / (ss * 2) >= 2048 || (o.outWidth / (ss * 2) >= Math.max(maxW, 200) && o.outHeight / (ss * 2) >= 200)) ss *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = ss;
            Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, d);
            if (bm == null) return null;
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(bm);
            iv.setAdjustViewBounds(true);
            iv.setMaxWidth(Math.max(maxW, Ui.dp(c, 60)));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            return iv;
        } catch (Throwable t) { return null; }
    }

    // ---------- таблицы ----------
    private static class Cell { Element el; int span = 1; boolean merged; }

    private void table(Element tbl, LinearLayout out, int maxW) {
        List<List<Cell>> rows = new ArrayList<>();
        int cols = 1;
        for (Element tr : kids(tbl, "w:tr")) {
            List<Cell> row = new ArrayList<>();
            int sum = 0;
            for (Element tc : kids(tr, "w:tc")) {
                Cell cl = new Cell();
                cl.el = tc;
                Element pr = first(tc, "w:tcPr");
                String gs = val(pr, "w:gridSpan");
                try { if (!gs.isEmpty()) cl.span = Math.max(1, Math.min(30, Integer.parseInt(gs))); } catch (Exception ignored) { }
                Element vm = pr == null ? null : first(pr, "w:vMerge");
                cl.merged = vm != null && !"restart".equals(vm.getAttribute("w:val"));   // продолжение вертикально объединённой ячейки
                row.add(cl);
                sum += cl.span;
            }
            if (!row.isEmpty()) rows.add(row);
            cols = Math.max(cols, sum);
        }
        if (rows.isEmpty()) return;
        final boolean wide = cols >= 5;   // много столбцов: фиксированная ширина и горизонтальная прокрутка
        int colPx = Ui.dp(c, 110);
        int tableW = wide ? colPx * cols : maxW;
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Cell> row = rows.get(ri);
            LinearLayout line = new LinearLayout(c);
            line.setOrientation(LinearLayout.HORIZONTAL);
            int sum = 0;
            for (int ci = 0; ci < row.size(); ci++) {
                Cell cl = row.get(ci);
                sum += cl.span;
                LinearLayout box = new LinearLayout(c);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(Ui.dp(c, 6), Ui.dp(c, 5), Ui.dp(c, 6), Ui.dp(c, 3));
                GradientDrawable g = new GradientDrawable();
                g.setColor(0x00000000);
                g.setStroke(Math.max(1, Ui.dp(c, 1)), lineColor);
                box.setBackground(g);
                int cellW = (tableW * cl.span) / cols;
                if (!cl.merged) body(cl.el, box, Math.max(cellW - Ui.dp(c, 14), Ui.dp(c, 40)), true);
                LinearLayout.LayoutParams lp = wide ? new LinearLayout.LayoutParams(colPx * cl.span, -1) : new LinearLayout.LayoutParams(0, -1, cl.span);
                if (ci > 0) lp.leftMargin = -1;
                line.addView(box, lp);
            }
            if (sum < cols) {   // короткая строка: добиваем пустым местом
                View pad = new View(c);
                line.addView(pad, wide ? new LinearLayout.LayoutParams(colPx * (cols - sum), 1) : new LinearLayout.LayoutParams(0, 1, cols - sum));
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(wide ? colPx * cols : -1, -2);
            if (ri > 0) rl.topMargin = -1;
            grid.addView(line, rl);
        }
        View outer = grid;
        if (wide) {
            HorizontalScrollView hs = new HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(true);
            hs.addView(grid, new HorizontalScrollView.LayoutParams(colPx * cols, -2));
            outer = hs;
        }
        out.addView(outer, Ui.margins(c, Ui.lp(-1, -2), 0, 4, 0, 10));
    }
}
