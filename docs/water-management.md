# Water Management

Last reviewed **2026-11-26**.

This document describes the implemented water-management workflow in Agro Core.
It covers irrigation sectors, soil-moisture monitoring, irrigation scheduling and
execution, water usage, water sources, hydraulic infrastructure, water quality,
water balances, maintenance, and sensor verification.

The module records and compares operational information. It does not calculate an
agronomic prescription, open valves automatically, or replace technical review.

## Requirements coverage

| ID | Requirement | Status | Current implementation | Remaining gap |
| --- | --- | --- | --- | --- |
| WM-01 | Define irrigation areas with their crop block, area, irrigation system, water source, reference flow, measurement unit, measurement depth, and optional sensor. | Implemented | Irrigation sectors are persisted and displayed with block, area, system, source, flow, moisture unit, depth, sensor, and technical configuration. | Richer hydraulic topology and map layers are still pending. |
| WM-02 | Record soil-moisture measurements with date, value, unit, depth, instrument, rainfall, drainage, and notes. | Implemented | Manual measurements are stored per sector and retain the sector unit and depth. Sensor readings can also be associated with a sector. | Reliable production telemetry and broader data-quality workflows remain pending. |
| WM-03 | Configure technically justified moisture thresholds and reading freshness. | Implemented | Each sector supports lower and upper limits, maximum reading age, technical basis, versioning, and revision history. | Threshold recommendations and farm/variety-specific agronomic profiles are not automated. |
| WM-04 | Schedule irrigation for a sector with a date, time, planned duration, planned volume, responsible person, justification, and instructions. | Implemented for one-time and recurring plans | Managers can create one-time plans or daily/weekly recurring rules, preview upcoming occurrences, generate idempotent plans/tasks, edit future rules, pause, resume, and cancel them. A manager can reschedule an individual plan for rain with a recorded reason. | Approval workflow, calendar integration, and schedule optimization remain pending. |
| WM-05 | Record actual irrigation and water consumption. | Implemented | Execution records capture actual start/end, interruptions, effective duration, volume measured by meter or estimated from flow, notes, and variance reasons. Reports compare planned and actual volume by sector and block, separate measured and estimated consumption, and relate it to rainfall, balance requirements, deficits, and soil-moisture readings. | Automated meter reconciliation and weather-service integration remain pending. |
| WM-06 | Detect moisture and irrigation exceptions that need review. | Implemented for operational alerts | The UI flags below-range, above-range, stale, or missing moisture readings, overdue plans, plan deviations, and blocked maintenance. An overdue plan awaiting execution still appears after a task is assigned. | Alert-to-irrigation automation, escalation, and external notification delivery remain pending. |
| WM-07 | Manage water sources, quality, and hydraulic assets. | Implemented for records and edits | Sources support type, capacity, coordinates, notes, active status, and versioned edits. Quality records support pH, conductivity, salinity, suspended solids, laboratory reference, notes, and versioned edits. Assets support pumps, valves, pipes, filters, meters, drains, canals, reservoirs, status, block/source links, coordinates, and versioned edits. | Permits and a complete map of hydraulic connections remain pending. |
| WM-08 | Track water balance, maintenance, and sensor calibration. | Implemented for records and edits | Balances store rainfall, ET0, crop coefficient, root depth, available water, required/applied volume, deficit, and versioned edits. Maintenance stores sector or asset, activity, date, status, pressure, flow, notes, completion date, and versioned edits. Sensor checks store calibration status, reference/observed values, technician, notes, and versioned edits. Failed calibration excludes affected sensor readings from irrigation moisture indicators. | Automated balance calculations and maintenance task integration remain pending. |

## Operational workflow

1. **Configure a sector.** A manager associates a sector with a block and records
   its irrigation system, water source, area, measurement unit, measurement depth,
   and optional sensor.
2. **Set technical limits.** The responsible technical user records the lower and
   upper moisture limits, the maximum age of a valid reading, and the technical
   basis. Limits are versioned when changed.
3. **Measure conditions.** A user records a manual reading with its instrument,
   rainfall, drainage, and notes, or the sector receives a compatible sensor reading.
4. **Review conditions.** The module classifies the latest reading as below range,
   in range, above range, stale, or without data when the required information is
   available. It does not infer an agronomic recommendation from that classification.
