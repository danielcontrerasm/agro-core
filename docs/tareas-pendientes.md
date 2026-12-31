# Tareas pendientes por módulo

Revisión del código y de las guías del 30 de diciembre de 2026, sobre la rama
`feat/water-ai-simulator`. Las tareas salen de leer el código. Las marcadas ya
están corregidas y probadas. No se midieron tiempos de respuesta.

| Prioridad | Criterio |
| --- | --- |
| **P1** | Un dato puede salir mal o perderse. |
| **P2** | Rendimiento o mantenimiento. El costo crece con el historial de la finca. |
| **P3** | Función que falta. Los ID `AGR-*` remiten a la [auditoría de cobertura](cobertura-requisitos-agronomicos-v2.md). |

## Por dónde empezar

1. `RIE-01` Revisar los balances que el listado marca.
2. `COS-T4` Comprobar los datos de producción y migrar las cantidades a decimales exactos.
3. `TRA-02` y `TRA-03` Medir con una finca de varios años y paginar los historiales.

## Transversales

- [x] **TRA-01 · P1 · Unificar la fecha de negocio.** `FarmBusinessDate` ya resuelve la fecha en Colombia, pero varios módulos usan UTC o la zona del servidor. Con UTC, desde las 19:00 en Colombia el sistema ya está en el día siguiente. Corregir `InspectionMonitoringService`, `InspectionService.healthStatus`, `InspectionLaboratoryService`, `AnalyticsService`, `IrrigationService`, `IrrigationRecurrenceJob` y `PlantingCalendarService`. Probar un registro de las 20:00. **Hecho.** La fecha de los controles de calibración sigue en UTC, como define la guía de riego.
- [ ] **TRA-02 · P2 · Medir antes de optimizar.** Crear una finca de QA con varios años de historial y registrar número de consultas, tiempo y tamaño de respuesta de `/irrigation`, `/planting`, `/fertilization`, `/inspections`, `/monitoring-records` y el mapa. Fijar un límite de consultas en las pruebas PostGIS. **Parcial.** Una prueba PostGIS comprueba que el número de consultas no crece con el historial. Faltan tiempos y tamaños de respuesta.
- [ ] **TRA-03 · P2 · Paginar los historiales.** Los listados de esos módulos devuelven todo el historial. Añadir período, límite y orden estable sin romper a los clientes actuales.
- [ ] **TRA-04 · P2 · Ejecutar las pruebas en cada PR.** El repositorio no tiene flujos de GitHub Actions. Incluir Gradle con PostGIS, unitarias y compilación del frontend. **Parcial.** El flujo `tests.yml` está escrito, pero falta publicarlo con una cuenta que tenga el permiso `workflow`.
- [x] **TRA-05 · P2 · Cargar las páginas bajo demanda.** `App.tsx` importa todas las páginas al inicio. Usar `React.lazy` por módulo y comparar el tamaño del paquete. **Hecho.** El paquete inicial pasó de 333 a 165 kB comprimidos.
- [x] **TRA-06 · P2 · Actualizar las guías.** `docs/README.md` aún da por pendiente vincular fertilización con existencias y costos, que ya funciona. La tabla de la auditoría conserva `AGR-SAN-03` y `AGR-SAN-05` como pendientes aunque ya se implementaron. **Hecho.** Se corrigió `docs/README.md`. La tabla de la auditoría conserva a propósito el diagnóstico inicial, así que no se cambió.

## Finca, campos y bloques

- [x] **FIN-01 · P1 · Proteger el historial al borrar.** Borrar un campo o bloque puede eliminar en cascada sus ciclos, cosechas, inspecciones y análisis. Los tratamientos contabilizados y las resiembras lo impiden con un `409`. Las tareas, los planes de riego y las aplicaciones de fertilizante también lo impiden en la base, pero `FarmLocationErrors` no traduce ese error. Responder `409` siempre que haya historial y ofrecer archivar. **Hecho.** Campos y bloques responden `409`. Archivar es una función nueva y queda pendiente. Borrar la finca completa conserva su comportamiento.
- [x] **FIN-02 · P2 · Filtrar por finca en la consulta.** Sin `farmId`, `FieldController`, `BlockController` y `RowController` leen los registros de todas las fincas y filtran después en memoria. No exponen datos ajenos, pero el costo crece con toda la base. **Hecho.**
- [ ] **FIN-03 · P2 · Mover la lógica a servicios y responder con DTO.** Los controladores consultan repositorios y devuelven entidades JPA.
- [ ] **FIN-04 · P3 · Editar geometrías** de campo, bloque y surco, con validación y registro de cambios.

## Siembra

