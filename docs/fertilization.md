# Fertilización: diagnóstico → aprobación → aplicación → seguimiento

Última revisión **2 de diciembre de 2026**.

## Requerimientos funcionales

| ID | Requerimiento | Estado actual |
| --- | --- | --- |
| FERT-01 | Registrar muestreo de suelo o foliar por bloque con procedencia, fecha, profundidad, resultados, unidades, método e informe PDF opcional. | Implementado. La revisión técnica se puede actualizar. La corrección de datos requiere un nuevo análisis. |
| FERT-02 | Interpretar resultados con el perfil compatible de la finca, mostrar la trazabilidad de la muestra y priorizar la revisión por bloque. | Implementado. Los perfiles exigen método compatible y se pueden editar, desactivar y volver a activar. |
| FERT-03 | Preparar un plan con diagnóstico, referencia analítica, contexto sanitario opcional, dosis técnica, cobertura, producto, responsable y fechas. | Implementado para planes únicos y recurrentes. Los productos se pueden crear, consultar, editar, desactivar y volver a activar. |
| FERT-04 | Aprobar o anular con justificación, controlar la versión y generar una tarea por ocurrencia sin duplicados. | Implementado. Los planes recurrentes generan las tareas al aprobarse. Desde el plan aprobado se puede cambiar la fecha de una ocurrencia elegible o cancelar su saldo pendiente, con motivo e historial. |
| FERT-05 | Registrar aplicaciones parciales con evento, lote, cantidad, cobertura, método y fotos. | Implementado. Valida el saldo por ocurrencia y descuenta del lote la cantidad utilizada. Registra el gasto y permite guardar el perímetro de la zona aplicada. |
| FERT-06 | Registrar seguimiento técnico, comparar lo programado con lo aplicado y consultar mapas e historial. | Implementado. El mapa del plan distingue la zona cubierta única y el resto del bloque por ocurrencia. Pendientes los avisos externos y la comparación foliar. |

### Trazabilidad con los requisitos del proyecto

