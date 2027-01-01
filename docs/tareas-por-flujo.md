# Lista de tareas por flujo

Cada flujo se trabaja en este orden, de arriba abajo, y termina con el QA.
Los flujos pueden avanzar a la vez en ramas separadas y se integran juntos. El detalle de cada código está en
[tareas pendientes](tareas-pendientes.md) y el estado de las revisiones en el
[tablero](flujos-qa.md).

| Paso | Qué se hace |
| --- | --- |
| **1. Mirar el flujo** | Recorrerlo de la pantalla a la base y anotar dónde se corta. |
| **2. Lo que falta** | Funciones que las guías piden y aún no existen. |
| **3. Lo pendiente** | Trabajo empezado o decidido que falta terminar. |
| **4. Lo que puede fallar** | Los códigos son fallos comprobados. **Comprobar** marca una sospecha. |
| **5. Lo que se optimiza** | Medir antes y después. |
| **6. Revisar y analizar** | Revisar el código nuevo antes de fusionarlo. |
| **7. QA final** | Probar el flujo completo y cerrar. |

Los pasos 1 a 5 forman el plan del flujo. Al desarrollarlo, primero van los
fallos **P1**, luego **P2** y al final las funciones nuevas **P3**. Cada tarea
necesita aprobación antes de empezar.

