# Corrección automática (cola de corrección y API del worker)

Otro módulo encola la corrección de un código; un worker externo la pide, baja el código y las pruebas, las
corre en un contenedor aislado y manda el resultado; el módulo que encoló se entera por un evento o
consultando. El backend no ejecuta código: lo comprueba `CodingConventionsTest.el_backend_no_ejecuta_codigo`,
con los huecos que dice "Cuidados".

## Partes

- **Encolar** (solo entre módulos, `grading.spi.GradingQueue.submit`, dentro de la transacción de quien
  encola): un pedido con su clave, el alumno (puede ir vacío), el perfil, el tiempo y la memoria (vacíos
  toman los del perfil), las referencias al código y a las pruebas, y el plan de corrida (un objeto JSON de
  hasta 256 KiB). La misma clave con los mismos datos devuelve el mismo trabajo (`repeated`); con otros,
  409 `grading-request-mismatch`. Cupos: 3 trabajos sin terminar por alumno en la organización (429
  `grading-busy`, `Retry-After: 60`) y 100 en cola en toda la instalación (429 `grading-queue-full`,
  `Retry-After: 30`).
- **Consultar** (`grading.spi.GradingJobs.find` y `findByKey`): el trabajo de la organización del hilo con su
  estado y su resultado (suites, salida, motivo). El evento `GradingFinished` (`grading.spi.event`, después del
  commit) sale una sola vez, al quedar `DONE` o `INFRA_FAILED`.
- **Perfiles** (`GET /api/v1/grading/profiles`): los que se ofrecen, por ahora solo `java21-junit`
  (`node22-vitest`, `java21-spring` y `dotnet10-mstest` existen y no se ofrecen), con CPU, procesos, y tiempo y memoria mínimos, por defecto y máximos.
- **Trabajos de la organización** (`GET /api/v1/grading/jobs?status=&page=&size=`): los más nuevos primero,
  páginas de hasta 100; sin la salida ni las suites.
- **API del worker** (`/api/v1/grading/worker`, con `Authorization: Bearer <credencial>`):
  - `POST /claims` con `{workerId, profiles}` → 200 con `{jobId, lease, leaseExpiresAt, profile, limits,
    runPlan}`, o 204 si no hay trabajo de esos perfiles. El trabajo pasa a `RUNNING`.
  - `GET /jobs/{jobId}/source` y `/tests` con `X-Grading-Lease` → el tar, en flujo, hasta 10 MiB. Si pasa, el
    pedido se corta y el trabajo queda `DONE`, `REJECTED`, `SOURCE_TOO_LARGE`. Si quien encoló no lo da, 502.
  - `POST /jobs/{jobId}/result` con `X-Grading-Lease` y `{outcome, reason?, suites, stdout?, stderr?,
    durationMs}` (hasta 1 MiB) → 200 `{jobId, repeated}`. El mismo resultado otra vez, 200 con `repeated`;
    otro, 409 `grading-job-closed`.
- **Vencimiento del lease** (cada minuto, en el segundo 30): un trabajo tomado cuyo lease pasó (tiempo del
  trabajo + 150 s) vuelve a la cola una vez; la segunda queda `INFRA_FAILED`.

## Cómo se llega

Solo backend.

| Quién | Qué puede |
|---|---|
| Otro módulo (`practical`, todavía no existe) | Encolar y consultar por `grading.spi`, sin HTTP |
| El worker, con la credencial de la instalación | El API del worker; de un trabajo, solo con su lease |
| Administrador | Perfiles (`grading.profiles.read`) y trabajos de su organización (`grading.jobs.read-all`) |
| Gestor y docente | Perfiles |
| Alumno | Nada (403) |

La credencial del worker sale de `AULAQUEST_GRADING_WORKER_TOKEN` (de 32 a 512 caracteres de un token `Bearer`).
Sin la variable, el API del worker responde 401 a todo; con una que no sirve, la aplicación no arranca.

Código: `backend/.../grading`:
- `api`: `WorkerController`, `GradingController`;
- `application`: `GradingQueueService`, `WorkerService`, `LeaseExpirySweep`, `GradingStaffService`,
  `GradingAccess` (los permisos), `WorkerCredential`, `SourcesDirectory`;
- `infrastructure`: `WorkerGate` (la puerta del API del worker), `LeaseExpiryJob`;
- las reglas en `domain/rules` (`RequestLimits`, `ResultLimits`, `ClaimLimits`, `Lease`, `BoundedCopy`);
- la migración `db/migration/grading`.

## Cómo se prueba

Con la app en `local` y la credencial en la variable:

