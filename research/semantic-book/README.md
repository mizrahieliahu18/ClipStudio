# Dera — laboratorio de traducción semántica (15 dic 2026)

## Decisión y evidencia
0.6 (c62c3e5) conserva la importación, agrupación, modelo y progreso local.
El piloto físico de 7B guardó 7/52 párrafos (dos grupos; el tercero se
interrumpió por lentitud, temperatura y consumo). El exporte de 3 párrafos
coincide con el prefijo del exporte de 7: no son dos pruebas independientes.
La evaluación cualitativa muestra errores de acepción contextual, frases
idiomáticas, términos religiosos, acciones, registro y puntuación. La
validación estructural y un glosario no garantizan fidelidad semántica.
No se incluyen manuscritos ni sus traducciones en este laboratorio.

## Arquitectura
- Traducción contextual por grupo, con ID estable, fuente original y
  contexto anterior/posterior separados de lo que se debe traducir.
- Revisión bilingüe separada, idealmente por otro modelo: compara original
  y borrador, no solamente el español. Evalúa sentido, sujetos/acciones,
  negación/modalidad, integridad, términos, estilo, citas/diálogos.
- Una corrección debe indicar su dimensión, cita literal del original y
  explicación; los cambios y la incertidumbre quedan registrados, no se
  ocultan. El validador rechaza ID omitido o alterado, JSON inválido, cifras
  arábigas alteradas, hebreo residual y otras infracciones estructurales.
- No se acepta ningún párrafo como editorialmente certificado: incluso
  un grupo que pasa se marca reviewed_draft. Un fallo bloquea el grupo.
- Se conserva borrador y evidencia de revisión en memoria. Todavía no hay
  persistencia de producción, cancelación remota o incorporación al APK;
  son requisitos posteriores a la selección del motor.

## Candidatos fuera del teléfono (documentación consultada 15 dic 2026)
| Alternativa | Condiciones y decisión |
| --- | --- |
| Groq Free | Qwen 3.8 27B y GPT OSS 120B figuran con 100 solicitudes/día y 200K tokens/día por modelo, 8K tokens/min y 10 solicitudes/min; el límite real lo dicta la cuenta. Candidato inicial para muestras sintéticas. Ofrece controles de retención cero, pero no enviar libros sin confirmar condiciones y autorización. |
| Cloudflare Workers AI Free | 10 000 neuronas/día en la cuenta gratuita; si no se activa el plan de pago se rechaza el exceso. Gemma 4 26B A4B está documentado como disponible en el plan gratuito. Alternativa si la prueba Groq falla, sin garantía de capacidad/privacidad. |
| Gemini API Free | Google señala que el contenido del nivel gratuito se usa para mejorar productos. No emplear manuscritos privados con ese nivel. |
| Hugging Face Inference Providers | Documentación vigente indica que los usuarios gratuitos no incluyen créditos; no es candidato prioritario a costo cero. |

Referencias oficiales:
https://console.groq.com/docs/rate-limits
https://console.groq.com/docs/your-data
https://developers.cloudflare.com/workers-ai/platform/pricing/
https://developers.cloudflare.com/changelog/post/2026-04-04-gemma-4-26b-a4b-workers-ai/
https://ai.google.dev/gemini-api/docs/pricing
https://huggingface.co/docs/inference-providers/main/pricing

No se ha contratado, desplegado o llamado ningún servicio. No se promete
que un nivel gratuito sea permanente ni que soporte libros ilimitados.

## Pruebas ejecutadas
Desde este directorio:
```
python3 -m unittest -v
python3 benchmark.py
```
16 pruebas unitarias pasaron en Python 3.12.16. Los dos modelos están
simulados en esas pruebas; la corrección de acepciones del caso artificial
es una respuesta construida, no inferencia real. El runner por defecto
muestra el presupuesto, hace cero peticiones y no descarga pesos.

El runner opt-in incluye únicamente cinco grupos sintéticos originales,
sin opción de importar libros, sin reintentos ni fallback pagado. Una
prueba explícita requiere una clave de Groq de una cuenta verificada como
Free, sin facturación habilitada, y modelos disponibles. El nombre del
flag **no verifica el plan remotamente**; no activarlo si hay duda.
La clave se suministra por variable de entorno, no por argumento.
```
python3 benchmark.py --live-synthetic-free-plan-confirmed --case-limit 1
```
Máximo dos solicitudes en el caso inicial. No se ha ejecutado este modo.
El resultado indica texto original/borrador/revisión, uso reportado y
tiempos. Comparar ambas salidas por revisión humana ciega, sin dar al
traductor respuestas esperadas. Si se detecta error crítico, fallo de
fidelidad o gasto, no ampliar volumen.

## Puerta de aceptación antes de otro APK
1. Ejecutar el caso inicial real y registrar costo cero, latencia, texto
   y cobertura; si no se dispone de cuenta Free confirmada, no ejecutarlo.
2. Ampliar a cinco grupos sintéticos y luego un conjunto reservado con
   negaciones, diálogos, citas, polisemia, modismos y lenguaje rabínico.
   Medir omisiones/adiciones, errores de sentido/acción, ortografía,
   puntuación, revisión ciega y volumen compatible con la cuota.
3. Comparar con el mismo conjunto bajo 1.8B y 7B (solo fuera del teléfono,
   reutilizando resultados si están disponibles).
4. Exigir cero errores críticos en el conjunto reservado y una mejora
   editorial clara en revisión humana antes de una prueba privada.
   Esto no garantiza cero errores en otros textos.
5. Antes de integrar: confirmar privacidad y costo con el propietario;
   diseño de cola reanudable, pausa, almacenamiento local y no fallback
   pagado. No modificar o reemplazar 0.6 ni descargar modelos en Android.

## Límites
Los controles son conservadores: la comparación de cifras arábigas puede
rechazar una traducción válida que exprese números con palabras; las citas
en numeración hebrea requieren cotejo del revisor. Una cita literal válida
no demuestra que la explicación sea correcta. Los dos modelos pueden
equivocarse en el mismo sentido. No se ha medido calidad, velocidad ni costo
de inferencia real del nuevo flujo. No hay verificación documental de una
cuenta particular o de sus claves. El laboratorio no sustituye la auditoría
editorial ni autoriza distribución.
