# Plan: cola de corrección y ejecución aislada del código de los alumnos

Tamaño de partida (`services/sandbox`, contado el 2026-12-19, líneas de `.java` de producción /
test): `api` 533 archivos, 44.465 / 92.690 líneas y 60 migraciones; `grader-agent` 120 archivos,
9.961 / 16.475; `runner` 50 archivos, 6.043 / 8.586; `sql-runner` 43 archivos, 5.143 / 2.180;
`messaging-common` 8 archivos, 999 / 2.025; `sql-contract` 9 archivos, 385 / 70. De todo eso, esta
spec toma de `api` la cola, el reparto, los límites de los perfiles y el resultado, y de
`grader-agent` y `runner` el worker con el aislamiento del contenedor. Rutas abreviadas como en
`spec.md` (`sbx/`, `sbx-mig/`, `sbx-props`, `GA/`, `RUN/`, `sup`, `pc/`, `reg`).

## Enfoque

- **El código del alumno corre fuera del monolito, y eso lo dice una regla.** El plan ya lo pide
  (`PLAN.md` §5: `runner`, `sql-runner` y `grader-agent` quedan como proceso aparte); esta spec lo
  vuelve verificable: un test de arquitectura prohíbe en `backend/src/main` `ProcessBuilder`,
  `Runtime.exec`, el cliente de Docker y Testcontainers. Así no vuelve el corredor local sin
  aislamiento de `practical` (`pc/engine/runner/LocalRunnerClient.java:14-23`) ni la dependencia de
  la `api` vieja con el agente (`services/sandbox/api/pom.xml:35-39`).
- **El worker pide trabajo; nadie lo lanza.** El viejo despachaba un job de GitHub Actions o de
  Jenkins y el agente corría adentro (`sbx/grading/adapter/github/GitHubActionsHttp.java:66-77`,
  `services/sandbox/grader-agent/Dockerfile:2-3`). Acá un proceso de larga vida en una máquina aparte
  pregunta cada 2 s por HTTPS si hay trabajo de sus perfiles. El monolito no abre conexiones hacia
  el worker; el worker no recibe conexiones. Desaparecen la CI, sus tokens, los destinos y el
  redespacho.
- **La cola es PostgreSQL.** Sin broker ni cola nueva. Dos tablas: el trabajo
  (`grading_job`, por organización) y la entrada de la cola (`grading_queue_entry`, global, porque el
  worker sirve a toda la instalación y reparte entre organizaciones). La entrada existe mientras el
  trabajo no terminó: contar la cola es contar filas.
- **Carreras: un candado para la cola.** Encolar y repartir bloquean la única fila de
  `grading_queue_lock` (`SELECT … FOR UPDATE`) antes de contar o elegir: así los cupos (3 por
  alumno, 100 en total) no se pasan con dos pedidos a la vez y dos workers no reciben el mismo
  trabajo. Encolar y repartir son raros (segundos entre uno y otro) y cortos: se acepta que vayan de
  a uno. Mandar el resultado y vencer un lease bloquean solo la entrada de ese trabajo. Orden de
  bloqueos, siempre: candado de la cola → entrada → trabajo. Sin SQL nativo: el bloqueo es
  `@Lock(PESSIMISTIC_WRITE)`.
- **Credencial del worker y lease, en un solo punto** (`AGENTS.md` n.º 7). Las rutas del worker
  (`/api/v1/grading/worker/**`) se declaran `@PublicEndpoint` (no hay sesión de persona) y pasan
  todas por un `HandlerInterceptor` registrado para ese prefijo, `WorkerGate`: compara la credencial
  (`Authorization: Bearer`) con la de la configuración por SHA-256 y `MessageDigest.isEqual`, y para
  las rutas de un trabajo busca el lease (`X-Grading-Lease`) por su SHA-256. Una ruta nueva bajo ese
  prefijo no puede saltearlo. Sin credencial configurada, todo es 401. El lease son 32 bytes al azar
  en base64url; en la base queda el SHA-256 (como la n.º 17 de `PLAN.md` §11 para los tokens al azar).
- **Los archivos pasan sin guardarse.** El worker pide el código y las pruebas; `grading` los pide a
  quien encoló por un puerto invertido (`grading.spi.GradingSources`, lo implementa `practical`, que
  es quien tiene los tokens de GitHub) y los copia a la respuesta contando bytes: al pasar 10 MiB
  corta. La copia corre **fuera de una transacción**: buscar el trabajo es una transacción corta;
  copiar, ninguna; marcar `SOURCE_TOO_LARGE`, otra corta. El viejo los guardaba en la base
  (`sbx-mig/V13__create_grading_job_table.sql:88-89`); con referencias inmutables (un commit) no hace
  falta.
- **Entradas con tope y leídas con parser.** El resultado se lee con un `InputStream` acotado a
  1 MiB + 1 byte (más es 413) y Jackson con campos desconocidos rechazados; después se revisan los
  topes de `spec.md`. El plan de corrida del pedido se parsea como JSON y tiene que ser un objeto.
- **Perfiles fijos en el código** (`grading.spi.GradingProfile`), con los límites del viejo. La
  imagen de cada perfil la elige el worker con su configuración (solo por digest); el monolito no
  manda imágenes.
- **Un evento al terminar y una consulta siempre.** `GradingFinished` sale después del commit; quien
  lo escucha (`practical`) tiene que ser idempotente, y si lo pierde, lo reconstruye con
  `GradingJobs.find` o `findByKey`, porque el trabajo no se borra. `grading` no escucha a nadie.
