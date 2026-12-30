# Laboratorio | Una semana de cosecha y una decisión de seguimiento

Aquí practicarás dos decisiones. Primero, ¿qué método estima mejor los kilogramos de la próxima semana? Después, ¿qué bloques conviene visitar primero si solo puedes adelantar dos visitas? Un tercer ejercicio independiente explora qué cambia al variar el corte de un clasificador. Antes de ejecutar el programa, haz un cálculo a mano en cada ejercicio.

Los datos son **ficticios**. La recta simplifica el problema de Harvest AI para aprender regresión. En Sanidad AI simulamos la evaluación del piloto propuesto para Sigatoka negra. Las estimaciones de incidencia y las puntuaciones del ejercicio alternativo son inventadas. No entrenamos CatBoost ni un clasificador, y estos datos carecen de validación agronómica.

## Preparación

Necesitas Python 3.9 o posterior. Guarda los ocho archivos juntos. El programa lee cinco CSV locales, sin instalaciones adicionales, conexión de red ni acceso a Agro Core. En los CSV, la coma separa las columnas y el punto indica decimales.

Desde la carpeta de este documento, abre una terminal y ejecuta los siguientes comandos.

```sh
python3 --version
python3 -B laboratorio.py
python3 -B -m unittest discover -v
```

En Windows puedes sustituir `python3` por `py -3`. Si trabajas desde la raíz del repositorio, ejecuta primero `cd docs/curso-ml/laboratorio`.

## 1 · Cosecha | Pronosticar sin mirar el futuro

Abre [cosecha.csv](cosecha.csv). Cada fila representa una semana cerrada de la misma finca y cultivo. Suponemos que al cierre ya se conocen todos sus kilogramos. Las ocho semanas son consecutivas. Una semana ausente detiene el ejercicio y un cero explícito sí cuenta.

1. **Oculta las semanas 5 a 8.** Estás al final de la semana 4. El horizonte `h = 1` indica que debes estimar el total de la semana 5.
2. **Calcula la referencia.** La media móvil de cuatro semanas vale (40 + 80 + 120 + 160) / 4 = **100 kg**. Al avanzar una semana sale el dato más antiguo y entra el recién observado.
3. **Ajusta una recta.** Numera las semanas visibles del 1 al 4. La recta ŷ = b + m·x usa la posición x para estimar los kg. Aquí se suman 40 kg por semana, de modo que m = 40 y b = 0. Para x = 5 obtienes **200 kg**. Si los puntos se apartan de una recta, `extrapolar_recta` elige la pendiente m y el intercepto b que minimizan la suma de errores al cuadrado sobre esas cuatro semanas.
4. **Destapa la semana 5.** Se observaron 200 kg. Los errores absolutos son |200 − 100| = 100 kg y |200 − 200| = 0 kg.
5. **Avanza el corte.** Ajusta ambos métodos con las semanas 2 a 5 y estima la semana 6. Repite hasta la 8. En cada ajuste de la recta las cuatro posiciones se vuelven a numerar del 1 al 4. Compara tus cálculos con `evaluar_cosecha` en [laboratorio.py](laboratorio.py).

| Semana objetivo | Historia usada | Media, kg | Recta, kg | Observado, kg | Error absoluto de la media, kg | Error absoluto de la recta, kg |
| ---: | :---: | ---: | ---: | ---: | ---: | ---: |
| 5 | 1–4 | 100 | 200 | 200 | 100 | 0 |
| 6 | 2–5 | 140 | 240 | 240 | 100 | 0 |
| 7 | 3–6 | 180 | 280 | 120 | 60 | 160 |
| 8 | 4–7 | 180 | 160 | 240 | 60 | 80 |

**MAE** es el promedio de los errores absolutos. **WAPE** divide la suma de errores absolutos por la cantidad total observada y la expresa en porcentaje. Si esta cantidad es cero, WAPE queda indefinido.

| Método | Error absoluto total | MAE | WAPE |
| --- | ---: | ---: | ---: |
| Media móvil | 320 kg | 320 / 4 = 80 kg | 320 / 800 = 40 % |
| Regresión lineal | 240 kg | 240 / 4 = 60 kg | 240 / 800 = 30 % |

