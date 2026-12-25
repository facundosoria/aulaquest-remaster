# AulaQuest backend

Monolito modular: un solo desplegable Spring Boot 4 (Java 21) y un PostgreSQL. El plan, las decisiones y las etapas están en [`docs/remaster/PLAN.md`](../docs/remaster/PLAN.md).

Hoy tienen código `platform` (lo común a todos), `identity` (organizaciones, cuentas y sesión) y `administration` (parámetros y ajustes de la organización). El resto de los módulos está vacío.

## Comandos

Desde `backend/`. En PowerShell, `.\mvnw.cmd` en lugar de `./mvnw` y el argumento entre comillas: `.\mvnw.cmd test "-Drapido=identity"`.

| Comando | Qué corre | Docker |
|---|---|---|
| `./mvnw test -Drapido=identity` | **Rápido.** Unitarios del módulo. | No |
| `./mvnw verify -Dmodulo=identity` | **Módulo.** Unitarios e integración del módulo y de los módulos que dependen de él, más arquitectura. | Sí |
| `./mvnw verify` | **Completo.** Todo. | Sí |

- `-Drapido` y `-Dmodulo` aceptan varios módulos separados por coma.
- Qué módulos dependen de cuál se calcula de los fuentes en cada corrida (`ModuleTestFilter`).
- `./mvnw test`, sin más, corre todos los unitarios y la arquitectura, sin Docker.
- Cobertura, cuando se quiera medir (no es un gate): `./mvnw verify -Pcobertura`, reporte en `target/site/jacoco`.

Para levantar la aplicación:

```
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Con el perfil `local` arranca con la organización `demo` y un usuario por rol (están en [`docs/mapa-funcionalidades`](../docs/mapa-funcionalidades/README.md)). `docker compose down -v` borra la base local. Los correos no salen de la máquina: van a Mailpit, en `http://localhost:8025`.

Fuera de `local` hacen falta, además de las tres variables de la base (`AULAQUEST_DB_URL`, `AULAQUEST_DB_USER`, `AULAQUEST_DB_PASSWORD`):

| Variable | Qué es |
|---|---|
| `AULAQUEST_JWT_SECRET` | Clave de firma del token de acceso, de 32 bytes o más. De ella sale también la clave de los hashes de códigos y contadores. Cambiarla cierra todas las sesiones, anula los códigos pendientes y pone los contadores de intentos en cero. |
| `AULAQUEST_ALLOWED_ORIGINS` | Orígenes del front, separados por coma. Un pedido que modifica desde otro origen se rechaza. |
| `AULAQUEST_FRONT_URL` | Dirección del front. Con ella se arman los enlaces de los correos. |
| `AULAQUEST_MAIL_FROM` | Remitente de los correos. |
| `AULAQUEST_CHAT_ENCRYPTION_KEYS` | Claves con las que se cifran los mensajes del chat y los textos de su moderación, como `id:base64` separadas por coma (id de 1 a 32 letras, números o guiones). Cada una son 32 bytes al azar en Base64 (ver abajo cómo generarla). Perder una es perder los mensajes escritos con ella. |
| `AULAQUEST_CHAT_ENCRYPTION_ACTIVE_KEY` | El id de la clave con la que se escribe. Para rotar: sumar una clave nueva, ponerla acá y dejar las anteriores, que siguen leyendo lo suyo. |
| `AULAQUEST_SMTP_HOST` | Servidor de correo. El puerto es 587 salvo `AULAQUEST_SMTP_PORT`; usuario y clave, `SPRING_MAIL_USERNAME` y `SPRING_MAIL_PASSWORD`. Exige STARTTLS; `AULAQUEST_SMTP_STARTTLS=false` lo apaga para un servidor que no cifra. |

Para generar una clave del chat, en PowerShell (sirve el de Windows y el 7):

```powershell
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
"k1:" + [Convert]::ToBase64String($bytes)
```

