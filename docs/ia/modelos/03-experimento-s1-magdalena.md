# Modelo 3 · Comparación a siete semanas en fincas del Magdalena (S1)

| Ficha | |
| --- | --- |
| Módulo | Ninguno. Es un experimento de respaldo para Cosecha |
| Predice | Rendimiento de una semana concreta, siete semanas después, en cajas/ha |
| Tipo | Regresión sobre series temporales: CatBoost, XGBoost y Random Forest |
| Datos | **Reales, con la magnitud alterada.** Nueve fincas de banano, 2015–2018 |
| Estado | Experimento. Los modelos se descartan al terminar |
| Código | [benchmark.py](../../../ml/harvest/benchmark.py) |

## Para qué sirve

Es la única comparación de cosecha del proyecto con fincas colombianas reales. Indica qué
método merece probarse en una finca y mide el selector operativo contra alternativas.

## Cómo funciona

Cada ejemplo reúne las cuatro últimas semanas, la época del año de la semana objetivo y
la finca. La época se codifica con seno y coseno para que la semana 52 quede cerca de la
1. La finca se codifica con nueve columnas de ceros y unos (*one-hot*).

| Modelo | Idea | Configuración |
| --- | --- | --- |
| CatBoost | Árboles en secuencia; cada uno corrige a los anteriores | 150 árboles, profundidad 5, tasa 0,05 |
| XGBoost | La misma idea con otra forma de construir y regularizar los árboles | 150 árboles, profundidad 5, tasa 0,05 |
| Random Forest | Árboles independientes que se promedian | 150 árboles, mínimo 5 ejemplos por hoja |

## Cómo se entrenó

- Fuente: [Arrieta-Escobar y colaboradores, 2026](https://doi.org/10.3390/agriengineering8070289),
  suplemento S1, 1.881 filas. Los autores cambiaron identidades y alteraron las magnitudes.
- 1.260 ejemplos de entrenamiento, con objetivos hasta la semana del 6 de noviembre de 2017.
- 63 ejemplos eliminados (*purga*), porque su resultado aún no se conocía al emitir el
  primer pronóstico de prueba.
- 468 ejemplos de prueba, todos de 2018 y de las mismas nueve fincas.
- Hiperparámetros fijados antes de mirar 2018 y semilla 42.

## Métricas

| Método | MAE, escala alterada | WAPE | Ajuste y predicción |
| --- | ---: | ---: | ---: |
| **CatBoost** | **3,3260** | **8,27 %** | 0,135 s |
| XGBoost | 3,4647 | 8,61 % | 0,050 s |
| Random Forest | 3,4905 | 8,68 % | 0,355 s |
| Promedio estacional de cinco semanas | 3,5883 | 8,92 % | Sin ajuste |
| Selector de AgroCore | 4,1566 | 10,33 % | Sin medición |
| Media de cuatro semanas | 5,8522 | 14,55 % | Sin ajuste |

CatBoost falla un 20 % menos que el selector, pero solo un 7 % menos que copiar la misma
época del año anterior. La estacionalidad explica casi toda la mejora.

## Qué aporta a la aplicación

Motivó una decisión que ya está en uso: el selector operativo incluye el **promedio
estacional** desde 62 semanas de historial. No aporta valores a pantallas ni alertas.

## Límites y siguiente paso

- Un solo año de prueba y las mismas fincas. No mide fincas nuevas.
- El promedio estacional y la duración de la validación se exploraron tras ver 2018, así
  que sus cifras son exploratorias.
- No incluye plátano ni permite estimar volúmenes comerciales.
- El siguiente paso es repetir la tabla con el historial semanal de una finca propia.

Detalle técnico: [ml/harvest](../../../ml/harvest/README.md) · [Informe general](../informe-modelos-ia.md)