5. **Schedule irrigation.** A manager creates a one-time plan with the target
   sector, planned date/time, duration, volume, assignee, technical justification,
   and execution instructions, or creates a recurring rule with a daily/weekly
   interval and start/end dates.
6. **Generate repeated work.** Active recurring rules materialize each occurrence
   as a normal irrigation plan and farm task. The schedule/date uniqueness key and
   the daily generator prevent duplicate plans or tasks. The background job runs
   daily (default cron: 00:15 in `America/Bogota`) and fills the next 30
   days; managers can also preview or generate occurrences and pause, resume, edit,
   or cancel future generation. Set `AGRO_IRRIGATION_RECURRING_CRON` through the
   Spring property `agro.irrigation.recurring.cron` to change the job schedule.
7. **Generate and execute the task.** The plan can generate one farm task. The
   assigned worker or an authorized manager records execution using a meter or a
   flow estimate. Overlapping executions for the same sector are rejected.
8. **Verify and preserve history.** Actual volume and duration accumulate against
   the plan. Exceeding the planned amount requires a reason, and the execution is
   linked to an `IRRIGATION_EVENT` with optional photo evidence.
9. **Correct operational records.** Authorized managers can edit water sources,
   quality analyses, hydraulic assets, balances, maintenance, and sensor checks.
   Updates are farm-scoped and use optimistic version checks to reject stale edits.
10. **Analyze usage.** The Reports screen filters water usage by date range and
    sector/block, presents planned versus applied volume and measured versus
    estimated origin, compares rainfall and balance deficits, and exports the
    visible sector report as CSV.

### Reviewing an overdue irrigation plan

Select **Revisar** on an overdue irrigation alert to open that plan. Its detail
shows the sector, assigned task and scheduled time. From there an authorized
user can generate the task or record its execution. A manager can select
**Reprogramar por lluvia**, enter a reason, and move the plan to a different
future date and time in `America/Bogota`. Rescheduling requires a scheduled
plan with no recorded execution. If the plan has a task, it must be pending,
in progress, or blocked.

The existing task moves with the plan. For recurring irrigation, its original
occurrence still counts as generated. The plan's history records each change
with its previous and new dates and times, reason, author, and timestamp.

## Water-management records

### Soil moisture

The supported units are volumetric percentage (`VWC_PERCENT`), gravimetric
percentage (`GRAV_PERCENT`), and kilopascals (`KPA`). Units and measurement depths
must match the sector configuration. Percentage values are constrained to 0–100;
the module does not treat the three units as interchangeable.

Reading freshness is evaluated per sector using its configured maximum age. A stale
or missing reading produces an operational warning rather than an automatic watering
decision. Rainfall and drainage are retained as context for later technical review.

A failed calibration check (`FAILED`) excludes readings from that sensor in that
sector starting on the check's UTC date. A subsequent `VALID` check makes readings
eligible from its UTC date onward. When both results occur on the same day, the
one with the highest check ID applies for that day. A `DUE` check carries the prior
result forward. Readings before the first decisive check and all manual measurements
remain eligible under the calibration rule.

The sector uses its latest eligible reading. It shows `STALE` if that reading
exceeds the configured maximum age and `NO_DATA` if none qualifies. The history
retains the original value and marks excluded sensor readings. The water-use
report omits them from both the moisture average and the reading count.

### Irrigation execution and usage

Meter-based execution stores the meter unit and starting/ending readings. Flow-based
execution stores the flow in cubic metres per hour and derives volume from effective
duration. Effective duration subtracts recorded interruptions. Multiple partial
executions can be recorded against a plan while the plan tracks cumulative actual
volume and duration.

The module requires a variance reason when cumulative actual volume or duration
exceeds the planned values. It rejects future timestamps, invalid meter sequences,
non-positive effective duration, and overlapping executions for a sector.

### Water sources and infrastructure

Water sources can be wells, reservoirs, canals, rivers, rainwater, or another source.
Hydraulic assets can be pumps, valves, pipes, filters, meters, drains, canals,
reservoirs, or other assets. Sources and assets may include coordinates and notes;
assets can be associated with a block and a water source.

Water-quality records are linked to a source and may include laboratory references.
The database validates pH from 0 to 14 and prevents negative analytical values.

### Balances, maintenance, and calibration

