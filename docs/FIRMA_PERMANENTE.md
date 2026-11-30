# Firma permanente

La clave privada debe pertenecer al propietario y permanecer fuera del repositorio. No compartir contraseñas por chat.

1. En un equipo de confianza con JDK, ejecutar `keytool -genkeypair -v -keystore clipstudio-release.p12 -storetype PKCS12 -alias clipstudio -keyalg RSA -keysize 3072 -validity 10000`. Elegir contraseña fuerte y guardar copia cifrada del archivo y contraseña.
2. GitHub → Settings → Secrets and variables → Actions. Crear CLIPSTUDIO_KEYSTORE_B64 (base64 del archivo; macOS: `base64 -i clipstudio-release.p12 | pbcopy`), CLIPSTUDIO_KEYSTORE_PASSWORD, CLIPSTUDIO_KEY_ALIAS (clipstudio) y CLIPSTUDIO_KEY_PASSWORD (misma contraseña para PKCS12). No enviar por chat. Limpiar portapapeles.
3. Ejecutar manualmente el workflow ClipStudio Android. Este comprueba firma y crea ClipStudio-Release si los secretos están configurados.
4. Conservar el certificado público y copia segura de la clave. No desinstalar una versión anterior sin respaldar sus proyectos.

La clave aún no está configurada. No confundir debug con release permanente.

La aplicación incorpora un respaldo ZIP de proyectos y fuentes disponibles. Antes de una eventual reinstalación, exportarlo y comprobar que se puede abrir e importar; no confiar en el respaldo hasta validar el resultado.
