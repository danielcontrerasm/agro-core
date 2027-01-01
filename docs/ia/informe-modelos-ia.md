# Informe general de los modelos de IA de AgroCore

**30 de diciembre de 2026 · Rama `feat/water-ai-simulator`**

Este informe explica qué predice cada modelo, cómo se entrenó, cuánto acierta y qué aporta a
cada módulo. Incluye los términos de machine learning con ejemplos del propio proyecto.

## 1. Conclusiones

1. **La mayoría de las alertas del centro de IA salen de reglas.** Comparan registros de la finca
   con límites configurados. Dos tipos usan una estimación y llevan la etiqueta «Predicción»: el
   cambio de cosecha y la humedad que bajaría de su límite.
2. **El selector de cosecha es el único pronóstico operativo con datos de la finca.** Elige entre
   cuatro cálculos estadísticos y guarda sus resultados. El modelo de humedad también puede leer el
   sensor de un sector, pero es experimental.
3. **Los modelos se ven en el panel «Modelos de IA» del centro.** Sin datos muestran un ejemplo
   rotulado y lo que falta. Cuatro se pueden probar en simuladores. Ninguno de estos guarda
   resultados ni modifica tareas, alertas o planes.
4. **Dos comparaciones cambiaron decisiones.** S1 llevó a incluir el promedio estacional en el
   selector. EVA descartó las estadísticas municipales como base del pronóstico.
5. **El freno son los datos, no el algoritmo.** Faltan cosechas semanales propias, fotos
   colombianas confirmadas, visitas sanitarias comparables y humedad a campo abierto.

## 2. Los modelos de un vistazo

| # | Modelo | Módulo | Qué predice | Datos | Resultado principal | Estado |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | [Selector de cosecha](modelos/01-selector-de-cosecha.md) | Cosecha | Cantidad semanal, 7 semanas | Reales de la finca | WAPE de 10,33 % en S1. La media simple, 14,55 % | **Operativo** |
| 2 | [CatBoost V1 y V2](modelos/02-catboost-cosecha-simulador.md) | Cosecha | Kg semanales, 7 semanas | Sintéticos | WAPE de V2: 8,78 % en banano y 11,00 % en plátano | Simulador |
| 3 | [Experimento S1](modelos/03-experimento-s1-magdalena.md) | Respaldo de Cosecha | Cajas/ha en la semana 7 | Reales, escala alterada | CatBoost: WAPE de 8,27 % | Experimento |
| 4 | [Rendimiento municipal](modelos/04-experimento-eva-municipal.md) | Respaldo de Cosecha | t/ha del año siguiente | Oficiales | Pierde contra repetir el año anterior | Descartado |
| 5 | [Prioridad por Sigatoka](modelos/05-sigatoka-prioridad-de-bloques.md) | Sanidad | Incidencia de la próxima visita | Sintéticos | MAE de 3,75 pp. Regresión lineal, 3,74 pp | Simulador |
| 6 | [Enfermedad por foto](modelos/06-enfermedad-por-foto.md) | Sanidad | Sana, Cordana o Sigatoka | Fotos de Bangladesh y Perú | 69–75 % de acierto en otro país | Prototipo |
| 7 | [Humedad del suelo](modelos/07-humedad-del-suelo.md) | Riego | VWC a 7 días | Ensayo de Varela | MAE de 0,0866 pp, mejora de 0,016 pp | Simulador |

Los resultados no se pueden ordenar entre sí. Un MAE en kg, otro en cajas/ha y otro en pp miden
cosas distintas, y un buen resultado con datos sintéticos no anticipa el de una finca.

## 3. Centro de IA: de dónde sale cada valor

El menú **IA y Recomendaciones** abre el **Centro agronómico**. Su panel «Alertas y
recomendaciones» aplica estas reglas ([código](../../frontend/src/lib/farmAlerts.ts)):

