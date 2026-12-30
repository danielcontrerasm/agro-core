# Diseño de Harvest AI

**AgroCore y AgroVision · Pronóstico de cosecha y simulador · 29 de diciembre de 2026**

Harvest AI estima cuánto se cosechará en toda la finca durante cada una de siete semanas. El responsable de producción puede revisar los volúmenes previstos por cultivo y unidad al preparar el trabajo de corte. La primera cifra representa la semana completa en curso, incluso cuando ya se registraron cortes.

### Tres resultados con alcances distintos

| Vista | Datos y método | Pregunta que responde |
| --- | --- | --- |
| Pronóstico conectado | Registros de la finca, en la unidad elegida. Java selecciona un método por plazo. | ¿Qué cantidad semanal sugiere el historial disponible? |
| Probar CatBoost | Fincas ficticias, kg y modelos que el navegador carga al abrir la ventana. | ¿Cuánto cambia el error al incorporar siete variables? |
| Experimento S1 | Muestra de banano del Magdalena con magnitudes alteradas, en cajas por hectárea. | ¿Cómo se comportaron varios métodos al estimar la séptima semana en esa muestra? |

### Ejemplo del pronóstico conectado

Con cuatro semanas cerradas de 40, 80, 120 y 160 kg, la media es **100 kg por semana**. Al faltar historial para comparar métodos, el panel repite esa cifra en los siete plazos y avisa que todavía no hay validación histórica.

Si el miércoles ya se registraron 35 kg, el panel conserva la proyección de 100 kg para toda la semana. El lunes siguiente incorpora la semana recién cerrada. Las correcciones a semanas anteriores se reflejan al volver a consultar.

### Decisión de arquitectura

