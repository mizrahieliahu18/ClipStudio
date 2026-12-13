package com.clipstudio.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * The Word or folleto drawn as real pages inside the app, with the same rules the .docx is written with: paper size,
 * margins, columns, letter, sizes and spacing, logo, background sheet, footer with page number and the red parts.
 * Word places letters its own way, so a line may fall on another page now and then; the page count almost always
 * matches.
 */
final class DocPages {
    private DocPages() { }

    /** Tapping a red paragraph: its line number in the document text. */
    interface RedTap { void tapped(int line); }
    /** A paragraph tapped to edit it in place: its body line, its page (holder) and where and how it is drawn there. */
    interface ParaTap { void tapped(int line, android.widget.FrameLayout holder, RectF where, float textPx, Typeface face, int gravity, boolean justify, boolean rtl, float lineH, float tapX, float tapY); }
    /** Whether this page view shows that body line. */
    /** Opens that body line for typing on this page (as if tapped there); false when the page does not show it. */
    static boolean open(Object v, int line, float x, float y) { return v instanceof PageView && ((PageView) v).open(line, x, y); }
    static float hitY(View v) { return v instanceof PageView ? ((PageView) v).hitY() : -1; }
    static boolean pageShows(View v, int line) { return v instanceof PageView && ((PageView) v).shows(line); }
    /** Set by the screen that edits in place (the class Word); null = read only. */
    static ParaTap onPara;
    /** Search marks: every place {@code findQ} appears is marked yellow; the one being shown (body line, n-th in it) orange. */
    static String findQ; static int findLine = -1, findNth = -1;

