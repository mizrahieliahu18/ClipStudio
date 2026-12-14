package com.clipstudio.local;
public final class BookLocalAuditChecks {
    static void require(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
    public static void main(String[] args) {
        require(BookLocalAudit.warning("Se le ocurrió consultar al Rab.")==null,"natural");
        require(BookLocalAudit.warning("Subió a su mente consultar al Rab.").contains("calco"),"calque");
        require(BookLocalAudit.warning("La razón es porque no lo sabía.").contains("redundancia"),"redundancy");
        require(BookLocalAudit.warning("Pregunta: ¿Qué ocurrió?\nRespuesta: Nada.").contains("continuidad"),"labels");
        require(BookLocalAudit.warning("Pregunta: ¿Qué ocurrió?")==null,"single label");
        require(BookLocalAudit.warning("La sublime enseñanza del Rab.")==null,"legitimate isolated emphasis");
        require(BookLocalAudit.warning("Sublime, imponente, inmenso y rotundo.").contains("énfasis"),"dense emphasis");
        require(BookLocalAudit.warning(null)==null,"null");
        require(BookLocalAudit.wholePassage(" Un ejemplo ").equals("Un ejemplo"),"whole passage");
        require(BookLocalAudit.wholePassage("x".repeat(1801)).isEmpty(),"no truncated passage");
        require(BookLocalAudit.CONTEXT_CHARS+BookLocalAudit.LESSON_CHARS+BookLocalAudit.PAIR_CHARS+2*BookLocalAudit.CORRECTION_CHARS+BookLocalAudit.PASSAGE_CHARS==12300,"automatic reference text budgets");
        System.out.println("11 local audit and reference-budget checks passed; zero AI calls.");
    }
}
