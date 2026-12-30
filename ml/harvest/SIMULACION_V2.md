# Harvest AI V2 · Comparación con datos sintéticos

En **Cosecha y producción → Harvest AI → Probar CatBoost**, el escenario
**V1 vs. V2** compara dos modelos sobre las mismas siete cosechas. Elige
banano o plátano, una de las cuatro fincas de prueba y un domingo de corte.
Despliega las variables para ver las mediciones que conocía V2 al cierre.
La tabla semanal y sus errores cambian con la selección. El resumen de las
cuatro fincas solo cambia con el cultivo o la métrica elegida.

El escenario **Original** conserva las cosechas y los modelos del primer
simulador. La simulación se ejecuta en el navegador y está separada de los
registros y el pronóstico operativo. Las relaciones entre las variables y las
cosechas son supuestos del generador. Estos resultados no validan el desempeño
en campo ni establecen efectos reales del riego o la fertilización.

## Qué se comparó

El primer generador solo contenía variaciones de producción. El nuevo escenario
toma esas mismas series como producción potencial y simula efectos diferidos.
Por eso cambian las cantidades observadas aunque coincidan finca y fecha.
Para aislar el aporte de la información adicional, los modelos se evaluaron
sobre los **mismos objetivos del escenario nuevo**.

| Modelo en comparison.csv | Entrenamiento y entradas |
| --- | --- |
| original_v1 | Pesos originales de V1, sin actualizar. Recibe el historial de kg del escenario nuevo. |
| refit_v1 | Misma receta de V1, entrenada de nuevo con los kg del escenario nuevo. Usa ocho entradas de producción y horizonte. |
| v2 | Mismos ejemplos, semillas e hiperparámetros que refit_v1. Añade 14 entradas, una observación reciente y una media de cuatro semanas para cada variable. |
| mean_4w | Media de los últimos cuatro totales semanales al cierre. |
| seasonal_5w | Media de cinco semanas centradas 52 semanas antes del objetivo. |

La interfaz compara **refit_v1** con **v2**. Restar las cifras de la antigua
simulación de las de V2 mezclaría el cambio de datos con el cambio de modelo.
En el CSV, una reducción de WAPE positiva favorece a V2 frente a refit_v1.

## Datos y fechas

Dos archivos UTF-8 con separador coma, `banano.csv` y `platano.csv`, contienen
4.160 filas cada uno. Cada fila corresponde a una finca ficticia y una semana
de lunes a domingo, desde 2022-S01 hasta 2025-S52. La clave es `farm_id` y
`week_start` (lunes ISO). Se guardan `crop`, `source=synthetic`, grupo de
finca `split` y cosecha semanal `harvested_kg` en kg, sin rechazo.

| Medición sintética semanal | Significado | Semanas anteriores que usa el generador para producir la cosecha |
| --- | --- | --- |
| temperature_c | Temperatura media en °C | 2 a 4 |
| rainfall_mm | Lluvia acumulada en mm | 2 a 4 |
| soil_moisture_pct | Humedad del suelo en % | 2 a 4 |
| irrigation_mm | Lámina de riego aplicada en mm | 2 a 4 |
| nitrogen_kg_ha | Nitrógeno aplicado en kg de N/ha, como indicador de fertilización | 4 a 6 |
| bunch_age_weeks | Edad media de racimos en semanas | 1 a 2 |
| disease_pct | Incidencia sanitaria en % | 1 a 3 |

Las primeras seis semanas conservan la cosecha potencial para iniciar la serie.
Después, `harvest_factor` en `synthetic_v2.py` modifica el potencial con esas
mediciones pasadas. Clima, humedad, riego, edad, nitrógeno e incidencia se
generan con una secuencia aleatoria distinta a la del potencial. Hay estacionalidad,
perturbaciones y ruido. El simulador supone registros completos disponibles al
cierre y no incluye pronósticos meteorológicos, dosis de otros nutrientes ni
diagnósticos sanitarios por enfermedad.

## Entrenamiento y prueba

- Por cultivo hay 16 fincas de ajuste (01–16) y cuatro reservadas (17–20).
  Cada ajuste usa 10.528 ejemplos derivados de ventanas superpuestas.
  Son regresores CatBoost de 80 árboles simétricos y profundidad máxima 5,
  con tasa de aprendizaje 0,09 y semilla 42.
