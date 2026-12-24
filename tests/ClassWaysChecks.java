package com.clipstudio.local;

import java.util.*;

/** From speech to a page in two steps: what is asked, how the list comes back, and what each section gets. */
public final class ClassWaysChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    public static void main(String[] args) throws Exception {
        String ask = ClassWays.outline(Arrays.asList("Bueno, ¿por qué el desierto?", "Porque no es de nadie."), "El desierto", "Moshé Rabenu");
        ok(ask.contains("=== PARTE 1 ===\nBueno") && ask.contains("=== PARTE 2 ===\nPorque") && ask.contains("Moshé Rabenu") && ask.contains("TÍTULO DE LA CLASE: El desierto"), "la petición");
        String[] p = ClassWays.parts("Aquí está:\n=== PARTE 1 ===\n1. PREGUNTA: por qué se dio la Torá en el desierto.\n2. RELATO: un hombre fue a ver al Rab.\n\n**=== PARTE 2 ===**\n3. RESPUESTA a la 1: porque no tiene dueño y cualquiera puede entrar.", 2);
        ok(p != null && p[0].startsWith("1. PREGUNTA") && p[0].endsWith("al Rab.") && p[1].startsWith("3. RESPUESTA"), "las partes");
        ok(ClassWays.parts("=== PARTE 1 ===\n1. PREGUNTA: por qué se dio la Torá en el desierto.", 2) == null && ClassWays.parts("No puedo hacerlo.", 1) == null, "si falta una parte no se usa");
        String s = ClassWays.forSection(new String[]{"1. PREGUNTA: la primera idea de la clase", "2. RELATO: lo que pasó con el rey", "3. CONCLUSIÓN: lo que se aprende"}, 1, "EJEMPLOS");
        ok(s.indexOf("lo que pasó con el rey") < s.indexOf("YA QUEDÓ ESCRITO ANTES") && s.indexOf("la primera idea") > s.indexOf("YA QUEDÓ") && s.indexOf("lo que se aprende") > s.indexOf("VIENE DESPUÉS") && s.contains("EJEMPLOS"), "lo que recibe una sección");
        ok(!ClassWays.forSection(new String[]{"1. PREGUNTA: una sola"}, 0, "").contains("ANTES"), "una sola sección");

        // The Pesukim a class quotes: asked with both hearings, and the answer read line by line.
        String look = ClassWays.quoted(Arrays.asList("Dodi shalaje adón", "Anojía nojío"), Arrays.asList("Dodí shalaj yadó", ""), "ELUL");
        ok(look.contains("=== PARTE 1 ===\n1) Dodi shalaje adón\n2) Dodí shalaj yadó") && look.contains("=== PARTE 2 ===\n1) Anojía nojío\n\n") && look.contains("TÍTULO DE LA CLASE: ELUL"), "qué cita: " + look);
        List<String[]> f = ClassWays.found("Estos son:\n1 | Shir Hashirim 5, 2-8 | Dodi shalaje adón\n- **2** | [Yeshayahu 51, 12] | \"Anojía nojío\"\nPARTE 2 | Yeshayahu 51, 12 | otra vez\n7 | Tehilim 27, 1 | no hay parte 7\nnada", 2);
        ok(f.size() == 2 && f.get(0)[0].equals("0") && f.get(0)[1].equals("Shir Hashirim 5, 2-8") && f.get(1)[0].equals("1") && f.get(1)[1].equals("Yeshayahu 51, 12") && f.get(1)[2].equals("Anojía nojío"), "lo que cita: " + f.size());
        ok(ClassWays.sources(" ").isEmpty() && ClassWays.sources("[Tehilim 27, 1]\nה' אורי").endsWith("ה' אורי"), "lo que recibe la sección");

        // A page of a book and not somebody speaking: the size, the dialogue and the places that come back.
        String said = "palabra ".repeat(1000);
        ok(ClassWays.size(said) == 800 && ClassWays.swollen(said, "palabra ".repeat(1130)) && !ClassWays.swollen(said, "palabra ".repeat(820)) && !ClassWays.swollen("muy corto", "muy corto y un poco más"), "la medida");
        ok(ClassWays.spoken("Le dijo: \"uno dos tres\" y se fue de ahí") == 30 && ClassWays.spoken("sin comillas") == 0 && ClassWays.spoken("") == 0, "lo que va entre comillas: " + ClassWays.spoken("Le dijo: \"uno dos tres\" y se fue de ahí"));
        String again = "## Las etapas\nEl Pasuk declara [Debarim 13, 5]: \"Detrás de Hashem\".\nLa segunda etapa que menciona el Pasuk [Debarim 13, 5] es \"a Él temerán\" [Yoma 20A].\n!! [inaudible] y [Pirke Abot 2, 4].\n## Otra\nOtra vez [Debarim 13, 5].";
        ok(ClassWays.once(again).equals("## Las etapas\nEl Pasuk declara [Debarim 13, 5]: \"Detrás de Hashem\".\nLa segunda etapa que menciona el Pasuk es \"a Él temerán\" [Yoma 20A].\n!! [inaudible] y [Pirke Abot 2, 4].\n## Otra\nOtra vez [Debarim 13, 5]."), "el lugar una vez: " + ClassWays.once(again));
        ok(ClassWays.once("uno\n\ndos\n").equals("uno\n\ndos\n"), "lo demás queda igual");
        ok(ask.contains("NO oyó la clase") && s.contains("es a estas líneas") && ClassWays.tighter(said, 800).contains("tiene 1000 palabras") && ClassWays.tighter(said, 800).contains(ClassWays.PAGE), "lo que se pide");

        String file = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/del_habla.txt")), "UTF-8");
        ok(file.split("(?m)^### ").length == 17, "dieciséis ejemplos");
        String story = ClassWays.examples(file, "1. RELATO: uno\n2. RELATO: dos\n3. RELATO: tres", 0, 3), question = ClassWays.examples(file, "1. PREGUNTA: uno\n2. RESPUESTA: dos", 0, 3);
        ok(story.split("---\n").length == 4 && story.contains("Rabí Shimón") && !story.equals(question) && (question.contains("Netziv") || question.contains("Abayé") || question.contains("luminarias")), "los más parecidos");
        ok(!ClassWays.examples(file, "1. RELATO: uno", 0, 3).equals(ClassWays.examples(file, "1. RELATO: uno", 2, 3)), "no siempre los mismos");
        // What is written in the examples is his, word for word.
        String his = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/estilo_muestras.txt")), "UTF-8") + new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/estilo_ejemplo.txt")), "UTF-8");
        for (String b : file.split("(?m)^### ")) if (b.contains("ESCRITO: ")) for (String line : b.substring(b.indexOf("ESCRITO: ") + 9).trim().split("\n")) ok(his.contains(line.trim()), "no es suyo: " + line);
        System.out.println("ClassWaysChecks: bien");
    }
}