- **La hora viene del `Clock`** de `platform`; la tarea del lease corre cada minuto, sin ShedLock
  (una sola instancia, como las n.º 18 y 38 de `PLAN.md` §11).

## Contratos

### API del worker (`/api/v1/grading/worker`, `@PublicEndpoint` + `WorkerGate`)

| Endpoint | Entra | Sale |
|---|---|---|
| `POST /claims` | `{workerId, profiles, contract?}` | 200 `ClaimResponse`; 204 si no hay trabajo de esos perfiles |
| `GET /jobs/{jobId}/source` | `X-Grading-Lease` | 200 `application/x-tar`, en flujo |
| `GET /jobs/{jobId}/tests` | `X-Grading-Lease` | 200 `application/x-tar`, en flujo |
| `POST /jobs/{jobId}/result` | `X-Grading-Lease`, `ResultRequest` | 200; 409 `grading-job-closed` si el trabajo ya terminó con otro resultado |

- `workerId`: hasta 100 caracteres `[A-Za-z0-9._-]`; `profiles`: de 1 a 10 claves de perfil sin
  repetir.
- `ClaimResponse`: `{jobId, lease, leaseExpiresAt, profile, limits: {cpus, pids, timeoutSeconds,
  memoryMb}, runPlan, contract?}`. No lleva alumno, organización ni quién encoló. `contract` es la versión del
  monolito (2) y va solo si el pedido declaró esa o una mayor.
- `contract` del pedido: optativo, de 1 a 100; sin él, 1. Con `aulaquest.grading.min-worker-contract` (de 1 a 2; 1 si
  no se configura) mayor que el declarado, 204 y un `WARN` con el `workerId` y las dos versiones.
- `ResultRequest`: `{outcome, reason?, suites: [{suiteId, earned, max, passedTests, totalTests}],
  stdout?, stderr?, durationMs}`. `outcome`: `COMPLETED`, `TIMEOUT`, `MEMORY_LIMIT`, `REJECTED`;
  `reason` (hasta 100, solo con `REJECTED`); `suiteId` hasta 100 caracteres. Optativos (`grading-confianza`): `image`
  (`sha256:` y 64 hexadecimales en minúscula) y `suites[].reason` (`[A-Z_]{1,100}`); entran al hash solo si vienen.
- Lease equivocado, de otro trabajo o vencido: 404, igual que un trabajo que no existe.

### API del personal (`/api/v1/grading`)

| Endpoint | Acceso | Sale |
|---|---|---|
| `GET /profiles` | `grading.profiles.read` | 200 `[{key, cpus, pids, defaultTimeoutSeconds, maxTimeoutSeconds, defaultMemoryMb, maxMemoryMb}]` |
| `GET /jobs?status=&page=&size=` | `grading.jobs.read-all` | 200 `PageResponse<JobSummary>` de la organización |

- `JobSummary`: `{id, requester, requestKey, studentId, profile, status, outcome, reason, attempts,
  queuedAt, startedAt, finishedAt}`. Páginas de hasta 100 (`Pages` de `platform`).

### Errores (`ProblemType`, sección grading)

| Tipo | Status | Cuándo |
|---|---|---|
| `grading-request-mismatch` | 409 | La misma clave de pedido con otros datos |
| `grading-busy` | 429 | El alumno ya tiene 3 trabajos sin terminar |
| `grading-queue-full` | 429 | Hay 100 trabajos en la cola de la instalación |
| `grading-job-closed` | 409 | Un resultado para un trabajo que ya terminó con otro resultado (por ejemplo, `SOURCE_TOO_LARGE`) |
| `grading-result-too-large` | 413 | El cuerpo del resultado pasa de 1 MiB |

Lo demás usa los transversales: `VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND`, `UNAUTHENTICATED` (401, ya existe).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `grading.profiles.read` | administrador, gestor, docente | `sandbox.grading-profile.read`, solo docente (`reg:1717-1723`) |
| `grading.jobs.read-all` | administrador | `sandbox.execution.read`, administrador y docente (`reg:1695-1701`; `GET /admin/executions`, `sbx/executions/adapter/controller/TeacherExecutionsController.java:23-24`) |

Se declaran con `PermissionGrants`. *Cambia:* dos en vez de doce (`reg:1681-1765`); el worker no es
una persona y no tiene permisos: tiene la credencial. Los perfiles los ve también quien arma un
desafío práctico (el gestor y el administrador pueden hacerlo); la cola cruda de la organización
la ve solo el administrador: el docente ve los resultados de sus desafíos en `practical`, ya
convertidos en nota.

### Entre módulos

`grading.spi`:

```java
public enum GradingProfile {                                      // límites del viejo, spec.md
    JAVA21_JUNIT("java21-junit", 2.0, 512, 120, 120, 1024, 1024),
    NODE22_VITEST("node22-vitest", 2.0, 256, 60, 60, 512, 1024),
    JAVA21_SPRING("java21-spring", 2.0, 512, 60, 60, 1024, 1024),
    DOTNET10_MSTEST("dotnet10-mstest", 1.0, 128, 60, 60, 512, 1024);
    // key, cpus, pids, defaultTimeoutSeconds, maxTimeoutSeconds, defaultMemoryMb, maxMemoryMb
}

public record GradingRequest(String requester, String requestKey, UUID studentId /* nulo */,
                             GradingProfile profile, Integer timeoutSeconds, Integer memoryMb,
                             String sourceRef, String testsRef, String runPlanJson) {}
public record GradingTicket(UUID jobId, boolean repeated) {}

public interface GradingQueue {                                   // MANDATORY: en la transacción de quien encola
    GradingTicket submit(GradingRequest request);
}

public enum JobStatus { QUEUED, RUNNING, DONE, INFRA_FAILED }
public enum Outcome { COMPLETED, TIMEOUT, MEMORY_LIMIT, REJECTED }
public record SuiteResult(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests) {}
public record GradingJobView(UUID jobId, String requester, String requestKey, UUID studentId,
                             GradingProfile profile, JobStatus status, Outcome outcome, String reason,
                             List<SuiteResult> suites, String stdout, String stderr, int attempts,
                             Instant queuedAt, Instant startedAt, Instant finishedAt) {}

public interface GradingJobs {                                    // de la organización del hilo
    Optional<GradingJobView> find(UUID jobId);
    Optional<GradingJobView> findByKey(String requester, String requestKey);
}

/** Puerto invertido: lo implementa quien encola. Uno por requester. */
public interface GradingSources {
    String requester();                                            // "practical"
    InputStream open(String ref) throws IOException;               // el tar; quien llama lo cierra
}
```

- `requester`: `[a-z]{1,30}` y tiene que haber un `GradingSources` con ese nombre; si no,
  `IllegalArgumentException`. Dos `GradingSources` con el mismo nombre frenan el arranque.
- `submit` revisa los topes de `spec.md` (si no, `IllegalArgumentException`: es un error de
  programación de quien encola), bloquea el candado de la cola, cuenta los cupos (429) y crea el
  trabajo y su entrada. La misma clave con el mismo hash de datos devuelve el ticket con `repeated`;
  con otro, `grading-request-mismatch`. Sin organización en el hilo, `IllegalStateException`.
- `GradingSources.open` se llama sin transacción, en el hilo del pedido del worker, con la
  organización del trabajo en `TenantScope`. Si lanza, el worker recibe 502 y el trabajo sigue: el
  lease vence y vuelve a la cola (es infraestructura).

Eventos (`grading.spi.event`, después del commit):

| Evento | Cuándo | Datos | Quién lo va a escuchar |
|---|---|---|---|
| `GradingFinished` | El trabajo queda `DONE` o `INFRA_FAILED` | `organizationId`, `jobId`, `requester`, `requestKey`, `status`, `outcome`, `occurredAt` | `practical` |

Si el oyente de `practical` falla o la aplicación se cae entre el commit y el oyente, el evento se
pierde, pero **no se pierde el resultado**: `practical` lo encuentra con `GradingJobs.findByKey`.
Que lo haga (al primer acceso del alumno o con una tarea propia) es de la spec de `practical`.

Usa: `platform` (seguridad, `TenantScope`, `Clock`, `Pages`). No usa `spi` de otros módulos: no sabe
de cohortes ni de desafíos. Quien encola ya comprobó que el alumno cursa.

### Datos (prefijo `grading_`)

- `grading_job` (`@TenantId`): id, organization_id, requester `varchar(30)`, request_key
  `varchar(100)`, request_hash `char(64)`, student_id nulo, profile `varchar(40)`, timeout_seconds
  `int`, memory_mb `int`, source_ref `varchar(500)`, tests_ref `varchar(500)`, run_plan `jsonb`
  `CHECK (octet_length(run_plan::text) <= 262144)`, status, outcome nulo, reason `varchar(100)`
  nulo, suites `jsonb` nulo, stdout `text` y stderr `text` nulos `CHECK (octet_length(…) <= 65536)`,
  attempts `int` `CHECK (0..2)`, queued_at, started_at, finished_at. Único
  `(organization_id, requester, request_key)`; índice `(organization_id, status, queued_at)`.
  `CHECK`: `DONE` con `outcome`; los demás sin él.
- `grading_queue_entry` (`@GlobalEntity`): job_id (clave), organization_id, student_id nulo,
  profile, status (`QUEUED`, `RUNNING`), queued_at, lease_hash `char(64)` nulo, lease_expires_at
  nulo, worker_id `varchar(100)` nulo, attempts. Índices `(status, profile, queued_at)`,
  `(status, lease_expires_at)` y `(organization_id, student_id)`. `CHECK`: `RUNNING` con lease y
  vencimiento; `QUEUED` sin ellos.
- `grading_queue_lock` (`@GlobalEntity`): id `smallint` `CHECK (id = 1)`; la migración inserta la
  única fila.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): la clave, las referencias y el motivo
se cuentan en caracteres y caben en su `varchar`; la salida se mide en bytes UTF-8 antes de guardar
(64 KiB) y el plan de corrida en bytes (256 KiB). Cada uno lleva su test en el máximo con caracteres
de más de un byte.

### Worker (fuera del backend)

**Decisión del dueño (2026-12-22): el corredor no se porta, se escribe uno mínimo y solo de Java
(`java21-junit`).** Lo que sigue describe el porte entero; Node, Spring, .NET y el modo supervisado quedan para
después, cuando un curso los necesite. Las partes y lo que se pierde, en `tareas.md`, "Partes de T7".

Se arma con el código viejo copiado (no modificado) y anonimizado, sin lo que era de la CI:

- **De `grader-agent`:** el lanzamiento del contenedor y sus límites (`GA/run/RunnerContainer.java`,
  `GA/run/RunnerSpec.java`, `GA/run/SupervisedSpec.java`, `GA/run/DockerClients.java`), la lectura
  del archivo (`GA/run/SourceArchive.java`) y el cliente HTTP. Salen las fuentes de credencial de
  GitHub Actions y de Jenkins (`services/sandbox/grader-agent/Dockerfile:8-12`).
- **De `runner` e `images/`:** el corredor dentro del contenedor y las imágenes de los cuatro
  perfiles, con `sup`.
- **Nuevo:** el ciclo (pedir trabajo, bajar, revisar contra los techos propios, correr, mandar el
  resultado), con N lugares a la vez (2 por defecto); la configuración (URL del monolito, que tiene
  que ser `https` salvo `localhost`; la credencial, de una variable o un archivo; perfil → imagen
  `@sha256:` y techo de cada perfil); al arrancar, borrar los contenedores que quedaron con su
  etiqueta (como el barrido de huérfanos viejo, `GA/run/RunnerSpec.java:25-31`).
- Un error de infraestructura (Docker caído, el monolito no responde) no manda resultado: el lease
  vence y el trabajo vuelve a la cola.

Dónde vive este código y cómo entra al gate lo decide el dueño (huecos n.º 1). La propuesta: una
carpeta `grader/` en la raíz, con su propio Maven (Java 21), que no es parte del desplegable de
`backend/`.

## Qué se toca

| Parte | Cambio |
|---|---|
| `grading` (las cinco capas) | Todo lo de esta spec menos el worker |
| `platform.spi.error.ProblemType` | Sección grading (cinco tipos; el 401 es el `UNAUTHENTICATED` que ya existe) |
| `db/migration/grading` | Una migración con las tres tablas y la fila del candado |
| `architecture/CodingConventionsTest.java` y `architecture/probes` | La regla "el backend no ejecuta código" y su test con cada forma de romperla; lo que atrapa y sus huecos, en "Diferencias", "La regla (T1)" |
| `testsupport/PostgresTestConfiguration.java` | Un `GradingSources` de prueba programable por referencia (tamaño, contenido, falla), con `requester` `prueba` (nunca `practical`: dos con el mismo nombre frenan el arranque), y la credencial del worker de los tests |
| `application*.yml` | La propiedad de la credencial del worker (sin valor en `application.yml`; en `local` la toma de una variable) |
| `grader/` (propuesta, con decisión del dueño) | El worker, sus imágenes y su prueba hostil |
| `docs/mapa-funcionalidades` | Corrección automática (cola y worker) |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 3, 6 | `EncolarIT`, con una sonda que encola dentro de una transacción de prueba, una vez confirmada y otra deshecha; `GradingRequestTest` (topes en el borde, en hangul) |
| 4, 5 | `CuposIT`: el 5 con dos hilos y un `CountDownLatch`, uno toma el candado de la cola y espera (como `InscripcionIT.retirar_espera_al_archivo…`) |
| 7 a 13, 15 | `WorkerApiIT`: el test hace de worker por HTTP con la credencial de los tests y el `GradingSources` de prueba; `ResultRequestTest` (topes en el borde) |
| 9 | `RepartoConcurrenteIT`: dos hilos piden trabajo a la vez |
| 14 | `LeaseIT` con el `Clock` de prueba; la tarea se llama directo |
| 16 a 18 | `ConsultaGradingIT`; `AislamientoGradingIT` con dos organizaciones |
| 19 | `CodingConventionsTest` y su test de la regla en `architecture/probes`, con una clase de prueba por forma |
| 20 a 28 | `TrabajosHostilesIT` del worker: cada criterio es un trabajo de prueba (un tar con el código hostil) que el worker corre de verdad en Docker con cgroup v2. Base: los tests opt-in del viejo (`RunnerContainerIntegrationTest`, `RunnerContainerSupervisedIntegrationTest`) y `services/sandbox/bundles/java21-junit/verify-hostile-bundles.sh` |
| 29 | Tests unitarios de la configuración del worker (sin Docker) |

Los criterios 20 a 29 no corren en el gate de hoy: el paso "backend" corre `./mvnw verify` de
`backend/` (`PLAN.md` §6). Ver huecos n.º 1.

## Riesgos

- **El socket de Docker es root en la máquina del worker.** Por eso esa máquina es solo del worker:
  no tiene la base, ni el monolito, ni otro secreto que la credencial del worker. Un escape del
  contenedor la compromete a ella sola.
- **Una credencial de worker robada** permite pedir trabajos, bajar el código de los alumnos y
  mandar resultados falsos de los trabajos que pida. No permite tocar la base ni ver otra cosa. Se
  rota cambiando la variable en los dos lados; cada resultado guarda el `workerId`.
- **El código del alumno corre junto al corredor dentro del contenedor.** El viejo separa cada suite
  en su grupo de procesos y su JVM (`RUN/process/ProcessGroup.java`), pero un alumno que conoce el
  formato podría intentar escribir un resultado falso. Esta spec conserva el diseño viejo y no lo
  vuelve a evaluar; queda para la revisión de seguridad del worker.
- **Sin gVisor ni seccomp propio.** El viejo usaba el perfil por defecto de Docker (no hay `runsc`,
  `seccomp` ni AppArmor en `services/sandbox`). Se conserva; ver huecos.