```
export AULAQUEST_GRADING_WORKER_TOKEN=<una credencial inventada de 32 caracteres o más>
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
curl -i -X POST -H 'Content-Type: application/json' -d '{"workerId":"w1","profiles":["java21-junit"]}' http://localhost:8080/api/v1/grading/worker/claims
curl -i -X POST -H "Authorization: Bearer $AULAQUEST_GRADING_WORKER_TOKEN" -H 'Content-Type: application/json' \
  -d '{"workerId":"w1","profiles":["java21-junit"]}' http://localhost:8080/api/v1/grading/worker/claims
curl -b admin.jar http://localhost:8080/api/v1/grading/profiles
curl -b admin.jar 'http://localhost:8080/api/v1/grading/jobs?status=QUEUED'
```

Hasta que exista `practical` no hay quién encole en `local`: la cola está vacía y pedir trabajo da 204. El
recorrido entero (encolar, pedir, bajar, mandar, vencer) lo hacen los tests de integración, con un
`GradingSources` de prueba (`FuentesDePrueba`, `requester` `prueba`) y un worker por HTTP
(`grading/Trabajador.java`): `EncolarIT`, `CuposIT`, `WorkerApiIT`, `RepartoConcurrenteIT`, `LeaseIT`,
`ConsultaGradingIT` y `AislamientoGradingIT` (`./mvnw verify -Dmodulo=grading`).

## Qué prueba que funciona

- Sin credencial, 401 `unauthenticated`; con la credencial y la cola vacía, 204.
- Con un trabajo en cola, pedir trabajo devuelve el lease (43 caracteres) y el trabajo queda `RUNNING` en
  `GET /jobs?status=RUNNING`, con `attempts` 1. En `grading_queue_entry` queda el SHA-256 del lease, no el
  lease.
- Mandar un resultado deja el trabajo `DONE` con `outcome`, y `GradingJobs.find` devuelve las suites con los
  puntos en dos decimales y la salida sin NUL.

## Cuidados

- La cola es una para toda la instalación (`grading_queue_entry`, global); el trabajo es de su organización
  (`grading_job`). Encolar y repartir toman el candado de la cola (`grading_queue_lock`); mandar el resultado
  y vencer, la entrada y el trabajo. Orden: candado, entrada, trabajo.
- Una bajada de más de 10 MiB se corta cerrando la conexión: el log muestra un `ERROR` "Excepción no
  controlada" con la traza, y es lo esperado (`docs/specs/grading/plan.md`, "API del worker y vencimiento
  (T5)").
- La entrada de un trabajo terminado queda `CLOSED` con el hash del lease con el que se cerró: con eso el
  resultado repetido es 200 y otro es 409.
- Un trabajo de un perfil que ningún worker corre queda en cola para siempre y ocupa cupo; el administrador lo
  ve en `GET /jobs?status=QUEUED`.
- La regla prohíbe en `backend/src/main`: lanzar procesos (`ProcessBuilder`, `Runtime.exec`, el servlet
  CGI de Tomcat, `Desktop`), hablar con Docker por su cliente (docker-java, Testcontainers) o por su
  socket (`UnixDomainSocketAddress`), compilar o evaluar código dentro de la JVM (`javax.tools`,
  `javax.script`, `jdk.jshell`, SpEL), y cargar código nativo (`System.load`, `System.loadLibrary`) o
  clases armadas con bytes o bajadas de una URL (`defineClass`, `URLClassLoader`). De `Runtime` solo se
  usan `getRuntime`, `availableProcessors`, `freeMemory`, `totalMemory`, `maxMemory` y `version`, y
  `Runtime.class` no se usa. Huecos conocidos, que no se ven sin correr el código: lo que se arma por
  reflexión o con `MethodHandles` sin nombrar el tipo en el código (su nombre en un texto,
  `Class.forName("java.lang.ProcessBuilder")`, o el `getClass()` de un objeto, que el compilador escribe
  como `Object.getClass`); una expresión SpEL que evalúa Spring desde un texto de una anotación
  (`@Value("#{…}")`, `@PreAuthorize`, la condición de `@EventListener`) o de la configuración; hablarle a
  Docker por TCP o por la tubería de Windows, que es un cliente HTTP o un archivo con la dirección en un
  texto; y una biblioteca que compila o evalúa código y que hoy no está en el classpath (Groovy, GraalJS,
  …), que hay que sumar a la regla si entra.

## El worker (`grader/`)

Un proceso Java aparte, en una máquina solo para él, con Docker. Cada uno de sus 2 lugares pide un trabajo, lo
revisa contra su techo, baja el código y las pruebas, arma el proyecto, lo corre en un contenedor nuevo sin red
y manda el resultado. **Todavía no corre nada en serio**: el corredor de Java (`grading/T7e`) y la lectura de sus
resultados (`T7f`) están, sin enchufar; la imagen está en
`grader/images/java21-junit` (`T7g`, n.º 520); falta lo de "Antes de habilitar el worker"; hasta
entonces comprueba la máquina, barre y sale sin pedir trabajos.