El [panel de cosecha](../harvest-management.md#harvest-ai) usa un cálculo local del servidor que puede operar con series cortas. El simulador permite contrastar modelos más exigentes sin enviar registros privados al paquete de demostración. Los resultados sintéticos sirven para revisar el funcionamiento y formular hipótesis. La precisión comercial debe medirse en cada finca.

El [servicio de pronóstico](../../src/main/java/com/yourco/agro/monitoring/HarvestForecastService.java) comprueba el acceso y agrupa los cortes. El [selector](../../src/main/java/com/yourco/agro/monitoring/HarvestForecaster.java) recibe los totales semanales y calcula los siete plazos. La [ventana de simulación](../../frontend/src/components/HarvestSimulationDialog.tsx) mantiene sus propias selecciones, independientes de la consulta conectada.

## Pronóstico de la finca conectada

En **Cosecha y producción → Harvest AI**, el usuario elige banano o plátano y una unidad. Los filtros del historial y del mapa no alteran la proyección de toda la finca. En demostración, el panel explica cómo conectarla y mantiene disponible el simulador.

### De los cortes a la serie semanal

1. La consulta de lectura **GET /api/v1/analytics/harvest-forecasts** requiere sesión, acceso a la finca y los parámetros farmId, crop y yieldUnit. Rechaza entradas inválidas con 400, falta de sesión con 401 y acceso a otra finca con 403.
2. El servidor toma hasta 104 semanas cerradas de lunes a domingo en hora de Colombia. Suma la cantidad cosechada de cada registro HARVEST por fecha efectiva. Excluye rechazos, estimaciones manuales y eventos antiguos HARVEST_EVENT.
3. Se conservan por separado g, kg, t, lb, cajas, racimos y unidades. Un cero registrado cuenta. Una semana sin registros corta la serie. Un solo corte ya hace que la semana cuente, aunque la carga esté incompleta.
4. Con menos de cuatro semanas consecutivas hasta el último domingo, la respuesta indica cuántas hay y devuelve una lista vacía. Con cuatro o más, devuelve siete semanas con fechas, cantidad, método, error y número de semanas de validación.

### Selección independiente para cada plazo

| Método en orden de desempate | Cálculo y disponibilidad |
| --- | --- |
| Media móvil | Media de los cuatro últimos totales. Se utiliza por defecto si faltan ocho resultados comparables. |
| Última semana | Repite el último total disponible para el plazo elegido. |
| Media estacional | Promedia cinco semanas centradas 52 semanas antes del objetivo. Participa desde 62 semanas de historial. |
| Vecinos cercanos | Busca las tres secuencias de cuatro semanas más parecidas y promedia sus resultados al mismo plazo. Requiere al menos ocho pares históricos al inicio de la evaluación. |

Gana el menor error absoluto medio (MAE) sobre los mismos objetivos conocidos. Para validar el primer plazo hacen falta 12 semanas y para el séptimo, 18. Se comparan entre 8 y 50 resultados. Sin validación, el error queda vacío y el conteo vale cero.

## Simulador de CatBoost

**Cosecha y producción → Harvest AI → Probar CatBoost** abre una ventana en modo demostración o con la finca conectada. El navegador carga los modelos y series ficticias al abrirla. Calcula las estimaciones localmente, sin consultar la API agrícola ni guardar cortes.

### Recorrido y lectura de resultados

1. Seleccionar **V1 vs. V2** para comparar los mismos resultados observados, o **Original** para explorar la primera serie sintética. Elegir cultivo, finca de prueba y domingo de cierre.
2. Desplegar las variables de V2 para ver las condiciones conocidas al cierre. Leer las siete filas desde el lunes siguiente y comparar los kg estimados con los kg observados en la simulación.
3. Abrir **Comparar resultados en las cuatro fincas** y elegir MAE o WAPE. Este resumen depende del cultivo y de la métrica. Cambiar la fecha o la finca solo modifica el ejemplo seleccionado.

### Ejemplo reproducible del escenario comparativo

**Banano · SIM-B17 · Cierre del 9 de noviembre de 2025.** Las cifras provienen de las [predicciones de referencia](../../frontend/src/lib/harvestComparisonParity.test.json) y de la [serie sintética](../../frontend/src/lib/harvestComparison.json). Todas las cantidades están expresadas en kg.

| Semana de 2025 | V1 con historial | V2 con contexto | Observado |
| --- | ---: | ---: | ---: |
| 10 al 16 nov | 671,43 | 716,38 | 718,08 |
| 17 al 23 nov | 682,11 | 724,85 | 714,92 |
| 24 al 30 nov | 688,98 | 701,10 | 817,44 |
| 1 al 7 dic | 776,50 | 761,70 | 827,20 |
| 8 al 14 dic | 781,24 | 738,75 | 814,50 |
| 15 al 21 dic | 726,51 | 675,53 | 847,83 |
| 22 al 28 dic | 679,77 | 636,60 | 848,93 |

En este cierre gana V1 con MAE de **83,19 kg** y WAPE de **10,42 %**. V2 obtiene 93,41 kg y 11,70 %. Aunque V2 se acerca más en la primera semana, sus errores posteriores aumentan. Las métricas usan los valores sin redondear.

**Recuperación.** Si falla la carga, la ventana permite reintentar. Si no hay fechas disponibles, se informa en la propia ventana. El usuario puede recorrer los controles con el teclado y volver al botón de apertura al cerrar con Escape.

## Entrenamiento y comparación de versiones

Hay 20 fincas ficticias por cultivo y 208 semanas por finca de 2022 a 2025. Son 4.160 filas por cultivo. Las fincas 01 a 16 se destinan al ajuste y las 17 a 20 se reservan para la prueba. El simulador conserva 104 semanas de cada finca reservada y ofrece 46 domingos de cierre con siete observaciones posteriores completas.

### Qué conoce cada versión

**V1 reentrenada** usa 52 semanas de historia. Sus ocho entradas son el plazo de 1 a 7, los cuatro últimos totales, las medias de 4 y 8 semanas y el total de 52 semanas antes del objetivo. Las cantidades y el objetivo se dividen por el mayor valor entre 1 kg y la media de 13 semanas. El resultado se limita a un mínimo de cero y se devuelve en kg.

**V2** añade el valor al cierre y la media de cuatro semanas de cada una de las siete variables siguientes. En total son 22 entradas. La incidencia sanitaria es una variable sintética genérica. Nunca constituye una medición de Sigatoka negra.

| Grupo | Mediciones adicionales de V2 |
| --- | --- |
| Ambiente | Temperatura media en °C, lluvia acumulada en mm y humedad del suelo en %. |
| Manejo | Riego aplicado en mm y nitrógeno en kg de N por hectárea. |
| Cultivo | Edad media de los racimos en semanas e incidencia sanitaria en %. |

### Cómo se aísla el efecto del contexto

El [escenario Original](../../ml/harvest/SIMULACION.md) utiliza otra serie. Para la [comparación V1 vs. V2](../../ml/harvest/SIMULACION_V2.md) se reentrena V1 con las mismas cosechas de V2. Ambos regresores CatBoost usan 10.528 ejemplos por ajuste, 80 árboles, profundidad máxima 5, tasa de aprendizaje 0,09 y semilla 42. Las ventanas se superponen.

El último objetivo de ajuste pertenece a la semana del 4 de noviembre de 2024. Los objetivos de prueba corresponden a las 52 semanas ISO de 2025. Por cultivo se evalúan 208 cosechas a siete plazos, con 1.456 estimaciones por modelo. El cálculo de cada plazo solo recibe información disponible al cierre.

### Qué llega al navegador

El entrenamiento ocurre fuera de la aplicación. El paquete contiene los árboles numéricos, la escala, el sesgo y las series sintéticas reservadas. El [cálculo en el navegador](../../frontend/src/lib/harvestSimulation.ts) reproduce las predicciones de referencia. Las observaciones posteriores al domingo se utilizan para medir el error una vez calculados los siete pronósticos.

## Resultados y límites de uso

El **MAE** promedia las diferencias absolutas en la unidad de producción. El **WAPE** divide la suma de esas diferencias por la suma observada y la expresa en porcentaje. Con producción total cero, el simulador muestra «Sin base de cálculo». Menos error indica mejor ajuste.

### Comparación sintética de las cuatro fincas por cultivo

| Cultivo | MAE V1 | MAE V2 | WAPE V1 | WAPE V2 |
| --- | ---: | ---: | ---: | ---: |
| Banano | 268,90 kg | 213,93 kg | 11,04 % | 8,78 % |
| Plátano | 267,07 kg | 240,99 kg | 12,19 % | 11,00 % |

V2 reduce el WAPE frente a V1 reentrenada en 13 de 14 combinaciones de plazo y cultivo. En plátano a una semana gana V1. Entre cinco y siete semanas de plátano, la media estacional obtiene 11,57 % y mejora ambas versiones. El [resumen por plazo](../../frontend/src/lib/harvestValidation.json) permite revisar cada caso.

### Experimento colombiano de la séptima semana

El [estudio de Arrieta-Escobar y colaboradores](https://doi.org/10.3390/agriengineering8070289) aporta una [muestra S1](https://www.mdpi.com/article/10.3390/agriengineering8070289/s1) de nueve fincas de banano del Magdalena entre 2015 y 2018. Los autores cambiaron identificadores y alteraron las magnitudes. El [experimento de AgroCore](../../ml/harvest/README.md) documenta 1.881 filas y 468 objetivos de 2018 en cajas por hectárea a escala alterada.

| Referencia | Media de 4 semanas | Selector Java | Media estacional | CatBoost |
| --- | ---: | ---: | ---: | ---: |
| WAPE en S1 | 14,55 % | 10,33 % | 8,92 % | 8,27 % |

Son resultados exploratorios del proyecto. El artículo evaluó datos privados distintos. La comparación en S1 no permite estimar volúmenes comerciales ni validar plátano.

### Antes de cambiar el pronóstico operativo

Guardar cada pronóstico con su fecha de emisión y evaluar después del cierre. Comparar por finca, cultivo, unidad y plazo, con fechas reales de carga y corrección. Mantener el método actual si la mejora no se sostiene. Verificar [paridad numérica](../../frontend/src/lib/harvestSimulation.test.ts), [navegación y reintento](../../frontend/tests/harvest-forecast.spec.ts), [permisos y cálculo](../../src/test/java/com/yourco/agro/monitoring/) antes de sustituir el selector.
