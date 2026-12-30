# Cuaderno de campo de aprendizaje automático

**Seis talleres con Harvest AI y Sanidad AI** · Nivel inicial · 75 minutos y un proyecto final

Nombre ____________________________   Fecha ____________________

Usa lápiz y calculadora o escribe sobre una copia de este archivo. Todos los datos son ficticios. Conserva los decimales durante el cálculo y redondea al final a dos cifras. Guarda tu orden de visitas del taller 3 antes de leer el taller 4. Las soluciones están al final.

| Situación | Qué vas a comprobar |
| --- | --- |
| Harvest AI conectado | Reproduce en papel una regla del pronóstico operativo con pocas semanas conocidas. |
| Simulador de Harvest AI | Compara dos versiones de CatBoost, un modelo que combina árboles de decisión. Su rendimiento en fincas simuladas sirve para formular hipótesis. |
| Piloto propuesto de Sanidad AI | Estima la incidencia de Sigatoka negra y ordena las visitas. Las predicciones de práctica están inventadas. El calendario y las alertas existentes siguen vigentes. |
| Clasificación alternativa | Usa puntuaciones de otro ejercicio para estudiar errores. Es una pregunta distinta de la regresión del piloto. |

**Tres palabras para empezar.** Una *entrada* es un dato conocido cuando haces el pronóstico. La *etiqueta* es el resultado que conocerás después. Una *referencia* es una regla sencilla contra la cual compararás una propuesta.

## 1 · ¿Qué semana cuenta? · 10 minutos

Es miércoles. Para una finca de banano elegiste kilogramos en Harvest AI. Las últimas cuatro semanas completas, de lunes a domingo en hora de Colombia, figuran en orden de antigüedad. No hay historia anterior.

| Semana | Registro de cosecha |
| --- | --- |
| 1 | 84 kg |
| 2 | 0 kg registrados |
| 3 | 116 kg y, en otro registro, 4 cajas |
| 4 | 100 kg |
| En curso | 35 kg hasta el miércoles |

Con cuatro semanas consecutivas y sin historia suficiente para validar métodos, el servidor usa la media de los cuatro totales y la repite en los siete plazos. Cada plazo representa una semana completa. Si hay un hueco, cuenta la serie consecutiva desde el último domingo hacia atrás.

1. Rodea los cuatro números que entran en la media. Suma y divide entre cuatro.
2. Escribe lo que mostrarías para la primera y la séptima semana. ¿Qué representan los 35 kg?
3. Imagina que el cero de la semana 2 era en realidad una casilla vacía. ¿Cuántas semanas seguidas quedan? ¿Habrá pronóstico?
4. Si todavía no hay validación histórica, ¿anotarías un error de cero?

**Mi cálculo** __________________________________________________________

**Mi explicación al equipo** ____________________________________________

## 2 · ¿Gana el modelo con más información? · 15 minutos

Reproduce en papel una comparación del simulador para la finca de banano SIM-B17 al cierre del 9 de noviembre de 2025. V1 utiliza el historial de cosecha. V2 añade siete variables de contexto. Ambas versiones estimaron al mismo cierre las siete semanas futuras. Los valores de la tabla se redondearon a centésimas de kg.

| Plazo | Observado en kg | V1 en kg | V2 en kg | Error absoluto V1 | Error absoluto V2 |
| --- | --- | --- | --- | --- | --- |
| 1 | 718,08 | 671,43 | 716,38 | 46,65 | 1,70 |
| 2 | 714,92 | 682,11 | 724,85 | ____ | ____ |
| 3 | 817,44 | 688,98 | 701,10 | ____ | ____ |
| 4 | 827,20 | 776,50 | 761,70 | ____ | ____ |
| 5 | 814,50 | 781,24 | 738,75 | ____ | ____ |
| 6 | 847,83 | 726,51 | 675,53 | ____ | ____ |
| 7 | 848,93 | 679,77 | 636,60 | ____ | ____ |

1. Resta a cada valor observado la predicción y quita el signo. Por ejemplo, 718,08 − 671,43 da 46,65 kg. ¿Qué versión gana en cada uno de los tres primeros plazos?
2. Calcula el **error absoluto medio** o MAE. Suma los errores absolutos de cada versión y divide entre siete.
3. Calcula el **WAPE**, el error absoluto total como porcentaje del volumen observado. Divide la suma de errores entre la suma de kg observados y multiplica por 100. ¿Qué informarías si el total observado fuera cero?
4. En la evaluación más amplia del simulador para cuatro fincas de banano, el WAPE fue 11,04 % para V1 y 8,78 % para V2. ¿Es compatible con tu resultado? Escribe una hipótesis que probarías con otros cierres.