La aplicación no arranca con una clave de ceros ni, fuera de `local` y `test` (sin ningún otro perfil al lado), con
una que sea texto: una contraseña escrita a mano no sirve. Un id de clave **no se reusa** con otra clave: lo escrito
con la anterior dejaría de leerse. Con un nonce al azar, una clave sirve hasta 2^32 mensajes (NIST SP 800-38D); mucho
antes de eso se rota.

Para **retirar** una clave. Mientras su id esté anotado en la tabla `chat_key_use`, cada arranque sin ella avisa,
también si se la sacó a propósito. Sacarla solo es seguro cuando no queda nada cifrado con ella (hoy no hay herramienta que
lo reescriba con otra): las cuatro filas de esta consulta tienen que dar 0, con el id en lugar de `k1`.

```sql
SELECT 'mensajes' AS donde, count(*) FROM chat_message WHERE body_sealed LIKE 'v1:k1:%'
UNION ALL SELECT 'comentarios', count(*) FROM chat_report WHERE comment_sealed LIKE 'v1:k1:%'
UNION ALL SELECT 'notas', count(*) FROM chat_report WHERE resolution_notes_sealed LIKE 'v1:k1:%'
UNION ALL SELECT 'motivos', count(*) FROM chat_moderation_action WHERE reason_sealed LIKE 'v1:k1:%';
```

Con todo en 0, y con otra clave como activa en todas las instancias: sacar `k1` de `AULAQUEST_CHAT_ENCRYPTION_KEYS`,
reiniciar y borrar su fila. El id no se vuelve a usar.

```sql
DELETE FROM chat_key_use WHERE key_id = 'k1';
```

### Archivos

Los archivos subidos van a la carpeta de `AULAQUEST_FILES_DIR`, que **tiene que existir antes de arrancar**: la
aplicación no la crea. Sin la variable, o si la carpeta no está, **los archivos están apagados** (503
`files-unavailable`, con un aviso en el log) hasta que se corrija y se reinicie; el resto anda igual. Con un volumen
montado, apuntá a una carpeta **de adentro** del volumen: así, sin montar, no existe. No la sirve ningún servidor web y **hay
que copiarla todos los días fuera del servidor**: sin eso, si se rompe el disco se pierde el material. Conviene un
volumen propio: con menos de 10 % libre no se aceptan subidas. En una máquina de desarrollo, una carpeta fuera del
repositorio y fuera del disco del sistema (en PowerShell, `$env:AULAQUEST_FILES_DIR = 'D:\dev-cache\aulaquest-archivos'`).

Todas las noches a las 3:30 la aplicación borra de la carpeta lo que se borró hace más de 7 días y lo que nadie usa.
Ante una duda no borra nada y lo dice en el log (`No se limpian archivos: …`). Si en la carpeta hay más archivos que la
base no conoce que el 1 % de los que conoce (hasta 20, al menos 1), no borra ninguno de esos y deja
`No se borran los … archivos que la base no conoce`, con la cantidad y hasta 20 ids (ver «Cuando la limpieza frena»).
Cuando sí borra alguno que la base no conocía, deja un `WARN` con sus ids.

#### Copia de seguridad

Todos los días, a otro equipo y cifrada. **Primero la base y después la carpeta**: un archivo se escribe antes que su
fila, así que en ese orden la copia de la carpeta trae todo lo que la base nombra.

```
pg_dump --format=custom --file=aulaquest.dump --dbname=<base>
rsync -a <carpeta de archivos>/ <destino>/          # en Windows: robocopy <carpeta> <destino> /E
```

La copia de la carpeta es incremental y **no borra enseguida lo que ya no está** (sin `--delete` ni `/MIR`): sacá del
destino lo viejo con bastante más de 7 días de margen. Se conservan las fechas de los archivos, que es lo que hacen esos
dos comandos.

En Linux los archivos son del usuario de la aplicación y solo él los lee (`-rw-------`): corré `rsync` como ese usuario
o como `root`. Con otro da `Permission denied`, termina con código 23 y crea las carpetas vacías. Mirá siempre el código
de salida: con `rsync`, falla es cualquiera distinto de 0; con `robocopy`, **8 o más** (1 es que copió bien), y una tarea
programada tiene que tratarlo así.