| Alerta | Condición exacta | Valor que muestra | Prioridad | Recomendación |
| --- | --- | --- | --- | --- |
| Plaga o enfermedad sobre el umbral | La incidencia de una visita iguala o supera el umbral del plan y la alerta sigue abierta | Incidencia y umbral, en % | Alta | Visita de seguimiento y decisión técnica antes de aplicar un control |
| Hallazgo o sospecha | Al menos una planta afectada en los últimos 30 días, sin resolver ni descartar | Afectadas, inspeccionadas e incidencia | Revisar | Confirmar el diagnóstico o mantener el seguimiento |
| Posible deficiencia | El último análisis del bloque tiene un nutriente bajo el rango de referencia | Nutriente y valor medido | Revisar | Revisar con el agrónomo y preparar un plan |
| Humedad bajo el rango | La lectura o el sensor están por debajo del límite del sector | Última lectura y límite | Alta | Verificar en campo y programar un turno |
| Déficit hídrico | El último balance del sector registra un déficit mayor que cero | Déficit en mm | Revisar | Comparar con la humedad y ajustar el turno |
| Cambio de cosecha (predicción) | La próxima semana se aparta del promedio de las últimas cuatro más que el MAE y al menos un 10 %, con 8 semanas validadas | Cantidad prevista, promedio y error | Revisar | Confirmar en campo y revisar cuadrillas, cajas y transporte |
| Humedad prevista bajo el límite (predicción) | El sector está dentro del límite y la estimación a 7 días cae por debajo más que el error del modelo | Estimación, límite y lectura | Revisar | Medir de nuevo en campo |

La humedad solo se estima si el sector tiene un sensor con VWC y temperatura del suelo dentro de los
rangos de entrenamiento. Usa la última lectura como si fuera la media semanal y no recibe ET₀, lluvia
ni presión de vapor. El modelo **no está validado a campo abierto**.

**Ejemplo sanitario.** El plan fija un umbral de 15 %. Una visita halla 9 plantas afectadas de
50. La incidencia es 100 × 9 / 50 = 18 %, se cumple 18 ≥ 15 y aparece una alerta de prioridad
alta. No interviene ninguna predicción: el valor ya fue observado.

**Otras cifras con apariencia de IA**

- Los sensores crean alertas aparte, con reglas como «humedad menor que 20» definidas por la
  finca. El tablero muestra cuántas siguen abiertas.
- **La tarjeta «AgroVision IA» del tablero de demostración es texto fijo.** «Riesgo emergente en
  B2», «32 m³ necesarios» y «11 % por debajo» están escritos en el
  [código](../../frontend/src/pages/Dashboard.tsx) y ningún modelo los calcula. Conviene
  rotularlos como ejemplo antes de enseñar la demostración. Con una finca conectada, la tarjeta
  enlaza al centro agronómico.

**Por qué las reglas son una buena base.** Son explicables, no requieren entrenamiento y el
agrónomo controla el límite. Su limitación es que reaccionan cuando el problema ya se midió. Un
modelo aportaría anticipación, si demuestra que acierta.

## 4. Qué aporta cada modelo por módulo

### Cosecha y producción

| Modelo | Aporte actual | Decisión que apoya |
| --- | --- | --- |
| Selector | Siete cantidades semanales con método y MAE | Cuadrillas, cajas y transporte |
| CatBoost V1 y V2 | Demuestra que añadir siete variables baja el WAPE de 11,04 % a 8,78 % en banano sintético | Qué variables empezar a registrar |
| S1 | Mostró que la época del año explica casi toda la mejora | Incluir el promedio estacional |
| EVA | Mostró que el 68–87 % de los municipios repite la cifra anterior | No usar EVA como etiqueta |

### Plagas y enfermedades

| Modelo | Aporte actual | Decisión que apoya |
| --- | --- | --- |
| Prioridad por Sigatoka | Con dos visitas halla el 67 % de los cruces posibles, frente al 45 % de la agenda, en banano sintético | Diseñar un piloto que ordene por margen |
| Foto de hoja | Sugerencia inmediata con abstención bajo el 90 % | Qué hoja mostrar al agrónomo |

### Riego

| Modelo | Aporte actual | Decisión que apoya |
| --- | --- | --- |
| Humedad a una semana | Cambio esperado de VWC y aviso de datos fuera de rango | Ninguna decisión de riego. Orienta qué medir |

### Fertilización, prevención, siembra, inventario y costos

No tienen modelos entrenados. Fertilización compara cada análisis con el rango del perfil
nutricional de la finca. Las guías del centro agronómico son texto informativo.

## 5. Cómo podrían alimentar el centro de IA

**Construido:** la alerta de cosecha, el orden de visitas por margen (en la tarjeta del modelo) y una
versión experimental de la alerta de humedad a 7 días. Lo demás es una propuesta.

