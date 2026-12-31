---
name: reviewed-change-optimize
description: Optimiza en AgroVision (agro-core) la carga de datos y el tiempo de respuesta de una página, un endpoint o un módulo. Mide antes y después, revisa consultas, índices, paginación, payload, memoria, caché y logs, y explica las opciones evaluadas con sus tradeoffs. Úsala cuando algo cargue lento o traiga demasiados datos, cuando haya consultas N+1, o cuando pidan optimizar consultas, caché, índices o paginación.
argument-hint: "[página, endpoint o módulo] [solo-analisis]"
---

# Optimizar un cambio revisado

Alcance recibido: `$ARGUMENTS`

Sin alcance, empieza por la página principal: la carga inicial de `frontend/src/App.tsx` y `GET /api/v1/analytics/dashboard`. Sigue con la página secundaria más lenta según la medición. Con `solo-analisis`, entrega el informe sin editar código.

Aplica `AGENTS.md` completo. Trabaja solo en este repositorio. Si el alcance no existe aquí, dilo y pregunta.

## 1. Preparar

1. Revisa `git status`. Conserva los cambios ajenos y no edites archivos que otra persona esté modificando sin avisar.
2. Lee la guía del módulo desde `docs/README.md`, los requisitos NFR-04 y NFR-05 de `docs/system-requirements.md` y las tareas P2 de `docs/tareas-pendientes.md`. Comprueba en `git log` y en las otras ramas que la mejora no esté hecha o en curso.
3. Traza el flujo completo de cada pantalla: página → `frontend/src/lib/*.ts` → controlador → servicio → repositorio → tablas. Anota qué campos usa de verdad la interfaz.

## 2. Medir antes de cambiar

Usa una base de QA desechable con volumen realista: varios años de historial en una finca y al menos otra finca, para comprobar el aislamiento. No midas contra datos reales.

```bash
AGRO_EMAIL=... AGRO_PASSWORD=... python3 .claude/skills/reviewed-change-optimize/scripts/measure.py \
  '/analytics/dashboard?farmId=1' '/tasks?farmId=1'
```

Con `AGRO_PG_CONTAINER` (y `AGRO_DB`, `AGRO_DB_USER`) también cuenta sentencias SQL por solicitud. PostgreSQL debe arrancar con `shared_preload_libraries=pg_stat_statements` y tener la extensión creada en esa base.

Registra p50, p95, KB sin comprimir y transferidos, y sentencias por solicitud. Repite con el doble de historial: si las sentencias o los KB crecen, el costo no está acotado. Para memoria, compara el heap usado tras la misma carga con `jcmd <pid> GC.heap_info`. Usa `explain (analyze, buffers)` en las consultas dominantes.

El proyecto exige Java 17. Si Gradle no lo encuentra, pide instalarlo y no cambies la versión en `build.gradle`. En un Mac con Apple Silicon la imagen de PostGIS puede correr emulada: compara solo medidas del mismo entorno y da más peso a las sentencias y los KB que a los milisegundos.

Si no puedes medir algo, dilo. No presentes una estimación como resultado.

## 3. Buscar la causa, en este orden

Lo primero que explique el costo suele hacer innecesario lo siguiente.

1. **Trabajo repetido.** Consultas dentro de bucles, asociaciones `LAZY` leídas al mapear, la misma lectura en varios componentes. Agrupa por lista de ids, como `AnalyticsService.map` con `healthStatuses` y `latestSoils`.
2. **Datos que nadie usa.** Colecciones completas, geometrías y campos `details` en listados. Prefiere una proyección `record` y carga el detalle al abrirlo.
3. **Listados sin límite.** Pagina por cursor con orden estable y desempate por `id`: `InventoryMovementRepository.findBefore` es el ejemplo simple e `InspectionPhotoDatasetService` el de fecha más id. Filtra por finca antes de contar o paginar. Los totales se calculan en la base, no sobre la página recibida.
4. **Índices.** Compara el plan con y sin el índice dentro de una transacción que reviertas. Revisa las claves foráneas sin índice que se consulten. El orden de columnas sigue el filtro y luego el orden, por ejemplo `(farm_id, recorded_at desc, id desc)`. Retira uno redundante solo si otro empieza por las mismas columnas. Cada índice encarece las escrituras.
5. **Transferencia.** Comprueba si el JSON viaja comprimido (`server.compression`) y si las solicitudes independientes salen en paralelo. Revisa también el paquete inicial con `npm run build`.
6. **Caché.** Solo después de lo anterior y con una lectura repetida que siga siendo cara.

