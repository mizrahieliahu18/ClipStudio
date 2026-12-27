package com.clipstudio.local;

/** The plan of the chapter: what is asked, what is accepted, and that no idea is lost. */
public final class ClassPlanChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    public static void main(String[] args) {
        String[] parts = {"1. EJEMPLO: los vuelos son espacios libres de humo.\n2. CONTRASTE: antes decían prohibido fumar.\n3. PASUK: santos serán, porque santo soy Yo.\nTAMBIÉN SE DIJO AQUÍ (así se habló: toma la idea, no las palabras, y ponla donde corresponda):\n- «el que quiere casarse conmigo tiene que ser como yo»",
                "4. CONCLUSIÓN: en Elul se separa el diezmo de la parte animal.\n5. RELATO: un enfermo se quejaba de la comida.\n6. RELATO: sigue el de la 5, el médico no lo dejaba.\n7. CONSEJO: decidir antes cuánto se va a comer (DUDA)"};
        int[] said = {300, 500}; String ask = ClassPlan.ask(parts, "Elul");
        ok(ask.contains("8. SE DIJO (toma la idea") && ask.contains("TÍTULO DE LA CLASE: Elul") && ask.contains("Son 2 partes"), "la petición");
        String good = "TEMA: cómo prepararse en Elul para unirse con Hashem en Yom Kipur.\n**=== PARTE 1 ===**\n## Qué se prepara en Elul\nENLACE: presenta el tema\nIDEAS: 4, 3, 8\n=== PARTE 2 ===\n## Libres de humo\nIDEAS: 1\n## La comida\nENLACE: el ejemplo más claro\nIDEAS: 5-7, 3";
        ClassPlan p = ClassPlan.read(good, parts, said); ok(p != null && p.back == 1, "se acepta y se repone la que faltaba"); String one = p.forSection(0, ""), two = p.forSection(1, "EJ");
        ok(one.indexOf("4. CONCLUSIÓN") < one.indexOf("3. PASUK") && one.contains("TEMA DE TODA LA CLASE: cómo") && one.contains("VIENE DESPUÉS") && !one.contains("YA QUEDÓ ESCRITO"), one);
        ok(two.indexOf("1. EJEMPLO") < two.indexOf("2. CONTRASTE") && two.indexOf("2. CONTRASTE") < two.indexOf("5. RELATO") && !two.contains("3. PASUK") && two.contains("EJ"), "la 2 vuelve junto a la 1, y la 3 no se repite: " + two);
        ok(p.from(0).toString().equals("[0, 1]") && p.words(0) + p.words(1) == 800, "de dónde sale y cuánto: " + p.words(0) + "+" + p.words(1));
        ok(p.said(0).startsWith("en Elul se separa") && p.said(0).endsWith("tiene que ser como yo.") && !p.said(1).contains("DUDA") && !p.said(1).contains("RELATO"), p.said(0) + " / " + p.said(1));
        ok(p.how(0).contains("El primer párrafo") && p.how(1).contains("Aquí termina") && !p.how(1).contains("El primer párrafo"), "cómo se pide");
        ok(ClassPlan.read(good.replace("5-7", "5"), parts, said) == null && ClassPlan.read(good.replace("TEMA:", "Tema"), parts, said) == null && ClassPlan.read("", parts, said) == null && ClassPlan.read(good.replace("PARTE 2", "PARTE 3"), parts, said) == null, "lo que no sirve no se usa");
        ok(ClassPlan.ideas(new String[]{"1. UNO: a\n1. DOS: b"}) == null && ClassPlan.ask(new String[]{"1. UNO: a"}, "") == null, "números repetidos o muy pocas");
        ok(ClassPlan.squeezed(1599, "palabra ".repeat(675)) && !ClassPlan.squeezed(1000, "palabra ".repeat(700)) && !ClassPlan.squeezed(100, "corto"), "apretada");
        System.out.println("ClassPlan: bien · " + p.note());
    }
}