| Modelo | Alerta o recomendación posible | Condición para activarla |
| --- | --- | --- |
| Selector de cosecha | «La próxima semana se esperan 1.200 kg, un 25 % menos que la media. Revisa cuadrilla y transporte» | Que la caída prevista supere el MAE del plazo y haya al menos 8 semanas validadas |
| Prioridad por Sigatoka | «Visita primero B2: supera su umbral en 7 pp» | Empezar con última incidencia menos umbral. Pasar a un modelo si gana en visitas reales |
| Foto de hoja | «La foto se parece a Sigatoka. Pide confirmación», dentro de la inspección | Prueba con fincas colombianas completas y sensibilidad mínima acordada con el agrónomo |
| Humedad | «El sector 3 bajaría de su límite en 48 horas» | Modelo nuevo de 24–72 horas a campo abierto, con mejora mayor que el error del sensor |

Reglas comunes para cualquier alerta predictiva:

1. Mostrar valor estimado, error habitual, fecha de los datos y versión del modelo.
2. Distinguirla visualmente de una alerta basada en una medición.
3. No emitirla si faltan datos o están fuera del rango de entrenamiento.
4. Sugerir una revisión. Las dosis y los tratamientos requieren un plan revisado.
5. Guardar la predicción y lo que ocurrió, para medir aciertos y falsas alarmas.

**Orden recomendado.** Lo siguiente es comparar los pronósticos de cosecha ya guardados con lo cosechado,
porque no requiere entrenar. La foto y la humedad esperan datos nuevos.

## 6. Términos de machine learning en contexto

### 6.1 El problema

| Término | Qué significa | En AgroCore |
| --- | --- | --- |
| Modelo | Función que convierte datos en una estimación | Seis entradas del suelo entran y sale la humedad de la próxima semana |
| Regla | Condición escrita por una persona | «Incidencia ≥ umbral». No aprende |
| Aprendizaje supervisado | Aprender de ejemplos con respuesta conocida | Todos los modelos entrenados del proyecto |
| Regresión | Predecir una cantidad | Kg, t/ha, % de incidencia y VWC |
| Clasificación | Predecir una categoría | Sana, Cordana o Sigatoka. Es *multiclase*, con tres opciones excluyentes |
| Serie temporal | Datos ordenados en el tiempo | Las 104 semanas de cosecha del selector |
| Horizonte | Distancia entre hoy y lo que se predice | De 1 a 7 semanas en cosecha. Una semana en Sigatoka y humedad |
| Inferencia | Usar un modelo ya entrenado | Calcular la foto o los árboles de CatBoost en el navegador |

### 6.2 Los datos

| Término | Qué significa | En AgroCore |
| --- | --- | --- |
| Ejemplo | Una fila con entradas y respuesta | Un nodo y una semana. Water AI tiene 646 |
| Característica (*feature*) | Una entrada | V2 de cosecha usa 22, entre ellas el nitrógeno y la edad de racimos |
| Etiqueta u objetivo | La respuesta que se quiere acertar | Kg de la semana futura. La etiqueta de una foto es su enfermedad |
| Rezago (*lag*) | Valor pasado usado como entrada | Los cuatro últimos totales y el de 52 semanas antes |
| Media móvil | Promedio de una ventana reciente | (40 + 80 + 120 + 160) / 4 = 100 kg |
| Estacionalidad | Patrón que se repite cada año | El promedio de cinco semanas centradas un año antes del objetivo |
| Ingeniería de características | Crear entradas útiles a partir de los datos | El cambio de humedad frente a la semana anterior |
| Codificación cíclica | Representar el calendario con seno y coseno | En S1, la semana 52 queda junto a la 1 |
| One-hot | Una columna de 0 o 1 por categoría | Las nueve fincas de S1 |
| Normalización | Llevar valores a una escala común | Dividir los kg por la media de 13 semanas de cada finca |
| Imputación | Rellenar un dato ausente | Ridge usa la mediana. LightGBM admite el hueco y sigue una rama definida |
| Datos sintéticos | Datos fabricados por un programa | Cosecha V1 y V2, y Sigatoka. Prueban el método, no el cultivo |
| Desbalance de clases | Una categoría domina | Sigatoka es el 48 % de las fotos y Sana el 21 %. Se compensa con pesos |
| Calidad de etiqueta | Que la respuesta sea fiable | EVA repite cifras de un año a otro y arruina el aprendizaje |