Water balances are recorded by sector and date. The record can include rainfall,
reference evapotranspiration, crop coefficient, root depth, available water,
required volume, applied volume, and deficit. A sector may have only one balance for
each date.

When creating or editing a balance, an explicit `deficitMm` takes precedence,
including zero. If it is omitted and both volumes are provided, the service
computes `(requiredVolumeM3 - appliedVolumeM3) / (10 × sectorAreaHa)` in mm,
rounded to three decimal places (half up). For example, a shortfall of 100 m³
across 2 ha gives 5 mm. A negative result indicates a surplus. If either volume
is missing and the deficit was omitted, the deficit is unknown.

Earlier versions could store the difference in m³ as millimetres. The listing
marks with `deficitNeedsReview` any balance whose `deficitMm` equals
`requiredVolumeM3 - appliedVolumeM3`, and the screen asks to review it. The stored
value does not change, because it could also have been entered as a depth.

A second balance for the same sector and date, or a second asset with the same code
in the farm, returns `409`. A value above what its column can store returns `400`.

Maintenance can target either a sector or a hydraulic asset, but not both. Its
scheduled date can be in the future. Its completion date cannot, and it cannot
precede the scheduled date. Supported
activities include filter washing, pump and valve checks, leak repair, meter
calibration, drain cleaning, and other maintenance. Sensor checks retain the sensor,
sector, date, calibration status, reference value, observed value, technician, and
notes.

## User interface

The **Riego** screen opens on **Resumen**. It shows recorded consumption,
scheduled sectors, pending volume, scheduled area, maintenance pressure readings
for the selected date, and the next scheduled irrigation. The pressure card shows
an empty value when the date has no pressure reading. The map colors blocks by
the status of their visible sectors. Search and field/status filters update both
the map and the sector table. The layers button shows or hides the illustrative
network in demo mode. On a connected farm it shows assets that have recorded
coordinates. Select a colored block to open the details for its visible sectors.
**Programar riego** opens the scheduling form for authorized users.

![Mockup · Irrigation overview with sector map and alerts](<mockups/08_Riego.png>)

- **Sectores** shows configuration, moisture history, and operational alerts.
- **Programación** loads the plans 50 at a time; **Cargar más** brings older ones.
  It provides one-time and recurring schedules, task and occurrence
  generation, upcoming-occurrence preview, pause/resume/edit/cancel controls,
  and sector context.
- **Ejecuciones** summarizes recorded volume, effective time and irrigated
  sectors for the selected filter. It counts meter readings and flow estimates
  separately. These totals cover the whole history, while the table loads 50
  executions at a time. Open a record to review interruptions, variance, moisture readings
  before and after execution, and attached evidence. **Exportar CSV** exports
  every execution record of the selection, including those not loaded in the table.
![Captura de QA · Recording effective time and water used · 25 Nov 2026](<qa-evidence/2026-11-25/riego/04.jpg>)
![Captura de QA · Saved irrigation execution and evidence after reload · 25 Nov 2026](<qa-evidence/2026-11-25/riego/05.jpg>)

- **Sensores** shows the readings recorded with sensor origin.
- **Infraestructura** contains sources, quality, hydraulic assets, balances,
  maintenance, and sensor calibration checks.
- **Historial anterior** opens the legacy irrigation events.

**Mapas → Humedad del suelo** shows the latest sector readings, their conditions,
and the depth profile for the selected block. The summary average uses readings
that share a unit. A block with several sectors shows their count and the
traceability table retains the separate measurements.

The **Reportes** screen also includes a water-use report with period and sector/block
filters, KPI cards, a sector comparison table, and CSV export. It reads the same
farm-scoped irrigation records as the Riego screen and labels demo values as fictitious.

The demo mode uses local browser storage and clearly labels its initial data as
fictitious. Real mode reads and writes through the server API.

### Water AI

Open **Riego → Probar Water AI** in demo or connected mode to estimate the
following week's volumetric water content (VWC) in soil. The simulator loads
on demand and runs in the browser. It keeps inputs and results local and leaves
farm records, alerts and schedules unchanged.

**Replay the Varela trial**

1. In **Ensayo de Varela**, select node 1 under **Nodo de medición** and
   19 August 2024 under **Semana de referencia**. For the week starting
   26 August, LightGBM estimates 19.268% VWC. Repeating the previous week's
   value gives 19.171%.
2. Select **Revelar medición** to see the observed 19.313% and compare absolute
   errors. Changing the node or week hides the next measurement again.
