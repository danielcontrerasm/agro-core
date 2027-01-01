# Crop Management Requirements Audit

Last reviewed **2026-11-30**.

This document covers fields and blocks, rows and plant positions, crop and
variety catalogs, planting cycles and execution, establishment, phenology,
regional calendars, agronomist access, and the Agronomic Center.

## Overall coverage

The planting workflow supports the main operations from cycle creation to
establishment checks and phenology. Browser coverage includes receiving material,
approving a plan, recording partial executions and checking a sample after establishment.
Automation, agronomic reference attributes, permissions and unified audit history remain open.

## Status legend

- **Implemented** — usable end-to-end functionality exists in the API, persistence,
  UI, and/or workflow where applicable.
- **In progress** — the core capability exists, but important behavior or controls
  remain incomplete.
- **Missing** — there is no usable end-to-end implementation yet.
- **Planned** — missing work identified for a future delivery.

## Summary

| Capability | Status | Current coverage | Remaining gap |
| --- | --- | --- | --- |
| Crop master catalog | Implemented | Farm-scoped crop records, codes, names, active state, change history, and catalog UI to create, edit and deactivate. | Richer agronomic reference attributes. |
| Crop varieties | In progress | Varieties are associated with parent crops and selectable in planting workflows. They can be edited and deactivated, with their changes kept. | Seed/source, maturity, resistance, supplier data, and approval. |
| Planting cycles | In progress | The cycle summary compares approved and recorded area and plant counts, includes the first and last execution dates, and shows the latest establishment sample. | Subarea overlap checks, automatic stage transitions, and replant links. |
| Site/lote evaluation | Implemented | Assessment creation, review, approval, and rejection are available in the cycle workflow. | More rule-based risk validation and richer assessment history. |
| Planting material | Implemented | Approval reserves the target population from the accepted lot. Field executions consume material and closing the cycle releases outstanding reservations. | Complete lot-document lifecycle and stronger catalog validation. |
| Planting plan and execution | Implemented | Area, density, responsible person, approval, task creation, and execution are available. | Calendar- and stage-driven scheduling and broader task automation. |
| Establishment and phenology | In progress | Row-level mortality checks link to an assigned resowing task, material lot, field execution and establishment verification. | Configurable mortality thresholds, stage progression and cycle-level alerts. |
| Regional calendars | In progress | Annual/perennial rules, suggestions, preparation lead time, and cycle-window validation exist. | Reusable templates, weather context, and automatic work generation. |
| Agronomist access | In progress | AGRONOMIST role, agronomic access checks, configuration access, and approvals exist. | Capability-based, delegated, time-bound, regional, or module-specific permissions. |
| Crop scheduling automation | Missing | Approved planting plans can create tasks manually. | Automatic preparation, planting, replanting, and stage-driven task generation. |
| Crop audit trail | Missing | Farm, block, cycle, user, approval, and media references exist. | Unified immutable history of crop record changes and decisions. |

## Detailed requirements matrix

