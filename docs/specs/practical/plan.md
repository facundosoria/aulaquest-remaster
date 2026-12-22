# Plan: desafíos prácticos con repositorio Git y corrección automática

Tamaño de partida (`services/practical-challenge`, contado el 2026-12-19): 2.611 archivos y 270.963
líneas de producción, 1.515 archivos y 293.389 líneas de test, 209 migraciones. De todo eso, esta spec
toma la conexión con GitHub de la organización (que estaba en `services/backoffice`), el contenido de
un desafío práctico, el espacio de trabajo por intento, la entrega, la corrección por `grading` y la
nota. Rutas abreviadas como en `spec.md` (`pc/`, `bo/`, `bo-mig/`, `bo-props`, `sbx/`, `usr/`, `ec/`,
`reg`).

## Enfoque

- **Un enchufe de `challenges` y un cliente de `grading`.** `practical` implementa
  `challenges.spi.ChallengeContent` para `PRACTICAL` y `grading.spi.GradingSources` para el requester
  `practical`; usa `grading.spi.GradingQueue` y `GradingJobs`. Ni `challenges` ni `grading` dependen de
  `practical`: sin ciclos.
- **La corrección es asíncrona y `challenges` no lo sabía.** `ChallengeContent.grade` devuelve la nota
  en el momento, dentro de la transacción de la entrega (`docs/specs/challenges/plan.md`, Riesgos: "Un
  contenido que tarde (el práctico…) va a necesitar otra forma"). Se propone el cambio más chico que lo
  resuelve sin que `challenges` conozca a `grading` (abajo, "Cambios en `challenges`"): el contenido
  puede contestar "todavía no" al entregar, el intento queda abierto en corrección, y el contenido
  avisa cuando la nota está con `challenges.spi.AttemptCompletion`. La entrega sigue siendo la única
  puerta de `challenges`, y la nota, la vida y las monedas se siguen decidiendo juntas.
- **Ninguna llamada a GitHub dentro de una transacción.** Verificar, crear el repositorio, guardar y
  bajar archivos llaman a GitHub entre dos transacciones cortas: la primera bloquea y comprueba; la
  segunda vuelve a bloquear, comprueba que nada cambió y anota. `notReadyReason`, `freeze`, `prepare`,
  `startGrading` y `grade` (que corren dentro de la transacción de `challenges`) no llaman a GitHub:
  leen lo que ya está anotado.
- **Carreras: bloqueo de fila, en el orden de `challenges`.** Resultado y luego intento (los bloquea
  `challenges`), después el espacio de trabajo (`practical_workspace`) y la entrega
  (`practical_submission`). Guardar pide primero `AttemptLocks.lockOpen` y después el espacio; la
  entrega llega con el resultado y el intento ya bloqueados y bloquea el espacio. El oyente de
  `GradingFinished` bloquea solo la entrega, confirma, y recién después llama a `AttemptCompletion` en
  otra transacción: nunca tiene la entrega bloqueada mientras espera a `challenges`.
- **Los secretos, en un solo paquete.** Todo lo que toca GitHub vive en
  `practical.infrastructure.github`: el JWT de la App, la caché de tokens en memoria, el canje del
  `code`, el cliente HTTP (sin redirecciones automáticas, con la lista de hosts) y los errores, que se
  arman solo con el status. El token es un tipo propio (`GitToken`) sin getters públicos para
  serializar y con `toString()` fijo; una regla de ArchUnit impide usarlo fuera de ese paquete (`AGENTS.md`
  n.º 7: un solo punto). El resto de `practical` habla con el puerto `domain.port.GitHost`, que recibe
  y devuelve datos de repositorios, nunca tokens.
- **Rutas con parser y lista de lo permitido** (`AGENTS.md` n.º 7): `domain/rules/WorkspacePath` parte la
  ruta en segmentos y acepta solo `[A-Za-z0-9._-]`, sin `.` ni `..`, con los topes de bytes y niveles; ningún
  segmento termina en punto, es un nombre de dispositivo de Windows ni es `.git`, y `.github` no es el primero.
  `SaveLimits` rechaza además un pedido donde una ruta es la carpeta de otra. Las referencias de `GradingSources` y las claves de
  pedido se leen con un parser de forma fija (`domain/rules/SourceRef`).
- **El evento se puede perder; la nota no.** El oyente de `GradingFinished` es idempotente (bloquea la
  entrega por su clave; si ya no está en cola, no hace nada). Una tarea cada minuto,
  `PracticalGradingSweep`, reconstruye: entregas en cola hace más de 2 minutos cuyo trabajo terminó
  (`GradingJobs.findByKey`) y entregas con nota cuyo intento sigue abierto.
- **La hora viene del `Clock`** de `platform`; las tareas, sin ShedLock (una sola instancia, como las
  n.º 18 y 38 de `PLAN.md` §11).
- **GitHub de prueba.** Los tests de integración usan el adaptador real contra `FakeGitHub`, un
  `HttpServer` de la JDK que levanta la configuración única de tests: imita los endpoints que usa el
  adaptador, emite tokens reconocibles y anota cada pedido de token. No es un mock de un servicio
  propio: es el sistema externo, de mentira.

## Contratos

### API (`/api/v1/practical`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `POST /git/github/connection-requests` | `practical.git.manage` | — | 200 `{installUrl, expiresAt}` |
| `GET /git/github/callback?installation_id=&setup_action=&state=&code=` | `@PublicEndpoint` (lo autoriza el `state` y el `code`) | — | 302 a `{frontend}/o/{slug}/admin/git?result=…` |
| `GET /git/connection` | `practical.git.manage` | — | 200 `ConnectionResponse` |
| `DELETE /git/connection` | `practical.git.manage` | — | 204 |
| `GET /challenges/{challengeId}/content` | `practical.content.read` + papel, o `practical.content.manage-all` | — | 200 `ContentResponse` |
| `PUT /challenges/{challengeId}/content` | `practical.content.write` + papel de escritura, o `manage-all` | `ContentRequest` | 200 `ContentResponse`; 409 si está congelado |
| `POST /challenges/{challengeId}/content/verification` | como el `PUT` | — | 200 `ContentResponse`; 409 `content-invalid` |
| `GET /attempts/{attemptId}/workspace` | `practical.attempts.self` y dueño | — | 200 `WorkspaceResponse` (crea el repositorio la primera vez) |
| `PUT /attempts/{attemptId}/workspace` | `practical.attempts.self` y dueño | `SaveRequest` | 200 `{headSha, savedAt}` |
| `GET /attempts/{attemptId}/submissions` | dueño; o `practical.submissions.read` + papel, o `manage-all` | — | 200 `[SubmissionResponse]` |
| `GET /submissions/{id}/files` | `practical.submissions.read` + papel, o `manage-all` | — | 200 `[FileResponse]` del commit entregado |
| `GET /submissions/{id}/output` | `practical.submissions.read` + papel, o `manage-all` | — | 200 `{stdout, stderr}` (de `GradingJobs.find`, no se copia) |

- `result` del callback: `connected`, `invalid_state`, `not_authorized`, `not_organization`,
  `already_connected`, `account_mismatch`, `failed`. El `slug` sale de `identity.spi.OrganizationDirectory`.
  Sin `state` válido no se sabe la organización: redirige a `{frontend}/git-error`.
- `ConnectionResponse`: `{provider, status, accountLogin, installationId, connectedBy, connectedAt}`;
  `status`: `NONE`, `ACTIVE`, `DISABLED`.
- `ContentRequest`: `{templateRepository: "owner/nombre", profile, timeoutSeconds?, memoryMb?, suites:
  [{id, selectors: [..], timeoutSeconds, points}]}`. Cuerpo de hasta 256 KiB.
- `ContentResponse`: lo anterior más `{challengeId, verifiedMainSha, verifiedTestsSha, verifiedAt,
  frozenMainSha, frozenTestsSha, frozenAt, updatedBy, updatedAt}`.
- `WorkspaceResponse`: `{status, headSha, files: [{path, content?, binary, sizeBytes}]}`; `status`:
  `READY`; si otro pedido lo está creando, 409 `workspace-provisioning` con `Retry-After: 2`.
- `SaveRequest`: `{baseSha, files: [{path, content}], deleted: [path]}`; entre los dos, de 1 a 100
  rutas sin repetir. Cuerpo de hasta 5 MiB.
- `SubmissionResponse`: `{id, number, commitSha, status, requestedBy, score, outcome, reason,
  suitePoints?: [{suiteId, points, earnedPoints}], createdAt, gradedAt}`. `status`: `QUEUED`, `GRADED`,
  `FAILED`; `requestedBy`: `STUDENT`, `EXPIRY`. `suitePoints` al alumno solo con la corrección visible.

### Errores (`practical.spi.PracticalProblem`)

| Tipo | Status | Cuándo |
|---|---|---|
| `git-not-configured` | 503 | La GitHub App no está configurada en la instalación |
| `git-not-connected` | 409 | La organización no tiene una conexión activa |
| `git-account-mismatch` | 409 | Conectar otra cuenta con contenido práctico ya creado |
| `git-unavailable` | 502 | GitHub no responde, tarda más que el tiempo configurado o responde 5xx; sin detalle |
| `content-invalid` | 409 | La verificación falla; el detalle trae el motivo (`NOT_PRIVATE`, `NOT_TEMPLATE`, `NO_TESTS_BRANCH`, `EMPTY_TESTS`, `TEMPLATE_TOO_LARGE`, `NOT_FOUND`) |
| `workspace-conflict` | 409 | Guardar sobre un commit que no es el último |
| `workspace-provisioning` | 409 | Otro pedido está creando el repositorio |
| `workspace-busy` | 429 | 60 guardados en la última hora |

`content-not-ready` y `attempt-closed` son de `challenges`; los cupos de `grading` (`grading-busy`,
`grading-queue-full`) llegan tal cual al entregar. Lo demás usa `VALIDATION_ERROR`, `FORBIDDEN`,
`NOT_FOUND` y `CONFLICT`.

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `practical.git.manage` | administrador | `backoffice.git.write` (`reg:2702-2708`) |
| `practical.content.read` | administrador, gestor, docente (filtrado por papel) | `practical-challenge.challenge.read`, `challenge-authoring.read` (`reg:1897-1903`, `:2103-2109`) |
| `practical.content.write` | administrador, gestor, docente (filtrado por papel de escritura) | `practical-challenge.challenge.write` (`reg:1904-1910`) |
| `practical.content.manage-all` | administrador | — (como `challenges.challenges.manage-all`) |
| `practical.submissions.read` | administrador, gestor, docente (filtrado por papel) | `correction.read`, `workspace.read` (`reg:1925-1931`, `:2066-2072`) |
| `practical.attempts.self` | alumno | `attempt.write`, `workspace.write`, `my-attempt.read`, `my-workspace.read` (`reg:1862-1868`, `:2073-2079`, `:2087-2093`, `:2119-2125`) |

Se declaran con `PermissionGrants`. Una sola clase, `PracticalAccess`, decide con el permiso y el papel
(`courses.spi.CohortMemberships`), con la cohorte del desafío (`challenges.spi.ChallengeDirectory`).

### Cambios en `challenges` (tarea T1, sobre `docs/specs/challenges/plan.md`)

```java
public enum ChallengeKind { THEORETICAL, PRACTICAL }
// ClosedBy { STUDENT, EXPIRY } ya está en challenges.spi (challenges/T2)
public enum GradingStart { READY, PENDING }

public interface ChallengeContent {
    // … lo que ya tiene (kind, notReadyReason, freeze, prepare, grade) …
    /** Al entregar o vencer, con el resultado y el intento bloqueados, antes de grade. READY: grade
     *  ya puede contestar. PENDING: el contenido arrancó la corrección en esta transacción y avisa con
     *  AttemptCompletion. */
    default GradingStart startGrading(UUID attemptId, ClosedBy by) { return GradingStart.READY; }
}

public interface AttemptCompletion {                             // REQUIRES_NEW
    /** Cierra un intento en corrección como lo hubiera cerrado la entrega (closedBy el anotado),
     *  aunque ya haya pasado su hora. Si ya está cerrado, no hace nada. Si no está en corrección,
     *  IllegalStateException. */
    void complete(UUID attemptId);
}
```

- `AttemptCloser`: después de decidir que no se cancela, llama a `startGrading`. `PENDING` → anota
  `grading_requested_at` y `grading_requested_by` en el intento, que sigue `OPEN`; la entrega responde
  200 con `gradingPending: true`. `READY` → sigue como hoy (`grade`, veredicto, recompensas).
- `AttemptLocks.lockOpen` responde `attempt-closed` también para un intento en corrección; la tarea de
  vencimiento no toma intentos en corrección; `AttemptView` y `AttemptResponse` suman
  `gradingPending`. El archivo de la cohorte sigue frenado por un intento abierto, en corrección o no.
- Migración: dos columnas nulas en `challenges_attempt` y un `CHECK` (las dos juntas, y solo con
  `OPEN`).
- El contenido de prueba de `ChallengesTestBeans` suma `PENDING` programable, y un segundo
  contenido de prueba de tipo `PRACTICAL`, igual al de `THEORETICAL` (programable por desafío, preferido
  sobre el real y delega en él para lo que no se programó). Lo usan los tests de `challenges` y
  `ai/T6` (tutor) sin GitHub.
- `theoretical` no cambia: usa el `default`.

### Entre módulos

Implementa `challenges.spi.ChallengeContent` con `kind() = PRACTICAL`:

| Método | Qué hace (sin llamar a GitHub) |
|---|---|
| `notReadyReason(challengeId)` | `GIT_NOT_CONNECTED` sin conexión activa; `NO_CONTENT` sin contenido; `NOT_VERIFIED` si no está verificado o cambió después; vacío si está listo |
| `freeze(challengeId)` | Copia los commits verificados a los congelados; el contenido no se edita más |
| `prepare(attempt)` | Anota el espacio `PENDING` (si ya existe, no hace nada) |
| `startGrading(attemptId, by)` | Bloquea el espacio. Entrega con nota → `READY`. Entrega en cola → `PENDING`. Entrega `FAILED` → otra entrega (hasta 5 por intento) y `PENDING`. Sin entrega: con commits, crea la entrega con el último commit, encola en `grading` y `PENDING`; con el espacio nunca abierto, crea una entrega con 0 (`NOTHING_DELIVERED`) y `READY` |
| `grade(attemptId)` | Devuelve la nota de la entrega con nota |

Implementa `grading.spi.GradingSources` con `requester() = "practical"`:

- Referencias: `src:<entrega>` y `tests:<entrega>` (UUID). `open` corre sin transacción con la
  organización del trabajo en `TenantScope`: busca la entrega, pide un token de lectura del repositorio
  (el del alumno en el commit entregado, o la plantilla en el commit de `tests` congelado), baja el
  `tarball` de GitHub y devuelve el flujo descomprimido (`GZIPInputStream`): el tope de 10 MiB de
  `grading` se cuenta sobre lo descomprimido. Cualquier error, `IOException`.

Encola en `grading.spi.GradingQueue` (dentro de la transacción de la entrega, que es la de
`challenges`): `requester` `practical`, `requestKey` `att:<intento>:s<n>:j<k>` (hasta 56 caracteres),
el alumno, el perfil y los límites del contenido, `src:`/`tests:` y el plan de corrida:

```json
{"schema": 1, "stripComponents": 1,
 "suites": [{"id": "basicos", "selectors": ["CalculadoraTest"], "timeoutSeconds": 30, "points": 30}]}
```

Escucha `grading.spi.event.GradingFinished` (`@TransactionalEventListener(AFTER_COMMIT)`, transacción
nueva), solo con `requester` `practical`:

| Evento | Qué hace | Idempotencia | Si se pierde |
|---|---|---|---|
| `GradingFinished` `DONE` | Bloquea la entrega por la clave; si está en cola con esa clave, lee `GradingJobs.findByKey`, calcula la nota y la anota; confirma y llama a `AttemptCompletion.complete` | Si la entrega ya no está en cola o tiene otra clave, no hace nada; `complete` no hace nada si el intento ya cerró | `PracticalGradingSweep` la encuentra en cola, pregunta a `GradingJobs.findByKey` y hace lo mismo |
| `GradingFinished` `INFRA_FAILED` | Encola otro trabajo con la clave siguiente (`j<k+1>`), hasta 3; al tercero, la entrega queda `FAILED` | Igual | Igual |

`PracticalGradingSweep` corre cada minuto, recorre las organizaciones activas
(`identity.spi.OrganizationDirectory`) y en cada una toma hasta 100 entregas en cola hace más de
2 minutos y hasta 100 con nota cuyo intento sigue abierto (`challenges.spi.AttemptDirectory`), una por
transacción. Un error en una no frena a las demás.

Usa: `challenges.spi` (`ChallengeDirectory`, `AttemptLocks`, `AttemptDirectory`, `AttemptCompletion`),
`grading.spi` (`GradingQueue`, `GradingJobs`, `GradingProfile`), `courses.spi.CohortMemberships`
(papel), `identity.spi.OrganizationDirectory` (la tarea y el `slug` del callback), `platform`
(seguridad, `TenantScope`, `Clock`, `Pages`). No expone `spi` propio ni publica eventos: la nota sale
en `challenges.spi.event.AttemptGraded`.

### GitHub (`domain.port.GitHost`, adaptador en `infrastructure.github`)

Configuración de la instalación (`aulaquest.practical.github.*`): `app-id`, `app-slug`, `client-id`,
`private-key` (de `AULAQUEST_GITHUB_APP_PRIVATE_KEY` o de un archivo con `…_FILE`; PEM PKCS#1 o
PKCS#8), `client-secret` (`AULAQUEST_GITHUB_APP_CLIENT_SECRET`), `api-url`
(`https://api.github.com`), `web-url` (`https://github.com`), `download-hosts`
(`codeload.github.com`), `timeout` (10 s, como `WorkspaceGitProperties.java:43`). Todo vacío: Git
apagado y `git-not-configured`. A medias, o una URL que no es `https` (salvo `localhost` en `local` y en
tests): no arranca. Ninguno de estos valores está en `application.yml`; en `local`, de variables.

La App necesita: permisos de repositorio `contents: write`, `administration: write` y `metadata: read`;
"pedir autorización del usuario durante la instalación", y la URL de callback del monolito.

Además, el permiso de **organización `members: read`**, pendiente de que el dueño la cree: sin él no se puede
comprobar que quien conecta administra la organización y nadie conecta (`PLAN.md` §11 n.º 230). La URL de callback
tiene que ser del mismo host por el que el front llama a la API: la cookie del flujo se la queda ese host
(n.º 232).

| Operación | Token |
|---|---|
| Comprobar la instalación (`GET /app/installations/{id}`) | JWT de la App (RS256, 9 minutos) |
| Canjear el `code`, listar `GET /user/installations` y leer `GET /user/memberships/orgs/{org}` | Token de usuario, en memoria y descartado |
| Leer la plantilla, sus ramas y su árbol; leer el repositorio del alumno | `contents: read`, ese repositorio |
| Crear el repositorio del alumno | `administration: write`, sin repositorios |
| Commit inicial y guardar (blobs, árbol, commit, mover `main` sin forzar) | `contents: write`, ese repositorio |
| `tarball` | `contents: read`, ese repositorio; la redirección, a mano y sin `Authorization` |

### Datos (prefijo `practical_`)

- `practical_git_connection` (`@TenantId`): id, organization_id (único), provider `varchar(20)`
  (`GITHUB`), account_login `varchar(39)`, account_id `bigint` (con el que se compara la cuenta), installation_id `bigint` (único en la instalación), status
  (`ACTIVE`, `DISABLED`), connected_by, connected_at, updated_at.
- `practical_git_install_flow` (`@GlobalEntity`: el callback no tiene organización hasta leer el
  `state`): id, organization_id, state_hash `char(64)` (único), browser_hash `char(64)`, requested_by, expires_at,
  consumed_at, revoked_at.
- `practical_content` (`@TenantId`): id, organization_id, challenge_id (único por organización), template_owner
  `varchar(39)`, template_name `varchar(100)`, profile `varchar(40)`, timeout_seconds y memory_mb
  `int` nulos, suites `jsonb` `CHECK (octet_length(suites::text) <= 262144)`, verified_main_sha,
  verified_tests_sha `char(40)` nulos, verified_at, frozen_main_sha, frozen_tests_sha `char(40)`
  nulos, frozen_at, updated_by, updated_at. `CHECK`: congelado con los dos commits.
- `practical_workspace` (`@TenantId`): id, organization_id, attempt_id (único por organización), challenge_id,
  cohort_id, student_id, status (`PENDING`, `PROVISIONING`, `READY`), repo_owner `varchar(39)`,
  repo_name `varchar(100)`, head_sha `char(40)` nulo, provisioning_started_at, save_window_start,
  save_count `int`, created_at, updated_at.
- `practical_submission` (`@TenantId`): id, organization_id, attempt_id, challenge_id, student_id,
  number `int CHECK (1..5)`, commit_sha `char(40)` nulo (nulo solo en `NOTHING_DELIVERED`),
  request_key `varchar(100)` nulo, job_count `int CHECK (0..3)`, status (`QUEUED`, `GRADED`,
  `FAILED`), requested_by, score `numeric(5,2)` nulo `CHECK (0..100)`, outcome `varchar(20)`, reason
  `varchar(100)`, suite_points `jsonb` nulo, created_at, updated_at, graded_at. Único
  `(organization_id, attempt_id, number)`; único parcial `(organization_id, attempt_id) WHERE status = 'QUEUED'`; único
  `(organization_id, request_key)`; índice `(status, updated_at)` para la tarea. `CHECK`: `GRADED` con
  nota.

Ninguna columna guarda un token, un secreto ni la salida de la corrida (se lee de `grading` al
pedirla). Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): los nombres de GitHub y los
commits son ASCII y caben; las suites se miden en bytes al guardar (256 KiB, con su test en el máximo
con selectores de más de un byte).

## Qué se toca

| Parte | Cambio |
|---|---|
| `practical` (las cinco capas) | Todo lo de esta spec |
| `challenges` (`spi`, `application`, una migración) | Los cambios de "Cambios en `challenges`" (solo T1) |
| `practical.spi.PracticalProblem` | Los ocho tipos de error, en un enum que implementa `ProblemKind` |
| `db/migration/practical` | Una migración con las cinco tablas |
| `architecture/CodingConventionsTest.java` y `architecture/probes` | La regla del token y de JGit, con su test por forma |
| `PracticalTestBeans` (tests de `practical`) y `testsupport/FakeGitHub.java` | El GitHub de prueba y la configuración de la App de los tests (una clave RSA generada al arrancar) |
| `application*.yml` | Las propiedades de la App, sin valores en `application.yml` |
| `docs/mapa-funcionalidades` | Desafíos prácticos (conexión, contenido, espacio, entrega) |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 6 | `ConexionGitIT` contra `FakeGitHub`; `GitHubAppPropertiesTest` (configuración a medias, URL no `https`) |
| 7 | `ContentRequestTest` (bordes, en hangul los selectores) y `ContenidoIT` |
| 8 a 10 | `ContenidoIT` con `FakeGitHub` y la API de `challenges` |
| 11, 13, 16 | `EspacioIT` |
| 12, 18 | `EspacioConcurrenteIT`: dos hilos con un `CountDownLatch`, uno toma el bloqueo y espera |
| 14 | `WorkspacePathTest` y `SaveLimitsTest` (bordes, con caracteres de más de un byte) y un caso por la API en `EspacioIT` |
| 15 | `EspacioIT` con el `Clock` de prueba |
| 17, 19 a 21, 25 | `EntregaIT` con `FakeGitHub` y el `grading` real (el test hace de worker por su API); `ScoreTest` (fórmula y bordes) |
| 22 | `ReconstruccionIT`: el oyente apagado por una sonda; la tarea se llama directo; `EconomyInvariants` al final |
| 23 | `VencimientoPracticoIT` (tarea de `challenges` con el `Clock` de prueba) |
| 24 | `GradingSourcesIT`; `SourceRefTest` |
| 26 | `SecretosGitIT`: recorre el flujo y busca cada token emitido por `FakeGitHub` en todas las tablas `practical_*` (con `JdbcTemplate` en el test), en cada respuesta y en el log capturado |
| 27 a 30 | `GitHubGitHostTest` (unitario, contra un `HttpServer` de la JDK, sin Spring) |
| 31 | `CodingConventionsTest` y su test con una clase de prueba por forma; `GitTokenTest` |
| 32 | `AislamientoPracticoIT` con dos organizaciones |
| 33 | Los tests de `challenges` y `theoretical` siguen verdes; `IntentosIT` suma el caso en corrección |

## Lo que la revisión de T2 a T4 suma a las tareas (2026-12-22)

El detalle está en "Además, de la revisión" de cada tarea en `tareas.md`.

- **T5:** tests con dos transacciones de la conexión y del flujo; el flujo anulado se guarda antes de crear el otro;
  quien pierde la carrera recibe 409 `conflict`; quien conecta administra la cuenta de GitHub (si no se puede
  comprobar con los permisos de la App, se avisa).
- **T6:** test con dos transacciones de la verificación; plantillas con `.github/workflows` en `main`, a comprobar.
- **T7:** tope total de tiempo por guardado; releer `main` si se corta al moverlo; `initialCommit` nunca sobre un
  espacio en uso; salida de `PROVISIONING` de un espacio fallido; 60 guardados en la última hora corrida (cambian las
  columnas `save_window_start` y `save_count` de "Datos").
- **T8:** cómo encontrar las entregas con nota y el intento abierto.
- **T9:** las variables `AULAQUEST_GITHUB_APP_*` en `backend/README.md`.

## Riesgos

- **Depende de un cambio en `challenges.spi`** que no es de esta spec (huecos n.º 1). Sin él, T6 a T9 no
  empiezan; T2 a T5 sí.
- **Límites de la API de GitHub.** Una instalación tiene un cupo de pedidos por hora; un guardado son
  unos cinco pedidos. Con 60 guardados por hora por intento y muchas entregas el mismo día, se puede
  agotar. Se mide en T7 con 50 alumnos de prueba contra `FakeGitHub` (cuántos pedidos) y se anota en
  `PLAN.md` §12; si hace falta, el tope baja.
- **Un intento en corrección frena el archivo de la cohorte** hasta que llegue la nota; si el worker
  no corre nunca, para siempre. El docente lo ve como entrega en cola; la salida es la recorrección
  (`practical-recorreccion`).
- **Repositorios que se acumulan** en la cuenta de GitHub de la organización, uno por intento, hasta
  `practical-limpieza`.
- **El oyente encadena `challenges` y `economy`** después del commit. Si falla, la tarea lo reintenta
  cada minuto; mientras tanto el alumno ve "en corrección".
- **`FakeGitHub` puede divergir de GitHub.** Imita solo lo que usa el adaptador, con las formas de la
  documentación de GitHub. La primera prueba contra una App real (con una organización de prueba, nunca
  la de producción) va en T9 y se anota.
- **Una clave de la App robada** permite pedir tokens de todas las instalaciones de esa App, es decir,
  de todas las organizaciones de esta instalación. Se rota en GitHub y en la variable; por eso nunca
  entra en la base.

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El núcleo es conectar GitHub, el contenido (plantilla, rama `tests`, suites), el espacio de trabajo por intento, la entrega, la corrección por `grading` y la nota | Es el camino mínimo de punta a punta; lo demás depende de otra spec (`ai`, `reporting`, `grading-sql`) o se suma sin cambiar el núcleo | Migrar `practical-challenge` entero |
| **Ningún token de Git se guarda**: la clave privada y el client secret de la App son secretos de la instalación; los tokens de instalación viven en memoria hasta 60 s antes de vencer | Un volcado de la base no da acceso a ningún repositorio. El viejo tampoco los guardaba (`GitHubInstallationTokenProvider.java:297`, `:312`; tabla "sin secretos", `bo-mig/V157__organization_git_integration.sql:36-37`) | Guardar el token de instalación cifrado para compartirlo entre instancias |
| Si un proveedor exige guardar un token, va cifrado con AES-256-GCM, clave de la instalación, organización y proveedor como datos asociados y versión de clave | Es el patrón que ya usaba el viejo para el TOTP (`usr/auth/twofactor/SecretCipher.java:12-25`); se fija ahora para que `practical-git-otros` no lo invente | Decidirlo en esa spec |
| Cada token se pide para un repositorio y el permiso mínimo | El viejo leía con un token sin acotar (`GitHubProviderAdapter.java:1970`) | Un token de instalación para todo |
| No hay endpoint que entregue tokens | En un proceso, `grading` pide los archivos por `GradingSources`; el viejo los entregaba por HTTP (`GitHubInstallationTokenController.java:67-72`) | Conservarlo para el worker |
| Secretos solo de variable o archivo; sin `inline:` ni Vault | `inline:` dejaba la clave en la configuración (`AbstractSecretStore.java:24`) y Vault no estaba implementado (`VaultSecretStore.java:13-21`) | Conservar los tres almacenes |
| El callback de instalación exige, además del `state`, el `code` del usuario y que la instalación esté entre las suyas | El viejo se autorizaba solo con el `state` (`GitIntegrationCallbackController.java:73`): alguien con un flujo propio podía atar la instalación de otra organización si conocía su id | Solo el `state`, como el viejo |
| Pedir otro flujo de conexión anula el pendiente | Un administrador que cerró la pestaña no espera 15 minutos; anular no abre nada | 409 con un flujo pendiente (`GitInstallationFlowService.java:76`) |
| Una conexión por organización; sin conexión por cohorte | Es la del administrador del viejo (`reg:2702-2708`); la de cohorte (`reg:669-675`) va en `practical-git-cohorte` | Las dos ya |
| Conectar otra cuenta con contenido creado es 409 | Los repositorios y plantillas son de la cuenta anterior | Permitirlo y dejar desafíos rotos |
| Redirecciones a mano, a hosts de una lista y sin `Authorization` | Un cliente HTTP que sigue solo una redirección puede mandar el token a otro host | Dejar que el cliente HTTP siga las redirecciones |
| El repositorio del alumno se llama `aq-<intento>` y los commits los firma una identidad neutra | GitHub no tiene por qué saber quién es el alumno; el viejo ponía el legajo en el nombre (`RepositoryNamingService.java:186`) y la identidad de GitHub como autor (`WorkspaceService.java:1388`) | Conservar nombre y autor del viejo |
| El alumno no necesita cuenta de GitHub: edita desde el editor web y el repositorio no tiene colaboradores | Menos datos fuera y menos superficie; el viejo ya creaba sin colaboradores (`GitHubProviderAdapter.java:1291-1295`) | Invitar al alumno como colaborador |
| El repositorio del alumno se arma copiando los archivos de `main` del commit congelado | `generate` copia el `main` del momento (`GitHubProviderAdapter.java:1345`): si el docente cambia la plantilla después de publicar, los alumnos verían otra cosa; además la rama `tests` nunca viaja | Generar desde la plantilla, como el viejo |
| Antes de publicar, el docente verifica; publicar congela los dos commits verificados | Publicar corre dentro de la transacción de `challenges` y no puede llamar a GitHub | Llamar a GitHub al publicar |
| Las suites y sus puntos vienen por la API | Un archivo del repositorio (`tests/grading.yml`, `DraftSnapshot.java:38`) es una entrada más que parsear y validar en cada corrección | Leer `grading.yml` del repositorio |
| La corrección es asíncrona con dos piezas nuevas en `challenges.spi` (`startGrading` y `AttemptCompletion`) | Mantiene la entrega en una sola puerta y la nota, la vida y las monedas juntas, sin que `challenges` conozca a `grading` | La entrega en `practical` y un evento hacia `challenges`; esperar la nota dentro de la transacción |
| La nota usa los puntos del plan, no los que informa el worker | El código del alumno corre junto al corredor (`docs/specs/grading/plan.md`, Riesgos): un resultado no puede inventar suites ni puntos | Confiar en el total del worker, como el viejo (`SandboxResultAdapter.java:590-597`) |
| `TIMEOUT`, `MEMORY_LIMIT` y `REJECTED` dan 0; `INFRA_FAILED` se reencola hasta 3 trabajos | Lo primero es del viejo (`SandboxResultAdapter.java:459-462`); lo segundo no es culpa del alumno y el viejo no ponía nota (`:464-466`) | Sin nota para todos; reencolar sin tope |
| Al vencer se entrega lo último guardado | Como los teóricos en `challenges`; el viejo marcaba tarde los prácticos (`AttemptExpirationPolicy.java:31-32`), y la entrega tardía es otra spec | Marcar tarde |
| Guardar: 100 archivos, 1 MiB por archivo, 4 MiB en total y 60 por hora por intento | El viejo no tenía topes al guardar (`WorkspaceSyncRequest.java:15`); los de tamaño son los de su lectura (`WorkspaceGitProperties.java:23-29`) | Sin tope |
| Rutas con lista de lo permitido; `.git/` y `.github/` rechazadas | El viejo revisaba con lista de lo prohibido (`SafeRelativePathValidator.java:31-35`); un alumno no tiene que poder agregar flujos de Actions | El validador del viejo |
| El alumno nunca ve la salida de la corrida; los puntos por suite, solo con la corrección visible | La salida puede mostrar nombres y mensajes de las pruebas ocultas | Mostrarla como el viejo |
| La salida de la corrida no se copia: se lee de `grading` al pedirla | Un solo dueño del resultado crudo | Copiarla a `practical` |
| Sin JGit ni clones: todo por la API de GitHub | Ningún archivo del alumno toca el disco del monolito; el viejo usaba JGit en el proxy (`pc/workspace/authoringgit/proxy/prereceive/JGitTeacherGitPreReceiveValidator.java`) | Clonar en disco |
| Permisos nuevos `practical.*` (seis) | El módulo nuevo es `practical` (como la n.º 4); el viejo tenía más de veinte | Conservar `practical-challenge.*` |

## Huecos del plan

1. **El contrato de `challenges.spi` no sirve para una corrección asíncrona.** `ChallengeContent.grade`
   devuelve la nota dentro de la transacción de la entrega (`docs/specs/challenges/plan.md`, "Entre
   módulos" y Riesgos). La propuesta ("Cambios en `challenges`") toca `challenges.spi`, su
   `application` y su tabla de intentos: la acepta quien lleva `challenges`. `roadmap/T4` también
   cambia `challenges.spi`: las dos tareas van de a una.
2. **El plan de corrida y el formato del tar los lee el worker** (`grading/T7`), que todavía no existe.
   Se propone el JSON de "Entre módulos" con `stripComponents: 1` (el `tarball` de GitHub trae una
   carpeta raíz); se fija con esa tarea.
3. **La GitHub App y sus secretos** los crea el dueño: una App de la instalación con los permisos de
   "GitHub", la URL de callback, `AULAQUEST_GITHUB_APP_PRIVATE_KEY` y
   `AULAQUEST_GITHUB_APP_CLIENT_SECRET`, y una organización de GitHub de prueba para T9.
4. **Sin prueba del docente**, un desafío se puede publicar con pruebas que no compilan: el alumno
   recibe 0. Es la primera spec después del núcleo (`practical-prueba-docente`).
5. **El tutor de `ai` necesita el enunciado** del desafío práctico (el `README.md` de la plantilla).
   Un puerto invertido en `ai.spi` que `practical` implementa (`practical-tutor`; ver
   `docs/specs/ai/plan.md`).
6. **Los vínculos con GitHub de las cuentas** (`PLAN.md` §10 los pasa a `practical`;
   `usr/users/entities/GitProviderLink.java:51-64`) no hacen falta en este núcleo: el alumno no usa
   GitHub. Llegan con una spec en la que el alumno trabaje con Git directo.
7. **Otros módulos leían repositorios con tokens prestados** (`reg:1673`: `sandbox` y `llm`). `grading`
   ya no; `ai-evaluacion-practicos` va a necesitar un puerto de lectura en `practical.spi`.
8. **`reporting`** espera "prácticas por cohorte" (`docs/specs/reporting/spec.md`, "Fuera de
   alcance"): puede salir de `AttemptGraded` con `kind`, si `challenges` lo suma al evento.
9. Alineado con `challenges`: `ClosedBy` ya está en `challenges.spi` desde `challenges/T2`; T1 no lo
   crea. El hueco n.º 8 queda resuelto: `AttemptGraded` lleva `challengeKind` desde `challenges/T4`.
10. Alineado con `ai`: T1 deja un contenido de prueba de tipo `PRACTICAL` programable, porque `ai/T6`
    necesita un desafío práctico publicado en sus tests y el contenido de prueba de `challenges` era
    solo `THEORETICAL`.
11. Alineado con `grading`: `ContentRules` (T2) y el contenido (T6) leen los máximos de
    `grading.spi.GradingProfile`, que crea `grading/T2`: las dos tareas esperan a esa.
12. Alineado con `roadmap`: T1 no va en paralelo con `roadmap/T4` ni con `roadmap/T7`; las tres
    cambian `challenges` (`roadmap/T7` toca `AttemptCloser` y `AttemptGraded`).
