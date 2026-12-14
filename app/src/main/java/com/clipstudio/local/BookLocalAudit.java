package com.clipstudio.local;
import java.util.*;
import java.util.regex.Pattern;

/** Local signals for human review, not a semantic proof and never a reason for an automatic Gemini call. */
final class BookLocalAudit {
    private BookLocalAudit() {}
    static final int CONTEXT_CHARS=1600, CONTEXT_COUNT=8, LESSON_CHARS=1100, LESSON_COUNT=2,
        PAIR_CHARS=4200, CORRECTION_CHARS=1800, PASSAGE_CHARS=1800;
    private static final Pattern CALQUE=Pattern.compile("(?iu)\\b(?:subió a su mente|asentamiento de la mente|salió de las manos de su obligación|buenas medidas|por causa que|se encuentra que|en el asunto de esto|de cualquier lugar todavía|todo mientras que)\\b");
    private static final Pattern REDUNDANCY=Pattern.compile("(?iu)\\b(?:la razón es porque|pues ya que|pero sin embargo|volver a repetir|ambos dos)\\b");
    private static final Pattern LABELS=Pattern.compile("(?im)^\\s*(?:pregunta|respuesta)\\s*:");
    private static final Pattern OVERWROUGHT=Pattern.compile("(?iu)\\b(?:sublime|inconmensurable|desbordante|majestuoso|imponente|inmenso|sumamente|profundamente|rotundo)\\b");
    static String warning(String text) {
        if(text==null || text.isBlank()) return null;
        List<String> flags=new ArrayList<>();
        if(CALQUE.matcher(text).find()) flags.add("posible calco");
        if(REDUNDANCY.matcher(text).find()) flags.add("posible redundancia");
        if(LABELS.matcher(text).results().count()>=2) flags.add("revisar continuidad de pregunta y respuesta");
        long heavy=OVERWROUGHT.matcher(text).results().count();
        if(heavy>=4 && heavy*100.0/Math.max(1,text.trim().split("\\s+").length)>=3) flags.add("revisar exceso de énfasis");
        return flags.isEmpty()?null:"Revisión de estilo: "+String.join("; ",flags)+". Aviso orientativo, no corrección automática.";
    }
    static String wholePassage(String text) {
        if(text==null) return "";
        String t=text.trim();
        return t.length()<=PASSAGE_CHARS?t:"";
    }
}