| Resultado | Error total en kg | MAE en kg | WAPE |
| --- | --- | --- | --- |
| V1 | ____ | ____ | ____ |
| V2 | ____ | ____ | ____ |

**Mi hipótesis y cómo la comprobaría** ___________________________________

## 3 · Ordena antes de mirar las visitas · 15 minutos

El domingo 6 de diciembre de 2026 termina en UTC, la referencia horaria propuesta para el piloto. En la finca ficticia SIM-S01 hay cuatro bloques elegibles de banano. Tras reservar tiempo para las visitas obligatorias, quedan **K = 2** cupos para adelantar recorridos. Los cuatro bloques tendrán seguimiento de rutina durante la semana del 7 al 13.

La regresión busca estimar qué porcentaje de las plantas inspeccionadas presentará síntomas registrados en la primera visita rutinaria válida. V1 usaría cuatro semanas de incidencias, tamaños de muestra y el cambio reciente. V2 añadiría datos meteorológicos previos. Los umbrales de la tabla pertenecen a los planes ficticios guardados al cierre.

| Bloque | Vence en diciembre | Última incidencia | Umbral | V1 | V2 | Margen V1 | Margen V2 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| B1 | 7 | 4 % | 10 % | 5 % | 6 % | ____ | ____ |
| B2 | 9 | 12 % | 15 % | 14 % | 22 % | ____ | +7 pp |
| B3 | 8 | 13 % | 15 % | 16 % | 14 % | ____ | ____ |
| B4 | 10 | 8 % | 12 % | 11 % | 16 % | ____ | ____ |

1. Para la **agenda**, ordena por vencimiento, del más próximo al más lejano.
2. Para cada alternativa numérica, resta el umbral del bloque a la estimación. La diferencia se expresa en **puntos porcentuales** o pp. Para la referencia de última incidencia, usa ese último porcentaje como estimación.
3. Ordena de mayor a menor margen. En caso de empate elige primero el vencimiento más próximo y después el código menor. Subraya las dos primeras posiciones de cada lista. A este grupo de K posiciones se le llama *top K*.
4. Explica el 22 % de B2 en tus palabras. ¿Cómo procederías si faltara el clima? ¿Y si faltara el umbral?

| Lista que guardo al cierre | Primer bloque | Segundo | Tercero | Cuarto |
| --- | --- | --- | --- | --- |
| Agenda | ____ | ____ | ____ | ____ |
| Última incidencia | ____ | ____ | ____ | ____ |
| V1 | ____ | ____ | ____ | ____ |
| V2 | ____ | ____ | ____ | ____ |

**Qué significa el 22 % y qué datos faltan** _____________________________

**Haz una pausa.** Guarda las cuatro listas antes de leer el taller 4. Cambiarlas al conocer las visitas introduciría información del futuro en una decisión pasada.

## 4 · Reconstruye la etiqueta de cada bloque · 10 minutos

Ya terminó la semana. Acepta la primera visita rutinaria de cada bloque con método M1, sin anulación y con conteos válidos. Si coinciden fecha y hora, elige el identificador menor. El equipo necesita medir la incidencia por plantas de todo el bloque. Una medición dirigida a un foco estudia una zona seleccionada.

| Visita | Bloque | Día de diciembre y hora UTC | Tipo | Método | Anulada | Afectadas / inspeccionadas |
| --- | --- | --- | --- | --- | --- | --- |
| 7 | B1 | 7 a las 10 h | Rutina | M1 | No | 3 / 50 |
| 8 | B2 | 7 a las 11 h | Foco | M1 | No | 8 / 10 |
| 9 | B2 | 7 a las 12 h | Rutina | M1 | Sí | 3 / 50 |
| 10 | B2 | 8 a las 14 h | Rutina | M2 | No | 4 / 50 |
| 11 | B2 | 9 a las 10 h | Rutina | M1 | No | 10 / 50 |
| 12 | B3 | 8 a las 10 h | Rutina | M1 | No | 6 / 50 |
| 13 | B4 | 10 a las 10 h | Rutina | M1 | No | 7 / 50 |

1. Tacha los registros excluidos y escribe el motivo de cada exclusión.
2. Divide afectadas entre inspeccionadas y multiplica por 100. Por ejemplo, 3 / 50 × 100 = 6 %. Compara con el umbral del domingo. La igualdad cuenta como umbral alcanzado.
3. Imagina que el jueves cambian el umbral de B2 a 21 %. ¿Qué umbral conservas para evaluar el pronóstico del domingo? ¿Qué harías si faltara la visita 11?

