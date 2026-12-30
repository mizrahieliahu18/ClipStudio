package com.clipstudio.local;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * A class saved as PDF (Google Docs, Word, LibreOffice), read back as the paragraphs it had. A PDF only knows where each
 * letter goes: the paragraphs, the headings and the page numbers are worked out from there. On the phone, without a library.
 */
final class PdfWords {
    private final byte[] file; private final String raw; private final Map<Integer, Object> objects = new HashMap<>(); private final Map<Integer, Integer> at = new HashMap<>();
    private final Map<Object, Font> fonts = new java.util.IdentityHashMap<>(); private int unread, letters;
    private PdfWords(byte[] b) { file = b; raw = new String(b, StandardCharsets.ISO_8859_1); }

    static boolean is(byte[] b) { return new String(b, 0, Math.min(1024, b.length), StandardCharsets.ISO_8859_1).contains("%PDF-"); }
    static HisWord.Doc read(byte[] b) throws Exception {
        PdfWords p = new PdfWords(b); List<List<Line>> pages;
        try { pages = p.pages(); } catch (IOException e) { throw e; } catch (RuntimeException | StackOverflowError e) { throw new IOException("ese PDF está guardado de una forma que no entiendo. Guárdalo en Word y sube ese."); }
        if (p.letters < 40) throw new IOException("ese PDF no trae letras, solo imágenes. Sube el Word.");
        if (p.unread * 20 > p.letters) throw new IOException("ese PDF no deja leer bien sus letras. Guárdalo en Word y sube ese.");
        return build(pages);
    }

    // ---------- The file ----------
    private static final class Name { final String s; Name(String s) { this.s = s; } }
    private static final class Ref { final int n; Ref(int n) { this.n = n; } }
    private static final class Op { final String s; Op(String s) { this.s = s; } }
    private static final class Stream { final Map<String, Object> d; final int from; Stream(Map<String, Object> d, int from) { this.d = d; this.from = from; } }

