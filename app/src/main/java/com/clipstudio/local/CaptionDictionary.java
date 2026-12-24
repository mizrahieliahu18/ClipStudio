package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** User-defined literal replacements, applied locally after transcription. */
final class CaptionDictionary {
    /** Starting corrections for Torah terms Whisper often mishears; the user can edit them in Ajustes. */
    /**
     * Common Spanish spellings of Torah terms: how Whisper tends to hear each term → the
     * standard Sephardic-Spanish spelling. Always applied first;
     * the user's own dictionary (Ajustes) is applied after, so it wins.
     */
    static final String DEFAULT_RULES = String.join("\n",
        "a shem = Hashem",
        "ha shem = Hashem",
        "ashem = Hashem",
        "jashem = Hashem",
        "hachem = Hashem",
        "ha-shem = Hashem",
        "tora = Torá",
        "torah = Torá",
        "toráh = Torá",
        "pasuc = Pasuk",
        "pasuq = Pasuk",
        "pasú = Pasuk",
        "psukim = Pesukim",
        "pesuquim = Pesukim",
        "parasha = Perashá",
        "parashá = Perashá",
        "perasha = Perashá",
        "parashah = Perashá",
        "parashat = Perashá",
        "perashat = Perashá",
        "jajamin = Jajamim",
        "hajamim = Jajamim",
        "jajamím = Jajamim",
        "chajamim = Jajamim",
        "jachamim = Jajamim",
        "midras = Midrash",
        "midrásh = Midrash",
        "gemara = Guemará",
        "guemara = Guemará",
        "gemará = Guemará",
        "guemarah = Guemará",
        "mishna = Mishná",
        "mishnah = Mishná",
        "misná = Mishná",
        "mishnaiot = Mishnayot",
        "mishnaiyot = Mishnayot",
        "tejilim = Tehilim",
        "tehillim = Tehilim",
        "tejilím = Tehilim",
        "tehilím = Tehilim",
        "zohar = Zóhar",
        "sohar = Zóhar",
        "rambám = Rambam",
        "ramban = Rambán",
        "rashí = Rashi",
        "rashy = Rashi",
        "ramchal = Ramjal",
        "mitzva = Mitzvá",
        "mitsva = Mitzvá",
        "mizva = Mitzvá",
        "mitzvah = Mitzvá",
        "mitzbá = Mitzvá",
        "mitzba = Mitzvá",
        "mitsvot = Mitzvot",
        "mizvot = Mitzvot",
        "mitzvos = Mitzvot",
        "mitzbot = Mitzvot",
        "tefila = Tefilá",
        "tefilah = Tefilá",
        "tfila = Tefilá",
        "tefillá = Tefilá",
        "tefilos = Tefilot",
        "beraja = Berajá",
        "bracha = Berajá",
        "beracha = Berajá",
        "braja = Berajá",
        "brajot = Berajot",
        "berachot = Berajot",
        "berajos = Berajot",
        "teshuva = Teshubá",
        "teshuba = Teshubá",
        "teshuvá = Teshubá",
        "tshuva = Teshubá",
        "teshubah = Teshubá",
        "tzedaka = Tzedaká",
        "tsedaka = Tzedaká",
        "sedaka = Tzedaká",
        "tzedakah = Tzedaká",
        "tzedacá = Tzedaká",
        "emuna = Emuná",
        "emunah = Emuná",
        "tsadik = Tzadik",
        "sadik = Tzadik",
        "tzaddik = Tzadik",
        "tsadikim = Tzadikim",
        "sadikim = Tzadikim",
        "tzadiquim = Tzadikim",
        "mashiaj = Mashíaj",
        "mashiach = Mashíaj",
        "mashíah = Mashíaj",
        "mashiah = Mashíaj",
        "moshiaj = Mashíaj",
        "yetzer hara = Yetzer Hará",
        "yetser hara = Yetzer Hará",
        "yezer hara = Yetzer Hará",
        "lashon hara = Lashón Hará",
        "lashón hara = Lashón Hará",
        "lashon hará = Lashón Hará",
        "gan edén = Gan Eden",
        "gan éden = Gan Eden",
        "beit hamikdash = Bet Hamikdash",
        "bet hamiqdash = Bet Hamikdash",
        "beth hamikdash = Bet Hamikdash",
        "bet hakeneset = Bet Hakenéset",
        "beit hakneset = Bet Hakenéset",
        "bet hakneset = Bet Hakenéset",
        "beit haknesset = Bet Hakenéset",
        "beit midrash = Bet Midrash",
        "yeshiva = Yeshibá",
        "yeshivá = Yeshibá",
        "yeshiba = Yeshibá",
        "yeshivot = Yeshibot",
        "avrej = Abrej",
        "avrech = Abrej",
        "abrech = Abrej",
        "avrejim = Abrejim",
        "avrechim = Abrejim",
        "kollel = Kolel",
        "colel = Kolel",
        "shabbat = Shabat",
        "shabbos = Shabat",
        "shabes = Shabat",
        "pesaj = Pésaj",
        "pesach = Pésaj",
        "sukkot = Sukot",
        "sucot = Sukot",
        "shavuot = Shabuot",
        "shavuos = Shabuot",
        "yom kippur = Yom Kipur",
        "rosh hashana = Rosh Hashaná",
        "rosh hashanah = Rosh Hashaná",
        "kaddish = Kadish",
        "cadish = Kadish",
        "minian = Minián",
        "minyan = Minián",
        "miñán = Minián",
        "shema = Shemá",
        "shmá = Shemá",
        "amida = Amidá",
        "amidah = Amidá",
        "shacharit = Shajarit",
        "minja = Minjá",
        "mincha = Minjá",
        "arvit = Arbit",
        "maariv = Arbit",
        "mussaf = Musaf",
        "tefilin = Tefilín",
        "tefillin = Tefilín",
        "tfilin = Tefilín",
        "tallit = Talit",
        "talet = Talit",
        "tsitsit = Tzitzit",
        "tzitzis = Tzitzit",
        "mezuza = Mezuzá",
        "mezuzah = Mezuzá",
        "cashrut = Kashrut",
        "brit mila = Brit Milá",
        "jupa = Jupá",
        "chupa = Jupá",
        "akeda = Akedá",
        "akedah = Akedá",
        "aquedá = Akedá",
        "menora = Menorá",
        "menorah = Menorá",
        "mishkan = Mishkán",
        "mishcán = Mishkán",
        "sanhedrin = Sanhedrín",
        "sanedrín = Sanhedrín",
        "kohen = Kohén",
        "cohen = Cohén",
        "kohanim = Cohanim",
        "tanach = Tanaj",
        "tanakh = Tanaj",
        "chumash = Jumash",
        "rabi = Rabí",
        "rabbi = Rabí",
        "rav = Rab",
        "rabeinu = Rabenu",
        "rabbanim = Rabanim",
        "mashgiaj = Mashguiaj",
        "mashgiach = Mashguiaj",
        "jasíd = Jasid",
        "hasid = Jasid",
        "chasid = Jasid",
        "mussar = Musar",
        "simja = Simjá",
        "simcha = Simjá",
        "isaac = Itzjak", "itzhak = Itzjak", "itzhac = Itzjak", "isjak = Itzjak",
        "itzjac = Itzjak",
        "itzac = Itzjak",
        "itzak = Itzjak",
        "yitzjak = Itzjak",
        "yitzhak = Itzjak",
        "itsjak = Itzjak",
        "yitzchak = Itzjak",
        "jacob = Yaakob",
        "yaakov = Yaakob",
        "yaacov = Yaakob",
        "iaakov = Yaakob",
        "yaakof = Yaakob",
        "rebeca = Ribká",
        "rivka = Ribká",
        "ribka = Ribká",
        "rifca = Ribká",
        "rivca = Ribká",
        "ribca = Ribká",
        "rifka = Ribká",
        "esaú = Esav",
        "esau = Esav",
        "eisav = Esav",
        "moisés = Moshé",
        "moises = Moshé",
        "moshe = Moshé",
        "moishe = Moshé",
        "aarón = Aharón",
        "aaron = Aharón",
        "aharon = Aharón",
        "sara = Sará",
        "sarah = Sará",
        "raquel = Rajel",
        "rachel = Rajel",
        "josé = Yosef",
        "iosef = Yosef",
        "noé = Nóaj",
        "noe = Nóaj",
        "noaj = Nóaj",
        "noach = Nóaj",
        "elías = Eliahu",
        "elias = Eliahu",
        "eliyahu = Eliahu",
        "eliyáhu = Eliahu",
        "samuel = Shemuel",
        "shmuel = Shemuel",
        "saúl = Shaul",
        "saul = Shaul",
        "judá = Yehudá",
        "juda = Yehudá",
        "yehuda = Yehudá",
        "simón = Shimón",
        "shimon = Shimón",
        "levi = Leví",
        "rubén = Reubén",
        "reuven = Reubén",
        "reuben = Reubén",
        "benjamín = Binyamín",
        "binyamin = Binyamín",
        "biniamin = Binyamín",
        "josué = Yehoshúa",
        "yehoshua = Yehoshúa",
        "yejoshua = Yehoshúa",
        "salomón = Shelomó",
        "shlomo = Shelomó",
        "shelomo = Shelomó",
        "ezequiel = Yejezkel",
        "yechezkel = Yejezkel",
        "isaías = Yeshayá",
        "yeshaya = Yeshayá",
        "yeshayahu = Yeshayá",
        "jeremías = Yirmiyahu",
        "irmiyahu = Yirmiyahu",
        "job = Eyob",
        "iyov = Eyob",
        "iyob = Eyob",
        "eyov = Eyob",
        "balaam = Bilam",
        "bilaam = Bilam",
        "coré = Kóraj",
        "korach = Kóraj",
        "koraj = Kóraj",
        "coraj = Kóraj",
        "caleb = Kaleb",
        "kalev = Kaleb",
        "laban = Labán",
        "lavan = Labán",
        "agar = Hagar",
        "ismael = Ishmael",
        "yishmael = Ishmael",
        "iehudim = Yehudim",
        "yehudi = Yehudí",
        "iehudi = Yehudí",
        "mitzraim = Mitzráim",
        "mitsraim = Mitzráim",
        "mizraim = Mitzráim",
        "canaán = Kenaan",
        "canaan = Kenaan",
        "knaan = Kenaan",
        "sodoma = Sedom",
        "sdom = Sedom",
        "jerusalén = Yerushaláim",
        "jerusalem = Yerushaláim",
        "yerushalaim = Yerushaláim",
        "ierushalaim = Yerushaláim",
        "yerushalayim = Yerushaláim",
        "sion = Tzión",
        "sión = Tzión",
        "tzion = Tzión",
        "tsion = Tzión",
        "elohim = Elokim",
        "filisteos = Pelishtim",
        "plishtim = Pelishtim",
        "pelistim = Pelishtim",
        "abimelec = Abimélej",
        "abimélech = Abimélej",
        "abimelej = Abimélej",
        "abimelech = Abimélej",
        "avimelej = Abimélej",
        "hebrón = Jebrón",
        "hebron = Jebrón",
        "jevron = Jebrón",
        "jordán = Yardén",
        "yarden = Yardén",
        "akiva = Akibá",
        "aquiba = Akibá",
        "akiba = Akibá",
        "yojanan = Yojanán",
        "johanan = Yojanán",
        "yochanan = Yojanán",
        "hillel = Hilel",
        "gamaliel = Gamliel",
        "eleazar = Elazar",
        "staipler = Steipler",
        "shteipler = Steipler",
        "jazon ish = Jazón Ish",
        "chazon ish = Jazón Ish",
        "chafetz chaim = Jafetz Jaim",
        "jofetz jaim = Jafetz Jaim",
        "jafez jaim = Jafetz Jaim",
        "gaon de vilna = Gaón de Vilna");
    /** Same corrections for plain text (the Word transcript). */
    /** Spanish spellings only fit Spanish classes; other languages get just the user's own corrections. */
    static String applyText(String text, String rules, String language) {
        if (language == null || language.equals("es")) return applyText(text, rules);
        String out = rules == null || rules.trim().isEmpty() ? text : applyText2(text, rules);
        return language.equals("he") ? out : capitalizeTerms(out, rules);
    }

