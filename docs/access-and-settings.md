# Acceso, permisos y configuración

Esta ficha describe las funciones de cuenta, sesión, membresías y configuración de AgroVision. Los recorridos grabados de Acceso y Configuración usan respectivamente una API simulada y datos de demostración. Las pruebas Java verifican el contrato de autenticación y permisos con la API y la base de datos. [Evidencia de QA](qa-evidence/README.md) · [Resultados históricos](test-results.md)

## Acceso a la finca

| Requisito funcional | Estado actual |
| --- | --- |
| Registrar una cuenta con nombre, correo único normalizado y contraseña validada. | Disponible. La contraseña se guarda con BCrypt. Una cuenta recién creada empieza sin membresías. |
| Iniciar, recuperar y cerrar la sesión y consultar el usuario y sus membresías. | Disponible. La API protege las escrituras con CSRF y rota el identificador de sesión y el token al iniciar. El cierre invalida la sesión. La interfaz restaura una sesión vigente y permite volver a iniciar sesión si la carga falla. |
| Seleccionar una finca asignada o crear una finca propia. | Disponible. La creación otorga al usuario el rol de administrador para la nueva finca. La vista conectada carga los datos de la finca seleccionada y distingue los errores de la API. |
| Cambiar la contraseña con la sesión iniciada. | Disponible con conexión en Mi perfil y en `PUT /api/v1/auth/password`. Pide la contraseña actual, aplica las reglas del registro y exige una distinta. Conserva la sesión desde la que se hace, con identificador y token CSRF nuevos, y cierra las demás de la persona. Las sesiones viven en la memoria del proceso: con varias instancias de la API solo se cerrarían las de la instancia que atiende el cambio. |
| Administrar el ciclo de vida de cuenta y sesión. | Pendiente. Verificación de correo, recuperación de contraseña, edición de perfil, avisos por acceso, limitación de intentos y administración de sesiones. |

**Funciones probadas**