El corredor (`runner`, con `worker.JavaCorridor` del lado del worker) compila todo el `.java` del proyecto y corre
cada suite del plan con la consola de JUnit 5 en su JVM, con su tiempo. Un selector es el nombre completo de una
clase de las pruebas. Al contenedor entran solo `.java`; las fuentes de las pruebas se borran apenas compila. Los
informes salen al final por la salida estándar (`PLAN.md` §11 n.º 392): una corrida vale solo si trae una línea
por cada suite del plan. `worker.JavaResults` lee ese bloque y `worker.JunitReport` cada informe (n.º 480 a 483):
puntos en proporción a las pruebas aprobadas; lo incompleto es `REJECTED` `INCOMPLETE_OUTPUT`, sin puntos.
Una suite con un contenedor de pruebas fallido, abortado o salteado vale 0 (`runner.ConsoleSummary`, n.º 486); menos
pruebas sin que nada falle no se detecta todavía (n.º 487).
Lo que imprimen las pruebas sale por la de error. La falta de memoria la anota el corredor
(n.º 398). Una clase del alumno que tape en las pruebas un nombre de Java o de JUnit no corre nada
(`SHADOWS_TEST_NAME`, `runner.Shadows`, n.º 399), y una que se llame como un paquete de Java o de JUnit, tampoco
(`FORBIDDEN_PACKAGE`, `runner.Reserved`, n.º 400). Que el alumno pueda falsear su informe desde la JVM de las pruebas
es un riesgo abierto (n.º 401): el docente, si su dominio usa un nombre así, importa la clase por
su nombre. Se prueba con `cd grader && ./mvnw verify -Pdocker` (`CorredorIT`; la primera vez baja `eclipse-temurin` 21 y
la consola de Maven Central).

- Lo del trabajo (sobre el techo, plan o archivo que no se aceptan) vuelve como `REJECTED`. Lo de la máquina o la
  red no manda nada: vence el lease y el monolito lo reparte otra vez; la segunda queda `INFRA_FAILED`.
- Después de una falla, o de un 404 o 409, espera 1 s que se duplica hasta 60. Antes de pedir (y al arrancar)
  comprueba Docker, la imagen, las CPU (`max-cpus`) y que la carpeta de trabajo exista, se pueda escribir y tenga
  256 MiB libres. No comprueba que Docker pueda montarla: el servicio no puede usar `PrivateTmp=true`.
- Sus contenedores llevan `com.aulaquest.grader.worker=<worker.id>`: barre solo esos, al arrancar y cada minuto,
  también los que siguen corriendo. El que no se puede borrar se avisa y se reintenta. **Dos workers en una máquina necesitan `worker.id` distintos.**
- Carpetas de trabajo en `<java.io.tmpdir>/aulaquest-grader-<worker.id>-jobs`; se borran al terminar y al arrancar,
  sin seguir enlaces ni junturas. Si alguien borra la carpeta, no pide trabajo hasta reiniciar.
- Al apagarse (SIGTERM) deja de pedir, espera 60 s y corta lo que siga, sin resultado. Con Docker colgado tarda a
  lo sumo 140 s.
- **Si el proceso muere de golpe, sus contenedores siguen corriendo sin plazo hasta que arranca otra vez**: el
  servicio se tiene que reiniciar solo.

### Empaquetar y arrancar

```
cd grader && ./mvnw package      # target/aulaquest-grader-<versión>.jar y target/lib/, que van juntos
export AULAQUEST_GRADING_WORKER_TOKEN=<la misma que la del monolito>
java -Xmx512m -jar aulaquest-grader-<versión>.jar grader.properties
```

`grader.properties`:

```
monolith.url=https://aulaquest.example
worker.id=grader-1
profile.java21-junit.image=registry.example/runner-java21@sha256:<64 hexadecimales>
profile.java21-junit.max-cpus=2
profile.java21-junit.max-pids=512
profile.java21-junit.max-memory-mb=1024
profile.java21-junit.max-timeout-seconds=120
```

Pide Linux o Docker Desktop con contenedores de Linux, cgroup v2, Docker 25 o más, la imagen ya bajada y el
socket local (`DOCKER_HOST` solo `unix://` o `npipe://`). Como servicio: `Restart=always`, `RestartSec=10`,
`TimeoutStopSec=150` y una carpeta temporal que no se borre entre reinicios. Pruebas: `./mvnw test` (sin Docker)
y `./mvnw verify -Pdocker`.

Código: `grader/src/main/java/com/aulaquest/grader`: `worker` (`Worker`, `JobCycle`, `WorkFolders`; `Corridor` es
donde se enchufa el corredor), `container`, `archive`, `client`, `config`, `runner` (lo que va dentro del contenedor).