    /** Reads one thing after another: numbers, names, strings (byte[]), lists, dictionaries and operators. */
    private static final class Reader {
        final byte[] b; int i; Reader(byte[] b, int i) { this.b = b; this.i = i; }
        static boolean gap(int c) { return c == 32 || c == 10 || c == 13 || c == 9 || c == 12 || c == 0; }
        static boolean mark(int c) { return "()<>[]{}/%".indexOf(c) >= 0; }
        void skip() { while (i < b.length) { if (gap(b[i])) i++; else if (b[i] == '%') while (i < b.length && b[i] != 10 && b[i] != 13) i++; else break; } }
        Object next() {
            skip(); if (i >= b.length) return null; int c = b[i];
            if (c == '/') { i++; StringBuilder s = new StringBuilder(); while (i < b.length && !gap(b[i]) && !mark(b[i])) { if (b[i] == '#' && i + 2 < b.length && Character.digit(b[i + 1], 16) >= 0 && Character.digit(b[i + 2], 16) >= 0) { s.append((char) (Character.digit(b[i + 1], 16) * 16 + Character.digit(b[i + 2], 16))); i += 3; } else s.append((char) (b[i++] & 255)); } return new Name(s.toString()); }
            if (c == '(') return string();
            if (c == '<') {
                if (i + 1 < b.length && b[i + 1] == '<') { i += 2; Map<String, Object> m = new HashMap<>(); while (true) { Object k = next(); if (k == null || k instanceof Op && ((Op) k).s.equals(">>")) return m; Object v = value(); if (v instanceof Op && ((Op) v).s.equals(">>")) return m; if (k instanceof Name) m.put(((Name) k).s, v); } }
                i++; ByteArrayOutputStream o = new ByteArrayOutputStream(); int half = -1; while (i < b.length && b[i] != '>') { int d = Character.digit(b[i++], 16); if (d < 0) continue; if (half < 0) half = d; else { o.write(half * 16 + d); half = -1; } } i++; if (half >= 0) o.write(half * 16); return o.toByteArray();
            }
            if (c == '>') { i += i + 1 < b.length && b[i + 1] == '>' ? 2 : 1; return new Op(">>"); }
            if (c == '[') { i++; List<Object> l = new ArrayList<>(); while (true) { Object v = value(); if (v == null || v instanceof Op && ((Op) v).s.equals("]")) return l; l.add(v); } }
            if (c == ']' || c == '{' || c == '}' || c == ')') { i++; return new Op(String.valueOf((char) c)); }
            int s = i; while (i < b.length && !gap(b[i]) && !mark(b[i])) i++; String w = new String(b, s, i - s, StandardCharsets.ISO_8859_1);
            char f = w.charAt(0); if (f >= '0' && f <= '9' || f == '-' || f == '+' || f == '.') try { return Double.valueOf(w); } catch (NumberFormatException e) { return 0d; }
            return new Op(w);
        }
        /** "12 0 R" is one thing. */
        Object value() {
            Object v = next(); if (!(v instanceof Double) || (Double) v < 0 || (Double) v % 1 != 0) return v; int back = i; skip(); if (i >= b.length || b[i] < '0' || b[i] > '9') { i = back; return v; }
            Object g = next(); if (g instanceof Double) { skip(); if (i < b.length && b[i] == 'R' && (i + 1 == b.length || gap(b[i + 1]) || mark(b[i + 1]))) { i++; return new Ref(((Double) v).intValue()); } } i = back; return v;
        }
        private byte[] string() {
            i++; int deep = 1; ByteArrayOutputStream o = new ByteArrayOutputStream();
            while (i < b.length) {
                int c = b[i++] & 255; if (c == '(') deep++; if (c == ')' && --deep == 0) break; if (c != '\\') { o.write(c); continue; } if (i >= b.length) break; c = b[i++] & 255;
                if (c >= '0' && c <= '7') { int v = c - '0'; for (int k = 0; k < 2 && i < b.length && b[i] >= '0' && b[i] <= '7'; k++) v = v * 8 + b[i++] - '0'; o.write(v); }
                else if (c == 13) { if (i < b.length && b[i] == 10) i++; } else if (c != 10) o.write(c == 'n' ? 10 : c == 'r' ? 13 : c == 't' ? 9 : c == 'b' ? 8 : c == 'f' ? 12 : c);
            }
            return o.toByteArray();
        }
    }
    private Object get(Object o) {
        for (int k = 0; o instanceof Ref && k < 20; k++) {
            int n = ((Ref) o).n; if (!objects.containsKey(n)) { Integer a = at.get(n); if (a == null) return null; objects.put(n, null); objects.put(n, object(a)); } o = objects.get(n);
        }
        return o;
    }
    private Object object(int from) {
        Reader r = new Reader(file, from); Object v = r.value(); if (!(v instanceof Map)) return v; r.skip(); if (!raw.startsWith("stream", r.i)) return v;
        int s = r.i + 6; if (s < file.length && file[s] == 13) s++; if (s < file.length && file[s] == 10) s++; return new Stream(map(v), s);
    }
    @SuppressWarnings("unchecked") private Map<String, Object> map(Object o) { o = get(o); if (o instanceof Stream) return ((Stream) o).d; return o instanceof Map ? (Map<String, Object>) o : Collections.emptyMap(); }
    @SuppressWarnings("unchecked") private List<Object> list(Object o) { o = get(o); return o instanceof List ? (List<Object>) o : Collections.emptyList(); }
    private double number(Object o, double none) { o = get(o); return o instanceof Double ? (Double) o : none; }
    private String name(Object o) { o = get(o); return o instanceof Name ? ((Name) o).s : ""; }