**Pregunta.** ¿Elegirías el mismo método si solo pudieras evaluar las semanas 7 y 8? ¿Qué riesgo corres al extrapolar una tendencia?

## 2 · Sanidad AI | Estimar incidencia y ordenar visitas

**Escenario del piloto propuesto.** La finca ficticia SIM-S01 cultiva banano. Al cerrar el domingo 6 de diciembre de 2026, el equipo prepara las visitas del 7 al 13 de diciembre en UTC. Puede adelantar dos visitas, de modo que K = 2. Todas las visitas programadas se mantienen. El objetivo de la regresión es el porcentaje de plantas con síntomas registrados como Sigatoka negra en la primera visita rutinaria válida de cada bloque.

### Paso 1 · Calcula la prioridad antes de ver el resultado

Abre [estimaciones.csv](estimaciones.csv) y filtra la columna `lunes` por `2026-12-07`. Suponemos que los cuatro bloques cuentan con planes semanales, cuatro semanas previas comparables, datos meteorológicos y umbral guardado al corte. V1 representa una estimación por historial y V2 añade contexto meteorológico. El CSV contiene sus salidas simuladas, listas para comparar.

En B2 la última visita registró 6 de 50 plantas, un 12 %. V2 estima 22 % para la próxima muestra. Al restar el umbral del plan, el **margen estimado** es 22 % − 15 % = **+7 puntos porcentuales (pp)**. El 22 % se refiere a la proporción de plantas que se espera observar con síntomas. No expresa la probabilidad de un diagnóstico.

| Bloque | Última incidencia | Umbral al cierre | V1 | V2 | Margen V2 | Orden V2 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| B1 | 4 % | 10 % | 5 % | 6 % | −4 pp | 4 |
| B2 | 12 % | 15 % | 14 % | 22 % | +7 pp | 1 |
| B3 | 13 % | 15 % | 16 % | 14 % | −1 pp | 3 |
| B4 | 8 % | 12 % | 11 % | 16 % | +4 pp | 2 |

Ordena de mayor a menor margen. Si hay empate, adelanta el vencimiento más próximo y luego el código de bloque menor. El programa usa aritmética decimal para que 12,1 − 10 y 22,1 − 20 empaten exactamente en 2,1 pp.

Los primeros K puestos forman el **top K**. K cuenta los cupos libres tras atender las visitas obligatorias. Si hay N bloques elegibles, exige un entero **1 ≤ K < N**. Con cuatro bloques, puedes comparar uno, dos o tres cupos. Repítelo con V1 y con la última incidencia. Compara también con la agenda, que ordena por vencimiento y código.

### Paso 2 · Revela las visitas

Abre [muestreos.csv](muestreos.csv). Conserva la primera visita de rutina de cada bloque desde el lunes a las 00:00 UTC hasta antes del siguiente lunes. Excluye anulaciones, seguimientos dirigidos a un foco y métodos incompatibles con M1. A igualdad de hora, elige el menor identificador. Comprueba por qué B2 usa el registro 11 en vez del 8, 9 o 10.

| Bloque | Afectadas / inspeccionadas | Incidencia observada | ¿Alcanzó su umbral? | Error absoluto V2 |
| --- | ---: | ---: | :---: | ---: |
| B1 | 3 / 50 | 6 % | No | 0 pp |
| B2 | 10 / 50 | 20 % | Sí | 2 pp |
| B3 | 6 / 50 | 12 % | No | 2 pp |
| B4 | 7 / 50 | 14 % | Sí | 2 pp |

En esta semana B2 presenta 20 % de incidencia observada. El error absoluto de V1 es |14 − 20| = 6 pp y el de V2 es |22 − 20| = 2 pp. Una observación igual al umbral también cuenta como cruce.

### Paso 3 · Compara con los mismos cupos

| Método | Dos primeras visitas | Cruces encontrados | Cruces fuera de los dos primeros puestos | MAE sobre los cuatro bloques |
| --- | --- | ---: | ---: | ---: |
| Agenda | B1, B3 | 0 de 2 | 2 | Sin estimación |
| Última incidencia | B3, B2 | 1 de 2 | 1 | 4,25 pp |
| V1 | B3, B2 | 1 de 2 | 1 | 3,50 pp |
| V2 | B2, B4 | 2 de 2 | 0 | 1,50 pp |