- **El candado de la cola serializa encolar y repartir.** Con pocos pedidos por segundo no se nota;
  se mide en T5 con 100 encolados y 4 workers.
- **Copiar 10 MiB por el monolito.** Es en flujo y sin transacción; dos workers bajando a la vez
  ocupan dos hilos de Tomcat el tiempo de la copia.
- **Un trabajo que el worker no puede correr nunca** (perfil sin imagen en ningún worker) queda en
  cola para siempre y ocupa cupo. El administrador lo ve en `GET /jobs`; un vencimiento de cola queda
  para cuando haga falta.
- **La prueba hostil necesita Linux con cgroup v2.** En Windows sirve Docker Desktop (motor Linux):
  el viejo lo verificó (`services/sandbox/COMMANDS.md:116`).

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| Frontera: `grading` es la cola, el reparto, los perfiles, el resultado crudo y el worker; `practical` decide cuándo corregir, qué pruebas, el Git y la nota | `PLAN.md` §5 da a `grading` "solo el coordinador (`api`) de sandbox" y a `practical` "autoría, Git, corrección"; así `grading` no depende de `practical` ni de `challenges` | Que `grading` conozca desafíos e intentos, como la `api` vieja (`sbx/executions/domain/ChallengeRef.java`) |
| Los archivos se piden a quien encoló por un puerto invertido (`GradingSources`) y pasan sin guardarse | Los tokens de GitHub son de `practical`; guardar 20 MiB por trabajo en la base no hace falta con referencias inmutables. El viejo los guardaba (`sbx-mig/V13__create_grading_job_table.sql:88-89`) | Guardar los tar en la base; que `practical` los mande al encolar |
| El worker pide trabajo (pull) a una API del monolito; desaparecen GitHub Actions, Jenkins, sus destinos y sus tokens | Es lo más simple que es seguro: el código corre en una máquina aparte que no recibe conexiones, sin CI ni broker. El viejo despachaba un workflow (`GitHubActionsHttp.java:66-77`) | Conservar el despacho a CI; Docker en la máquina del monolito; una cola de mensajes |
| La cola es PostgreSQL, con una entrada global y un candado de una fila | El worker sirve a toda la instalación; contar cupos y repartir sin carreras pide un bloqueo, y sin SQL nativo no hay `SKIP LOCKED` ni candados consultivos | Repartir recorriendo organización por organización; un broker |
| El worker se autentica con una credencial de la instalación y cada trabajo con un lease al azar guardado como SHA-256 | Reemplaza al OIDC de Actions y al token por job de Jenkins (`sbx/security/agent/`); el lease limita lo que se puede hacer a los trabajos pedidos | Un token por job firmado (JWS) como el de Jenkins |
| Rutas del worker `@PublicEndpoint` y un `HandlerInterceptor` por prefijo que revisa credencial y lease | No hay sesión de persona; un interceptor por prefijo no se puede olvidar en una ruta nueva (`AGENTS.md` n.º 7) | Revisar en cada controller |
| Lease: tiempo del trabajo más 150 s; vencido una vez vuelve a la cola, la segunda queda `INFRA_FAILED` | 30 s del worker (`RunnerContainer.java:32-34`) y 120 como el vigía viejo (`sbx-props:120-121`); el viejo también reintentaba una vez (a la otra CI, `sbx-mig/V34`) | Reintentos sin tope; ninguno |
| Perfiles fijos en el código, con los límites del viejo; la imagen la elige el worker | Editarlos pide cuentas de plataforma (`grading-perfiles`); que el monolito no mande imágenes evita que un monolito comprometido elija qué corre | Tabla editable como el viejo (`sbx-mig/V21__create_grading_profile_catalog.sql`) |
| El worker no acepta límites mayores que su propio techo | Defensa en profundidad: el monolito no puede pedirle más de lo que la máquina aguanta | Obedecer lo que llega |
| Cupos del viejo: 3 sin terminar por alumno y 100 en la cola | `sbx-props:241`, `:247` | Sin cupo; cupo por organización |
| Un archivo de más de 10 MiB termina el trabajo `REJECTED` con `SOURCE_TOO_LARGE`, sin reintento | Es un problema del código del alumno, no de la infraestructura; el tope es el del viejo (`GitHubProperties.java:29`) | Contarlo como falla de infraestructura y reintentar |
| Un evento `GradingFinished` y la consulta siempre disponible; sin outbox | El oyente de `practical` reconstruye preguntando (`PLAN.md` §11, huecos n.º 5); el resultado no se pierde | Outbox y Kafka como el viejo (`sbx-props:211`); un puerto invertido llamado dentro de la transacción del resultado |
| El monolito no ejecuta procesos ni habla con Docker, comprobado por ArchUnit | Es la frontera de seguridad del plan (§5); el viejo la rompía en `practical` (`LocalRunnerClient.java:14-23`) y la `api` dependía del agente (`api/pom.xml:35-39`) | Confiar en la revisión |
| En local también corre el worker (en Docker Desktop), nunca un corredor sin aislamiento | Un solo camino de ejecución; lo que se prueba en local es lo que corre en producción | El corredor local del viejo (`@Profile("!prod")`) |
| SQL, composición, edición de perfiles, retención y estadísticas quedan para specs siguientes | Cada una depende de otra spec o de cuentas de plataforma | Migrar `sandbox` entero |
| Permisos nuevos `grading.*` (dos) | El módulo nuevo es `grading` (como la n.º 4); los doce del viejo eran para pantallas que no entran | Conservar `sandbox.*` |
| Los perfiles los ven administrador, gestor y docente; la cola de la organización, solo el administrador | Quien arma un desafío práctico elige perfil; el docente ve sus resultados en `practical`. El viejo daba los perfiles solo al docente y las ejecuciones al administrador y al docente (`reg:1695-1701`, `:1717-1723`) | Los permisos del viejo tal cual |

