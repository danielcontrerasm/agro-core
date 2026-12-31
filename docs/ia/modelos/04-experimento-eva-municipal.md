# Modelo 4 · Rendimiento municipal anual (EVA)

| Ficha | |
| --- | --- |
| Módulo | Ninguno. Es un experimento de respaldo para Cosecha |
| Predice | Rendimiento del año siguiente por municipio, en t/ha |
| Tipo | Regresión tabular: CatBoost, XGBoost y Random Forest |
| Datos | Oficiales. Evaluaciones Agropecuarias de MinAgricultura y UPRA, 2007–2025 |
| Estado | **Descartado.** Ningún modelo superó a repetir el año anterior |
| Código | [municipal.py](../../../ml/harvest/municipal.py) |

## Para qué sirve

Comprobó si las estadísticas municipales abiertas bastaban para pronosticar cosecha sin
esperar datos de la finca. La respuesta fue no, y evitó construir un módulo sobre ellas.

## Cómo funciona

Cada ejemplo es un municipio, un cultivo y un año. Las entradas son el rendimiento de los
tres años previos, el área cosechada, la relación entre área sembrada y cosechada, los
sistemas productivos, la mediana del departamento, los años con registro y la fuente.

## Cómo se entrenó

- El rendimiento se recalcula como producción entre área cosechada.
- Cada año evaluado entrena solo con los años anteriores: 2024 valida y 2025 prueba.
- 300 árboles, profundidad 5 y tasa 0,05 en CatBoost y XGBoost, que aquí minimizan el error
  absoluto. Random Forest usa 300 árboles y mínimo cinco ejemplos por hoja.

## Métricas

MAE en t/ha. Menos es mejor.

| Método | Banano 2024 | Banano 2025 | Plátano 2024 | Plátano 2025 |
| --- | ---: | ---: | ---: | ---: |
| **Repetir el año anterior** | **0,547** | **0,573** | **0,385** | **0,475** |
| CatBoost | 0,798 | 0,910 | 0,504 | 0,600 |
| XGBoost | 0,900 | 0,952 | 0,532 | 0,612 |
| Random Forest | 1,282 | 1,220 | 0,853 | 0,794 |
| Media de tres años | 1,353 | 1,134 | 0,899 | 0,821 |
| Mediana del departamento | 3,814 | 3,929 | 2,576 | 2,656 |
| Municipios evaluados | 274 | 285 | 797 | 808 |

En banano 2025, CatBoost falla un 59 % más que repetir el dato anterior. La causa está en
la etiqueta: la EVA repite **exactamente** el rendimiento del año previo en el 68 % de los
municipios con banano y el 70 % con plátano en 2025. En 2024 fueron el 84 % y el 87 %. El
modelo aprende esa repetición, no la respuesta del cultivo.

## Qué aporta a la aplicación

Nada en pantalla. Deja una conclusión útil: la EVA sirve como referencia regional, no como
etiqueta para entrenar el pronóstico de una finca. No conviene afinar más este modelo.

Detalle técnico: [ml/harvest](../../../ml/harvest/README.md#rendimiento-municipal-anual--eva-20072025) ·
[Informe general](../informe-modelos-ia.md)