Estos resultados pertenecen a **una semana con cuatro bloques**. Para completar el escenario del documento de diseño `docs/ia/sanidad-ai-sigatoka-negra.md` inventamos los vencimientos, las estimaciones V1 y observaciones de B1, B3 y B4, y los registros auxiliares de muestreo. Los umbrales son ilustrativos. Una semana con alguna visita desconocida queda fuera de la comparación de prioridades, incluso cuando el dato ausente está fuera de los dos primeros puestos.

### Paso 4 · Cambia la pregunta y mira solo B2

Filtra ahora por B2. Cada lunes identifica la semana prevista al cierre del domingo anterior. Verifica estos datos ficticios del diseño y promedia los errores absolutos de cada columna.

| Semana de 2026 | V1 | V2 | Observada |
| --- | ---: | ---: | ---: |
| 26 oct | 8 % | 9 % | 10 % |
| 2 nov | 11 % | 12 % | 12 % |
| 9 nov | 14 % | 16 % | 16 % |
| 16 nov | 17 % | 15 % | 14 % |
| 23 nov | 14 % | 12 % | 10 % |
| 30 nov | 10 % | 11 % | 12 % |
| 7 dic | 14 % | 22 % | 20 % |

**Dato ausente.** La cobertura de B2 es de 7/7 semanas. Si falta la visita 11, se omite la comparación de prioridades del 7 de diciembre y se calcula el MAE de ambas versiones sobre las mismas seis semanas conocidas. Con cobertura 6/7, V1 obtiene 14 / 6 ≈ 2,33 pp y V2 obtiene 5 / 6 ≈ 0,83 pp. Con 0/7 se informa la cobertura y el MAE queda sin calcular.

**Pregunta.** ¿Por qué cambia el MAE de V2 entre las dos tablas? Si solo hubiera un cupo, ¿qué bloque elegiría cada alternativa y cuántos cruces encontraría?

## 3 · Alternativa didáctica de clasificación | De una visita futura a una etiqueta

Este ejercicio independiente queda fuera del piloto de Sanidad AI. Cambian los datos, la ventana temporal y el objetivo. Aquí practicamos cómo evaluar decisiones binarias a partir de puntuaciones inventadas.

En [cortes.csv](cortes.csv) cada fila es un caso en un instante t. La puntuación inventada p indica prioridad de revisión en una escala de 0 a 1. El campo `umbral_pct` conserva el umbral de incidencia vigente al corte. Usamos **20 %** como ejemplo de cálculo, sin recomendarlo para una finca. [visitas.csv](visitas.csv) contiene las observaciones posteriores. Todas las fechas y horas se interpretan en UTC.

1. **Construye la etiqueta y.** Busca la primera visita válida de la misma finca, bloque y problema en (t, t + 7 días]. Se excluye el instante t y se incluye el final del séptimo día. Descarta visitas anuladas y, ante un empate de hora, usa el menor identificador. Si no hay visita válida, y queda desconocida.
2. **Mide la incidencia** en esa visita. Divide plantas afectadas entre inspeccionadas y multiplica por 100. Si el resultado alcanza o supera el umbral del corte, y = 1. Si queda por debajo, y = 0. La severidad y el área afectada son medidas distintas.
3. **Comprueba los casos 1 a 3.** En B01, la visita del 2 de marzo ocurre antes que la del 5 aunque aparece después en el archivo. Sus 4 de 20 plantas dan 20 %, así que y = 1. En B02, la primera visita está anulada y la siguiente da 3 / 20 = 15 %, así que y = 0. En B03, la observación a los siete días exactos sí cuenta.
4. **Decide con p.** Marca para revisión todos los casos con p ≥ 0,60. Después repite con p ≥ 0,40. Este límite actúa sobre la puntuación previa. El 20 % actúa sobre las plantas observadas después. La función `etiqueta` calcula y sin usar p.
5. **Evalúa** solo las ocho filas con y conocida. El caso 9 tiene p = 0,95 y carece de visita. Contarlo como negativo inventaría una observación. La cobertura es 8 / 9 ≈ 88,89 %.

