package com.clipstudio.local;

import java.util.*;

/** The plan of the chapter: what is asked, what is accepted, and that no idea is lost. */
public final class ClassPlanChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    public static void main(String[] args) {
        String[] parts = {"1. EJEMPLO: los vuelos son espacios libres de humo.\n2. CONTRASTE: antes decían prohibido fumar.\n3. PASUK: santos serán, porque santo soy Yo.\nTAMBIÉN SE DIJO AQUÍ (así se habló: toma la idea, no las palabras, y ponla donde corresponda):\n- «el que quiere casarse conmigo tiene que ser como yo»",
                "4. CONCLUSIÓN: en Elul se separa el diezmo de la parte animal.\n5. RELATO: un enfermo se quejaba de la comida.\n6. RELATO: sigue el de la 5, el médico no lo dejaba.\n7. CONSEJO: decidir antes cuánto se va a comer (DUDA)"};
        int[] said = {300, 500}; String ask = ClassPlan.ask(parts, "Elul");
        ok(ask.contains("8. SE DIJO (toma la idea") && ask.contains("TÍTULO DE LA CLASE: Elul") && ask.contains("Son 2 partes"), "la petición");
        String good = "**ABRE:** con lo que comemos sin pensar\nPREGUNTA: ¿qué tiene que ver la mesa con Yom Kipur?\nSE GUARDA: que hay una boda\nCIERRA: con la boda\n**=== PARTE 1 ===**\n## Qué se prepara en Elul\nDUDA: qué se hace en Elul\nIDEAS: 4, 3, 8\n=== PARTE 2 ===\n## Libres de humo\nIDEAS: 1\n## La comida\nDUDA: por qué cuesta tanto\nIDEAS: 5-7, 3";
        ClassPlan p = ClassPlan.read(good, parts, said); ok(p != null && p.back == 1, "se acepta y se repone la que faltaba"); String one = p.forSection(0, "LO DICHO"), two = p.forSection(1, "OTRO");
        ok(one.indexOf("4. CONCLUSIÓN") < one.indexOf("3. PASUK") && one.contains("lo mueve: ¿qué tiene") && one.contains("Abre con: con lo que") && one.contains("CÓMO ABRE EL CAPÍTULO") && !two.contains("CÓMO ABRE EL CAPÍTULO") && one.contains("No lo adelantes todavía: que hay una boda") && one.contains("SE CUENTA DESPUÉS") && !one.contains("YA SE CONTÓ") && !one.contains("Cierra así") && one.endsWith("LO DICHO\n"), one);
        ok(two.indexOf("1. EJEMPLO") < two.indexOf("2. CONTRASTE") && two.indexOf("2. CONTRASTE") < two.indexOf("5. RELATO") && !two.contains("3. PASUK") && two.contains("Cierra así: con la boda") && !two.contains("Abre con") && !two.contains("No lo adelantes todavía"), "la 2 vuelve junto a la 1, y la 3 no se repite: " + two);
        ok(p.from(0).toString().equals("[0, 1]") && p.words(0) + p.words(1) == 800, "de dónde sale y cuánto: " + p.words(0) + "+" + p.words(1));
        ok(p.said(0).startsWith("en Elul se separa") && p.said(0).endsWith("tiene que ser como yo.") && !p.said(1).contains("DUDA") && !p.said(1).contains("RELATO"), p.said(0) + " / " + p.said(1));
        ok(p.how(0).contains("parte 1 de 2") && p.how(0).contains("sin subtítulo") && p.how(1).contains("Aquí termina") && !p.how(1).contains("sin subtítulo"), "cómo se pide");
        String t = ClassPlan.trim("palabra ".repeat(800), 500, Arrays.asList("el silencio la golpeó"), "DICHO"); ok(t.contains("- el silencio la golpeó") && t.contains("debe quedar en unas 650") && !ClassPlan.trim("corto", 500, Arrays.asList("x"), "").contains("debe quedar"), "lo que se quita: " + t);
        ok(ClassPlan.read(good.replace("5-7", "5"), parts, said) == null && ClassPlan.read(good.replace("PREGUNTA:", "Tema"), parts, said) == null && ClassPlan.read("", parts, said) == null && ClassPlan.read(good.replace("PARTE 2", "PARTE 3"), parts, said) == null, "lo que no sirve no se usa");
        ok(ClassPlan.ideas(new String[]{"1. UNO: a\n1. DOS: b"}) == null && ClassPlan.ask(new String[]{"1. UNO: a"}, "") == null, "números repetidos o muy pocas");
        ok(ClassPlan.squeezed(1599, "palabra ".repeat(675)) && !ClassPlan.squeezed(1000, "palabra ".repeat(800)) && !ClassPlan.squeezed(100, "corto"), "apretada");
        ok(ClassPlan.phonetic("El amado toca: *Kol dodí dofek* (La voz de mi amado).").equals(Arrays.asList("Kol dodí dofek")) && ClassPlan.phonetic("En hebreo, las iniciales de *Aní Ledodí Vedodí Li* forman Elul. El *Bet Hamidrash* es otra cosa.").isEmpty(), "fonética");
        System.out.println("ClassPlan: bien · " + p.note());
    }
}
