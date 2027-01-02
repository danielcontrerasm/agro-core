# Operaciones, mapas y reportes

Esta ficha recoge los requisitos funcionales y la cobertura de Dashboard, Mapas, Tareas, Reportes, Centro agronómico, Trabajadores, Inventario y Costos. Los resultados y el alcance de cada ejecución se consultan en [evidencia de QA](qa-evidence/README.md) y [resultados históricos](test-results.md).

## Dashboard

| Requisito funcional | Estado actual |
| --- | --- |
| Resumir la finca activa y permitir alternar la vista general y la operativa. | Disponible. Área y plantas estimadas a partir de campos, bloques y surcos. Indicadores de observaciones sanitarias, cosecha, agua aplicada, tareas y alertas según la vista y las fuentes disponibles. |
| Presentar producción y agua con periodo y unidades explícitos. | Disponible. La producción mensual agrupa por unidad y bloque. El agua aplicada del día distingue volumen medido y estimado. Los orígenes de datos se solicitan por finca. |
| Consultar capas temáticas y saltar a las labores de seguimiento. | Disponible. Salud, humedad, nutrientes, enfermedades y producción desde el tablero. Accesos a Mapas, Tareas, Cosecha, Reportes y Centro agronómico. El registro rápido de actividades requiere un bloque. |
| Mostrar los gastos registrados del mes por categoría. | Implementado en código para administradores en la vista operativa, con acceso al módulo de Costos. |
| Integrar el tiempo meteorológico y las previsiones agronómicas. | Pendiente en el tablero conectado. La vista de demostración contiene ejemplos. Falta definir asimismo la zona horaria operativa de cada finca. |

![Mockup · Indicadores y mapa de la vista general](<mockups/01_Dashboard_general.png>)
![Mockup · Vista operativa del administrador](<mockups/02_Dashboard_administrador.png>)

**Funciones probadas**

