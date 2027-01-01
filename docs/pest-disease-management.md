# Manejo de plagas y enfermedades

El módulo **Plagas y enfermedades** reúne la vigilancia fitosanitaria por bloque y surco, la revisión de hallazgos y el historial de intervenciones. El trabajo preventivo programado se describe en [Medidas preventivas](preventive-management.md).

![Mockup · Mapa, alertas y seguimiento fitosanitario](<mockups/10_Plagas_y_enfermedades.png>)

## Requerimientos funcionales y estado

| ID | Requerimiento | Estado y funcionalidad disponible |
| --- | --- | --- |
| SAN-01 | Consultar y administrar el catálogo de problemas fitosanitarios. | Implementado. Desde Configuración se crean problemas por código y se gestionan nombre, categoría y estado. El catálogo de la API es compartido entre fincas. El filtro del historial y la exportación incluyen los códigos inactivos. |
| SAN-02 | Registrar una inspección con trazabilidad de la observación. | Implementado. Se guarda el problema sospechado, fecha, responsable, bloque, surco opcional, muestra inspeccionada, plantas afectadas, área, síntomas, severidad, método y próxima visita. |
| SAN-03 | Validar los conteos y mostrar por separado incidencia, severidad y área. | Implementado. La incidencia se calcula como `afectadas / inspeccionadas × 100`. Se valida la relación de conteos, el área en hectáreas y la coherencia del surco con el bloque. |
| SAN-04 | Revisar el diagnóstico y registrar el estado del hallazgo. | Implementado. La inspección comienza sospechada. Una persona autorizada puede confirmar, descartar o resolver el hallazgo, con justificación, fecha, autor y control de versión. El detalle conserva los dictámenes sucesivos. |
| SAN-05 | Programar una próxima visita y conservar el vínculo entre inspecciones. | Implementado. El historial señala visitas vencidas hasta registrar un seguimiento válido. Anular el último seguimiento vuelve a dejar pendiente la visita de origen cuando corresponde. El seguimiento conserva el problema y la ubicación y permite navegar entre inspección original y posteriores. |
| SAN-06 | Registrar tratamientos y conservar su evidencia. | Implementado. Se registra fecha, descripción, autor, producto y cantidad/unidad opcionales. Se pueden relacionar referencias de imagen, documento o video, y cargar fotos JPEG/PNG con vista previa y descarga autenticada. |
| SAN-07 | Consultar, filtrar y exportar inspecciones y tratamientos. | Implementado. Hay filtros de bloque, problema y fechas, CSV del historial filtrado y CSV de tratamientos con sus referencias. También están disponibles las observaciones y los tratamientos del historial anterior. |
| SAN-08 | Anular una inspección con motivo y preservar su trazabilidad. | Implementado. La anulación requiere permiso, motivo y versión vigente. Se conservan el registro, los tratamientos y la evidencia y se bloquea la incorporación de nuevos adjuntos. |
| SAN-09 | Visualizar el estado sanitario por bloque. | El mapa calcula el estado del bloque a partir de la última visita válida de cada foco independiente y muestra su última delimitación fechada. Desde el detalle se consulta su geometría en cada revisión. |
| SAN-10 | Georreferenciar el foco de un hallazgo. | Implementado en fincas conectadas. Se registra un punto o polígono validado con PostGIS y se conserva su historial a través de las visitas de seguimiento. |
| SAN-11 | Seguir la custodia de las muestras de un foco y conservar su resultado e informe de laboratorio. | Implementado. Cada muestra tiene una referencia propia, visita de origen, matriz y cadena de entregas, envío y recepción. Los resultados y sus informes PDF se consultan desde las visitas del foco. |
| SAN-12 | Tramitar la notificación formal de un foco sospechoso. | El detalle del foco conserva la evaluación, la autorización, el registro del envío y el radicado. La visita inicial y los seguimientos comparten el historial del trámite. |
| SAN-13 | Asignar responsables y enviar recordatorios para las visitas vencidas de un foco. | Cada visita pendiente puede tener una tarea de vigilancia, con responsable, fecha, hora e historial de cambios. Los recordatorios se entregan en la campana del destinatario y enlazan la inspección de origen. |
| SAN-14 | Comparar la evolución de un foco y las intervenciones realizadas. | Desde cualquier visita se consultan las mediciones, muestras y tratamientos de todo el foco por fecha. La gráfica de severidad distingue los métodos de evaluación. |
| SAN-15 | Programar el monitoreo periódico y registrar umbrales de revisión. | Implementado. **Monitoreo** permite crear un plan por bloque y problema, editar el calendario y el umbral, pausar y reanudar. Las visitas actualizan el calendario. Las alertas conservan la incidencia, el umbral aplicado, la inspección de origen y la decisión técnica. |
| SAN-16 | Aprobar, registrar y verificar una intervención. | Implementado. En el detalle de la inspección se registran los estados **Autorizado**, **Pendiente de verificación** y **Verificado**, los responsables y las fechas. Si se autorizó un producto, la ejecución exige su lote. La verificación conserva resultado y observaciones. |
| SAN-17 | Corregir observaciones históricas con trazabilidad. | Implementado. El historial conserva autor original, ubicación, fecha, adjuntos y referencia anterior. Cada corrección guarda motivo, editor, fecha, versión y valores previos y posteriores. |