#### Restaurar

Con la aplicación apagada, en una base vacía y una carpeta vacía:

```
pg_restore --exit-on-error --no-owner --dbname=<base vacía> aulaquest.dump
rsync -a <copia>/ <carpeta nueva>/                  # en Windows: robocopy <copia> <carpeta nueva> /E
```

Después, **apartá los archivos que la base restaurada no conoce** (ver «Apartar lo que la base no conoce»): la copia
guarda también lo que la aplicación ya había borrado, y con eso adentro la limpieza frena y no lo saca nunca.

Arrancá con `AULAQUEST_FILES_DIR` apuntando a esa carpeta y bajá un archivo de una cohorte. Si el log dice que la
carpeta está vacía, o que faltan archivos en uso, la copia de la carpeta no es la de esa base: no la des por buena. Al
arrancar solo se avisa la carpeta vacía; si faltan algunos, el aviso aparece recién con la limpieza de las 3:30.
Entre lo apartado está también lo subido después del `pg_dump`: guardá esa carpeta hasta estar seguro de que no hace
falta.

#### Apartar lo que la base no conoce

Con la aplicación apagada. **Mueve, no borra.** Si la consulta falla o no devuelve nada, no sigas: apartaría todo.

```bash
psql -At --dbname=<base> -c "SELECT file_id FROM courses_content WHERE file_id IS NOT NULL
  UNION SELECT file_id FROM courses_deleted_file" > conocidos.txt && test -s conocidos.txt &&
mkdir -p <aparte> && find <carpeta>/?? -type f | while read -r archivo; do
  grep -qxF "$(basename "$archivo")" conocidos.txt || mv "$archivo" <aparte>/
done
```

```powershell
$conocidos = psql -At --dbname=<base> -c "SELECT file_id FROM courses_content WHERE file_id IS NOT NULL UNION SELECT file_id FROM courses_deleted_file"
if ($LASTEXITCODE -ne 0 -or -not $conocidos) { throw "La consulta no devolvió nada: no sigas." }
New-Item -ItemType Directory -Force <aparte> | Out-Null
Get-ChildItem <carpeta>\??\* -File | Where-Object { $conocidos -notcontains $_.Name } | Move-Item -Destination <aparte>
```

#### Cuando la limpieza frena

No se destraba sola. Antes de tocar nada, mirá que `AULAQUEST_FILES_DIR` y la base sean los de esta instalación. Para
saber cuáles de los ids del log están en uso:

```sql
SELECT file_id FROM courses_content WHERE file_id IN ('<id>', '<id>');
```

**Los que devuelve están en uso: no se tocan.** Si aparece alguno, la aplicación está mirando otra base o hay algo mal:
no borres nada a mano. Si no devuelve ninguno, apartá lo que la base no conoce con los pasos de arriba (el log trae hasta
20, y esos pasos los toman todos). La consulta solo sabe de `courses`, que hoy es el único que guarda archivos.

El código por correo al entrar está prendido salvo `aulaquest.identity.second-factor.email-enabled=false` (así está en `local` y en los tests).

Si una organización publicó sus términos, activar una cuenta exige aceptarlos. `aulaquest.identity.terms.enforced=false` (o `AULAQUEST_IDENTITY_TERMS_ENFORCED=false`) lo apaga: lo publicado y lo aceptado queda. Al volver a prenderlo, quien no aceptó y ya tiene el plazo vencido queda frenado en el acto: conviene avisar antes.

## Primer administrador

En una instalación nueva no hay ninguna cuenta. La organización y su primer administrador se crean con un comando, en
el servidor. No lleva ninguna clave: la persona elige la suya con un enlace.

Hacen falta el jar (`.\mvnw.cmd package "-DskipTests"`), PostgreSQL y, para que el correo salga, el servidor de correo.