## Huecos del plan

1. **Resuelto** (dueño, 2026-12-22): el worker vive en `grader/`, en la raíz del repo, con su propio
   Maven, separado de `backend/` (`PLAN.md` §11 n.º 300). El paso "grader" del gate todavía no está
   pedido: hasta entonces el gate no corre sus tests y cada tarea de T7 entrega su salida. Antes
   decía: el worker no tenía dónde vivir ni paso en el gate, y T7 no empezaba sin esa decisión.
   Las partes de T7 están en `tareas.md`,
   en "Partes de T7".
2. **Hace falta infraestructura que hoy no está**, y no la puede crear esta spec:
   - una máquina (VM) solo para el worker, aparte del monolito y de la base, con Docker Engine 25 o
     más y cgroup v2; entrada cerrada, salida solo al monolito por HTTPS y al registro de imágenes;
   - un registro de imágenes con las cuatro imágenes de los perfiles, publicadas por digest (el
     viejo las publicaba en GHCR, `services/sandbox/grader-agent/Dockerfile:3`);
   - el secreto `AULAQUEST_GRADING_WORKER_TOKEN` (32 bytes al azar o más) en el monolito y en el
     worker.

   **No** hace falta: Docker dentro del despliegue del monolito, una cola de mensajes, Kafka, una
   CI. Es la opción más simple que es segura. Si el dueño prefiere una máquina descartable por
   trabajo (como un runner efímero de CI), el contrato pull no cambia.
3. **Endurecimiento que el viejo no tenía**, recomendado y fuera de esta spec: el runtime gVisor
   (`runsc`) en la máquina del worker y `userns-remap` o Docker sin root. Cualquiera de los dos se
   prueba con los mismos trabajos hostiles.
4. **Las imágenes viejas no sirven tal cual.** Sus digests en las migraciones apuntan a un registro
   anonimizado (`sbx-mig/V21__create_grading_profile_catalog.sql:46`) y los paquetes `target`
   restaurados en `services/sandbox` no están anonimizados (`PLAN.md` §3): se reconstruyen desde las
   fuentes y no se copian sin pasar por la limpieza.
5. **`practical` tiene que implementar `GradingSources`** y un oyente de `GradingFinished` que pueda
   reconstruir con `GradingJobs.findByKey`. Es de su spec; esta deja el contrato fijo.
6. **`platform` no tiene credenciales de máquina.** `grading` arma la suya (`WorkerGate`). Si otro
   módulo necesita un cliente que no es persona, conviene que `platform` lo tenga una sola vez.
7. **El resultado crudo y la salida no se purgan.** En el viejo la retención estaba apagada
   (`sbx-props:163-166`); queda para `grading-retencion`.
8. **La "corrección" que `PLAN.md` §5 pone en `practical`** puede leerse como la ejecución. Esta spec
   la lee como "convertir el resultado en nota": la ejecución es de `grading` y del worker. Conviene
   que §5 lo diga.
9. Alineado con el código de `platform`: el 401 del worker es `ProblemType.UNAUTHENTICATED`
   (`unauthenticated`), que ya existe; no se suma `UNAUTHORIZED`.
10. Alineado con `practical`: el `GradingSources` de prueba usa el `requester` `prueba`. Si usara
    `practical`, el arranque fallaría al llegar el de `practical/T8` (dos con el mismo nombre).

## Diferencias con el sistema viejo y con este plan (anotadas al implementar)

Lo que se hizo distinto de `services/sandbox` (rutas abreviadas como en `spec.md`) o de lo que decía
este plan. Las reglas que se copian enteras no se repiten acá salvo que la spec no las nombrara.

**Reglas puras y perfiles (T2)**