[Pantalla de inspecciones](../frontend/src/pages/Inspections.tsx) · [Acciones del detalle](../frontend/src/components/InspectionActions.tsx) · [API y reglas de inspección](../src/main/java/com/yourco/agro/inspections/InspectionService.java) · [Criterios de las guías agronómicas](guias-agronomicas-aplicadas.md#inspecciones-plagas-y-enfermedades)

## Focos georreferenciados y dictámenes

Desde **Inspecciones → Ver detalle → Ubicación del foco**, el personal de la finca puede marcar un punto o dibujar un polígono sobre el plano del bloque. También puede introducir coordenadas WGS84. Cada delimitación conserva el método de captura, la precisión opcional en metros, la visita, el autor y la fecha de registro. En una inspección de surco, el punto debe caer sobre su línea y el polígono debe intersectarla. En ambos casos la geometría completa debe quedar dentro del bloque, incluido su borde.

El foco se identifica por la inspección de origen. Las visitas de seguimiento comparten su historial. El mapa sanitario muestra la delimitación más reciente y el detalle permite seleccionar cualquiera de las versiones anteriores. Las inspecciones antiguas muestran **Sin georreferenciar** hasta registrar una delimitación. El mapa ilustrativo del modo demostración carece de coordenadas de campo.

- `GET /api/v1/inspection-focuses?farmId={farmId}` devuelve la última delimitación de cada foco de la finca.
- `GET /api/v1/inspections/{id}/focus` devuelve el identificador del foco y sus revisiones en orden descendente.
- `POST /api/v1/inspections/{id}/focus/revisions` recibe `geometry` en GeoJSON, `captureMethod`, `accuracyMeters` opcional, `version` (cero al comenzar) y `requestId` UUID. El alta devuelve 201 con la URL de la revisión. Un reintento idéntico recupera esa revisión. Una versión desactualizada devuelve 409.
- `GET /api/v1/inspections/{id}/reviews` devuelve los dictámenes de campo con su versión, estado, justificación, autor y fecha. La migración V40 recupera el último dictamen que estaba guardado en cada inspección. Tras anular se puede seguir consultando el historial de dictámenes y delimitaciones.

[Servicio de focos](../src/main/java/com/yourco/agro/inspections/InspectionFocusService.java) · [Pruebas PostGIS](../src/test/java/com/yourco/agro/InspectionFocusPostgresTest.java) · [Recorrido en navegador](../frontend/tests/inspection-focus.spec.ts)

## Mediciones por unidad de observación

La incidencia de la inspección se calcula sobre plantas. En **Ver detalle → Mediciones por unidad de observación**, cualquier integrante de la finca puede añadir otras mediciones de la misma visita. Cada una conserva sus dos cantidades, la unidad, el método, la fecha de la visita y el autor.

| Unidad | Cantidad observada | Cantidad evaluada | Resultado |
| --- | --- | --- | --- |
| Hojas | Hojas afectadas | Hojas evaluadas | Porcentaje por hojas |
| Área | Hectáreas afectadas, iguales a las de la inspección | Hectáreas evaluadas, hasta el área del bloque | Porcentaje por área |
| Trampas | Capturas en las trampas revisadas | Trampas revisadas | Capturas por trampa revisada |

- En hojas y área, la cantidad afectada no puede superar la evaluada.
- Las trampas sin revisión se guardan aparte y no entran en el cálculo.
- Las áreas se comparan con seis decimales.
- Si falta la cantidad evaluada, la medición aparece como **Sin evaluación**.
- Una visita admite una medición por unidad y método. Repetir la misma conserva la original y otra distinta recibe `409`. Las mediciones no se editan. Una inspección anulada solo permite consultarlas.

La API es `GET` y `POST /api/v1/inspections/{id}/measurements`. La gráfica de evolución, el CSV y las alertas siguen usando solo los datos de la inspección. Las escalas foliares por cultivo o problema quedan pendientes del protocolo que defina el responsable técnico.

[Reglas](../src/main/java/com/yourco/agro/inspections/InspectionMeasurementService.java) · [Migración V56](../src/main/resources/db/migration/V56__inspection_measurements.sql) · [Pruebas PostGIS](../src/test/java/com/yourco/agro/InspectionMeasurementPostgresTest.java) · [Recorrido en navegador](../frontend/tests/inspection-measurements.spec.ts)

## Fechas, cambios simultáneos y archivos

- **Fechas.** La próxima visita, el inicio del plan y los resultados de laboratorio se comparan con el día de Colombia, también después de las 19:00, cuando el día UTC ya es el siguiente. La próxima visita puede ser el mismo día de la inspección. La API responde `400` a fechas fuera de los años 1 a 9999.
- **Cambios simultáneos.** Si dos personas cierran o anulan la misma inspección a la vez, se guarda la primera decisión y la otra recibe `409`. Tampoco se añaden seguimientos, tratamientos, fotos ni resultados a una inspección que se está anulando. Tras el conflicto, el detalle muestra el estado guardado. La revisión conserva lo que la persona cambió en el formulario y toma los valores guardados en el resto.
- **Archivos.** Una foto JPEG o PNG cortada o ilegible se rechaza con `415` y no se guarda. Si una foto o un informe supera el límite de carga, la respuesta es `413` e indica el máximo de 10 MB.

## Monitoreo periódico y alertas

Desde **Plagas y enfermedades → Monitoreo**, el administrador, supervisor o
agrónomo crea un plan para un bloque y un problema activo del catálogo.
Indica una fecha de inicio, una frecuencia de 1 a 365 días y, si corresponde,
un umbral de incidencia de 0 a 100 %. El personal de la finca puede consultar
la agenda y registrar una visita con el bloque y el problema precargados.

La fecha inicial queda pendiente hasta registrar una visita. Después se
muestra el siguiente intervalo calculado desde el inicio del plan, tomando la
última inspección no anulada del bloque y problema. También cuentan las
inspecciones que especifican un surco de ese bloque. Las fechas del plan
siguen el calendario de Colombia (`America/Bogota`). Pausar suspende el vencimiento visible y la emisión de nuevas alertas. Desactivar el problema suspende su agenda. Al reactivar el problema, recuperan el calendario los planes que estaban activos.

Al guardar una inspección cuya incidencia **iguala o supera** el umbral de
un plan vigente, se abre una alerta interna con los valores de esa medición.
Editar un umbral solo afecta futuras alertas. Un rol agronómico puede
abrir la inspección de origen y guardar una decisión técnica con fecha,
autor y control de versión. La alerta se conserva si se anula la inspección
y muestra su condición. Las alertas quedan en la pestaña **Monitoreo**.

[Pantalla de monitoreo](../frontend/src/components/InspectionMonitoring.tsx) ·
[API de planes y alertas](../src/main/java/com/yourco/agro/inspections/InspectionMonitoringController.java) ·
[Migración V28](../src/main/resources/db/migration/V28__phytosanitary_monitoring.sql)

### Probar Sanidad AI

El botón **Probar Sanidad AI** de **Monitoreo** abre un simulador de Sigatoka
negra con fincas ficticias. Ordena cinco bloques según su incidencia estimada y
su umbral, los muestra en el mapa y permite revelar la visita siguiente. Funciona
en el navegador, sin consultar la API ni cambiar planes, visitas o alertas.

[Cómo se construyó y qué resultados dio](../ml/sanidad/README.md) ·
[Diseño del piloto](ia/sanidad-ai-sigatoka-negra.md) ·
[Ventana del simulador](../frontend/src/components/SigatokaSimulationDialog.tsx)

### Revisar foto de hoja

El botón **Revisar foto de hoja** de **Monitoreo** compara una foto con hojas
sanas, con Cordana y con Sigatoka. Funciona en el navegador y no guarda ni envía
la foto. Es un prototipo sin fotos de Colombia y no diagnostica.

[Fotos usadas, aciertos y límites](../ml/sanidad/foto/README.md) ·
[Ventana](../frontend/src/components/LeafPhotoDialog.tsx)

## Colección de fotos revisadas para entrenamiento

`GET /api/v1/labeled-inspection-photos?farmId={farmId}&cursor={cursor}&size={size}` lista las fotos de visitas que un agrónomo confirmó o descartó. Sirve para reunir la colección colombiana que necesita [Revisar foto de hoja](#revisar-foto-de-hoja) y, más adelante, los modelos de severidad y plagas.

- Exige el rol ADMIN, SUPERVISOR o AGRONOMIST en la finca. Otro miembro recibe 403.
- `size` va de 1 a 500, con 200 por defecto. La primera petición va sin `cursor`. Para seguir, se envía el `nextCursor` recibido; es `null` cuando no hay más fotos por ahora. Un `size` fuera de rango o un cursor que no se pueda leer devuelven 400.
- El orden es la fecha de la última revisión y, después, el identificador de la foto. Una visita revisada o re-revisada después aparece al final, de modo que guardar el último cursor permite traer luego solo lo nuevo. Una foto re-revisada vuelve a aparecer con su nueva decisión. Si una visita se anula después de revisarla, sus fotos solo dejan de aparecer: una pasada sin cursor reconstruye la colección completa.
- Incluye solo fotos de `photo_asset` de la visita subidas hasta la última revisión, porque las posteriores no las vio el agrónomo. Quedan fuera las fotos de tratamientos, las visitas anuladas, las que siguen en sospecha y las referencias externas de `inspection_evidence`.
- `CONFIRMED` significa que el agrónomo confirmó `problemCode` en esa visita. `DISCARDED` descarta ese problema: es un ejemplo negativo, no prueba que la planta esté sana.
- `crop` y `variety` salen del ciclo de siembra vigente en el surco o, si no hay, en el bloque el día de la visita (calendario de Colombia), y entonces `cropSource` es `CYCLE`. Si la visita no tiene surco y los ciclos de los surcos difieren, o si no hay ciclo sembrado, se usa el cultivo actual del bloque y `cropSource` es `BLOCK`.
- Cada foto trae `contentUrl` para descargarla con la misma sesión y el permiso de la finca, y los identificadores de finca, campo, bloque y surco para reservar fincas completas en la prueba. También trae problema, categoría, plantas inspeccionadas y afectadas y severidad.
- La respuesta no incluye notas de la revisión, síntomas en texto libre ni la identidad de quien revisó.

## Seguimiento de tratamientos

1. Un administrador, supervisor o agrónomo autoriza la intervención desde el
   detalle de la inspección. Si requiere un producto, lo selecciona del
   inventario por código. La autorización solo admite lotes de ese producto.
2. Un integrante de la finca registra la ejecución. Cuando se aplica un
   producto, elige su lote de inventario e indica la cantidad usada. La unidad
   corresponde al producto del lote. La ejecución descuenta el saldo, registra
   el gasto con el costo unitario del lote y aparece en **Tratamientos realizados**.
   Desde el mismo detalle se pueden asociar fotos y referencias.
3. Un rol agronómico verifica el resultado como **Eficaz**, **Parcialmente
   eficaz** o **Sin efecto observado** y deja observaciones. El sistema conserva
   los responsables y las fechas de cada etapa.

El alta directa de tratamientos aplica el mismo descuento y registro de gasto
cuando se utiliza un producto. Las intervenciones sin insumos se registran como
actividades técnicas. La anulación de la inspección conserva en el historial la
aplicación realizada y sus movimientos.

El alta de una autorización acepta `inventoryProductId`. También admite el
nombre en `product` para clientes anteriores. Cuando una autorización solo
tiene un nombre, la ejecución requiere un único producto compatible en la finca.

Las fechas de ejecución conectadas se introducen y muestran en hora de
Colombia. Ese día determina tanto el vencimiento del lote como el periodo del
gasto automático.

La API devuelve `409 Conflict` si se intenta eliminar un bloque, campo o finca
que contiene un tratamiento contabilizado. Así se conservan el tratamiento,
su evidencia y su vínculo con el movimiento y el gasto.

[Pantalla de seguimiento](../frontend/src/components/TreatmentFollowups.tsx) ·
[API de seguimiento](../src/main/java/com/yourco/agro/inspections/TreatmentFollowupController.java) ·
[Migración V29](../src/main/resources/db/migration/V29__inspection_treatment_followups.sql)

![Captura de QA · Tratamiento verificado en escritorio · PostGIS de QA, 26 nov 2026](<qa-evidence/2026-11-26/sanidad/tratamiento-desktop.jpg>)
![Captura de QA · Detalle del mismo tratamiento en móvil · PostGIS de QA, 26 nov 2026](<qa-evidence/2026-11-26/sanidad/tratamiento-mobile.jpg>)

## Resultados de laboratorio

Desde **Plagas y enfermedades → Inspecciones → Ver detalle → Muestras del foco**, cualquier integrante de la finca puede registrar la toma. Cada muestra lleva una referencia única dentro del foco, matriz (por ejemplo, suelo o raíz), lugar de origen, fecha, hora y responsable. La inspección inicial y sus seguimientos comparten las mismas muestras, incluso antes de delimitar el foco en el mapa.

1. Selecciona la muestra y registra sus entregas. Cada movimiento conserva quién entrega, quién recibe, cuándo ocurrió, desde qué inspección se registró y qué usuario lo anotó. Las fechas deben seguir el orden de la cadena.
2. Registra el **Envío al laboratorio** y después la **Recepción en laboratorio**. En la recepción puedes anotar incidencias. Este paso cierra la cadena física y habilita el registro del resultado.
3. En **Resultados de la muestra**, un administrador, supervisor o agrónomo registra el laboratorio, fecha, dictamen y notas. La fecha de resultado puede ir desde el día de recepción hasta el día actual de Colombia. La evaluación de campo conserva su propio historial.
4. En el resultado, selecciona el informe y pulsa **Adjuntar informe**. Se acepta un PDF de hasta 10 MiB por resultado. El sistema conserva el archivo original, el usuario y la fecha de carga. Si se vuelve a enviar el mismo archivo, se conserva la primera carga. Los integrantes de la finca pueden **Descargar informe** incluso después de anular la inspección.

**Resultados de laboratorio** conserva los registros anteriores de la visita y sus referencias. Para vincular uno, abre esa visita y selecciona una muestra recibida del mismo foco. Aparece **Vincular resultado de esta visita** cuando coinciden la referencia y el día de toma, y la fecha del resultado es igual o posterior al día de recepción. El resultado conserva su identificador, autor, observaciones y PDF. Registrar un vínculo requiere que la visita admita escrituras.

**Contrato de la API**

| Operación | Recurso dentro de `/api/v1/inspections/{id}` |
| --- | --- |
| Crear o consultar las muestras del foco de la visita | `POST` o `GET /focus/samples` |
| Registrar un traspaso, envío o recepción | `POST /focus/samples/{sampleId}/custody-events` |
| Consultar o registrar resultados de una muestra | `GET` o `POST /focus/samples/{sampleId}/laboratory-results` |
| Vincular un resultado existente a una muestra recibida | `PUT /laboratory-results/{resultId}/sample` con `sampleId` |
| Cargar o descargar el informe del resultado | `POST` multipart con campo `file` o `GET /laboratory-results/{resultId}/report`, usando la inspección propietaria del resultado |

Las tomas y movimientos aceptan un UUID de solicitud para reintentos. Cada movimiento usa la versión vigente de la muestra. Ante un conflicto de versión, se puede consultar la cadena antes de volver a registrar la entrega. Las inspecciones anuladas conservan la consulta de las muestras y sus evidencias.

[API de custodia](../src/main/java/com/yourco/agro/inspections/InspectionSampleController.java) · [API de resultados e informes](../src/main/java/com/yourco/agro/inspections/InspectionLaboratoryController.java) · [Migración de custodia](../src/main/resources/db/migration/V42__inspection_sample_custody.sql) · [Migración de informes](../src/main/resources/db/migration/V43__laboratory_sample_and_report.sql)

## Notificación formal de un foco sospechoso

En **Plagas y enfermedades → Inspecciones → Ver detalle → Notificación formal del foco** se consulta el mismo expediente desde la visita inicial y sus seguimientos. El trámite tiene un historial propio y conserva el dictamen de campo.

1. En una visita con sospecha vigente, cualquier integrante puede **Preparar aviso**. Registra el motivo, la autoridad destinataria, el protocolo y su versión. Selecciona las evidencias del foco que respaldan el aviso. El borrador queda asociado a la visita y su ubicación.
2. Un agrónomo, supervisor o administrador evalúa el borrador y registra su motivo. Puede **Recomendar notificación** o **Descartar aviso**. La evaluación queda disponible para consulta en ambos casos.
3. Un supervisor o administrador puede **Autorizar aviso** tras la recomendación. Una vez realizado el envío por el canal de la autoridad, usa **Registrar envío** para dejar constancia del canal y de cuándo se envió. La aplicación registra el trámite realizado por la persona responsable.
4. Si la autoridad entrega el número de radicado al enviar, regístralo en ese paso. Si lo entrega después, el aviso queda **pendiente de radicado** hasta que un supervisor o administrador use **Registrar radicado**. El historial conserva el envío y el acuse.

Cada actuación identifica a la persona que la registró, la visita y la fecha. Para envíos y acuses se distingue cuándo ocurrieron y cuándo se registraron. Un supervisor o administrador puede cancelar un expediente antes del envío indicando el motivo. Una inspección anulada conserva el historial en modo de consulta.

| Operación | Ruta bajo `/api/v1/inspections/{id}/focus/notices` |
| --- | --- |
| Consultar los avisos del foco o preparar un borrador | `GET` o `POST` sobre la colección |
| Consultar las fotos, referencias de evidencia y resultados de laboratorio que se pueden seleccionar | `GET /evidence-options` |
| Consultar un expediente y su historial | `GET /{noticeId}` |
| Registrar una actuación con UUID de solicitud y versión vigente | `POST /{noticeId}/events` |

El 30 de noviembre de 2026 pasaron las seis pruebas de integración del expediente dentro de una suite de 97 pruebas de backend. Verificaron el radicado inmediato y posterior, la preservación de evidencias, los permisos por finca y rol y el rechazo de una actuación con versión obsoleta. En Chrome de escritorio y móvil se comprobó el expediente compartido entre visitas y el descarte motivado de un borrador preparado por un trabajador. [Pruebas del expediente y sus permisos](../src/test/java/com/yourco/agro/InspectionNoticePostgresTest.java) · [Recorridos de navegador](../frontend/tests/inspection-notification.spec.ts)

## Responsables y recordatorios de visitas vencidas

En **Plagas y enfermedades → Inspecciones → Ver detalle → Visitas de vigilancia del foco**, el estado se calcula para la visita seleccionada. Vence cuando pasa su fecha programada en Colombia y sigue pendiente. La agenda, la tabla y el contador usan la fecha vigente de la tarea o, si todavía no hay asignación, la próxima visita registrada en la inspección.

- **Asignar visita** permite a un administrador, supervisor o agrónomo elegir un integrante de la finca, fecha y hora. El responsable encuentra la tarea en **Mi trabajo de hoy** y puede abrir la visita desde allí. **Reprogramar visita** permite cambiar la fecha, la hora o el responsable. El historial conserva la programación anterior, el motivo y el autor del cambio.
- **Enviar recordatorio** entrega un mensaje interno a la persona elegida mientras la visita esté vencida. Puede abrir la visita desde **Ver notificaciones** o marcar el recordatorio como leído. Cada destinatario tiene como máximo un recordatorio pendiente de lectura por visita. Al asignar, reprogramar o atender la visita, se archivan los recordatorios pendientes y se conserva el historial.
- Al registrar un seguimiento válido, la tarea pasa a **revisión** y queda vinculada a esa inspección. Si se anula el último seguimiento válido, la visita de origen puede volver a quedar pendiente con la misma tarea. Una visita resuelta, descartada, anulada o de un problema inactivo queda fuera de los vencimientos.

Siete pruebas con PostGIS verifican los permisos, los reintentos y la relación entre tarea, visita y seguimiento. El recorrido de navegador usa dos cuentas de la misma finca para comprobar la entrega del recordatorio y el acceso a la tarea reasignada en escritorio y móvil. [API de visitas y recordatorios](../src/main/java/com/yourco/agro/inspections/InspectionVisitWorkController.java) · [Pruebas de permisos y persistencia](../src/test/java/com/yourco/agro/InspectionVisitReminderPostgresTest.java) · [Recorrido de dos usuarios](../frontend/tests/inspection-visit-work.spec.ts)

## Comparación de la evolución del foco

En **Plagas y enfermedades → Inspecciones → Ver detalle → Comparar evolución del foco**, la tabla reúne la visita de origen y sus seguimientos, incluidas las ramas paralelas. Cada fila muestra la fecha de la visita, las plantas afectadas e inspeccionadas, la incidencia, la severidad con su método, el área en hectáreas y las muestras y tratamientos con sus fechas.

El selector de la gráfica permite comparar la incidencia por plantas, el área afectada o la severidad medida con un método concreto. Un área desconocida aparece como **Sin dato** y el cero conserva su valor. Las visitas anuladas se identifican en la tabla y quedan fuera de la gráfica.

Los focos del mismo problema en un mismo bloque o surco mantienen historiales independientes. El estado sanitario del bloque considera la última visita válida de cada foco. En el CSV de inspecciones, **Próxima visita** coincide con la fecha vigente de la agenda después de reprogramar.

`GET /api/v1/inspections/{id}/focus/evolution` devuelve las visitas del foco en orden de fecha e identificador, con las muestras y tratamientos de cada visita. Los integrantes de la finca pueden consultarlas desde la visita de origen o un seguimiento. [API del foco](../src/main/java/com/yourco/agro/inspections/InspectionFocusController.java) · [Pruebas de persistencia](../src/test/java/com/yourco/agro/InspectionFocusPostgresTest.java) · [Recorridos en navegador](../frontend/tests/inspection-evolution.spec.ts)

La verificación del 2 de diciembre de 2026 comprobó en escritorio y móvil que descartar un segundo foco conserva el primero activo en el mapa, que el CSV descarga la fecha reprogramada y que la comparación distingue visitas anuladas, métodos de severidad y áreas sin dato. En una finca de QA se comprobó que cada muestra y tratamiento aparece en la visita donde se registró.

## Corrección de observaciones históricas

En **Historial anterior y tratamientos → Ver actividad → Editar observación
histórica**, los roles agronómicos pueden corregir el problema, la severidad,
los síntomas o las notas. Un motivo es obligatorio. El **Historial de
cambios** muestra qué cambió, quién lo corrigió y cuándo, con los valores de
antes y después.

La corrección conserva el tipo de actividad, autor original, ubicación,
fecha y evidencias de la observación. Las actividades con revisiones quedan
protegidas contra el borrado desde el historial. El control de versión
rechaza una corrección sobre datos desactualizados.

En `PATCH /api/v1/events/{id}/legacy-observation`, envía la versión, el motivo y
los campos que quieres modificar. Los campos omitidos conservan su valor y
`null` borra el valor del campo enviado.

[API de edición histórica](../src/main/java/com/yourco/agro/events/controller/LegacyObservationController.java) ·
[Migración V35](../src/main/resources/db/migration/V35__legacy_observation_revisions.sql)

## Funcionalidades verificadas

En la verificación de georreferenciación del 29 de noviembre de 2026 pasaron las 86 pruebas de backend con H2 y PostGIS desechable, las 13 pruebas de dominio del frontend y 15 casos de sanidad por perfil en Chrome de escritorio y móvil. En fincas conectadas se verificaron el rechazo de coordenadas externas, el punto sobre un surco, la delimitación posterior desde un seguimiento y la recuperación de versiones después de recargar. Una edición simultánea devolvió 409 y conservó el dibujo hasta que el usuario confirmó la nueva versión.

### Custodia de muestras e informes

El 29 de noviembre de 2026 pasaron las 91 pruebas del backend con H2 y PostGIS desechable y las 15 pruebas de dominio del frontend. En Chrome se verificaron por separado dos muestras de un mismo foco, el orden de las entregas y la recepción desde una visita de seguimiento. Los recorridos de laboratorio comprobaron la vinculación de resultados previos, la recuperación del informe tras una carga simultánea y la descarga de los bytes originales después de anular una visita.

[Custodia en PostgreSQL](../src/test/java/com/yourco/agro/InspectionSamplePostgresTest.java) · [Contrato de laboratorio](../src/test/java/com/yourco/agro/InspectionLaboratoryApiTest.java) · [Persistencia de informes](../src/test/java/com/yourco/agro/InspectionLaboratoryPostgresTest.java) · [Custodia entre visitas en Chrome](../frontend/tests/inspection-sample-custody.spec.ts) · [Vinculación de resultados anteriores en Chrome](../frontend/tests/inspection-laboratory-results.spec.ts)

### Laboratorio y observaciones históricas

| Prueba automatizada | Comprobaciones | Resultado del 26 de noviembre de 2026 |
| --- | --- | --- |
| [API de laboratorio](../src/test/java/com/yourco/agro/InspectionLaboratoryApiTest.java) | Vincular el resultado y su autor con la inspección, validar fechas y permisos, rechazar la reutilización del identificador con otros datos, comprobar aislamiento entre fincas y conservar la consulta después de anular. | **3 de 3 aprobadas** con Gradle y H2. |
| [Persistencia de laboratorio](../src/test/java/com/yourco/agro/InspectionLaboratoryPostgresTest.java) | Aplicar las migraciones, guardar fechas y UUID nativos, recuperar el mismo registro al repetir la solicitud y mantener el historial tras anular. | **1 de 1 aprobada** con Gradle y PostGIS. |
| [API de observaciones históricas](../src/test/java/com/yourco/agro/LegacyObservationApiTest.java) | Conservar metadatos originales y los valores de cada revisión, corregir una observación que solo tenía notas, validar motivo, catálogo, permisos y versión, y proteger el historial contra el borrado. | **3 de 3 aprobadas** con Gradle y H2. |
| [Laboratorio en Chrome](../frontend/tests/inspection-laboratory-results.spec.ts) | Registrar el resultado con su referencia de muestra e informe, validar el orden de fechas, conservar la consulta al recargar y después de anular, y comprobar que la evaluación de campo conserva su estado. | **4 de 4 aprobadas** en demostración y con PostGIS, en escritorio y móvil. |
| [Correcciones históricas en Chrome](../frontend/tests/legacy-observation.spec.ts) | Corregir problema, severidad, síntomas y notas, consultar los valores previos y posteriores con motivo y recuperar el historial al recargar. El caso conectado comprueba el ID y el bloque originales. | **4 de 4 aprobadas** en demostración y con PostGIS, en escritorio y móvil. |

[Informe de resultados](test-results.md#laboratorio-e-historial-fitosanitario-del-26-de-noviembre-de-2026) ·
[Pantallazos y videos](qa-evidence/README.md#laboratorio-e-historial-fitosanitario)

### Monitoreo, alertas y tratamientos

| Prueba automatizada | Comprobaciones | Resultado del 26 de noviembre de 2026 |
| --- | --- | --- |
| [API de monitoreo](../src/test/java/com/yourco/agro/InspectionMonitoringApiTest.java) | Mantener vencimientos sin visita, emparejar inspecciones por bloque y problema, contemplar surcos y anulación, validar alcance y permisos, detectar el umbral inclusivo, conservar el umbral original y controlar la revisión, edición y pausa. | **3 de 3 aprobadas** con Gradle y H2. |
| [API de seguimiento de tratamientos](../src/test/java/com/yourco/agro/TreatmentFollowupApiTest.java) | Autorizar, ejecutar y verificar en orden, exigir lote y cantidad con unidad cuando corresponda, impedir duplicados y versiones obsoletas, aplicar roles y CSRF, aislar fincas y preservar el historial y el vínculo con la ejecución. | **3 de 3 aprobadas** con Gradle y H2. |
| [Monitoreo en Chrome](../frontend/tests/inspection-monitoring.spec.ts) | Crear un plan, comprobar el vencimiento, registrar visitas por debajo e igual al umbral, revisar la alerta, editar frecuencia y umbral, pausar, reanudar y recuperar el estado al recargar. | **4 de 4 aprobadas** en demostración y con PostGIS, en escritorio y móvil. |
| [Tratamientos en Chrome](../frontend/tests/treatment-followups.spec.ts) | Autorizar, ejecutar como trabajador en demostración, comprobar el lote y la cantidad/unidad, verificar como administrador y recuperar historial y resultado tras recargar. | **4 de 4 aprobadas** en demostración y con PostGIS, en escritorio y móvil. |
| [Recorrido grabado](../frontend/qa/modules/plagas.spec.ts) | Programar la visita, alcanzar y revisar el umbral, autorizar, registrar ejecución con lote y foto asociada, verificar y recuperar el historial. | **1 de 1 aprobada** en demostración de escritorio. |

[Informe de resultados](test-results.md#regresión-de-sanidad-del-26-de-noviembre-de-2026) ·
[Pantallazos y video](qa-evidence/README.md#monitoreo-y-tratamientos)

### Cobertura de inspecciones y evidencias

| Prueba automatizada | Comprobaciones | Resultado histórico del 25 de noviembre de 2026 |
| --- | --- | --- |
| [Recorrido histórico del módulo](qa-evidence/README.md#plagas) | Crear una inspección por picudos en el Bloque E, calcular 25 % de incidencia (5 de 20), guardar 1,25 ha afectadas, abrir el detalle, registrar un tratamiento y adjuntar una foto. La recarga conserva el historial, el tratamiento y el adjunto. | 1 de 1 aprobada en Chrome con datos de demostración. |
| [Inspecciones en navegador](../frontend/tests/inspections.spec.ts) | Alta, cálculo de incidencia, área y recarga. Cambio del mapa entre hallazgo activo, resuelto y bloque sin evaluación tras revisar la inspección. Tratamientos, referencias, CSV de tratamientos, seguimientos vinculados, anulación con motivo, conservación del historial, filtro por problema y CSV. Consulta de observaciones previas y alta de un tratamiento en el historial anterior. | 3 de 3 en escritorio y 2 de 3 en móvil. En móvil guardó la inspección y verificó conteos y área, pero agotó el tiempo de espera de **Cerrar capas** antes de la revisión en el mapa. |
| [Catálogo en navegador](../frontend/tests/app.spec.ts) | Crear, editar y desactivar un problema desde Configuración. | 2 de 2 aprobadas, una por perfil de escritorio y móvil. |
| [Fotos en navegador](../frontend/tests/photos.spec.ts) | Adjuntar una foto a la inspección o a su tratamiento, recargar y conservar la galería tras anular. El mismo componente, en eventos generales, se probó con vista previa, ampliación, descarga, selección de archivo inválido, eliminación en cadena y carga multipart con CSRF mediante API simulada. | 6 de 6 aprobadas, tres casos en escritorio y tres en móvil. |
| [API de inspecciones](../src/test/java/com/yourco/agro/InspectionApiTest.java) | Alta y consulta con filtros, permisos, revisión y conflicto de versión. Rechazo de conteos, métodos y ubicaciones inválidos y escrituras sin CSRF. Gestión del catálogo, estados del mapa, tratamiento y evidencia con aislamiento por finca, anulación con motivo y versionado, y seguimiento en la misma ubicación y problema. | 7 de 7 aprobadas. |
| [API de fotos](../src/test/java/com/yourco/agro/PhotoApiTest.java) | Carga, consulta y descarga autenticada de fotos de eventos. Asociación con inspección/tratamiento y conservación tras anulación. Rechazo de destino ajeno o ambiguo, tratamiento de otra inspección, imágenes inválidas o demasiado grandes y solicitudes sin CSRF. | 3 de 3 aprobadas. |

La regresión del 26 de noviembre volvió a ejecutar los casos de inspección y
fotos con ambos perfiles de navegador. [Resultados](test-results.md#regresión-de-sanidad-del-26-de-noviembre-de-2026)