**Se corre con el mismo jar y la misma configuración que la aplicación.** El comando es la aplicación entera: aplica las
migraciones que falten (con un jar más nuevo, migra la base de la que está en marcha) y puede mandar correos que estaban
pendientes (con un correo mal configurado, se pueden perder).

En la misma ventana de PowerShell, primero las variables de la tabla de arriba y las tres de la base
(`$env:AULAQUEST_DB_URL = "..."`), y después:

```powershell
java -jar target\aulaquest-backend-0.1.0-SNAPSHOT.jar `
  "--aulaquest.identity.first-admin.organization=escuela-demo" `
  '--aulaquest.identity.first-admin.name=Escuela Técnica N.º 4 \"José Peña\"' `
  "--aulaquest.identity.first-admin.email=direccion@escuela.test" `
  "--aulaquest.identity.first-admin.first-names=María Inés" `
  "--aulaquest.identity.first-admin.last-names=Núñez D'Angelo"
$LASTEXITCODE
```

- Cada parámetro va entre comillas. Si el valor lleva comillas dobles, se escriben `\"` (Windows PowerShell las
  pierde si no). `organization` es el nombre corto: de 3 a 40 minúsculas, números y guiones.
- Imprime qué hizo y **el enlace**, y termina. `$LASTEXITCODE` es 0 si quedó un administrador pendiente y 1 si no (el
  motivo está en la salida). No abre ningún puerto: se puede correr con la aplicación en marcha.
- El enlace también va por correo. Si sale "No se pudo mandar el correo", lo reintenta la aplicación en marcha durante
  15 minutos; el enlace impreso sirve igual. No redirigir la salida a un archivo que quede.
- Se puede repetir mientras no haya un administrador activo: con el mismo correo da un enlace nuevo; con otro (correo
  mal escrito), anula al anterior.
- Si la aplicación queda levantada en vez de terminar, está mal escrito `first-admin.organization`: cortarla y
  revisar.
- Los parámetros solo se leen de la línea de comandos: en variables de entorno o en archivos de configuración no hacen
  nada.

El enlace abre el front. Mientras no haya pantallas, se activa contra la API, con la aplicación en marcha y el texto
que sigue a `token=` (sin `charset=utf-8`, Windows PowerShell no manda bien una clave con `ñ` o tildes):

```powershell
$cuerpo = @{ token = "<token del enlace>"; password = "<la clave elegida, 12 caracteres o más>" } | ConvertTo-Json
Invoke-WebRequest -UseBasicParsing -Method Post -Uri http://localhost:8080/api/v1/auth/activation `
  -ContentType "application/json; charset=utf-8" -Body $cuerpo
```

### Si un administrador perdió su correo

Con el mismo jar y las mismas variables:

```powershell
java -jar (Get-Item target\aulaquest-backend-*.jar) `
  "--aulaquest.identity.recover-admin.organization=escuela-demo" `
  "--aulaquest.identity.recover-admin.email=el-que-tiene-hoy@escuela.test"
```

Imprime un código que vale 15 minutos y sirve una vez. Con él se eligen el correo y la clave nuevos con
`POST /api/v1/auth/admin-recovery` (`{token, email, password}`); responde 204. Ni el código ni la clave van escritos
en el comando, porque quedarían en el historial de la consola.

PowerShell:

```powershell
$codigo = Read-Host "Código" -AsSecureString
$clave = Read-Host "Clave nueva" -AsSecureString
$claro = { param($s) [System.Net.NetworkCredential]::new('', $s).Password }
$cuerpo = @{ token = & $claro $codigo; email = 'el-nuevo@escuela.test'; password = & $claro $clave } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/admin-recovery `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($cuerpo))
Remove-Variable codigo, clave, cuerpo
```

Linux (bash, con `jq`):

```bash
read -rsp 'Código: ' CODIGO; echo
read -rsp 'Clave nueva: ' CLAVE; echo
CODIGO="$CODIGO" CLAVE="$CLAVE" jq -n '{token: env.CODIGO, email: "el-nuevo@escuela.test", password: env.CLAVE}' |
  curl -sS -i -X POST http://localhost:8080/api/v1/auth/admin-recovery -H 'Content-Type: application/json' --data-binary @-
unset CODIGO CLAVE
```