| Bloque | Visita elegida | Incidencia observada | ¿Alcanzó el umbral? |
| --- | --- | --- | --- |
| B1 | ____ | ____ | ____ |
| B2 | ____ | ____ | ____ |
| B3 | ____ | ____ | ____ |
| B4 | ____ | ____ | ____ |

**Exclusiones y decisiones** ____________________________________________

## 5 · ¿Basta con reducir el error? · 15 minutos

Recupera las listas del taller 3 y los resultados del 4. Un **acierto entre los primeros K** es un bloque adelantado cuya visita alcanzó el umbral. Una **omisión** es un bloque fuera de esos K que también lo alcanzó. La omisión se refiere al adelanto de la visita. Todos mantienen su seguimiento.

1. Cuenta aciertos y omisiones para K = 2. Comprueba que su suma coincide con el total de bloques que alcanzaron el umbral.
2. Para cada método numérico, calcula el MAE de incidencia entre los cuatro bloques. Usa la diferencia absoluta en pp, incluso en los dos que quedan fuera de la selección.
3. Repite el conteo con un solo cupo. ¿Por qué adelantar los cuatro impediría distinguir la calidad del orden?
4. Prueba una hipótesis de aula. Una versión C estima 6 %, 20 %, 15 % y 12 % para B1 a B4, respectivamente. Aplica el desempate del taller 3. ¿Cuál elegirías entre V2 y C si importa encontrar más cruces en dos cupos? ¿Y si solo importa el MAE?

| Método | Aciertos con K = 2 | Omisiones con K = 2 | MAE en pp | Aciertos con K = 1 |
| --- | --- | --- | --- | --- |
| Agenda | ____ | ____ | Sin estimación | ____ |
| Última incidencia | ____ | ____ | ____ | ____ |
| V1 | ____ | ____ | ____ | ____ |
| V2 | ____ | ____ | ____ | ____ |
| C hipotética | ____ | ____ | ____ | ____ |

**Mi elección, el criterio y su límite** __________________________________

## 6 · ¿Qué ocurre con el caso sin seguimiento? · 10 minutos

En este ejercicio independiente, una puntuación ficticia de 0 a 1 sirve para proponer revisiones. La etiqueta vale 1 si la visita alcanzó el umbral ilustrativo del 20 % de plantas afectadas, 0 si quedó por debajo y «?» si falta la visita. La puntuación carece de calibración comprobada. No la interpretes como incidencia.

| Caso | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Puntuación | 0,90 | 0,80 | 0,70 | 0,60 | 0,55 | 0,40 | 0,30 | 0,10 | 0,95 |
| Etiqueta | 1 | 0 | 1 | 1 | 0 | 1 | 0 | 0 | ? |

1. Marca las puntuaciones mayores o iguales a 0,70. Cuenta todas las propuestas de revisión. Calcula la cobertura dividiendo las etiquetas conocidas entre los nueve casos.
2. En los casos conocidos, cuenta los positivos marcados (VP), los negativos marcados (FP), los positivos omitidos (FN) y los negativos sin marcar (VN).
3. Calcula la **precisión** como VP / (VP + FP) y la **sensibilidad** como VP / (VP + FN). Repite con corte 0,60. Si puedes adelantar cuatro revisiones, ¿qué regla cabe en la agenda?
4. Imagina que solo se visitan los marcados. ¿Cómo sabrías cuántos positivos quedaron fuera? Propón una manera de comprobarlo sin cambiar las visitas programadas.

| Corte | Revisiones previstas | VP | FP | FN | VN | Precisión | Sensibilidad |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 0,70 | ____ | ____ | ____ | ____ | ____ | ____ | ____ |
| 0,60 | ____ | ____ | ____ | ____ | ____ | ____ | ____ |

**Cobertura y plan de verificación** _____________________________________

## Proyecto final · Una decisión para el equipo

Prepara una hoja de recomendación para el responsable de cosecha y el agrónomo. Incluye una tabla por caso y un diagrama con cuatro pasos. Dibuja qué se conoce al cierre, qué se estima, qué se decide y qué se observa después. Usa los números que calculaste. Señala expresamente las hipótesis que requieren más semanas de evaluación.

