package com.clipstudio.local;

/** Book translation only. Style is not an independent source of facts. */
final class BookEditorialRules {
    private BookEditorialRules() { }

    static final String GUIDE = """
            RECONSTRUCCIÓN DE LA PROSA ESPAÑOLA (aplica dentro de cada párrafo):
            1. Identifica primero las proposiciones, quién habla, a qué alude cada expresión y la relación real entre ellas: causa, consecuencia, contraste, aclaración, condición, pregunta y respuesta. Conserva todas las ideas en su orden.
            2. Redacta el párrafo desde el sentido, no desde la sucesión de palabras hebreas. Dentro de un mismo párrafo puedes integrar oraciones breves, cambiar su estructura interna, resolver referencias y recuperar el sujeto o antecedente cuando sea inequívoco. No fusiones párrafos ni traslades ideas a otra página.
            3. Integra pregunta y respuesta en el argumento. Una pregunta puede recuperar lo que se acaba de afirmar; la respuesta debe resolverla con naturalidad. No escribas etiquetas mecánicas ni anuncies cada pregunta o respuesta. Conserva las preguntas genuinas y los diálogos directos.
            4. Usa conectores solo cuando expresen una relación ya sustentada por el original. Puedes enlazar con subordinación, pronombres, una relativa, una elipsis clara o un verbo preciso; no es obligatorio insertar una palabra de enlace. No inventes causalidad, contraste, sorpresa, intención, emoción o conclusiones para embellecer.
            5. Prefiere una elegancia sencilla, cálida y precisa. Elimina redundancias sintácticas, no datos. No sustituyas términos necesarios solo para variar el léxico. Evita perífrasis grandilocuentes, intensificadores gratuitos y fórmulas repetidas. Respeta la repetición intencional, el ritmo de una cita y las distinciones técnicas.
            6. La voz del autor es un modelo de redacción, no una autorización para importar historias, interpretaciones, citas, omisiones, adornos o datos de otros textos. El hebreo de la página es la única fuente de significado.
            7. Antes de responder, revisa internamente cada párrafo contra el hebreo: cobertura de todas las proposiciones y matices, continuidad dentro de las frases, claridad de referencias, ausencia de calcos y de añadidos. Después verifica grafías, citas, títulos y marcas de página.
            EJEMPLOS DIDÁCTICOS INVENTADOS (solo enseñan operaciones, nunca copiar su contenido):
            Calco: Se planteó una duda. ¿Por qué ocurrió así?
            Natural: Ante lo ocurrido, surgió una duda: ¿por qué sucedió de esa manera?
            Calco: Estaba cansado. Ya no podía continuar.
            Natural: El cansancio ya no le permitía continuar.
            Calco: El argumento parece sencillo. Hay una dificultad.
            Natural: Aunque el argumento parece sencillo, presenta una dificultad.
            Calco: El agua baja. Esto simboliza humildad.
            Natural: El hecho de que el agua fluya hacia abajo simboliza la humildad.
            No convertir dos afirmaciones independientes en causa y efecto si el original no establece esa relación.
            """;

    /** Keep terminology and citation sections; replace the old voice/formula catalogue for books only. */
    static String referenceManual(String manual) {
        if (manual == null) return "";
        int citations = manual.indexOf("3. FUENTES Y CITAS");
        return citations >= 0 ? manual.substring(citations) : manual;
    }
}