No redirijas la salida del comando a un archivo. Si corre en un contenedor (`docker run`, `docker compose run`), el
código queda además en el registro de ese contenedor: corrélo con `--rm`, o borrá el contenedor al terminar, y fijate
que el registro no se mande a otro lado.

## Módulos

`platform`, `identity`, `administration`, `reporting`, `courses`, `challenges`, `theoretical`, `practical`, `grading`, `economy`, `market`, `roadmap`, `community`, `notifications`, `chat`, `ai`. Cada uno tiene cinco paquetes bajo `com.aulaquest.<modulo>`:

| Paquete | Qué va |
|---|---|
| `spi` | Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities. |
| `api` | Controllers y DTO. |
| `application` | Reglas de negocio y transacciones. No conoce HTTP. |
| `domain` | Modelo y entities. |
| `infrastructure` | Repositorios, configuración y adaptadores. |

Las reglas no son documentación: son los tests de `src/test/java/com/aulaquest/architecture/` y fallan el build.

- Un módulo solo alcanza a otro por su `spi`; sin ciclos; `platform` no depende de nadie.
- Controllers en `api`, entities en `domain`, repositorios en `infrastructure`, `@Service` en `application`.
- Nada vive fuera de una de las cinco capas.

## Tope de pedidos por IP

`/api/v1/auth/**` acepta 600 pedidos por minuto de una misma IP (en IPv6, de un mismo /64); pasado eso responde 429 (`too-many-attempts`) con `Retry-After`. Es un balde continuo: empieza con 600 fichas y repone 10 por segundo, así que en el primer minuto de una ráfaga pueden pasar casi 1.200; sostenido, 600 por minuto. La cuenta está en memoria: vale para una sola instancia y arranca de cero al reiniciar. Recuerda como mucho 20.000 IP; al pasarse olvida la que hace más que no se usa.

| Propiedad (`aulaquest.security.rate-limit.`) | De fábrica | Qué es |
|---|---|---|
| `requests`, `window` | 600, `1m` | Cuántos pedidos y en cuánto tiempo se reponen. 600 por minuto no se baja: una escuela entera puede salir por una sola IP. |
| `max-addresses` | 20000 | IP que se recuerdan a la vez. |
| `trusted-proxies` (`AULAQUEST_TRUSTED_PROXIES`) | vacío | IP o rangos CIDR de los proxies, separados por coma. |

**Detrás de un proxy hay que configurar `AULAQUEST_TRUSTED_PROXIES`**; si no, todos los usuarios cuentan como una sola IP. La IP es la de la conexión: `X-Forwarded-For` se lee solo si la conexión viene de uno de esos proxies, de derecha a izquierda, hasta la primera dirección que no lo sea. El proxy tiene que escribir direcciones sin puerto. `server.forward-headers-strategy` está en `none` a propósito: con `native` o `framework`, el contenedor cambia la dirección de la conexión antes de que llegue acá.

## Tope de tamaño del cuerpo

Un pedido con un cuerpo de más de 2 MiB responde 413 (`payload-too-large`): por `Content-Length` sin leer nada, y si no viene o miente, al pasar el tope mientras se lee. Se cambia con `aulaquest.security.max-body-size`. Las rutas con un tope propio son `PUT /api/v1/practical/attempts/{id}/workspace` (5 MiB) y la subida de un archivo del material, `POST /api/v1/courses/sections/{id}/files` (20 MiB); otra se agrega en la lista de `platform/infrastructure/security/BodyLimitFilter`. El resultado del worker de corrección tiene además su propio tope de 1 MiB en `grading`.

De dónde salen los 2 MiB, con cada carácter escapado como `\uXXXX` (6 bytes), que es el peor caso: la pregunta más grande son 262.144 caracteres de payload y clave más 10.000 de enunciado, 1,6 MB; la imagen de un ajuste, 0,7 MB; la publicación, el desafío, el nodo del camino y la composición no llegan a 0,2 MB.

