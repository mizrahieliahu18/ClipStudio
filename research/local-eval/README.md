# Comparación de traducción local, 16 dic 2026

**Resultado: ninguno de los candidatos supera la puerta de entrega. No APK.**
No se usó un servicio de inferencia externo ni una cuenta de IA, ni se cobraron
servicios de cómputo. Los pesos se descargaron en el entorno de desarrollo, no
en el dispositivo del propietario. El experimento remoto anterior se retira.

## Reproducibilidad
- llama.cpp Linux CPU b12977 (1579b0254), release oficial, SHA-256 del tar:
  59087e9af2e630a53bc41949c297b69a34d8c2b5aa6b60e1aa1fe11804d0a76b.
- Hy-MT3 1.8B Q4_K_M oficial:
  https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF
  SHA-256 bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942.
- Qwen3.5 4B Q4_K_M:
  https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF
  SHA-256 217002fa8008ef4fc6d548353a3aebef055a96e6ff8e0e2c0953ef8254a89c14.
- TranslateGemma 4B Q4_K_M, conversión textual de Menterium:
  https://huggingface.co/Menterium/translategemma-4b-it-GGUF
  SHA-256 e7d9523174272fca61264b339f06d10c6115426267bb0f752b0124084e487b8e.
  Términos Gemma: validar antes de distribución; no se redistribuyen pesos.
- Todos los SHA contrastados con metadata publicada y verificados sobre el
  archivo completo descargado. Runtime y pesos fuera de Git.
- CPU AMD EPYC, cuatro hilos, contexto 4096, una ranura, GPU deshabilitada.
  El servidor de inferencia escucha exclusivamente en loopback (127.0.0.1);
  no hay conexión a una API remota. Modo de salida Qwen sin razonamiento.
- Cinco grupos sintéticos inéditos, diez párrafos, puntuación y niqqud
  originales registrados; entrada normalizada sin marcas.
  Las referencias de sentido NO se incluyen en el prompt.
- Ejecutar `llama-server -m MODEL -c 4096 -t 4 -ngl 0 --host 127.0.0.1 --port 8080 --parallel 1`.
  Para Qwen añadir `--reasoning off`.
  Ejecutar `python3 compare.py --model MODEL --mode baseline|editorial|translategemma|pivot --output OUT.json`.
  Cada estrategia usa su instrucción y parámetros definidos en el script.
  Esto compara candidatos operativos completos, no un experimento de
  arquitectura controlado con todos los parámetros idénticos.

## Resultados de inferencia real
| Estrategia | Grupos completados | Controles superficiales íntegros | Mediana s / grupo |
| --- | ---: | ---: | ---: |
| Hy-MT3 1.8B directa | 5/5 | 4/5 | 5.67 |
| Qwen3.5 4B directa editorial | 5/5 | 4/5 | 13.89 |
| TranslateGemma 4B directa | 5/5 | 5/5 | 8.53 |
| Hy-MT3 1.8B vía inglés, dos inferencias | 5/5 | 5/5 | 9.61 |

Los tiempos son de escritorio CPU, no son proyección de velocidad/consumo
en Android. Los últimos casos de TranslateGemma y primeros del pivote
coincidieron temporalmente; las latencias son orientativas. No se midió RAM
pico, temperatura ni batería física. No se afirma que una variante con
5/5 superficial tenga mayor fidelidad; los casos siguientes refutan eso.

- Hy-MT3 1.8B: pierde contexto del evento y parentesco; confunde secular
  con lámpara apagada y obligación con impuestos; altera el sentido arameo.
- Qwen 4B: cambia llamar al hijo por leer al hijo, introduce errores de
  parentesco, reemplaza Hashkabá por Sheva Brachot, interpreta un modismo
  como cabeza y jefe; cifras escritas con letras, que no es cambio de
  valor pero incumple control conservador de cifras.
- TranslateGemma: inventa nacimiento y un nombre, cambia llamar por leer,
  deja caracteres cirílicos, altera Halajá y actores; incluso pasando
  todos los controles superficiales, no es admisible.
- Pivote Hy-MT3: errores en la interpretación al inglés (secular como
  ciego), y los transmite al español. No satisface el objetivo.
- Qwen y TranslateGemma también procesaron localmente tres párrafos del
  exporte privado del propietario. Qwen alteró modalidad, acción y
  metáfora; TranslateGemma agregó un diálogo inexistente e invirtió roles
  en la conclusión. Se rechazan. No se guarda el manuscrito ni sus
  traducciones en GitHub; solo esta constatación general.

Las salidas sintéticas íntegras están en los cuatro JSON. Ninguna prueba
sustituye revisión editorial humana. No se cambió el código Android ni
fue necesario pedir una descarga al propietario.

## Siguiente condición de trabajo
No repetir el mismo experimento de prompts ni entregar una APK sin
demostrar primero avances en fidelidad y velocidad. Investigar adaptación
de dominio con material bilingüe autorizado (con conjunto reservado y
sin entrenar sobre el propio examen) y aceleración Android del motor
que resulte seleccionado; ninguna de las dos se ha implementado o
certificado. No activar servicios de inferencia de terceros ni usar
cuotas de pago para solucionar el bloqueo. Conservar el piloto y sus datos.
