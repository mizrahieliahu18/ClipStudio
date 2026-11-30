# Derashtudio Android

Derashtudio (anteriormente ClipStudio) es un editor de clips locales para Android ARM64 (Android 10+). No requiere Termux. Usa Media3 para exportar, Whisper.cpp por JNI para transcribir y yt-dlp para importar videos propios o autorizados.

## Uso
1. Abre un video local o busca un enlace de YouTube. La búsqueda semántica opcional usa E5 multilingüe cuantizado mediante ONNX Runtime local. Descarga inicial verificada por SHA-256 (~135 MB); si falla o no hay subtítulos, vuelve a reglas/capítulos. Es relevancia temática, no predicción de viralidad.
2. Selecciona un fragmento o prepara todos los sugeridos: se descargan y transcriben por separado, y se guardan como proyectos. Whisper solo procesa el intervalo elegido, hasta tres minutos.
3. Corrige cada frase, marca tiempos en la reproducción, divide o une frases. El estilo Karaoke usa tiempos de tokens de Whisper cuando se pudieron asociar; en frases editadas o manuales, usa tiempos aproximados.
4. El diccionario personal permite corregir términos recurrentes. La muestra vertical se renderiza con el motor real; el seguimiento frontal del rostro es experimental y puede volver al centro si no detecta una cara.
5. Guarda un proyecto o exporta MP4 vertical 1080 × 1920. Los archivos se guardan en Movies/ClipStudio.

## Compilación
JDK 17, Android SDK 35, NDK 28.2.13676358, CMake 3.22.1 y Gradle 8.9. Ejecutar `gradle assembleDebug` o consultar GitHub Actions. La compilación debug no usa una clave de publicación permanente; las instalaciones de compilaciones distintas pueden requerir una firma compatible. No guardar claves de firma ni contraseñas en el repositorio.

## Firma de publicación
El flujo manual de GitHub Actions admite los secretos CLIPSTUDIO_KEYSTORE_B64, CLIPSTUDIO_KEYSTORE_PASSWORD, CLIPSTUDIO_KEY_ALIAS y CLIPSTUDIO_KEY_PASSWORD. Usa una clave propia permanente y conserva una copia segura. No se incluye una clave de ejemplo ni se escribe ningún secreto al repositorio. Si faltan los secretos no se publica un APK release. Una primera transición desde una firma debug diferente puede requerir reinstalación.

## Pruebas pendientes
Validar el funcionamiento en Samsung S26 Ultra y Tab S10+, importación YouTube real, sincronía, rotación durante tareas y exportación. Pendientes pruebas de inferencia semántica y calidad de selección, seguimiento facial, sincronía real del karaoke y firma de release. Una compilación exitosa no sustituye las pruebas funcionales.

## Estudio editorial (desarrollo)
Desde la pantalla principal se abre una actividad independiente. Permite transcribir la clase por bloques con puntos de recuperación, elegir subtítulos YouTube, generar borradores completos y folletos con Qwen3-4B local, revisar el original y exportar DOCX editable. El modelo de 2.5 GB se descarga exclusivamente al redactar. Antes de compilar en local, ejecutar `bash scripts/build-editor-native.sh`; CI lo hace automáticamente. La calidad editorial, inferencia en teléfonos y firma release todavía requieren pruebas.

## Interfaz adaptable y progreso
Diseño neutral oscuro, inspirado en editores de video minimalistas, sin identidad gráfica de los folletos. Los estudios usan una columna en ventanas compactas y dos desde 720 dp útiles; el cambio no reconstruye los controles. El progreso fijo muestra porcentajes de etapas medibles (Whisper, descarga de modelos, ranking semántico, bloques editoriales, render); si el motor no ofrece un total, muestra actividad indeterminada. Los porcentajes corresponden a la etapa indicada, no a una estimación de tiempo restante. Validar distribución, teclado y rotación en teléfono y tablet.

## Auditoría de estabilidad
El MP4 se comprueba antes de publicar: pista y duración válidas, tamaño efectivo 1080 × 1920; codificación H.264/AAC. La importación rechaza sidecars y archivos incompletos. Las correcciones ortográficas de igual número de palabras conservan los tiempos originales cuando no se cambia el intervalo. El progreso de transcripción editorial indica porcentaje del audio completo. Las pruebas de código no sustituyen un ensayo real en Android.

## Validación ampliada
Pruebas Android simuladas (Robolectric) de distribución, progreso y recuperación de proyectos, más comprobación del APK y librerías ARM64. No sustituyen inferencia nativa ni pruebas en Samsung. Procedimiento de firma: [docs/FIRMA_PERMANENTE.md](docs/FIRMA_PERMANENTE.md).