| ID | Requirement | Status | Implemented evidence | Gap or next work |
| --- | --- | --- | --- | --- |
| CM-01 | Store farm-scoped crop master records with code, name, and active state. | Implemented | `V14__crop_variety_catalog.sql`, `CropCatalogController`, `CropCatalogService`, and catalog UI. | Add richer agronomic attributes and shared reference-data support. |
| CM-02 | Store varieties and associate each variety with its parent crop. | In progress | Crop/variety persistence, API/UI association, editing, deactivation and change history exist. | Add maturity, resistance, source, supplier, and approval lifecycle. |
| CM-03 | Associate blocks, planting cycles, and material lots with crop and variety records. | Implemented | Catalog identifiers are wired into block, cycle, and material-lot workflows. | Gradually make catalog references mandatory for legacy-compatible records. |
| CM-04 | Record a crop cycle by block with crop, variety, dates, area, expected harvest, and growth stage. | In progress | The cycle view shows the planting window and expected harvest, approved area and population, actuals from each execution, outstanding balances and the most recent establishment sample. | Validate coverage geometry and add automatic stage changes and replant links. |
| CM-05 | Evaluate a lot/site before planting, including risks and technical approval. | Implemented | Site-assessment creation, review, approval, and rejection are available from cycle details. | Add rule-based risk validation and more complete assessment history. |
| CM-06 | Register planting-material lots and accept or reject them before use. | Implemented | Lot acceptance, reservations by approved plan, field consumption and balances are available in the planting workflow. | Complete document and certificate lifecycle. |
| CM-07 | Create, approve, and execute a planting plan with area, density, responsible person, and target window. | Implemented | Planting-plan persistence, approval/cancellation, task creation, execution records, and UI controls exist. | Add reusable plan templates and automatic scheduling from calendar rules. |
| CM-08 | Record establishment checks, survival, mortality, replacement, and resowing follow-up. | In progress | Row-level checks record the sample and losses. An authorized user can schedule a resowing, and its task, consumption and subsequent survival count remain linked to that check. | Add configurable thresholds, unclassified counts and alerts. |
| CM-09 | Record dated phenological stage observations for each cycle. | Implemented | Stage endpoint, stage history, and Planting page controls are available. | Add automatic progression rules and stage-based task triggers. |
| CM-10 | Maintain regional annual and perennial planting calendars by region, crop, and optional variety. | In progress | `V15__agronomist_role_and_planting_calendars.sql`, calendar API, suggestions, and Settings UI exist. | Add reusable regional templates, weather-aware recommendations, and automatic preparation/replanting tasks. |
| CM-11 | Give agronomists agronomic configuration and approval access without team administration. | In progress | `AGRONOMIST` role, `FarmAccess.requireAgronomic`, module checks, and role-aware Settings UI exist. | Add capability-level permissions, delegation, expiry, and region/module scope. |
| CM-12 | Generate crop-management tasks automatically from calendars, stages, approved plans, and resowing needs. | In progress | A manager can manually generate one task from an approved planting plan and one preparation task from a calendar rule; repeating either request returns the existing task. No calendar-, stage-, or resowing-triggered scheduler exists. | Build automatic, idempotent, dependency-aware generation with overdue/escalation handling. |
| CM-13 | Maintain a unified audit history for crop records, approvals, and workflow decisions. | In progress | **Historial** gathers the changes, approvals and decisions kept by the cycle's records in one timeline with author and date. | Add immutable change history for overwritten values and task status changes. |
| CM-14 | Organize the farm into fields and nested crop blocks, with area, polygons, crop and variety. | Implemented | **Campos de la Finca** displays the map, hierarchy, area summaries, activity context and list. Managers can create fields and blocks. New blocks must fit inside their field, without overlapping another block or repeating its code. Administrators and supervisors can correct an outline, and each change keeps its reason, author and previous coordinates. The screen can export the visible fields to CSV. | Add updates of names, codes and areas, and area reconciliation against geometry. |
| CM-15 | Register rows by block and consult their length, spacing, estimated plants, line geometry and activity history. | Implemented | **Surcos y plantas** provides a map, searchable inventory, record creation and deletion, line correction with its changes, and activity history by row or estimated plant position. | Add updates of row measurements and an individual plant registry with actual counts and replacement history. |
| CM-16 | Bring together actionable farm indicators and guide users to the module that owns the source records. | Implemented | **Centro agronómico** shows active findings, below-range moisture, soil data, and a selectable map. Its searchable built-in guides link to observations, irrigation, fertilization and harvest. | Add guide versioning, crop- and region-specific content management, and documented priority follow-up across modules. |

## Implemented user-facing workflow

