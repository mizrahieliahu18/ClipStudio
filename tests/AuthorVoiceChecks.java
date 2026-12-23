package com.clipstudio.local;

import java.util.*;

public final class AuthorVoiceChecks {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void main(String[] a) {
        String dry = "¿Acaso conserva alguna clase de santidad? La respuesta es no. No queda en él ninguna santidad. Está permitido subir, dormir e incluso hacer fuego sobre él [Shemot 19, 13].";
        String good = "Cabría pensar que aquel monte conservaría algo de su santidad. Sin embargo, no es así: una vez concluida la revelación no quedó en él santidad alguna, al grado de que está permitido subir, dormir e incluso hacer fuego sobre él [Shemot 19, 13].";
        check(AuthorVoice.dry(dry, null) != null, "respuesta pegada");
        check(AuthorVoice.dry(good, null) == null, "el corregido fluye");
        check(AuthorVoice.dry("## ¿Qué es? Nada.", null) == null, "los títulos no se tocan");
        check(AuthorVoice.dry("Contó: \"¿Vienes? No. Sí. Ya.\" y con eso se marchó a su casa porque era tarde.", null) == null, "un diálogo citado no es redacción seca");
        check(AuthorVoice.keeps(dry, good, ""), "conserva todo");
        check(!AuthorVoice.keeps(dry, good.replace("[Shemot 19, 13]", ""), ""), "perdió la fuente");
        check(!AuthorVoice.keeps(dry, good.replace("al grado", "[Yomá 3B] al grado"), ""), "fuente nueva");
        check(!AuthorVoice.keeps(dry, good.replace("aquel monte", "aquel monte, según el Rambam,"), ""), "nombre nuevo");
        check(AuthorVoice.keeps(dry, good.replace("aquel monte", "aquel monte, según el Rambam,"), "Lo dijo el Rambam"), "nombre que sí se dijo en la clase");
        // His rule (23 Dec 2026): a Pasuk stays word for word; what others say may be told in other words.
        String pasuk = "El rey David lo expresó en el Pasuk \"Mi alma tiene sed de Ti\" [Tehilim 63, 2] cuando estaba en el desierto, lejos de su casa.";
        String moved = "Lejos de su casa, en pleno desierto, el rey David lo expresó así [Tehilim 63, 2]: \"Mi alma está sedienta de Ti\".";
        check(AuthorVoice.pesukim(pasuk).equals(Arrays.asList("Mi alma tiene sed de Ti")), "reconoce el Pasuk");
        check(!AuthorVoice.keeps(pasuk, moved, ""), "un Pasuk cambiado no pasa");
        check(AuthorVoice.settle(pasuk, moved).contains("\"Mi alma tiene sed de Ti\"") && AuthorVoice.keeps(pasuk, AuthorVoice.settle(pasuk, moved), ""), "el Pasuk vuelve a como estaba: " + AuthorVoice.settle(pasuk, moved));
        String says = "La Guemará enseña [Berajot 8A]: \"Quien vive del trabajo de sus manos es más grande que quien teme a Hashem\", y de ahí se aprende el valor del esfuerzo.";
        check(AuthorVoice.pesukim(says).isEmpty(), "la Guemará no es un Pasuk");
        check(AuthorVoice.keeps(says, "De ahí se aprende el valor del esfuerzo, pues la Guemará enseña [Berajot 8A] que \"es más grande quien vive del trabajo de sus propias manos que quien teme a Hashem\".", ""), "lo que dice la Guemará puede ir con otras palabras");
        String midrash = "El Midrash [Bamidbar Rabá 1, 7] pregunta: \"'Habló Hashem a Moshé en el desierto de Sinai', ¿por qué justamente en el desierto?\".";
        check(AuthorVoice.pesukim(midrash).equals(Arrays.asList("Habló Hashem a Moshé en el desierto de Sinai")), "el Pasuk dentro del Midrash " + AuthorVoice.pesukim(midrash));
        check(AuthorVoice.settle(midrash, "¿Por qué en el desierto? Así pregunta el Midrash [Bamidbar Rabá 1, 7] sobre el Pasuk \"Y habló Hashem con Moshé en el desierto de Sinai\".").contains("\"Habló Hashem a Moshé en el desierto de Sinai\""), "y vuelve aunque cambie de comillas");
        check(AuthorVoice.keeps("Lo enseñan en [Abot 1, 3] nuestros Jajamim con toda claridad.", "Nuestros Jajamim lo enseñan con toda claridad en el tratado de Abot [1, 3].", ""), "la misma fuente puesta de otra forma");
        check(AuthorVoice.keeps("Así lo contaba siempre el Baal Shem Tov a sus alumnos, según Rabí Akiva.", "Rabí Akibá recuerda que así lo contaba siempre el Baal Shem Tob a sus alumnos.", ""), "el mismo nombre con otra grafía");
        String[] pages = {"## Título\n\n" + dry + "\n\nLa Torá fue entregada en el desierto, y por eso conviene entender qué representa ese lugar.", "Otro párrafo que habla de la Torá y de cómo se merece, porque sin esfuerzo no se llega a ella."};
        List<AuthorVoice.Spot> s = AuthorVoice.spots(pages);
        check(s.size() == 3, "párrafos " + s.size());
        check(s.get(0).why != null && s.get(1).why == null, "el problema se marca solo en el seco"); check(!AuthorVoice.numbered(s).contains("Problema"), "la primera vez no se le señala nada");
        String before2 = pages[1];
        int n = AuthorVoice.place(pages, s, "=== PÁRRAFO 1 ===\n" + good + "\n\n=== PÁRRAFO 2 ===\nNada.\n\n=== PÁRRAFO 9 ===\nx", "");
        check(n == 1, "cambiados " + n);
        check(pages[0].startsWith("## Título\n\n" + good + "\n\nLa Torá fue"), "en su lugar y lo demás igual");
        check(pages[1].equals(before2), "la otra página igual");
        check(AuthorVoice.batches(s, 100).size() == 3 && AuthorVoice.batches(s, 100000).size() == 1, "tandas");
        check(AuthorVoice.linking(Arrays.asList("Por eso enseñan los Jajamim", "mesa")).equals("- Por eso enseñan los Jajamim\n"), "enlaces");
        String para = "El Midrash enseña que la Torá se entregó en el desierto, y por eso conviene detenerse a pensar qué representa ese lugar para cada persona que quiere merecerla en su vida diaria, porque no se trata de un simple dato geográfico sino de una condición.";
        String book = "&Título\n+\"Pasuk\" [1, 1]\n" + para + "\n" + para + "\n" + para + "\n" + para + "\n%Subtítulo\n" + para;
        List<String> ps = AuthorVoice.passages(book);
        check(ps.size() == 1 && !ps.get(0).contains("Título"), "pasajes " + ps.size());
        check(AuthorVoice.model(ps, para, 3).contains("El Midrash enseña"), "modelo");
        check(AuthorVoice.fault(dry, good.replace("13]", "14]"), "").contains("fuentes"), "dice qué falló");
        // Linking with the paragraph before: its names are known, so they are not "invented".
        String who = "Durante cuarenta días permaneció en lo alto del monte sin comer ni beber.", linked = "Fue así como durante cuarenta días Moshé permaneció en lo alto del monte sin comer ni beber.";
        check(!AuthorVoice.keeps(who, linked, "") && AuthorVoice.keeps(who, linked, "Cuando Moshé subió al monte."), "nombre del párrafo anterior");
        String[] pg = {dry + "\n\n" + para}; List<AuthorVoice.Spot> sp = AuthorVoice.spots(pg);
        check(AuthorVoice.stillDry(pg, sp).size() == 1, "sigue seco: segundo intento");
        AuthorVoice.place(pg, sp, "=== PÁRRAFO 1 ===\n" + good, "");
        check(AuthorVoice.stillDry(pg, sp).isEmpty() && sp.get(0).text.equals(good), "ya fluye");
        check(AuthorVoice.originalOf(sp, new String[]{"שלום"}).trim().equals("שלום") && AuthorVoice.originalOf(sp, null).isEmpty(), "hebreo de la página");
        check(AuthorVoice.prompt(sp, "", "", "", "", "", "", false, "שלום").contains("EL ORIGINAL EN HEBREO") && !AuthorVoice.prompt(sp, "", "", "", "", "", "", false).contains("EL ORIGINAL"), "el original solo cuando lo hay");
        // An idea of the Hebrew that was lost goes to the paragraph where it belongs, and there a new source is expected.
        String far = "La última parte de la clase habla del agua, que siempre baja hacia el lugar más humilde y nunca se queda en lo alto."; String[] two = {para + "\n\n" + far};
        List<AuthorVoice.Spot> all = AuthorVoice.spots(two), told = AuthorVoice.point(all, 0, two, Arrays.asList(new Judge.Lost("כמו המים", .9)));
        check(told.size() == 1 && told.get(0).text.equals(far) && AuthorVoice.numbered(told).contains("כמו המים"), "la idea perdida va en su párrafo");
        check(AuthorVoice.point(AuthorVoice.spots(two), 0, two, Arrays.asList(new Judge.Lost("el agua baja", .9)), true).get(0).why.contains("se enseñó en la clase"), "en una clase se dice de dónde viene");
        String back = far.replace("en lo alto.", "en lo alto, como se enseña en [Taanit 7A].");
        try { check(AuthorVoice.place(two, told, "=== PÁRRAFO 1 ===\n" + back, "", (o, w, p) -> "") == 1 && two[0].endsWith(back), "y puede traer su fuente"); } catch (Exception e) { throw new AssertionError(e); }
        System.out.println("AuthorVoiceChecks: OK");
    }
}