- **Harvest AI.** Explica qué compararías con el método conectado por cultivo, unidad y plazo. Distingue un cierre del resumen de cuatro fincas.
- **Sanidad AI.** Fija K antes de ver los resultados. Compara la propuesta con la agenda y la última incidencia. Define qué omisiones requerirían revisión con el agrónomo.
- **Prueba en paralelo.** Separa entrenamiento, validación y prueba por fecha. Decide qué guardar al emitir cada pronóstico, cómo contar las ausencias y cuándo conservar el proceso actual. Incluye una comprobación por cultivo o por disponibilidad de clima.

**Mi decisión provisional** ______________________________________________

**Evidencia que podría cambiarla** _______________________________________

### Rúbrica de autoevaluación

Suma de 0 a 2 puntos por criterio. Cada punto perdido indica una parte de la hoja que conviene revisar. El máximo es 10 puntos. Esta puntuación evalúa la explicación del alumno.

| Criterio | 0 puntos | 1 punto | 2 puntos |
| --- | --- | --- | --- |
| Alcance | Mezcla escenarios | Separa algunos | Distingue operación, simulador e hipótesis |
| Tiempo y datos | Usa el futuro | Fija el corte | Separa fechas, congela entradas y explica faltantes |
| Cosecha | Falta el cálculo | Calcula una métrica | Justifica MAE y WAPE con unidad, plazo y conjunto comparado |
| Sanidad | Confunde incidencia y probabilidad | Calcula incidencia | Compara MAE, aciertos y omisiones frente a ambas referencias con K fijo |
| Decisión | Propone activar sin prueba | Reconoce límites | Define seguimiento, revisión humana y cuándo mantener la agenda |

**Puntaje** ____ / 10   **Cambio que haré** ________________________________

---

## Soluciones razonadas

### 1 · La serie válida

Entran 84, 0, 116 y 100 kg. La media es 300 / 4 = **75 kg**. El primer plazo y el séptimo muestran 75 kg cada uno. Los 35 kg corresponden a una semana abierta. La cifra de 75 representa la semana completa, por lo que sumarle 35 contaría dos veces parte del volumen. Las cajas siguen en su propia serie.

Sin registro en la semana 2, quedan la 3 y la 4 consecutivas. Con dos semanas el panel no ofrece pronósticos. Cuando hay proyección sin validación, el número de semanas evaluadas es cero y el error queda sin calcular. Un error cero afirmaría que había resultados para contrastar.

### 2 · Dos comparaciones con conclusiones distintas

Los errores de V1 en kg son 46,65 · 32,81 · 128,46 · 50,70 · 33,26 · 121,32 · 169,16. Los de V2 son 1,70 · 9,93 · 116,34 · 65,50 · 75,75 · 172,30 · 212,33. V2 gana los tres primeros plazos. En los cuatro restantes gana V1.

| Versión | Error total | MAE | WAPE sobre 5.588,90 kg |
| --- | --- | --- | --- |
| V1 | 582,36 kg | 582,36 / 7 ≈ 83,19 kg | 10,42 % |
| V2 | 653,85 kg | 653,85 / 7 ≈ 93,41 kg | 11,70 % |

V1 gana este cierre. V2 gana en el resumen de cuatro fincas, que incluye otras fechas y volúmenes. Con volumen observado total cero, el WAPE queda indefinido. El MAE sigue siendo calculable si hay observaciones.

Una hipótesis sería que el contexto ayuda más en plazos cortos en esta finca. Compara ambas versiones sobre los mismos objetivos de cada plazo en fechas posteriores reservadas. Antes de cambiar la operación, contrasta también con la referencia conectada y registra cuándo estuvieron disponibles los datos.

### 3 · Las listas del domingo

| Método | Márgenes de B1, B2, B3 y B4 en pp | Primeros dos | Después |
| --- | --- | --- | --- |
| Agenda | Se ordena por fecha | B1, B3 | B2, B4 |
| Última incidencia | −6, −3, −2, −4 | B3, B2 | B4, B1 |
| V1 | −5, −1, +1, −1 | B3, B2 | B4, B1 |
| V2 | −4, +7, −1, +4 | B2, B4 | B3, B1 |

En V1, B2 vence antes que B4 y gana el empate. Los márgenes negativos también se ordenan. El número de cupos y el número de estimaciones que alcanzan el umbral pueden diferir.

El 22 % estima la fracción de plantas con síntomas en la próxima muestra de rutina. En 50 plantas equivaldría a unas 11. La probabilidad de superar el umbral requeriría otra estimación. Sin clima se usaría V1 identificada. Sin umbral verificable se conserva la agenda y se documenta la causa.

### 4 · Una observación comparable por bloque