Un formulario (`application/x-www-form-urlencoded`) responde 415 sin leerlo: ningún endpoint los usa y Tomcat los lee por fuera del tope. Por eso `spring.mvc.formcontent.filter.enabled` está en `false`; el cuerpo se manda como JSON (ojo con `curl -d` sin `Content-Type`).

Con este tope, un endpoint que reciba archivos como `multipart` necesitaría además su propio límite: hoy `multipart` está apagado.

## Quién puede llamar a un endpoint

Todo endpoint lleva exactamente una de estas anotaciones (de `platform.spi.security`). Sin ninguna, el build falla.

```java
@PublicEndpoint                              // cualquiera, sin sesión
@Authenticated                               // cualquier usuario con sesión
@RequirePermission("identity.accounts.read") // solo quien tenga ese permiso
```

- El usuario del pedido: `CurrentUser.require()`, en la capa `api`. Trae cuenta, organización, rol y permisos.
- Los permisos se llaman `modulo.entidad.accion` y hoy salen del rol. No viajan en el token: se leen de la base en cada pedido.
- Cada módulo declara los suyos en un bean que implementa `PermissionGrants` (de `platform.spi.security`), y `identity` los suma a los propios (`IdentityPermissions`) al armar el usuario del pedido:

  ```java
  @Component   // en administration.infrastructure
  class AdministrationPermissionGrants implements PermissionGrants {
      public Set<String> forRole(String role) {
          return switch (role) {
              case "ADMIN" -> Set.of("administration.parameters.read", "administration.parameters.write");
              case "PROFESSOR" -> Set.of("administration.parameters.read");
              default -> Set.of();
          };
      }
  }
  ```

  Un módulo solo da permisos propios: el prefijo tiene que ser el nombre de su paquete. Uno mal formado o con el prefijo de otro módulo no deja arrancar la aplicación (`ModulePermissions`).
- Una cuenta que tiene que cambiar su clave inicial recibe 403 (`password-change-required`) en todo endpoint con sesión, salvo los que además llevan `@AllowedBeforePasswordChange`.
- La sesión viaja en cookies. Lo que frena a otro sitio es `SameSite=Strict` y `OriginCheckFilter`; el token CSRF de Spring está apagado a propósito.

## Datos por organización

Casi todos los datos son de una organización. El aislamiento no se escribe en cada consulta: lo hace Hibernate.

```java
@TenantId
@Column(name = "organization_id", nullable = false, updatable = false)
private UUID organizationId;   // no se asigna: la pone Hibernate al guardar
```

- Con `@TenantId`, toda consulta (listados, búsquedas por id, JPQL) ve solo las filas de la organización del hilo, y sin organización no ve ninguna. En un pedido HTTP la organización es la del usuario.
- Fuera de un pedido (un job, datos de arranque) se fija a mano: `TenantScope.call(organizationId, () -> ...)`. Tiene que estar fijada **antes** de abrir la transacción; cambiarla con una abierta lanza un error.
- Una entity que no es de una organización lo dice: `@GlobalEntity("por qué")`. Sin una de las dos, el build falla.
- El SQL nativo se saltea el filtro, así que no se usa en los módulos (`createNativeQuery`, `JdbcTemplate`, `nativeQuery = true`): también falla el build.
- Las tablas de un módulo llevan su prefijo: `identity_account`.

## Repositorios

`application` no puede usar `infrastructure`, así que cada repositorio tiene su interfaz en `domain.port` y Spring Data la implementa desde `infrastructure`:

```java
public interface Accounts { Optional<Account> findById(UUID id); }                          // domain.port
public interface AccountRepository extends Repository<Account, UUID>, Accounts { }          // infrastructure
```

Las entities no salen del módulo ni llegan a `api`: `application` devuelve records (`AccountView`) y `api` los convierte en su DTO.

## Errores