| Caso | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| p | 0,90 | 0,80 | 0,70 | 0,60 | 0,55 | 0,40 | 0,30 | 0,10 | 0,95 |
| y | 1 | 0 | 1 | 1 | 0 | 1 | 0 | 0 | ? |
| p ≥ 0,60 | VP | FP | VP | VP | VN | FN | VN | VN | ? |
| p ≥ 0,40 | VP | FP | VP | VP | FP | VP | VN | VN | ? |

**VP** y **FP** son casos marcados para revisión que alcanzaron o quedaron por debajo del 20 %, respectivamente. **VN** y **FN** son casos sin marcar que quedaron por debajo o alcanzaron el 20 %, respectivamente.

| Corte | VP | FP | VN | FN | Precisión | Sensibilidad | Exactitud | F1 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| p ≥ 0,60 | 3 | 1 | 3 | 1 | 75 % | 75 % | 75 % | 75 % |
| p ≥ 0,40 | 4 | 2 | 2 | 0 | 66,67 % | 100 % | 75 % | 80 % |

- **Precisión** = VP / (VP + FP). Entre los marcados con etiqueta, ¿cuántos alcanzaron el umbral?
- **Sensibilidad** = VP / (VP + FN). Entre los que lo alcanzaron, ¿cuántos detectaste?
- **Exactitud** = (VP + VN) / total evaluado. ¿Cuántas decisiones acertaste?
- **F1** = 2·VP / (2·VP + FP + FN). Resume precisión y sensibilidad mediante su media armónica.

**Preguntas.** ¿Qué casos cambian cuando bajas el corte? Si un FN cuesta cinco puntos y un FP cuesta uno, ¿qué corte reduce el coste? ¿Cuántas revisiones habría que organizar antes de conocer las visitas?

## 4 · Comprueba tu razonamiento

- **Cosecha.** En las semanas 7 y 8, el MAE de la media es 60 kg y el de la recta 120 kg. Al caer la serie, la tendencia anterior sobreestima la semana 7. Cuatro objetivos son insuficientes para afirmar que un método ganará en otras temporadas.
- **Piloto de Sanidad AI.** En B2 a lo largo de siete semanas, V1 obtiene 20 / 7 ≈ 2,86 pp de MAE y V2 obtiene 7 / 7 = 1,00 pp. En los cuatro bloques de una sola semana, V2 obtiene 6 / 4 = 1,50 pp. La población evaluada cambia. Con un cupo, V2 elige B2 y encuentra un cruce. La agenda elige B1, y tanto la última incidencia como V1 eligen B3. Ninguno de estos tres órdenes encuentra un cruce en su primer puesto. Harían falta semanas reservadas y mediciones de campo antes de atribuir una ventaja al modelo.
- **Clasificación alternativa.** El caso 5 pasa de VN a FP y el 6 pasa de FN a VP. El coste en los ocho casos evaluables baja de 5 × 1 + 1 = 6 a 5 × 0 + 2 = 2 puntos. La exactitud se mantiene. Al planificar, también se cuenta el caso 9 porque su puntuación está disponible. Se pasa de **cinco a siete revisiones** en los nueve casos. Elegir el corte requiere conocer la capacidad de revisión y el coste de errores. Las visitas ausentes podrían concentrarse en ciertos bloques y sesgar las métricas.

**Reto opcional.** Prueba un tercer corte sin editar archivos. Predice la matriz antes de ejecutar el comando.

```sh
python3 -B -c "import laboratorio as l; v=l.leer('visitas.csv'); pares=[(float(c['p']), l.etiqueta(c,v)) for c in l.leer('cortes.csv')]; print(l.clasificar(pares, 0.70))"
```

El resultado es `Matriz(vp=2, fp=1, vn=3, fn=2)`. La sensibilidad cae al 50 %. En un proyecto real, se elegiría el corte con datos de validación y se reservaría un periodo posterior intacto para la evaluación final.

## Verificación

Los 23 casos de [test_laboratorio.py](test_laboratorio.py) pasan en Python 3.9.6. Comprueban los cálculos, la separación temporal, semanas ausentes o duplicadas, los límites de K, los empates decimales, la cobertura de visitas, cortes inclusivos, visitas ajenas o anuladas, conteos imposibles y métricas con denominador cero. Esta comprobación cubre los ejemplos sintéticos. Quedan por evaluar el rendimiento y la utilidad en condiciones de campo.
