# Estudio editorial — alcance acordado y diseño

Estado: integración en código; biblioteca, puntos de recuperación, pausa cooperativa, revisión automática por sección y comparación con fuente implementados. El editor audiovisual reutiliza la cronología de Whisper de una conferencia de YouTube ya transcrita, sin volver a transcribirla por completo. Pendiente validar en dispositivo. Debe integrarse en la misma aplicación Android sin reemplazar el editor de clips ni exigir transcripción completa para generar clips.

## Entrada y procesamiento
- Video propio/autorizado de YouTube o archivo local.
- Dos objetivos independientes: clips breves y documento editorial. Se pueden solicitar ambos.
- Para el documento, obtener audio completo (no video HD) y una transcripción de toda la conferencia por bloques cronológicos, con marcas de tiempo. Reutilizar subtítulos de YouTube solo cuando el usuario elija esa fuente; ofrecer Whisper para una transcripción nueva. Conservar la fuente y el texto de trabajo por separado.
- Guardar transcripción y avance para reanudar bloques fallidos; reutilizar texto para sugerencias de clips si ya está disponible. La transcripción completa no es prerrequisito del flujo rápido de clips.
- Probar un modelo generativo local multilingüe cuantizado, por ejemplo Qwen3-4B Q4_K_M con llama.cpp, empaquetado nativamente y sin Termux. Descargar pesos de una fuente fija, verificar SHA-256 y permitir descargar solo al activar este módulo. El modelo semántico E5 existente no redacta documentos.
- Redactar por secciones y después revisar continuidad, cobertura y consistencia contra los fragmentos originales. Conservar referencias temporales internas para revisión; no imponer un límite corto de resumen a una clase completa.

## Criterios editoriales
- Español formal, natural y claro; no dictado ni transcripción literal. Eliminar muletillas, redundancias y frases incompletas sin borrar ideas relevantes.
- Mantener el sentido, los argumentos, ejemplos, historias y enseñanzas originales del conferencista. No inventar pasajes de Torá, citas, fuentes, atribuciones ni conclusiones. No corregir de manera silenciosa dudas de reconocimiento.
- Conservar la fonética y grafía de términos hebreos según el diccionario del usuario. Marcar dudas para revisión, no sustituir por conocimiento externo.
- Producir título, subtítulos temáticos, párrafos coherentes y cierre únicamente cuando el contenido original lo sustente. Diferenciar redacción editorial de citas literales.
- Ofrecer documento completo y variante breve para folleto semanal, como salidas distintas. Nombre del conferencista, fecha y título editables; no inventar estos datos.
- Editor de texto antes de exportar, con posibilidad de consultar el fragmento de origen.

## Salida
- DOCX genuino y editable, con estilos de título, subtítulos y cuerpo, idioma español, diseño limpio, numeración opcional y plantilla de folleto. No un PDF renombrado.
- Guardar borradores y compartir el archivo desde Android.
- Opcionalmente incluir una transcripción separada para archivo; no confundirla con el artículo editorial.

## Criterios de aceptación
- Probar una clase real completa de 45–60 min en el S26 Ultra y Tab S10+, medir latencia, memoria, almacenamiento y temperatura. Verificar que el modelo no invente citas ni omita enseñanzas importantes mediante revisión humana.
- Abrir el DOCX en Word y comprobar edición, tildes, hebreo y saltos de página.
- Comprobar que generar clips sin solicitar documento sigue usando el flujo rápido existente.
- No considerar terminada la función hasta superar estas pruebas. No prometer equivalencia editorial automática con un editor humano.
