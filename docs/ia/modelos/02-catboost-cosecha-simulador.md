# Modelo 2 · CatBoost de cosecha, versiones V1 y V2

| Ficha | |
| --- | --- |
| Módulo | Cosecha y producción → Harvest AI → **Probar CatBoost** |
| Predice | Kg cosechados por finca en cada una de las próximas siete semanas |
| Tipo | Regresión con árboles potenciados por gradiente |
| Datos | **Sintéticos.** 20 fincas ficticias por cultivo |
| Estado | Simulador. No lee ni modifica datos de la finca |
| Código | [synthetic.py](../../../ml/harvest/synthetic.py), [synthetic_v2.py](../../../ml/harvest/synthetic_v2.py), [harvestSimulation.ts](../../../frontend/src/lib/harvestSimulation.ts) |

## Para qué sirve

Responde una pregunta: ¿cuánto baja el error si, además del historial de cosecha, el
modelo conoce el clima, el riego, la fertilización, la edad de los racimos y la sanidad?
Sirve también para probar el flujo completo, del entrenamiento al cálculo en el navegador.

## Cómo funciona

CatBoost suma 80 árboles pequeños. Cada árbol hace hasta cinco preguntas del tipo «¿la
media de cuatro semanas supera 1,1?» y entrega una corrección. La suma de las
correcciones más un valor base es el pronóstico. Sus árboles son simétricos: todas las
ramas de un nivel hacen la misma pregunta.

| Versión | Entradas |
| --- | --- |
| V1 (8) | Plazo, los cuatro últimos totales, las medias de 4 y 8 semanas y el total de 52 semanas antes del objetivo |
| V2 (22) | Las 8 de V1, más el último valor y la media de 4 semanas de temperatura, lluvia, humedad del suelo, riego, nitrógeno, edad de racimos e incidencia sanitaria |

Los kg se dividen por la media de 13 semanas de cada finca. Así una finca de 400 kg y
otra de 4.000 kg enseñan el mismo patrón. El resultado se vuelve a expresar en kg y
nunca baja de cero.

## Cómo se entrenó

| Aspecto | Valor |
| --- | --- |
| Filas | 4.160 por cultivo: 20 fincas × 208 semanas, de 2022 a 2025 |
| Reparto | Fincas 01–16 para entrenar, 17–20 para probar |
| Ejemplos de entrenamiento | 10.528 por cultivo, con ventanas superpuestas |
| Último objetivo de entrenamiento | Semana del 4 de noviembre de 2024 |
| Prueba | Las 52 semanas de 2025: 208 objetivos por plazo, 1.456 pronósticos por cultivo |
| Hiperparámetros | 80 árboles, profundidad 5, tasa de aprendizaje 0,09, semilla 42 |

La prueba separa fincas y fechas a la vez, así que el modelo no vio ni la finca ni el
año que se evalúan. V1 se reentrenó con las mismas cosechas de V2. La única diferencia
entre ambas son las entradas.

## Métricas

| Cultivo | Método | MAE | WAPE |
| --- | --- | ---: | ---: |
| Banano | V1 reentrenada | 268,90 kg | 11,04 % |
| Banano | **V2** | **213,93 kg** | **8,78 %** |
| Banano | Promedio estacional | 324,72 kg | 13,33 % |
| Plátano | V1 reentrenada | 267,07 kg | 12,19 % |
| Plátano | **V2** | **240,99 kg** | **11,00 %** |
| Plátano | Promedio estacional | 253,56 kg | 11,57 % |

| Plazo en semanas | Banano V1 | Banano V2 | Plátano V1 | Plátano V2 |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 6,23 % | 5,68 % | 8,02 % | 8,17 % |
| 4 | 12,14 % | 9,89 % | 12,82 % | 11,15 % |
| 7 | 13,81 % | 10,04 % | 14,41 % | 13,20 % |

- V2 reduce el MAE un 20 % en banano y un 10 % en plátano, y gana en 13 de 14
  combinaciones de cultivo y plazo.
- El error crece con el plazo: la semana 7 es más difícil que la 1.
- En plátano, de la semana 5 a la 7, gana el promedio estacional.
- El promedio no garantiza cada caso. En SIM-B17, con cierre del 9 de noviembre de
  2025, V1 falla 83,19 kg de media y V2 falla 93,41 kg.

La opción **Original** del simulador usa otra serie, solo con historial. Allí el WAPE va
de 4,62 % a 6,56 % en banano y de 7,06 % a 11,37 % en plátano. No se debe comparar con la
tabla anterior, porque cambian los datos.

## Qué aporta a la aplicación

- Una demostración interactiva de pronóstico, error y valor de medir más variables.
- Una lista concreta de lo que conviene registrar en la finca.
- **No aporta cifras al pronóstico operativo, a las alertas ni a las recomendaciones.**

## Límites y siguiente paso

El generador fabricó la relación entre clima, manejo y cosecha. Que V2 la encuentre
demuestra que el método funciona, no que el riego o el nitrógeno tengan ese efecto en
una finca. Para un modelo real hacen falta 52 semanas consecutivas por finca, más
semanas posteriores para medir, y esas mismas variables con su fecha de carga.

Detalle técnico: [V1 vs. V2](../../../ml/harvest/SIMULACION_V2.md) ·
[Escenario original](../../../ml/harvest/SIMULACION.md) · [Informe general](../informe-modelos-ia.md)
