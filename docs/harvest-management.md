# Cosecha y producción

La pantalla **Cosecha y producción** registra cortes y resultados productivos asociados a su ubicación y ciclo de cultivo. El ciclo se administra en [Gestión del cultivo](crop-management-requirements.md).

![Mockup · Mapa de producción y resumen de calidad](<mockups/13_Cosecha_y_produccion.png>)

## Requerimientos funcionales y estado

| ID | Requerimiento | Estado y funcionalidad disponible |
| --- | --- | --- |
| COS-01 | Registrar una cosecha en el campo, bloque o surco donde ocurrió. | Implementado. La pantalla exige seleccionar un ciclo compatible con la ubicación y registra fecha, cultivo, variedad y área. |
| COS-02 | Registrar producción, calidad y merma de cada corte. | Implementado. Se guardan estimado, cantidad cosechada, unidad, grado de calidad, cantidad rechazada, motivo si hay rechazo y notas. Se admiten `g`, `kg`, `t`, `lb`, `cajas`, `racimos` y `unidades`. |
| COS-03 | Consultar y corregir registros de cosecha. | Implementado. El historial permite abrir el detalle y editar el registro. La API valida ubicación, ciclo, fecha y cantidades y aplica permisos por finca. Rechaza una fecha de cosecha futura en Colombia, también cuando falta y se toma de la fecha del registro. |
| COS-04 | Filtrar producción y comparar el estimado con el resultado. | Implementado. Se puede filtrar por bloque, ciclo y unidad y buscar por texto. La tabla calcula la variación por registro como `cosechado + rechazado − estimado`. Los totales usan una sola unidad a la vez y omiten los registros antiguos sin unidad. Si ninguno tiene unidad, muestran una raya. |
| COS-05 | Consultar producción por bloque y distribución de calidades. | Implementado. El mapa muestra la cantidad cosechada por bloque para la unidad del resumen. La distribución de calidades cuenta registros por grado. |
| COS-06 | Mostrar próximos cortes programados. | Parcial. La pantalla lista tareas de cosecha próximas y enlaza a **Tareas**. Falta relacionar cada corte realizado con la tarea que lo originó y conciliar estimado, ejecución y entregas. |
| COS-07 | Conservar la trazabilidad histórica. | Implementado para las correcciones. El detalle del corte muestra autor, fecha, motivo y valores anteriores y nuevos. Los eventos históricos `HARVEST_EVENT` siguen disponibles en los flujos de actividad. Falta anexar evidencia (COS-12). |