    private byte[] bytes(Stream s) throws IOException {
        int n = (int) number(s.d.get("Length"), -1), end = s.from + n; if (n < 0 || end > file.length || raw.indexOf("endstream", end) < 0 || raw.indexOf("endstream", end) > end + 4) { end = raw.indexOf("endstream", s.from); if (end < 0) end = file.length; }
        byte[] b = java.util.Arrays.copyOfRange(file, s.from, end); List<Object> filters = get(s.d.get("Filter")) instanceof List ? list(s.d.get("Filter")) : s.d.containsKey("Filter") ? Collections.singletonList(s.d.get("Filter")) : Collections.emptyList();
        for (Object f : filters) switch (name(f)) {
            case "FlateDecode": case "Fl": b = inflate(b); break;
            case "ASCII85Decode": case "A85": b = ascii85(b); break;
            default: throw new IOException("ese PDF está guardado de una forma que no entiendo. Guárdalo en Word y sube ese.");
        }
        Object how = get(s.d.get("DecodeParms")); if (how instanceof List && !((List<?>) how).isEmpty()) how = get(((List<?>) how).get(((List<?>) how).size() - 1));
        Map<String, Object> h = map(how); if (number(h.get("Predictor"), 1) < 10) return b;
        int w = (int) Math.ceil(number(h.get("Columns"), 1) * number(h.get("Colors"), 1) * number(h.get("BitsPerComponent"), 8) / 8), bpp = Math.max(1, (int) (number(h.get("Colors"), 1) * number(h.get("BitsPerComponent"), 8) / 8)), rows = b.length / (w + 1); byte[] o = new byte[rows * w];
        for (int y = 0; y < rows; y++) for (int x = 0; x < w; x++) {
            int left = x >= bpp ? o[y * w + x - bpp] & 255 : 0, up = y > 0 ? o[(y - 1) * w + x] & 255 : 0, corner = x >= bpp && y > 0 ? o[(y - 1) * w + x - bpp] & 255 : 0, add = 0;
            switch (b[y * (w + 1)]) { case 1: add = left; break; case 2: add = up; break; case 3: add = (left + up) / 2; break; case 4: int p = left + up - corner, a = Math.abs(p - left), c = Math.abs(p - up), d = Math.abs(p - corner); add = a <= c && a <= d ? left : c <= d ? up : corner; break; default: }
            o[y * w + x] = (byte) (b[y * (w + 1) + 1 + x] + add);
        }
        return o;
    }
    private static byte[] inflate(byte[] b) {
        Inflater z = new Inflater(); z.setInput(b); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[16384];
        try { for (int n; !z.finished() && ((n = z.inflate(buf)) > 0 || !z.needsInput() && !z.needsDictionary()); ) o.write(buf, 0, n); } catch (java.util.zip.DataFormatException e) { /* what was read until there */ } finally { z.end(); }
        return o.toByteArray();
    }
    private static byte[] ascii85(byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); long v = 0; int n = 0;
        for (byte x : b) { if (x == '~') break; if (x == 'z' && n == 0) { o.write(0); o.write(0); o.write(0); o.write(0); continue; } if (x < '!' || x > 'u') continue; v = v * 85 + x - 33; if (++n == 5) { for (int k = 24; k >= 0; k -= 8) o.write((int) (v >> k)); v = 0; n = 0; } }
        if (n > 1) { for (int k = n; k < 5; k++) v = v * 85 + 84; for (int k = 0; k < n - 1; k++) o.write((int) (v >> 24 - 8 * k)); }
        return o.toByteArray();
    }

    private List<List<Line>> pages() throws IOException {
        // The table that says where each piece is may be broken or cut; looking for the pieces themselves always works. The last one of each number is the good one.
        Matcher m = Pattern.compile("(?<![0-9])(\\d{1,9})[ \\r\\n\\t]+\\d{1,5}[ \\r\\n\\t]+obj(?![a-z])").matcher(raw); while (m.find()) at.put(Integer.parseInt(m.group(1)), m.end());
        if (Pattern.compile("/Encrypt[ \\r\\n]*(\\d+ \\d+ R|<<)").matcher(raw).find()) throw new IOException("ese PDF tiene contraseña o permisos. Guárdalo sin protección, o sube el Word.");
        Object root = null; Matcher t = Pattern.compile("/Root[ \\r\\n]*(\\d+)[ \\r\\n]+\\d+[ \\r\\n]+R").matcher(raw); while (t.find()) root = new Ref(Integer.parseInt(t.group(1)));
        for (int n : new ArrayList<>(at.keySet())) {
            Object o = get(new Ref(n)); if (!(o instanceof Stream) || !name(((Stream) o).d.get("Type")).equals("ObjStm")) continue;
            Stream s = (Stream) o; byte[] b = bytes(s); Reader r = new Reader(b, 0); int count = (int) number(s.d.get("N"), 0), first = (int) number(s.d.get("First"), 0); int[][] where = new int[count][2];
            for (int k = 0; k < count; k++) { where[k][0] = ((Double) r.next()).intValue(); where[k][1] = ((Double) r.next()).intValue(); }
            for (int[] w : where) if (!at.containsKey(w[0])) objects.put(w[0], new Reader(b, first + w[1]).value());
        }
        Object top = map(root).get("Pages");
        if (get(top) == null) for (Object o : new ArrayList<>(objects.values())) if (o instanceof Map && name(map(o).get("Type")).equals("Catalog")) top = map(o).get("Pages");
        List<List<Line>> out = new ArrayList<>(); walk(top, null, out, new HashSet<>()); return out;
    }
    private void walk(Object node, Object resources, List<List<Line>> out, Set<Integer> seen) throws IOException {
        if (node instanceof Ref && !seen.add(((Ref) node).n) || out.size() > 600) return; Map<String, Object> d = map(node); if (d.isEmpty()) return; Object res = d.containsKey("Resources") ? d.get("Resources") : resources;
        if (d.containsKey("Kids")) { for (Object k : list(d.get("Kids"))) walk(k, res, out, seen); return; }
        ByteArrayOutputStream all = new ByteArrayOutputStream(); Object c = get(d.get("Contents"));
        for (Object s : c instanceof List ? list(c) : Collections.singletonList(c)) if (get(s) instanceof Stream) { byte[] b = bytes((Stream) get(s)); all.write(b, 0, b.length); all.write(10); }
        List<Piece> pieces = new ArrayList<>(); draw(all.toByteArray(), map(res), new double[]{1, 0, 0, 1, 0, 0}, pieces, 0); out.add(lines(pieces));
    }

    // ---------- The letters ----------
    private static final class Font { boolean two, bold, italic; final Map<Integer, String> text = new HashMap<>(); final Map<Integer, Double> width = new HashMap<>(); double other = 500; }
    private static final class Piece { double x, y, end, size; boolean b, i; String s; }
    private static final class Line { double x, y, end, size; boolean bold; final List<Piece> p = new ArrayList<>(); String s = ""; }

    private Font font(Object o) throws IOException {
        Map<String, Object> d = map(o); Font f = fonts.get(d); if (f != null) return f; f = new Font(); fonts.put(d, f);
        String base = name(d.get("BaseFont")), kind = base.toLowerCase(java.util.Locale.ROOT); f.two = name(d.get("Subtype")).equals("Type0"); Map<String, Object> in = f.two && !list(d.get("DescendantFonts")).isEmpty() ? map(list(d.get("DescendantFonts")).get(0)) : d, about = map(in.get("FontDescriptor"));
        f.bold = kind.contains("bold") || kind.contains("black") || kind.contains("heavy") || number(about.get("FontWeight"), 400) >= 600; f.italic = kind.contains("italic") || kind.contains("oblique") || Math.abs(number(about.get("ItalicAngle"), 0)) > 1;
        if (f.two) {
            f.other = number(in.get("DW"), 1000); List<Object> w = list(in.get("W"));
            for (int k = 0; k + 1 < w.size(); ) { int a = (int) number(w.get(k), 0); Object v = get(w.get(k + 1)); if (v instanceof List) { int n = a; for (Object x : list(v)) f.width.put(n++, number(x, f.other)); k += 2; } else { if (k + 2 < w.size()) for (int n = a; n <= (int) number(v, 0) && n < a + 70000; n++) f.width.put(n, number(w.get(k + 2), f.other)); k += 3; } }
        } else {
            int n = (int) number(d.get("FirstChar"), 0); f.other = number(about.get("MissingWidth"), 500); for (Object x : list(d.get("Widths"))) f.width.put(n++, number(x, f.other));
            Object e = get(d.get("Encoding")); java.nio.charset.Charset set = java.nio.charset.Charset.forName(name(e instanceof Map ? map(e).get("BaseEncoding") : e).equals("MacRomanEncoding") && java.nio.charset.Charset.isSupported("x-MacRoman") ? "x-MacRoman" : "windows-1252");
            for (int k = 32; k < 256; k++) f.text.put(k, new String(new byte[]{(byte) k}, set));
            if (e instanceof Map) { int code = 0; for (Object x : list(map(e).get("Differences"))) { x = get(x); if (x instanceof Double) code = ((Double) x).intValue(); else if (x instanceof Name) { String g = glyph(((Name) x).s); if (g != null) f.text.put(code, g); else f.text.remove(code); code++; } } }
        }
        Object u = get(d.get("ToUnicode")); if (u instanceof Stream) unicode(bytes((Stream) u), f); return f;
    }
    private static final String[] GLYPHS = ("space  |exclam !|quotedbl \"|quotesingle '|parenleft (|parenright )|comma ,|hyphen -|period .|slash /|zero 0|one 1|two 2|three 3|four 4|five 5|six 6|seven 7|eight 8|nine 9|colon :|semicolon ;|question ?|bracketleft [|bracketright ]|"
            + "aacute á|eacute é|iacute í|oacute ó|uacute ú|Aacute Á|Eacute É|Iacute Í|Oacute Ó|Uacute Ú|ntilde ñ|Ntilde Ñ|udieresis ü|Udieresis Ü|questiondown ¿|exclamdown ¡|quotedblleft “|quotedblright ”|quoteleft ‘|quoteright ’|endash –|emdash —|ellipsis …|guillemotleft «|guillemotright »|bullet •|fi fi|fl fl|ordfeminine ª|ordmasculine º|percent %|degree °|asterisk *").split("\\|");
    private static String glyph(String n) {
        if (n.matches("[A-Za-z]")) return n; if (n.matches("uni[0-9A-Fa-f]{4}")) return String.valueOf((char) Integer.parseInt(n.substring(3), 16));
        for (String g : GLYPHS) { int k = g.indexOf(' '); if (g.substring(0, k).equals(n)) return g.substring(k + 1); } return null;
    }
    private static int code(byte[] b) { int v = 0; for (byte x : b) v = v << 8 | x & 255; return v; }
    /** The font's own list of which letter each number is. */
    private static void unicode(byte[] cmap, Font f) {
        Reader r = new Reader(cmap, 0); List<Object> held = new ArrayList<>();
        for (Object o; (o = r.next()) != null; ) {
            if (!(o instanceof Op)) { held.add(o); continue; } String s = ((Op) o).s;
            if (s.equals("endbfchar")) for (int k = 0; k + 1 < held.size(); k += 2) { if (held.get(k) instanceof byte[] && held.get(k + 1) instanceof byte[]) f.text.put(code((byte[]) held.get(k)), new String((byte[]) held.get(k + 1), StandardCharsets.UTF_16BE)); }
            else if (s.equals("endbfrange")) for (int k = 0; k + 2 < held.size(); k += 3) {
                if (!(held.get(k) instanceof byte[]) || !(held.get(k + 1) instanceof byte[])) continue; int a = code((byte[]) held.get(k)), z = Math.min(code((byte[]) held.get(k + 1)), a + 65535); Object to = held.get(k + 2);
                if (to instanceof List) { int n = a; for (Object x : (List<?>) to) if (x instanceof byte[]) f.text.put(n++, new String((byte[]) x, StandardCharsets.UTF_16BE)); }
                else if (to instanceof byte[]) { String first = new String((byte[]) to, StandardCharsets.UTF_16BE); if (!first.isEmpty()) for (int n = a; n <= z; n++) f.text.put(n, first.substring(0, first.length() - 1) + (char) (first.charAt(first.length() - 1) + n - a)); }
            }
            held.clear();
        }
    }
    private static double[] times(double[] a, double[] b) { return new double[]{a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3], a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5]}; }

    private void draw(byte[] page, Map<String, Object> res, double[] ctm, List<Piece> out, int deep) throws IOException {
        Reader r = new Reader(page, 0); List<Object> a = new ArrayList<>(); java.util.ArrayDeque<Object[]> kept = new java.util.ArrayDeque<>(); double[] tm = {1, 0, 0, 1, 0, 0}, line = tm; Font f = null; double[] st = {0, 0, 0, 1, 0, 0}; // size, Tc, Tw, scale, leading, rise
        for (Object o; (o = r.next()) != null; ) {
            if (!(o instanceof Op)) { a.add(o); continue; } String op = ((Op) o).s; int n = a.size(); double[] v = new double[n]; for (int k = 0; k < n; k++) v[k] = a.get(k) instanceof Double ? (Double) a.get(k) : 0;
            switch (op) {
                case "q": kept.push(new Object[]{ctm, f, st.clone()}); break;
                case "Q": if (!kept.isEmpty()) { Object[] k = kept.pop(); ctm = (double[]) k[0]; f = (Font) k[1]; st = (double[]) k[2]; } break;
                case "cm": if (n >= 6) ctm = times(v, ctm); break;
                case "BT": tm = line = new double[]{1, 0, 0, 1, 0, 0}; break;
                case "Tf": if (n >= 2 && a.get(0) instanceof Name) { f = font(map(res.get("Font")).get(((Name) a.get(0)).s)); st[0] = v[1]; } break;
                case "Tc": if (n > 0) st[1] = v[0]; break; case "Tw": if (n > 0) st[2] = v[0]; break; case "Tz": if (n > 0) st[3] = v[0] / 100; break; case "TL": if (n > 0) st[4] = v[0]; break; case "Ts": if (n > 0) st[5] = v[0]; break;
                case "TD": if (n >= 2) st[4] = -v[1]; // and moves like Td
                case "Td": if (n >= 2) tm = line = times(new double[]{1, 0, 0, 1, v[0], v[1]}, line); break;
                case "Tm": if (n >= 6) tm = line = v; break;
                case "T*": tm = line = times(new double[]{1, 0, 0, 1, 0, -st[4]}, line); break;
                case "\"": if (n >= 3) { st[2] = v[0]; st[1] = v[1]; }
                case "'": tm = line = times(new double[]{1, 0, 0, 1, 0, -st[4]}, line);
                case "Tj": if (n > 0 && a.get(n - 1) instanceof byte[]) tm = show((byte[]) a.get(n - 1), f, st, tm, ctm, out); break;
                case "TJ": if (n > 0 && a.get(0) instanceof List) for (Object x : (List<?>) a.get(0)) { if (x instanceof byte[]) tm = show((byte[]) x, f, st, tm, ctm, out); else if (x instanceof Double) tm = times(new double[]{1, 0, 0, 1, -(Double) x / 1000 * st[0] * st[3], 0}, tm); } break;
                case "Do": Object form = n > 0 && a.get(0) instanceof Name ? get(map(res.get("XObject")).get(((Name) a.get(0)).s)) : null;
                    if (form instanceof Stream && deep < 6 && name(((Stream) form).d.get("Subtype")).equals("Form")) { Map<String, Object> d = ((Stream) form).d; List<Object> mx = list(d.get("Matrix")); double[] c = ctm; if (mx.size() == 6) { double[] w = new double[6]; for (int k = 0; k < 6; k++) w[k] = number(mx.get(k), 0); c = times(w, ctm); } draw(bytes((Stream) form), d.containsKey("Resources") ? map(d.get("Resources")) : res, c, out, deep + 1); } break;
                case "BI": int e = r.i; while (e + 3 < page.length && !(Reader.gap(page[e]) && page[e + 1] == 'E' && page[e + 2] == 'I' && Reader.gap(page[e + 3]))) e++; r.i = Math.min(page.length, e + 3); break;
                default:
            }
            a.clear();
        }
    }
    private double[] show(byte[] b, Font f, double[] st, double[] tm, double[] ctm, List<Piece> out) {
        if (f == null) return tm; StringBuilder s = new StringBuilder(); double w = 0; int step = f.two ? 2 : 1;
        for (int k = 0; k + step <= b.length; k += step) {
            int c = f.two ? (b[k] & 255) << 8 | b[k + 1] & 255 : b[k] & 255; String t = f.text.get(c); letters++; if (t == null) { if (c > 32) unread++; } else s.append(t);
            Double at = f.width.get(c); w += ((at == null ? f.other : at) / 1000 * st[0] + st[1] + (!f.two && c == 32 ? st[2] : 0)) * st[3];
        }
        double[] here = times(new double[]{1, 0, 0, 1, 0, st[5]}, times(tm, ctm)), after = times(new double[]{1, 0, 0, 1, w, 0}, tm), there = times(after, ctm);
        String text = s.toString().replaceAll("[\\u200B\\u200C\\u200D\\uFEFF\\u0000-\\u001F]", "").replace('\u00a0', ' ').replace("\ufb01", "fi").replace("\ufb02", "fl");
        // A mark nobody sees still takes its place: without it the first letter of a paragraph came loose ("O cho horas").
        // Text on its side (a stamp, a watermark) is not part of the class.
        if (Math.abs(here[1]) < Math.abs(here[0])) { Piece p = new Piece(); p.x = here[4]; p.y = here[5]; p.end = there[4]; p.size = Math.abs(st[0] * here[3]); p.b = f.bold; p.i = f.italic; p.s = text; if (st[5] != 0) p.y = times(tm, ctm)[5]; out.add(p); }
        return after;
    }

    // ---------- Lines and paragraphs ----------
    private static List<Line> lines(List<Piece> pieces) {
        List<Piece> order = new ArrayList<>(pieces); order.sort((p, q) -> Double.compare(q.y, p.y));
        List<Line> out = new ArrayList<>(); Line l = null;
        for (Piece p : order) { if (l == null || l.y - p.y > Math.max(2, Math.min(p.size, l.size) * .45)) { out.add(l = new Line()); l.y = p.y; l.size = p.size; } l.p.add(p); l.size = Math.max(l.size, p.size); }
        for (Line x : out) {
            x.p.sort((p, q) -> Double.compare(p.x, q.x)); Piece last = null; StringBuilder s = new StringBuilder(); int bold = 0, all = 0;
            for (Piece p : x.p) { if (last != null && !p.s.isEmpty() && p.x - last.end > p.size * .18 && !last.s.endsWith(" ") && !p.s.startsWith(" ")) p.s = " " + p.s; s.append(p.s); int n = p.s.trim().length(); all += n; if (p.b) bold += n; last = p; }
            x.s = s.toString().trim(); x.bold = all > 0 && bold == all; for (Piece p : x.p) if (!p.s.trim().isEmpty()) { x.x = p.x; break; } for (Piece p : x.p) if (!p.s.trim().isEmpty()) x.end = Math.max(x.end, p.end);
        }
        out.removeIf(x -> x.s.isEmpty()); return out;
    }
    private static double usual(List<Double> l) { Map<Long, Integer> n = new HashMap<>(); long best = 0; int most = 0; for (double x : l) { long k = Math.round(x * 2); int c = n.merge(k, 1, Integer::sum); if (c > most) { most = c; best = k; } } return best / 2.0; }

    private static HisWord.Doc build(List<List<Line>> pages) {
        // Page numbers, and what is repeated at the top or the bottom of the pages, are not the class.
        Map<String, Integer> edges = new HashMap<>(); for (List<Line> p : pages) { Set<String> here = new HashSet<>(); for (int k = 0; k < p.size(); k++) if (k < 2 || k >= p.size() - 2) here.add(p.get(k).s.replaceAll("\\d+", "#")); for (String s : here) edges.merge(s, 1, Integer::sum); }
        List<Double> sizes = new ArrayList<>(), gaps = new ArrayList<>(), ends = new ArrayList<>();
        for (List<Line> p : pages) { for (boolean end : new boolean[]{true, false}) for (int k = 0; k < 2 && !p.isEmpty(); k++) { Line l = p.get(end ? p.size() - 1 : 0); String s = l.s.replaceAll("\\d+", "#"); if (s.matches("(?i)[-–— ]*(p[áa]g(ina|\\.)? *)?#( *(de|/) *#)?[-–— ]*") || pages.size() > 2 && edges.get(s) != null && edges.get(s) >= Math.max(3, pages.size() * .6)) p.remove(l); } Line was = null; for (Line l : p) { for (int k = 0; k < l.s.length(); k += 20) sizes.add(l.size); ends.add(l.end); if (was != null) gaps.add(was.y - l.y); was = l; } }
        Collections.sort(ends); double size = usual(sizes), gap = usual(gaps), right = ends.isEmpty() ? 0 : ends.get((int) (ends.size() * .97) >= ends.size() ? ends.size() - 1 : (int) (ends.size() * .97));
        HisWord.Doc d = new HisWord.Doc(); List<Object[]> runs = new ArrayList<>(); Line was = null; boolean head = false; double big = 0; boolean first = true; List<Line> flat = new ArrayList<>(); List<Boolean> turn = new ArrayList<>();
        for (List<Line> p : pages) for (int k = 0; k < p.size(); k++) { flat.add(p.get(k)); turn.add(k == 0); }
        for (int k = 0; k <= flat.size(); k++) {
            Line l = k < flat.size() ? flat.get(k) : null; boolean h = l != null && (l.bold || l.size > size * 1.15) && l.s.length() < 160;
            boolean cut = l == null || was != null && (h != head || h && Math.abs(l.size - was.size) > .6 || !turn.get(k) && was.y - l.y > gap * 1.28 || fits(was, l, right) || was.s.matches("(?s).*[.?!:…][\"”»')]*") && l.x - was.x > size * .9);
            if (cut && was != null) { boolean title = head && first && d.lines.isEmpty() && d.title.isEmpty(); HisWord.paragraph(d, runs, title ? "title" : head ? "heading 2" : "", ""); runs.clear(); first = false; }
            if (l == null) break; if (!runs.isEmpty()) { Object[] last = runs.get(runs.size() - 1); String s = (String) last[0]; if (s.endsWith("\u00ad")) last[0] = s.substring(0, s.length() - 1); else if (!s.endsWith(" ")) last[0] = s + " "; }
            for (Piece p : l.p) HisWord.run(runs, p.s, p.b && !h, p.i, false); was = l; head = h;
        }
        // Under the title goes who gave the class; the app has that apart.
        if (!d.title.isEmpty() && d.lines.size() > 3 && d.lines.get(0).length() < 60 && !d.lines.get(0).startsWith("#") && !d.lines.get(0).matches(".*[.?!:;…,][\"”»')*]*")) d.lines.remove(0);
        return d;
    }
    /** The next word had room in the line before, and still went down: there a paragraph ended. */
    private static boolean fits(Line was, Line l, double right) { String w = l.s.split(" ")[0]; double letter = (l.end - l.x) / Math.max(1, l.s.length()); return was.end + (w.length() + 1.5) * letter < right - was.size * .5; }
}
