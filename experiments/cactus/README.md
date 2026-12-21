# Prueba aislada de Cactus para Derashtudio

Fecha: 20 de diciembre de 2026, México.
Base inspeccionada: ClipStudio `a8e8ac8da97d4275091d3ac0ddc4a8814b415be1`.

Esta carpeta no modifica la aplicación Android ni sus modelos predeterminados. Contiene una prueba de escritorio Linux x86_64 con voz española sintética. No representa una clase grabada, una página editorial real ni una medición en teléfono.

## Qué se probó

- Cactus Python 4.4.0, motor 4.2.2, con revisiones y modelos fijados por el paquete.
- Whistle: dos frases sintetizadas con eSpeak, una general y otra con términos de Torá, más tres segundos de silencio. Cada configuración se ejecutó dos veces, sin red durante la inferencia.
- Needle 3: control positivo para abrir un documento y dos solicitudes fuera de su función, redacción y traducción de una frase hebrea sintética. Solo se inspeccionaron propuestas con `complete()`; no se ejecutaron acciones.
- Whisper.cpp v1.7.6 con el archivo exacto `ggml-large-v3-turbo-q5_0.bin` que selecciona la app. Su SHA-256 se verifica antes de ejecutarlo. Misma voz sintética, idioma español, cuatro hilos, muestreo greedy, supresión de tokens no verbales y tiempos por token. El caso de términos se ejecuta sin pista y con la pista española de `ClassLanguage.java`.

Los resultados crudos de Cactus están en `results.json`, y los de Whisper en `whisper-results.json`. Las frases de referencia están en `synthesize.py`. La frase hebrea de control es inventada exclusivamente para probar la capacidad de la API; no procede de ningún libro del usuario.

## Resultados de transcripción

| Muestra | Whistle sin palabras clave | Whistle con palabras clave | Whisper Turbo sin pista | Whisper Turbo con pista de la app |
| --- | --- | --- | --- | --- |
| Español general, 15 palabras | 3 errores / 15 (20.0 %) | No aplicado | 0 / 15 (0.0 %) | No aplicado |
| Español con términos de Torá, 26 palabras | 14 / 26 (53.8 %) | 15 / 26 (57.7 %) | 12 / 26 (46.2 %) | 11 / 26 (42.3 %) |
| Silencio, 3 segundos | Texto vacío | No aplicado | «Gracias.» | No aplicado |

Los errores de Whistle coinciden entre sus dos pasadas. Son conteos WER sobre estas dos muestras; no porcentajes de exactitud global del modelo. La lista corta de palabras clave de Whistle y la pista completa de la app para Whisper son mecanismos distintos, ambos registrados en los scripts y resultados.

**Decisión provisional:** conservar los motores actuales. Whistle no mostró una mejora de fidelidad en estas muestras y no incluye hebreo de fábrica. Needle no cubre redacción ni traducción. Los dos reconocedores cometieron errores con los términos especializados, por lo que este ensayo tampoco certifica a Whisper para publicar una transcripción sin revisión.

## Interpretación

Needle 3 propone correctamente abrir «Clase de Shabat», pero devuelve listas vacías de acciones para redactar y traducir. Su campo `reasoning` no es una redacción editorial. Esto coincide con el contrato de su API, orientada a herramientas sin respuesta libre de respaldo. No se ha medido una traducción producida por Needle porque no ofrece esa función.

Whistle admite de fábrica `en`, `de`, `fr`, `es`, `it`, `nl`, `pl`. Hebreo no figura entre ellos. En la muestra de términos, añadir palabras clave no resuelve las deformaciones. Whistle devuelve texto vacío ante el silencio en ambas pasadas. El control de Whisper CLI, en cambio, produjo «Gracias.» sin habla. Este resultado corresponde a la llamada aislada al motor y no demuestra el comportamiento de todos los filtros y etapas de la aplicación Android. Conviene conservar este caso para las pruebas con audio real.

Estos resultados son de **Whistle y Needle actuales**. No evalúan el antiguo Cactus Engine ejecutando Gemma, Qwen u otro modelo generativo. Tampoco prueban que un motor alternativo mejore por sí mismo la calidad del mismo modelo.

## Límites

La tasa de error de palabras (WER) usa minúsculas, elimina acentos y puntuación y aplica distancia de edición por palabras. No mide equivalencia semántica. La muestra es diminuta y su pronunciación sintética de términos hebreos no equivale a la pronunciación humana de una clase. Repetir una muestra comprueba estabilidad, no aumenta el tamaño del conjunto.

Los tiempos de Cactus incluyen la llamada a la API, con el modelo previamente cargado; Whisper CLI vuelve a cargar el modelo en cada proceso. **No comparar esos tiempos como velocidad relativa**. No hay comparación de batería, temperatura ni RAM entre motores. `ru_maxrss` registra el máximo del proceso Python en Linux, no la RAM propia del modelo ni la PSS de Android.

La capacidad de Android, el manejo de clases largas y la calidad con audio real siguen pendientes. No se generó un APK ni se sustituyeron Whisper, Gemma o Qwen.

## Reproducir

Desde la raíz del repositorio, con Python 3.12 y FFmpeg disponibles:

```sh
python3 -m venv experiments/cactus/.venv
experiments/cactus/.venv/bin/pip install -r experiments/cactus/requirements.txt
export CACTUS_TELEMETRY=0 DO_NOT_TRACK=1
experiments/cactus/.venv/bin/cactus fetch
experiments/cactus/.venv/bin/cactus download whistle --out experiments/cactus/assets
experiments/cactus/.venv/bin/cactus download needle3 --out experiments/cactus/assets
experiments/cactus/.venv/bin/python experiments/cactus/synthesize.py
experiments/cactus/.venv/bin/python experiments/cactus/probe.py --assets experiments/cactus/assets
```

Las descargas iniciales requieren conexión. El script de inferencia fija `HF_HUB_OFFLINE=1`. No se usa ninguna API generativa de pago ni entrenamiento alojado.

Para repetir la referencia de Whisper: compilar `whisper-cli` de `ggml-org/whisper.cpp` en la etiqueta `v1.7.6`, descargar el modelo fijado en `WhisperEngine.java` y ejecutar:

```sh
experiments/cactus/.venv/bin/python experiments/cactus/whisper_probe.py \
  --cli /ruta/a/whisper-cli --model /ruta/a/ggml-large-v3-turbo-q5_0.bin
```

La compilación de referencia usó CPU x86_64, AVX2/FMA/F16C, OpenMP desactivado y cuatro hilos. No es una compilación Android. El entorno Python completo está registrado en `environment.txt`.

## Fuentes

- [Contrato actual de la API Cactus](https://github.com/cactus-compute/cactus/blob/main/llms.txt).
- [Whistle e idiomas publicados](https://www.cactuscompute.com/blog/whistle).
- [Documentación versionada del motor anterior](https://docs.cactuscompute.com/latest/docs/quickstart/). Sus instrucciones no deben mezclarse con las APIs actuales de Needle.
