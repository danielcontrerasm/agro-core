# Modelo 7 · Humedad del suelo a una semana

| Ficha | |
| --- | --- |
| Módulo | Riego → **Probar Water AI** |
| Predice | Humedad volumétrica del suelo (VWC, %) siete días después |
| Tipo | Regresión con LightGBM |
| Datos | **Reales.** Ensayo de banano Williams bajo cubierta en Varela, Magdalena, 2024 |
| Estado | Simulador experimental. No indica cuánto ni cuándo regar |
| Código | [moisture.py](../../../ml/water/moisture.py), [export_varela.py](../../../ml/water/export_varela.py), [waterSimulation.ts](../../../frontend/src/lib/waterSimulation.ts) |

## Para qué sirve

Permite repetir pronósticos del ensayo y compararlos con lo medido, o probar condiciones
propias. En **Simulación libre** se puede partir de la última lectura volumétrica vigente de
un sector.

## Cómo funciona

LightGBM suma 200 árboles de siete hojas. No estima la humedad completa, sino el **cambio**
de la semana, y lo suma a la lectura actual. Si no aprendiera nada, quedaría cerca de repetir
la lectura.

| Entrada | Unidad | Divisiones que la usan, de 1.200 |
| --- | --- | ---: |
| Humedad actual | % VWC | 501 |
| Cambio frente a la semana anterior | pp | 305 |
| Temperatura del suelo | °C | 171 |
| Lluvia semanal | mm | 92 |
| Déficit de presión de vapor (VPD) | kPa | 78 |
| Evapotranspiración de referencia (ET0) | mm/día | 53 |

El conteo sale del modelo publicado. Indica qué consulta más, no qué causa el cambio.

**Ejemplo.** Nodo 1, semana del 19 de agosto de 2024: lectura de 19,171 %, estimación de
**19,268 %** y medición posterior de 19,313 %. El modelo falla 0,045 pp y repetir la lectura
falla 0,142 pp.

## Cómo se entrenó

- 646 pares semanales de 26 nodos: 386 de entrenamiento, 130 de validación y 130 de prueba
  (desde el 19 de agosto). El modelo final se ajusta con los 516 primeros.
- 200 árboles, 7 hojas, tasa 0,03 y mínimo 20 ejemplos por hoja, fijados antes de evaluar.
- El nodo y el tratamiento se excluyen para que no los memorice.
- El riego aplicado queda fuera, porque su unidad y período no están confirmados.
- Una segunda prueba reserva nodos completos, para simular un sensor nuevo.

## Métricas

En puntos porcentuales de VWC:

| Método | MAE validación | MAE prueba | RMSE prueba | MAE nodos nuevos |
| --- | ---: | ---: | ---: | ---: |
| Repetir la lectura | 0,1026 | 0,1025 | 0,1381 | 0,1025 |
| Ridge | 0,0862 | 0,0967 | 0,1278 | 0,0969 |
| **LightGBM, el publicado** | **0,0773** | **0,0866** | **0,1145** | 0,0905 |
| XGBoost | 0,0812 | 0,0882 | 0,1187 | **0,0897** |
| Random Forest | 0,0793 | 0,0934 | 0,1255 | 0,0945 |

- Reduce el MAE un 15 % frente a repetir la lectura y gana en 79 de los 130 casos (61 %).
- La mejora absoluta es de **0,016 pp**, menor que la incertidumbre habitual de un sensor de
  campo. En la práctica no cambia una decisión de riego.
- El R² sería 0,9989, pero repetir la lectura ya obtiene 0,9984. Aquí un R² alto no demuestra
  nada, porque la humedad apenas cambia de una semana a otra.

El conteo de aciertos y los R² se calcularon para este informe con las 130 predicciones
publicadas en la aplicación.

## Qué aporta a la aplicación

- Una estimación con el cambio esperado y el aviso «Fuera del rango de entrenamiento».
- **No crea alertas ni recomendaciones** y no modifica la programación. Las alertas de riego
  comparan la lectura con el límite del sector.

## Límites y siguiente paso

Un sitio, una temporada y bajo cubierta. No vale para campo abierto ni plátano. Un modelo útil
necesita lecturas diarias o más frecuentes con lluvia, volumen de riego y drenaje, para
pronosticar de 24 a 72 horas.

Detalle técnico: [ml/water](../../../ml/water/README.md) ·
[Uso del simulador](../../water-management.md#water-ai) · [Informe general](../informe-modelos-ia.md)