[Pantalla y formulario de cosecha](../frontend/src/pages/Harvest.tsx) · [API de registros productivos](../src/main/java/com/yourco/agro/monitoring/CropMonitoringRecordController.java) · [Validaciones de producción](../src/main/java/com/yourco/agro/monitoring/CropMonitoringRecordService.java) · [Criterios de las guías agronómicas](guias-agronomicas-aplicadas.md#cosecha-y-producción)

## Correcciones de un corte

Al editar una cosecha, la pantalla exige el **motivo de la corrección**. El detalle del corte
muestra cada corrección en la sección **Correcciones**, con la más reciente primero.

- `PATCH /api/v1/monitoring-records/{id}` acepta `correctionReason`, de hasta 1.000 caracteres.
  Un texto en blanco devuelve 400. Es opcional para no romper a otros clientes: si falta, la
  corrección se guarda sin motivo.
- `GET /api/v1/monitoring-records/{id}/corrections` devuelve `version`, `correctedAt`,
  `correctedByUserId`, `correctedByName`, `reason`, `before` y `after`. Requiere pertenecer a la
  finca. En registros que no son cosechas la lista queda vacía.
- La corrección se guarda en `harvest_correction` junto con el cambio. Guardar los mismos valores,
  o una edición rechazada, no deja corrección.
- Las ediciones anteriores a esta función no tienen historial. Los cambios que no pasan por la
  edición, como los de la base de datos, tampoco.
- Al eliminar un corte se eliminan sus correcciones.

Pruebas de [correcciones en PostgreSQL](../src/test/java/com/yourco/agro/monitoring/HarvestCorrectionPostgresTest.java)
y [navegador](../frontend/tests/harvest-records.spec.ts).

## Harvest AI

### Probar CatBoost con fincas simuladas

Pulsa **Probar CatBoost** en demostración o con tu finca conectada. El escenario
**V1 vs. V2** compara el historial de cosechas con un modelo que también usa
temperatura, lluvia, humedad del suelo, riego, nitrógeno, edad de racimos e
incidencia sanitaria. Selecciona cultivo, finca ficticia y fecha de corte.
Las dos versiones se entrenaron con las mismas cosechas del nuevo escenario.
La opción **Original** conserva el simulador anterior y su serie de producción.

Consulta el MAE y el WAPE de las siete semanas visibles o abre el resumen por
plazo de las cuatro fincas de prueba. El simulador se ejecuta en el navegador y
no lee ni escribe registros de la finca. Las guías de [V2](../ml/harvest/SIMULACION_V2.md)
y [V1](../ml/harvest/SIMULACION.md) explican cómo regenerar los datos y los modelos.
Los resultados sintéticos no validan el desempeño en campo.

### Pronóstico de la finca

En **Cosecha y producción** (`/#harvest`), conecta la finca y elige el cultivo y la unidad
de proyección. El panel estima la cantidad cosechada en **toda la finca** para cada
una de siete semanas de lunes a domingo. Los filtros del historial y del mapa son
independientes. La primera cifra representa la semana en curso completa, calculada al
cierre del domingo anterior en Colombia. No es la cantidad pendiente por cosechar.
Los cortes de esta semana entran al cálculo el lunes siguiente. Las correcciones
de semanas anteriores se reflejan al volver a consultar. En demostración se muestran
las instrucciones para conectar la finca.

Se necesitan cuatro semanas cerradas consecutivas con registros. Por ejemplo, con
40, 80, 120 y 160 kg semanales, la primera proyección es de 100 kg **por semana**.
Un cero registrado cuenta. Una semana sin datos interrumpe la serie. Comprueba
que estén registrados todos los cortes porque un solo registro basta para contar
la semana y una carga parcial puede subestimar la producción.

### Contrato de consulta

`GET /api/v1/analytics/harvest-forecasts?farmId=1&crop=Banano&yieldUnit=kg`

- Requiere sesión y acceso de lectura a la finca. Parámetros obligatorios, con
  `farmId` positivo. Entrada inválida devuelve 400, falta de sesión 401 y finca ajena 403.
- Suma `harvestedQuantity` por fecha efectiva de registros `HARVEST` en las últimas
  104 semanas cerradas. Cada corte cuenta por separado. Excluye rechazo, estimados
  manuales y eventos antiguos `HARVEST_EVENT`. No modifica registros.
- `crop` admite Banano o banana, y Plátano, platano o plantain. Se ignoran mayúsculas
  y espacios exteriores. Los cortes sin cultivo reconocido o fecha efectiva se omiten,
  incluso si tienen un ciclo asociado. `yieldUnit` admite las unidades de COS-02
  sin conversiones. Las proyecciones son valores esperados y pueden tener decimales.
- La respuesta 200 incluye `farmId`, `crop`, `yieldUnit`, `historyThrough` (domingo),
  `consecutiveWeeks`, `requiredWeeks` y `weeks`. Cuando faltan semanas, `weeks` es
  una lista vacía. Cada elemento tiene `weekStart`, `weekEnd` (fechas ISO inclusivas),
  `quantity`, `method`, `mae` y `validationWeeks`.

### Selección del método

Para cada horizonte se comparan pronósticos retrospectivos de los mismos objetivos.
Cada uno usa exclusivamente las semanas anteriores disponibles a esa distancia.
Hasta contar con ocho objetivos comparables se usa la media de cuatro semanas,
con `mae=null` y `validationWeeks=0`. Hay ocho objetivos para la primera semana
con 12 semanas de historial, y para la séptima con 18.

| Método | Cálculo |
| --- | --- |
| `MOVING_AVERAGE` | Media de los cuatro totales semanales más recientes. |
| `LAST_WEEK` | Último total semanal observado. |
| `SEASONAL_AVERAGE` | Media de cinco semanas centradas 52 semanas antes de la semana objetivo. Requiere 62 semanas para incluir la evaluación. |
| `KNN` | Busca las tres ventanas de cuatro semanas más cercanas por distancia euclidiana y promedia sus resultados observados al mismo horizonte. Requiere al menos ocho pares de ventana y resultado en el primer corte de evaluación. |

Se elige el menor error absoluto medio (MAE), con desempate en el orden de la tabla.
Se evalúan ocho objetivos recientes y, cuando entra el promedio estacional, todos
los objetivos comunes disponibles (hasta 50). El MAE se expresa en la unidad elegida
y corresponde a la selección del método. Las correcciones y los registros tardíos
impiden reconstruir con exactitud qué datos se conocían en cada fecha.

### Pronósticos guardados

El panel calcula la proyección en cada consulta y no la guarda. Aparte, una tarea
programada conserva en `harvest_forecast` la primera proyección de cada semana para
compararla después con lo cosechado. Todavía no hay una pantalla ni un endpoint que
muestren esos registros.

- Se ejecuta de martes a domingo a las 02:30 en hora de Colombia. El lunes queda libre
  para registrar los cortes del fin de semana. `agro.harvest.forecast.cron` cambia el
  horario. Si el servidor estaba apagado el martes, guarda la semana en la siguiente
  ejecución y `issued_at` indica cuándo ocurrió.
- Incluye cada finca, cultivo y unidad con cortes en la última semana cerrada y al
  menos cuatro semanas consecutivas. Guarda siete filas, una por plazo.
- **Una proyección guardada no cambia.** Repetir la tarea o corregir un corte antiguo
  deja las filas como estaban. El panel sí refleja la corrección, por lo que puede
  mostrar otra cantidad.
- `selection_mae` es el error de las semanas usadas para elegir el método. Queda vacío
  si no hubo validación.
- `forecaster_version` identifica el cálculo. Cambia `HarvestForecaster.VERSION` cuando
  una modificación pueda alterar los resultados.
- Al eliminar una finca se eliminan sus pronósticos.

Esta consulta mide el error por plazo y versión del cálculo en las semanas ya cerradas. Una semana sin cortes
registrados se omite, porque no equivale a una cosecha de cero.

```sql
SELECT f.farm_id, f.crop, f.yield_unit, f.forecaster_version, f.horizon, COUNT(*) AS weeks,
       AVG(ABS(f.quantity - h.harvested)) AS mae,
       100 * SUM(ABS(f.quantity - h.harvested)) / NULLIF(SUM(h.harvested), 0) AS wape_percent
FROM harvest_forecast f
CROSS JOIN LATERAL (
  SELECT f.history_through + 1 + 7 * (f.horizon - 1) AS week_start
) target
JOIN LATERAL (
  SELECT SUM(r.harvested_quantity) AS harvested
  FROM crop_monitoring_record r
  LEFT JOIN block b ON b.id = r.block_id
  JOIN field d ON d.id = COALESCE(r.field_id, b.field_id)
  WHERE d.farm_id = f.farm_id AND r.record_type = 'HARVEST'
    AND LOWER(TRIM(r.yield_unit)) = f.yield_unit
    AND LOWER(TRIM(r.crop)) = ANY (CASE f.crop WHEN 'BANANA' THEN ARRAY['banano', 'banana']
      ELSE ARRAY['plátano', 'platano', 'plantain'] END)
    AND r.actual_harvest_date BETWEEN target.week_start AND target.week_start + 6
) h ON h.harvested IS NOT NULL
WHERE target.week_start + 6 < (now() AT TIME ZONE 'America/Bogota')::date
GROUP BY f.farm_id, f.crop, f.yield_unit, f.forecaster_version, f.horizon
ORDER BY f.farm_id, f.crop, f.yield_unit, f.forecaster_version, f.horizon;
```

El [experimento reproducible](../ml/harvest/README.md) compara el cálculo Java con
modelos entrenados en una muestra de banano de magnitudes alteradas. La aplicación
no requiere Python, archivos externos ni un servicio de inferencia. Falta evaluar
prospectivamente por finca y cultivo, en especial para plátano.

Pruebas de [pronóstico](../src/test/java/com/yourco/agro/monitoring/HarvestForecasterTest.java),
[API](../src/test/java/com/yourco/agro/monitoring/HarvestForecastApiTest.java),
[PostgreSQL](../src/test/java/com/yourco/agro/monitoring/HarvestForecastPostgresTest.java),
[pronósticos guardados](../src/test/java/com/yourco/agro/monitoring/HarvestForecastIssuePostgresTest.java)
y [navegador](../frontend/tests/harvest-forecast.spec.ts).

## Funcionalidades verificadas

| Prueba automatizada | Comprobaciones | Resultado registrado |
| --- | --- | --- |
| [Recorrido del módulo](../frontend/qa/modules/cosecha.spec.ts) | Consultar el historial y la columna de rechazo, abrir el detalle con cantidad y notas, editar la cantidad a 1.181 kg y comprobar el dato en el historial y el detalle tras recargar. | 1 de 1 aprobada el 25 de noviembre de 2026, con datos de demostración. |
| [Historial de cosecha en navegador](../frontend/tests/app.spec.ts) | Abrir el detalle desde el historial, editar la cosecha y verificar que el cambio persiste tras recargar. | 2 de 2 aprobadas el 25 de noviembre, en escritorio y móvil. |
| [API agrícola](../src/test/java/com/yourco/agro/AgriculturalApiTest.java) | Crear y consultar registros `HARVEST` a nivel de campo y de surco, filtrar por ciclo y verificar los datos de calidad y rechazo. Editar estimado, área y cantidad y verificar la cantidad y el estimado actualizados en la capa geográfica. | Aprobado el caso que incluye cosecha, en el informe Gradle del 25 de noviembre. |
| [Recorrido con API local](../frontend/tests/manual-agricultural-workflow.spec.ts) | Crear un ciclo y registrar una cosecha de bloque con 450 kg cosechados, 50 kg rechazados y grado A. Verificar los datos en el historial y el detalle. | Aprobado el 25 de noviembre a las 14:07 y el 26 de noviembre. La ejecución del 25 a las 15:51 se detuvo al verificar el surco. |
| [Prueba de recuperación ante error de API](../frontend/tests/live-api.spec.ts) | Simular una respuesta 503, comprobar que la vista muestra el error y deshabilita el registro, y recuperar la pantalla mediante **Reintentar**. | 2 de 2 aprobadas el 26 de noviembre, en escritorio y móvil. |

[Informe consolidado de resultados](test-results.md) · [Capturas por paso y video del recorrido](qa-evidence/README.md#cosecha)

![Captura de QA · Detalle de una cosecha abierta desde el historial · 25 nov 2026](<qa-evidence/2026-11-25/cosecha/02.jpg>)
![Captura de QA · Historial de cosecha en PostGIS de QA · 26 nov 2026](<qa-evidence/2026-11-26/conectado/finca-qa-cosecha.jpg>)

## Funcionalidades pendientes

| ID | Requerimiento pendiente | Criterio de aceptación propuesto |
| --- | --- | --- |
| COS-08 | Identificar racimos y registrar su evolución hasta el corte. | Asignar una identificación por racimo, relacionarla con planta o surco y conservar aparición, cinta, embolse, edad, calibre, fecha prevista y fecha real de corte. |
| COS-09 | Planificar y conciliar cortes. | Relacionar la tarea programada con una o más ejecuciones, responsables, fecha efectiva, cantidades pesadas y diferencias frente al estimado. |
| COS-10 | Clasificar y dar trazabilidad a la producción después del corte. | Registrar lotes de cosecha, cantidades por grado, mermas y motivos, y conservar la relación con el corte de origen hasta el empaque o despacho cuando se use ese flujo. |
| COS-11 | Cerrar un ciclo con su balance productivo. | Consolidar producción, merma, calidad, duración y desviaciones, guardar la decisión de renovación o cierre y preservar los registros originales. |
| COS-12 | Anexar evidencia al corte y a sus correcciones. | Permitir adjuntar comprobantes de pesaje o fotos al registro de producción. |

Queda por ampliar la verificación en navegador a registros nuevos en campo y surco, filtros por ciclo y unidad, sumas con unidades distintas y permisos de corrección.
