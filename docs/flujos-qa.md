# Revisión y QA por módulo

Cada módulo pasa por revisión de código, búsqueda de optimizaciones, pruebas y
recorrido en Chrome. Los hallazgos comprobados quedan en
[tareas pendientes](tareas-pendientes.md). Nada se corrige ni se fusiona sin
aprobación de una persona.

## Flujos

| Flujo | Qué hace | Cuándo | Estado |
| --- | --- | --- | --- |
| [`tests.yml`](../.github/workflows/tests.yml) | Gradle con PostGIS, unitarias y compilación del frontend | En cada PR y en `main` | Activo |
| [`nightly-qa.yml`](../.github/workflows/nightly-qa.yml) | Suite completa, casos de Chrome conectados a PostGIS y recorridos de todos los módulos | Cada noche a las 3:17 de Colombia | Se activa al llegar a `main` |
| Skill [`module-review`](../.claude/skills/module-review/SKILL.md) | Revisa un módulo y propone tareas | A mano: `/module-review riego` | Sin programar |
| Arreglo de una tarea aprobada | Corrige una tarea, la prueba y abre un PR | A mano | Sin programar |

## Tablero

El trabajo de cada módulo, en orden, está en la [lista de tareas por flujo](tareas-por-flujo.md).

Las fechas son la rotación propuesta: un módulo por día hábil, cada dos semanas.

| Módulo | Última revisión | Resultado | Tareas nuevas | Próxima |
| --- | --- | --- | --- | --- |
| `riego` | 2026-12-31 | Con hallazgos | `RIE-11`, `RIE-12`, `MON-05`, `MON-06` | 2027-01-18 |
| `sanidad` | — | Sin revisar | — | 2027-01-05 |
| `siembra` | — | Sin revisar | — | 2027-01-06 |
| `fertilizacion` | — | Sin revisar | — | 2027-01-07 |
| `cosecha` | — | Sin revisar | — | 2027-01-08 |
| `tareas-prevencion` | — | Sin revisar | — | 2027-01-11 |
| `administracion` | — | Sin revisar | — | 2027-01-12 |
| `reportes` | — | Sin revisar | — | 2027-01-13 |
| `campos` | — | Sin revisar | — | 2027-01-14 |
| `acceso` | — | Sin revisar | — | 2027-01-15 |

| Resultado | Significado |
| --- | --- |
| Aprobada | Todas las pruebas pasaron y no hay hallazgos nuevos. |
| Con hallazgos | Se ejecutó completa y propuso tareas. |
| Incompleta | Alguna prueba no se pudo ejecutar. |

## Estados de una tarea

| Marca en la tarea | Significado |
| --- | --- |
| **Propuesta.** | La encontró una revisión. Falta decidir. |
| **Aprobada.** | Una persona autorizó corregirla. |
| **En PR #n.** | La corrección espera revisión. |
| `[x]` y **Hecho.** | Fusionada y probada. |

Las tareas abiertas sin marca son anteriores a este flujo y también necesitan
aprobación antes de que un agente las tome.

## Ejecutar un módulo

```bash
python3 -B scripts/run_module_tests.py riego
python3 -B scripts/run_module_tests.py riego --describe
```

El primer comando necesita Docker, JDK 17 en `JAVA_HOME`, `npm ci` en
`frontend` y `npx playwright install ffmpeg`. El segundo solo muestra qué
código, pruebas y guías componen el módulo. `administracion` no tiene
recorrido de demostración: su caso de Chrome necesita el servidor y corre en
el flujo nocturno.

## Historial

### Riego · 2026-12-31

Revisión sobre `main` en `2b269be`.

| Verificación | Resultado |
| --- | --- |
| Gradle con PostGIS: riego, telemetría y API agrícola | 25 aprobadas |
| Unitarias del frontend | 53 aprobadas |
| Recorrido de Riego en Chrome | 5 pasos aprobados |
| Suite de Chrome en modo demo, todos los módulos | 158 aprobadas, 48 omitidas por requerir servidor |

- **Hallazgos.** Cuatro tareas. Todas se comprobaron con solicitudes a la API sobre PostGIS.
- **Descartado.** Un sector recién creado muestra `NO_DATA` aunque el sensor tenga lecturas previas. Es correcto: solo cuentan las posteriores a su creación.
- **Optimización, sin medir.** El PR #18 ya agrupó las consultas de humedad por sector. El historial sin límite sigue en `RIE-04` y `TRA-03`.
- **Sin verificar.** Los 48 casos conectados de Chrome y los tiempos de respuesta.

### Primera tanda · 2026-12-31

Seis flujos trabajaron a la vez en ramas separadas, cada uno con una revisión
independiente: riego, sanidad, siembra, fertilización, cosecha y tareas con
prevención. Se integraron juntos con las migraciones `V55` a `V64`.

- **Hallazgos.** Las 15 sospechas de los cinco últimos flujos quedaron comprobadas. El resultado de cada una está en la [lista por flujo](tareas-por-flujo.md).
- **Integración.** Las tareas de preparación de siembra no se pueden reprogramar ni cancelar fuera de su ciclo.
- **Parcial.** `RIE-04`, `TRA-03`, `SAN-T4`, `SIE-06`, `FER-05` y `COS-T6`.
- **Sin verificar.** Las migraciones sobre una copia de los datos de producción.

### Segunda tanda · 2026-12-31

Administración, reportes, campos y acceso trabajaron a la vez en ramas separadas,
cada uno con una revisión independiente. Se integraron juntos con las migraciones
`V65`, `V66` y `V68` a `V71`.

- **Hallazgos.** Las 12 sospechas quedaron comprobadas. El resultado de cada una está en la [lista por flujo](tareas-por-flujo.md).
- **Integración.** La prueba de permisos cubre también los endpoints nuevos de los otros tres módulos.
- **Parcial.** `ADM-02`, `ADM-05`, `REP-03`, `ACC-01` y `ACC-03`.
- **Por decidir.** El catálogo fitosanitario es común a todas las fincas y cualquier rol agronómico puede cambiarlo.
- **Sin verificar.** Las migraciones sobre una copia de los datos de producción.