**Siembra y ciclos** lists cycles by lot and opens the selected cycle's detail.
The overview shows planned dates, its block, approved and recorded area and
population, and balances due. Progress counts five documented
milestones. These are site approval, accepted planting material, plan approval,
completion of planned area and population, and explicit cycle closure. Phenological stage comes from
the cycle's stage observations. The page supports the following actions.

1. Create and view a crop cycle.
2. Evaluate and approve/reject the site or lot.
3. Register and accept/reject planting material.
4. Create and approve the planting plan.
5. Generate work and record field execution.
6. Inspect establishment by row, assign a resowing for the recorded losses, and verify the replacement plants.
7. Update and review phenological stages.

### Material and cycle balances

Every received lot needs an identified variety. With a catalog crop and no
variety ID, the lot keeps the supplied variety text. The label "Variedad por
definir" alone is not a variety. A cycle without a specified variety accepts
any identified variety of its crop. Compare catalog IDs when both sides have
them and otherwise compare trimmed names ignoring case. A lot may be shared
within its farm or tied to one cycle. Incompatible receipts and draft plans
return 400. Approval and new consumption recheck compatibility under lock
and return 409 on conflict, preserving past execution receipts.

Approving a plan reserves its target plant count from the selected lot. Simultaneous
approvals share the lot's available balance. Each partial execution consumes the
plants planted and the plants discarded in the field. Only planted plants count
toward the cycle's population target. Explicitly closing the cycle releases its
outstanding reservations.

The farm's planting response exposes `quantityConsumed` and `quantityReserved`
on each plan and lot. For a lot, `quantityRemaining` is accepted material minus
field consumption. `quantityAvailable` is the nonnegative quantity still free
for other plans after reservations. An accepted lot of 1,000 fully reserved
plants, with executions of 400 and 350 and no discards, has 250 plants on hand,
250 reserved and zero available for a different plan.

For existing records, migration V45 reconstructs consumption from recorded executions.
It distributes remaining whole plants among approved plans in open cycles, in approval
order. Historical consumption above the accepted quantity remains visible as a physical
deficit, with zero material available for new reservations.

Clients can send a UUID in the optional `requestId` field of
`POST /api/v1/planting/plans/{id}/executions`. Use the same UUID and payload
when retrying a workday after an interrupted response. The API returns the
original execution and event identifiers with HTTP 201. Reusing that UUID on
the same plan with different execution details returns HTTP 409. Sending a
request without a UUID records a new execution if the plan and lot allow it.

Each cycle's `summary` includes approved, executed and remaining area (ha) and
population, first and last execution dates, and the count of living plants in
the latest sample together with its sample size and inspection date. Before
the first inspection these sample fields are `null`. Recording a partial
execution or an establishment inspection leaves the cycle open.

### Cycle closure and work in progress

Only ADMIN, SUPERVISOR and AGRONOMIST may submit CLOSED. The effective closure
can leave a balance outstanding. It releases reservations, cancels scheduled
resowings and blocks unfinished planting tasks in one transaction. Blocked tasks
without notes receive the closure as their reason. A task
already in review with a recorded execution can still be completed. Tasks
linked to an initial planting plan expose plantingClosed and plantingHasExecution.
They require a recorded execution before review or completion. Unlinked tasks
keep their existing workflow.

Repeating the effective closure for the same cycle with the same author,
date and notes returns 201 without another history entry. A conflicting
change on or after that date returns 409. Older observations are retained
as history only. After closure no new site assessments, linked receipts,
linked material decisions, checks, tasks or field work are allowed.
Requesting an existing task or replaying a confirmed field execution still
works, as does verifying a resowing that was already executed.

### Dates of the cycle

Workdays must fall inside the window of their approved plan. An establishment
check cannot precede the first recorded workday, and the expected harvest cannot
precede the start of the planned planting window. Both cases return 400. Records
saved before these rules keep their dates.

Creating a cycle adds its planned start to the stage history as PLANNED. While
that date is in the future it does not count as a later observation, so a cycle
planned for next month can advance or close today. A plan may use a window
outside the one planned for its cycle, because a cycle's window cannot be edited
after creation. The plan form shows a warning in that case.

