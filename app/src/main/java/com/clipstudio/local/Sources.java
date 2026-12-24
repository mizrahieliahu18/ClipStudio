package com.clipstudio.local;

import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Checks the sources quoted in the Word ([Bereshit 5, 7], [Shabat 88B]) against Sefaria, the open library of Jewish
 * texts (free, no key). A source whose book Sefaria knows but whose chapter, verse or page does not exist is wrong:
 * the paragraph is marked red. A book it does not know is left alone (it may be a book Sefaria lacks).
 */
final class Sources {
    private Sources() { }

    /** Spanish (and common) spellings of book names, to Sefaria's titles. */
    private static final Map<String, String> BOOKS = new HashMap<>();
    static {
        String[] pairs = {
            "bereshit", "Genesis", "bereshis", "Genesis", "genesis", "Genesis", "shemot", "Exodus", "exodo", "Exodus",
            "vayikra", "Leviticus", "levitico", "Leviticus", "bamidbar", "Numbers", "numeros", "Numbers",
            "debarim", "Deuteronomy", "devarim", "Deuteronomy", "deuteronomio", "Deuteronomy",
            "yehoshua", "Joshua", "josue", "Joshua", "shoftim", "Judges", "jueces", "Judges", "shemuel", "I Samuel", "shmuel", "I Samuel",
            "shemuel 1", "I Samuel", "shemuel 2", "II Samuel", "melajim", "I Kings", "melajim 1", "I Kings", "melajim 2", "II Kings",
            "yeshayahu", "Isaiah", "isaias", "Isaiah", "yirmeyahu", "Jeremiah", "jeremias", "Jeremiah", "yejezkel", "Ezekiel", "ezequiel", "Ezekiel",
            "hoshea", "Hosea", "yoel", "Joel", "amos", "Amos", "obadia", "Obadiah", "yona", "Jonah", "jonas", "Jonah", "mija", "Micah",
            "najum", "Nahum", "jabakuk", "Habakkuk", "tzefania", "Zephaniah", "jagai", "Haggai", "zejaria", "Zechariah", "malaji", "Malachi",
            "tehilim", "Psalms", "salmos", "Psalms", "mishle", "Proverbs", "proverbios", "Proverbs", "iyob", "Job", "job", "Job", "eyob", "Job", "iyov", "Job", "vaikra", "Leviticus", "yeshaya", "Isaiah", "yirmiyahu", "Jeremiah", "yirmeya", "Jeremiah", "yejeskel", "Ezekiel", "shmuel 1", "I Samuel", "shmuel 2", "II Samuel", "dibre hayamim 1", "I Chronicles", "dibre hayamim 2", "II Chronicles",
            "shir hashirim", "Song of Songs", "rut", "Ruth", "eja", "Lamentations", "kohelet", "Ecclesiastes", "eclesiastes", "Ecclesiastes",
            "pirkei abot", "Pirkei Avot", "pirkei avot", "Pirkei Avot", "eija", "Lamentations", "kohelet", "Ecclesiastes", "shir ashirim", "Song of Songs", "ester", "Esther", "daniel", "Daniel", "ezra", "Ezra", "nejemia", "Nehemiah", "dibre hayamim", "I Chronicles",
            "berajot", "Berakhot", "shabat", "Shabbat", "erubin", "Eruvin", "pesajim", "Pesachim", "shekalim", "Shekalim", "yoma", "Yoma",
            "suka", "Sukkah", "beitza", "Beitzah", "betza", "Beitzah", "rosh hashana", "Rosh Hashanah", "taanit", "Taanit", "meguila", "Megillah",
            "moed katan", "Moed Katan", "jaguiga", "Chagigah", "yebamot", "Yevamot", "ketubot", "Ketubot", "nedarim", "Nedarim", "nazir", "Nazir",
            "sota", "Sotah", "guitin", "Gittin", "kidushin", "Kiddushin", "baba kama", "Bava Kamma", "baba metzia", "Bava Metzia",
            "baba batra", "Bava Batra", "sanhedrin", "Sanhedrin", "makot", "Makkot", "shebuot", "Shevuot", "aboda zara", "Avodah Zarah", "avoda zara", "Avodah Zarah",
            "horayot", "Horayot", "zebajim", "Zevachim", "menajot", "Menachot", "julin", "Chullin", "bejorot", "Bekhorot", "arajin", "Arakhin",
            "temura", "Temurah", "keritot", "Keritot", "meila", "Meilah", "tamid", "Tamid", "nida", "Niddah",
            "pirke abot", "Pirkei Avot", "pirke avot", "Pirkei Avot", "abot", "Pirkei Avot", "avot", "Pirkei Avot",
        };
        for (int i = 0; i < pairs.length; i += 2) BOOKS.put(pairs[i], pairs[i + 1]);
    }