Hay un solo manejador (`platform.api.error.GlobalExceptionHandler`) y los tipos de error salen de `platform.spi.error.ProblemType` (los transversales) o de un enum del `spi` del módulo que implementa `ProblemKind`. Para rechazar una operación, desde cualquier capa de cualquier módulo:

```java
throw new ProblemException(ProblemType.CONFLICT, "No alcanzan las monedas.", Map.of("faltan", 3));
```

Un tipo nuevo de un módulo va en su enum (`practical.spi.PracticalProblem`), no en `ProblemType`; `ProblemCatalogTest` falla si dos módulos repiten un código. Los tipos de los módulos anteriores a `ProblemKind` siguen en `ProblemType`. Ningún módulo declara `@ControllerAdvice`, `@ExceptionHandler` ni arma un `ProblemDetail`.

## Conexiones

El pool (50) y los hilos del servidor (40) van atados en `application.yml` (`PLAN.md` §11 n.º 220): la aplicación no
arranca si, con los valores efectivos, el pool no alcanza. Con carga, **dos instancias suman 100 conexiones, el
`max_connections` por defecto de PostgreSQL**, sin margen para administrar ni respaldar: antes de correr dos, hay que
subir ese máximo o achicar el pool y los hilos.

Cuando la base no responde (no hay conexión, se cortó, se agotó el pool o venció el tiempo), la respuesta es 503 (`service-unavailable`); un error de SQL o de programación es 500. Qué cuenta como lo primero lo dice un solo lugar, `platform.spi.error.DatabaseOutage`.

## Correo

Un módulo manda un correo con `platform.spi.mail.MailSender`:

```java
mail.send(new Mail(account.email(), "Asunto", "Texto"));
```

- `send` vuelve enseguida: el correo sale aparte y, si el servidor falla, queda en el log y la operación sigue. Por eso quien manda un correo tiene que ofrecer una forma de pedirlo de nuevo.
- Se llama después de guardar, fuera de la transacción: un correo no se puede deshacer.
- Son correos de texto por SMTP. Las plantillas, los reintentos y la bandeja de salida llegan con `notifications`.
- En los tests no sale ninguno: quedan en el bean `SentMails`.

## Tests

- **Unitarios** (`*Test`): sin Spring ni Docker. Las clases corren en paralelo, así que no comparten estado.
- **Integración** (`*IT`): llevan `@IntegrationTest` y nada más que cambie el contexto. Es la aplicación completa sobre HTTP real contra un PostgreSQL que se levanta una vez por corrida, con una base por contexto de Spring.
- No se limpian datos: cada test crea su propia organización, con un usuario por rol: `organizations.create()` (`TestOrganizations`). `escuela.as(Role.ADMIN)` es un cliente HTTP con la sesión de ese usuario.
- Los correos que manda la aplicación quedan en memoria (`SentMails`): `mails.lastCodeTo(email)` da el código del último, `mails.lastTokenTo(email)` el token de su enlace. Como las organizaciones de prueba repiten los emails, para afirmar que no se mandó nada se compara `countTo(email)` antes y después.
- El paso del tiempo (un código que vence, un bloqueo que termina) se simula corriendo la fecha de la fila con `JdbcTemplate`; la regla del tiempo se prueba aparte, en un unitario que recibe la hora como dato.
- Un bean que haga falta en los tests de un módulo se declara en su carpeta de tests, en una `@TestConfiguration` (`challenges.ChallengesTestBeans`). `ModuleTestBeans` las junta en el único contexto; `PostgresTestConfiguration` queda para lo que usan todos.
- `SpringContextBudgetTest` falla si aparece una segunda configuración de contexto o un `@DirtiesContext`. Cada configuración distinta es un arranque más de Spring.
- Un controller de sonda va anidado en su clase de test; suelto, entraría al contexto de todos.

## Migraciones

`src/main/resources/db/migration/<modulo>/V<AAAAMMDDHHMM>__<descripcion>.sql`: una carpeta por módulo dueño de las tablas y la fecha como versión, para que dos ramas en paralelo no choquen.
