package com.clipstudio.local;

public final class BookEditorialRulesChecks {
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        String old = "1. LA VOZ\nusa sublime\n2. CÓMO AVANZA EL TEXTO\nanuncia toda respuesta\n3. FUENTES Y CITAS\n[Abot 3, 4]\n4. SUS GRAFÍAS\nHashem, Pasuk";
        String kept = BookEditorialRules.referenceManual(old);
        require(!kept.contains("usa sublime"), "old vocabulary forcing removed");
        require(!kept.contains("anuncia toda respuesta"), "old connector forcing removed");
        require(kept.contains("[Abot 3, 4]"), "citation rules retained");
        require(kept.contains("Hashem, Pasuk"), "spelling retained");
        require(BookEditorialRules.referenceManual(null).isEmpty(), "null safe");
        require(BookEditorialRules.referenceManual("manual alternativo").equals("manual alternativo"), "unknown format retained");
        require(BookEditorialRules.GUIDE.contains("No fusiones párrafos"), "paragraph boundaries");
        require(BookEditorialRules.GUIDE.contains("No inventes causalidad"), "semantic constraint");
        require(BookEditorialRules.GUIDE.contains("única fuente de significado"), "no reference-content leakage");
        require(BookEditorialRules.GUIDE.contains("revisa internamente cada párrafo"), "internal audit");
        System.out.println("10 book editorial guidance assertions passed (no Gemini request)");
    }
}
