# Punto de control — Derashtudio: infraestructura de traducción local estable

## Decisión de trabajo
No entregar nuevas APK de depuración ni exigir nuevas descargas para cada ajuste. Mantener Derashtudio oficial y main intactos. Un único piloto actualizable, identificador com.derashtudio.locallab.books, firma permanente ya configurada para ClipStudio (reutilización solo en CI autorizada), código de versión creciente, sin publicación de releases. Usar solo Hy-MT3 1.8B para libros por ahora. 7B queda como referencia. Las mejoras editoriales deben probarse en CI antes de cambiar la política de un proyecto; no reescribir silenciosamente traducciones previas. No Gemini, no servicios de pago, no manuscritos privados en CI.

## Almacenamiento
ModelVault: archivo GGUF externo en Descargas/DeraModelos o documento local seleccionado por SAF. Permiso de lectura persistente, descriptor abierto durante la sesión, descriptor real pasado a JNI (dup/fdopen; sin reabrir rutas /proc), SHA-256 fijado y sin copia privada. Si el proveedor no permite acceso directo, detener sin descargar ni copiar automáticamente. DownloadManager de Android, Wi-Fi no medido y notificación; evita duplicar solicitudes registradas. No borra archivos del usuario. Los modelos privados de las instalaciones viejas no son accesibles por el nuevo paquete. Si el GGUF original todavía está en Descargas, reutilizarlo. Si solo existe en el espacio privado antiguo, podría ser necesaria una recuperación o descarga única; no pedirla sin aprobar la infraestructura. El APK 0.4 de depuración, si fue instalado, puede tener certificado distinto; no desinstalarlo hasta conservar proyectos y verificar la transición.

## Traducción y persistencia
BookService: foreground service dataSync iniciado explícitamente por el usuario, notificación privada con pausa, wake lock acotado, pausa por batería <15% o temperatura severa, punto de control atómico por grupo, no reinicio automático. Android 15 impone cuota de 6 h/24 h a dataSync; pausa preventiva por sesión a las 5 h, manejo de onTimeout y reanudación manual. No se garantiza funcionamiento ilimitado ni continuidad si el sistema mata el proceso. EngineGate comparte exclusión entre prueba fija y libro. No hay traducción silenciosa de un grupo rechazado: requiere revisión manual; el registro conserva antes/después. Formato DOCX de texto simple/TXT, exportación DOCX de borrador y revisión bilingüe. No conserva diseño original, notas, tablas ni imágenes. El aprendizaje automático todavía no está integrado.

## Evidencias
- 1.8B físico: 28.8 s, 1800 MiB PSS final; 7B: 186.2 s, 5093 MiB PSS final. Ambos 6/6 en ensayo estructural, calidad editorial no aprobada.
- Evaluación editorial 49433982267 finalizada: baseline 4/4 controles, compacta 2/4, selectiva 2/4. No es una medición de fidelidad completa. Conservar baseline por grupos.
- Compilación 0.4 49452647056 superada. No distribuir más debug.
- Compilación 49468317672 falló por versionCode de Gradle; corregido en 31a2c4de4987da5adb589fc73bdfc6e47803a4ec.
- 49483497800: primera compilación ARM64 con servicio y paso de firma estable, pendiente de conclusión al registrar.
- 49483778801: 100 rondas de exclusión de motor superadas. Build pendiente al registrar.
- 2ca3350fc16a6a1c4f4997fbb7d63bc353fb2a32: configuración final de instrumentación AndroidX.
- 49483851631: CI ARM64 de la última revisión, pendiente.
- 49483851694: Android 15 x86_64 real en emulador, con pesos oficiales de 1.8B, prueba MediaStore sin copia privada, pantalla apagada, pausa y continuación, actualización in situ con dos versiones y una misma firma de ensayo, conservación del modelo y del proyecto. Pendiente. El ensayo usa MediaStore propiedad de la app, no prueba todos los proveedores SAF ni la firma permanente. Requiere prueba física final en Samsung para confirmar particularidades de fabricante.

## Puerta de entrega
1. Compilación y pruebas de regresión completas.
2. Firma permanente comprobada y misma huella en dos builds independientes; no debug.
3. Runtime Android validado, revisar evidencia real de pausa/reanudación y actualización.
4. Confirmar transición única sin borrar datos anteriores; recuperar modelo existente cuando sea posible.
5. Solo entonces entregar UNA versión piloto estable y pedir una prueba con un capítulo real. Continuar con pruebas de libro largo y auditoría editorial antes de producción.
No afirmar completado lo pendiente. No pedir al usuario descargar nada durante esta fase. Main comprobado idéntico a 241f63fc6b47568946b63b8b6d349452524f5fa8.

## Seguimiento de CI
- 49483851631: compilación ARM64 y pruebas de código completas, éxito.
- 49483497800: firma real de Derashtudio comprobada por apksigner, huella SHA-256 12645b3f947b1737595f1dd7730046f0f67b1bb32827bad35846154e203e40dc; el paso falló después por un filtro grep mal escapado. Se corrige y se fija la huella como condición de futuras firmas.
- 49483851694: error de compilación de la prueba instrumental (c en vez de c()); corregido. Todavía no hay prueba Android ejecutada.

## Corrección de acceso directo
Firma permanente validada con certificado SHA-256 12645b3f947b1737595f1dd7730046f0f67b1bb32827bad35846154e203e40dc en 49484635255; CI ARM64 superado. Prueba Android 49484635323 detectó EACCES al reabrir /proc/self/fd. Se sustituye por lectura a través de descriptor concedido por Android, duplicación de descriptor para hash y uso de llama_model_load_from_file_ptr en la versión fijada de llama.cpp v1.1.1. No se copia el modelo. Nueva compilación y nueva prueba Android requeridas antes de entrega. No se afirma compatibilidad de todos los proveedores SAF. No pedir descarga.