    static java.util.List<String> extraTerms() { return java.util.Arrays.asList(EXTRA_TERMS); }
    /** Hebrew words written in Latin letters that are not in the rules above but still go capitalized. */
    private static final String[] EXTRA_TERMS = {"Jésed", "Bitajón", "Gueulá", "Galut", "Kidush", "Havdalá", "Sucá", "Janucá", "Purim",
            "Neshamá", "Olam Hazé", "Olam Habá", "Halajá", "Kedushá", "Tikún", "Hakadosh Baruj Hu", "Baruj Hashem", "Tzaar", "Shavuot",
            // Words that kept coming out in small letters.
            "Tov", "Tob", "Umetiv", "Umetib", "Segulá", "Segulot", "Yetzer Hará", "Yetzer Hatov", "Mashíaj", "Zejut", "Kavaná", "Jojmá",
            "Daat", "Yirat Shamáyim", "Ahabat Israel", "Shalom Bait", "Lashón Hará", "Bitul Torá", "Kidush Hashem", "Hishtadlut", "Midot"};
    private static volatile Pattern terms;
    private static volatile java.util.Map<String, String> canonical;
    private static volatile String termsFor;

    /**
     * Rule: every word in fonética (Hebrew in Latin letters) starts with a capital letter: "la teshubá" → "la Teshubá".
     * Uses the known spellings (defaults + the user's dictionary), so ordinary Spanish words are never touched.
     */
    private static final Pattern SHOUT = Pattern.compile("(?<![\\p{L}\\p{M}])(\\p{Lu}{3,})(?![\\p{L}\\p{M}])");
    /** Real acronyms keep their capitals. */
    private static final java.util.Set<String> ACRONYMS = new java.util.HashSet<>(java.util.Arrays.asList(
            "ONU", "EEUU", "USA", "CDMX", "UNAM", "IVA", "SAT", "DNA", "ADN", "TV", "PDF", "OK", "IA", "AI"));