### 6.3 El entrenamiento

| Término | Qué significa | En AgroCore |
| --- | --- | --- |
| Entrenar o ajustar | Buscar los valores internos que reducen el error | CatBoost construye 80 árboles con 10.528 ejemplos |
| Parámetro | Valor que aprende el modelo | Los 2.883 números de la capa final de la foto |
| Hiperparámetro | Valor que elige la persona antes de entrenar | Número de árboles, profundidad y tasa de aprendizaje |
| Función de pérdida | Error que el entrenamiento minimiza | Error cuadrático en humedad. Error absoluto en CatBoost y XGBoost con EVA |
| Tasa de aprendizaje | Tamaño de cada corrección | 0,03 en humedad: 200 correcciones pequeñas |
| Profundidad y hojas | Complejidad de cada árbol | Hasta 5 preguntas en cosecha. 7 hojas en humedad |
| Regularización | Freno contra patrones casuales | Mínimo 20 ejemplos por hoja en humedad y penalización de pesos en la foto |
| Semilla | Número que hace repetible el azar | 42 en cosecha y humedad. De 2026 a 2035 en sanidad |
| Entrenamiento, validación y prueba | Datos para aprender, elegir y evaluar | Humedad: 386, 130 y 130 pares, en orden de fecha |
| Reentrenar | Ajustar de nuevo con más datos | El modelo de humedad final usa entrenamiento y validación, 516 pares |

### 6.4 Los algoritmos

| Término | Cómo funciona | Dónde se usa |
| --- | --- | --- |
| Línea base (*baseline*) | Método simple que el modelo debe superar | Todos se comparan con una. EVA no la superó |
| Persistencia | Suponer que todo seguirá igual | Repetir la última humedad, visita o año |
| Regresión lineal | Suma ponderada de las entradas | Sigatoka, donde empata con CatBoost |
| Ridge | Regresión lineal que penaliza pesos grandes | Comparación de humedad: MAE de 0,0967 pp |
| Regresión logística | Suma ponderada convertida en probabilidad | Capa final de la foto |
| KNN | Copiar lo que pasó en los casos más parecidos | Selector: las tres ventanas de cuatro semanas más cercanas |
| Árbol de decisión | Preguntas encadenadas que terminan en un valor | Pieza básica de Random Forest, CatBoost, XGBoost y LightGBM |
| Ensamble | Combinar muchos modelos | Los 200 árboles de humedad |
| Random Forest | Árboles independientes que se promedian (*bagging*) | S1, EVA y humedad |
| Gradient boosting | Árboles en secuencia que corrigen el error acumulado | CatBoost, XGBoost y LightGBM |
| CatBoost | Boosting con árboles simétricos | Cosecha y Sigatoka. El mejor en S1 |
| XGBoost | Boosting con regularización explícita | Comparaciones. El mejor en nodos nuevos de humedad |
| LightGBM | Boosting que divide primero la hoja que más mejora | Modelo publicado de humedad |

### 6.5 La visión por computador

| Término | Qué significa | En la foto de hoja |
| --- | --- | --- |
| Red neuronal convolucional | Red que detecta patrones locales en imágenes | MobileNetV3 grande, ligera para celulares |
| Preentrenamiento | Aprender antes con otra colección enorme | ImageNet, con fotos de objetos generales |
| Aprendizaje por transferencia | Reutilizar ese conocimiento | La red queda congelada y solo se entrena la capa final |
| Ajuste fino (*fine-tuning*) | Reentrenar también la red | Se probó con la pequeña: 73 % en Perú y 44 % en Bangladesh. Se descartó |
| Embedding | Resumen numérico de la foto | 960 números por hoja |
| Softmax | Convierte puntajes en porcentajes que suman 100 % | Por eso una foto que no es de una hoja también recibe un nombre |
| Umbral de confianza | Mínimo para dar una respuesta | 90 % |
| Abstención | No responder si hay duda | «Sin sugerencia clara» en el 39–68 % de las fotos de otro país |
| Fuera de distribución | Entrada distinta a lo aprendido | Pestalotiopsis: nombre erróneo y seguro en el 37 % |
| ONNX | Formato para ejecutar un modelo en otro entorno | Archivo de 12 MB que corre en el navegador |

### 6.6 Las métricas

