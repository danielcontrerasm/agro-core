# Harvest AI · Comparación a siete semanas

Para generar datos ficticios de banano y plátano y ejecutar el simulador
integrado, consulta la [comparación de V1 y V2](SIMULACION_V2.md) o el
[escenario original](SIMULACION.md).

Este experimento estima la productividad de **una semana concreta**, siete semanas
después de la última semana cerrada de cada finca. Se ejecuta por separado de
AgroCore. Solo lee la muestra pública, imprime JSON y descarta los modelos.

## Fuente y alcance

Arrieta-Escobar, Paternina-Arboleda, Vélez y García-Llinás, [AgriEngineering
8(7), 289 (2026)](https://doi.org/10.3390/agriengineering8070289), [suplemento
S1](https://www.mdpi.com/article/10.3390/agriengineering8070289/s1). El artículo
indica CC BY. El archivo `README_sample.md` describe el uso de la muestra para
reproducir el procedimiento y la confidencialidad de los datos originales. El
repositorio no redistribuye los datos.

Las 1.881 filas cubren nueve fincas de banano del Magdalena entre 2015 y 2018.
Los autores cambiaron las identidades y aplicaron un factor desconocido y ruido
a las magnitudes. El MAE se expresa en **cajas/ha en la escala alterada**.
Estos resultados no reproducen la serie privada de 2007–2018 ni permiten
estimar magnitudes comerciales, generalizar a otras fincas o validar plátano.

## Ejecución

Desde la raíz del repositorio, con Python 3.9–3.12 y un entorno temporal.
Las pruebas unitarias usan solo la biblioteca estándar y se pueden ejecutar sin red.

```sh
python3 -B -m unittest discover -s ml/harvest -v
workdir=$(mktemp -d)
python3 -m venv "$workdir/venv"
source "$workdir/venv/bin/activate"
python -m pip install -r ml/harvest/requirements.txt
curl -fL https://mdpi-res.com/agriengineering/agriengineering-08-00289/article_deploy/agriengineering-08-00289-s001.zip -o "$workdir/s1.zip"
if [ "$(uname -s)" = "Darwin" ]; then
  # En macOS, XGBoost puede usar el runtime OpenMP incluido en scikit-learn.
  omp_dir=$(python -c 'import sysconfig; print(sysconfig.get_path("purelib") + "/sklearn/.dylibs")')
  DYLD_LIBRARY_PATH="$omp_dir" python -B ml/harvest/benchmark.py "$workdir/s1.zip"
else
  python -B ml/harvest/benchmark.py "$workdir/s1.zip"
fi
```

Para incluir el pronóstico de la aplicación sobre los mismos 468 objetivos,
usa JDK 17 en `PATH` y `JAVA_HOME` y ejecuta desde el mismo entorno lo siguiente.

```sh
./gradlew classes
DYLD_LIBRARY_PATH="${omp_dir:-}" python -B ml/harvest/benchmark.py "$workdir/s1.zip" --backend
```

El programa valida el SHA-256 del ZIP original antes de abrirlo. Si el editor
publica otra versión, revisa el contenido y el protocolo antes de aceptar la nueva
huella. Solo se lee `banana_sample_desensitized.csv` (UTF-8, separado por comas).
Se usan `Farm` (A–I), `Year` y `Week` (año y semana ISO), y `Prod_real_Ha`
(rendimiento semanal finito y no negativo). Se rechazan claves finca-semana
duplicadas y se omiten ventanas incompletas. Un cero explícito es válido.

## Evaluación temporal

- Se forma una fila por finca y origen t. Las variables son los cuatro rendimientos
  de t−3 a t, la identidad codificada de la finca y la estacionalidad de la semana
  objetivo (seno y coseno). La referencia es la media simple de esas cuatro semanas.
- El objetivo es el rendimiento de t+7 en la misma finca. Se busca por fecha
  exacta, sin desplazar filas para rellenar semanas ausentes. De los 1.818 pares
  a siete semanas, se pierden 27 al exigir cuatro semanas de historia.
- Los 468 objetivos de 2018 se evalúan con las mismas nueve fincas. El primer
  origen de prueba es la semana del 13 de noviembre de 2017. Se purgan 63 ejemplos
  cuyos objetivos caen desde esa semana hasta el cierre de 2017. El entrenamiento
  usa 1.260 ejemplos con etiquetas hasta la semana del 6 de noviembre de 2017.
- Cada modelo se ajusta una sola vez con semilla 42 y un hilo. Cada nuevo origen
  utiliza lo observado hasta su cierre, suponiendo reportes semanales sin demora.
  Los hiperparámetros de los tres ensambles se fijaron antes de evaluar 2018.
- Como referencia estacional se promedian las observaciones de 50 a 54 semanas
  antes del objetivo. Con `--backend` se compila un adaptador temporal que entrega
  a [HarvestForecaster](../../src/main/java/com/yourco/agro/monitoring/HarvestForecaster.java)
  solo las últimas 104 semanas de cada finca hasta cada origen y recoge la séptima
  proyección. El cálculo se prueba en la escala de S1, sin consultar la base de datos.
  Se exploraron el promedio estacional y la duración de la validación tras observar
  los resultados de 2018. Sus métricas son exploratorias y requieren otra serie
  independiente para medir generalización.
- MAE es el promedio de errores absolutos. WAPE divide la suma de errores
  absolutos por la suma de valores observados absolutos y se expresa en porcentaje.
  Si el denominador es cero se devuelve `null`. El tiempo de ajuste y predicción
  excluye importaciones y preparación de datos.

## Resultados de referencia

Dos ejecuciones locales con Python 3.9.6 en macOS ARM64 dieron las mismas
métricas. Los tiempos de la segunda ejecución sirven para comparar el coste en
ese equipo.

| Método | MAE en escala alterada | WAPE | Ajuste y predicción |
| --- | ---: | ---: | ---: |
| Media de cuatro semanas | 5,8522 | 14,55 % | Sin ajuste |
| Media estacional de cinco semanas | 3,5883 | 8,92 % | Sin ajuste |
| Selector de AgroCore (Java) | 4,1566 | 10,33 % | Sin medición |
| CatBoost | 3,3260 | 8,27 % | 0,135 s |
| XGBoost | 3,4647 | 8,61 % | 0,050 s |
| Random Forest | 3,4905 | 8,68 % | 0,355 s |

CatBoost obtuvo el menor MAE en este corte temporal. La media estacional sola
superó al selector local en la muestra. El selector se conserva para evaluar
la estacionalidad de cada finca y poder operar con historiales cortos.
La diferencia entre
los tres modelos requiere más periodos de evaluación para juzgar su estabilidad.
Antes de usar un modelo en una finca se necesita medirlo con sus registros,
su unidad de producción y sus fechas reales de disponibilidad.

## Rendimiento municipal anual · EVA 2007–2025

[`municipal.py`](municipal.py) compara pronósticos del rendimiento del año
siguiente, en t/ha, para cada municipio con banano o plátano. Lee
`eva_municipal_2007_2025.csv` del paquete AgroCore-Datos-CO, que agrega la EVA
de MinAgricultura (2007–2018, [2pnw-mmge](https://www.datos.gov.co/d/2pnw-mmge))
y de UPRA (2019–2025, [uejq-wxrr](https://www.datos.gov.co/d/uejq-wxrr)) con
licencia CC BY-SA 4.0. El repositorio no redistribuye el archivo.

```sh
python3 -B -m unittest test_municipal -v
DYLD_LIBRARY_PATH="${omp_dir:-}" python -B ml/harvest/municipal.py ruta/eva_municipal_2007_2025.csv
```

- El rendimiento se recalcula como producción entre área cosechada. Se omiten
  las filas sin área cosechada y se rechazan duplicados y valores negativos.
- Cada ejemplo exige el año anterior del mismo municipio. Las entradas son los
  rendimientos de los tres años previos (los ausentes quedan como `NaN`), el
  área cosechada y la relación sembrada/cosechada del año previo, los sistemas
  productivos, la mediana del departamento en el año previo, los años con
  registro y la fuente del año objetivo.
- Cada año evaluado entrena con todos los objetivos anteriores: 2024 valida y
  2025 prueba el modelo reentrenado con 2024. Se supone que la EVA del año
  previo está publicada al emitir el pronóstico. Los hiperparámetros se fijaron
  antes de evaluar.

### Resultados

Una ejecución local con Python 3.9.6 en macOS ARM64. MAE en t/ha.

| Método | Banano 2024 | Banano 2025 | Plátano 2024 | Plátano 2025 |
| --- | ---: | ---: | ---: | ---: |
| Persistencia (año anterior) | **0,547** | **0,573** | **0,385** | **0,475** |
| CatBoost | 0,798 | 0,910 | 0,504 | 0,600 |
| XGBoost | 0,900 | 0,952 | 0,532 | 0,612 |
| Random Forest | 1,282 | 1,220 | 0,853 | 0,794 |
| Media de tres años | 1,353 | 1,134 | 0,899 | 0,821 |
| Mediana del departamento | 3,814 | 3,929 | 2,576 | 2,656 |
| Municipios evaluados | 274 | 285 | 797 | 808 |

Ningún modelo superó a la persistencia. La EVA repite exactamente el
rendimiento del año anterior en el 84 % y 68 % de los municipios con banano en
2024 y 2025, y en el 87 % y 70 % con plátano. Un modelo entrenado sobre estas
cifras aprende esa repetición, no la respuesta del cultivo. La EVA sirve como
referencia regional del rendimiento esperado, pero no como etiqueta para
pronosticar la cosecha de una finca. Para eso se necesitan registros semanales
propios con la plantilla `captura_semanal_CO.csv`.