    /**
     * Subtitles and documents never shout: a word the transcription wrote ALL IN CAPITALS («TOB», «UMETIV») becomes
     * «Tob», «Umetiv». Known acronyms stay.
     */
    static String calm(String text) {
        if (text == null || text.isEmpty()) return text;
        Matcher m = SHOUT.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String w = m.group(1);
            String fixed = ACRONYMS.contains(w) ? w : w.charAt(0) + w.substring(1).toLowerCase(java.util.Locale.ROOT);
            m.appendReplacement(out, Matcher.quoteReplacement(fixed));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String capitalizeTerms(String text, String rules) {
        if (text == null || text.isEmpty()) return text;
        text = calm(text);
        String key = rules == null ? "" : rules;
        if (terms == null || !key.equals(termsFor)) {
            java.util.Map<String, String> map = new java.util.HashMap<>();
            for (String line : (DEFAULT_RULES + "\n" + key).split("\\r?\\n")) {
                int i = line.indexOf('=');
                if (i < 1) continue;
                String to = line.substring(i + 1).trim();
                if (to.length() > 2 && Character.isUpperCase(to.codePointAt(0))) map.put(to.toLowerCase(java.util.Locale.ROOT), to);
            }
            for (String t : EXTRA_TERMS) map.put(t.toLowerCase(java.util.Locale.ROOT), t);
            for (String t : FoneticTerms.ALL) map.putIfAbsent(t.toLowerCase(java.util.Locale.ROOT), t);
            List<String> sorted = new ArrayList<>(map.keySet());
            sorted.sort((a, b) -> b.length() - a.length()); // longest first: "rosh hashaná" before "rosh"
            StringBuilder alt = new StringBuilder();
            for (String t : sorted) { if (alt.length() > 0) alt.append('|'); alt.append(Pattern.quote(t)); }
            canonical = map;
            terms = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])(" + alt + ")(?![\\p{L}\\p{M}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            termsFor = key;
        }
        Matcher m = terms.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String found = m.group(1), want = canonical.get(found.toLowerCase(java.util.Locale.ROOT));
            if (want == null) want = found;
            m.appendReplacement(out, Matcher.quoteReplacement(want));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String applyText(String text, String rules) {
        String all = DEFAULT_RULES + "\n" + (rules == null ? "" : rules);
        // The user's own corrections go first too, so a phonetic guess never hides them.
        String out = FuzzyTerms.apply(rules == null || rules.trim().isEmpty() ? text : applyText2(text, rules));
        // Misheard terms that are not Spanish at all ("Jutslares", "Teodoro Ersel") go back to the term they sound like.
        out = SoundAlike.apply(out, rules);
        for (String line : all.split("\\r?\\n")) {
            int index = line.indexOf("=");
            if (index < 1) continue;
            String from = line.substring(0, index).trim(), to = line.substring(index + 1).trim();
            if (from.isEmpty() || to.isEmpty()) continue;
            out = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])" + Pattern.quote(from) + "(?![\\p{L}\\p{M}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(out).replaceAll(Matcher.quoteReplacement(to));
        }
        return capitalizeTerms(out, rules);
    }

    private static String applyText2(String text, String rules) {
        String out = text;
        for (String line : rules.split("\\r?\\n")) {
            int index = line.indexOf("=");
            if (index < 1) continue;
            String from = line.substring(0, index).trim(), to = line.substring(index + 1).trim();
            if (from.isEmpty() || to.isEmpty()) continue;
            out = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])" + Pattern.quote(from) + "(?![\\p{L}\\p{M}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(out).replaceAll(Matcher.quoteReplacement(to));
        }
        return out;
    }

    /** Language of the class being subtitled; the built-in Spanish spellings only apply to Spanish. */
    static volatile String classLanguage = "es";

    static String apply(String transcript, String rules, double duration) {
        final String user = rules == null ? "" : rules;
        rules = "es".equals(classLanguage) ? DEFAULT_RULES + "\n" + user : user;
        List<Pattern> patterns = new ArrayList<>();
        List<String> replacements = new ArrayList<>();
        for (String line : rules.split("\\r?\\n")) {
            int index = line.indexOf("=");
            if (index < 1) continue;
            String from = line.substring(0, index).trim();
            String to = line.substring(index + 1).trim();
            if (from.isEmpty() || to.isEmpty()) continue;
            patterns.add(Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])" + Pattern.quote(from) + "(?![\\p{L}\\p{M}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            replacements.add(Matcher.quoteReplacement(to));
        }
        List<Captions.Cue> result = new ArrayList<>();
        for (Captions.Cue cue : Captions.parse(transcript, duration)) {
            String text = cue.text;
            if (!user.trim().isEmpty()) text = applyText2(text, user);
            text = FuzzyTerms.apply(text);
            for (int i = 0; i < patterns.size(); i++) text = patterns.get(i).matcher(text).replaceAll(replacements.get(i));
            if (!"he".equals(classLanguage)) text = capitalizeTerms(text, user);
            else text = onlyScript(text, "he");
            double[] times = Captions.words(cue.text).length == Captions.words(text).length
                    ? cue.wordStarts : null;
            result.add(new Captions.Cue(cue.start, cue.end, text, times));
        }
        return Captions.serialize(result);
    }

    private static Character.UnicodeScript script(int cp) {
        Character.UnicodeScript sc = Character.UnicodeScript.of(cp);
        return sc == Character.UnicodeScript.COMMON || sc == Character.UnicodeScript.INHERITED ? null : sc;
    }
    /** A Hebrew class keeps only Hebrew (and Latin) letters: stray Arabic or other letters are removed. */
    static String onlyScript(String text, String language) {
        if (!"he".equals(language) || text == null) return text;
        StringBuilder b = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            Character.UnicodeScript s = Character.isLetter(cp) || Character.getType(cp) == Character.NON_SPACING_MARK ? script(cp) : null;
            if (s == null || s == Character.UnicodeScript.HEBREW || s == Character.UnicodeScript.LATIN) b.appendCodePoint(cp);
        });
        return b.toString();
    }
}