| Qué | Viejo | Nuevo | Por qué |
|---|---|---|---|
| Mínimo de tiempo y memoria del perfil | Cada perfil tiene un mínimo: `java21-junit` 5 s y 256 MB, `java21-spring` 40 s y 320 MB, `node22-vitest` 5 s y 256 MB, `dotnet10-mstest` 20 s y 256 MB (`sbx-mig/V60__add_grading_profile_minimum_limits.sql:5-8`), y un pedido por debajo se rechaza (`sbx/grading/domain/config/GradingLimits.java:57-61`, `:77-81`) | Igual: `GradingProfile` lleva `minTimeoutSeconds` y `minMemoryMb`, y `RequestLimits` rechaza por debajo. **No estaba en la spec**: se copió entera la regla | La spec solo nombraba el máximo; con 64 MB de memoria la JVM de la suite no arranca (`sbx/grading/domain/profile/GradingProfile.java:76-81`) |
| Id de una suite | Letras y dígitos ASCII, `.`, `_` y `-`; empieza con letra o dígito, no termina en punto, hasta 64 (`services/sandbox/runner/src/main/java/ar/edu/utn/frc/tup/p4/runner/suites/SuiteSpec.java:28`, `:34`, `:44`) | Los mismos caracteres y hasta 100 (el largo de la spec); ids repetidos en un resultado, 400 | Lista de lo permitido: el id entra a un `jsonb`, que no guarda `\u0000` |
| Suites por resultado | Hasta 100 en el plan de corrida (`sbx/grading/domain/manifest/GradingManifest.java:43`, `RUN/suites/SuitesFile.java:38`) | Hasta 50 en el resultado, como dice la spec (criterio 13) | Decidido: `practical` arma de 1 a 50 suites, "el tope de suites de un resultado en `grading`" (`docs/specs/practical/spec.md:136`) |
| Motivo de `REJECTED` | — | Obligatorio con `REJECTED` y prohibido con los demás; un código de 1 a 100 `[A-Z0-9_]` (`SOURCE_TOO_LARGE`) | El plan decía "hasta 100"; con un código cerrado no entra texto del alumno |
| Salida con NUL | — | El NUL se saca y una mitad suelta de un par sustituto se cambia por U+FFFD antes de medir y de guardar | PostgreSQL no guarda `\u0000` en `text`; lo que se mide es lo que se guarda (`AGENTS.md` n.º 8) |
| Plan de corrida | Lo arma la `api` vieja (`GradingManifest.java:49`) | Además de ser objeto: sin claves repetidas y sin nada después del objeto | El monolito y el worker leen el mismo JSON: con una clave repetida cada uno podría quedarse con un valor distinto |
| Hash del pedido | `Idempotency-Key` del viejo (`sbx/executions/adapter/controller/ExecutionController.java:179-190`) | SHA-256 de todos los datos con el tiempo y la memoria ya resueltos: pedir sin tiempo o con el de por defecto escrito es el mismo pedido | Lo que corre es lo mismo |

**Datos (T3)**

| Qué | Plan | Nuevo | Por qué |
|---|---|---|---|
| `run_plan` | `jsonb` con `CHECK (octet_length(run_plan::text) <= 262144)` | `text` con `CHECK (octet_length(run_plan) <= 262144)` | `jsonb` reescribe el JSON (espacios después de `:` y `,`, orden de las claves): un plan de 256 KiB compacto puede pasar el tope una vez guardado y la base lo rechaza con 500. `grading` no lee el plan: lo pasa al worker tal como llegó (`AGENTS.md` n.º 8) |
| La entrada de un trabajo que terminó | Se borra ("la entrada existe mientras el trabajo no terminó") | Queda `CLOSED` con el hash del lease con el que se cerró (nulo si terminó por vencimiento) | El resultado repetido (200) y el resultado para un trabajo cerrado por `SOURCE_TOO_LARGE` (409 `grading-job-closed`) llegan sin organización: sin la entrada no se sabe de qué organización es el trabajo. Los cupos cuentan por estado (`QUEUED`; `QUEUED` y `RUNNING` del alumno), no filas |
| Columnas del trabajo | — | Suma `result_hash` (el mismo resultado otra vez es 200, otro es 409), `worker_id` (quién mandó el resultado; el plan lo pide en "Riesgos") y `duration_ms` (lo manda el worker; se mide en T8) | |
| Hashes | `char(64)` | `varchar(64)` | Hibernate valida `char` contra `varchar` y la aplicación no arranca |

**Encolar (T4)**

| Qué | Viejo | Nuevo | Por qué |
|---|---|---|---|
| Qué cuenta el cupo del alumno | Entregas distintas en vuelo (`attempt_id` + `source_sha`) del alumno en su organización, bajo un candado consultivo por alumno; una entrega que ya está en vuelo pasa aunque el alumno esté en el tope (`sbx/executions/adapter/persistence/StudentExecutionLimitPolicyImpl.java:71-82`) | Trabajos `QUEUED` o `RUNNING` del alumno en la organización del hilo, bajo el candado único de la cola. El mismo pedido (misma clave y mismos datos) devuelve el trabajo que ya existe antes de contar, así que repetirlo nunca da 429 | La clave del pedido reemplaza al par `attempt_id` + `source_sha`: quien encola arma una clave por entrega, y la entrega que ya está en vuelo es la misma clave. Dos claves distintas con el mismo código son dos trabajos y cuentan dos |
| Orden de los chequeos | Alumno y después cola (`sbx/executions/adapter/SourceAdmissionGuard.java:68-77`) | Igual, después del repetido: repetido → alumno (429 `grading-busy`, `Retry-After: 60`, `limit` 3) → cola (429 `grading-queue-full`, `Retry-After: 30`) | Los 60 y 30 s son los del viejo (`sbx-props:243`, `:249`) |
| El cupo de la cola | Cuenta solo `QUEUED` (`DefaultQueueDepthPolicy.java:66`) | Igual: las entradas `QUEUED` de toda la instalación | |
| Error de la fuente | — | `GRADING_SOURCE_UNAVAILABLE` (502) se suma en T4 a la sección grading de `ProblemType`, aunque lo usa T5 | T5 no puede tocar `platform`; la tabla "Errores" de este plan no lo nombraba y "Entre módulos" sí pide el 502 |
| La sonda de los tests | Una sonda en `PostgresTestConfiguration` que encola dentro de una transacción de prueba | La sonda es `grading/Cola.java`, en los tests de `grading`, con un `TransactionTemplate`; `PostgresTestConfiguration` solo suma el `GradingSources` de prueba (`FuentesDePrueba`), que además guarda los `GradingFinished` que se publican | Lo que se puede dejar en los tests del módulo no va a la configuración compartida |

