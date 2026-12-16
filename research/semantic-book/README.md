# Dera — laboratorio semántico exclusivamente local

Decisión del propietario: ninguna dependencia de servicios externos de IA, cuentas, claves, cuotas o pagos. El experimento remoto anterior se retira y no forma parte del APK. El código pipeline.py es un prototipo independiente que recibe funciones de traducción y revisión; no incluye transporte de red ni integración Android. Sus pruebas unitarias son simuladas, no evidencia de calidad.

El siguiente laboratorio está en ../local-eval. La condición para un APK es una mejora de fidelidad real frente al piloto 0.6, con rendimiento razonable, verificación de firma y compatibilidad Android. No se debe pedir al propietario instalar ni descargar pesos nuevos mientras esa condición no se haya satisfecho. El código de la aplicación, modelo asociado al progreso y firma permanecen sin cambios.

Se permite descargar pesos abiertos para evaluación en el entorno de desarrollo, ejecutar inferencia local y documentar los resultados con casos sintéticos; no enviar manuscritos a ningún proveedor de IA ni almacenar sus textos en GitHub.
