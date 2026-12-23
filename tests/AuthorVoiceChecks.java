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
        String quote = "El rey dijo \"mi alma tiene sed de Ti\" cuando estaba en el desierto, lejos de su casa.";
        check(!AuthorVoice.keeps(quote, quote.replace("tiene sed", "está sedienta"), ""), "cita cambiada");
        String[] pages = {"## Título\n\n" + dry + "\n\nLa Torá fue entregada en el desierto, y por eso conviene entender qué representa ese lugar.", "Otro párrafo que habla de la Torá y de cómo se merece, porque sin esfuerzo no se llega a ella."};
        List<AuthorVoice.Spot> s = AuthorVoice.spots(pages);
        check(s.size() == 3, "párrafos " + s.size());
        check(s.get(0).why != null && s.get(1).why == null, "el problema se marca solo en el seco");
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
        System.out.println("AuthorVoiceChecks: OK");
    }
}