    /**
     * Marks every place {@code q} appears in {@code t} (yellow), the {@code target}-th one counted by {@code seen}
     * orange. Returns where the orange one starts in {@code t}, or -1.
     */
    static int mark(android.text.Spannable t, String q, int[] seen, int target) {
        if (q == null || q.isEmpty()) return -1;
        String low = t.toString().toLowerCase(), k = q.toLowerCase();
        int hit = -1;
        for (int f = low.indexOf(k); f >= 0; f = low.indexOf(k, f + k.length())) {
            boolean now = seen[0] == target;
            t.setSpan(new android.text.style.BackgroundColorSpan(now ? 0xffffb74d : 0xfffff59d), f, f + k.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (now) hit = f;
            seen[0]++;
        }
        return hit;
    }

    /** One paragraph style, in twips (1/20 pt) and Word half-points. */
    private static final class Style {
        int size; boolean bold, italic; int color; int before, after; float line; Layout.Alignment align; boolean justify; boolean rule;
        Style(int size, boolean bold, boolean italic, int color, int before, int after, float line, Layout.Alignment align, boolean justify) {
            this.size = size; this.bold = bold; this.italic = italic; this.color = color; this.before = before; this.after = after;
            this.line = line; this.align = align; this.justify = justify;
        }
    }

    /** A paragraph placed on a page: which lines of its layout, where. */
    private static final class Placed { Para p; int from, to; float x, y; }
    private static final class Para { StaticLayout layout; Style style; int bodyLine = -1, hitLine = -1; boolean red, keepNext; float lineH; float textPx; Typeface face; boolean rtl; }
    private static final class Page { final List<Placed> items = new ArrayList<>(); }

    /** Builds the pages into {@code box} (one view per page) and returns how many there are. */
    static int render(Context c, LinearLayout box, int width, String title, String author, String date, String body,
                      EditorialDocx.Design design, boolean booklet, RedTap onRed) {
        box.removeAllViews();
        boolean designed = design != null;
        int pw = designed ? design.pageW() : booklet ? 8391 : 12240, ph = designed ? design.pageH() : booklet ? 11906 : 15840;
        int mL = designed ? Math.round(pw * design.marginLeft) : 1080, mR = designed ? Math.round(pw * design.marginRight) : 1080;
        int mT = designed ? Math.round(ph * design.marginTop) : 1080, mB = designed ? Math.round(ph * design.marginBottom) : 1080;
        int cols = designed ? design.columnCount() : 1, gap = 454;
        float s = width / (float) pw; // pixels per twip
        int ink = designed ? design.color : 0xff10253b;
        Typeface face = face(designed ? design.fontName() : "Georgia");

        Style titleS = designed ? new Style(44, true, false, ink, 120, 120, 1f, Layout.Alignment.ALIGN_CENTER, false)
                : new Style(46, true, false, 0xff10253b, 0, 260, 1.25f, Layout.Alignment.ALIGN_CENTER, false);
        Style subS = designed ? new Style(20, false, true, 0xff6b6b6b, 0, 40, 1.2f, Layout.Alignment.ALIGN_CENTER, false)
                : new Style(24, false, true, 0xff926d35, 0, 140, 1.25f, Layout.Alignment.ALIGN_CENTER, false);
        Style headS = designed ? new Style(26, true, false, ink, 300, 120, 1.2f, Layout.Alignment.ALIGN_NORMAL, false)
                : new Style(30, true, false, 0xff10253b, 320, 100, 1.25f, Layout.Alignment.ALIGN_NORMAL, false);
        Style bodyS = designed ? new Style(21, false, false, 0xff262626, 0, 120, 1.2f, Layout.Alignment.ALIGN_NORMAL, true)
                : new Style(23, false, false, 0xff262626, 0, 140, 1.25f, Layout.Alignment.ALIGN_NORMAL, false);
        if (designed) headS.rule = true;

        int textW = pw - mL - mR, colW = (textW - gap * (cols - 1)) / cols;
        // The block on top of the first page (logo, title, author, date, rule) goes across the full width.
        List<Para> head = new ArrayList<>(), flow = new ArrayList<>();
        head.add(para(title.trim().isEmpty() ? "Conferencia" : title.trim(), titleS, face, textW, s, false));
        if (!author.trim().isEmpty()) head.add(para(author.trim(), subS, face, textW, s, false));
        if (!date.trim().isEmpty()) head.add(para(date.trim(), subS, face, textW, s, false));
        String[] lines = body.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (l.isEmpty()) continue;
            String h = WordText.heading(l);
            Para p = h != null ? para(h, headS, face, colW, s, false) : para(l, bodyS, face, colW, s, true);
            p.bodyLine = i;
            p.keepNext = h != null;
            if (findQ != null && p.layout.getText() instanceof android.text.Spannable) {
                int at = mark((android.text.Spannable) p.layout.getText(), findQ, new int[]{0}, i == findLine ? findNth : -1);
                if (at >= 0) p.hitLine = p.layout.getLineForOffset(at);
            }
            flow.add(p);
        }

        // Logo (first page, before the title) and background sheet.
        Bitmap logo = null, back = null;
        float logoW = 0, logoH = 0;
        if (designed && design.logo != null) {
            logo = BitmapFactory.decodeByteArray(design.logo, 0, design.logo.length);
            if (logo != null) {
                float scale = Math.max(0.3f, Math.min(3f, design.logoScale));
                logoW = 1872f * scale; logoH = logoW * logo.getHeight() / logo.getWidth();
                float maxH = 1584f * scale;
                if (logoH > maxH) { logoH = maxH; logoW = logoH * logo.getWidth() / logo.getHeight(); }
                if (logoW > textW) { logoH = logoH * textW / logoW; logoW = textW; }
            }
        }
        if (designed && design.background != null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            back = BitmapFactory.decodeByteArray(design.background, 0, design.background.length, o);
        }

        // Flow everything into pages and columns.
        List<Page> pages = new ArrayList<>();
        Page page = new Page();
        pages.add(page);
        float y = mT;
        float logoTop = -1;
        if (logo != null) { logoTop = y; y += logoH + 160; }
        for (Para p : head) {
            y += p.style.before;
            Placed pl = new Placed(); pl.p = p; pl.from = 0; pl.to = p.layout.getLineCount(); pl.x = mL; pl.y = y;
            page.items.add(pl);
            y += p.lineH * pl.to + p.style.after;
        }
        float ruleY = -1;
        if (designed) { ruleY = y; y += 280; }
        float columnsTop = y, bottom = ph - mB;
        int col = 0;
        for (int i = 0; i < flow.size(); i++) {
            Para p = flow.get(i);
            int n = p.layout.getLineCount(), done = 0;
            boolean first = true;
            while (done < n) {
                float colTop = pages.size() == 1 ? columnsTop : mT;
                boolean atTop = y <= colTop + 1;
                float top = y + (first && !atTop ? p.style.before : 0);
                int raw = (int) Math.floor((bottom - top) / p.lineH), fit = raw;
                int left = n - done;
                // A heading keeps two lines of what follows; a paragraph does not leave one lonely line behind.
                if (p.keepNext && i + 1 < flow.size() && fit >= left) {
                    Para next = flow.get(i + 1);
                    if (top + p.lineH * left + p.style.after + next.style.before + next.lineH * Math.min(2, next.layout.getLineCount()) > bottom) fit = 0;
                }
                if (fit >= left) fit = left;
                else if (fit == 1 && left > 1) fit = 0;
                else if (fit > 0 && left - fit == 1 && fit > 1) fit--;
                // Already at the top of an empty column: place what fits, or it would never move on.
                if (fit <= 0 && atTop) fit = Math.max(1, Math.min(left, raw));
                if (fit <= 0) {
                    // Next column, or a new page.
                    if (++col < cols) y = colTop;
                    else { page = new Page(); pages.add(page); col = 0; y = mT; }
                    first = false;
                    continue;
                }
                Placed pl = new Placed(); pl.p = p; pl.from = done; pl.to = done + fit;
                pl.x = mL + col * (colW + gap); pl.y = top;
                page.items.add(pl);
                done += fit;
                y = top + p.lineH * fit;
                first = false;
            }
            y += p.style.after;
        }

        int total = pages.size();
        float pageHpx = ph * s;
        for (int i = 0; i < total; i++) {
            PageView v = new PageView(c, pages.get(i), i, total, s, pw, ph, back, i == 0 ? logo : null,
                    logoTop, logoW, logoH, designed ? mL + (textW - logoW) * Math.max(0f, Math.min(1f, design.logoX)) : 0,
                    i == 0 ? ruleY : -1, mL, textW, ink, designed ? design.footer : null, designed, mB, onRed);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, Math.round(pageHpx));
            lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            lp.bottomMargin = StudioUi.dp(c, 14);
            // Each page in a holder, so a paragraph can be edited right on top of where it is drawn.
            android.widget.FrameLayout holder = new android.widget.FrameLayout(c);
            holder.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
            holder.setTag(v);
            box.addView(holder, lp);
        }
        return total;
    }

    private static Typeface face(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return n.contains("calibri") || n.contains("arial") || n.contains("helvetica") || n.contains("sans") ? Typeface.SANS_SERIF : Typeface.SERIF;
    }

    private static Para para(String text, Style st, Typeface face, int widthTw, float s, boolean marks) {
        // Alignment / direction from the editor's paragraph mark.
        ParaFormat pf = ParaFormat.of(text);
        text = pf.text;
        if (pf.align != 0 || pf.rtl) {
            Layout.Alignment al = pf.align == 'c' ? Layout.Alignment.ALIGN_CENTER : pf.align == 'd' ? Layout.Alignment.ALIGN_OPPOSITE
                    : pf.align == 'i' ? Layout.Alignment.ALIGN_NORMAL : st.align;
            if (pf.rtl && pf.align != 'c' && pf.align != 'j') al = pf.align == 'd' ? Layout.Alignment.ALIGN_NORMAL : Layout.Alignment.ALIGN_OPPOSITE;
            Style c = new Style(st.size, st.bold, st.italic, st.color, st.before, st.after, st.line, al, pf.align == 'j' || (pf.align == 0 && st.justify));
            c.rule = st.rule; st = c;
        }
        boolean red = text.startsWith("!! ");
        if (red) text = text.substring(3);
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (WordText.Piece piece : WordText.pieces(marks ? text : WordText.marksOff(text))) {
            int a = b.length();
            b.append(piece.text);
            int style = (piece.bold && marks ? Typeface.BOLD : 0) | (piece.italic && marks ? Typeface.ITALIC : 0);
            if (style != 0) b.setSpan(new StyleSpan(style), a, b.length(), 0);
        }
        if (red) b.setSpan(new ForegroundColorSpan(0xffc00000), 0, b.length(), 0);
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create(face, (st.bold ? Typeface.BOLD : 0) | (st.italic ? Typeface.ITALIC : 0)));
        paint.setTextSize(st.size * 10f * s); // half-points → twips → px
        paint.setColor(st.color);
        StaticLayout.Builder lb = StaticLayout.Builder.obtain(b, 0, b.length(), paint, Math.max(1, Math.round(widthTw * s)))
                .setAlignment(st.align).setIncludePad(false);
        if (st.justify) lb.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        if (pf.rtl) lb.setTextDirection(android.text.TextDirectionHeuristics.RTL);
        Para p = new Para();
        p.textPx = paint.getTextSize(); p.face = paint.getTypeface(); p.rtl = pf.rtl;
        p.layout = lb.build();
        p.style = st;
        p.red = red;
        // Word's "auto" spacing: the letter's own line height times the factor (about 1.15 of its size).
        p.lineH = st.size * 10f * 1.15f * st.line;
        return p;
    }

    /** One printed page. */
    private static final class PageView extends View {
        private final Page page; private final int index, total; private final float s; private final int pw, ph;
        private final Bitmap back, logo; private final float logoTop, logoW, logoH, logoX, ruleY, mL, textW; private final int ink;
        private final String footer; private final boolean designed; private final int mB; private final RedTap onRed;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final List<Object[]> redAreas = new ArrayList<>();

        PageView(Context c, Page page, int index, int total, float s, int pw, int ph, Bitmap back, Bitmap logo, float logoTop,
                 float logoW, float logoH, float logoX, float ruleY, float mL, float textW, int ink, String footer, boolean designed,
                 int mB, RedTap onRed) {
            super(c);
            this.page = page; this.index = index; this.total = total; this.s = s; this.pw = pw; this.ph = ph; this.back = back;
            this.logo = logo; this.logoTop = logoTop; this.logoW = logoW; this.logoH = logoH; this.logoX = logoX; this.ruleY = ruleY;
            this.mL = mL; this.textW = textW; this.ink = ink; this.footer = footer; this.designed = designed; this.mB = mB; this.onRed = onRed;
            setElevation(StudioUi.dp(c, 2));
            setContentDescription("Página " + (index + 1) + " de " + total);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffffffff);
            c.drawRect(0, 0, w, h, paint);
            if (back != null) c.drawBitmap(back, null, new RectF(0, 0, w, h), paint);
            if (logo != null && logoTop >= 0) c.drawBitmap(logo, null, new RectF(logoX * s, logoTop * s, (logoX + logoW) * s, (logoTop + logoH) * s), paint);
            if (ruleY >= 0) {
                paint.setColor(ink);
                float left = mL + 2200, right = mL + textW - 2200;
                c.drawRect(left * s, ruleY * s, right * s, (ruleY + 30) * s, paint);
            }
            redAreas.clear();
            for (Placed pl : page.items) {
                StaticLayout l = pl.p.layout;
                for (int line = pl.from; line < pl.to; line++) {
                    float y = (pl.y + (line - pl.from) * pl.p.lineH) * s;
                    int top = l.getLineTop(line), bottom = l.getLineBottom(line);
                    // Each line at Word's spacing: shift it there and draw only that line.
                    float lineH = pl.p.lineH * s, inner = (lineH - (bottom - top)) / 2f;
                    c.save();
                    c.translate(pl.x * s, y + inner - top);
                    c.clipRect(0, top, l.getWidth(), bottom);
                    l.draw(c);
                    c.restore();
                }
                if (pl.p.style.rule && pl.from == 0) {
                    paint.setColor(ink);
                    float by = (pl.y + pl.p.lineH * (pl.to - pl.from)) * s + 2;
                    c.drawRect(pl.x * s, by, pl.x * s + l.getWidth(), by + Math.max(1, 10 * s), paint);
                }
                if (pl.p.red) redAreas.add(new Object[]{new RectF(pl.x * s, pl.y * s, pl.x * s + l.getWidth(), (pl.y + pl.p.lineH * (pl.to - pl.from)) * s), pl.p.bodyLine});
            }
            if (designed) {
                // Footer: your text and the page number, like the Word.
                paint.setColor(0xff8a8a8a);
                paint.setTextSize(160 * s);
                paint.setTextAlign(Paint.Align.CENTER);
                String f = (footer != null && !footer.trim().isEmpty() ? footer.trim() + "  ·  " : "") + (index + 1);
                c.drawText(f, w / 2f, h - Math.max(200, Math.min(450, mB - 250)) * s, paint);
                paint.setTextAlign(Paint.Align.LEFT);
            }
        }

        private float downX, downY;
        private final ParaTap para = onPara;
        /** The body lines this page shows (for search: which page has a line). */
        /** Where on this page (pixels from its top) the orange search mark is, or -1. */
        float hitY() {
            for (Placed pl : page.items) if (pl.p.hitLine >= pl.from && pl.p.hitLine < pl.to) return (pl.y + (pl.p.hitLine - pl.from) * pl.p.lineH) * s;
            return -1;
        }
        boolean open(int line, float x, float y) {
            if (para == null || !(getParent() instanceof android.widget.FrameLayout)) return false;
            for (Placed pl : page.items) {
                if (pl.p.bodyLine != line) continue;
                RectF r = new RectF(pl.x * s, pl.y * s, pl.x * s + pl.p.layout.getWidth(), (pl.y + pl.p.lineH * (pl.to - pl.from)) * s);
                if (!r.contains(x, y)) { x = r.left; y = r.top + 1; }
                tap(pl, r, x, y);
                return true;
            }
            return false;
        }
        private void tap(Placed pl, RectF r, float x, float y) {
            Layout.Alignment al = pl.p.style.align;
            int g = al == Layout.Alignment.ALIGN_CENTER ? android.view.Gravity.CENTER_HORIZONTAL : al == Layout.Alignment.ALIGN_OPPOSITE ? android.view.Gravity.END : android.view.Gravity.START;
            para.tapped(pl.p.bodyLine, (android.widget.FrameLayout) getParent(), r, pl.p.textPx, pl.p.face, g, pl.p.style.justify, pl.p.rtl, pl.p.lineH * s, x, y);
        }
        boolean shows(int line) { for (Placed pl : page.items) if (pl.p.bodyLine == line) return true; return false; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean paras = para != null;
            if ((onRed == null || redAreas.isEmpty()) && !paras) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > StudioUi.dp(getContext(), 12)) return false;
                if (onRed != null) for (Object[] a : redAreas) if (((RectF) a[0]).contains(e.getX(), e.getY())) { StudioUi.haptic(this, false); onRed.tapped((Integer) a[1]); return true; }
                if (paras) for (Placed pl : page.items) {
                    if (pl.p.bodyLine < 0) continue;
                    RectF r = new RectF(pl.x * s, pl.y * s, pl.x * s + pl.p.layout.getWidth(), (pl.y + pl.p.lineH * (pl.to - pl.from)) * s);
                    if (!r.contains(e.getX(), e.getY())) continue;
                    if (getParent() instanceof android.widget.FrameLayout) tap(pl, r, e.getX(), e.getY());
                    return true;
                }
            }
            return false;
        }
    }
}