### Preparation task from the calendar

In **Plan de siembra**, a manager or agronomist creates the land preparation task
of an open cycle that has not been planted. Its date is the planned start of
planting minus the preparation days of a regional calendar rule. Eligible rules are
active, define at least one preparation day, match the farm's region and the
cycle's catalog crop and variety, and cover its planned window or are perennial.
The user chooses the rule and the responsible person. A date already past creates
an overdue task.

A cycle has one preparation task. Repeating the same rule and person returns it,
and different values return 409. The task keeps the rule name, the days and the
planting date used, so later calendar changes do not alter it. Closing the cycle
blocks the task unless it is completed or in review. Work in review can still be
approved.

The planting task still comes from an approved plan, and each resowing task from a
mortality check. The calendar defines no resowing interval or default responsible
person, so nothing is scheduled without a user.

### Cycle history

**Historial** gathers in one list what the cycle's records already state: creation,
site assessment and decision, material reception and decision, plans and their
decisions, generated tasks, workdays, checks, stages and resowings. Every farm
member can read it. `GET /api/v1/planting/cycles/{id}/timeline` returns it newest
first, by the moment each record was saved. `occurredOn` is the field date and
`recordedAt` the moment of saving. Farm lots used by a plan or resowing of the
cycle are included even when they were received without naming it.

The list adds no records, so it shows only what the sources keep. Executing or
verifying a resowing keeps its field date but not when it was saved, and is
placed at the end of that day. Canceling a resowing at closure keeps neither date nor
author. Later status changes of a task and overwritten values are not kept.
The demo shows the entries that have a field date.

### Resowing after a mortality check

In **Seguimiento**, record the sample and select its row. A cycle assigned to one row uses that row by default.
Checks with a known row and outstanding losses can generate one resowing task. Choose the responsible farm
member, date, accepted material lot and plant count. The count is limited to the dead plants in that sample
minus replacements already recorded. A check with no identifiable row remains available in history.

The task links **Mi trabajo de hoy** to the original check. Scheduling reserves the planned quantity.
The assigned worker or an agronomic manager records the date and number actually replanted, which consumes
that material and releases any unused reservation. An agronomic manager then records the verification date
and how many took root, from zero to the quantity replanted. Verification completes the task. The original
mortality sample and initial planting totals stay available for comparison. The farm workflow response
includes a `resowings` collection with dates, counts, and identifiers for the check, row, assignee, task and lot.
Closing a cycle cancels scheduled resowings and releases their reservations. Repeating a successful scheduling,
execution or verification with the same data returns the existing resowing. A different submission for the same
completed step returns HTTP 409.

Crop and variety catalogs and regional calendars are managed from **Configuración**.
In **Catálogo agrícola**, an administrator, supervisor or agronomist can change the
name of a crop or variety and deactivate it. The code never changes. Each change
keeps the previous and new values, its author and its date. Blocks, cycles and
material lots already saved keep the name they had. The harvest forecast and the
nutrient profiles recognize the previous and new names as the same crop, so create
another entry for a different crop instead of renaming one. An inactive crop or variety is
not offered in new blocks, cycles or calendar rules, and the API rejects it with 400.
An open cycle can still receive material of its own crop. An edit made over an
outdated copy returns 409.

**Ver calendario** opens the regional calendar directly from the cycle workspace.
The main crop-management API groups are `/api/v1/catalog/crops`,
`/api/v1/planting`, and `/api/v1/planting-calendars`.

![Mockup · Detalle del ciclo, fechas y avance](<mockups/07_Siembra_y_ciclos.png>)
![Captura de QA · Ciclo y material vegetal tras recargar · 25 nov 2026](<qa-evidence/2026-11-25/siembra/04.jpg>)

