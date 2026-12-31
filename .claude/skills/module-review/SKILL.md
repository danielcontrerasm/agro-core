---
name: module-review
description: Revisa un módulo de AgroVision (agro-core) de punta a punta. Busca errores, oportunidades de optimización y reglas sin prueba, ejecuta sus pruebas y su recorrido de Chrome, y registra los hallazgos comprobados como tareas propuestas, sin cambiar código del producto. Úsala para la revisión programada por módulo, o cuando pidan revisar, auditar o hacer QA de riego, sanidad, siembra, fertilización, cosecha, tareas, administración, reportes, campos o acceso.
argument-hint: "[módulo | siguiente]"
---

# Revisar un módulo

Módulo recibido: `$ARGUMENTS`

Con `siguiente` o sin módulo, toma el de fecha más próxima en `docs/flujos-qa.md`. Revisa uno solo por ejecución.

Esta revisión no corrige nada. Solo edita `docs/flujos-qa.md`, `docs/tareas-pendientes.md` y `docs/tareas-por-flujo.md`. Aplica `AGENTS.md`.

## 1. Preparar

1. `python3 -B scripts/run_module_tests.py <módulo> --describe` muestra el código, las pruebas, los recorridos, las guías y los prefijos de tarea del módulo. Si avisa de una prueba sin módulo, asígnala en `MODULES` e indícalo en el informe.
2. Lee sus guías y sus tareas, abiertas y cerradas.
3. Mira los PR abiertos (`gh pr list`, `gh pr diff <n> --name-only`). Lo que un PR ya corrige no es un hallazgo.

## 2. Revisar

Recorre página → `frontend/src/lib` → controlador → servicio → repositorio → migración. Busca, en este orden:

1. **Datos.** Totales, unidades, redondeos, fechas de negocio (`FarmBusinessDate`), estados y escrituras parciales.
2. **Permisos.** `FarmAccess` antes de leer o escribir, y cada id relacionado de la misma finca.
3. **Entradas.** Límites del DTO frente a la columna, fechas futuras, duplicados, recursos inexistentes. Un dato del cliente no debe terminar en `500`.
4. **Simultaneidad.** Versión, bloqueo e idempotencia al repetir la solicitud.
5. **Interfaz.** Estados de carga, vacío y error, y reglas distintas entre demo y servidor.

## 3. Buscar optimizaciones

Aplica `reviewed-change-optimize` en modo `solo-analisis`. Si esa skill no está en la rama, busca solo consultas en bucle, listados sin límite y datos que la interfaz no usa. Distingue lo medido de lo leído en el código. Sin medición, escribe "sin medir".

## 4. Probar

```bash
python3 -B scripts/run_module_tests.py <módulo>
```

Ejecuta las pruebas de Gradle contra una base PostGIS desechable, las unitarias del frontend y los recorridos de Chrome en modo demo. Necesita Docker, JDK 17 en `JAVA_HOME`, `npm ci` en `frontend` y el `ffmpeg` de Playwright. No instales un JDK ni reinicies Docker sin permiso: puede haber otros contenedores en uso.

Separa un fallo del entorno de un fallo del producto. Si algo no se pudo ejecutar, el resultado es **Incompleta**, nunca **Aprobada**.

Los casos conectados de Playwright corren en el flujo nocturno. Consulta el último resultado con `gh run list --workflow nightly-qa.yml --limit 1`.

## 5. Comprobar cada hallazgo

Una sospecha no es un hallazgo. Reprodúcela con una prueba temporal, una solicitud o una consulta, y borra la prueba temporal al terminar. Descarta la que no se reproduzca. Si solo se puede razonar desde el código, dilo en la tarea.

## 6. Registrar

En `docs/tareas-pendientes.md`, agrega cada hallazgo nuevo a la sección del módulo con el siguiente número libre de su prefijo:

`- [ ] **RIE-11 · P2 · Título en infinitivo.** Qué ocurre, dónde y cómo se comprobó. **Propuesta.**`

- Usa las prioridades de ese documento. No repitas una tarea existente: complétala.
- Agrega como máximo cinco, las de mayor efecto. Menciona las demás en el informe.
- Solo una persona cambia **Propuesta** a **Aprobada**.

En `docs/tareas-por-flujo.md`, agrega cada tarea nueva a su flujo y resuelve los puntos **Comprobar**: pasan a ser una tarea o se quitan.

En `docs/flujos-qa.md`, actualiza la fila del módulo y agrega una entrada al historial.

## 7. Entregar

Empieza por el resultado en una frase. Sigue con los hallazgos por prioridad, con `archivo:línea` y evidencia, las pruebas con sus totales, las sospechas descartadas y lo que quedó sin verificar. Termina con las tareas que recomiendas aprobar.

No hagas commit, push ni PR sin que lo pidan. Una ejecución programada puede abrir un PR solo con esos documentos.
