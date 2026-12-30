# Harvest AI · CatBoost con datos sintéticos

Esta guía describe la opción **Original** del simulador. El escenario
predeterminado se explica en [V1 vs. V2](SIMULACION_V2.md).

En **Cosecha y producción → Harvest AI → Probar CatBoost**, elige un cultivo,
una finca ficticia y el domingo de cierre. El simulador compara la estimación
en kg de cada una de las siete semanas siguientes con el total generado para
esa semana. Se puede usar en demostración y con una finca conectada. Al abrir
la ventana, el navegador carga los dos modelos y las series sintéticas de
prueba. La simulación no consulta la API, guarda cortes ni modifica el pronóstico
operativo de la finca.

**Uso previsto**. Probar el flujo de datos, la inferencia y la interfaz.
Todas las cifras son artificiales. La simulación no mide precisión en fincas
colombianas y no justifica decisiones de venta, transporte ni contratación.
El experimento con la muestra pública S1 de banano es independiente.

## Qué contiene cada CSV

Cada archivo contiene 4.160 filas, con 20 fincas y 208 semanas ISO por finca
desde 2022-S01 hasta 2025-S52. Los identificadores de banano van de SIM-B01 a
SIM-B20 y los de plátano de SIM-P01 a SIM-P20. El separador es la coma y el
punto indica decimales.

| Columna | Interpretación |
| --- | --- |
| farm_id | Identificador ficticio. El par finca y lunes es único en el archivo. |
| week_start | Lunes de la semana, en formato AAAA-MM-DD. |
| harvested_kg | Total cosechado semanal en kg, sin rechazo, con dos decimales como máximo. |
| split | Grupo de la finca. Las primeras 16 son train y las últimas cuatro son test. La fecha también determina si la fila se usa para ajustar o evaluar. |
| source | Siempre synthetic. |
| crop | banano o platano. |

Se simulan un nivel distinto por finca, ciclos de 52 y 26 semanas, una
tendencia, ruido correlacionado y caídas ocasionales. Los parámetros de los dos
cultivos son supuestos de prueba. Esta estacionalidad regular favorece a los
métodos que consultan el año anterior. No se simulan demoras de carga, huecos
de medición, cambios de unidad ni modificaciones del área.

## Entrenamiento y validación

Se ajusta un regresor CatBoost por cultivo con 80 árboles simétricos,
profundidad máxima 5 y semilla 42. Cada modelo usa 10.528 ejemplos derivados de
las 16 fincas de ajuste. Las filas se reutilizan en ventanas superpuestas.
Los identificadores de finca no participan en el cálculo.

- En cada cierre t se usan las últimas 52 semanas completas de una finca.
  Para cada horizonte h de 1 a 7, las ocho entradas en orden son h, las
  cantidades de t a t−3, las medias de 4 y 8 semanas y la cantidad de t+h−52.
  Las siete entradas de producción y el objetivo t+h se dividen por el mayor
  entre 1 kg y la media de las últimas 13 semanas. La predicción se limita
  inferiormente a cero y vuelve a expresarse en kg.
- El último objetivo de ajuste corresponde al lunes 4 de noviembre de 2024.
  La primera semana de origen para la evaluación empieza el 11 de noviembre.
  Las cuatro fincas de prueba por cultivo quedan fuera del ajuste. Se evalúan
  52 objetivos por finca y horizonte, del 30 de diciembre de 2024 al 22 de
  diciembre de 2025. Son 208 casos por horizonte y cultivo.
- La interfaz solo muestra los 46 cierres por finca cuyos **siete** objetivos
  pertenecen a esas 52 semanas. Sus métricas resumen la selección actual.
  El informe agregado compara cada horizonte en todas las fincas de prueba.
- MAE es el promedio del error absoluto en kg. WAPE es la suma de errores
  absolutos dividida por la suma observada, en porcentaje. Si la suma es cero
  se informa como ausente. Menor error es mejor.

| Horizonte | Banano MAE (kg) | Banano WAPE | Plátano MAE (kg) | Plátano WAPE |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 122,02 | 4,62 % | 166,47 | 7,06 % |
| 2 | 138,87 | 5,25 % | 195,14 | 8,28 % |
| 3 | 163,18 | 6,17 % | 219,00 | 9,29 % |
| 4 | 171,84 | 6,50 % | 226,38 | 9,60 % |
| 5 | 173,53 | 6,56 % | 234,48 | 9,95 % |
| 6 | 172,24 | 6,52 % | 247,70 | 10,51 % |
| 7 | 170,18 | 6,44 % | 268,00 | 11,37 % |

CatBoost supera la media de las últimas cuatro semanas en los siete horizontes.
El promedio estacional de las cinco semanas centradas 52 semanas antes del
objetivo obtiene un WAPE de 6,15 % para banano y 8,32 % para plátano. Supera a
CatBoost desde la tercera semana. Por eso se conservan las referencias para
compararlas de nuevo cuando haya registros de campo.

## Cómo repetir el experimento

Desde la raíz del proyecto, con un entorno Python 3.9–3.12 activo y las
dependencias de frontend instaladas, ejecuta los siguientes comandos.

```sh
python -m pip install -r ml/harvest/requirements.txt
python -B ml/harvest/synthetic.py
python -B ml/harvest/export_simulation.py
python -B -m unittest discover -s ml/harvest -v
cd frontend
HARVEST_PARITY_FILE=../build/harvest-synthetic/parity.json npm test
npm run build
```

El generador sobrescribe los archivos de `build/harvest-synthetic/`. Guarda
los CSV, los modelos nativos CBM y JSON, las métricas por horizonte
(`metrics.json`) y las 368 ventanas de referencia (`parity.json`).
Para repetir solo el entrenamiento desde el paquete ZIP, descomprime el
paquete y ejecuta los dos primeros comandos desde su raíz.

El exportador escribe `harvestSynthetic.json` y `harvestParity.test.json` en
`frontend/src/lib/`. El primero conserva los árboles numéricos, el sesgo,
la escala y las últimas 104 semanas de las ocho fincas de prueba. El segundo
contiene los cierres inicial y final de cada finca para la prueba habitual.
La variable HARVEST_PARITY_FILE amplía la comprobación a las 2.576 predicciones
del simulador. Los metadatos de fecha e identificador de entrenamiento del
CBM pueden cambiar al regenerar los modelos.

## Paso a datos reales

Usar un flujo de datos privado separado del exportador del simulador. Registrar
por finca, cultivo y unidad el total semanal, fecha de disponibilidad y
correcciones. Diferenciar una cosecha cero de una semana sin carga. Estos
predictores requieren 52 semanas consecutivas por serie, además de semanas
posteriores para medir el error. Reservar fincas y periodos completos,
comparar con los métodos locales por horizonte y validar con los responsables
de campo antes de activar un modelo operativo. No mezclar estas filas ficticias
con la evaluación de datos reales.