| Métrica | Fórmula o idea | Ejemplo del proyecto | Cuidado |
| --- | --- | --- | --- |
| MAE | Media de los errores sin signo | Humedad: 0,0866 pp | Depende de la unidad |
| RMSE | Raíz de la media de errores al cuadrado | Humedad: 0,1145 pp | Castiga más los fallos grandes |
| WAPE | Suma de errores / suma observada × 100 | Cosecha V2 en banano: 8,78 % | Sin valor si la cosecha total es cero |
| R² | Parte de la variación explicada | Humedad: 0,9989, pero repetir da 0,9984 | Engaña cuando el valor apenas cambia |
| Sesgo del error | Media de errores con signo | Humedad: estima 0,010 pp de más en promedio | Errores opuestos se cancelan |
| Mejora relativa | 1 − error del modelo / error de la base | Humedad: 1 − 0,0866 / 0,1025 = 15 % | Puede ser grande y a la vez inútil: son 0,016 pp |
| Exactitud (*accuracy*) | Aciertos / total | Foto: 96 % mezcladas y 69–75 % en otro país | Decir siempre «Sigatoka» ya acierta el 65 % en Bangladesh |
| Exactitud balanceada | Media del acierto de cada clase | Foto: 77 % en Perú y 80 % en Bangladesh | Compensa el desbalance |
| Sensibilidad (*recall*) | De los enfermos, cuántos detecta | Sigatoka: 69 % en Perú y 56 % en Bangladesh | Lo no detectado puede extenderse |
| Precisión | De los señalados, cuántos lo estaban | No está medida ni publicada en la foto. Se puede obtener de la matriz de confusión | Baja precisión significa visitas inútiles |
| F1 | Equilibrio entre precisión y sensibilidad | El experimento de la foto lo guarda como macro F1. No se publica | Oculta cuál de las dos falla |
| Matriz de confusión | Tabla de clase real contra predicha | La Sigatoka no reconocida se confunde sobre todo con Cordana | Muestra dónde se equivoca |
| Cobertura | Porcentaje de casos con respuesta | Foto: 32 % en Perú y 61 % en Bangladesh | Más exigencia, menos respuestas |
| Aciertos con K cupos | Casos importantes entre los K primeros | Sigatoka con dos visitas: 465 de 695 | Mide la decisión, no solo la cifra |

**WAPE con números.** Si se cosechan 100 y 300 kg y se pronostican 120 y 270 kg, los errores son
20 y 30 kg. El MAE es 25 kg y el WAPE es 50 / 400 = 12,5 %.

**Punto porcentual o porcentaje.** Pasar de 10 % a 12 % de incidencia es subir 2 pp, pero también
un 20 % relativo. En humedad e incidencia se usan pp.

### 6.7 La confianza en el resultado

| Término | Qué significa | En AgroCore |
| --- | --- | --- |
| Generalización | Acertar con casos nuevos | Las fincas 17–20 y los nodos reservados de humedad |
| Sobreajuste | Memorizar el entrenamiento | Por eso se usan árboles pequeños en humedad, con solo 516 pares |
| Fuga de datos (*leakage*) | Que la prueba se cuele en el entrenamiento | Copias giradas de una hoja: el acierto bajó de 96 % a 94 % al separarlas |
| Partición temporal | Entrenar con el pasado y probar con el futuro | Cosecha, EVA, Sigatoka y humedad |
| Purga | Quitar ejemplos con respuesta aún desconocida | 63 en S1 |
| Backtesting | Simular pronósticos en fechas pasadas | El selector lo hace en cada consulta |
| Validación cruzada | Rotar qué parte se usa de prueba | Cinco partes en la foto |
| Validación por grupos | Mantener juntos los casos relacionados | Hojas parecidas en la foto. Nodos completos en humedad |
| Cambio de dominio | Usar el modelo en otro contexto | De Bangladesh a Perú: del 96 % al 75 % |
| Atajo | Acertar por una pista equivocada | 79 % viendo solo el borde de la foto |
| Ablación | Quitar o añadir una parte para medir su aporte | V1 contra V2: mismos ejemplos, distintas entradas |
| Escenario de control | Caso donde el efecto no existe | Sigatoka sin efecto del clima: V2 no gana, como debía ser |
| Calibración | Que un 90 % acierte 9 de cada 10 veces | No medida en la foto. Por eso no se lee como probabilidad de enfermedad |
| Intervalo de confianza | Rango compatible con una muestra | Wilson: 6 de 50 plantas es 12 %, entre 6 % y 24 % |
| Observaciones independientes | Casos que no repiten información | Los 1.456 pronósticos de cosecha son 208 cosechas vistas a siete plazos |
| Correlación y causalidad | Coincidir no es provocar | Que LightGBM consulte mucho una entrada no prueba que cause el cambio |

