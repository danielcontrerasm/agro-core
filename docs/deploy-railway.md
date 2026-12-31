# Desplegar AgroCore en Railway

Guía para una demostración o un piloto con pocas fincas. Railway ejecuta dos servicios:

| Servicio | Contenido | Acceso |
| --- | --- | --- |
| `app` | Aplicación web y API en una sola imagen, creada con el [Dockerfile](../Dockerfile) | Público por HTTPS |
| `db` | PostgreSQL 16 con PostGIS 3.4 y un volumen | Solo red privada |

La web y la API comparten dominio, así que la cookie de sesión funciona sin configurar CORS.
El perfil [`prod`](../src/main/resources/application-prod.yml) se activa en la imagen.

No uses `railway.json`. Railway [lo retiró para servicios nuevos](https://docs.railway.com/infrastructure-as-code)
y dejará de leerlo el 1 de enero de 2027. El Dockerfile de la raíz se detecta sin ese archivo.

## 1. Base de datos

1. En un proyecto nuevo, añade un servicio desde la imagen `postgis/postgis:16-3.4` y nómbralo `db`.
   La plantilla PostgreSQL de Railway no sirve si no incluye PostGIS, porque la primera migración
   lo necesita.
2. Añade un volumen montado en `/var/lib/postgresql/data`.
3. Genera una contraseña con `openssl rand -hex 24` y define estas variables:

| Variable | Valor |
| --- | --- |
| `POSTGRES_DB` | `agro` |
| `POSTGRES_USER` | `agro` |
| `POSTGRES_PASSWORD` | La contraseña generada |
| `PGDATA` | `/var/lib/postgresql/data/pgdata` |

`PGDATA` apunta a una subcarpeta porque PostgreSQL no se inicializa en una carpeta con otros
archivos, como la raíz de un disco. Deja este servicio sin dominio público.

## 2. Aplicación

1. Añade un servicio desde el repositorio de GitHub y la rama `main`. Nómbralo `app`.
2. Define estas variables. Railway sustituye las referencias `${{db...}}`.

| Variable | Valor |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://${{db.RAILWAY_PRIVATE_DOMAIN}}:5432/agro` |
| `SPRING_DATASOURCE_USERNAME` | `${{db.POSTGRES_USER}}` |
| `SPRING_DATASOURCE_PASSWORD` | `${{db.POSTGRES_PASSWORD}}` |

3. En la configuración del servicio, usa `/actuator/health/liveness` como ruta de comprobación,
   con 300 segundos de espera.
4. Mantén **una sola réplica** y desactiva la suspensión por inactividad. Las sesiones viven en
   memoria y las tareas nocturnas de riego y cosecha necesitan el servicio encendido.
5. Genera el dominio público. Railway asigna `PORT` y la aplicación lo usa.

Las migraciones de Flyway se aplican al arrancar. No hace falta un paso aparte.

Variables opcionales:

| Variable | Por defecto | Uso |
| --- | --- | --- |
| `JAVA_TOOL_OPTIONS` | `-Xmx512m -XX:+ExitOnOutOfMemoryError` | Memoria de Java. Railway cobra la que se usa |
| `API_DOCS_ENABLED` | `false` | Publica Swagger y el documento OpenAPI |

## 3. Comprobar

1. Abre el dominio. Debe cargar la pantalla de acceso.
2. Crea una cuenta, inicia sesión y registra una finca.
3. Sube una foto en una inspección y vuelve a abrirla.
4. En los registros de `app` busca `Successfully applied` y `Started AgroApplication`.

| Síntoma | Causa probable |
| --- | --- |
| `URL must start with 'jdbc'` | Falta `SPRING_DATASOURCE_URL` o contiene una URL `postgres://` |
| `password authentication failed` | Falta la contraseña, o cambió después de crear el volumen |
| `extension "postgis" is not available` | La base no usa la imagen de PostGIS |
| Error 403 al iniciar sesión | La página se abrió con otro dominio o a través de otro proxy |

## 4. Copias de seguridad

Los servicios creados desde una imagen no traen copias programadas. En el volumen de `db`, activa
la diaria y la semanal. Borrar el volumen borra también sus copias, así que guarda además una
exportación con `pg_dump` fuera de Railway y **prueba a restaurarla** antes de cargar datos reales.
Las fotos y los informes de laboratorio se guardan en la base y entran en la misma copia.

## 5. Antes de usarlo con fincas reales

- **El registro está abierto.** Cualquiera con el enlace puede crear una cuenta. No verá fincas
  ajenas, pero no hay límite de intentos de acceso, verificación de correo ni recuperación de
  contraseña.
- **Cada despliegue cierra las sesiones.** Publica fuera del horario de trabajo.
- **Espacio.** El volumen del plan Hobby admite 5 GB. Las fotos son lo primero que lo llenará.
- **Costo.** Hobby cuesta 5 USD al mes e incluye 5 USD de consumo. La memoria se cobra a 10 USD por
  GB al mes, la CPU a 20 USD por vCPU y el volumen a 0,15 USD por GB
  ([precios](https://docs.railway.com/reference/pricing/plans), consultados el 30 de diciembre de
  2026). En la prueba local, sin tráfico, los dos servicios ocuparon unos 0,7 GB. Eso equivale a
  unos 7 USD de memoria al mes, más CPU. Define un límite de gasto.

## Probar la imagen en local

```sh
docker build -t agro-core .
docker compose up -d
docker run --rm -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/agro \
  -e SPRING_DATASOURCE_USERNAME=agro -e SPRING_DATASOURCE_PASSWORD=agro \
  -e SESSION_COOKIE_SECURE=false agro-core
```

Abre `http://localhost:8080`. `SESSION_COOKIE_SECURE=false` solo sirve para esta prueba sin HTTPS.
