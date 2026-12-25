package com.clipstudio.local;

/** Each paragraph of the Word finds its minute although it uses other words; one nobody said finds none. */
public final class HeardAtChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    public static void main(String[] args) {
        String[] talk = {
                "Un hombre fue con el sastre a pedirle un traje", "y el sastre le tomó las medidas del pantalón", "y el traje quedó corto, la manga chueca",
                "En el desierto no hay agua, no hay sombra", "el camello aguanta la sed muchos días", "y la caravana busca un pozo en la arena",
                "Cuando llega la cosecha el campesino corta el trigo", "lo lleva al molino y hace harina", "y con la harina la señora hornea pan"};
        double[] at = new double[talk.length * 8]; String[] lines = new String[at.length];
        for (int i = 0; i < at.length; i++) { at[i] = i * 10; lines[i] = i % 8 == 0 ? talk[i / 8] : "entonces eso es lo que vamos a ver ahorita"; }
        double[][] r = HeardAt.find(at, lines, new String[]{
                "Cierta persona encargó un traje, pero el sastre se equivocó en las medidas y la manga salió chueca.",
                "Los planetas giran alrededor de estrellas lejanas.",
                "Quien cruza la arena del desierto con su caravana necesita encontrar un pozo.",
                "Del trigo se obtiene harina en el molino."});
        ok(r[0] != null && r[0][0] < 240, "el sastre"); ok(r[1] == null, "lo que nadie dijo");
        ok(r[2] != null && r[2][0] >= 200 && r[2][0] < 480, "el desierto"); ok(r[3] != null && r[3][0] >= 450, "el trigo");
        ok(HeardAt.find(new double[0], new String[0], new String[]{"algo"})[0] == null, "sin clase");
        System.out.println("HeardAtChecks OK");
    }
}
