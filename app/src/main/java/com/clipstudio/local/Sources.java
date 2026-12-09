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
            "tehilim", "Psalms", "salmos", "Psalms", "mishle", "Proverbs", "proverbios", "Proverbs", "iyob", "Job", "job", "Job",
            "shir hashirim", "Song of Songs", "rut", "Ruth", "eja", "Lamentations", "kohelet", "Ecclesiastes", "eclesiastes", "Ecclesiastes",
            "ester", "Esther", "daniel", "Daniel", "ezra", "Ezra", "nejemia", "Nehemiah", "dibre hayamim", "I Chronicles",
            "berajot", "Berakhot", "shabat", "Shabbat", "erubin", "Eruvin", "pesajim", "Pesachim", "shekalim", "Shekalim", "yoma", "Yoma",
            "suka", "Sukkah", "beitza", "Beitzah", "betza", "Beitzah", "rosh hashana", "Rosh Hashanah", "taanit", "Taanit", "meguila", "Megillah",
            "moed katan", "Moed Katan", "jaguiga", "Chagigah", "yebamot", "Yevamot", "ketubot", "Ketubot", "nedarim", "Nedarim", "nazir", "Nazir",
            "sota", "Sotah", "guitin", "Gittin", "kidushin", "Kiddushin", "baba kama", "Bava Kamma", "baba metzia", "Bava Metzia",
            "baba batra", "Bava Batra", "sanhedrin", "Sanhedrin", "makot", "Makkot", "shebuot", "Shevuot", "aboda zara", "Avodah Zarah",
            "horayot", "Horayot", "zebajim", "Zevachim", "menajot", "Menachot", "julin", "Chullin", "bejorot", "Bekhorot", "arajin", "Arakhin",
            "temura", "Temurah", "keritot", "Keritot", "meila", "Meilah", "tamid", "Tamid", "nida", "Niddah",
            "pirke abot", "Pirkei Avot", "pirke avot", "Pirkei Avot", "abot", "Pirkei Avot", "avot", "Pirkei Avot",
        };
        for (int i = 0; i < pairs.length; i += 2) BOOKS.put(pairs[i], pairs[i + 1]);
    }

    /** "[Shabat 88B]" or "[Bereshit 5, 7]": book, then numbers (and a/b for Talmud pages). */
    static final Pattern REF = Pattern.compile("\\[([\\p{L}' ]{3,40}?)\\s+(\\d{1,3}\\s*[abAB]?)(?:\\s*[,:]\\s*(\\d{1,3}))?(?:\\s*[-–]\\s*\\d{1,3})?\\]");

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
                if (ref == null) continue;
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