- [x] **SIE-01 · P2 · Reducir las consultas del listado.** `PlantingService.presentCycle` hace unas seis consultas por ciclo. Cargar etapas, controles, planes y resúmenes por lote. **Hecho.**
- [ ] **SIE-02 · P2 · Dividir `Planting.tsx` y `PlantingService`.** Tienen 1.230 y 731 líneas. Separar ciclos, material, planes y establecimiento.
- [ ] **SIE-03 · P3 · Permitir reevaluar el sitio** y exigir el cierre de las mitigaciones obligatorias (`AGR-SIE-01`).
- [ ] **SIE-04 · P3 · Completar la trazabilidad del lote** con código de recepción, documentos e historial de uso (`AGR-SIE-02`).
- [ ] **SIE-05 · P3 · Registrar subáreas geográficas** por jornada y detectar solapamientos (`AGR-SIE-03`, `AGR-SIE-04`).
- [ ] **SIE-06 · P3 · Generar tareas desde el calendario** para preparación, siembra y resiembra (`AGR-SIE-08`).
- [ ] **SIE-07 · P3 · Modelar la sucesión** madre, hijo y nieto (`AGR-SIE-07`).

## Riego y agua

- [x] **RIE-01 · P1 · Revisar los balances hídricos antiguos.** Algunos pueden guardar m³ como déficit en mm. Identificarlos y decidir su corrección antes de usarlos (`AGR-AGU-08`). **Hecho.** El listado marca los balances sospechosos con `deficitNeedsReview`. Falta que una persona revise y corrija cada uno.
- [x] **RIE-02 · P1 · Fijar la zona horaria de la recurrencia.** `IrrigationRecurrenceJob` no declara zona, a diferencia del pronóstico de cosecha. Hacerlo junto con `TRA-01`. **Hecho.**
- [x] **RIE-03 · P2 · Reducir las consultas de `/irrigation`.** Cada plan suma dos o tres consultas. Cada recurrencia diaria consulta hasta 31 fechas una por una, más tres conteos. **Hecho.** La humedad aún se consulta por sector.
- [ ] **RIE-04 · P2 · Separar el listado de riego.** Una sola respuesta trae 11 colecciones, con hasta 200 mediciones manuales por sector. Cargar mediciones, mantenimiento y calidad del agua al abrir cada vista.
- [ ] **RIE-05 · P2 · Filtrar el consumo por fecha en la base.** `AnalyticsService.waterUsage` lee todos los planes y ejecuciones de la finca y descarta por fecha en Java. **Parcial.** Las ejecuciones ya se filtran en la base. La fecha de los planes está dentro de un JSON y necesita una columna propia.
- [ ] **RIE-06 · P2 · Dividir `IrrigationService`.** Separar programación, recurrencia, mediciones y activos, y sustituir `Map<String,Object>` por DTO.
- [ ] **RIE-07 · P3 · Modelar la red hidráulica** entre fuentes, activos y sectores (`AGR-AGU-03`).
- [ ] **RIE-08 · P3 · Registrar permisos de agua, captaciones y pérdidas** por fuente (`AGR-AGU-01`, `AGR-AGU-07`).
- [ ] **RIE-09 · P3 · Inspeccionar drenajes por tramo** y crear la orden de mantenimiento desde la incidencia (`AGR-AGU-04`).
- [ ] **RIE-10 · P3 · Validar Water AI a campo abierto.** Hoy se basa en un solo ensayo bajo cubierta y no sirve para decidir riegos.

## Fertilización

- [x] **FER-01 · P1 · Exigir un método compatible.** La interpretación compara nutriente y unidad, pero ignora el método de laboratorio. Dos métodos distintos pueden recibir el mismo rango (`AGR-NUT-02`). **Hecho.** Los rangos anteriores no tienen método y dejan de interpretar: hay que crear un perfil nuevo.
- [x] **FER-02 · P1 · Conservar la interpretación aplicada.** Se recalcula en cada lectura con el perfil vigente, así que un perfil nuevo cambia la lectura de análisis antiguos. **Hecho.**
- [x] **FER-03 · P2 · Reducir las consultas del listado.** Cada plan consulta aplicaciones, ocurrencias y seguimientos. Cada análisis consulta cultivo, perfil y revisión. **Hecho.**
- [ ] **FER-04 · P2 · Dividir `FertilizationService` y `Fertilization.tsx`.** Tienen 718 y 932 líneas. Separar análisis, perfiles, planes y aplicaciones.
- [ ] **FER-05 · P3 · Corregir una aplicación** con motivo y ajuste de existencias enlazado (`AGR-NUT-07`).
- [ ] **FER-06 · P3 · Agrupar los planes en un programa** por ciclo (`AGR-NUT-03`).
- [ ] **FER-07 · P3 · Registrar condiciones de campo y prerrequisitos** antes de aplicar (`AGR-NUT-04`).
- [ ] **FER-08 · P3 · Seguir la muestra y comparar suelo y foliar** en series separadas (`AGR-NUT-01`, `AGR-NUT-08`).

## Inspecciones, plagas y enfermedades

