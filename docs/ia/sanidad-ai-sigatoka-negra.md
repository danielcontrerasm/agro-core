# Diseño de Sanidad AI para Sigatoka negra

**AgroCore y AgroVision · Propuesta de piloto · 29 de diciembre de 2026**

El lunes, el agrónomo necesita decidir qué bloques visitar primero. Sanidad AI estimaría el porcentaje de plantas con síntomas registrados como Sigatoka negra en la primera inspección rutinaria de la semana. La lista mostraría cuánto se aleja cada estimación del umbral que la finca definió para ese bloque.

Hoy [Monitoreo](../pest-disease-management.md#monitoreo-periódico-y-alertas) ordena los planes por fecha y abre una alerta cuando una medición alcanza el umbral. La propuesta añade una vista previa en **Plagas y enfermedades → Monitoreo**. El equipo conserva el calendario, las visitas obligatorias y la decisión técnica.

> **Estado al 29 de diciembre de 2026.** La demostración con datos sintéticos está construida en **Monitoreo → Probar Sanidad AI**. El [informe del simulador](../../ml/sanidad/README.md) explica en qué se aparta de este diseño y qué resultados dio. El experimento con datos abiertos y el piloto en finca siguen pendientes.

### Qué vería el agrónomo

**Ejemplo ficticio · Banano · Finca SIM-S01 · Semana del 7 al 13 de diciembre de 2026.** El equipo puede adelantar dos visitas. Los umbrales son ilustrativos y pertenecen a cada plan.

| Bloque | Última visita | Estimación V2 | Umbral | Margen | Orden sugerido |
| --- | ---: | ---: | ---: | ---: | --- |
| B2 | 12 % | 22 % | 15 % | +7 pp | 1 · Revisar |
| B4 | 8 % | 16 % | 12 % | +4 pp | 2 · Revisar |
| B3 | 13 % | 14 % | 15 % | −1 pp | 3 · En agenda |
| B1 | 4 % | 6 % | 10 % | −4 pp | 4 · En agenda |

**Cómo leer B2.** El último muestreo encontró 6 plantas afectadas de 50. El 22 % representa la incidencia estimada en la próxima muestra. Supera en 7 puntos porcentuales (pp) el umbral del plan. La ficha mostraría el tamaño de la muestra, las últimas mediciones y la fecha de cierre.

### Qué cambiaría con dos cupos

Si se repitiera la última incidencia y se ordenara por margen, irían primero B3 y B2. V2 propone B2 y B4. Supongamos que las visitas revelan 20 % en B2, 14 % en B4, 12 % en B3 y 4 % en B1. V2 habría priorizado los dos bloques que alcanzaron el umbral y la referencia habría priorizado uno. El ejemplo explica cómo contar aciertos.

### Decisión de diseño

El piloto comienza con un simulador aislado y una evaluación paralela en finca. La estimación describe lo que podría observar el equipo. El sistema no confirma la enfermedad, prescribe tratamientos ni cambia el orden oficial de las tareas. La activación en finca depende de resultados locales.

## Datos reales disponibles

**La primera prueba con datos abiertos puede medir severidad foliar.** Para entrenar la prioridad por bloque necesitamos visitas comparables con conteos de plantas. El porcentaje de superficie dañada en una hoja y el porcentaje de plantas afectadas tienen denominadores distintos.

### Dos conjuntos abiertos del CIRAD

[Serie semanal de síntomas de Jolivet y colaboradores](https://doi.org/10.18167/DVN1/HWJUHC) · V1, 2025, CC BY 4.0. El catálogo incluye cc_traits.csv, diccionario y guía. Registra mediciones por imagen en condiciones controladas de 11 genotipos, entre los días 42 y 98. El primer experimento posible estimaría la superficie foliar afectada en la siguiente medición, reservando series completas para la prueba.

[Observaciones de campo en Guadalupe](https://doi.org/10.18167/DVN1/G0ZX4E) · V1, 2025, CC BY 4.0. El archivo df_field.csv tiene diccionario y guía. El [estudio de referencia](https://doi.org/10.1111/ppa.70062) describe cuatro campos, 11 genotipos, 10 plantas por genotipo y dos o tres evaluaciones anuales en 2021 y 2022. Sirve para contrastar indicadores foliares. La frecuencia impide reconstruir visitas semanales.

### Evidencia más próxima al campo comercial

| Fuente | Información disponible | Uso propuesto |
| --- | --- | --- |
| [Carepa en Urabá](https://fileserver-az.core.ac.uk/download/427700383.pdf) | Gómez Correa, 2017, capítulo 2. Tres fincas y 13 parcelas con evaluación semanal en 2006. | Referencia local del estado de evolución. Solicitar conteos originales si existen. |
| [BANAMOSAIC en Martinica](https://ecophytopic.fr/sites/default/files/2024-10/Rapport%20final%20Banamosaic%20ecophytopic.pdf#page=45) | 17.628 registros de parcela y semana entre 2015 y 2019. Mide el estado de evolución. | Estudiar la cobertura temporal. El informe no acredita acceso a las filas. |
| [ERA5-Land de Copernicus](https://cds.climate.copernicus.eu/datasets/reanalysis-era5-land-timeseries?tab=overview) | Reanálisis horario global en una cuadrícula de 0,1°. | Contexto histórico. Verificar retraso de publicación y resolución antes de usarlo. |

La [Universidad Tecnológica de Pereira](https://zenodo.org/records/20945958) también publica imágenes de dron con anotaciones de Sigatoka negra bajo CC BY 4.0. Son útiles para un futuro detector visual. Las cajas que señalan lesiones en imágenes no permiten contar todas las plantas inspeccionadas en una visita.

**Alcance de la revisión.** Se comprobaron las fichas y publicaciones. La descarga de los CSV del CIRAD falló, por lo que quedan pendientes la inspección de filas y las claves de seguimiento. No se confirmó una serie abierta de incidencia semanal por bloque en Colombia.

## Cómo formar la serie de AgroCore

El piloto comenzaría en una finca con planes semanales activos de Sigatoka negra, umbral definido y muestreo rutinario comparable. Se separan banano y plátano. Los bloques con cultivo ambiguo quedan fuera hasta confirmar el ciclo. El primer informe debe contar visitas utilizables por bloque, semanas vacías, ceros, cambios de método y cruces de umbral.

### Registro mínimo por visita

| Grupo | Datos que se necesitan | Regla de inclusión |
| --- | --- | --- |
| Identidad | Finca, bloque, cultivo, problema, visita y fecha efectiva. | Una visita identificable. Eliminar repeticiones del mismo registro. |
| Muestra | Plantas inspeccionadas y afectadas, método y alcance. | Inspeccionadas mayor que cero. Afectadas entre cero y el total. |
| Comparabilidad | Rutina o seguimiento, versión del protocolo y zona muestreada. | Separar los recorridos de rutina de las revisiones dirigidas a un foco o surco. |
| Disponibilidad | Fecha de carga, anulación, corrección y versión del plan. | Usar solo lo conocido al cierre. Guardar el umbral incluso si no hubo alerta. |
| Contexto opcional | Lluvia en mm, temperatura en °C, humedad relativa en % y fecha de lectura. | Validar fuente, unidad y cobertura. Conservar los huecos. |

### Qué existe y qué falta

El [registro de inspecciones](../pest-disease-management.md#comparación-de-la-evolución-del-foco) conserva conteos, fecha, ubicación, seguimientos y severidad con su método. La [regla de monitoreo](../../src/main/java/com/yourco/agro/inspections/InspectionMonitoringService.java) permite editar el umbral y guarda una copia cuando emite una alerta. No se puede reconstruir todo el historial de umbrales con las alertas.

El piloto incorporaría dos campos nuevos, propósito del muestreo y versión del protocolo. El agrónomo debe validar que cada muestra represente al bloque. Si se desconoce su propósito, excluirla. Conservar una copia fechada del plan al cierre. Sin umbral histórico verificable solo se puede evaluar el error de incidencia.

**Solicitud de datos a una finca o asociación.** Pedir un extracto anonimizado con esos campos, diccionario, calendario, permisos de uso y ejemplos sin afectación. Excluir nombres, fotografías y coordenadas precisas. Una semana sin visita queda sin resultado.

## Modelo y reglas de priorización

**Corte semanal.** Para seguir el calendario de Monitoreo se propone usar UTC y mostrar la zona en pantalla. Al terminar el domingo se preparan las prioridades para el lunes al domingo siguientes. La salida se contrasta con la primera visita rutinaria válida de esa semana. Si hay empate de hora, se usa el menor identificador de visita.

La incidencia observada es 100 × plantas afectadas / plantas inspeccionadas. Cada bloque aporta como máximo un resultado por semana. Se excluyen anulaciones, seguimientos dirigidos y métodos incompatibles. Para evaluar el acierto se conserva el umbral del domingo. Si cambia después, la alerta operativa utiliza el vigente al registrar la visita.

### Opciones que se compararían

| Alternativa | Cómo ordena o estima | Qué permite comprobar |
| --- | --- | --- |
| Agenda actual | Vencimiento y desempate estable. | Cuánto aporta cambiar la prioridad de revisión. |
| Última incidencia | Repite el último porcentaje y resta el umbral. | Si el historial adicional justifica entrenar un modelo. |
| V1 con historial | Regresión CatBoost con las cuatro incidencias semanales previas, sus muestras y el cambio reciente. | Si mejora la estimación sin depender de estaciones. |
| V2 con contexto | Misma configuración y ejemplos que V1. Añade lluvia acumulada, temperatura media y humedad relativa media de los últimos 7 y 28 días. | Si el contexto mejora los resultados en las mismas visitas. |

Se elige estimar **incidencia** porque el agrónomo puede contrastarla con el muestreo y aplicar umbrales distintos. Un clasificador de cruces exigiría suficientes eventos y calibración antes de mostrar probabilidades. La salida de esta versión es un porcentaje de plantas, nunca una probabilidad de diagnóstico.

### Orden y casos sin predicción

Ordenar por estimación menos umbral, de mayor a menor, y desempatar por vencimiento y código de bloque. La igualdad ya alcanza el umbral. Las visitas vencidas y alertas existentes mantienen su lugar visible. Si falta clima, identificar el resultado como V1. Con menos de cuatro semanas consecutivas o sin umbral, mantener la agenda y explicar la causa. Un valor fuera de 0 a 100 requiere revisión.

**Integración propuesta.** El entrenamiento se haría fuera de la aplicación. En el piloto conectado, el servidor comprobaría el acceso a la finca y conservaría una sola predicción por bloque, cierre y versión del modelo. Repetir la consulta devolvería ese mismo resultado, incluso si se corrige después la visita.

## Simulador de Sanidad AI

Desde **Monitoreo → Probar Sanidad AI** se abriría una ventana con la etiqueta permanente **Datos sintéticos**. Como en [Harvest AI](harvest-ai.md), el navegador cargaría el paquete de demostración bajo demanda. Ninguna selección leería o modificaría registros de la finca.

### Recorrido propuesto

1. Elegir cultivo, finca ficticia, domingo de cierre y número de visitas disponibles. Mostrar la lista de bloques y un mapa con las mismas prioridades expresadas con texto y color.
2. Abrir un bloque. Comparar el historial, la muestra, el umbral guardado y las dos estimaciones. Señalar qué variables estaban disponibles al cierre.
3. Pulsar **Revelar visita**. Mostrar los conteos simulados, la incidencia observada y el error de cada versión. El resultado futuro debe permanecer oculto al calcular la lista.
4. Abrir **Últimas siete evaluaciones**. Cada fila avanza el cierre una semana y vuelve a estimar solo la siguiente. El resumen de todas las fincas de prueba se presenta por separado.

### Ejemplo de la vista de detalle

**B2 · Ejemplo sintético de 2026.** Cada fecha identifica el lunes de la semana observada. Las predicciones se hicieron al cierre del domingo anterior.

| Semana | V1 | V2 | Observado | Umbral | Resultado de la visita |
| --- | ---: | ---: | ---: | ---: | --- |
| 26 oct | 8 % | 9 % | 10 % | 15 % | Por debajo |
| 2 nov | 11 % | 12 % | 12 % | 15 % | Por debajo |
| 9 nov | 14 % | 16 % | 16 % | 15 % | Alcanzado |
| 16 nov | 17 % | 15 % | 14 % | 15 % | Por debajo |
| 23 nov | 14 % | 12 % | 10 % | 15 % | Por debajo |
| 30 nov | 10 % | 11 % | 12 % | 15 % | Por debajo |
| 7 dic | 14 % | 22 % | 20 % | 15 % | Alcanzado |

Al revelar la última visita, 10 de 50 plantas presentan síntomas. V1 se desvía 6 pp y V2 se desvía 2 pp. En las siete filas, el error absoluto medio es 2,86 pp para V1 y 1,00 pp para V2. Las cifras solo ilustran el cálculo.

**Estados de la ventana.** Al cambiar de finca se actualizan los bloques y cierres válidos. Si falta la visita, aparece «Sin observación» y se excluye la fila del error. Si falla la carga, queda disponible «Reintentar». Al cerrar la ventana, el foco vuelve al botón de apertura.

## Validación y decisión de uso

**Pregunta de aceptación.** Con el mismo número de visitas, ¿el equipo detecta más bloques que alcanzan el umbral? Se comparan los mismos bloques y semanas. K representa los cupos que pueden adelantarse tras atender visitas obligatorias. Debe haber más bloques elegibles que cupos.

### Del simulador a la finca

1. **Demostración.** Generar escenarios ficticios reproducibles con periodos estables, aumentos, ceros, cambios de umbral y datos ausentes. Reservar fincas ficticias y fechas finales completas. Publicar solo ejemplos sintéticos y sus versiones en el simulador.
2. **Experimento abierto.** Revisar diccionario, unidad y continuidad de las series del CIRAD. Comparar la siguiente medición foliar con repetir la última, sin mezclar fragmentos de una misma serie entre ajuste y prueba. Informar los resultados aparte.
3. **Piloto privado.** Entrenar con semanas pasadas, ajustar decisiones en un periodo posterior y reservar el último periodo para una única evaluación. Separar fincas completas para probar transferencia. Si solo hay una, limitar la conclusión a esa finca.
4. **Prueba en paralelo.** Guardar prioridades antes de las visitas y mantener el recorrido habitual por todos los bloques elegibles. Medir también los omitidos por el modelo. Aplicar permisos por finca y registrar versión, cierre, umbral y motivo de abstención.

### Qué medir y cuándo avanzar

| Medida | Cálculo y criterio propuesto |
| --- | --- |
| Aciertos entre las primeras K visitas | Contar cuántas alcanzaron el umbral frente a la agenda y la última incidencia. Comparar semanas con seguimiento completo. Registrar días hasta la visita para medir antelación. |
| Error y omisiones | Promediar diferencias absolutas en pp. Contar cruces omitidos y falsas alarmas por cultivo. Comparar V1 y V2 en las mismas filas. |
| Cobertura | Mostrar bloques elegibles, estimados, sin visita y sin clima. Un resultado desconocido no es un acierto ni un fallo. |

Adoptar una versión solo si mejora los aciertos frente a ambas referencias en semanas reservadas, sin aumentar omisiones críticas según el criterio previo del agrónomo. Si hay empate, pocas visitas o resultados inestables, conservar la agenda. Antes de activar, comprobar aislamiento entre fincas, reintentos, lectura móvil, navegación por teclado y tratamiento de anulaciones.