### 6.8 La operación

| Término | Qué significa | En AgroCore |
| --- | --- | --- |
| Versionado | Saber qué modelo produjo cada cifra | `selector-1` se guarda con cada pronóstico |
| Paridad | Que Python y el navegador den lo mismo | Hay pruebas para cosecha y humedad. La foto se comprobó con 53 imágenes |
| Rango de entrenamiento | Valores que el modelo conoció | VWC de 12,5 % a 23,1 %. Fuera de ahí, la ventana avisa |
| Deriva (*drift*) | El mundo cambia y el modelo envejece | Aún no se vigila. Los pronósticos guardados permitirían hacerlo |
| Persona en el circuito | Alguien valida antes de actuar | El agrónomo confirma diagnósticos, dosis y tratamientos |

## 7. Qué método conviene en cada caso

| Módulo | Elección recomendada hoy | Motivo |
| --- | --- | --- |
| Cosecha | Mantener el selector | Funciona con cuatro semanas y se adapta a cada finca. CatBoost solo tiene evidencia sintética o de fincas ajenas |
| Sigatoka | Ordenar por última incidencia menos umbral | Encuentra el 63 % de los cruces sin entrenar nada. CatBoost llega al 67 % en un mundo ficticio |
| Foto | Mantenerla como orientación | Fallar entre el 25 % y el 31 % en otro país es demasiado para generar alertas |
| Riego | Mantener las reglas por rango | Una mejora de 0,016 pp no cambia una decisión |

## 8. Datos que desbloquean cada mejora

| Objetivo | Registro necesario | Cantidad orientativa |
| --- | --- | --- |
| Cosecha con aprendizaje automático | Total semanal por cultivo, distinguiendo cero de semana sin cargar | 52 semanas consecutivas, más otras posteriores para medir |
| Cosecha con contexto | Clima, riego, nitrógeno, edad de racimos y sanidad, con fecha de carga | Las mismas semanas |
| Prioridad sanitaria | Plantas inspeccionadas y afectadas, propósito, protocolo y umbral vigente | Cuatro visitas en seis semanas por bloque para estimar. Muchas más para entrenar |
| Foto | Imágenes de fincas colombianas confirmadas por agrónomo, con finca y cultivo | Varias fincas, para reservar algunas completas |
| Riego | Humedad calibrada por profundidad, lluvia, volumen de riego y drenaje | Lecturas diarias o más frecuentes en campo abierto |

## 9. Avance frente al plan de 15 modelos

| Modelo planeado | Situación |
| --- | --- |
| Proyección de cosecha | Operativa con el selector. CatBoost en simulador |
| Riesgo fitosanitario | Simulador de Sigatoka. En la finca, alertas por regla |
| Detección de enfermedades por foto | Prototipo |
| Necesidad de riego y estrés hídrico | Simulador de humedad. En la finca, alertas por regla |
| Deficiencias de nutrientes | Regla por rangos, sin modelo |
| Fecha de cosecha, severidad foliar, plagas, encharcamiento, planificación de fertilización, salud satelital, pérdidas y rechazo, anomalías de sensores, rentabilidad | Sin modelo |

## 10. Procedencia de las cifras

- Las métricas provienen de los README de [`ml/`](../../ml) y de los archivos publicados con la
  aplicación. Para este informe **no se reentrenó ningún modelo**.
- Se recalcularon desde esos archivos los promedios de cosecha V1 y V2 y los errores de humedad, y
  se cotejaron los resúmenes guardados de Sigatoka y foto. Coinciden con la documentación.
- Las cifras de S1 y EVA se copiaron de su documentación, porque sus datos no están en el
  repositorio.
- Las pruebas unitarias de `ml/harvest`, `ml/water` y `ml/sanidad` pasaron, con 9 omitidas por
  falta de dependencias. Las 44 del frontend también pasaron. Las de `ml/sanidad/foto` no se
  ejecutaron.
- Para practicar los conceptos está el [curso de ML del proyecto](../curso-ml/README.md).