**Campos de la Finca** (`#/fields`) shows the field tree, field detail, list
and map. Field and block polygons come from coordinates recorded on create.

New blocks are checked against the field and its blocks:

- The outline needs one ring that does not cross itself. Otherwise the API returns 400.
- A block that leaves its field returns 400. A block that overlaps another block of
  the field returns 409 and names it. Blocks can share a border, with a tolerance
  of about 17 centimeters that covers coordinates rounded to six decimals.
- A code already used by another block of the field returns 409. Row codes follow
  the same rule inside their block. Upper and lower case and outer spaces do not
  make a code different.

Records saved before these rules keep their shape and code. Fields can overlap or
share a name, and a new row is not checked against the outline of its block.

In the connected farm, an administrator or supervisor can correct the outline of a
field or block from **Vista lista**, and the line of a row from **Surcos y plantas**.
The form edits the coordinates and asks for a reason:

- Only the geometry changes. The stored area, row length, plant count and past
  records stay as they were, even when they no longer match the new outline.
- The same outline rules apply. A block cannot leave its field or overlap another
  block, and a row cannot leave its block. A field cannot leave out its blocks, nor a
  block its rows.
- The coverage of a fertilization plan uses the outline that the block had at its
  last application, and the plan says so when the outline changed later. A plan or
  occurrence without applications uses the current outline. A block cannot leave out
  a zone already recorded by an application.
- Recorded inspection focuses keep their point, even if it ends outside the new
  outline or line. The next visit must mark them over the new location.
- A place that was already outside or overlapping can be corrected in steps. A change
  is rejected only if it increases the part that is outside or overlapping.
- An edit made over an outdated copy returns 409. Sending the saved outline again
  adds no change.

The changes remain stored if the place is later deleted, and the members of the farm
can still read them through the API with the id of the place. Demo places have no
coordinates, so the demo does not offer this action.

| Method | Endpoint | Purpose |
| --- | --- | --- |
| PUT | `/api/v1/fields/{id}/geometry`, `/api/v1/blocks/{id}/geometry` | Replace the outline. Sends `polygon`, `reason` and the `geometryRevision` read as `revision`. |
| PUT | `/api/v1/rows/{id}/geometry` | Replace the line, with `line` instead of `polygon`. |
| GET | `/api/v1/{fields,blocks,rows}/{id}/geometry-changes` | List the changes with previous and new geometry, newest first. |

A field, block or row with history cannot be deleted and returns 409. For a row,
history is an activity, harvest, inspection, crop cycle or establishment check.
For a block it also includes sensor readings, sensor alerts and irrigation equipment.

![Mockup · Mapa y árbol de campos y bloques](<mockups/06_Campos_y_bloques.png>)
![Captura de QA · Mapa y estructura de campos · 25 nov 2026](<qa-evidence/2026-11-25/campos/01.jpg>)

**Surcos y plantas** (`#/plants`) filters rows by block and shows field, crop
variety, estimated counts, line geometry, and activity history. The plant
position filter uses the activity's recorded position or position range within
the row. These views use the farm-scoped `fields`, `blocks` and `rows` API
resources. Their controllers expose create, list, detail, geometry, and delete operations.
[Field and row screens](../frontend/src/pages/Records.tsx) · [Field controller](../src/main/java/com/yourco/agro/farm/controller/FieldController.java) · [Block controller](../src/main/java/com/yourco/agro/farm/controller/BlockController.java) · [Row controller](../src/main/java/com/yourco/agro/farm/controller/RowController.java)

![Mockup · Inventario y ubicación de plantas](<mockups/11_Gestion_de_plantas.png>)
![Mockup · Propuesta de ficha individual por planta](<mockups/12_Ficha_individual.png>)
![Captura de QA · Inventario de surcos filtrado por bloque · 25 nov 2026](<qa-evidence/2026-11-25/plantas/01.jpg>)