`FR-22` cubre la aprobación y ejecución de planes, `FR-25` cubre los análisis
y la revisión técnica, y `FR-27` cubre la generación de tareas. Los ocho
requisitos agronómicos amplían esos flujos. En la tabla, **parcial** indica
que hay una función disponible con criterios aún pendientes. El caso 22
describe la reprogramación y cancelación de saldo disponibles y el 23, la
corrección de la cantidad aplicada. Los demás
casos del 17 al 26 describen ampliaciones propuestas.
[Requisitos del sistema](system-requirements.md) ·
[Criterios agronómicos](guias-agronomicas-aplicadas-v2.md#nutrición-y-fertilización)

| Requisito | Qué funciona hoy y qué falta | Casos | Prueba de la parte disponible |
| --- | --- | --- | --- |
| `AGR-NUT-01` Expediente de muestreo | **Parcial.** Se guarda muestra, GPS, foto y PDF. Faltan código único por finca, ciclo, protocolo, etapa o tejido, envío, recepción e historial de informes. | 1, 2, 17 | [Muestra con GPS y foto](../frontend/tests/fertilization-sample-evidence.spec.ts) · [PDF foliar](../frontend/tests/fertilization-report.spec.ts) |
| `AGR-NUT-02` Perfiles e interpretación | **Parcial.** Hay perfiles y revisión técnica. Cada rango exige su método y el análisis conserva la interpretación aplicada. Faltan compatibilidad por etapa, vigencia, aprobación y sustitución auditable. | 3–5, 18 | [Selección de perfil y revisión](../frontend/tests/fertilization-diagnosis.spec.ts) |
| `AGR-NUT-03` Programa nutricional | **Pendiente como programa por ciclo o período.** Ya existen planes individuales por bloque. Falta agruparlos con las enmiendas, versionar el programa y conciliar cantidades y aportes verificables. | 7, 9, 19 | [Planes y saldos por ocurrencia](../frontend/tests/fertilization.spec.ts) |
| `AGR-NUT-04` Condiciones y prerrequisitos | **Parcial.** Se registran etapa, método y notas. Faltan condiciones de campo estructuradas, verificación de enmiendas obligatorias y excepciones autorizadas. | 7, 10, 20 | [Validaciones de la aplicación](../src/test/java/com/yourco/agro/FertilizationApiTest.java) |
| `AGR-NUT-05` Elegibilidad y trazabilidad del lote | **Parcial.** Se comprueban producto, unidad, vigencia, saldo y costo. Faltan procedencia, almacenamiento, liberación de lotes orgánicos y consulta de sus aplicaciones por ciclo. | 6, 10, 11, 21 | [Lotes inválidos y reversión](../src/test/java/com/yourco/agro/FertilizationApiTest.java) |
| `AGR-NUT-06` Reprogramación y cancelación | **Implementado para fecha y saldo.** Se puede reprogramar una ocurrencia elegible y cancelar solo su saldo sin alterar lo ejecutado. Se registran fecha anterior y nueva, cantidades, autor, fecha del cambio y motivo. Las modificaciones de metas por etapa siguen pendientes. | 8, 9, 12, 22 | [Navegador conectado](../frontend/tests/fertilization-occurrences.spec.ts) · [Pruebas de PostGIS](../src/test/java/com/yourco/agro/FertilizationOccurrencePostgresTest.java) |
| `AGR-NUT-07` Cobertura real y correcciones | **Parcial.** Ya se dibujan zonas dentro del bloque y se calcula su unión en PostGIS. La cantidad aplicada se corrige con motivo, con un ajuste de existencias enlazado al movimiento original y el gasto conciliado. Falta corregir los demás datos y anular una aplicación. | 10, 11, 13, 14, 23 | [Solapamientos en el navegador](../frontend/tests/support/fertilization-spatial-qa.ts) · [Persistencia en PostGIS](../src/test/java/com/yourco/agro/FertilizationPostgresTest.java) |
| `AGR-NUT-08` Seguimiento y comparabilidad | **Parcial.** El seguimiento guarda autor, conclusión y análisis posterior. Faltan el vínculo con el conjunto de aplicaciones y la visita, evidencia, próximo control y series separadas de suelo y foliar. | 15, 24 | [Seguimiento y validación de fecha y bloque](../src/test/java/com/yourco/agro/FertilizationApiTest.java) |

La [matriz de cobertura agronómica](cobertura-requisitos-agronomicos-v2.md#nutrición-y-fertilización)
describe el alcance ampliado. Para la geometría de `AGR-NUT-07`, el resultado
vigente está en la [prueba del mapa con pasadas superpuestas](#recorrido-conectado-de-fertilización).

## Funcionalidades y pantallas disponibles

### De la muestra al mapa de ejecución

1. En **Fertilización → Nuevo análisis**, selecciona el bloque y el tipo de
   muestra. Registra laboratorio, fecha, referencia, profundidad y cada valor
   medido con su método. Marca el punto sobre el contorno disponible, toma la
   ubicación del dispositivo o escribe latitud y longitud.
2. **Guardar y adjuntar fotos** comprueba que haya ubicación y abre el análisis.
   En **Fotos adjuntas** puedes elegir imágenes o usar la cámara. La ubicación y
   las fotos se guardan vinculadas al análisis. **Guardar** sigue disponible
   para dejar registros sin evidencia y completarlos después.
3. En **Planes → Nuevo plan**, relaciona la muestra, define dosis, área o
   plantas, método, fecha y responsable inicial. Selecciona el producto de
   inventario por su código para fijar los lotes admitidos. Un plan único requiere
   **Aprobar** y luego **Generar tarea**. Un plan recurrente genera una tarea
   por ocurrencia al aprobarlo.
4. En **Ver plan → Tareas y distribución del trabajo** consulta fecha,
   responsable, estado y cantidad aplicada y pendiente. Administradores y
   supervisores pueden reasignar individualmente las tareas pendientes a
   miembros de la finca. Cada persona encuentra sus asignaciones en **Mi
   trabajo de hoy**.
5. **Registrar aplicación** relaciona la ejecución con la tarea. Indica fecha,
   cantidad, cobertura, método y lote. En modo conectado, la hora de Colombia
   define la fecha de aplicación, el vencimiento del lote y el periodo contable.
   Pulsa **Dibujar zona aplicada**, marca los vértices sobre el mapa y cierra
   el perímetro dentro del bloque. También puedes ingresar las coordenadas
   de los vértices. Después de guardar se abre el detalle con **Fotos adjuntas**. El plan permite
   volver a abrir cada aplicación con
   **Ver aplicación y fotos**.
6. **Ver plan → Mapa de ejecución del plan** muestra el bloque objetivo, la
   zona cubierta y el resto del bloque. Puedes filtrar por ocurrencia. Los
   kilogramos o litros del plan y la cobertura declarada se consultan por
   separado. En **Resumen → Mapa de ejecución
   de la finca** puedes seleccionar cada bloque, abrir sus planes y consultar
   los conteos por campo.

PostGIS une las zonas dibujadas y mide su superficie única en hectáreas.
El mapa del plan dibuja el resto del bloque y calcula su superficie. Cuando
una aplicación guardada carece de perímetro, el mapa identifica la zona
restante como **Por verificar**. El perímetro del bloque es la referencia
espacial. La meta de hectáreas o plantas del plan se conserva como un valor
de programación. El mapa de la finca resume el avance declarado por bloque.

[Pantallazos y grabaciones de la muestra, las tareas y los mapas](qa-evidence/README.md#ejecución-de-fertilización-por-bloque)
[Pruebas de Fertilización en Chrome](../frontend/playwright-report/fertilizacion-cobertura-20261126-104728-45e5/index.html)

La sección **Fertilización** conserva el historial anterior y reúne cuatro vistas:

- **Resumen**: abre con indicadores, mapa nutricional, alertas por bloque,
  avance del plan y aplicaciones recientes. El mapa toma la última muestra de
  suelo registrada por bloque. Cambiar de nutriente actualiza el estado del mapa
  y las alertas. Se puede abrir la muestra desde el mapa, las alertas o el panel
  de revisión técnica.
- **Análisis**: muestras de suelo o foliares con bloque, fecha, laboratorio,
  referencia, profundidad, coordenadas opcionales y resultados N, P, K, pH,
  materia orgánica, Ca, Mg, S, B y Zn. Cada resultado conserva su unidad y método.
  Los parámetros no medidos permanecen vacíos. Se puede adjuntar un informe PDF
  de hasta 10 MB; la descarga exige acceso a la finca.
- **Planes**: diagnóstico técnico, objetivo, etapa, análisis de referencia,
  inspección sanitaria opcional del mismo bloque, producto y composición,
  dosis, cobertura, método, fecha/hora, responsable y fecha de seguimiento.
  Pueden seleccionar un producto del catálogo, validar su unidad estándar y
  programar una aplicación única, semanal, quincenal o mensual hasta dos años.
  ADMIN/SUPERVISOR registran y aprueban con justificación y control de versión.
  La decisión identifica a quien aprobó; no certifica las credenciales
  profesionales de quien ejecutará la aplicación. No hay edición general de
  análisis o planes; la revisión técnica de un análisis sí se puede actualizar.
  Para corregir datos se registra otro análisis o plan. Un plan único puede
  anularse antes de generar su tarea. Al aprobar un plan recurrente se generan
  sus ocurrencias y tareas de inmediato. Después, **Ver plan → Tareas y
  distribución del trabajo** permite gestionar la fecha y el saldo de cada
  ocurrencia elegible. El plan conserva su total aprobado y distingue lo
  aplicado, lo cancelado y lo pendiente.
- **Aplicaciones**: desde un plan aprobado con tarea, el responsable asignado
  o un administrador/supervisor de la finca registra cantidades parciales, fecha
  real, lote de inventario, cobertura, método y notas. El lote debe tener el
  mismo nombre de producto del plan, unidad compatible, saldo suficiente y
  costo unitario en COP. La salida y el gasto se guardan con la aplicación. En planes recurrentes se
  selecciona la ocurrencia concreta; cada ocurrencia conserva su propia cantidad
  aplicada. La aplicación crea un evento agrícola; después se pueden adjuntar
  fotos JPEG/PNG con el módulo existente. En cada ocurrencia, la suma no puede
  superar la cantidad aprobada para esa aplicación.
  La cobertura declarada de cada aplicación describe una pasada. El mapa del
  plan usa los perímetros guardados para calcular la superficie única.
  Una aplicación inicia la tarea. El cierre requiere enviarla a revisión y
  aprobar el trabajo.

El filtro de bloque actualiza los registros y los indicadores en todo el módulo.
En **Resumen**, el cumplimiento expresa la proporción de planes aprobados que
alcanzaron la cantidad prevista. El área pendiente corresponde a los bloques
con saldo, que se cuentan una sola vez. El gráfico de nutrientes muestra qué
proporción de las muestras con rango compatible está dentro de ese rango. El
costo de las aplicaciones queda disponible en **Costos** para administradores.

**Análisis** resume cuántos resultados quedan dentro o fuera del rango de referencia.
**Planes** muestra el avance de la cantidad aplicada frente a la prevista.
**Aplicaciones** resume cantidades por unidad, bloques atendidos y el último registro.
Desde esta vista se puede registrar otra aplicación cuando el plan tiene tarea,
saldo pendiente y el usuario dispone de permisos. En pantallas pequeñas los
registros se muestran en tarjetas con acceso al detalle y a la evidencia.

## Casos de uso paso a paso

Los nombres, fechas y valores de esta sección son ejemplos de QA. La dosis
de cada plan es un dato de entrada del ejemplo. Las comprobaciones que ya
se ejecutaron están en [Funcionalidades probadas y resultados](#funcionalidades-probadas-y-resultados).

### 1. Registrar una muestra de suelo con ubicación y foto

1. En **Análisis → Nuevo análisis**, selecciona el Bloque Norte, el tipo
   **Suelo** y una fecha de muestreo. Escribe la referencia `SUELO-NORTE-01`,
   el laboratorio y una profundidad de 15 cm.
2. Registra `0,42 mg/kg` de boro con método **Agua caliente**. Deja vacíos
   los resultados que el laboratorio no midió.
3. Pulsa **Usar ubicación actual** o marca el punto de toma en el mapa.
   Elige **Guardar y adjuntar fotos** y agrega una foto de la muestra.
   Si faltan las coordenadas, esa acción te pide registrar primero el punto.
4. Recarga, busca `SUELO-NORTE-01` y abre **Ver análisis**. El detalle
   muestra el punto, la foto y el resultado con su unidad y método.

### 2. Registrar una muestra foliar y recuperar un adjunto

1. En **Nuevo análisis**, cambia el tipo a **Foliar**. Usa la referencia
   `FOLIAR-NORTE-01`, profundidad `0 cm` y un resultado del tejido con su
   unidad y método.
2. Selecciona el informe PDF. Si el archivo tiene extensión `.pdf` y su
   contenido es inválido, el formulario pide un PDF válido.
3. Si la muestra ya se guardó y falla la carga, vuelve a **Ver análisis**
   y selecciona el mismo archivo en **Adjuntar informe PDF**. Para la
   foto, vuelve a seleccionarla en **Fotos adjuntas**. El autor de la
   muestra o un gestor puede adjuntar un PDF cuando todavía falta.
4. Recarga y usa **Descargar informe PDF** desde esa ficha. La referencia,
   las coordenadas y los resultados siguen en el mismo análisis. En la
   lista queda una sola fila para la muestra.

### 3. Crear un perfil de referencia e interpretar un resultado

1. Con un rol agronómico y una finca conectada, abre **Nuevo perfil**.
   Crea un perfil de suelo para un cultivo, con versión y fuente. Para
   el ejemplo, registra un rango de boro de `0,30 a 0,60 mg/kg` con el
   método de laboratorio que figura en el informe.
2. Crea otro perfil del mismo cultivo con una variedad concreta. Si el
   bloque tiene esa variedad, el perfil específico se aplica primero.
3. En **Ver análisis → Interpretación preliminar**, un resultado de
   `0,42 mg/kg` aparece **En rango** si usa el primer perfil. Un resultado
   con otra unidad u otro método aparece **Sin interpretar**.
4. Comprueba el perfil y su versión antes de continuar.
5. Para corregir un perfil, pulsa **Editar** en **Perfiles de referencia**. Si
   cambias el cultivo, la variedad, el tipo de muestra, la fuente o los rangos,
   escribe una versión nueva. Los análisis ya interpretados conservan su
   lectura, el rango y la versión que usaron. **Desactivar** retira el perfil de
   las interpretaciones nuevas y **Activar** lo recupera.

### 4. Registrar y actualizar la revisión técnica del análisis

1. En **Ver análisis**, abre **Registrar revisión** con un rol agronómico.
2. Selecciona **Requiere seguimiento** y escribe qué queda por comprobar.
   Guarda y vuelve a abrir la ficha para ver la decisión, el autor y la
   fecha.
3. Cuando termine la revisión, abre **Actualizar revisión**, cambia la
   decisión a **Confirmar interpretación** o **Rechazar interpretación**
   según corresponda y documenta el motivo. La ficha muestra la decisión
   vigente. Desde **Planes** se toma por separado la decisión sobre el trabajo.

### 5. Consultar el mapa nutricional y abrir la muestra de origen

1. En **Resumen**, elige **Boro (B)**. Abre el Bloque Norte y consulta la
   fecha y referencia del análisis que alimenta la capa.
2. Imagina que en ese bloque hay tres muestras. La de suelo del día 1
   midió boro, la de suelo del día 4 solo midió potasio y la foliar del
   día 6 volvió a medir boro. La capa de boro muestra **Sin dato** porque
   usa la muestra de suelo del día 4.
3. Cambia a **Potasio (K)** y abre el análisis para comprobar la unidad,
   el método y el laboratorio. En **Mapas → Nutrientes** puedes volver a
   consultar la capa por bloque. **Dashboard → Nutrientes → Abrir mapa
   completo** lleva a esa vista.
4. Para ver el contexto de riego, activa **Comparar capas** con
   **Nutrientes** seleccionado. La vista añade la capa de humedad. Revisa
   por separado los valores y las leyendas de ambas capas.

### 6. Registrar un producto y comprobar su unidad de dosis

1. En una finca conectada, abre **Nuevo producto** desde el catálogo de
   fertilizantes con un rol agronómico. Registra un código, un nombre,
   la composición declarada y **L/ha** como unidad estándar.
2. Abre **Nuevo plan**, selecciona ese producto del catálogo y prueba
   primero con **kg/ha**. El sistema pide la unidad estándar del producto.
3. Corrige a **L/ha** y guarda. En el detalle del plan quedan el producto,
   la composición seleccionada y la cantidad total en litros. El lote
   para la aplicación sale del producto compatible en Inventario.
4. Para corregir el código, el nombre, la composición o la unidad, pulsa
   **Editar** en **Catálogo de fertilizantes**. **Desactivar** retira el producto
   de los planes nuevos y **Activar** lo recupera. Los planes ya creados
   conservan el producto, la composición y la unidad con que se registraron.

### 7. Crear un plan manualmente o desde una alerta

1. Desde una alerta de **Resumen**, pulsa **Crear plan**. El formulario
   trae el bloque y el análisis de referencia. Para empezar manualmente,
   abre **Planes → Nuevo plan** y elige esos dos datos.
2. Registra la justificación técnica, el objetivo, la etapa de crecimiento,
   el responsable y las fechas. Si hay una inspección sanitaria vigente del
   mismo bloque, puedes vincularla.
3. Introduce producto, dosis, cobertura y método. Para una aplicación
   única con `10 kg/ha × 1 ha`, la cantidad programada es **10 kg**.
   Con `3 L/ha × 2 ha` son **6 L**. Con `50 g/planta × 1.000 plantas`
   son **50 kg** y con `5 mL/planta × 1.000 plantas` son **5 L**.
4. Guarda y abre **Ver plan**. El borrador muestra **Pendiente de
   aprobación**, sus referencias y la cantidad calculada.

### 8. Aprobar un plan único o anularlo con motivo

1. Con un rol administrador o supervisor, abre **Aprobar** en el plan
   único de 10 kg. Escribe la justificación y guarda. El plan pasa a
   **Aprobado**.
2. Pulsa **Generar tarea**. La tarea lleva el bloque, el responsable y
   las instrucciones del plan. Si se repite la generación, se conserva
   la misma tarea.
3. Para practicar la anulación, usa otro plan que todavía carezca de
   tarea. Pulsa **Anular**, explica el motivo y guarda. Al reabrirlo,
   aparece **Anulado** junto con la justificación. El plan anulado queda
   en el historial y no admite aplicaciones.

### 9. Programar recurrencias y distribuir el trabajo

1. En **Nuevo plan**, elige **Semanal** y define dos fechas con siete días
   de separación. Programa **10 kg por ocurrencia**. Al aprobar, aparecen
   dos tareas. El total del plan sube a **20 kg**.
2. Abre **Ver plan → Tareas y distribución del trabajo**. Cambia el
   responsable de la segunda tarea pendiente y pulsa **Guardar responsable**.
   La primera conserva su asignación y la segunda aparece en **Mi trabajo
   de hoy** para el operario reasignado cuando corresponda a su agenda.
3. Para una recurrencia **Cada dos semanas**, las tareas se separan por
   catorce días. En el caso mensual de QA del año 2027, el plan que inicia
   el 31 de enero y termina el 31 de marzo genera tareas el 31 de enero,
   el 28 de febrero y el 28 de marzo.

### 10. Registrar una aplicación parcial con lote y foto

1. En **Planes**, abre **Registrar aplicación** del plan aprobado.
   Si es recurrente, elige la ocurrencia. Selecciona un lote compatible
   con saldo, costo unitario y vigencia en la fecha de aplicación.
2. Registra **4 kg** en **0,4 ha**, con fecha y hora reales, método y
   notas. Si esa ocurrencia tenía 10 kg disponibles, al guardar quedan
   **6 kg pendientes**. Otra ocurrencia con 10 kg programados conserva
   su saldo propio hasta registrar una aplicación.
3. En el detalle, sube una imagen a **Fotos adjuntas**. Recarga y vuelve
   a abrirla desde **Aplicaciones → Ver aplicación** o con **Ver aplicación
   y fotos** en el plan. Comprueba fecha, lote, cantidad, operador y foto.

### 11. Comprobar el descuento, el gasto y los reintentos

1. Supón que el lote tiene **16 kg** a **250 COP/kg**. Después de aplicar
   4 kg, queda un saldo de **12 kg**. El gasto generado para el bloque es
   `4 × 250 = 1.000 COP`.
2. Abre el detalle de la aplicación para ver la referencia de la salida.
   Como administrador, consulta **Costo contabilizado** o abre **Costos**. En
   **Reportes y actividad** queda el evento de fertilización asociado.
3. Si se pierde la respuesta y el cliente reintenta la misma operación,
   la API recupera el mismo registro. En el caso de QA con un lote de
   10 kg, dos solicitudes simultáneas de 6 kg dejan **4 kg** de saldo.
   Solo la aplicación aceptada genera salida, gasto y evento.
   Si se corta la conexión al guardar, la pantalla consulta si la aplicación
   quedó registrada y la abre. Si no puede confirmarlo, avisa y conserva el
   identificador del envío, incluso al cerrar y reabrir el formulario. Guardar
   de nuevo con los mismos datos recupera el registro sin repetir la salida.
4. Si la app informa que el registro se guardó y la vista quedó sin
   actualizar, recarga y busca la aplicación por fecha, lote y cantidad.
   Comprueba la salida asociada antes de volver a intentar la operación.
5. Para comprobar el cierre de mes, usa una aplicación a las **23:30
   del 30 de noviembre en Colombia**. Ese instante es el 1 de diciembre
   a las 04:30 UTC. La salida y el gasto corresponden al **30 de noviembre**.

### 12. Cerrar las dos ocurrencias con sus responsables

1. En la primera ocurrencia del plan semanal, registra los **6 kg** que
   faltaban después de la aplicación de 4 kg. Ahora queda en **10 de 10 kg**.
2. Entra como el operario reasignado. Abre su tarea desde **Mi trabajo de
   hoy**, regresa a **Fertilización** y registra los **10 kg** de la
   segunda ocurrencia. Un trabajador sin esa asignación recibe un rechazo
   al intentar registrar la aplicación.
3. En la tarea, guarda notas y pulsa **Enviar a revisión**. El supervisor
   o administrador usa **Aprobar trabajo** o **Devolver a ejecución** si
   quedan correcciones. Si hay un impedimento, el trabajador puede usar
   **Reportar bloqueo**, documentarlo y pulsar **Retomar tarea** cuando
   proceda.
4. Al reabrir **Ver plan**, ambas ocurrencias completadas muestran
   **10 kg aplicados y 0 kg pendientes**. Las tareas bloqueadas, en revisión
   o completadas quedan fuera de las opciones para registrar otra aplicación.

### 13. Dibujar dos pasadas superpuestas y leer el mapa del plan

1. En un bloque de **4,84 ha**, abre **Registrar aplicación → Dibujar zona
   aplicada**. Marca cuatro vértices y pulsa **Cerrar perímetro**. En el
   caso de prueba la primera pasada cubre **48 %** del bloque.
2. En la misma ocurrencia, registra una segunda pasada que también cubre
   **48 %** y comparte **32 %** del bloque con la primera. PostGIS une los
   polígonos. El cálculo es `48 % + 48 % − 32 % = 64 %` de cobertura única.
3. Abre **Ver plan → Mapa de ejecución del plan**. Verás **3,10 ha cubiertas
   en verde** y **1,74 ha pendientes en rojo**. Si el perímetro dibujado
   sale del bloque, el servidor rechaza la aplicación.
4. Cambia **Ocurrencia de cobertura** a una segunda fecha que aún no tiene
   aplicaciones. Verás **0 ha cubiertas** y **4,84 ha pendientes** para esa
   visita. Si hay aplicaciones guardadas sin perímetro en la selección,
   la superficie restante aparece **Por verificar**.

### 14. Consultar el mapa de la finca y abrir un plan por bloque

1. Abre **Resumen → Mapa de ejecución de la finca**. Imagina un campo con
   un bloque cubierto y uno pendiente, y otro con un bloque parcial y uno
   sin plan. Los contadores muestran esos estados por campo.
2. Pulsa el polígono del bloque parcial o selecciónalo en **Bloque en el
   mapa**. La lista muestra los planes de ese bloque y su avance declarado.
3. Pulsa **Ver plan** para ver las zonas georreferenciadas de ese plan. Si
   seleccionas el bloque sin plan, aparece **Sin planes vigentes**.

### 15. Registrar un seguimiento con un nuevo análisis

1. Después de aplicar, registra una nueva muestra del mismo bloque. Su
   fecha de muestreo debe ser igual o posterior a la programada en el plan.
2. Ve a **Planes → Registrar seguimiento**. Escribe qué observaste y, si
   corresponde, selecciona ese análisis en **Nuevo análisis de seguimiento**.
3. Guarda, recarga y abre **Ver plan**. Verás la fecha, el autor, la
   conclusión técnica y la referencia del análisis vinculado.
4. En **Resultados y contexto del seguimiento**, compara el boro inicial
   de `0,42 mg/kg` con `0,50 mg/kg` si ambos son de suelo y tienen la misma
   unidad y método. Al usar una muestra foliar o un método distinto, la
   tabla señala que la comparación no es válida. Los eventos sanitarios
   y de cosecha del bloque aportan contexto para la revisión técnica.

### 16. Filtrar, exportar y consultar el historial

1. En **Planes**, usa **Filtrar bloque** y elige el Bloque Norte. Revisa
   las cantidades programadas y aplicadas de ese bloque. Si el plan
   de ejemplo tiene 20 kg programados y 4 kg aplicados, el avance es 4 de 20 kg.
2. Pulsa **Exportar planes CSV**. Revisa que las filas correspondan al
   bloque seleccionado y que la columna de unidad distinga **kg** de **L**.
   Un plan anulado se exporta con su estado cuando coincide con el filtro.
3. Para consultar una ejecución reciente, abre **Aplicaciones** o el
   evento en **Reportes y actividad**. Para consultar registros previos
   al flujo estructurado, usa **Historial anterior** en Fertilización.
4. En ese historial, filtra por **Bloque**, **Desde** y **Hasta**. Abre
   **Ver actividad** para comprobar la fecha y la ubicación, o usa
   **Exportar CSV** para descargar los eventos filtrados del historial.

### 22. Mover una ocurrencia y cancelar solo el saldo pendiente

1. Abre **Ver plan → Tareas y distribución del trabajo** en un plan
   aprobado con dos ocurrencias de **10 kg**. La primera ya tiene **4 kg**
   aplicados.
2. En la segunda, pulsa **Reprogramar**. Cambia la fecha del día 17 al 19,
   escribe el motivo y pulsa **Guardar nueva fecha**. En la agenda aparece
   la misma tarea en su nueva fecha.
3. En la primera, pulsa **Cancelar saldo pendiente**. Revisa los **6 kg**
   que se cancelarán, escribe el motivo y pulsa **Confirmar cancelación**.
4. Reabre el plan y revisa **Historial de ocurrencias**. La primera conserva
   **4 kg aplicados**, su movimiento y su gasto, con **6 kg cancelados** y
   cero pendientes. La segunda conserva **10 kg pendientes**. El historial
   identifica al responsable y el motivo de cada cambio. Reintentar la
   misma operación conserva una sola tarea y una sola anotación de auditoría.

Administración y supervisión gestionan estos cambios en planes recurrentes
aprobados. La reprogramación exige una ocurrencia pendiente o bloqueada de
hoy o posterior, sin aplicaciones, y una nueva fecha futura libre en el
plan. Se conserva la hora de la tarea. Una ocurrencia parcialmente aplicada
puede cancelar su saldo y seguir el flujo de revisión del trabajo ya
registrado. Si se cancela el saldo de una ocurrencia sin ejecución, se
retira de la agenda activa y queda disponible en el historial del plan.

### 23. Corregir una aplicación sin perder el movimiento original

1. Parte de una aplicación de **4 kg** sobre un lote de **16 kg** a
   **250 COP/kg**. Tras comprobar la bitácora, confirma que se ejecutaron **3 kg**.
2. Con rol administrador o supervisor, abre **Ver aplicación** y pulsa
   **Corregir cantidad**. Escribe **3**, el motivo y pulsa **Guardar corrección**.
   La evidencia se agrega en **Fotos adjuntas**.
3. La salida original de **4 kg** sigue en Inventario y se suma una entrada de
   **1 kg** que la menciona. El lote queda en **13 kg** y el gasto pasa de
   1.000 a **750 COP**. **Historial de correcciones** muestra ambas cantidades,
   el motivo, el autor, la fecha y el número del ajuste.

La corrección solo cambia la cantidad. Se puede repetir y cada una queda en el
historial. Un aumento exige saldo en el plan y en el mismo lote. El gasto usa el
costo unitario de la aplicación original y conserva su fecha contable. Las
aplicaciones sin salida de inventario y la anulación total no se corrigen aquí.
El evento de la aplicación agrega la cantidad corregida a sus notas. Si el saldo
de la ocurrencia ya estaba cancelado, una reducción deja un saldo que se puede
cancelar, pero no aplicar.

### Casos propuestos para funciones pendientes

Estos son escenarios de aceptación con datos ficticios. Los pasos describen
el comportamiento que debe incorporarse y verificarse.

#### 17. Seguir una muestra desde la toma hasta un informe corregido

1. Registra `SUELO-NORTE-02` para el ciclo Norte 2027. Anota protocolo,
   etapa, profundidad y punto. Registra toma el 3 de febrero, envío el día
   4 y recepción en laboratorio el día 5.
2. Intenta usar el mismo código para otra muestra de esa finca. Después
   vincula un informe corregido con el informe inicial de la primera muestra.
3. **Resultado esperado.** Se rechaza el código duplicado en la finca. La
   ficha conserva el ciclo, las tres fechas, los resultados con sus unidades
   y métodos, y ambos informes con su relación de sustitución.

#### 18. Cambiar el perfil sin perder una interpretación anterior

1. Aprueba la versión 1 de un perfil de suelo con su rango, fuente, etapa,
   método admisible y vigencia. Interpreta una muestra con ese perfil.
2. Prueba otra muestra del mismo nutriente y unidad con un método fuera
   del perfil. Después aprueba la versión 2 y registra por qué reemplaza
   la primera. Solicita una nueva revisión de la muestra inicial.
3. **Resultado esperado.** La muestra incompatible queda **Sin interpretar**
   con el motivo. Se pueden consultar la interpretación original con su
   versión y la revisión posterior con la versión 2.

#### 19. Aprobar un programa nutricional por ciclo

1. Agrupa en un programa del ciclo Norte 2027 dos planes de ejemplo, uno
   por **20 kg** de un producto y otro por **6 L** de otro. Agrega las
   enmiendas, el diagnóstico, las metas y las etapas, y aprueba la versión 1.
2. Registra una aplicación de **4 kg** del primer plan. Consulta el avance
   del programa y prepara una revisión para cambiar una meta futura.
3. **Resultado esperado.** El programa muestra **4 kg aplicados y 16 kg
   pendientes** del primer producto y **6 L pendientes** del segundo. Las
   unidades quedan separadas. Cuando falta una composición verificable, el
   aporte del nutriente figura como desconocido. La versión anterior y los
   registros ejecutados siguen consultables.

#### 20. Verificar un prerrequisito antes de aplicar

1. En el plan del Bloque Norte, marca una enmienda como obligatoria y deja
   pendiente su verificación. Registra las condiciones de campo, como
   etapa, humedad y lluvia observada.
2. Intenta registrar la aplicación. Después verifica la enmienda o, si
   el protocolo lo permite, haz que el responsable técnico autorice una
   excepción con criterio, motivo y evidencia.
3. **Resultado esperado.** La ejecución queda bloqueada mientras el
   prerrequisito esté pendiente. Al registrar la aplicación se conserva el
   criterio que permitió ejecutarla y las condiciones reportadas.

#### 21. Liberar un lote orgánico y consultar dónde se usó

1. Registra `ORG-NORTE-01` con origen, composición de etiqueta, fecha de
   recepción y ubicación de almacenamiento. Déjalo pendiente de liberación.
2. Intenta seleccionarlo para una aplicación. Luego registra la liberación
   con responsable, fecha y evidencia, y aplica **4 kg**.
3. **Resultado esperado.** El lote permanece fuera de los lotes elegibles
   hasta su liberación. Desde su ficha se puede abrir la aplicación filtrada
   por ciclo y desde la aplicación se puede consultar el lote utilizado.

#### 24. Comparar resultados antes y después de una visita

1. Vincula a una visita de seguimiento las aplicaciones revisadas, una
   muestra inicial de suelo y una muestra de suelo posterior con la misma
   profundidad, unidad y método. Agrega además una muestra foliar del bloque.
2. Guarda la conclusión, una foto de evidencia y la fecha del próximo
   control. Repite la comparación con una muestra de distinta profundidad.
3. **Resultado esperado.** Las series de suelo y foliar quedan separadas.
   La comparación incompatible muestra el motivo y omite la diferencia
   numérica. La visita conserva autor, evidencia, fecha de próximo control
   y vínculo con las aplicaciones revisadas.

#### 25. Corregir datos guardados y retirar un producto del catálogo

1. Detecta una referencia equivocada en un análisis guardado y una fecha
   incorrecta en un plan todavía en borrador. Registra ambas correcciones
   con su motivo.
2. Desactiva un producto que ya se utilizó en un plan aprobado y consulta
   un plan nuevo y el historial del plan anterior.
3. **Resultado esperado.** Las correcciones conservan el antes y el
   después. El producto desactivado queda fuera de las nuevas selecciones.
   En el historial se conserva qué producto, composición y unidad se
   aprobaron para el plan anterior.

#### 26. Recordar una visita de seguimiento

1. Programa una revisión del Bloque Norte para el día 20, con un
   responsable y el canal de aviso configurado en la finca.
2. Comprueba el aviso cuando se acerque la fecha y registra la visita
   desde el vínculo al plan.
3. **Resultado esperado.** El aviso identifica plan, bloque, fecha y
   responsable. Al registrar la visita, la evidencia y el resultado quedan
   ligados al seguimiento del plan.

## Endpoints

La API directa de fertilización usa la base `/api/v1/fertilization` y exige sesión,
pertenencia a la finca y los permisos correspondientes:

| Método | Ruta | Uso |
| --- | --- | --- |
| `GET` | `/fertilization?farmId={id}` | Consulta análisis, planes, aplicaciones y seguimientos de una finca. |
| `POST` | `/fertilization/analyses` | Crea un análisis de suelo o foliar con resultados de nutrientes. |
| `POST` | `/fertilization/analyses/{id}/review` | Registra o actualiza la revisión técnica de un análisis. |
| `POST` | `/fertilization/analyses/{id}/report` | Adjunta el informe de laboratorio en PDF. |
| `GET` | `/fertilization/analyses/{id}/report` | Descarga el informe de laboratorio. |
| `POST` | `/fertilization/plans` | Crea un plan vinculado a un análisis. |
| `POST` | `/fertilization/plans/{id}/approve` | Aprueba un plan con justificación. |
| `POST` | `/fertilization/plans/{id}/cancel` | Anula un plan con justificación. |
| `POST` | `/fertilization/plans/{id}/task` | Genera la tarea o las ocurrencias de campo del plan aprobado. |
| `POST` | `/fertilization/plans/{id}/occurrences/{taskId}/reschedule` | Cambia la fecha de la misma tarea y registra su trazabilidad. |
| `POST` | `/fertilization/plans/{id}/occurrences/{taskId}/cancel-balance` | Cancela la cantidad pendiente de la ocurrencia y conserva la cantidad ya aplicada. |
| `POST` | `/fertilization/plans/{id}/applications` | Registra una aplicación real, incluso parcial, con `coverageGeometry` opcional. |
| `POST` | `/fertilization/applications/{id}/corrections` | Corrige la cantidad con `operationId`, `version` vigente, `quantity` y `reason`. Enlaza un ajuste del mismo lote y recalcula el gasto. Requiere administración o supervisión. |
| `GET` | `/fertilization/plans/{id}/coverage?taskId={taskId}` | Devuelve las zonas cubierta y restante del bloque, sus hectáreas y el número de aplicaciones sin perímetro. Omite `taskId` para consultar todas las ocurrencias juntas. |
| `POST` | `/fertilization/plans/{id}/followups` | Registra el seguimiento técnico y un análisis posterior opcional. |
| `GET` | `/fertilization/profiles?farmId={id}` | Consulta los perfiles de referencia activos de la finca. Con `includeInactive=true` incluye los inactivos. |
| `POST` | `/fertilization/profiles` | Crea un perfil por cultivo, variedad, tipo de muestra y rangos de nutrientes. Requiere rol agronómico. |
| `PUT` | `/fertilization/profiles/{id}` | Edita un perfil y reemplaza sus rangos. Exige la `revision` vigente y una versión nueva si cambia la lectura. Requiere rol agronómico. |
| `POST` | `/fertilization/profiles/{id}/deactivate` · `/activate` | Desactiva o activa un perfil con su `revision` vigente. Requiere rol agronómico. |
| `GET` | `/fertilization/products?farmId={id}` | Consulta el catálogo activo de productos fertilizantes de la finca. Con `includeInactive=true` incluye los inactivos. |
| `POST` | `/fertilization/products` | Crea un producto con código, composición y unidad estándar. Requiere rol agronómico. |
| `PUT` | `/fertilization/products/{id}` | Edita un producto con su `revision` vigente. Requiere rol agronómico. |
| `POST` | `/fertilization/products/{id}/deactivate` · `/activate` | Desactiva o activa un producto con su `revision` vigente. Requiere rol agronómico. |

Un plan puede incluir `productId`, `recurrence` (`NONE`, `WEEKLY`, `BIWEEKLY` o
`MONTHLY`) y `recurrenceUntil`. Al aprobar un plan recurrente se crean todas sus
ocurrencias en `fertilization_plan_task`; repetir `POST /plans/{id}/task` es
idempotente. Una aplicación recurrente debe enviar el `taskId` de su ocurrencia.

Las dos operaciones de cambio por ocurrencia exigen `operationId` (UUID),
`version` vigente y `reason`. Reprogramar requiere además `scheduledOn` en
formato `YYYY-MM-DD`. La respuesta separa `plannedQuantity`, `appliedQuantity`,
`canceledQuantity` y `pendingQuantity`, en la unidad del plan. Conserva la
fecha original y la vigente, y devuelve la auditoría de los cambios.

`coverageGeometry` recibe un GeoJSON `Polygon` en EPSG:4326, con pares
`[longitud, latitud]` dentro del perímetro del bloque. La consulta espacial
devuelve `coveredGeometry` y `pendingGeometry` como GeoJSON `MultiPolygon`
o `null` cuando la zona correspondiente está vacía. `coveredHectares`,
`pendingHectares` y `blockHectares` usan hectáreas geográficas.

Endpoints de apoyo:

| Método | Ruta | Uso en nutrición |
| --- | --- | --- |
| `GET` | `/api/v1/analytics/map?farmId={id}` | Devuelve por bloque la última muestra de suelo disponible y sus resultados. |
| `GET` | `/api/v1/analytics/dashboard?farmId={id}` | Incluye cantidades acumuladas de aplicaciones fertilizantes y sus unidades. |
| `GET` | `/api/v1/tasks?farmId={id}` | Lista las tareas generadas desde planes aprobados. |
| `PATCH` | `/api/v1/tasks/{id}` | Actualiza el avance, bloqueo, envío a revisión o finalización de la tarea. |
| `POST` | `/api/v1/photos` | Adjunta fotos de evidencia al evento creado por una aplicación. |
| `GET` | `/api/v1/photos?eventId={id}` | Lista la evidencia de una aplicación. |
| `GET` | `/api/v1/photos/{id}/content` | Consulta o descarga una foto de evidencia. |

## Pantallas

En modo real, estas pantallas consumen los endpoints anteriores; en modo demo,
los datos de fertilización se conservan localmente en el navegador:

![Mockup · Resumen nutricional con mapa, alertas y aplicaciones recientes](<mockups/09_Fertilizacion.png>)

- **Fertilización** (`#/fertilization`) abre en **Resumen**. **Historial anterior**
  abre los eventos de fertilización registrados antes del flujo estructurado.
  - **Resumen**: capas por nutriente, alertas y porcentaje de planes completados.
    **Crear plan de fertilización** abre el formulario. Desde una alerta, el
    mismo formulario se abre con el bloque y el análisis seleccionados.
    **Registrar aplicación** abre el registro para un plan disponible o permite
    seleccionar uno cuando hay varios.
  - **Análisis**: captura N, P, K, pH, materia orgánica, Ca, Mg, S, B y Zn;
    muestra unidades, métodos, laboratorio, muestra, informe e interpretación
    preliminar; permite abrir el detalle y descargar o adjuntar el PDF.
  - **Planes**: crea, consulta, aprueba, anula y convierte planes aprobados en
    tareas; muestra diagnóstico, dosis, cobertura, aplicación acumulada,
    catálogo de productos y frecuencia de aplicación.
  - **Aplicaciones**: registra cantidad, fecha, cobertura, método, lote y notas;
    selecciona la ocurrencia de un plan recurrente, muestra el detalle y permite
    adjuntar fotos de evidencia.
  - **Perfiles y catálogo** son paneles de apoyo en el modo conectado.
    ADMIN, SUPERVISOR y AGRONOMIST pueden crear, editar y desactivar perfiles por finca,
    cultivo, variedad y muestra, y registrar una decisión técnica confirmada,
    pendiente de seguimiento o rechazada desde el detalle del análisis.
    También pueden registrar, editar y desactivar productos con composición y unidad estándar.
![Captura de QA · Registro de una aplicación parcial · 26 nov 2026](<qa-evidence/2026-11-26/fertilizacion/04.jpg>)
![Captura de QA · Saldos, seguimiento y evidencia recuperados · 26 nov 2026](<qa-evidence/2026-11-26/fertilizacion/11.jpg>)

- **Mapas → Nutrientes** (`#/maps`) muestra rangos observados entre muestras
  comparables, área de los bloques con esas muestras y una comparativa por bloque.
  La trazabilidad conserva fecha, referencia, unidad, método, laboratorio e
  interpretación preliminar. En demo se pueden comparar humedad y nutrientes en
  un mapa dividido. En modo conectado se muestran ambos resúmenes y leyendas
  junto al plano de la capa activa.
- **Dashboard → Nutrientes** (`#/dashboard`): capa resumida de nutrientes en el
  mapa principal. **Abrir mapa completo** lleva a la vista de Mapas.
- **Mi trabajo de hoy** (`#/tasks`): muestra las tareas de fertilización generadas
  desde planes aprobados y permite avanzar, bloquear, enviar a revisión o completar
  la ejecución según el rol.
- **Reportes y actividad** (`#/reports`): consulta el evento agrícola creado por
  una aplicación y su historial general.

La interpretación que aparece en Análisis y Mapas requiere revisión técnica para
confirmar deficiencias y decidir recomendaciones, dosis o prescripciones.

## Cálculos y revisión

Solo se convierte la dosis elegida por el técnico a cantidad total:
`kg/ha × ha`, `L/ha × ha`, `g/planta × plantas ÷ 1000` o
`mL/planta × plantas ÷ 1000`. En Análisis y Mapas, el API selecciona el perfil
activo de la finca por cultivo, variedad opcional y tipo de muestra. Después
busca rangos por nutriente, unidad y método de laboratorio. El método debe coincidir
con el del informe, sin distinguir mayúsculas ni espacios repetidos. Los rangos
creados antes de exigir el método no interpretan resultados: hay que crear un
perfil nuevo que lo indique. La primera interpretación que aplica un perfil se
guarda con el análisis y no cambia al crear perfiles posteriores. En demo se usa un perfil ilustrativo de suelo para
banano y plátano.
La composición se transcribe como texto de etiqueta; no se estima absorción.
El técnico debe comprobarla con el informe y el contexto del cultivo.

Generar tareas es idempotente: repetir la solicitud no duplica la tarea de una
aplicación única ni las ocurrencias de un plan recurrente. En un plan recurrente,
el total mostrado después de generar tareas es la suma de las cantidades previstas
por ocurrencia, mientras cada aplicación se valida contra su propia tarea.
Las tareas bloqueadas, en revisión o terminadas no admiten más aplicaciones.
El plan muestra programado/aplicado con unidades separadas, vencimiento de revisión
y seguimientos con autor, fecha, conclusión y nuevo análisis opcional. Los filtros
son por bloque; el CSV exporta planes sin mezclar kg con L.

El mapa utiliza **la última muestra de suelo registrada por bloque**, ordenada por
fecha e ID; no exige que incluya todos los nutrientes. Las muestras foliares no
sustituyen al suelo. Si la muestra más reciente no midió un nutriente, se muestra
«Sin dato» en vez de recuperar silenciosamente un valor antiguo. Se muestran
unidades, método, laboratorio, referencia y fecha, y no se promedian muestras
históricas.

Análisis y **Mapas → Nutrientes** muestran «Sin interpretar» cuando el servidor
no encuentra un perfil o rango compatible con la muestra. El API permite listar
y crear perfiles y productos. Para cambiar un perfil se puede crear otro. El API
prioriza los más específicos y luego los de mayor ID. Los colores del mapa
representan la distribución de valores medidos en muestras comparables.

Los registros antiguos de monitoreo permanecen conservados, pero al no tener
suficiente trazabilidad analítica no se convierten en muestras certificadas.

## Relación con la cartilla local

Referencia revisada: `cartilla-platano-ICA-final-BAJA.pdf`, sobre manejo
fitosanitario del **plátano**, no una tabla universal de fertilización de banano.
Las páginas PDF 8–9 integran fertilización, riego y drenaje al manejo preventivo;
las páginas 29–30 mencionan fertilización adecuada en el manejo de sigatoka;
la página 35 relaciona picudos secundarios con desequilibrios nutricionales
(incluidos K y B); la página 39 advierte que algunos síntomas radicales pueden
parecer deficiencias nutricionales y requieren diagnóstico de laboratorio.
Esto motiva conservar contexto sanitario y revisión técnica, no inferir
deficiencias ni recomendar dosis o tratamientos a partir de una plaga.
Las asociaciones se documentan, no se presentan como causalidad demostrada.

## Operación y límites

Flyway aplica las migraciones al reiniciar el backend. V38 ajusta la fecha de
los movimientos y gastos automáticos existentes con su aplicación de origen.
V39 permite almacenar las zonas georreferenciadas de las aplicaciones.
Los registros, PDF e imágenes se guardan en PostgreSQL y deben incluirse en sus
copias de seguridad. Los perfiles de referencia ya son configurables por finca, cultivo,
variedad y tipo de muestra; su contenido debe ser validado por el responsable técnico.
Quedan pendientes la integración con laboratorios, el análisis foliar
comparativo y las correlaciones causales con rendimiento o sanidad. Las
existencias y el costo unitario de cada lote se gestionan en **Inventario**.
`POST /api/v1/fertilization/plans` acepta `inventoryProductId`, el identificador
del producto de inventario de la finca. `productId` identifica el producto del
catálogo agronómico y conserva la composición y la dosis de referencia. Los
planes que solo indican un nombre lo vinculan si hay un único producto
compatible en la unidad de la aplicación. Si el producto aún no está en
inventario, la ejecución resuelve ese vínculo al registrar el primer consumo.
Todavía no hay validación específica por
método de laboratorio, niveles de confianza ni recomendaciones automáticas de fertilización.
La fecha de seguimiento se muestra en el módulo, no envía notificaciones externas.
Los permisos se verifican en cada endpoint; archivos PDF se entregan como descarga,
no se ejecutan ni se muestran embebidos. No hay escáner antivirus integrado.

En modo demo, muestras con datos distintos para cada nutriente, planes,
aplicaciones e informes se conservan localmente. Los PDF comparten el límite de
almacenamiento del navegador; un error de cuota se comunica sin afirmar guardado.
Las fotos usan IndexedDB. «Restablecer demostración» elimina estos cambios.

## Persistencia JPA y verificación

El servicio de fertilización ejecuta consultas nativas mediante `EntityManager`.
Los bloqueos y las transacciones protegen la aprobación, la generación de tareas y
el registro de aplicaciones parciales. Cada aplicación conserva el vínculo entre
plan, ocurrencia, evento y evidencia. [Persistencia JPA](../README.md#jpa-persistence)

- API aislada en H2 con `./gradlew test --tests '*FertilizationApiTest'`.
- Integración con el PostGIS configurado con
  `./gradlew test --tests '*FertilizationPostgresTest'`.
- Navegador desde `frontend` con `npx playwright test tests/fertilization.spec.ts`.

El recorrido QA del 25 de noviembre de 2026 verificó análisis, plan, aprobación,
tarea, aplicación y seguimiento contra la API conectada a PostGIS.
[Informe del recorrido conectado del 25 de noviembre a las 14:07](../frontend/playwright-report/agro-qa-20261125-140701-ab730663/walkthrough/index.html)

### Funcionalidades probadas y resultados

#### Caso 22 en PostGIS

| Prueba | Resultado del 2 de diciembre de 2026 |
| --- | --- |
| [Integración de ocurrencias](../src/test/java/com/yourco/agro/FertilizationOccurrencePostgresTest.java) | **3 de 3 aprobadas.** Reprograma la misma tarea sin duplicarla al reintentar o regenerar. Conserva motivo, autor, fechas y saldos en la auditoría. Con 4 kg aplicados y 6 kg cancelados en la primera ocurrencia, quedan 10 kg pendientes en la segunda. Se verifica que el evento, la salida y el gasto original de 1.000 COP se conservan, así como los permisos, el control de versión y el bloqueo de reactivación de una tarea cancelada antes de aplicar. |
| Pruebas de Fertilización en Gradle | **17 de 17 aprobadas**, incluidas las tres integraciones nuevas. [Informe](../frontend/playwright-report/fertilizacion-ocurrencias-20261202-204339-3746/gradle/index.html) |
| [Guion de Chrome en PostGIS](../frontend/tests/fertilization-occurrences.spec.ts) | **2 de 2 aprobadas**, en escritorio y móvil. Usa ambos formularios, recarga y verifica que persistan la fecha de la tarea, las cantidades y los motivos visibles. [Informe](../frontend/playwright-report/fertilizacion-ocurrencias-20261202-204434-fb3c/browser/index.html) |
| Regresión completa de Gradle | **119 de 119 aprobadas** con PostGIS temporal y las pruebas aisladas de API. Se ajustó el dato de vencimiento de una prueba de Inventario para usar la fecha de negocio de la finca. [Informe](../frontend/playwright-report/fertilizacion-ocurrencias-20261202-204701-15b0/gradle/index.html) |
| Recorrido conectado existente | **23 pasos aprobados** en Chrome con PostGIS. Se verificó de nuevo el registro de aplicaciones, la cobertura y el gasto. El escenario de concurrencia compara la fecha contable con la fecha de negocio de la finca. [Informe](../frontend/playwright-report/qa-modulos-20261202-205210-9e889d/playwright/index.html) |

#### Recorrido conectado de Fertilización

Desde la raíz del repositorio, este comando abre Chrome visible, prueba solo
Fertilización y deja 15 segundos para revisar cada paso. Inicia una finca de
QA en PostGIS temporal y guarda el informe, el video y las capturas en
`frontend/playwright-report/qa-modulos-*`.

```sh
scripts/qa-modulos/fertilizacion.sh --postgis --pause-ms 15000 --action-ms 700
```

Para ver solo el dibujo, el resultado del solapamiento y el filtro de
ocurrencia, ejecuta el mismo guion con `--coverage-only`.

```sh
scripts/qa-modulos/fertilizacion.sh --postgis --coverage-only --pause-ms 15000 --action-ms 350
```

El [guion automatizado](../frontend/tests/fertilization.spec.ts) prepara la
finca por API y abre directamente **Fertilización**. El recorrido conserva la
muestra de suelo con GPS y foto, el plan, la aplicación parcial de 4 kg con
su foto, el seguimiento y el mapa de ejecución del plan. Abre **Mi trabajo
de hoy** únicamente para ejecutar y revisar las tareas de Fertilización.
Las comprobaciones de las salidas y los gastos asociados usan la API.

| Comprobación | Alcance |
| --- | --- |
| Operario reasignado | Ve su tarea, aplica los 10 kg de su ocurrencia y envía el trabajo a revisión. Se confirma que otro operario recibe un rechazo y que el costo de la aplicación se reserva a los roles autorizados. |
| Cierre de ambas recurrencias | Las dos tareas llegan a completadas y el plan conserva 20 de 20 kg tras recargar. Las tres aplicaciones generan gastos por 5.000 COP y dejan 6 kg en el lote. |
| [Mapa por campo y bloque](../frontend/tests/support/fertilization-map-qa.ts) | Cuatro bloques de prueba muestran los estados cubierto, parcial, pendiente y sin plan. Se revisan leyenda, contadores, selección y los planes de cada bloque. |
| [Mapa del plan con pasadas superpuestas](../frontend/tests/support/fertilization-spatial-qa.ts) | Dibuja dos polígonos en el formulario, verifica una unión del 64 % y un resto del 36 %, rechaza una zona fuera del bloque y comprueba el filtro por ocurrencia. |
| [Calendario mensual](../frontend/tests/support/fertilization-resilience-qa.ts) | El período empieza el 31 de enero e incluye febrero y marzo. Se comprueban las fechas generadas, el límite y el reintento de generación de tareas. |
| [Guardados simultáneos](../frontend/tests/support/fertilization-resilience-qa.ts) | Dos aplicaciones compiten por las existencias. El reintento de la ganadora recupera el mismo evento, salida y gasto. |
| [Recuperación de evidencia](../frontend/tests/support/fertilization-evidence-qa.ts) | Los reintentos de la foto y el PDF conservan el mismo análisis y sus coordenadas, notas y resultados. |

El 26 de noviembre de 2026 se aprobaron los **20 pasos en Chrome visible**
con pausas de 15 segundos. La prueba duró 7 minutos y 17 segundos. También
aprobó la comprobación independiente del perfil móvil con PostGIS.
[Video y 20 capturas](../frontend/playwright-report/qa-modulos-20261126-123724-2cc5ce/modulos/fertilizacion.html) ·
[Informe de Chrome visible](../frontend/playwright-report/qa-modulos-20261126-123724-2cc5ce/playwright/index.html) ·
[Informe móvil](../frontend/playwright-report/fertilizacion-cobertura-20261126-124324-bafc/index.html)

El 29 de noviembre se aprobaron los **23 pasos del recorrido completo** en
Chrome sin pausas y los **tres pasos del mapa en Chrome visible**, con pausas
de 15 segundos. La prueba espacial mostró **3,10 ha cubiertas** y **1,74 ha
pendientes** de un bloque de 4,84 ha. La primera ejecución visible del
recorrido completo se detuvo después del paso 15 al cerrar un diálogo.
La revalidación de Gradle aprobó 81 pruebas, incluidas 14 de Fertilización.
[Video y capturas del mapa](../frontend/playwright-report/qa-modulos-20261129-104749-a729dc/modulos/fertilizacion.html) ·
[Informe de los 23 pasos](../frontend/playwright-report/qa-modulos-20261129-104807-b8eaad/playwright/index.html) ·
[Informe de Gradle](../frontend/playwright-report/qa-modulos-20261129-104749-a729dc/gradle/index.html)

#### Recorrido de Fertilización en demostración

Desde la raíz del repositorio, abre Chrome y deja 15 segundos para leer cada
paso. El recorrido utiliza la aplicación actual con datos de demostración.

```sh
scripts/qa-modulos/fertilizacion.sh --pause-ms 15000 --action-ms 700
```

El [recorrido automatizado](../frontend/qa/modules/fertilizacion.spec.ts)
muestra el mapa de potasio, crea el plan desde una alerta, exige aprobación y
tarea, y registra una aplicación de 5 kg con su foto. Después guarda el
seguimiento, comprueba que 21 kg exceden los 20 kg de saldo, registra los
20 kg restantes y verifica que el plan ya no permite aplicar. También
registra una muestra foliar, rechaza un archivo con firma inválida y compara
los bytes del informe descargado tras recargar. La recarga conserva el
saldo, el seguimiento y la foto.
[Informe, pantallazos y video del recorrido ampliado](qa-evidence/README.md#fertilización-ampliada)

Los perfiles personalizados y la revisión persistida del diagnóstico usan
una finca conectada. El seguimiento del plan que muestra el recorrido es
una revisión posterior a la aplicación.

#### Revalidación del 26 de noviembre de 2026

| Pruebas | Comprobaciones nuevas | Resultado |
| --- | --- | --- |
| [Recorrido grabado](../frontend/qa/modules/fertilizacion.spec.ts) | Once pasos con los casos de aprobación, saldo, seguimiento, muestra foliar, informe y foto descritos arriba. | 1 aprobada. [Pantallazos y video](qa-evidence/README.md#fertilización-ampliada) |
| [Suite de Fertilización en Chrome](../frontend/tests/fertilization.spec.ts) | Anular un borrador, conservar el motivo y excluir otro bloque al exportar los planes. Incluye los casos anteriores de análisis, aplicación, mapa y permisos. | 8 ejecuciones aprobadas en escritorio y móvil con demo o API simulada. [Informe](../frontend/playwright-report/fertilizacion-audit-demo/index.html) |
| [Caso conectado en Chrome](../frontend/tests/fertilization.spec.ts) | Aprobar y abrir dos ocurrencias semanales sin recargar, conservar saldos separados, excluir el lote vencido, descontar 4 kg, generar una salida y un gasto de 1.000 COP. Recuperar el seguimiento con un análisis posterior vinculado. | 2 ejecuciones aprobadas contra PostGIS temporal, en escritorio y móvil. [Informe](../frontend/playwright-report/fertilizacion-audit-live/index.html) |
| [API de Fertilización](../src/test/java/com/yourco/agro/FertilizationApiTest.java) | Incluye los nombres de campos de fechas, tareas y seguimientos que consume el navegador, además de permisos, lotes, idempotencia y reversión. | 8 aprobadas con H2. [Informe](../frontend/playwright-report/fertilizacion-audit-api/index.html) |

#### Cobertura conectada adicional

Las pruebas siguientes usan la interfaz de Chrome y una finca temporal en
PostGIS. Pasaron las **6 ejecuciones nuevas** y las **16 de la suite de
Fertilización** en conjunto, con escritorio y móvil.
[Informe de Playwright](../frontend/playwright-report/fertilizacion-cobertura-20261126-103132-3c0d/index.html) ·
[Pantallazos](qa-evidence/README.md#diagnóstico-catálogo-e-informe-foliar)

| Prueba | Qué verifica |
| --- | --- |
| [Diagnóstico y revisión técnica](../frontend/tests/fertilization-diagnosis.spec.ts) | Rechazar rangos invertidos. Aplicar el perfil específico de la variedad aunque exista un perfil general más reciente. Distinguir alto, bajo, en rango y sin interpretar por unidad incompatible. Guardar una revisión, recuperar su decisión y notas y actualizarla de seguimiento a confirmada. |
| [Catálogo y unidad de dosis](../frontend/tests/fertilization-catalog.spec.ts) | Crear un producto con unidad estándar L/ha. Verificar que la API rechaza kg/ha. Guardar el plan con la unidad correcta y recuperar el nombre y la composición del catálogo y la cantidad calculada tras recargar. |
| [Informe foliar](../frontend/tests/fertilization-report.spec.ts) | Rechazar un archivo con firma inválida. Crear la muestra foliar de 0 cm con su resultado y método, cargar el PDF por la API y descargar el mismo contenido tras recargar. |

El recorrido conectado ampliado comprueba la recuperación tras un fallo al
cargar el informe y el cierre de dos ocurrencias con cargos separados en
PostGIS.

![Captura de QA · Revisión técnica confirmada después de recargar en móvil · PostGIS de QA, 26 nov 2026](<qa-evidence/2026-11-26/fertilizacion-conectada/revision-confirmada-mobile.jpg>)

#### Resultados históricos

| Prueba automatizada | Funcionalidades verificadas | Resultado del 25 de noviembre de 2026 |
| --- | --- | --- |
| [Recorrido original de Fertilización](qa-evidence/README.md#fertilizacion) | Consultar potasio y alertas por bloque. Crear el plan desde la alerta con muestra y lote precargados. Aprobar y generar tarea. Registrar 5 kg, 0,5 ha y lote de producto. Adjuntar la foto y comprobar cantidades y producto en el resumen. | 1 aprobada en la revalidación, con datos de demostración. [Informe por módulo](test-results.md#recorridos-por-módulo-del-25-de-noviembre) |
| [Suite de Fertilización en Chrome](../frontend/tests/fertilization.spec.ts) | Guardar B y el método de laboratorio. Convertir g/planta a kg. Exigir aprobación y tarea. Persistir aplicación parcial, foto y seguimiento tras recargar. Consultar unidad, método y referencia de B, verificar la unidad de Ca y distinguir N, P y B en el mapa. En modo conectado con API simulada, registrar una muestra como trabajador con CSRF y sin consultar miembros. | 6 aprobadas, 3 en escritorio y 3 en móvil. [Informe de Chrome](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/browser/index.html) |
| [Pruebas unitarias de dominio](../frontend/src/lib/domain.test.ts) | Clasificar resultados compatibles y dejar pendientes los no interpretables. Resumir atención y revisión técnica sin generar dosis. | 2 casos de nutrición aprobados en la suite de 11. [Salida de unitarias](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/unitarias-frontend.txt) |
| [API de Fertilización en H2](../src/test/java/com/yourco/agro/FertilizationApiTest.java) | Validar finca, permisos, bloque, coordenadas, fechas y unidades. Crear un perfil, interpretar y revisar una muestra con autorización. Aprobar con versión, generar la tarea sin duplicados y guardar aplicaciones parciales válidas con evento y saldo. Rechazar estados o cantidades inválidas. Descargar el PDF autenticado y validar seguimientos. Elegir la última muestra de suelo. Convertir las cuatro unidades de dosis, conservar la auditoría de anulación y comprobar el catálogo, la generación recurrente y el saldo por ocurrencia. | 7 aprobadas. [Informe de Gradle](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.FertilizationApiTest.html) |
| [Integración con PostGIS](../src/test/java/com/yourco/agro/FertilizationPostgresTest.java) | Persistir muestra, plan aprobado, tarea sin duplicados y aplicación parcial vinculada a su evento. Recuperar la última muestra de suelo y listar las aplicaciones de la finca. | 1 aprobada. [Informe de Gradle](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.FertilizationPostgresTest.html) |
| [Recorrido conectado de la finca QA](../frontend/tests/manual-agricultural-workflow.spec.ts) | Pasos 10–15, desde el muestreo y el plan hasta el seguimiento de una aplicación de 5 kg. | Aprobado el 25 de noviembre a las 14:07 y el 26 de noviembre. La revalidación del 25 a las 15:51 se detuvo al comprobar el surco. [Historial y resultado de la revalidación](test-results.md#recorrido-conectado) |

### Pantallazos y video

- [Captura de la revalidación de Fertilización](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/modulos/data/488939db4d5346a139b538fd2d785bb7b6dea0f9.png)
- [Galería con capturas por paso y video del recorrido de demostración](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/fertilizacion.html) · [Video WebM](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/fertilizacion.webm)
- [Índice de evidencia de Fertilización](qa-evidence/README.md#fertilizacion)
