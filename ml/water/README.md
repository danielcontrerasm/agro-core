# Water AI · Humedad del suelo a una semana

[`moisture.py`](moisture.py) compara pronósticos de la humedad volumétrica
calibrada (VWC, en %) del mismo nodo siete días después. Lee
`pares_agua_1_semana.csv` del paquete AgroCore-Datos-CO. La tabla proviene del
ensayo de riego en banano Williams de Varela, Magdalena: Beltran (2026),
*Banana responses to irrigation deficit under controlled conditions*,
[Mendeley Data](https://doi.org/10.17632/wmb385343f.1), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
La demostración incluye 130 ejemplos de prueba adaptados a pares semanales.

## Ejecución

Desde la raíz del repositorio, con Python 3.9–3.12. Las pruebas unitarias usan
solo la biblioteca estándar.

```sh
python3 -B -m unittest discover -s ml/water -v
workdir=$(mktemp -d)
python3 -m venv "$workdir/venv"
source "$workdir/venv/bin/activate"
python -m pip install -r ml/water/requirements.txt
# En macOS, XGBoost y LightGBM pueden usar el runtime OpenMP incluido en scikit-learn.
omp_dir=$(python -c 'import sysconfig; print(sysconfig.get_path("purelib") + "/sklearn/.dylibs")')
DYLD_LIBRARY_PATH="$omp_dir" python -B -W ignore ml/water/moisture.py ruta/pares_agua_1_semana.csv
```

## Regenerar el modelo del navegador

En el mismo entorno, ejecuta el [exportador](export_varela.py) con el CSV
original de `AgroCore-Datos-CO/water`. Antes de procesarlo, comprueba su
SHA-256 contra la huella del paquete público. Un archivo distinto se rechaza
para evitar publicar datos privados con la aplicación.

```sh
DYLD_LIBRARY_PATH="$omp_dir" python -B ml/water/export_varela.py ruta/pares_agua_1_semana.csv
python -B -m unittest discover -s ml/water -v
```

- `frontend/src/lib/waterVarela.json` contiene los 200 árboles LightGBM sin
  riego planificado, los rangos de las 516 filas de ajuste y los ejemplos
  de las cinco semanas de prueba. Las entradas, en orden, son VWC (%),
  temperatura del suelo (°C), ET0 (mm/día), VPD (kPa), lluvia semanal (mm)
  y cambio previo de VWC (pp). Los faltantes se representan con `null`.
  Se suma el cambio estimado por los árboles a la VWC actual.
- `frontend/src/lib/waterParity.test.json` permite comprobar las 130
  predicciones contra LightGBM y repetir la comparación dejando ausentes
  las últimas cuatro entradas. La tabla de resultados se refiere a las
  mediciones originales.

## Datos y evaluación

- 646 pares de 26 nodos y 25 semanas, del 1 de abril al 16 de septiembre de
  2024. Se usa la partición del paquete: 386 de entrenamiento (hasta el 8 de
  julio), 130 de validación y 130 de prueba (desde el 19 de agosto).
- Se rechazan pares duplicados, horizontes distintos de una semana y humedades
  ausentes. ET0, VPD y lluvia ausentes quedan como `NaN`; Ridge los imputa con
  la mediana del entrenamiento.
- Las entradas son la humedad y la temperatura del suelo de la semana, ET0, VPD,
  lluvia y el cambio de humedad frente a la semana anterior del mismo nodo. Se
  excluyen el nodo y el tratamiento para no aprenderlos como atajo. Una segunda
  variante añade el porcentaje de riego planificado del tratamiento.
- El riego aplicado queda fuera: el paquete advierte valores de hasta 623,8 mm
  en una semana con unidad y período sin confirmar.
- Los modelos aprenden el cambio semanal y lo suman a la lectura actual.
  La prueba reentrena con entrenamiento y validación. Los hiperparámetros se
  fijaron antes de evaluar.
- **Nodos nuevos.** Cinco grupos de nodos. Cada grupo se pronostica en las
  semanas de prueba con un modelo ajustado en las semanas previas de los otros
  nodos.

## Resultados

Dos ejecuciones locales con Python 3.9.6 en macOS ARM64 dieron las mismas
métricas. MAE en puntos porcentuales (pp) de VWC, sin riego planificado.

| Método | Validación | Prueba | RMSE prueba | Nodos nuevos |
| --- | ---: | ---: | ---: | ---: |
| Persistencia | 0,1026 | 0,1025 | 0,1381 | 0,1025 |
| Persistencia + cambio medio | 0,1027 | 0,1025 | 0,1381 | 0,1025 |
| Ridge | 0,0862 | 0,0967 | 0,1278 | 0,0969 |
| **LightGBM** | **0,0773** | **0,0866** | **0,1145** | 0,0905 |
| XGBoost | 0,0812 | 0,0882 | 0,1187 | **0,0897** |
| Random Forest | 0,0793 | 0,0934 | 0,1255 | 0,0945 |

Con el riego planificado los resultados casi no cambian: LightGBM obtiene
0,0867 en prueba y 0,0880 en nodos nuevos.

## Interpretación

- LightGBM reduce el error de la persistencia un 15 % en prueba y un 12 % en
  nodos nuevos. La persistencia con el cambio medio no mejora nada, así que la
  ganancia viene de las entradas y no de una tendencia de la temporada.
- La ganancia absoluta es de 0,016 pp. La humedad apenas cambió 0,10 pp por
  semana en este ensayo bajo cubierta plástica, con tratamientos controlados y
  lluvia efectiva casi nula. Una diferencia así está por debajo de la
  incertidumbre habitual de un sensor de humedad en campo.
- El resultado muestra que el procedimiento funciona, pero no sirve para
  programar riego ni para fijar dosis. Una sola finca y una temporada no
  permiten generalizar a campo abierto ni a plátano.
- Para un modelo útil se necesitan lecturas propias de campo abierto con la
  plantilla `captura_horaria_CO.csv`: humedad calibrada por profundidad,
  lluvia, volumen de riego y drenaje, con mediciones diarias o más frecuentes
  para pronósticos de 24–72 horas.