- Se parte de 52 semanas de historial. Para horizonte h, las ocho entradas
  originales son h, los cuatro últimos totales de kg de más reciente a más
  antiguo, medias de 4 y 8 semanas y los kg de 52 semanas antes del objetivo.
  La escala de los kg y del objetivo es el máximo entre 1 y la media de 13
  semanas. V2 añade los siete valores de la semana de corte en el orden de la
  tabla y después sus siete medias de cuatro semanas, en unidades originales.
  Ningún modelo recibe observaciones posteriores a su corte.
- El último objetivo de ajuste corresponde a la semana del 4 de noviembre de
  2024. El primer origen de prueba es la del 11 de noviembre. Los objetivos
  de prueba abarcan de 2024-12-30 a 2025-12-22, las 52 semanas ISO de 2025.
  Cada plazo tiene 208 objetivos por cultivo. Hay 46 domingos por finca
  para los que las siete semanas completas caben en ese periodo.
- MAE es la media del error absoluto en kg. WAPE es la suma de los errores
  absolutos dividida por la suma de cosechas observadas, en porcentaje.
  Un WAPE menor indica menor error. El resumen agrupa 1.456 predicciones por
  cultivo y modelo. Los mismos 208 objetivos se pronostican a siete plazos
  distintos. No son observaciones independientes.

## Resultados en este escenario

| Cultivo | WAPE V1 original | WAPE V1 reentrenada | WAPE V2 | MAE V1 reentrenada | MAE V2 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Banano | 13,29 % | 11,04 % | 8,78 % | 268,90 kg | 213,93 kg |
| Plátano | 12,75 % | 12,19 % | 11,00 % | 267,07 kg | 240,99 kg |

| Plazo en semanas | Banano V1 reentrenada | Banano V2 | Plátano V1 reentrenada | Plátano V2 |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 6,23 % | 5,68 % | 8,02 % | 8,17 % |
| 2 | 8,44 % | 7,35 % | 10,29 % | 9,65 % |
| 3 | 10,67 % | 9,23 % | 11,83 % | 10,58 % |
| 4 | 12,14 % | 9,89 % | 12,82 % | 11,15 % |
| 5 | 12,69 % | 9,73 % | 13,88 % | 11,94 % |
| 6 | 13,31 % | 9,57 % | 14,07 % | 12,30 % |
| 7 | 13,81 % | 10,04 % | 14,41 % | 13,20 % |

V2 reduce el WAPE frente a V1 reentrenada en 13 de 14 combinaciones. Para
plátano a una semana gana V1 reentrenada. En plátano a cinco, seis y siete
semanas la referencia estacional obtiene 11,57 %, menos error que ambas.
La referencia estacional para banano obtiene 13,33 %. Estos resultados
corresponden a una simulación con semilla fija. Antes de cambiar el modelo
operativo hay que repetir la evaluación en fincas reales, incluyendo el
momento en que cada medición estuvo disponible.

## Reproducción

Desde la raíz del proyecto o del ZIP descomprimido, con Python 3.9–3.12 en
un entorno virtual y las versiones de `ml/harvest/requirements.txt` instaladas,
ejecuta los siguientes comandos.

```sh
python -B ml/harvest/synthetic.py
python -B ml/harvest/synthetic_v2.py
python -B ml/harvest/compare_versions.py
python -B ml/harvest/export_comparison.py
python -B -m unittest discover -s ml/harvest -v
```

El primer comando regenera V1. Omítelo si quieres conservar sus archivos
originales ya presentes. El segundo sobrescribe los CSV, modelos CBM y JSON,
`metrics.json` y `parity.json` en `build/harvest-synthetic-v2/`. El tercero
escribe `comparison.csv` en esa carpeta. El cuarto exporta las series de
prueba, árboles y referencias del navegador en `frontend/src/lib/`. La fecha
de ajuste y el identificador interno de CatBoost pueden variar entre ejecuciones.

Para verificar la interfaz desde el proyecto AgroCore con las dependencias
de frontend instaladas, ejecuta lo siguiente.

```sh
cd frontend
HARVEST_PARITY_FILE=../build/harvest-synthetic/parity.json \
HARVEST_COMPARISON_PARITY_FILE=../build/harvest-synthetic-v2/parity.json npm test
npm run build
npm run test:e2e -- tests/harvest-forecast.spec.ts
```

El exportador verifica que las series coincidan con las sintéticas generadas.
Nunca utilices este proceso de publicación de archivos del navegador para
datos privados de fincas.