3. Expand **Comparar los 130 pares del ensayo** for all 26 nodes over five
   held-out weeks. The mean absolute error was 0.0866 percentage points (pp)
   for LightGBM and 0.1025 pp for repeating the last value.

**Explore a scenario**

1. Select **Ajustar condiciones** to copy the trial inputs or open
   **Simulación libre** to start from scratch.
2. Under **Origen de la humedad**, choose **Entrada manual** to enter the
   reference week's mean VWC (0–100%) or select a sector in the current farm.
   A sector supplies only its latest eligible VWC reading. This is a point
   measurement used as a stand-in for the weekly mean. It must match the
   sector and depth, be within the sector's age limit and have no failed
   calibration. If a sector is unavailable, review its reading in **Sectores**
   or enter a scenario manually. Tension in kPa and gravimetric percentages
   cannot be substituted for VWC.
3. Enter the week's mean soil temperature (°C). Optional inputs are mean daily
   reference evapotranspiration (ET₀, mm/day), mean vapor pressure deficit
   (VPD, kPa), total rainfall (mm) and the change in VWC from the previous
   week (current minus previous, in pp). Leave unknown inputs blank. Zero
   represents a measured value.
4. Select **Calcular estimación**. Review the estimated VWC and change in pp.
   A range warning means the scenario includes values outside the training
   data. Check the units and inputs before interpreting the result.

The [model and evaluation guide](../ml/water/README.md) describes a single
season of Williams bananas grown under cover in Varela, Magdalena. The small
error reduction needs validation in open fields. Do not use the simulation to
choose irrigation dates or volumes.

## API

The irrigation controller is rooted at `/api/v1/irrigation`.

| Operation | Endpoint |
| --- | --- |
| List irrigation data | `GET /api/v1/irrigation?farmId={farmId}` |
| List only some collections | `GET /api/v1/irrigation?farmId={farmId}&include=SECTORS,WATER_BALANCES` |
| List only what the summary of a date needs | `GET /api/v1/irrigation?farmId={farmId}&summaryDate={yyyy-mm-dd}` |
| List plans by pages | `GET /api/v1/irrigation/plans?farmId={farmId}&sectorId={id}&limit={1-200}&cursor={cursor}` |
| Read one plan | `GET /api/v1/irrigation/plans/{id}` |
| List executions by pages | `GET /api/v1/irrigation/executions?farmId={farmId}&sectorId={id}&limit={1-200}&cursor={cursor}` |
| Create sector | `POST /api/v1/irrigation/sectors` |
| Update sector thresholds | `POST /api/v1/irrigation/sectors/{id}/thresholds` |
| Record moisture measurement | `POST /api/v1/irrigation/measurements` |
| Create irrigation plan | `POST /api/v1/irrigation/plans` |
| Generate task | `POST /api/v1/irrigation/plans/{id}/task` |
| Reschedule a plan for rain | `POST /api/v1/irrigation/plans/{id}/reschedule` |
| Read plan rescheduling history | `GET /api/v1/irrigation/plans/{id}/reschedules` |
| Cancel plan | `POST /api/v1/irrigation/plans/{id}/cancel` |
| Record execution | `POST /api/v1/irrigation/plans/{id}/executions` |
| Create recurring schedule | `POST /api/v1/irrigation/recurring-schedules` |
| Update recurring schedule | `PATCH /api/v1/irrigation/recurring-schedules/{id}` |
| Generate upcoming recurring plans/tasks | `POST /api/v1/irrigation/recurring-schedules/{id}/generate` |
| Pause recurring schedule | `POST /api/v1/irrigation/recurring-schedules/{id}/pause` |
| Resume recurring schedule | `POST /api/v1/irrigation/recurring-schedules/{id}/resume` |
| Cancel recurring schedule | `POST /api/v1/irrigation/recurring-schedules/{id}/cancel` |
| Preview recurring schedule | `GET /api/v1/irrigation/recurring-schedules/{id}/preview` |
| Read recurring schedule history | `GET /api/v1/irrigation/recurring-schedules/{id}/history` |
| Create water source | `POST /api/v1/irrigation/water-sources` |
| Update water source | `PATCH /api/v1/irrigation/water-sources/{id}` |
| Record water quality | `POST /api/v1/irrigation/water-sources/{id}/quality` |
| Update water quality | `PATCH /api/v1/irrigation/water-quality/{id}` |
| Create hydraulic asset | `POST /api/v1/irrigation/infrastructure` |
| Update hydraulic asset | `PATCH /api/v1/irrigation/infrastructure/{id}` |
| Record water balance | `POST /api/v1/irrigation/water-balances` |
| Update water balance | `PATCH /api/v1/irrigation/water-balances/{id}` |
| Record maintenance | `POST /api/v1/irrigation/maintenance` |
| Update maintenance | `PATCH /api/v1/irrigation/maintenance/{id}` |
| Record sensor check | `POST /api/v1/irrigation/sensor-checks` |
| Update sensor check | `PATCH /api/v1/irrigation/sensor-checks/{id}` |