- [x] **SAN-T1 · P2 · Acotar el estado sanitario.** `healthStatus` carga todas las inspecciones del bloque, y el mapa lo repite por cada bloque. Consultar solo la última visita válida de cada foco. **Hecho.**
- [x] **SAN-T2 · P2 · Resolver el mapa por lotes.** `AnalyticsService.map` consulta riego, sanidad, cosecha y suelo bloque por bloque. **Hecho.** La humedad aún se consulta por sector.
- [ ] **SAN-T3 · P3 · Versionar los protocolos** por cultivo y problema y vincularlos a cada visita (`AGR-SAN-01`).
- [ ] **SAN-T4 · P3 · Distinguir métricas por unidad de observación** en plantas, hojas, trampas y área (`AGR-SAN-02`).
- [ ] **SAN-T5 · P3 · Añadir fichas de síntomas por órgano** (`AGR-SAN-08`).
- [ ] **SAN-T6 · P3 · Reunir fotos colombianas etiquetadas** para evaluar el clasificador. Los datos actuales son de otros países.

## Prevención

- [x] **PRE-T1 · P1 · Incluir la evidencia en el CSV.** En modo conectado, el listado no trae las evidencias y el archivo las omite si no se abrió antes el detalle (`AGR-PRE-07`). **Hecho.**
- [ ] **PRE-T2 · P3 · Elegir y cambiar responsables** desde la pantalla (`AGR-PRE-02`).
- [ ] **PRE-T3 · P3 · Programar medidas recurrentes** y avisar vencimientos (`AGR-PRE-02`).
- [ ] **PRE-T4 · P3 · Subir archivos de evidencia** en lugar de escribir una referencia (`AGR-PRE-03`).
- [ ] **PRE-T5 · P3 · Conservar la versión de las instrucciones** usada en cada asignación (`AGR-PRE-01`).

## Monitoreo y sensores

- [x] **MON-01 · P1 · Controlar ediciones simultáneas.** `CropMonitoringRecord` no tiene versión: si dos personas editan una cosecha, prevalece la última sin aviso. Responder `409`. **Hecho.** La versión es opcional para no romper a otros clientes.
- [x] **MON-02 · P2 · Filtrar por finca en la consulta.** `CropMonitoringRecordService.search` recibe `farmId`, pero lee registros de todas las fincas y filtra en memoria. **Hecho.**
- [x] **MON-03 · P2 · Agrupar las alertas repetidas.** Cada lectura fuera de rango crea una alerta nueva aunque ya haya una abierta para la misma regla. **Hecho.** Una alerta abierta por regla y sensor.
- [ ] **MON-04 · P3 · Autenticar los sensores.** Enviar lecturas exige la sesión de un usuario. Definir credenciales por dispositivo y evitar lecturas duplicadas antes de conectar telemetría de campo.

## Cosecha

- [x] **COS-T1 · P1 · Separar los totales por unidad.** El mapa y el tablero de la API suman kg, cajas y racimos en una sola cifra (`AGR-COS-08`). El tablero web ya los separa. **Hecho.** Con unidades distintas, el total es `null` y el detalle está en `harvestByUnit`.
- [x] **COS-T2 · P1 · Contar una vez las cosechas de campo.** `FarmDashboardRepository.findMonitoringTotals` repite cada cosecha sin bloque por cada bloque del campo: 100 kg en un campo de cinco bloques suman 500. **Hecho.**
- [x] **COS-T3 · P1 · Mostrar la etapa vigente.** `harvestTotals` usa `max(growthStage)`, que devuelve la última etapa por orden alfabético, no por fecha. **Hecho.**
- [ ] **COS-T4 · P2 · Guardar las cantidades como decimales exactos.** Usan `Double`. Migrar a `BigDecimal` y `NUMERIC` tras comprobar los datos existentes.
- [ ] **COS-T5 · P2 · Extraer Cosecha de `Operations.tsx`.** La página reúne varios módulos en 684 líneas.
- [ ] **COS-T6 · P3 · Auditar las correcciones** con autor, motivo, valores anteriores y evidencia (`COS-12`, `AGR-COS-07`).
- [ ] **COS-T7 · P3 · Vincular la tarea con sus cortes** y conciliar estimado y pesado (`COS-09`, `AGR-COS-03`).
- [ ] **COS-T8 · P3 · Seguir lotes, calidad y merma** hasta el despacho (`COS-10`, `AGR-COS-04`, `AGR-COS-05`).
- [ ] **COS-T9 · P3 · Identificar racimos** con cinta, embolse, edad y calibre (`COS-08`, `AGR-COS-01`).
- [ ] **COS-T10 · P3 · Cerrar el ciclo** con su balance productivo (`COS-11`, `AGR-COS-08`).
- [ ] **COS-T11 · P3 · Validar Harvest AI** con registros semanales de fincas reales.

## Para cerrar una tarea

Añadir una prueba que falle antes del cambio, ejecutar la suite del módulo y
actualizar su guía. Las tareas de rendimiento también necesitan la medición de
`TRA-02` antes y después.