    /** "[Shabat 88B]" or "[Bereshit 5, 7]": book, then numbers (and a/b for Talmud pages). */
    static final Pattern REF = Pattern.compile("\\[([\\p{L}' ]{3,40}?(?: [12](?=\\s+\\d))?)\\s+(\\d{1,3}\\s*[abAB]?)(?:\\s*[,:]\\s*(\\d{1,3}))?(?:\\s*[-–]\\s*\\d{1,3})?\\]");

    /** Sefaria's form of a quoted source, or null when the book is not one of the known ones. */
    static String sefaria(String book, String first, String second) {
        String b = FuzzyTerms.strip(book.toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9 ]", "").trim().replaceAll("\\s+", " ");
        String title = BOOKS.get(b);
        if (title == null) return null;
        String f = first.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return title + " " + f + (second == null ? "" : ":" + second);
    }

    /** True: exists. False: Sefaria knows the book and says this place does not exist. Null: could not tell. */
    static Boolean exists(String ref) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://www.sefaria.org/api/name/"
                    + URLEncoder.encode(ref, "UTF-8").replace("+", "%20") + "?limit=1").openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(10000);
            if (h.getResponseCode() != 200) return null;
            java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = h.getInputStream()) { byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) body.write(buf, 0, n); }
            JSONObject o = new JSONObject(body.toString("UTF-8"));
            return o.optBoolean("is_ref");
        } catch (Exception e) { return null; }
    }

    /** What a paragraph quotes of the Tanaj, with its place before or after: {quote, the place as written, Sefaria's form}. */
    static java.util.List<String[]> quotes(String doc) {
        java.util.List<String[]> out = new java.util.ArrayList<>(); String t = doc.replace('“', '"').replace('”', '"');
        Matcher m = REF.matcher(t); int last = 0;
        while (m.find()) {
            // A Pasuk has chapter and verse ([Bereshit 5, 7]); a page of Guemará is too long to compare a sentence with.
            String ref = m.group(3) == null || m.group(2).matches(".*[abAB]") ? null : sefaria(m.group(1), m.group(2), m.group(3));
            Matcher before = BEFORE.matcher(t.substring(Math.max(last, m.start() - 520), m.start())), after = AFTER.matcher(t.substring(m.end(), Math.min(t.length(), m.end() + 620)));
            String quote = before.find() ? before.group(1) : after.find() ? after.group(1) : null; last = m.end();
            if (ref != null && quote != null && !ref.startsWith("Pirkei")) out.add(new String[]{quote.trim(), "[" + m.group(1).trim() + " " + m.group(2).trim() + ", " + m.group(3) + "]", ref});
        }
        return out;
    }
    /** "quote" [place], and [place]: "quote" (also with some words in between: [place] y dice: "quote"). */
    private static final Pattern BEFORE = Pattern.compile("\"([^\"\\n]{12,500})\"[.,;:]?\\s*$"), AFTER = Pattern.compile("^[^\"\\n\\[.]{0,90}\"([^\"\\n]{12,500})\"");

    /**
     * The places between brackets that come neither from the class nor from the Pesukim found for it ({@code known}, Sefaria's
     * form, may be a range): {as written, Sefaria's form or null, the paragraph}. Said by the Rab: the book's name with that
     * number right after it.
     */
    static java.util.List<String[]> unsaid(String doc, String said, java.util.List<String> known) {
        java.util.List<String[]> out = new java.util.ArrayList<>(); java.util.Set<String> seen = new java.util.HashSet<>(); String heard = " " + FuzzyTerms.strip(said.replaceAll("\\[[\\d:. –-]+\\]", " ").toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9]+", " ") + " ";
        for (String para : doc.split("\\n")) {
            Matcher m = REF.matcher(para);
            while (m.find()) {
                String ref = sefaria(m.group(1), m.group(2), m.group(3)); if (!seen.add(m.group()) || ref == null && m.group(3) != null && meant(m.group(1)) != null) continue; // a book written wrong is told by check()
                boolean ok = false; for (String k : known) if (ref != null && covers(k, ref)) ok = true;
                String book = FuzzyTerms.strip(m.group(1).toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9]+", " ").trim(), number = m.group(2).replaceAll("\\D", "");
                if (!ok && Pattern.compile(" " + book + " (?:[a-z0-9]+ ){0,6}" + number + " ").matcher(heard).find()) ok = true;
                if (!ok) out.add(new String[]{m.group(), ref, para.replaceFirst("^!! ", "").trim()});
            }
        }
        return out;
    }
    /** "Song of Songs 5:2-8" covers "Song of Songs 5:4". */
    static boolean covers(String range, String ref) {
        Matcher a = VERSE.matcher(range), b = VERSE.matcher(ref); if (!a.matches() || !b.matches() || !a.group(1).equals(b.group(1)) || !a.group(2).equals(b.group(2))) return false;
        int from = Integer.parseInt(a.group(3)), to = a.group(4) == null ? from : Integer.parseInt(a.group(4)), v = Integer.parseInt(b.group(3)); return v >= from && v <= to;
    }
    private static final Pattern VERSE = Pattern.compile("(.+) (\\d+):(\\d+)(?:-(\\d+))?");

    /** The book it must be, when what is written is one letter or two away from it ("Elijá" is Ejá); null when it is known or like none. */
    static String meant(String book) {
        String b = FuzzyTerms.strip(book.toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9 ]", "").trim().replaceAll("\\s+", " "); if (b.length() < 4 || BOOKS.containsKey(b) || b.matches("(mishna|mejilta|midrash|zohar|tosefta|tanjuma|yalkut|rambam|ramban|rashi)\\b.*")) return null;
        String best = null; int least = b.length() >= 7 ? 3 : 2 + 1;
        for (String k : BOOKS.keySet()) { if (k.length() < 3 || Math.abs(k.length() - b.length()) >= least) continue; int d = apart(b, k); if (d < least) { least = d; best = k; } }
        return best;
    }
    private static int apart(String a, String b) {
        int[] p = new int[b.length() + 1]; for (int j = 0; j < p.length; j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) { int diag = p[0]; p[0] = i; for (int j = 1; j <= b.length(); j++) { int up = p[j]; p[j] = Math.min(Math.min(p[j], p[j - 1]) + 1, diag + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); diag = up; } }
        return p[b.length()];
    }

    /** A place as Gemini names it ("Shir Hashirim 5, 2-8"): {its form for the Word, Sefaria's form}; null when it isn't a place of the Tanaj or Pirké Abot. */
    static String[] place(String said) {
        Matcher m = PLACE.matcher(said.trim()); if (!m.matches()) return null;
        String ref = sefaria(m.group(1), m.group(2), m.group(3)); if (ref == null || TALMUD.matcher(ref).find()) return null;
        int from = Integer.parseInt(m.group(3)), to = m.group(4) == null ? from : Math.min(from + 11, Integer.parseInt(m.group(4)));
        return new String[]{m.group(1).trim() + " " + m.group(2) + ", " + from + (to > from ? "-" + to : ""), ref + (to > from ? "-" + to : "")};
    }
    private static final Pattern PLACE = Pattern.compile("\\[?([\\p{L}' ]{3,40}?(?: [12])?)\\s+(\\d{1,3})\\s*[,:]\\s*(\\d{1,3})(?:\\s*[-–]\\s*(\\d{1,3}))?\\]?");
    private static final Pattern TALMUD = Pattern.compile("^(Berakhot|Shabbat|Eruvin|Pesachim|Shekalim|Yoma|Sukkah|Beitzah|Rosh Hashanah|Taanit|Megillah|Moed Katan|Chagigah|Yevamot|Ketubot|Nedarim|Nazir|Sotah|Gittin|Kiddushin|Bava|Sanhedrin|Makkot|Shevuot|Avodah|Horayot|Zevachim|Menachot|Chullin|Bekhorot|Arakhin|Temurah|Keritot|Meilah|Tamid|Niddah)");
    /** The verses of a place, with vowels, each on its line with its number; null when Sefaria did not answer or there is no such place. */
    static String verses(String ref) {
        Object text = fetch(ref); if (text == null) return null;
        Matcher m = Pattern.compile(":(\\d+)(?:-\\d+)?$").matcher(ref); int n = m.find() ? Integer.parseInt(m.group(1)) : 1;
        StringBuilder b = new StringBuilder(); org.json.JSONArray a = text instanceof org.json.JSONArray ? (org.json.JSONArray) text : new org.json.JSONArray().put(text);
        for (int i = 0; i < a.length(); i++) { String v = vowels(a.opt(i)); if (v.length() > 3) b.append(b.length() > 0 ? "\n" : "").append(n + i).append(". ").append(v); }
        return b.length() == 0 ? null : b.toString();
    }
    /** Without the marks for singing it: only letters and vowels. */
    static String vowels(Object text) {
        return String.valueOf(text).replaceAll("<[^>]*>", " ").replaceAll("&[a-z]+;", " ").replace('\u05BE', ' ').replaceAll("[\u0591-\u05AF\u05BD\u05BF\u05C0\u05C3-\u05C6]", "").replaceAll("\\{[^}]*\\}", " ").replaceAll("[^\u05B0-\u05C7\u05D0-\u05EA ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** The Pasuk in Hebrew, without vowels or marks; null when Sefaria did not answer. */
    static String pasuk(String ref) { Object t = fetch(ref); return t == null ? null : bare(t); }
    private static Object fetch(String ref) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://www.sefaria.org/api/v3/texts/" + URLEncoder.encode(ref.replace(' ', '_').replace(':', '.'), "UTF-8") + "?version=hebrew").openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(15000);
            if (h.getResponseCode() != 200) return null;
            java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = h.getInputStream()) { byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) body.write(buf, 0, n); }
            return new JSONObject(body.toString("UTF-8")).getJSONArray("versions").getJSONObject(0).opt("text");
        } catch (Exception e) { return null; }
    }
    static String bare(Object text) {
        String t = text == null ? "" : String.valueOf(text).replaceAll("<[^>]*>", " ").replaceAll("&[a-z]+;", " ").replace('\u05BE', ' ').replaceAll("[\u0591-\u05C7]", "").replaceAll("[^\u05D0-\u05EA ]", " ").replaceAll("\\s+", " ").trim();
        return t.length() < 4 ? null : t;
    }

    /** Marks red (!!) the paragraphs that quote a place that does not exist; returns how many sources were wrong. */
    static int check(StringBuilder doc, java.util.List<String> wrong) {
        String[] lines = doc.toString().split("\n", -1);
        Map<String, Boolean> seen = new HashMap<>();
        int bad = 0;
        for (int i = 0; i < lines.length; i++) {
            Matcher m = REF.matcher(lines[i]);
            boolean lineBad = false;
            while (m.find()) {
                String ref = sefaria(m.group(1), m.group(2), m.group(3));
                // "[Elijá 5, 21]": no book is called that, and it is Ejá written wrong.
                if (ref == null) { if (m.group(3) != null && meant(m.group(1)) != null) { lineBad = true; bad++; wrong.add(m.group().trim()); } continue; }
                Boolean ok = seen.containsKey(ref) ? seen.get(ref) : exists(ref);
                seen.put(ref, ok);
                if (Boolean.FALSE.equals(ok)) { lineBad = true; bad++; wrong.add(m.group().trim()); }
            }
            if (lineBad && !lines[i].startsWith("!! ")) lines[i] = "!! " + lines[i];
        }
        doc.setLength(0);
        doc.append(String.join("\n", lines));
        return bad;
    }
}