- Indicadores de la finca en hectáreas, cambio de capa a humedad conservando la imagen aérea y apertura del mapa completo. Aprobado en el informe del 25 de noviembre. [Prueba por módulo](../frontend/qa/modules/dashboard.spec.ts) · [Capturas y video](qa-evidence/README.md#dashboard)
- Producción mensual separada en kg y racimos, exclusión de registros del mes anterior, agua medida y estimada, gasto de mano de obra del mes, aviso cuando la fuente de alertas falla y ausencia de cifras de demostración en el modo conectado. El caso intercepta las respuestas de la API. [Prueba con API simulada](../frontend/tests/live-dashboard-map.spec.ts)
- Restauración de sesión, carga de tareas de la API simulada y conteo de bloqueos en las notificaciones. Las unitarias verifican el alcance de datos por finca, la suma de área sin duplicados y el cálculo de plantas a partir de surcos. [Playwright](../frontend/tests/app.spec.ts) · [Pruebas unitarias](../frontend/src/lib/domain.test.ts)

![Captura de QA · Indicadores de la finca en Chrome · 25 nov 2026](<qa-evidence/2026-11-25/dashboard/01.jpg>)

## Mapas

| Requisito funcional | Estado actual |
| --- | --- |
| Mostrar el plano y permitir localizar campos, bloques y surcos de la finca activa. | Disponible. Selección, zoom, centrado, consulta de geometría y área. El filtro de planta usa el estimado del surco cuando está disponible. |
| Consultar observaciones sanitarias y distinguir estado y vigencia de la muestra. | Disponible. Colores por hallazgo activo, muestra reciente sin hallazgos y evaluación ausente o vencida. El detalle de observaciones conserva el alcance registrado. |
| Mostrar humedad por sector y nutrientes por bloque con trazabilidad. | Disponible. Humedad con unidad, profundidad, origen y fecha. Muestras de suelo por nutriente con unidad, fecha, método, laboratorio y fundamento de interpretación cuando se encuentra registrado. Comparación de capas de humedad y nutrientes. |
| Mapear infraestructura hidráulica y representar tendencias históricas en la finca conectada. | Parcial. Hay últimas lecturas y muestras disponibles. Faltan la geometría completa de la red, series históricas por sector y visualización de riesgo predictivo. |

![Mockup · Mapa maestro con capas y resumen de la finca](<mockups/03_Mapa_maestro.png>)
![Mockup · Mapa de nutrientes y trazabilidad de la muestra](<mockups/04_Mapa_nutrientes.png>)

**Funciones probadas**

- Seleccionar humedad y consultar el 29 % del Bloque B, acercar el mapa, activar o quitar la comparación, y comprobar unidad y método de extracción del potasio. Aprobado en el informe del 25 de noviembre. [Prueba por módulo](../frontend/qa/modules/mapas.spec.ts) · [Controles y comparación](../frontend/tests/app.spec.ts) · [Capturas y video](qa-evidence/README.md#mapas)
- Mostrar siete polígonos de prueba sin observaciones, calcular 80 ha, abrir una ficha con el teclado, señalar los linderos aproximados y cerrar la ficha al centrar. En modo conectado con API simulada se verifica también la interpretación del nitrógeno, la lectura de 32 kPa, el estado de campos sin datos y el filtro de plantas por surco. [Plano de prueba](../frontend/tests/field-map.spec.ts) · [Tablero y mapas](../frontend/tests/live-dashboard-map.spec.ts)
- Serialización GeoJSON de puntos, líneas y polígonos, capa de observaciones autorizada y distinción de inspección ausente, vencida, activa o resuelta. [Geometría](../src/test/java/com/yourco/agro/GeometryJsonTest.java) · [API agrícola](../src/test/java/com/yourco/agro/AgriculturalApiTest.java) · [API de inspecciones](../src/test/java/com/yourco/agro/InspectionApiTest.java)

Implementación de referencia en [Mapas](../frontend/src/pages/Maps.tsx) y [API de analítica](../src/main/java/com/yourco/agro/analytics/AnalyticsController.java).

![Captura de QA · Consulta de unidad y método del potasio · 25 nov 2026](<qa-evidence/2026-11-25/mapas/03.jpg>)

## Tareas

| Requisito funcional | Estado actual |
| --- | --- |
| Programar una labor con actividad, fecha, hora, prioridad, instrucciones, un responsable de la finca y un campo o bloque. | Disponible para administrador, supervisor y agrónomo. La API valida la pertenencia del responsable y del lugar. |
| Consultar la jornada por fecha, estado, responsable, bloque y texto de búsqueda. | Disponible. La vista incluye las tareas vencidas que siguen pendientes de ejecución. El trabajador consulta sus propias asignaciones. |
| Iniciar, bloquear, retomar y enviar trabajo a revisión. Aprobar o devolver la revisión según el rol. | Disponible. Se guarda la nota, se exige motivo de bloqueo y se comprueba la versión para prevenir sobrescrituras. |
| Cambiar fecha, hora, responsable o ubicación y cancelar con motivo. | Disponible para administrador, supervisor y agrónomo mientras la tarea esté pendiente, en curso o bloqueada. La ficha muestra cada cambio con su motivo, autor y fecha. Una tarea cancelada sale de la jornada, no se puede retomar y se consulta con el filtro **Canceladas** en su fecha. Las tareas creadas por riego, fertilización, siembra, resiembra o visitas sanitarias se reprograman desde su módulo, para que el plan y la tarea no se contradigan. |
| Asignar a una cuadrilla, adjuntar evidencia y consultar el historial de cambios de estado. | Pendiente. Falta también vincular la aprobación a la actividad agrícola correspondiente, registrar cantidades y tiempos de ejecución estructurados y enviar avisos externos de asignación o vencimiento. |

![Mockup · Agenda y avance de tareas](<mockups/15_Mi_trabajo_de_hoy.png>)
![Mockup · Segunda referencia de Mi trabajo de hoy](<mockups/15_Mi_trabajo_de_hoy (1).png>)

**Funciones probadas**

- Abrir la ficha de la tarea, iniciar, incorporar notas, enviar a revisión, aprobar y verificar la persistencia tras recargar en demostración. Aprobado en el informe del 25 de noviembre. [Prueba por módulo](../frontend/qa/modules/tareas.spec.ts) · [Capturas y video](qa-evidence/README.md#tareas)
- Alta para un campo, envío de responsable por ID y CSRF, manejo de conflicto de versión, persistencia de notas y permisos que ocultan el alta, la aprobación y la devolución al trabajador. El navegador simula las respuestas de la API. [Playwright en modo conectado](../frontend/tests/live-tasks.spec.ts)
- Persistencia de asignaciones de campo o bloque, aislamiento de tareas por trabajador, rechazo de una transición inválida y de una versión obsoleta, controles de permisos y CSRF, validación de ubicación y pertenencia a la finca. Las unitarias verifican la jornada con vencidas, el uso del calendario local, el bloqueo con motivo y su reanudación. [Pruebas de API](../src/test/java/com/yourco/agro/TaskApiTest.java) · [Pruebas unitarias](../frontend/src/lib/domain.test.ts)

- Todas las combinaciones de estado, el rol propio de cada finca y la reprogramación y cancelación con sus permisos, motivo y versión. Dos cambios simultáneos guardan solo uno. [Pruebas de API](../src/test/java/com/yourco/agro/TaskApiTest.java) · [Cambios simultáneos](../src/test/java/com/yourco/agro/TaskPostgresTest.java) · [Playwright](../frontend/tests/task-changes.spec.ts)

![Captura de QA · Tarea aprobada y consultada de nuevo · 25 nov 2026](<qa-evidence/2026-11-25/tareas/04.jpg>)

## Reportes y analítica

| Requisito funcional | Estado actual |
| --- | --- |
| Comparar el desempeño de la finca con el periodo anterior. | Disponible. La pestaña Resumen abre con lo que va bien y lo que necesita atención. Compara producción, rendimiento, rechazo, agua, incidencia, labores, prevención, registros y, para administradores, gastos, ingresos y margen. Nombra los bloques con el valor mayor y el menor. El periodo anterior tiene la misma cantidad de días. |
| Seguir la tendencia de cada indicador. | Disponible en **Tendencias**. Cubre los doce meses que terminan con el periodo e indica si cada indicador mejora, empeora o se mantiene, con el cambio por bloque. Los costos son solo para administradores. |
| Filtrar los reportes por periodo, campo y bloque. | Disponible en todas las pestañas salvo Historial, que conserva sus filtros. El periodo admite hasta 366 días entre fechas y usa la fecha de Colombia. |
| Analizar la producción por bloque. | Disponible. Compara estimado y cosechado, rechazo, calidad y rendimiento. Los pesos se convierten a kg; cajas, racimos y unidades se mantienen separados. |
| Analizar las plagas y enfermedades por problema y bloque. | Disponible en **Plagas y enfermedades**. Muestra la evolución mensual de cada problema, qué sube y qué baja, la incidencia por bloque y mes, el estado de los hallazgos y la prevención cumplida. La incidencia divide plantas afectadas entre inspeccionadas y excluye anuladas y descartadas. Muestra bloques sin inspección y visitas vencidas al día de la consulta. |
| Analizar gastos, ingresos y margen de un periodo. | Disponible solo para administradores. El presupuesto se compara por meses completos y solo cuando el reporte abarca toda la finca. |
| Sumar el fertilizante aplicado. | Disponible en **Nutrición**, por producto y por bloque, con la comparación del periodo anterior. Separa kg y L. |
| Comparar entradas, salidas y existencias. | Disponible en **Inventario** para toda la finca. Muestra lo disponible hoy y los productos bajo el mínimo, sin costos. La demostración no guarda movimientos y lo indica. |
| Consultar la ficha de un bloque. | Disponible en **Ficha de bloque** para cualquier miembro. Reúne área, surcos, plantas estimadas, ciclos, estado sanitario, humedad por sector y último análisis de suelo con los resultados del periodo. El margen es solo para administradores. |
| Imprimir un reporte o guardarlo en PDF. | Disponible en todas las pestañas salvo Historial, con el diálogo de impresión del navegador. El papel lleva finca, periodo, campo o bloque y fecha de generación, sin menú ni botones. |
| Consultar eventos de la finca por actividad, bloque, rango de fechas y búsqueda. | Disponible en Historial. Lista ordenada por fecha, detalle con autor, ubicación, notas, fotos y referencias de archivos. |
| Exportar cada reporte. | Disponible en CSV por pestaña. La ficha de bloque se guarda en PDF. El escape de celdas protege los prefijos de fórmula. |
| Comparar plan de riego y volumen aplicado por sector, bloque y periodo. | Disponible en Agua. Se distinguen volumen medido y estimado, lluvia y déficit de balances registrados, humedad, varianza y cumplimiento. |
| Ampliar los reportes a la operación. | Parcial. Las labores cuentan por estado y fecha programada. Faltan las horas trabajadas, la ficha por ciclo, los filtros guardados y el envío programado. |

**Reglas de cálculo**

- Cumplimiento del estimado: `(cosechado + rechazado) / estimado`, solo con registros que tienen estimado.
- Rechazo: `rechazado / (cosechado + rechazado)`.
- Rendimiento: cosechado en el periodo dividido entre el área de los bloques cosechados. Excluye las cosechas de campo completo y los bloques sin área.
- Los conteos de cosechas e inspecciones suman los registros estructurados y los eventos de campo de la misma actividad. El tablero cuenta solo los registros estructurados de cosecha, así que su conteo puede ser menor. Las cantidades sí coinciden.
- El tablero, el reporte y la demostración suman los pesos en kg y dejan aparte cajas, racimos y unidades. Las API del mapa y del tablero conservan cada unidad registrada en `harvestByUnit`, sin convertir t, lb ni g. La del mapa omite las cosechas de campo completo, que no pertenecen a un bloque.
- Labores completadas: `completadas / programadas` en el periodo, por fecha programada. Excluye las canceladas y las visitas retiradas. Un trabajador solo cuenta las suyas, como en Mi trabajo de hoy. Una tarea de campo completo cuenta en la finca y en su campo, no en un bloque.
- Prevención cumplida: `completadas / programadas`, por fecha programada.
- Un indicador mejora o empeora según su sentido: más rechazo o más incidencia es peor. Un cambio menor que 1% o que 0,3 puntos se lee como estable, salvo en Moko y Fusarium, donde cuenta cualquier cambio. Los gastos no se califican.
- En «Lo que necesita atención» van primero Moko y Fusarium con plantas afectadas, después las visitas vencidas, el problema que más sube y los indicadores que empeoran. Son reglas fijas sobre los datos del reporte y no un diagnóstico.
- El último mes de una tendencia termina con el periodo. Si está incompleto, la página lo avisa y no lo usa para nombrar el mes más alto y el más bajo. En los costos, cada mes está completo.
- Un mes sin inspecciones o sin tareas aparece sin dato y no como cero.
- El agua aplicada suma las ejecuciones por su fecha de inicio, aunque su plan sea de otro periodo.
- Los días empiezan y terminan a medianoche en Colombia en el tablero, las tareas, la fecha de cosecha, los reportes y el historial, sea cual sea la zona horaria del dispositivo.
- La ficha de bloque toma estado sanitario, humedad, ciclos y suelo del día de la consulta, con las mismas reglas del mapa. El periodo solo cambia producción, agua, sanidad, labores y margen.
- Nutrición suma la cantidad vigente de cada aplicación registrada en Fertilización, con sus correcciones, en la fecha en que se aplicó. No incluye los eventos de fertilización del historial, que no guardan producto ni cantidad; por eso el conteo del Resumen puede ser mayor.
- En Inventario, una salida por aplicación cuenta el día de la aplicación; los demás movimientos, el día del registro. Corregir una aplicación crea un movimiento por la diferencia el día de la corrección: una entrada si baja la cantidad y una salida si sube. Nutrición muestra la cantidad corregida el día de la aplicación, así que ambos reportes pueden diferir en un mismo periodo. Lo disponible excluye los lotes vencidos.
- El CSV contiene lo que muestran los filtros. En Producción, también el filtro de unidad. Los valores negativos, como un margen, se exportan como números.

En `farm-report`, `production.blocks` y `health.problems` también incluyen los bloques y problemas con registros solo en el periodo anterior o, en los problemas, en los meses de la tendencia. Sus totales del periodo llegan en cero.

Los datos provienen de `GET /api/v1/analytics/farm-report` y `GET /api/v1/finances/report`, con los parámetros `farmId`, `from`, `until`, `fieldId` y `blockId`. Sin fechas, abarcan los últimos 30 días. La ficha añade `GET /api/v1/analytics/block-sheet`, con `farmId` y `blockId`, y responde 404 si el bloque es de otra finca. Nutrición usa `GET /api/v1/analytics/nutrition-report`, con los mismos parámetros del reporte de finca, e Inventario `GET /api/v1/analytics/inventory-report`, sin campo ni bloque.

**Carga con varios años de historial**

Medición del 31 de diciembre de 2026 con una finca sintética de 40 bloques. Cada bloque suma por año 24 cosechas, 24 inspecciones, 52 lecturas de humedad, un ciclo con tres jornadas de siembra, dos análisis de suelo, seis planes de fertilización con su tarea y un seguimiento, y 12 aplicaciones con su salida de inventario y su gasto. No incluye planes recurrentes ni correcciones, y los textos libres son cortos, así que `/fertilization` puede pesar más en una finca real.

| Consulta | Consultas SQL | Mediana con 1 año | Mediana con 5 años | Respuesta con 1 año | Respuesta con 5 años |
| --- | --- | --- | --- | --- | --- |
| `/planting` | 11 | 37 ms | 47 ms | 77 kB | 381 kB |
| `/fertilization` | 12 | 69 ms | 165 ms | 619 kB | 3.108 kB |
| `/inspections` | 2 | 34 ms | 85 ms | 657 kB | 3.290 kB |
| `/monitoring-records` | 47 | 63 ms | 178 ms | 1.842 kB | 9.218 kB |
| `/analytics/map` | 11 | 40 ms | 172 ms | 87 kB | 87 kB |

- El número de consultas no crece con los años. En `/monitoring-records` depende de los bloques y campos que aparecen en los registros, porque se cargan uno por uno.
- Los tamaños son del JSON sin comprimir. Con gzip, `/monitoring-records` baja a unos 263 kB, aunque el servidor y el navegador procesan el JSON completo.
- Los tiempos son la mediana de cinco solicitudes con MockMvc y PostGIS 16 en un portátil Apple M3 que ejecutaba otras pruebas a la vez. Incluyen SQL y JSON, no la red. Sirven para comparar, no como tiempos de producción.
- [La prueba](../src/test/java/com/yourco/agro/AnalyticsLoadPostgresTest.java) repite la medición, escribe los valores en su salida y falla si una consulta supera su límite.

![Mockup · Resumen y comparación de indicadores](<mockups/16_Reportes_y_analitica.png>)

**Funciones probadas**

- Consultar cada pestaña, filtrar por bloque, exportar producción, rechazar un periodo inválido y ocultar costos a un trabajador. Las pruebas de servidor cubren conversión de pesos, fechas de Colombia, visitas vencidas, presupuesto y permisos. [Reportes en Playwright](../frontend/tests/reports.spec.ts) · [Totales, fechas y CSV con API simulada](../frontend/tests/report-consistency.spec.ts) · [Reporte de finca en PostgreSQL](../src/test/java/com/yourco/agro/FarmReportPostgresTest.java) · [API de costos](../src/test/java/com/yourco/agro/FinanceApiTest.java)
- Abrir la ficha de un bloque, reintentar tras un fallo, ocultar el margen a un trabajador e imprimir sin navegación ni controles. [Ficha e impresión con API simulada](../frontend/tests/block-sheet.spec.ts) · [Ficha de bloque en PostgreSQL](../src/test/java/com/yourco/agro/BlockSheetPostgresTest.java)
- Sumar fertilizante por producto y unidad, comparar movimientos de inventario, exportar y reintentar tras un fallo. [Nutrición e inventario con API simulada](../frontend/tests/input-reports.spec.ts) · [Insumos en PostgreSQL](../src/test/java/com/yourco/agro/FarmReportInputsPostgresTest.java) · [Aplicaciones corregidas](../src/test/java/com/yourco/agro/FarmReportCorrectionsPostgresTest.java)
- Elegir el evento de riego, comprobar que queda una fila, descargar el CSV y validar únicamente la fila filtrada y el encabezado. La suite general aprobó el filtrado y la exportación en escritorio y móvil el 25 de noviembre. En el recorrido independiente de las 15:58, el encabezado cambió y la prueba se detuvo antes del filtro. La prueba actual busca **Reportes y analítica**. [Prueba por módulo](../frontend/qa/modules/reportes.spec.ts) · [Suite general](../frontend/tests/app.spec.ts) · [Resultados, capturas y video](qa-evidence/README.md#reportes)
- Reconocer el panel de consumo, aplicar filtro por sector y descargar el CSV. La prueba PostgreSQL verifica la comparación planificado/aplicado, el origen del volumen y los datos del balance. La unitaria comprueba el escape de comillas y de prefijos de fórmula. [Consumo en Playwright](../frontend/tests/irrigation.spec.ts) · [Analítica de riego en PostgreSQL](../src/test/java/com/yourco/agro/IrrigationPostgresTest.java) · [Formato CSV](../frontend/src/lib/domain.test.ts)

![Captura de QA · Historial de labores y filtros · 25 nov 2026](<qa-evidence/2026-11-25/reportes/01.jpg>)

## Centro agronómico

| Requisito funcional | Estado actual |
| --- | --- |
| Consultar hallazgos sanitarios activos, humedad fuera de rango y disponibilidad de análisis de suelo por bloque. | Disponible. Se puede actualizar el análisis, alternar capas, seleccionar el bloque y abrir los módulos de seguimiento. |
| Buscar guías y abrir sus módulos de destino. | Disponible para riego, fertilización, sanidad y cosecha. [Guías agronómicas aplicadas](guias-agronomicas-aplicadas.md) |
| Configurar guías por cultivo y gestionar el seguimiento y el cierre de recomendaciones. | Pendiente. Falta un flujo que convierta un hallazgo en una recomendación revisada y un trabajo asignable. |

![Mockup · Propuesta del centro agronómico](<mockups/14_Centro_agronomico_IA.png>)

**Funciones probadas**

- Mostrar las cuatro guías, filtrar por «trazabilidad», comprobar que solo permanecen las coincidencias y navegar a Fertilización. El recorrido histórico grabado aprobó los tres pasos. En la revalidación de las 15:58 se verificaron el encabezado y los accesos y falló el selector de la primera captura. [Prueba por módulo](../frontend/qa/modules/centro-agronomico.spec.ts) · [Resultados, capturas y video](qa-evidence/README.md#centro-agronomico)

La implementación está en [Reportes](../frontend/src/pages/Reports.tsx) y, para el Centro agronómico, en [Operaciones](../frontend/src/pages/Operations.tsx).

![Captura de QA · Guías y accesos del centro agronómico · 25 nov 2026](<qa-evidence/2026-11-25/centro-agronomico/01.jpg>)

## Sensores y alertas

| Requisito funcional | Estado actual |
| --- | --- |
| Registrar sensores y consultar lecturas por dispositivo y periodo. | Disponible por API. Se registran humedad del suelo y del aire y temperatura del suelo y del aire, con fecha de medición. |
| Evaluar reglas por umbral y consultar alertas de la finca. | Disponible por API. Se configura métrica, umbral, comparación, severidad y bloque opcional. La API genera alertas por coincidencia, admite filtrar por estado y permite reconocer una alerta. |
| Conectar dispositivos en campo y administrar reglas y tendencias desde la interfaz. | Pendiente. Falta el ingreso automático de telemetría de equipos externos y la gestión de reglas y lecturas de sensor desde una vista dedicada. |

La prueba crea un sensor y una regla de humedad mínima, ingresa una lectura
inferior al umbral, verifica una alerta abierta y comprueba el filtro por
estado. Pasó en Gradle el 26 de noviembre. Queda por cubrir el reconocimiento
de alertas y la consulta de series por rango de fechas.
[API de telemetría](../src/main/java/com/yourco/agro/telemetry/TelemetryController.java) ·
[Prueba de API agrícola](../src/test/java/com/yourco/agro/AgriculturalApiTest.java) ·
[Resultados](test-results.md)

La API rechaza con `400` una lectura fechada más de cinco minutos por delante del
servidor y responde `404` si el sensor no existe. El mapa omite las lecturas con
fecha futura que ya estuvieran guardadas.

## Trabajadores y cuadrillas

| Requisito funcional | Estado actual |
| --- | --- |
| Consultar personal, asignaciones de la jornada y distribución de labores. | Hay una vista de demostración y una consulta conectada de miembros para administrador y supervisor, con tareas del día. La vista restringida muestra el perfil propio. |
| Crear y editar cuadrillas con integrantes de la finca, registrar asistencia diaria y horas y controlar el acceso. | Implementado en código. Administrador y supervisor pueden crear y editar cuadrillas y registrar o corregir asistencia. La consulta de los demás roles se limita a su propia cuadrilla y asistencia. [Interfaz](../frontend/src/components/ConnectedWorkers.tsx) · [Controlador](../src/main/java/com/yourco/agro/workforce/WorkforceController.java) · [Migración](../src/main/resources/db/migration/V27__workforce.sql) |
| Asignar labores a cuadrillas y usar la asistencia para reportar jornales. | Pendiente. Las tareas se asignan individualmente. Falta el cierre de asistencia, la liquidación o exportación de jornales y su conexión con el costo real. |

**Funciones cubiertas por pruebas**

- Alta y edición de cuadrilla, unicidad de nombre, pertenencia de los integrantes, prevención de doble asignación, aislamiento por finca y conflicto de versión. Asistencia por persona y fecha, registro de horas, validación de estado, edición, permisos y consulta acotada al trabajador. [Pruebas de API](../src/test/java/com/yourco/agro/WorkforceApiTest.java)
- Crear una cuadrilla con el usuario de QA, registrar 7,5 horas, editar a 8 y comprobar la cuadrilla y las horas tras recargar. [Recorrido con la API local](../frontend/tests/farm-administration-live.spec.ts) · [Resultados](test-results.md) · [Pantallazos y video](qa-evidence/README.md#administración-de-finca)

![Mockup · Personal, cuadrillas y asistencia](<mockups/17_Trabajadores_y_cuadrillas.png>)
![Captura de QA · Personal y cuadrillas en PostGIS de QA · 26 nov 2026](<qa-evidence/2026-11-26/conectado/desktop/personal.jpg>)

## Inventario de insumos

| Requisito funcional | Estado actual |
| --- | --- |
| Consultar existencias, disponibilidad, lotes, vencimientos y movimientos. | Implementado en código. La vista conectada muestra existencias por producto, lotes, alertas por mínimo y vencimiento, movimientos paginados y exportación de existencias. |
| Registrar productos, lotes y entradas o salidas con cantidades válidas y responsables. | Implementado en código. Administrador y supervisor pueden crear productos, lotes y movimientos desde la interfaz. La API aplica unicidad de códigos, saldo no negativo y trazabilidad de autor y saldo. Para reintentos de la misma operación usa un identificador de solicitud. [Interfaz](../frontend/src/components/ConnectedInventory.tsx) · [Controlador](../src/main/java/com/yourco/agro/inventory/InventoryController.java) · [Servicio](../src/main/java/com/yourco/agro/inventory/InventoryService.java) · [Migración](../src/main/resources/db/migration/V25__inventory.sql) |
| Ajustar las existencias de un lote con motivo. | Disponible para administrador y supervisor desde **Lotes**. El ajuste suma o resta una cantidad, exige motivo y respeta el saldo no negativo. Si el saldo cambió desde que se abrió el formulario, el servidor rechaza el ajuste para que se revise el saldo actual. El historial lo distingue de entradas y salidas, y guarda autor, fecha y motivo. Un ajuste no crea un gasto en Costos. [Migración](../src/main/resources/db/migration/V66__inventory_adjustment_reasons.sql) |
| Vincular la salida de insumos con aplicaciones, registrar costos y gestionar almacenes. | Pendiente. Falta asociar consumos y devoluciones con riego, fertilización o tratamientos, definir traslados por almacén y definir reglas de despacho o retiro para lotes vencidos. |

**Funciones cubiertas por pruebas**

- Normalizar código, registrar lotes vencidos o próximos a vencer, distinguir saldo físico y disponible, alertar por mínimo, aceptar reintentos idénticos, rechazar reutilización con datos distintos y aplicar permisos. La prueba concurrente verifica que dos retiros simultáneos respeten el saldo. [Pruebas de API](../src/test/java/com/yourco/agro/InventoryApiTest.java)
- En PostgreSQL, cuatro envíos simultáneos del mismo retiro guardan uno solo, los retiros simultáneos se detienen en el saldo del lote y la suma de movimientos coincide con el saldo. El agrónomo y el trabajador consultan los movimientos sin costos. [Pruebas en PostgreSQL](../src/test/java/com/yourco/agro/InventoryPostgresTest.java)
- Un ajuste sin motivo, sin permiso, de otra finca, mayor que el saldo o calculado sobre un saldo desactualizado se rechaza. Repetir el mismo envío lo guarda una vez, y el identificador no sirve para otro motivo ni para un movimiento normal. [Pruebas en PostgreSQL](../src/test/java/com/yourco/agro/InventoryPostgresTest.java) · [Playwright con API simulada](../frontend/tests/farm-administration.spec.ts)
- Crear producto y lote, registrar entrada y salida, recargar para verificar saldo de 10 kg y consultar el lote de la salida en el historial. Queda por verificar en navegador la exportación y paginación. [Recorrido con la API local](../frontend/tests/farm-administration-live.spec.ts) · [Resultados](test-results.md) · [Pantallazos y video](qa-evidence/README.md#administración-de-finca)

![Mockup · Existencias, alertas y movimientos](<mockups/18_Inventario.png>)
![Captura de QA · Existencias y movimientos en PostGIS de QA · 26 nov 2026](<qa-evidence/2026-11-26/conectado/desktop/inventario.jpg>)

## Costos y rentabilidad

| Requisito funcional | Estado actual |
| --- | --- |
| Consultar gastos, ingresos, margen por bloque y ejecución del presupuesto mensual. | Implementado en código para el administrador. La vista conectada muestra el resumen mensual en COP, categorías de gasto, presupuesto y margen por bloque. Exporta los movimientos del mes en CSV. |
| Registrar o corregir gastos e ingresos y guardar un presupuesto mensual. | Implementado en código. Los formularios conectados permiten registrar o corregir movimientos y guardar el presupuesto. La API valida categoría y ubicación, identifica el alta para reintentos y controla la versión en ediciones. [Interfaz](../frontend/src/components/ConnectedCosts.tsx) · [Controlador](../src/main/java/com/yourco/agro/finances/FinanceController.java) · [Migración](../src/main/resources/db/migration/V26__farm_finances.sql) |
| Consultar quién corrigió un gasto o ingreso, cuándo, por qué y qué decía antes. | Disponible para el administrador. Al editar un movimiento se pide el motivo y **Ver correcciones** muestra cada cambio con autor, fecha, motivo y valores antes y después, aunque el movimiento haya pasado a otro mes. El gasto de una aplicación de fertilización muestra las correcciones que cambiaron su costo. Los cambios anteriores a este historial no conservaron sus valores, y la pantalla avisa cuando hay ediciones sin ellos. Un cliente de la API que no envía el motivo puede corregir y la corrección queda sin él. [Interfaz](../frontend/src/components/FinanceCorrections.tsx) · [Migración](../src/main/resources/db/migration/V65__financial_entry_corrections.sql) |
| Calcular costo por kg o ha con datos conectados y vincularlo con insumos, jornales y cosecha. | Pendiente. Falta imputar consumos y mano de obra, incorporar cantidades de cosecha y habilitar el cierre mensual sobre datos de la finca. |

**Funciones cubiertas por pruebas**

- Calcular totales mensuales en COP, excluir movimientos de otro mes, obtener el margen por bloque y el gasto por categoría, crear o actualizar presupuesto, repetir un alta sin duplicados, editar con control de versión y rechazar permisos insuficientes, bloque ajeno y categoría incompatible. [Pruebas de API](../src/test/java/com/yourco/agro/FinanceApiTest.java)
- En PostgreSQL, el mismo envío repetido o simultáneo cuenta un solo gasto, también cuando lo genera una aplicación de fertilización o un tratamiento fitosanitario. Ninguna consulta ni escritura de costos responde a supervisor, agrónomo, trabajador o persona ajena a la finca. [Pruebas en PostgreSQL](../src/test/java/com/yourco/agro/FinancePostgresTest.java)
- Corregir un gasto y cambiarlo de mes conserva autor, fecha, motivo y valores anteriores. Guardar los mismos valores no deja corrección, dos correcciones simultáneas guardan una sola con su historial y otra finca no puede consultarlo. [Pruebas en PostgreSQL](../src/test/java/com/yourco/agro/FinancePostgresTest.java) · [Playwright con API simulada](../frontend/tests/farm-administration.spec.ts)
- Si se pierde la respuesta al registrar un movimiento, el formulario pide guardar de nuevo y reutiliza el identificador del envío para no duplicarlo. Si se cierra sin confirmar, el mes se vuelve a cargar. [Playwright con API simulada](../frontend/tests/farm-administration.spec.ts)
- Registrar un gasto de jornal y un ingreso por venta, definir presupuesto mensual y comprobar ambos movimientos y el presupuesto tras recargar. Queda por verificar la exportación en navegador. [Recorrido con la API local](../frontend/tests/farm-administration-live.spec.ts) · [Resultados](test-results.md) · [Pantallazos y video](qa-evidence/README.md#administración-de-finca)

![Mockup · Presupuesto y rentabilidad por bloque](<mockups/19_Costos_y_rentabilidad.png>)
![Captura de QA · Resumen financiero en PostGIS de QA · 26 nov 2026](<qa-evidence/2026-11-26/conectado/desktop/costos.jpg>)