**API del worker y vencimiento (T5)**

| Qué | Viejo o plan | Nuevo | Por qué |
|---|---|---|---|
| Cómo se corta una bajada de más de 10 MiB | Plan: "al pasar 10 MiB corta" | El controller copia hasta 10 MiB, marca `SOURCE_TOO_LARGE` y lanza con la respuesta ya empezada como `application/x-tar`. `GlobalExceptionHandler` no puede escribir el problema en ese tipo, la excepción llega a Tomcat y Tomcat cierra la conexión sin terminar el cuerpo. El worker ve una respuesta incompleta de 10 MiB como mucho | El Servlet no tiene una API para cortar a propósito, y `grading` no puede tocar el manejador de errores (`platform`). Cada corte deja en el log un `ERROR` "Excepción no controlada" con la traza, y un `WARN` de Spring. Si alguien cambia el manejador y el corte deja de cortar, falla `WorkerApiIT.un_codigo_de_10_mib_y_un_byte_corta_el_pedido_y_rechaza_el_trabajo` |
| Dónde se revisa el lease | Plan: `WorkerGate` "busca el lease" | `WorkerGate` lo revisa sin bloqueo en toda ruta con `{jobId}`: vigente, o el lease con el que se cerró (para el resultado repetido). Cada operación lo vuelve a revisar con la entrada bloqueada: bajar pide lease vigente; el resultado acepta el vigente o el de cierre | Revisar en la puerta no alcanza para escribir: entre la puerta y la escritura el lease puede vencer o el trabajo puede terminar |
| Devolver a la cola al vencer | El vigía viejo corre cada 60 s con 120 s de margen (`sbx-props:120-121`) | Cada minuto (segundo 30); el vencimiento ya trae los 150 s de margen (T2). Devolver no toma el candado de la cola: un trabajo devuelto puede dejar la cola en más de 100 `QUEUED` un rato | Devolver no es admitir uno nuevo; el plan dice que vencer bloquea solo la entrada y el trabajo |
| Credencial del worker | Plan: "32 caracteres o más" | De 32 a 512 caracteres de un token `Bearer` (`[A-Za-z0-9-._~+/]`, `=` al final); si no, la aplicación no arranca, sin escribir el valor en el log. Solo `Bearer ` exacto: `bearer`, dos espacios o `Basic`, 401 | Lista de lo permitido para algo que viaja en un encabezado; tope para lo que se hashea |
| La propiedad en `local` | Tarea: "en `local`, de una variable" | Solo en `application.yml`: `${AULAQUEST_GRADING_WORKER_TOKEN:}`, sin valor por defecto. `local` la hereda y no la repite | Repetirla en `local` sería la misma línea |
| Cuerpo de pedir trabajo | — | Con el mapper de la aplicación: un campo desconocido se ignora. El del resultado sí lo rechaza, igual que una clave repetida o algo después del objeto | Pedir trabajo no guarda nada del cuerpo; el resultado se guarda y su hash decide 200 o 409 |
| Respuesta del resultado | Plan: "200" | 200 con `{jobId, repeated}` | El worker distingue "guardado" de "ya estaba" sin otro pedido |
| Repartir sin el candado | Tarea: "la carrera da el mismo trabajo a los dos" | Sin el candado y sin bloquear la entrada, el segundo worker no recibe el mismo trabajo: el bloqueo del trabajo y su máquina de estados lo frenan, y recibe 500 en vez de 204 | Lo atrapa `RepartoConcurrenteIT.sueltos_veinte_veces_nunca_reciben_los_dos_el_mismo`, que espera un 200 y un 204 en cada vuelta |

**La regla (T1)**

La decisión "El monolito no ejecuta procesos ni habla con Docker, comprobado por ArchUnit" (en
"Decisiones") se comprueba hasta donde llega `CodingConventionsTest.el_backend_no_ejecuta_codigo`, y no
más. La regla prohíbe en `backend/src/main`: lanzar procesos (`ProcessBuilder`, `Runtime.exec`, el
servlet CGI de Tomcat, `Desktop`), hablar con Docker por su cliente (docker-java, Testcontainers) o por
su socket (`UnixDomainSocketAddress`), compilar o evaluar código dentro de la JVM (`javax.tools`,
`javax.script`, `jdk.jshell`, SpEL), y cargar código nativo (`System.load`, `System.loadLibrary`) o
clases armadas con bytes o bajadas de una URL (`defineClass`, `URLClassLoader`). De `Runtime` solo se
usan `getRuntime`, `availableProcessors`, `freeMemory`, `totalMemory`, `maxMemory` y `version`, y
`Runtime.class` no se usa.

Huecos conocidos, que no se ven sin correr el código: lo que se arma por reflexión o con `MethodHandles`
sin nombrar el tipo en el código (su nombre en un texto, `Class.forName("java.lang.ProcessBuilder")`, o
el `getClass()` de un objeto, que el compilador escribe como `Object.getClass`); una expresión SpEL que
evalúa Spring desde un texto de una anotación (`@Value("#{…}")`, `@PreAuthorize`, la condición de
`@EventListener`) o de la configuración; hablarle a Docker por TCP o por la tubería de Windows, que es
un cliente HTTP o un archivo con la dirección en un texto; y una biblioteca que compila o evalúa código
y que hoy no está en el classpath (Groovy, GraalJS, …), que hay que sumar a la regla si entra.