**Centro agronómico** (`#/insights`) summarizes farm conditions from map analytics.
Select a block or a layer for health, moisture or nutrients, refresh the
analysis, or use the priority panel to open the source module. The search box
filters the four built-in guides by title, description or link label.
[Agronomic Center implementation](../frontend/src/pages/Operations.tsx)

![Captura de QA · Guías del centro agronómico en Chrome · 25 nov 2026](<qa-evidence/2026-11-25/centro-agronomico/01.jpg>)

## Complete endpoint inventory

The following table lists every endpoint owned by the crop catalog, planting, and
regional-calendar controllers. All routes require an authenticated session and
farm access; write routes also require CSRF protection.

### Crop catalog

| Method | Endpoint | Purpose |
| --- | --- | --- |
| GET | `/api/v1/catalog/crops?farmId={farmId}` | List the farm's crops and varieties. |
| POST | `/api/v1/catalog/crops` | Create a farm crop. |
| POST | `/api/v1/catalog/crops/{cropId}/varieties` | Create a variety under a crop. |
| PUT | `/api/v1/catalog/crops/{cropId}` | Change the name or state of a crop. Requires the `revision` read from the list. |
| PUT | `/api/v1/catalog/crops/{cropId}/varieties/{varietyId}` | Change the name or state of a variety, with the same rule. |
| GET | `/api/v1/catalog/crops/{cropId}/changes` | List the changes of a crop and its varieties, newest first. |

### Planting workflow

| Method | Endpoint | Purpose |
| --- | --- | --- |
| GET | `/api/v1/planting?farmId={farmId}` | List cycles and their planting workflow data for a farm. |
| POST | `/api/v1/planting/cycles` | Create a planting cycle. |
| GET | `/api/v1/planting/cycles/{id}/timeline` | Read the cycle's changes, decisions and field work, newest first. |
| GET | `/api/v1/planting/cycles/{id}/preparation-task` | Read the cycle's preparation task and the calendar rules that can date it. |
| POST | `/api/v1/planting/cycles/{id}/preparation-task` | Create the preparation task from a calendar rule. |
| POST | `/api/v1/planting/cycles/{id}/site-assessment` | Record a site/lote assessment. |
| POST | `/api/v1/planting/cycles/{id}/site-assessment/approve` | Approve a site assessment. |
| POST | `/api/v1/planting/cycles/{id}/site-assessment/reject` | Reject a site assessment. |
| POST | `/api/v1/planting/material-lots` | Register planting material. |
| POST | `/api/v1/planting/material-lots/{id}/decision` | Accept or reject planting material. |
| POST | `/api/v1/planting/plans` | Create a planting plan. |
| POST | `/api/v1/planting/plans/{id}/approve` | Approve a planting plan. |
| POST | `/api/v1/planting/plans/{id}/cancel` | Cancel a planting plan. |
| POST | `/api/v1/planting/plans/{id}/task` | Generate a field task from an approved plan. |
| POST | `/api/v1/planting/plans/{id}/executions` | Record field execution of a planting plan. |
| POST | `/api/v1/planting/cycles/{id}/establishment-checks` | Record establishment, survival, mortality, or replacement follow-up. |
| GET | `/api/v1/tasks/assignees?farmId={farmId}` | List assignable members by ID and display name for users with agronomic permissions. |
| POST | `/api/v1/planting/establishment-checks/{checkId}/resowings` | Schedule the resowing, reserve material and create the task. |
| GET | `/api/v1/planting/resowings/{id}` | Read the resowing within the authorized farm. |
| POST | `/api/v1/planting/resowings/{id}/execution` | Record the actual count, consume material and submit the task for review. |
| POST | `/api/v1/planting/resowings/{id}/verification` | Record the number that took root and complete the task. |
| POST | `/api/v1/planting/cycles/{id}/stages` | Record a phenological stage observation. |

### Regional planting calendars