The analytics controller is rooted at `/api/v1/analytics`.

| Operation | Endpoint |
| --- | --- |
| Water-use report | `GET /api/v1/analytics/water-usage?farmId={farmId}&from={yyyy-mm-dd}&until={yyyy-mm-dd}` |

The full irrigation listing carries the whole history of the farm. A client that needs
only part of it can pass `include` with one or more of `SECTORS`, `MEASUREMENTS`,
`PLANS`, `EXECUTIONS`, `RECURRING_SCHEDULES`, `WATER_SOURCES`, `WATER_QUALITY`,
`INFRASTRUCTURE`, `WATER_BALANCES`, `MAINTENANCE`, and `SENSOR_CHECKS`. The response
then omits the other fields. Without `include`, it contains every collection.

With `summaryDate`, `plans` and `executions` carry only the records that the **Resumen**
tab uses, and the other collections do not change:

- `plans` has the scheduled plans of that date and of today, the earlier ones without a
  first execution whose task is open or missing, the ones that exceeded their planned
  volume or duration on any date, and those of the next day with pending water in each
  sector. They omit `sectorSnapshot`.
- `executions` has the ones that ended on that date in Colombia and the last one of each
  sector. They add `sectorId`.

The paged lists return `items` and `nextCursor`. Send `nextCursor` back as `cursor` to
continue; it is null on the last page. Plans go from the newest record to the oldest and
omit `sectorSnapshot`, which the single plan includes. Executions go from the last to
finish to the first and add `sectorId`. The first page also has the `total` of plans, or
the `totals` of executions (`count`, `volumeM3`, `durationMinutes`, `sectorCount` and
`meteredCount`), for the whole selection. `sectorId` is optional. `limit` is 50 by default.

The water-use report counts a plan on its current date. Rescheduling a plan moves its
planned volume to the new date.

Farm membership and manager permissions are enforced by the backend. Sensor device
registration and raw telemetry ingestion are provided by the sensor endpoints and
are consumed by irrigation sectors when associated.

## Persistence and implementation evidence