## Respaldo y traslado
El menú «Respaldar o transferir proyectos» crea/importa un ZIP con borradores, biblioteca editorial, diccionario y multimedia accesible; no incluye modelos de IA. La importación valida rutas y referencias, crea nuevos proyectos audiovisuales y omite conferencias ya existentes. Las fuentes no accesibles se informan. La copia contiene contenido privado en texto claro; guárdala en un lugar seguro. No es sincronización automática. Probar exportación e importación antes de una migración de firma.

## Identidad visual
Nombre visible: Derashtudio. Dera y h en #E4E6E8; s y tudio en #79E3D5; fondo #101113. Icono adaptativo de Android y pantalla de arranque nativa. Se conserva el identificador de paquete com.clipstudio.local y los formatos de proyectos anteriores para mantener compatibilidad.

## Derashtudio 0.5 — flujo automático
Inicio, nuevo proyecto, resultados, edición y ajustes separados. El usuario elige video o URL, cantidad y duración máxima. Se reutilizan subtítulos de YouTube o se transcribe audio por bloques con puntos de recuperación; se buscan límites de frases y relevancia semántica. El algoritmo no garantiza viralidad ni completitud conceptual; puede entregar menos clips si no encuentra límites fiables. Los proyectos con subtítulos quedan guardados, y pueden exportarse juntos. Audio para Whisper mediante MediaExtractor/MediaCodec sin FFmpeg; progreso medible por etapa. El Word conserva el estudio existente. Pendientes pruebas físicas de audio, selección real, importación, exportación y redacción editorial.

Evaluación profunda opcional: usa Qwen local para evaluar autonomía, interés y cierre, descarta puntuaciones bajas y presenta un título/razón. El mismo modelo se reutiliza si ya se descargó para Word. El modo rápido evita descargar 2.5 GB y usa límites de habla + E5. Si la selección de YouTube no ofrece suficientes candidatos, se intenta transcribir el audio. No se garantiza un número artificial de clips: puede entregar menos si la conferencia o la duración no ofrecen suficientes momentos. La interfaz editorial muestra primero la fuente y el tipo de documento, y después la revisión y exportación.

El modo de evaluación editorial profunda queda activado por defecto para priorizar calidad; se puede desactivar en Ajustes si se prefiere velocidad o evitar la descarga inicial. Las comprobaciones de contenido automatizadas son pruebas de reglas y formato, no certifican calidad de las enseñanzas ni rendimiento físico. El flujo de firma genera un artefacto privado cuando se solicita manualmente o el commit contiene [firmar], con la misma clave del propietario.

## Pruebas instrumentadas
El workflow Android runtime validation ejecuta Android x86_64 emulado y una voz española sintética: decodificación de AAC por MediaCodec, Whisper Tiny nativo y exportación Full HD con comprobación de píxeles de subtítulos sobre video negro. No requiere subir una conferencia privada. El artefacto x86_64 es exclusivamente de pruebas, no para instalar en los Samsung. No certifica rendimiento ARM64, YouTube real ni inferencia Qwen. El APK distribuible sigue siendo ARM64 firmado.

## Procesamiento en segundo plano (0.6-dev)
El servicio en primer plano inicia por acción del usuario y mantiene una notificación con progreso medido, pausa y acceso a la aplicación. El trabajo actual y los candidatos elegidos se guardan en JSON atómico; la transcripción y las secciones editoriales usan sus checkpoints. Si Android detiene la app, el usuario puede reanudar desde Inicio; no se promete ejecución ilimitada ni recuperación automática tras forzar cierre. Android 15+ limita mediaProcessing a seis horas de fondo por cada 24 horas. Modo lote prepara Word editable y clips con subtítulos, todavía requiere exportarlos. Qwen 1.7B Q4_K_M de ggml-org (1.282 GB, SHA256 verificado en el repositorio de pesos) para selección; Qwen 4B para Word. Ajustes permite retirar modelos concretos sin borrar proyectos. Pruebas de recuperación y borrado selectivo agregadas. El runner del emulador falló por partición de datos insuficiente; se redujo a 2 GB y se liberó espacio.

## Editor visual y exportación en lote
Vista previa 9:16 centrada mediante TextureView, onda de picos PCM del intervalo y márgenes, extremos arrastrables y cuatro presets de subtítulos. Al recortar dentro del clip se reajustan los subtítulos; al ampliar se pide volver a generarlos. La previsualización del seguimiento de rostro experimental se comprueba con una muestra real. El modo nocturno genera proyectos y publica MP4 en Movies/Derashtudio y DOCX en Download/Derashtudio mediante MediaStore; registra los archivos publicados para reanudar sin duplicar nombres. También se puede exportar un conjunto de proyectos como tarea de fondo y compartir archivos con el selector Android. El contenido editorial se debe revisar. Pruebas de onda, recorte y nombres añadidas. Se superaron las dos pruebas instrumentadas del commit 80f7f77 (voz española sintética, Whisper Tiny, píxeles de subtítulos Full HD), no aún las de este commit.