| Method | Endpoint | Purpose |
| --- | --- | --- |
| GET | `/api/v1/planting-calendars?farmId={farmId}` | List calendar rules for a farm. |
| GET | `/api/v1/planting-calendars/suggestions?farmId={farmId}&cropId={cropId}[&varietyId={varietyId}&year={year}]` | Resolve applicable planting-window suggestions. |
| POST | `/api/v1/planting-calendars` | Create a calendar rule. |
| PUT | `/api/v1/planting-calendars/{id}` | Update a calendar rule. |
| DELETE | `/api/v1/planting-calendars/{id}` | Deactivate a calendar rule. |

The planting controller currently returns workflow data from the farm-level list
route. There are no separate GET-by-id, update, or delete routes yet for cycles,
material lots, planting plans, executions, establishment checks, or stage
observations.

## Persistence and verification

The crop catalog, planting, and regional-calendar services use native
JPA queries for their Flyway-managed tables. Approval and execution writes run in
JPA transactions with version checks. [JPA persistence](../README.md#jpa-persistence)

### Tested functionality and results

The planting regression cases include a MockMvc/PostgreSQL test with independent
transactions for competing approvals, partial execution replay, material balances,
establishment sampling, and reservation release at closure. The connected
Playwright scenario discards the successful HTTP response for the second
partial execution, reloads the page, resubmits the same workday, records the
sample and reads back the cycle. On November 30, 2026 all three planting API
tests passed with disposable PostGIS, and the browser scenario passed in
desktop and mobile Chrome profiles. The table below records earlier runs.
[Planting API tests](../src/test/java/com/yourco/agro/PlantingPostgresTest.java) · [Connected planting scenario](../frontend/tests/planting-balance.spec.ts)

The connected resowing scenario passed on desktop and mobile Chrome with separate worker and administrator
sessions. A check recorded 12 dead plants on row SURCO-08. The administrator scheduled 10 replacements,
the worker replanted 8, and the administrator verified that 6 took root. Reloading showed a completed task
and 22 available plants in the original lot of 30. [Connected resowing scenario](../frontend/tests/planting-resowing.spec.ts)

| Automated test | Verified functionality | November 25, 2026 result |
| --- | --- | --- |
| [Fields and blocks walkthrough](../frontend/qa/modules/campos.spec.ts) | Open the map and tree, check field detail, create a 12.5 ha field and find it in the list, then create a 4 ha block and verify its parent in the hierarchy. | 1 passed with demonstration data. [Field screenshots and recording](qa-evidence/README.md#campos) |
| [Rows and plants walkthrough](../frontend/qa/modules/plantas.spec.ts) | Filter by block, enter the line geometry, length and plant spacing, and find the saved row by code after reload with 65 m and 33 estimated plants. | 1 passed with demonstration data. [Row screenshots and recording](qa-evidence/README.md#plantas) |
| [Planting and cycles walkthrough](../frontend/qa/modules/siembra.spec.ts) | Create a cycle with planting and expected harvest dates, save and approve the site assessment, register 35 plants with origin and health inspection notes, and check the material after reload. | 1 passed with demonstration data. [Planting screenshots and recording](qa-evidence/README.md#siembra) |
| [Agronomic Center walkthrough](../frontend/qa/modules/centro-agronomico.spec.ts) | Check the four module links, filter the guides by search and navigate to Fertilization. | Passed in the recorded module run. In the 15:51 revalidation, the heading and links were verified. The screenshot target `.insights-grid` timed out before search and navigation. [Center screenshots, recording and failure](qa-evidence/README.md#centro-agronomico) |
| [Browser regression suite](../frontend/tests/app.spec.ts) and [field map fixture](../frontend/tests/field-map.spec.ts) | Open Fields, Rows and Agronomic Center without script errors or page overflow. Verify demo field creation and local reload persistence. With a simulated API, display the seven test field boundaries without observations, check valid geometry and summarized area, select a field with the keyboard and reset the map. | Relevant cases passed on desktop and mobile in the revalidation. [Chrome report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/browser/index.html) |
| [Connected record creation](../frontend/tests/live-api.spec.ts) and [full QA farm walkthrough](../frontend/tests/manual-agricultural-workflow.spec.ts) | Create the account and farm, field, block and row through the API. The record-creation test also saves a field activity. The full walkthrough creates the crop cycle and registers a linked harvest after irrigation and fertilization. | Passed at 14:07 on November 25 and again on November 26. The November 25 15:51 revalidation stopped at an ambiguous row selector. [Earlier Chrome report](../frontend/playwright-report/agro-qa-20261125-140701-ab730663/browser/index.html) · [November 26 connected walkthrough](../frontend/playwright-report/agro-qa-20261126-081104-76cbb5d3/walkthrough/index.html) · [Revalidation result](test-results.md#incidencias-de-la-verificación-del-25-de-noviembre) |
| [Agricultural API](../src/test/java/com/yourco/agro/AgriculturalApiTest.java) and [geometry serialization](../src/test/java/com/yourco/agro/GeometryJsonTest.java) | Create the farm hierarchy, preserve polygon rings, line and point geometry in GeoJSON, associate events with block or row, and read a linked harvest by cycle. | Relevant API case and both geometry cases passed. [API report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.AgriculturalApiTest.html) · [Geometry report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.GeometryJsonTest.html) |
| [Farm-scoping and metric unit tests](../frontend/src/lib/domain.test.ts) | Exclude records from other farms, retain events linked to a row, avoid counting area twice and count estimated plants only for the selected farm. | Both cases passed. [Frontend unit test output](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/unitarias-frontend.txt) |
| [Agronomist and calendar integration](../src/test/java/com/yourco/agro/AuthPostgresTest.java) | Assign the agronomist role, read the crop catalog, create a farm/region/crop/variety calendar rule, resolve its planting window suggestion and verify that the agronomist cannot administer farm members. | Relevant PostGIS case passed. [Gradle report](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/gradle/classes/com.yourco.agro.AuthPostgresTest.html) |

### Screenshots and recordings

| Module | Step-by-step screenshots and video from the 15:02 demonstration run |
| --- | --- |
| Fields and blocks | [Gallery](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/campos.html) · [WebM](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/campos.webm) |
| Rows and plants | [Gallery](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/plantas.html) · [WebM](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/plantas.webm) |
| Planting and cycles | [Gallery](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/siembra.html) · [WebM](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/siembra.webm) |
| Agronomic Center | [Gallery](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/modulos/centro-agronomico.html) · [WebM](../frontend/playwright-report/qa-modulos-20261125-150226-aab46d/videos/centro-agronomico.webm) · [15:51 failure screenshot](../frontend/playwright-report/agro-qa-20261125-155129-bcbe583c/modulos/data/b432391e5ff8286a1703875a1d0941dc95d942f8.png) |

Run the selected module suites from the repository root with the corresponding
script in `scripts/qa-modulos/`. [QA execution guide](../frontend/tests/manual-agricultural-workflow.md#pruebas-independientes-por-módulo)

## Planned next work

1. Add agronomic reference attributes to the crop and variety catalog.
2. Automate stage transitions and calendar-driven preparation, planting, and resowing tasks.
3. Add delegated and time-bound agronomist permissions. Match field and row
   management controls to the backend's administrator and supervisor permissions.
4. Add unified crop-cycle approvals, history, and change traceability.
5. Add editing of field, block and row names, codes and measurements, and individual
   plant tracking within the row inventory.
6. Extend connected coverage to dated phenology. Add coverage for calendar
   edits and deactivation, field exports, row position history and the Agronomic
   Center's block selection, layer controls and priority indicators.

## Related documentation

- [Repository overview and local setup](../README.md)
- [Cross-product requirements](system-requirements.md)
- [Agronomic guidance and operational context](guias-agronomicas-aplicadas.md)