The water workflows use JPA entities and Spring Data repositories with HQL queries.
Irrigation uses PostgreSQL row locks for concurrent changes and retains version
checks on management records. Transactions keep recurring schedules, generated
plans and tasks, execution totals, and linked field events consistent. The
water-use report reads the same stored plans and executions through HQL
aggregate queries. [JPA persistence](../README.md#jpa-persistence)

- `src/main/java/com/yourco/agro/irrigation/IrrigationController.java`
- `src/main/java/com/yourco/agro/irrigation/IrrigationService.java`
- `src/main/java/com/yourco/agro/irrigation/IrrigationHistoryService.java`
- `src/main/java/com/yourco/agro/irrigation/IrrigationDtos.java`
- `src/main/resources/db/migration/V11__irrigation_workflow.sql`
- `src/main/resources/db/migration/V13__irrigation_water_and_maintenance.sql`
- `src/main/resources/db/migration/V23__irrigation_management_updates.sql`
- `src/main/resources/db/migration/V17__irrigation_recurring_schedules.sql`
- `src/main/resources/db/migration/V55__irrigation_plan_planned_amounts.sql`
- `src/main/java/com/yourco/agro/irrigation/IrrigationRecurrenceJob.java`
- `src/main/java/com/yourco/agro/analytics/AnalyticsController.java`
- `src/main/java/com/yourco/agro/analytics/AnalyticsService.java`
- `frontend/src/pages/Irrigation.tsx`
- `frontend/src/components/IrrigationOverview.tsx`
- `frontend/src/pages/Operations.tsx`
- `frontend/src/lib/analytics.ts`
- `frontend/src/useIrrigationHistory.ts`
- `frontend/tests/irrigation.spec.ts`
- `frontend/tests/irrigation-history.spec.ts`

## Remaining gaps

- Full approval, calendar, escalation, and notification workflows.
- Automated meter/telemetry reconciliation and weather-service integration.
- Complete hydraulic map showing sources, pipes, valves, drains, and relationships.
- Permission policies for water-source, infrastructure, and technical-threshold administration.
- Water permits, automated water-balance calculations, and maintenance work orders.
- Offline capture and synchronization for field operations.

## Verification

The focused backend tests cover H2 API fixtures and the PostgreSQL execution
and reporting paths. Run the PostgreSQL test with a configured PostGIS database.

```text
./gradlew test --tests com.yourco.agro.IrrigationApiTest
./gradlew test --tests com.yourco.agro.IrrigationPostgresTest
```

The frontend irrigation workflow can be verified from `frontend` with:

```text
npm run build
npm run test:e2e -- tests/irrigation.spec.ts tests/water-simulation.spec.ts
```

The [Water AI browser tests](../frontend/tests/water-simulation.spec.ts)
cover the trial example, local scenarios, retry after a failed download and
sector eligibility with a simulated connected API.

### Tested functionality and results

| Automated test | Verified functionality | November 25, 2026 result |
| --- | --- | --- |
| [Riego module walkthrough](../frontend/qa/modules/riego.spec.ts) | Filter the map and sector table, create a sector and record 27% volumetric moisture, schedule 60 minutes and 12 m³, generate a task, record 6 m³ in 30 effective minutes and recover the metered reading and photo after reload. | 1 passed in the revalidation with demonstration data. [Module report](test-results.md#recorridos-por-módulo-del-25-de-noviembre) |
| [Browser suite](../frontend/tests/irrigation.spec.ts) | Create a sector, save a manual reading, schedule and generate work, convert a partial meter reading from L to m³, retrieve its photo after reload and check moisture status and units on the map. Estimate flow volume net of interruptions and require a reason for overruns. Edit sources, quality, assets, balances, maintenance and calibration from their tables. Generate recurring occurrences, pause and resume the rule. Filter and export the water-use report. With a simulated connected API, send a worker's CSRF-protected reading with the sector unit and depth and hide manager actions. | 12 passed, 6 desktop and 6 mobile. [Chrome report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/browser/index.html) |
| [Irrigation API tests on H2](../src/test/java/com/yourco/agro/IrrigationApiTest.java) | Enforce farm and role permissions, compatible readings and thresholds, version conflicts and revision history. Identify stale sensor data and a more recent manual reading. Generate tasks without duplicates, normalize liters, reject unauthorized or overlapping execution, preserve totals and link events. Deduct interruptions, require variance reasons, reject execution while in review, and prevent canceled plans and invalid counters from creating events. Create and edit six infrastructure record types with version checks. Generate, preview, pause, resume and cancel recurring schedules and retain their history. | 7 passed. [Gradle report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.IrrigationApiTest.html) |
| [PostGIS integration](../src/test/java/com/yourco/agro/IrrigationPostgresTest.java) | Persist metered execution and associated event, expose moisture on the map and volume on the dashboard, and compare planned and actual water use with measured and estimated origins, rainfall and deficits. | 2 passed. [Gradle report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.IrrigationPostgresTest.html) |
| [Connected QA farm walkthrough](../frontend/tests/manual-agricultural-workflow.spec.ts) | Steps 5–9 create the sector, record manual moisture, schedule irrigation, generate the task and record 5 m³ by meter. | Passed at 14:07 on November 25 and in the November 26 connected revalidation. The November 25 15:51 run stopped at the row check. [November 26 connected walkthrough](../frontend/playwright-report/agro-qa-20261126-081104-76cbb5d3/walkthrough/index.html) · [Revalidation result](test-results.md#recorrido-conectado) |

### Screenshots and recording

- [Irrigation revalidation screenshot](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/modulos/data/eebf81d581672200804e7bdcd502338e409336fe.png)
- [Demonstration walkthrough with step-by-step screenshots](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/riego.html) · [WebM recording](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/riego.webm)
- [Irrigation evidence index](qa-evidence/README.md#riego)