| Orden | Flujo | Tareas | Por comprobar | Avance |
| ---: | --- | ---: | ---: | --- |
| 1 | [Riego y sensores](#1-riego-y-sensores) | 8 | 0 | Fallos corregidos; quedan división y funciones nuevas |
| 2 | [Sanidad vegetal](#2-sanidad-vegetal) | 4 | 0 | Primera tanda hecha |
| 3 | [Siembra y ciclos](#3-siembra-y-ciclos) | 7 | 0 | Primera tanda hecha |
| 4 | [Fertilización](#4-fertilización) | 6 | 0 | Primera tanda hecha |
| 5 | [Cosecha](#5-cosecha) | 7 | 0 | Primera tanda hecha |
| 6 | [Tareas y prevención](#6-tareas-y-prevención) | 6 | 0 | Primera tanda hecha |
| 7 | [Inventario, costos y trabajadores](#7-inventario-costos-y-trabajadores) | 5 | 0 | Segunda tanda hecha |
| 8 | [Dashboard, mapas y reportes](#8-dashboard-mapas-y-reportes) | 4 | 0 | Segunda tanda hecha |
| 9 | [Campos, bloques y catálogos](#9-campos-bloques-y-catálogos) | 2 | 0 | Segunda tanda hecha |
| 10 | [Acceso y configuración](#10-acceso-y-configuración) | 5 | 0 | Segunda tanda hecha |

## 1. Riego y sensores

**Flujo.** sector → medición de humedad → programación → tarea → ejecución → reporte de agua.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `RIE-09` · P3 · Inspeccionar drenajes por tramo
- [ ] `RIE-08` · P3 · Registrar permisos de agua, captaciones y pérdidas
- [ ] `RIE-07` · P3 · Modelar la red hidráulica
- [ ] `MON-04` · P3 · Autenticar los sensores
- [ ] `MON-07` · P3 · Administrar reglas y lecturas desde la interfaz
- [ ] `RIE-10` · P3 · Validar Water AI a campo abierto

**3. Lo pendiente**

- [x] `RIE-05` · P2 · Filtrar el consumo por fecha en la base

**4. Lo que puede fallar**

- [x] `MON-05` · P1 · Rechazar lecturas con fecha futura
- [x] `RIE-11` · P2 · Permitir programar mantenimientos futuros
- [x] `RIE-12` · P2 · Responder `409` o `400` en lugar de `500`
- [x] `MON-06` · P2 · Responder `404` si el sensor no existe

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [ ] `RIE-04` · P2 · Separar el listado de riego
- [ ] `RIE-06` · P2 · Dividir `IrrigationService`

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py riego`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 2. Sanidad vegetal

**Flujo.** monitoreo → inspección → foto o muestra → diagnóstico → tratamiento → seguimiento.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `SAN-T3` · P3 · Versionar los protocolos
- [ ] `SAN-T4` · P3 · Distinguir métricas por unidad de observación
- [ ] `SAN-T5` · P3 · Añadir fichas de síntomas por órgano
- [ ] `SAN-T6` · P3 · Reunir fotos colombianas etiquetadas

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: visitas y resultados con fechas incoherentes. Resultado: corregido: usaba el día UTC después de las 19:00
- [x] Comprobar: cierre o anulación simultánea de una inspección. Resultado: el servidor era correcto; se corrigió la pantalla tras un conflicto
- [x] Comprobar: archivos dañados o demasiado grandes. Resultado: corregido: se rechazan JPEG truncados

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py sanidad`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 3. Siembra y ciclos

**Flujo.** evaluación del lote → material → plan → aprobación → siembra → control → resiembra → cierre.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `SIE-03` · P3 · Permitir reevaluar el sitio
- [ ] `SIE-04` · P3 · Completar la trazabilidad del lote
- [ ] `SIE-05` · P3 · Registrar subáreas geográficas
- [ ] `SIE-06` · P3 · Generar tareas desde el calendario
- [ ] `SIE-07` · P3 · Modelar la sucesión
- [ ] `SIE-08` · P3 · Avisar por mortalidad alta
- [x] `SIE-09` · P3 · Reunir el historial del ciclo

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: saldo de material con dos registros simultáneos. Resultado: descartado, con pruebas de concurrencia
- [x] Comprobar: cierre del ciclo con tareas abiertas. Resultado: corregido para ciclos planeados a futuro
- [x] Comprobar: fechas fuera de la ventana del ciclo. Resultado: corregido: controles y cosechas imposibles responden `400`

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [ ] `SIE-02` · P2 · Dividir `Planting.tsx` y `PlantingService`

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py siembra`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 4. Fertilización

**Flujo.** muestra → interpretación → plan → aprobación → aplicación → existencias y costo → seguimiento.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `FER-05` · P3 · Corregir una aplicación
- [ ] `FER-06` · P3 · Agrupar los planes en un programa
- [ ] `FER-07` · P3 · Registrar condiciones de campo y prerrequisitos
- [ ] `FER-08` · P3 · Seguir la muestra y comparar suelo y foliar
- [ ] `FER-09` · P3 · Completar la vigencia de los perfiles
- [x] `FER-10` · P3 · Editar y desactivar productos y perfiles

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: aplicación repetida por un reintento. Resultado: corregido: la pantalla conserva el identificador del envío
- [x] Comprobar: existencias insuficientes al aplicar. Resultado: descartado, el servidor lo impide
- [x] Comprobar: conversión de unidades de la dosis. Resultado: descartado

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [ ] `FER-04` · P2 · Dividir `FertilizationService` y `Fertilization.tsx`

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py fertilizacion`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 5. Cosecha

**Flujo.** tarea → registro del corte → totales → pronóstico → cierre productivo.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `COS-T6` · P3 · Auditar las correcciones
- [ ] `COS-T7` · P3 · Vincular la tarea con sus cortes
- [ ] `COS-T8` · P3 · Seguir lotes, calidad y merma
- [ ] `COS-T9` · P3 · Identificar racimos
- [ ] `COS-T10` · P3 · Cerrar el ciclo
- [ ] `COS-T11` · P3 · Validar Harvest AI

**3. Lo pendiente**

- [ ] `COS-T4` · P2 · Guardar las cantidades como decimales exactos

**4. Lo que puede fallar**

- [x] Comprobar: fechas de cosecha futuras. Resultado: corregido
- [x] Comprobar: sumas con unidades distintas. Resultado: corregido: los registros sin unidad no suman
- [x] Comprobar: pronóstico con semanas incompletas. Resultado: descartado, con prueba

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [x] `COS-T5` · P2 · Extraer Cosecha de `Operations.tsx`

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py cosecha`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 6. Tareas y prevención

**Flujo.** asignación → inicio → ejecución → evidencia → aprobación.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [x] `TAR-01` · P3 · Reprogramar, reasignar, reubicar y cancelar tareas
- [ ] `TAR-02` · P3 · Asignar tareas a cuadrillas y surcos
- [ ] `TAR-03` · P3 · Adjuntar evidencia y consultar el historial
- [ ] `TAR-04` · P3 · Registrar cantidades y tiempos de ejecución
- [x] `PRE-T2` · P3 · Elegir y cambiar responsables
- [ ] `PRE-T3` · P3 · Programar medidas recurrentes
- [ ] `PRE-T4` · P3 · Subir archivos de evidencia
- [x] `PRE-T5` · P3 · Conservar la versión de las instrucciones
- [x] `PRE-T6` · P3 · Editar y desactivar plantillas desde la pantalla
- [ ] `PRE-T7` · P3 · Relacionar la medida con su resultado sanitario

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: cambios de estado no permitidos o simultáneos. Resultado: descartado, con pruebas
- [x] Comprobar: tareas de alguien que ya no está en la finca. Resultado: descartado
- [x] Comprobar: tareas ajenas visibles para un trabajador. Resultado: descartado, con pruebas

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py tareas-prevencion`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 7. Inventario, costos y trabajadores

**Flujo.** compra → existencia → consumo → jornal → costo → margen.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `ADM-01` · P3 · Descontar del inventario los insumos de tratamientos y riego
- [ ] `ADM-02` · P3 · Gestionar almacenes, traslados y ajustes
- [ ] `ADM-03` · P3 · Cerrar la asistencia y calcular jornales
- [ ] `ADM-04` · P3 · Calcular el costo por kg y por hectárea
- [ ] `ADM-05` · P3 · Cerrar el mes y auditar correcciones

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: existencias negativas o movimientos duplicados. Resultado: descartado, con pruebas de concurrencia
- [x] Comprobar: gastos contados dos veces. Resultado: corregido el reintento de la pantalla. Queda por decidir si una compra cuenta al comprar o al aplicar
- [x] Comprobar: costos visibles para roles sin permiso. Resultado: descartado, con pruebas

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py administracion`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 8. Dashboard, mapas y reportes

**Flujo.** datos de cada módulo → totales → mapa → filtro → exportación.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `REP-01` · P3 · Mostrar clima y pronóstico reales
- [ ] `REP-02` · P3 · Mostrar tendencias históricas en los mapas
- [ ] `REP-03` · P3 · Añadir reportes de nutrición, inventario y horas
- [x] `REP-04` · P3 · Crear la ficha por bloque y el informe imprimible

**3. Lo pendiente**

- [x] `TRA-02` · P2 · Medir antes de optimizar

**4. Lo que puede fallar**

- [x] Comprobar: totales distintos entre tablero, mapa y reporte. Resultado: corregido: el tablero suma las cosechas en kg, como el reporte
- [x] Comprobar: períodos y fechas en el límite del día. Resultado: corregido para dispositivos fuera de Colombia
- [x] Comprobar: CSV con datos fuera del filtro. Resultado: corregido en Producción

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [ ] `TRA-03` · P2 · Paginar los historiales

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py reportes`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 9. Campos, bloques y catálogos

**Flujo.** finca → campo → bloque → surco → planta.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [x] `FIN-04` · P3 · Editar geometrías
- [x] `FIN-05` · P3 · Editar y archivar cultivos y variedades
- [ ] `FIN-06` · P3 · Dar seguimiento a las recomendaciones

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: bloques fuera de su campo o superpuestos. Resultado: corregido: se rechazan al crear y al editar
- [x] Comprobar: códigos repetidos. Resultado: corregido: responde `409` sin distinguir mayúsculas ni espacios
- [x] Comprobar: borrado de lugares con historial. Resultado: corregido para surcos y para bloques con sensores o riego

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta
- [ ] `FIN-03` · P2 · Mover la lógica a servicios y responder con DTO

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py campos`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero

## 10. Acceso y configuración

**Flujo.** registro → ingreso → finca → integrantes → roles → salida.

**1. Mirar el flujo**

- [ ] Recorrerlo con cada rol y anotar los cortes

**2. Lo que falta**

- [ ] `ACC-01` · P3 · Recuperar y cambiar la contraseña
- [ ] `ACC-02` · P3 · Limitar intentos y administrar sesiones
- [ ] `ACC-03` · P3 · Invitar, suspender y revocar integrantes
- [x] `ACC-04` · P3 · Registrar los cambios de permisos
- [ ] `ACC-05` · P3 · Verificar el correo
- [ ] `ACC-06` · P3 · Editar el perfil y la zona horaria de la finca

**3. Lo pendiente**

- [ ] Confirmar que no queda trabajo a medias

**4. Lo que puede fallar**

- [x] Comprobar: datos de otra finca accesibles por su id. Resultado: corregido en sensores y reglas de alerta. Una prueba cubre todos los endpoints
- [x] Comprobar: un rol con más permisos de los previstos. Resultado: corregido: un trabajador no asigna medidas a otra persona
- [x] Comprobar: finca sin administrador. Resultado: descartado, con pruebas de concurrencia

**5. Lo que se optimiza**

- [ ] Medir consultas, tiempo y tamaño de respuesta

**6. Revisar y analizar**

- [ ] Revisar errores, permisos y claridad del código nuevo
- [ ] Actualizar la guía del módulo

**7. QA final**

- [ ] `python3 -B scripts/run_module_tests.py acceso`
- [ ] Recorrido conectado en escritorio y móvil
- [ ] Cerrar el flujo en el tablero