- Abrir el formulario, iniciar sesión con un trabajador, consultar la finca asignada, cerrar sesión y verificar un token CSRF distinto para cada operación. Aprobado el 25 de noviembre con autenticación simulada. [Prueba por módulo](../frontend/qa/modules/acceso.spec.ts) · [Capturas y video](qa-evidence/README.md#acceso)
- En el navegador, restaurar una sesión, mostrar un estado de carga, consultar los datos que devuelve la API simulada y evitar que se incorporen tareas de demostración. [Suite general de Playwright](../frontend/tests/app.spec.ts)
- Comprobar el correo normalizado y su unicidad, el uso de hash, el rechazo de credenciales o token inválidos, la rotación de sesión y token, la revocación al cerrar y la membresía del creador de la finca. El informe histórico registra las pruebas de backend aprobadas. [Pruebas de integración de acceso](../src/test/java/com/yourco/agro/AuthIntegrationTest.java) · [Resultado de backend](test-results.md#verificación-histórica-del-25-de-noviembre-de-2026)
- Con cookies y sesiones reales del servidor, cambiar la contraseña, conservar la sesión actual, cerrar las demás y mantener las de otras personas. Rechazar la contraseña actual incorrecta, aplicar solo uno de dos cambios simultáneos y negar la sesión a un inicio que comprobó la contraseña anterior durante el cambio. [Pruebas de cambio de contraseña](../src/test/java/com/yourco/agro/AuthPasswordPostgresTest.java) · [Pantalla](../frontend/tests/change-password.spec.ts)
- Registrar una cuenta e iniciar sesión ante la API local para crear la finca de QA. El alta y el recorrido conectado pasaron el 26 de noviembre. [Prueba de alta conectada](../frontend/tests/live-api.spec.ts) · [Recorrido completo de QA](../frontend/tests/manual-agricultural-workflow.spec.ts) · [Resultado del recorrido](test-results.md#regresión-de-sanidad-del-26-de-noviembre-de-2026)

![Captura de QA · Entrada a la finca con autenticación simulada · 25 nov 2026](<qa-evidence/2026-11-25/acceso/02.jpg>)

## Equipo y permisos

| Requisito funcional | Estado actual |
| --- | --- |
| Aplicar permisos independientes por finca y proteger sus recursos. | Disponible. Roles `ADMIN`, `SUPERVISOR`, `AGRONOMIST` y `WORKER`. La API comprueba membresía y el permiso específico de la operación. |
| Consultar el equipo y asignar o cambiar el rol de una cuenta existente por correo. | Disponible. El administrador y el supervisor pueden consultar los miembros. La asignación y el cambio de rol requieren administrador y se aplican en las sesiones existentes. El propio administrador conserva su rol. |
| Consultar quién cambió los permisos de cada persona y cuándo. | Disponible para el administrador en Equipo y permisos y en `GET /api/v1/farms/{farmId}/members/changes`, del cambio más reciente al más antiguo. Cada cambio se guarda en la misma transacción que el permiso, con el rol anterior, el nuevo, el autor y la fecha. Repetir el mismo rol no agrega registros. El historial empieza con el primer cambio posterior a la migración V70 y no incluye el acceso que recibe quien crea la finca. |
| Suspender, restaurar y revocar el acceso de un miembro. | Disponible para el administrador con conexión, en Equipo y permisos y en `POST /api/v1/farms/{farmId}/members/{userId}/suspend`, `restore` y `revoke`. Se aplica desde la siguiente solicitud de la persona, sin cerrar su sesión en otras fincas. La persona suspendida conserva su rol, y la revocada vuelve solo cuando se le asigna un rol de nuevo. Repetir la operación no cambia nada. Nadie cambia su propio acceso y los cambios de una finca se aplican de uno en uno, así que siempre queda un administrador activo. `GET /members` entrega a las personas activas y `includeSuspended=true` agrega a las suspendidas. |
| Invitar a una persona sin cuenta. | Pendiente. La asignación actual requiere una cuenta ya registrada. |

Suspender o revocar no cambia el trabajo ya asignado. Las tareas conservan a su responsable y la persona deja de aparecer en las cuadrillas y en las listas de responsables. Editar una cuadrilla no la saca de ella: vuelve a aparecer cuando recupera el acceso. Los planes y los turnos recurrentes de riego a su nombre rechazan generar tareas nuevas. En un turno recurrente se cambia el responsable, y un plan de riego sin tarea se cancela y se crea de nuevo. Las tareas ya generadas de riego y siembra no admiten otro responsable, así que un administrador o supervisor registra su ejecución.

**Funciones probadas**

- Visibilidad del equipo para la administración de la demostración y ocultación al simular un trabajador. La suite general también verifica ausencia del botón para crear tareas y reducción de la lista a las tareas propias. [Prueba por módulo](../frontend/qa/modules/configuracion.spec.ts) · [Suite general](../frontend/tests/app.spec.ts) · [Capturas y video](qa-evidence/README.md#configuracion)
- Listado de fincas y campos según membresía, rechazo de acceso ajeno, rechazo de la auto-degradación del administrador y del cambio de rol por usuarios sin permiso. La creación de un evento toma su autor de la sesión y verifica que el destino pertenezca a la finca. [Integración de acceso y aislamiento](../src/test/java/com/yourco/agro/AuthIntegrationTest.java)
- En PostgreSQL, otorgar acceso a un trabajador con su sesión abierta, promoverlo a supervisor y comprobar que puede listar miembros y que la asignación de roles y la eliminación de finca requieren el permiso correspondiente. El agrónomo puede configurar el calendario, con acceso al equipo restringido. [Pruebas con PostgreSQL](../src/test/java/com/yourco/agro/AuthPostgresTest.java)
- En PostgreSQL, suspender, restaurar y revocar con la sesión abierta, registrar cada cambio una sola vez, rechazar el cambio propio y mantener un administrador activo cuando dos administradores se suspenden, se revocan o se degradan a la vez. [Pruebas de membresías](../src/test/java/com/yourco/agro/MembershipPostgresTest.java) · [Pantalla del equipo](../frontend/tests/member-access.spec.ts)
- En PostgreSQL, llamar a todos los endpoints de la API con registros reales de otra finca y comprobar que responden 403, que las listas y los filtros combinados no muestran datos ajenos y que quien administra dos fincas no puede mezclar sus registros. La misma tabla declara el rol mínimo de cada endpoint y la prueba falla si se publica uno sin declararlo. Un miembro suspendido o revocado recibe 403 en todos. [Aislamiento y permisos por endpoint](../src/test/java/com/yourco/agro/FarmAccessPostgresTest.java)

## Configuración de perfil, finca y catálogos

| Requisito funcional | Estado actual |
| --- | --- |
| Consultar perfil, rol, finca actual y zona horaria visible. | Disponible. El perfil muestra nombre, correo y rol, y la zona horaria proviene del dispositivo. En demostración se puede simular el rol y restablecer los datos locales. |
| Mantener el catálogo de cultivos y variedades que utilizan los bloques, ciclos y el material vegetal. | Disponible para consulta y altas. Pendientes la edición, desactivación e historial de cambios. El detalle funcional está en [gestión de cultivos](crop-management-requirements.md). |
| Mantener el catálogo fitosanitario de plagas y enfermedades. | Disponible. Se registran código, nombre y tipo, y se puede editar el nombre y tipo, activar o desactivar. El código permanece vinculado a las inspecciones históricas. El catálogo conectado se comparte entre fincas, con autorización agronómica para modificarlo. Está pendiente la personalización por finca. |
| Administrar ventanas regionales de siembra. | Disponible para consulta y gestión por personal agronómico autorizado. Se configuran cultivo, variedad, región, temporada y ventana con sugerencias para la finca. [Gestión de cultivos](crop-management-requirements.md) |
| Editar datos de cuenta y aplicar una zona horaria común de finca. | Pendiente, junto con la auditoría de los cambios de configuración. |

**Funciones probadas**

- Mostrar el perfil y la entrada a Equipo y permisos, crear un problema en el catálogo, mostrarlo en la lista, desactivarlo y cambiar al rol de trabajador de demostración. Aprobado el 25 de noviembre. La suite general verifica además que el problema desactivado desaparece de las opciones para una inspección nueva. [Prueba por módulo](../frontend/qa/modules/configuracion.spec.ts) · [Suite general](../frontend/tests/app.spec.ts) · [Capturas y video](qa-evidence/README.md#configuracion)
- Crear un problema en la API, normalizar el código, rechazar el alta del trabajador, editar y desactivar, y comprobar las listas con y sin inactivos. [Pruebas de API fitosanitaria](../src/test/java/com/yourco/agro/InspectionApiTest.java)
- Consultar el catálogo de cultivo y variedad, crear una ventana como agrónomo y comprobar la sugerencia por finca, cultivo y variedad. [Prueba de calendario con PostgreSQL](../src/test/java/com/yourco/agro/AuthPostgresTest.java)

Implementación de referencia en [Configuración](../frontend/src/pages/Settings.tsx), [API de autenticación](../src/main/java/com/yourco/agro/auth/AuthController.java), [API de miembros](../src/main/java/com/yourco/agro/auth/MembershipController.java) y [autorización por finca](../src/main/java/com/yourco/agro/auth/FarmAccess.java).

![Captura de QA · Perfil y acceso de administración · 25 nov 2026](<qa-evidence/2026-11-25/configuracion/01.jpg>)
