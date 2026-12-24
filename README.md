# Derashtudio

App de Android (10 o más, ARM64) para clases de Torá: clips con subtítulos, la clase escrita en Word o folleto, y traducción de libros del hebreo al español con la voz del autor.

## Cómo está ordenada
- **Inicio**: empezar un proyecto, hacer clips, hacer un Word o folleto, traducir un libro. La barra de abajo dice qué está haciendo; al tocarla se ve qué pasa y qué hacer.
- **Proyectos**: cada clase con sus clips, su Word y su folleto.
- **Ajustes**: clave de Gemini, cómo escribe, tus proyectos (Drive, respaldo, papelera) y la app (tema, vibración, versión, diagnóstico).
- **Leer un Word**: Índice, Rehacer (pulir o escribir de nuevo), Más, Editar. Todo lo que hay que decidir está en Más, Revisar.
- **Leer un libro**: Índice, Buscar, Rehacer (pulir, traducir de nuevo, elegir otro estilo), Editar.

## Quién hace qué
- **Gemini** (clave gratuita de cada persona, guardada solo en el teléfono) escucha las clases, escribe y traduce. Si se acaba el uso gratis, los servidores están llenos o no hay internet, la tarea se detiene con lo avanzado y sigue sola a la hora que dice.
- **Crédito** (opcional, otra clave de un proyecto con pagos): solo para clases, cuando los Gemini gratis están llenos dos veces seguidas o ya no tienen cupo, y nunca más del tope que se ponga. La app cuenta lo gastado.
- **Whisper Turbo**, en el teléfono, pone los subtítulos de cada clip a tiempo. Sin clave de Gemini también escucha la clase para elegir clips.
- **Sefaria** comprueba los lugares citados.
- **Media3** exporta los videos y **yt-dlp** descarga los propios o autorizados.

Todos los avisos (barra, panel, tarjetas, campana y notificación) salen de `Situation.java`.

## Compilar
JDK 21, Android SDK 35, NDK 28.2.13676358, CMake 3.22.1 y Gradle 8.9: `gradle assembleDebug`. Pruebas: `gradle testDebugUnitTest` y las de `tests/` (Java solo). `check.yml` las corre todas y saca fotos de las pantallas; `android.yml` publica cuando el commit lleva `[firmar]`.

La firma se explica en [docs/FIRMA_PERMANENTE.md](docs/FIRMA_PERMANENTE.md). Ninguna clave ni contraseña va en el repositorio.
