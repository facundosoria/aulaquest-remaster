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
- El worker (el proceso que corre el código en Docker) todavía no está: es `grading/T7`, que espera la
  decisión del dueño sobre `grader/` y su paso en el gate.