### Qué se puede guardar en caché

| Dato | Decisión |
| --- | --- |
| Catálogos que cambian poco | Candidato. Clave por finca si el catálogo es de la finca, tamaño máximo, vencimiento e invalidación después del commit. |
| Resúmenes del dashboard y del mapa | Primero optimiza la consulta. Si se guarda, vencimiento corto, clave con finca y período, e invalidación en cada escritura que los afecte. |
| Permisos, membresías y sesión | No. Un permiso revocado debe aplicarse de inmediato. |
| Tareas, inventario, alertas y aplicaciones | No por defecto. Un dato viejo puede causar una decisión equivocada en campo. |
| Fotos e informes | Conserva `no-store`, son privados. |

La comprobación con `FarmAccess` ocurre siempre antes de leer la caché. Una caché local no se comparte entre instancias: indícalo como tradeoff. No agregues una dependencia si basta con lo que trae Spring.

## 4. Decidir y mostrar el razonamiento

Antes de editar, presenta por cada cuello de botella:

- **Evidencia**: la medida y el `archivo:línea` que la causa.
- **Opciones**: al menos dos, incluida no hacer nada, con ganancia esperada, costo, riesgo y complejidad.
- **Decisión** y por qué se descartaron las demás.

Muestra el flujo actual y el propuesto en una línea cada uno. Continúa con las mejoras que conservan el contrato. Pregunta antes de cambiar una respuesta publicada, agregar una dependencia o infraestructura, o aceptar datos desactualizados.

## 5. Implementar

- Haz el cambio más pequeño que resuelva la causa medida, en cambios separables por causa.
- Conserva rutas, campos, orden y semántica. Para paginar un listado existente agrega parámetros opcionales o un endpoint nuevo, y migra después la interfaz.
- Usa JPQL/HQL o Spring Data, sin SQL nativo en producción. Devuelve `record` con tipos explícitos en lugar de `Map<String, Object>` en lo nuevo, y refleja el tipo en `frontend/src/lib`.
- Agrega índices en una migración Flyway nueva. Revisa antes el último número de versión en **todas** las ramas para no repetirlo.
- En la interfaz, evita respuestas viejas al cambiar de finca o de página y conserva los estados de carga, vacío y error.
- Registra lecturas lentas con SLF4J: método, plantilla de ruta, estado y duración. `WARN` sobre un umbral y `DEBUG` en lo demás. No registres parámetros, correos, tokens ni datos de la finca. Agrega un solo punto de medición, no uno por servicio.

## 6. Verificar

1. Repite la medición con los mismos datos, equipo y número de solicitudes.
2. Compara la respuesta anterior y la nueva: deben ser iguales salvo lo acordado.
3. Prueba lo que se puede romper: otra finca no ve los datos, un rol sin permiso recibe el mismo error, las páginas no repiten ni omiten filas con fechas empatadas, la caché se renueva tras escribir y tras revertir.
4. Ejecuta la prueba del módulo con `./gradlew test --tests 'com.yourco.agro.<Clase>'` y luego la suite que pida `AGENTS.md`. Las consultas e índices se verifican en PostgreSQL/PostGIS, no solo en H2. En la interfaz, `npm test` y `npm run build` desde `frontend`.
5. Si una mejora no se nota en la medición, retírala.

## 7. Entregar

Empieza por el resultado en una frase. Después:

| Pantalla o endpoint | p50 / p95 antes | después | KB antes | después | SQL antes | después |
| --- | --- | --- | --- | --- | --- | --- |

Sigue con las decisiones y tradeoffs, las opciones descartadas, las pruebas ejecutadas con su resultado, lo que quedó sin verificar y los riesgos de despliegue, como el bloqueo al crear un índice en una tabla grande. Actualiza la guía del módulo y `docs/tareas-pendientes.md` si se cerró una tarea. No hagas commit ni push sin que lo pidan.