| Bloque | Visita | Operación | Comparación con el plan guardado |
| --- | --- | --- | --- |
| B1 | 7 | 3 / 50 × 100 = 6 % | Menos de 10 % |
| B2 | 11 | 10 / 50 × 100 = 20 % | Alcanza el 15 % |
| B3 | 12 | 6 / 50 × 100 = 12 % | Menos de 15 % |
| B4 | 13 | 7 / 50 × 100 = 14 % | Alcanza el 12 % |

La visita 8 examina un foco, la 9 está anulada y la 10 usa un método incompatible. Para evaluar el domingo se mantiene el 15 % de B2. Las alertas operativas usan el umbral vigente al registrar la visita.

Si falta la visita 11, se conocen tres de cuatro resultados. Registra cobertura de 75 % y excluye la semana de la comparación completa del orden. La ausencia de B2 impide saber si se acertó o se omitió un cruce.

### 5 · El error de la estimación y la utilidad del orden

Los dos cruces son B2 y B4. Con K = 2, V2 adelanta ambos. Sus errores en el orden B1 a B4 son 0, 2, 2 y 2 pp. El MAE es 6 / 4 = 1,50 pp.

| Método | Aciertos con K = 2 | Omisiones con K = 2 | MAE en pp | Aciertos con K = 1 |
| --- | --- | --- | --- | --- |
| Agenda | 0 | 2 | Sin estimación | 0 |
| Última incidencia | 1 | 1 | 17 / 4 = 4,25 | 0 |
| V1 | 1 | 1 | 14 / 4 = 3,50 | 0 |
| V2 | 2 | 0 | 6 / 4 = 1,50 | 1 |
| C hipotética | 1 | 1 | 5 / 4 = 1,25 | 1 |

C logra el menor MAE. Sus márgenes son −4, +5, 0 y 0 pp. B3 vence antes que B4 y ocupa el segundo cupo. V2 encuentra un cruce más que C en dos cupos. Con cuatro cupos todos los órdenes incluirían ambos cruces. Construimos C después de conocer las visitas para ilustrar la diferencia entre criterios. En una evaluación válida tendrías que fijar todos los candidatos antes de revelar los resultados de prueba.

### 6 · Dos denominadores diferentes

| Corte | Revisiones previstas | VP | FP | FN | VN | Precisión | Sensibilidad |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 0,70 | 4 | 2 | 1 | 2 | 3 | 2 / 3 ≈ 66,67 % | 2 / 4 = 50 % |
| 0,60 | 5 | 3 | 1 | 1 | 3 | 3 / 4 = 75 % | 3 / 4 = 75 % |

La cobertura es 8 / 9 ≈ 88,89 %. El caso 9 consume un cupo con ambos cortes. Queda fuera de la matriz porque falta su resultado. Con cuatro cupos solo cabe el corte de 0,70 entre las opciones ensayadas. Bajar el corte recupera el caso 4 y requiere un cupo adicional.

Si solo observas los marcados, desconoces los falsos negativos. En una evaluación paralela, conserva las listas antes de las visitas y mantén el seguimiento habitual de todos los bloques. Revisa si las ausencias se concentran en ciertos grupos antes de interpretar las métricas.

### Ejemplo de conclusión para el proyecto

«Mantendría el pronóstico conectado mientras comparo los métodos en fechas nuevas de la misma finca. El simulador favorece a V2 en el conjunto de banano y a V1 en el cierre estudiado. En Sanidad probaría V2 en paralelo con dos cupos. En esta semana encontró dos cruces frente a cero de la agenda y uno de la última incidencia. Guardaría fecha, entradas, versión, umbral y orden antes de las visitas. Revisaría cobertura, aciertos y omisiones por cultivo, con y sin clima. Si falta seguimiento o la ventaja no se sostiene sin aumentar omisiones críticas, conservaría la agenda y revisaría el resultado con el agrónomo».

### Material para repetir los cálculos

El [diseño de Harvest AI](../ia/harvest-ai.md) documenta la operación y el ejemplo SIM-B17. La [propuesta de Sanidad AI](../ia/sanidad-ai-sigatoka-negra.md) explica el alcance del piloto. El [laboratorio opcional](laboratorio/README.md) contiene las [estimaciones](laboratorio/estimaciones.csv), los [muestreos](laboratorio/muestreos.csv) y el ejercicio independiente de [puntuaciones](laboratorio/cortes.csv) y [visitas](laboratorio/visitas.csv). Puedes resolver todos los talleres con las tablas de este cuaderno.
