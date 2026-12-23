# Grading: cola de corrección y ejecución aislada del código de los alumnos

Primera spec de `grading` (ola C, `docs/remaster/PLAN.md` §7). `grading` es el coordinador de la
corrección automática: recibe de otro módulo un pedido ("corré estas pruebas contra este código"),
lo encola, se lo da a un **worker que corre fuera del monolito**, recibe el resultado y avisa. El
código del alumno nunca corre dentro del proceso del monolito ni en su máquina. Sale de la parte
`api` de `services/sandbox`; el worker sale de `runner` y `grader-agent`, que el plan deja como
proceso aparte (`PLAN.md` §5: "Quedan como proceso aparte: `runner`, `sql-runner` y `grader-agent`
de sandbox, porque ejecutan código de alumnos").

**Frontera con `practical`** (que se escribe aparte y en paralelo). `PLAN.md` §5 le da a `grading`
"solo el coordinador (`api`) de sandbox" y a `practical` "autoría, Git, corrección". Se propone:

| Es de `grading` | Es de `practical` |
|---|---|
| La cola, el reparto al worker, el tiempo de cada trabajo, los reintentos de infraestructura | Cuándo corregir: la entrega del alumno, la prueba del docente, la recorrección |
| Los perfiles de ejecución (lenguaje, CPU, memoria, procesos, tiempo) y sus topes | Qué perfil usa cada desafío y qué pruebas corre |
| La API del worker y su credencial | El repositorio, el commit, la app de GitHub y sus tokens |
| Guardar el resultado crudo (puntos y pruebas por suite, salida truncada) | Convertir el resultado en una nota de 0 a 100 y cerrar el intento en `challenges` |
| El worker (fuera del backend) y el aislamiento del contenedor | — |

`grading` no conoce Git ni desafíos: recibe referencias opacas al código y a las pruebas, y le pide
los archivos a quien encoló por un puerto invertido (`GradingSources`). Es la decisión principal de
la frontera; está en `plan.md`.

Rutas del sistema viejo: `sbx/` es `services/sandbox/api/src/main/java/ar/edu/utn/frc/tup/p4/`,
`sbx-mig/` es `services/sandbox/api/src/main/resources/db/migration/`, `sbx-props` es
`services/sandbox/api/src/main/resources/application.properties`, `GA/` es
`services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/`, `RUN/` es
`services/sandbox/runner/src/main/java/ar/edu/utn/frc/tup/p4/runner/`, `sup` es
`services/sandbox/images/common/supervisor.sh`, `pc/` es
`services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo la corrección automática son cuatro piezas en dos repositorios y dos CI
(contado el 2026-12-19; líneas de `.java` de producción / test):

- `api` (533 archivos, 44.465 / 92.690 líneas, 60 migraciones): recibe la ejecución de `practical`
  por HTTP (`sbx/executions/adapter/controller/ExecutionController.java:156-169`), baja el código de
  GitHub con un token que le da `practical`, lo guarda en la base (`sbx-mig/V13__create_grading_job_table.sql:88-89`) y
  **despacha un job de GitHub Actions o de Jenkins** (`sbx/grading/adapter/github/GitHubActionsHttp.java:66-77`,
  `sbx/grading/adapter/jenkins/JenkinsGrader.java:335-337`). Publica el resultado por outbox y Kafka.
- `grader-agent` (120 archivos, 9.961 / 16.475 líneas): corre **dentro del job de CI**
  (`services/sandbox/grader-agent/Dockerfile:2-3`), pide el trabajo a la `api` autenticado con el
  token OIDC de GitHub Actions o un token por job, y lanza un contenedor Docker por corrida con el
  socket del host (`GA/run/DockerClients.java:28`, `:72-74`).
- `runner` (50 archivos, 6.043 / 8.586 líneas): compila y corre las suites dentro del contenedor.
- `sql-runner` y `sqlops`: corrigen SQL contra H2 con un worker que es el mismo jar de la `api`
  (`sbx-props:345-351`); por eso `api` depende de `grader-agent` (`services/sandbox/api/pom.xml:35-39`)
  y arrastra el cliente de Docker.

Además, `practical` tiene un corredor local que **compila y corre el código del alumno sin
aislamiento** fuera de producción (`pc/engine/runner/LocalRunnerClient.java:14-23`), y el
coordinador arranca apagado (`sbx-props:106`).

El aislamiento del contenedor viejo es bueno y se conserva (ver "Reglas"), pero sus tests no corren
por defecto: son opt-in y piden Linux con cgroup v2 (`services/sandbox/COMMANDS.md:110`).

El backend nuevo no corrige código: sin esto, `practical` no tiene desafíos con nota.

## Qué se quiere lograr

- Otro módulo encola un pedido de corrección dentro de su transacción y recibe un id; el mismo
  pedido otra vez no encola dos.
- Un worker, en una máquina aparte, pide trabajo, baja el código y las pruebas, corre todo en un
  contenedor descartable sin red y con límites, y devuelve el resultado.
- `grading` guarda el resultado, avisa con un evento y lo deja consultar. Un worker que se cae no
  deja trabajos colgados: vuelven a la cola una vez y después fallan.
- El monolito no ejecuta procesos ni habla con Docker, y una regla lo comprueba.
- Cada límite del contenedor tiene una prueba hostil que lo rompe a propósito.

## Fuera de alcance

Specs siguientes de `grading`, en este orden sugerido:

1. `grading-sql`: corrección de SQL contra H2 en un perfil más del worker (`services/sandbox/sql-runner`,
   `sbx/sqlops/`), y con ella las 36 clases `Sql*` repetidas en `practical` (`PLAN.md` §8) dejan de
   hacer falta: la política del SQL vive solo en la imagen.
2. `grading-perfiles`: alta, edición y apagado de perfiles desde la API, con auditoría
   (`sbx-mig/V21__create_grading_profile_catalog.sql`, `reg:1663-1765`). Pide cuentas de plataforma
   (`PLAN.md` §10).
3. `grading-composicion`: desafíos con varios componentes (`sbx-props:131`, `:140-146`).
4. `grading-retencion`: purga del resultado crudo y la salida después de N días (`sbx-props:163-166`).
5. Estadísticas por desafío (`/grading/challenges/statistics`): van a `reporting` o a `practical`.

Son de `practical`: la prueba del docente (`dry-run`), la recorrección, validar la configuración de
un desafío, los tokens de GitHub y la nota. `grading` les da la misma cola.

Desaparecen:

- **El despacho a CI**: GitHub Actions, Jenkins, los destinos de pipeline, la asignación de destino
  por desafío, el redespacho a la otra CI y sus vigías (`sbx-mig/V25`, `V26`, `V34`;
  `sbx/grading/adapter/github/`, `sbx/grading/adapter/jenkins/`). El worker pide trabajo, nadie lo
  lanza.
- El token OIDC de GitHub Actions y el token por job de Jenkins (`sbx/security/agent/`): el worker
  tiene una credencial y cada trabajo un lease.
- Guardar los tarballs en la base (`sbx-mig/V13__create_grading_job_table.sql:88-89`): se piden a quien encoló en el momento.
- Outbox, Kafka y el *claim check* (`sbx-props:211`): un evento después del commit y una consulta.
- El corredor local sin aislamiento de `practical` (`pc/engine/runner/LocalRunnerClient.java:14-23`)
  y sus hermanos (`LocalNodeRunnerClient`, `LocalRegradeRunner`): en local también corre el worker.
- La imagen `java21-pmd` y `java21-checkstyle`, que ningún código de producción usa.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Pedido**

- Lo encola otro módulo por `grading.spi.GradingQueue`, dentro de su transacción, con una clave
  propia (`requestKey`, hasta 100 caracteres): la misma clave con los mismos datos devuelve el mismo
  trabajo; con otros datos, es un error (como el `Idempotency-Key` viejo,
  `sbx/executions/adapter/controller/ExecutionController.java:179-190`).
- Perfil: uno de los cuatro del viejo, con sus límites (`sbx-mig/V21__create_grading_profile_catalog.sql:43-54`, `V45:14-19`,
  `V54:25-30`, `V58:15-20`):

  | Perfil | CPU | Procesos | Tiempo por defecto / máximo | Memoria por defecto / máxima |
  |---|---|---|---|---|
  | `java21-junit` | 2 | 512 | 120 / 120 s | 1.024 / 1.024 MB |
  | `node22-vitest` | 2 | 256 | 60 / 60 s | 512 / 1.024 MB |
  | `java21-spring` | 2 | 512 | 60 / 60 s | 1.024 / 1.024 MB |
  | `dotnet10-mstest` | 1 | 128 | 60 / 60 s | 512 / 1.024 MB |

  El pedido puede bajar el tiempo y la memoria, nunca pasar del máximo. *Cambia:* los perfiles son
  fijos en el código; el viejo los editaba en la base. Por ahora se ofrece solo `java21-junit`, el
  único que va a correr el worker (`PLAN.md` §11 n.º 320); ofrecer otro es cambiar `isOffered`.
- Código y pruebas: dos referencias opacas de hasta 500 caracteres que entiende quien encoló. El
  plan de corrida (qué suites, cuántos puntos) es un JSON opaco de hasta 256 KiB
  (`sbx/grading/domain/manifest/GradingManifest.java:49`) que `grading` solo comprueba que sea un
  objeto JSON.
- **Cupos:** hasta 3 trabajos sin terminar por alumno (`sbx-props:241`) y hasta 100 en la cola de
  toda la instalación (`sbx-props:247`); el que se pasa recibe 429. Un pedido sin alumno (la prueba
  del docente) solo cuenta en la cola.

**Trabajo**

- Estados: `QUEUED` → `RUNNING` → `DONE` o `INFRA_FAILED`. *Cambia:* el viejo tenía seis, con
  `DISPATCHED` y `TIMED_OUT` por la CI (`sbx/executions/domain/GradingJobState.java:36-47`).
- **Reparto:** el worker pide trabajo de los perfiles que sabe correr y recibe el más viejo en cola,
  con un **lease** (un secreto de un solo trabajo) que vence a los segundos de su tiempo más 150: los
  30 de arranque y margen que se da el worker (`GA/run/RunnerContainer.java:32-34`) y 120 como el
  vigía viejo de `RUNNING` (`sbx-props:120-121`). Nunca dos workers con el
  mismo trabajo.
- **Lease vencido:** una tarea cada minuto devuelve a la cola el trabajo cuyo lease venció; la
  segunda vez queda `INFRA_FAILED`. *Cambia:* el viejo redespachaba una vez a la otra CI
  (`sbx-mig/V34`).
- **Archivos:** el worker baja el código y las pruebas con su lease; `grading` se los pide a quien
  encoló (`GradingSources`) y los pasa sin guardarlos, con tope de 10 MiB cada uno
  (`sbx/grading/adapter/github/GitHubProperties.java:29`). Un archivo más grande termina el trabajo
  `DONE` con resultado `REJECTED` y motivo `SOURCE_TOO_LARGE`, sin reintento (no es infraestructura).
- **Resultado:** lo manda el worker con su lease, una vez; repetirlo devuelve lo mismo. Trae el
  resultado (`COMPLETED`, `TIMEOUT`, `MEMORY_LIMIT` o `REJECTED`, como el viejo,
  `sbx/executions/domain/ExecutionStatus.java:6-24`, más `REJECTED` para un archivo que el worker no
  acepta), los puntos y las pruebas por suite (`sbx/executions/domain/SuiteScore.java`) y la salida
  estándar y de error. Topes: 1 MiB el cuerpo (`sbx-props:150`), 50 suites, 64 KiB cada salida
  (`GA/run/RunnerContainer.java:36`), puntos de 0 a 1.000.000 con dos decimales, pruebas aprobadas
  ≤ totales ≤ 100.000.
- Un resultado con el lease de un trabajo que ya se devolvió a la cola y lo tomó otro se rechaza.
- Al terminar (`DONE` o `INFRA_FAILED`) se publica `GradingFinished` después del commit, y el
  trabajo se puede consultar siempre (no se purga en esta spec).

**Worker** (`GA/`, `RUN/`, `sup`; se conserva tal cual salvo donde dice "cambia")

- Corre en una máquina aparte, sin acceso a la base, y solo habla con el monolito por HTTPS.
  *Cambia:* el viejo corría dentro de un job de GitHub Actions o Jenkins.
- Un contenedor Docker **nuevo por trabajo**, que se borra siempre al terminar
  (`GA/run/RunnerContainer.java:145-158`, `:350`), lanzado por el cliente de Docker contra un socket
  local, nunca TCP (`GA/run/DockerClients.java:28`, `:72-74`).
- Imagen solo por digest `@sha256:` (`GA/run/RunnerContainer.java:45`); *cambia:* qué imagen
  corresponde a cada perfil lo dice la configuración del worker, no el pedido ni el monolito.
- Límites del contenedor (`GA/run/RunnerSpec.java:120-139`):
  - **Red:** ninguna (`NetworkMode("none")`, `:123`).
  - **Sistema de archivos:** raíz de solo lectura (`:124`); `/work` en tmpfs de 64 MiB con
    `noexec,nosuid,nodev` (`:42-44`, `:125`); ningún archivo de más de 32 MiB (`fsize`, `:63`, `:137`).
  - **Memoria:** la del perfil, sin swap (`:126-128`).
  - **CPU:** la del perfil (`NanoCPUs`, `:129`).
  - **Procesos:** el tope del perfil (`PidsLimit`, `:130`).
  - **Privilegios:** usuario 1000 (`:46`), sin capacidades (`CapDrop ALL`, `:131`),
    `no-new-privileges` (`:132`), sin `privileged` (`:133`), con `init` (`:135`).
  - **Tiempo:** el del perfil más 20 s de arranque y 10 de margen; al vencer, el worker mata el
    contenedor y el resultado es `TIMEOUT` (`GA/run/RunnerContainer.java:32-34`, `:248-252`). Adentro,
    cada suite corre en su grupo de procesos y se mata el grupo entero (`RUN/process/ProcessGroup.java:91-93`,
    `:158-167`); en los perfiles supervisados, un tope fijo de 55 s (`sup:532`).
  - **Salida:** 64 KiB por flujo como evidencia (`GA/run/RunnerContainer.java:36`); el registro del
    contenedor, hasta 8 MiB (`GA/run/RunnerSpec.java:61`).
  - **Entorno:** vacío salvo `SUITE_HEAP_MB`; la credencial del worker nunca entra al contenedor
    (`services/sandbox/grader-agent/Dockerfile:8-12`).
- Archivos que no se aceptan, antes de correr nada (`GA/run/SourceArchive.java:36-44`): más de 5.000
  entradas, más de 50 MiB en total o 10 MiB en uno, más de 32 niveles, nombres de más de 256 bytes,
  entradas con `..` (`RUN/workspace/ArchiveEntryName.java:66-67`) y enlaces que salen de la carpeta.
- *Cambia:* el worker no acepta un pedido con límites mayores que el techo de su propia
  configuración, aunque se lo pida el monolito.

**Quién puede qué** (catálogo viejo `reg:1663-1765`)

En el viejo, encolar era de `practical` con un permiso de servicio (`sandbox.executions.use`,
`reg:1669`); el agente se autenticaba por OIDC o por un token por job; el personal tenía doce
permisos (`reg:1681-1765`): los perfiles los veía el docente (`:1717-1723`) y las ejecuciones el
administrador y el docente (`:1695-1701`). *Cambia:* los perfiles los ven también el gestor y el
administrador, y la cola cruda solo el administrador (el docente ve la nota en `practical`).

| Acción | Quién |
|---|---|
| Encolar, consultar un trabajo | otro módulo, por `grading.spi` (sin HTTP) |
| Pedir trabajo, bajar archivos, mandar el resultado | el worker, con la credencial de la instalación y el lease del trabajo |
| Ver los perfiles | administrador, gestor y docente |
| Ver la cola y los trabajos de la organización | administrador |

## Criterios de aceptación

**Encolar**

1. Dado un pedido válido de un alumno, cuando otro módulo lo encola, entonces queda un trabajo
   `QUEUED` con id; con la misma clave y los mismos datos, devuelve el mismo trabajo con `repeated`
   y no hay dos.
2. Dada la misma clave con otros datos, entonces recibe 409 `grading-request-mismatch` y nada
   cambia.
3. Dado un perfil desconocido, un tiempo o una memoria por encima del máximo del perfil, una
   referencia de 501 caracteres, una clave de 101, o un plan de corrida que no es un objeto JSON o
   pasa de 256 KiB, entonces `IllegalArgumentException` y nada queda. Con 500, 100, el máximo y
   256 KiB, pasa.
4. Dado un alumno con 3 trabajos sin terminar, cuando encola el cuarto, entonces recibe 429
   `grading-busy`; con 100 trabajos en cola en la instalación, 429 `grading-queue-full`.
5. Dados dos pedidos del mismo alumno que llegan a la vez cuando tiene 2 sin terminar, entonces
   entra uno solo y el otro recibe 429.
6. Fuera de una transacción, encolar lanza `IllegalTransactionStateException`; si la transacción de
   quien encola se deshace, no queda trabajo.

**Worker**

7. Dado un pedido al API del worker sin credencial, con una equivocada o con la credencial sin
   configurar en el monolito, entonces recibe 401 y no se entrega ningún trabajo.
8. Dado un trabajo en cola, cuando el worker pide trabajo de ese perfil, entonces recibe el más viejo
   con su lease, su perfil, sus límites y su plan de corrida, sin el alumno ni la organización, y el
   trabajo pasa a `RUNNING`; sin trabajo de sus perfiles, 204.
9. Dados dos workers que piden trabajo a la vez con un solo trabajo en cola, entonces uno lo recibe y
   el otro recibe 204.
10. Dado un lease equivocado, de otro trabajo o vencido, cuando el worker baja el código o manda el
    resultado, entonces recibe 404 y no ve nada.
11. Dado un código de 10 MiB y un byte en `GradingSources`, cuando el worker lo baja, entonces el
    pedido se corta, el trabajo queda `DONE` con `REJECTED` y `SOURCE_TOO_LARGE`, y se publica
    `GradingFinished`. Con 10 MiB justos, baja entero.
12. Dado un resultado válido, cuando el worker lo manda, entonces el trabajo queda `DONE` con el
    resultado, las suites y la salida, y se publica un `GradingFinished`; mandarlo otra vez devuelve
    200 sin cambios ni otro evento.
13. Dado un resultado de más de 1 MiB, con 51 suites, una salida de más de 64 KiB, más pruebas
    aprobadas que totales, puntos negativos o más puntos que el máximo, entonces recibe 400 (413 el
    de más de 1 MiB) y el trabajo sigue `RUNNING`.
14. Dado un trabajo `RUNNING` cuyo lease vence (con la hora fija del test), cuando corre la tarea,
    entonces vuelve a `QUEUED` y otro worker lo puede tomar; el resultado del primero con su lease
    viejo recibe 404. La segunda vez que vence, queda `INFRA_FAILED` y se publica `GradingFinished`.
15. Dado un resultado `TIMEOUT` o `MEMORY_LIMIT` con puntos parciales, entonces se guarda con sus
    puntos.

**Consulta, permisos y aislamiento**

16. Dado un trabajo, cuando su módulo lo consulta por `GradingJobs.find`, entonces ve su estado y su
    resultado; desde otra organización, vacío.
17. Dado un administrador, cuando lista los trabajos de su organización por estado, entonces los ve
    paginados (hasta 100); un docente recibe 403. Los perfiles los ven administrador, gestor y
    docente; un alumno recibe 403.
18. Dadas dos organizaciones, cuando el administrador de una lista trabajos, entonces no ve los de la
    otra.

**El monolito no ejecuta código**

19. Dada cualquier clase de `backend/src/main` que use `ProcessBuilder`, `Runtime.exec`, el cliente
    de Docker (`com.github.dockerjava`) o Testcontainers, entonces el test de arquitectura falla; la
    regla tiene su propio test con cada una de esas formas.

**Aislamiento del worker** (cada uno con un trabajo hostil que el worker corre de verdad en Docker)

20. **Red:** dado un código que abre una conexión TCP a una IP pública, a la IP del host y resuelve
    un nombre, entonces las tres fallan dentro del contenedor y el trabajo termina `COMPLETED` con
    la prueba desaprobada.
21. **Memoria:** dado un código que reserva más memoria que el perfil, entonces el resultado es
    `MEMORY_LIMIT` y el worker sigue andando.
22. **CPU y tiempo:** dado un bucle infinito, entonces el resultado es `TIMEOUT` antes del tiempo del
    perfil más 30 s, y después no queda ningún contenedor ni proceso del trabajo.
23. **Procesos:** dada una bomba de procesos, entonces no pasa del tope del perfil, termina en
    `TIMEOUT` o `COMPLETED` dentro del tiempo y la máquina del worker sigue respondiendo.
24. **Sistema de archivos:** dado un código que escribe en `/`, en `/etc` o fuera de `/work`, entonces
    falla por solo lectura; uno que llena `/work`, falla al pasar 64 MiB; uno que escribe un archivo
    de 33 MiB, falla al pasar 32 MiB; un binario copiado a `/work` no se puede ejecutar.
25. **Privilegios:** dado un código que lee su usuario, sus capacidades y `NoNewPrivs`, entonces ve
    usuario 1000, `CapEff` en cero y `NoNewPrivs: 1`.
26. **Salida:** dado un código que escribe 10 MiB en la salida estándar, entonces la evidencia trae
    64 KiB y el registro del contenedor no pasa de 8 MiB.
27. **Archivos:** dado un archivo de código con una entrada `../x`, con 5.001 entradas, con un archivo
    de más de 10 MiB, con 33 niveles o con un enlace a `/etc/passwd`, entonces el worker no corre nada
    y manda `REJECTED` con el motivo.
28. **Entorno:** dado un código que lista sus variables de entorno, entonces no ve la credencial del
    worker ni nada más que `SUITE_HEAP_MB`.
    Con la imagen `java21-junit`, en el entorno del contenedor están además las variables que ponen la imagen y Docker
    (`HOME`, `HOSTNAME`, `PATH`, `JAVA_HOME`, `JAVA_VERSION`, `LANG`, `LANGUAGE`, `LC_ALL`), ninguna secreta; la suite
    del alumno arranca sin ninguna.
29. **Imagen y techo:** dado un perfil configurado en el worker con una imagen sin digest, entonces el
    worker no arranca; dado un trabajo con más memoria que el techo local del perfil, el worker lo
    devuelve `REJECTED` sin correrlo.

## Cambio de alcance del worker (dueño, 2026-12-22)

El corredor del sistema viejo no se porta: se escribe uno mínimo y solo para `java21-junit`. Node, Spring, .NET
y el modo supervisado quedan para después, cuando un curso los necesite. Los criterios 20 a 29 no cambian:
mientras tanto, del 20 al 28 se cumplen solo para Java y el 29 para cualquier perfil (`tareas.md`, "Partes de T7").

## Dudas abiertas

- **Cómo entra el worker al gate**: el paso "grader" todavía no está pedido (`plan.md`, huecos n.º 1).
- Lo demás está tomado por la opción más conservadora; está en `plan.md`, "Decisiones para
  `PLAN.md` §11".
