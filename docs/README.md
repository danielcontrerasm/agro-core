# Módulos de AgroVision

Cada guía reúne los requerimientos del módulo, las funciones disponibles, los
casos automatizados que las verifican y las funciones pendientes. El
[informe de resultados](test-results.md) indica qué pasó en cada ejecución. La
[galería de QA](qa-evidence/README.md) reúne los pantallazos y videos por módulo.
El [listado de casos ejecutados](qa-evidence/test-cases.md) enlaza las pruebas
de las suites de navegador, API y dominio.

[Buenas prácticas agronómicas y requisitos funcionales · Versión 2](guias-agronomicas-aplicadas-v2.md)
reúne las prácticas por módulo con referencias a las páginas de origen,
cobertura de partida y criterios de aceptación. La [auditoría de cobertura](cobertura-requisitos-agronomicos-v2.md)
contrasta sus 65 requisitos con el código y las pruebas y propone un orden de implementación. La
[primera versión](guias-agronomicas-aplicadas.md) documenta las decisiones originales.

| Módulo | Requerimientos, funciones y cobertura |
| --- | --- |
| Acceso a la finca y configuración | [Acceso, roles, equipo y catálogos](access-and-settings.md) |
| Dashboard, mapas, tareas, reportes y alertas de sensores | [Operaciones y reportes](operations-and-reporting.md) |
| Campos, bloques, surcos, plantas, siembra y centro agronómico | [Gestión del cultivo](crop-management-requirements.md) |
| Riego, humedad y gestión del agua | [Gestión del agua](water-management.md) y [simulador de Water AI](water-management.md#water-ai) |
| Análisis, planes y aplicaciones de fertilizantes | [Fertilización](fertilization.md) |
| Inspecciones, plagas, enfermedades y tratamientos | [Sanidad vegetal](pest-disease-management.md) y [simulador de Sanidad AI](pest-disease-management.md#probar-sanidad-ai) |
| Medidas preventivas | [Prevención](preventive-management.md) |
| Cosecha y producción | [Cosecha](harvest-management.md) y [Harvest AI](harvest-management.md#harvest-ai) |
| Trabajadores, inventario y costos | [Administración de finca](operations-and-reporting.md#trabajadores-y-cuadrillas) |
| Requisitos transversales | [Requisitos del sistema](system-requirements.md) |
| Despliegue | [Publicar en Railway](deploy-railway.md) |

La [lista de tareas por flujo](tareas-por-flujo.md) ordena lo que falta en cada
módulo, desde el desarrollo hasta el QA final. El [tablero de revisión y QA](flujos-qa.md) indica cuándo se revisó cada módulo,
qué resultó y qué flujos automáticos existen.

## Aprendizaje automático aplicado

El [informe general de los modelos de IA](ia/informe-modelos-ia.md) explica qué
predice cada modelo, cómo se entrenó, sus métricas y qué alimenta hoy las alertas.
Enlaza un informe por modelo.

El [curso de Harvest AI y Sanidad AI](curso-ml/README.md) incluye una guía
interactiva, fichas de repaso, talleres con soluciones y un laboratorio con
datos ficticios. Distingue el pronóstico conectado, la simulación de cosecha
y la propuesta de piloto para Sigatoka negra.

## Funciones pendientes por área

| Área | Funciones pendientes |
| --- | --- |
| Plagas y enfermedades | Para la guía agronómica v2 quedan los protocolos versionados, las métricas por unidad de observación y las fichas de síntomas por órgano. |
| Prevención | Programación recurrente, asignaciones a partir de riesgos, verificación de eficacia y alertas de vencimiento. |
| Cosecha | Planificar ventanas y cuadrillas, validar las proyecciones con fincas nuevas, registrar pesaje y clasificación, seguir lotes o racimos hasta despacho y registrar mermas de poscosecha. |
| Siembra y estructura agrícola | Completar el ciclo de vida de los catálogos, registrar auditoría de cambios de ciclo y ofrecer edición de geometrías. |
| Riego | Validar Water AI a campo abierto, conectar telemetría de campo, completar la cartografía hidráulica y validar programación con clima y balance hídrico. |
| Fertilización | Validar rangos por etapa y contexto y ampliar la trazabilidad de laboratorio. |
| Trabajo, mapas y reportes | Asignar tareas a surco, reprogramar y registrar ejecución estructurada. Ampliar el análisis de tendencias y la exportación por módulo. |
| Acceso y configuración | Recuperar contraseñas, verificar correo, revocar membresías y registrar cambios de permisos. |
| Administración de finca | Integrar existencias, asistencia y costos con sus labores agrícolas, completar la trazabilidad y ampliar la cobertura de exportaciones. |

Los detalles de cada requisito y las brechas de validación están en las guías.
El [manual del proyecto](project-handbook/index.html) reúne las mismas guías
para navegación y búsqueda.
