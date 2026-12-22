# Plan: desafíos, intentos y resultados

Tamaño de partida (`services/engine-challenge`, contado el 2026-12-19): 723 archivos y 69.701
líneas de producción, 477 archivos y 135.445 líneas de test, 123 migraciones. De todo eso, esta spec
toma el desafío teórico con su versión congelada, el intento, la nota, las monedas, la XP calculada,
la vida en juego y el resultado por alumno. Rutas abreviadas como en `spec.md` (`ec/`, `ec-mig/`,
`acc/`, `reg`).

## Enfoque

- **`challenges` es la base y el contenido es un enchufe.** `challenges.spi.ChallengeContent` es un
  puerto invertido, como `courses.spi.CohortArchiveCondition`: lo implementa `theoretical` (y
  `practical` en la ola C) y `challenges` lo llama dentro de sus transacciones para saber si el
  contenido está listo, congelarlo al publicar, preparar el intento y corregirlo. `challenges` no
  depende de `theoretical`; `theoretical` usa `challenges.spi` para saber de qué cohorte es un
  desafío y para bloquear el intento al guardar una respuesta. Sin ciclos.
- **Un solo punto que decide quién puede qué** (`AGENTS.md` n.º 7): `ChallengesAccess`, con el
  permiso y el papel (`courses.spi.CohortMemberships`). Lo usan todos los servicios.
- **Un solo punto que cierra un intento:** `application/AttemptCloser`. Lo llaman la entrega, la
  tarea de vencimiento, el primer acceso a un intento vencido y el aviso del contenido
  (`AttemptCompletion`). Decide cancelado, en corrección o corregido, pide
  la nota al contenido, calcula veredicto, monedas y XP con las reglas puras, liquida con `economy`
  y actualiza el resultado del alumno.
- **Carreras: bloqueo de fila, siempre en el mismo orden.** La fila del resultado del alumno en el
  desafío (`challenges_result`, una por alumno y desafío) es el cerrojo de todo lo que hace ese
  alumno en ese desafío: abrir, entregar y vencer la bloquean primero (`SELECT … FOR UPDATE`); si no
  existe, se crea y, si dos la crean a la vez, el que pierde contra el único vuelve a empezar una vez
  y la encuentra (como `reporting.application.ActivityRecorder`). Después se bloquea el intento,
  después lo que bloquee el contenido y al final la cuenta de `economy` (su regla: es lo último que
  se bloquea). Guardar una respuesta bloquea solo el intento, por `challenges.spi.AttemptLocks`:
  no forma ciclo con la entrega, que ya tiene el resultado.
- **Dos intentos abiertos, imposible también en la base:** único parcial
  `(challenge_id, student_id) WHERE status = 'OPEN'` y único `(challenge_id, student_id, number)`,
  como el viejo (`ec-mig/V7:2-5`, `ec-mig/V71:4-7`).
- **Sin oyentes de eventos.** `challenges` pregunta en el momento a `courses.spi` (alumno validado,
  estado de la cohorte, papel). No depende de un evento que se pueda perder, así que el patrón de
  "asegurar al primer uso" de `economy` no le hace falta.
- **Reglas puras en `domain/rules`**, probadas sin base: presupuesto de intentos y vida en juego,
  vencimiento, veredicto, monedas, XP, intento que cuenta, límites de la configuración.
- **La hora viene del `Clock`** de `platform`, para que los tests de vencimiento no esperen.
- Aislamiento por `@TenantId` en todas las tablas; eventos después del commit.

## Contratos

### API (`/api/v1/challenges`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/challenges?status=&page=&size=` | `challenges.challenges.read` + papel, o `challenges.challenges.manage-all`; o `challenges.attempts.self` + alumno validado (solo publicados) | — | 200 `PageResponse<ChallengeResponse>` |
| `POST /cohorts/{cohortId}/challenges` | `challenges.challenges.write` + papel de escritura, o `manage-all` | `ChallengeRequest` | 201 `ChallengeResponse` |
| `GET /challenges/{id}` | como el listado | — | 200 `ChallengeResponse` |
| `PATCH /challenges/{id}` | como crear | `ChallengeRequest` parcial | 200; 409 si no es borrador |
| `POST /challenges/{id}/publish` | como crear | — | 200; 409 `content-not-ready` |
| `POST /challenges/{id}/archive` | como crear | — | 200; 409 con intentos abiertos |
| `POST /challenges/{id}/attempts` | `challenges.attempts.self` + alumno validado | — | 201 `AttemptResponse` nuevo; 200 el abierto |
| `GET /challenges/{id}/attempts/me` | `challenges.attempts.self` | — | 200 `[AttemptResponse]`, el más nuevo primero |
| `GET /attempts/{attemptId}` | `challenges.attempts.self` y dueño; o `challenges.results.read` + papel, o `manage-all` | — | 200 `AttemptResponse` |
| `POST /attempts/{attemptId}/submit` | `challenges.attempts.self` y dueño | — | 200 `AttemptResponse` (el mismo si ya estaba cerrado) |
| `GET /challenges/{id}/results?page=&size=` | `challenges.results.read` + papel, o `manage-all` | — | 200 `PageResponse<ResultResponse>` |
| `GET /cohorts/{cohortId}/results/me` | `challenges.attempts.self` | — | 200 `[ResultResponse]` |

- `ChallengeRequest`: `{kind, title, description?, difficulty, mandatory?, retries?,
  approvalThreshold?, timeLimitMinutes?, dueAt?, coins?, xp?, countedAttempt?, correctionRelease?}`.
  En `PATCH`, un campo ausente o `null` queda como estaba (como la n.º 57 de `PLAN.md`); `kind` no se
  cambia.
- `ChallengeResponse`: lo anterior más `{id, cohortId, status, versionNumber, publishedAt,
  archivedAt}`. El alumno no recibe `retries` como número sino `freeAttemptsLeft`.
- `AttemptResponse`: `{id, challengeId, number, status, lifeAtStake, openedAt, expiresAt, closedAt,
  closedBy, score, passed, coinsAwarded, xpAwarded, lifeLost, gradingPending}` (y lo que sumó `roadmap/T7`). `status`: `OPEN`, `GRADED`,
  `CANCELLED`. `closedBy`: `STUDENT`, `EXPIRY`. Suma `gradingPending`: abierto y esperando la nota del
  contenido. Sin respuestas ni preguntas: son de `theoretical`.
- `ResultResponse`: `{challengeId, studentId, firstNames?, lastNames?, studentNumber?, status,
  attempts, countedScore, firstPassedAt, lastAttemptAt}`. `status`: `IN_PROGRESS`, `PASSED`,
  `FAILED`. Nombre y legajo solo para el personal.
- Páginas: hasta 100 (`Pages` de `platform`).

### Errores (`ProblemType`, sección challenges)

| Tipo | Status | Cuándo |
|---|---|---|
| `challenge-not-open` | 409 | Abrir un intento en un desafío que no está publicado, ya venció o es de una cohorte que no está activa |
| `content-not-ready` | 409 | Publicar sin contenido listo; el detalle trae el motivo del contenido |
| `attempt-closed` | 409 | Guardar una respuesta en un intento cerrado o vencido (lo lanza `AttemptLocks`, lo ve `theoretical`) |

`no-lives-left` es de `economy` (`docs/specs/economy/plan.md`) y llega tal cual. Lo demás usa
`VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND` y `CONFLICT` (editar algo publicado, archivar con
intentos abiertos).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `challenges.challenges.read` | administrador, gestor, docente (filtrado por papel) | `engine-challenge.challenge.read` (`reg:2193-2199`) |
| `challenges.challenges.write` | administrador, gestor, docente (filtrado por papel de escritura) | `engine-challenge.challenge.write` (`reg:2200-2206`) |
| `challenges.challenges.manage-all` | administrador | el administrador escribe cualquiera (`ChallengeAccess.java:277-279`) |
| `challenges.results.read` | administrador, gestor, docente (filtrado por papel) | `course-attempt.read`, `progress.read`, `attempt.read` (`reg:2230`, `:2275`, `:2296`) |
| `challenges.attempts.self` | alumno | `attempt.write`, `my-attempt.read` (`reg:2237-2243`, `:2268-2274`) |

Se declaran con `PermissionGrants`. `ChallengesAccess` decide con el permiso y el papel.

### Entre módulos

`challenges.spi`:

```java
public enum ChallengeKind { THEORETICAL, PRACTICAL }
public enum ChallengeStatus { DRAFT, PUBLISHED, ARCHIVED }
public enum CorrectionRelease { ON_PASS, AFTER_DUE_DATE, NEVER }
public record ChallengeSummary(UUID id, UUID cohortId, ChallengeKind kind, ChallengeStatus status,
                               String title, boolean mandatory, Instant dueAt) {}

public interface ChallengeDirectory {                            // de la organización del hilo
    Optional<ChallengeSummary> find(UUID challengeId);
}

public record OpenAttempt(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId,
                          int number, Instant expiresAt) {}
public record AttemptView(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId,
                          AttemptStatus status, Instant closedAt, Boolean passed, boolean gradingPending) {}
public enum AttemptStatus { OPEN, GRADED, CANCELLED }
public enum ClosedBy { STUDENT, EXPIRY }                         // AttemptResponse y AttemptGraded
public enum ChallengeResultStatus { IN_PROGRESS, PASSED, FAILED } // ResultResponse y ChallengeResultChanged

public interface AttemptLocks {                                  // MANDATORY
    /** Bloquea el intento. NOT_FOUND si no existe o no es de ese alumno; attempt-closed si no está
     *  abierto, está en corrección o ya pasó su hora (aunque la tarea todavía no lo haya cerrado). */
    OpenAttempt lockOpen(UUID attemptId, UUID studentId);
}

public interface AttemptDirectory {
    Optional<AttemptView> find(UUID attemptId);
    /** Si el alumno ya puede ver la corrección completa de ese intento, según el desafío. */
    boolean correctionVisible(UUID attemptId);
}

/** Puerto invertido: lo implementa el módulo del contenido. Una implementación por ChallengeKind. */
public interface ChallengeContent {
    ChallengeKind kind();
    Optional<String> notReadyReason(UUID challengeId);           // al publicar; código corto
    void freeze(UUID challengeId);                               // al publicar, misma transacción
    void prepare(OpenAttempt attempt);                           // al abrir: sortea y ordena
    default GradingStart startGrading(UUID attemptId, ClosedBy by) { return GradingStart.READY; }
    BigDecimal grade(UUID attemptId);                            // 0 a 100, dos decimales; con el intento bloqueado
}
public enum GradingStart { READY, PENDING }                      // PENDING: queda abierto, en corrección

/** Con esto el contenido avisa que la nota está. Abre su transacción (REQUIRES_NEW). */
public interface AttemptCompletion {
    void complete(UUID attemptId);
}
```

- Todo pregunta por la organización del hilo y lanza `IllegalStateException` sin ella.
- `ChallengeContent` se llama dentro de la transacción de `challenges`: no abre otra ni publica
  eventos. Dos implementaciones del mismo tipo frenan el arranque, salvo que una sea `@Primary`: gana
  esa (la usa el contenido de prueba, abajo). Ninguna, y publicar ese tipo responde 409
  `content-not-ready` con el motivo `NO_CONTENT_MODULE`.
- **Contenido de prueba.** Los tests de `challenges` no dependen de `theoretical`: en
  `ChallengesTestBeans` hay un `ChallengeContent` de tipo `THEORETICAL` y otro `PRACTICAL`, `@Primary`, que el
  test programa por desafío (listo o no, la nota de cada intento, al entregar o pendiente) y que, para un desafío que nadie
  programó, delega en la implementación real si existe. Así los tests de `theoretical` pasan por la
  real y los de `challenges` siguen igual cuando `theoretical` llega.
- `correctionVisible`: falso si el intento no está corregido; `ON_PASS`, verdadero si ese intento
  aprobó (`ec/attempts/service/AttemptQueryService.java:285-298`); `AFTER_DUE_DATE`, verdadero si el
  desafío tiene vencimiento y ya pasó; `NEVER`, falso.

Eventos (`challenges.spi.event`, después del commit, todos con `organizationId`, `cohortId`,
`challengeId` y `occurredAt`):

| Evento | Cuándo | Datos extra | Quién lo va a escuchar |
|---|---|---|---|
| `ChallengePublished` | Se publica | `kind`, `mandatory` | `notifications` |
| `ChallengeArchived` | Se archiva | — | nadie todavía (`roadmap` pregunta el estado al leer) |
| `AttemptGraded` | Un intento queda corregido | `attemptId`, `studentId`, `number`, `challengeKind`, `score`, `passed`, `closedBy`, `coinsAwarded`, `xpAwarded`, `lifeLost` | `reporting` (intentos), `notifications` |
| `ChallengeResultChanged` | El resultado del alumno cambia de estado | `studentId`, `previousStatus` (nulo al primer intento), `status`, `countedScore` | `reporting` (aprobados y desaprobados) |

Implementa `courses.spi.CohortArchiveCondition`: con un intento abierto en la cohorte (también uno
vencido que la tarea todavía no cerró, o uno en corrección), `OPEN_CHALLENGE_ATTEMPTS`, como el viejo
(`services/course/src/main/java/ar/edu/utn/frc/tup/p4/services/courseCohort/CohortArchiveRules.java:86-91`).

Usa: `courses.spi.CohortMemberships` (papel y alumno validado), `courses.spi.CohortDirectory`
(estado de la cohorte), `courses.spi.CohortRoster` (nombre y legajo), `administration.spi.Parameters`
(`PAR-01`, `PAR-03`, `PAR-13`), `economy.spi.ChallengeStakes` (`docs/specs/economy/plan.md`,
"Vidas en juego y premio") e `identity.spi.OrganizationDirectory` (la tarea de vencimiento recorre
las organizaciones activas, como `reporting`).

### Liquidación con `economy`

| Momento | Llamada |
|---|---|
| Abrir con vida en juego | `stakeLife(new LifeStake(cohortId, studentId, attemptId))`; si lanza `no-lives-left`, se deshace todo |
| Corregido y aprobado | `settle(new ChallengeSettlement(cohortId, studentId, attemptId, true, coins, description))`: acredita las monedas (0 si no corresponden) y libera la vida. `description` es el título del desafío (hasta 100, entra en el tope de `economy`) |
| Corregido y desaprobado | `settle(new ChallengeSettlement(…, false, 0, description))`: descuenta la vida si había una en juego |
| Cancelado | `releaseLife(cohortId, studentId, attemptId)` |

Todo dentro de la transacción del intento (`Propagation.MANDATORY` en `economy`): si la corrección
falla, no se mueve nada.

### Tarea de vencimiento

Cada minuto, `AttemptExpirySweep` recorre las organizaciones activas y, en cada una, cierra hasta 100
intentos abiertos con `expires_at` pasado y sin corrección pedida, uno por transacción, por `AttemptCloser` con
`closedBy = EXPIRY`; el que queda en corrección no cuenta como cerrado. Sin ShedLock: una sola instancia (como las n.º 18 y 38 de `PLAN.md`). Un error
en un intento se registra y no frena los demás.

### Datos (prefijo `challenges_`, todas por organización)

- `challenges_challenge`: id, organization_id, cohort_id, kind, status, title `varchar(100)`,
  description `text` `CHECK (char_length(description) <= 20000)`, difficulty, mandatory, retries
  `int CHECK (retries >= 0)`, approval_threshold `int CHECK (0..100)`, time_limit_minutes `int` nulo
  `CHECK (1..10080)`, due_at nulo, coins `int` nulo `CHECK (0..100000)`, xp `int` nulo
  `CHECK (0..100000)`, counted_attempt, correction_release, created_by, created_at, updated_at,
  published_at, archived_at.
- `challenges_version`: id, organization_id, challenge_id, number, y una copia de la configuración
  de arriba (sin título ni descripción), created_at. Único `(challenge_id, number)`.
- `challenges_attempt`: id, organization_id, challenge_id, version_id, cohort_id, student_id,
  number `int CHECK (number >= 1)`, status (`OPEN`, `GRADED`, `CANCELLED`), life_at_stake, opened_at,
  expires_at nulo, closed_at, closed_by, score `numeric(5,2)` nulo `CHECK (0..100)`, passed nulo,
  reward_coins `int` (congeladas al abrir), reward_xp_max `int` (congelada al abrir),
  rewards_suppressed, coins_awarded `int`, xp_awarded `int`, life_lost, grading_requested_at y
  grading_requested_by nulos (`CHECK`: los dos juntos, solo con `OPEN`, `STUDENT` o `EXPIRY`). Único
  `(challenge_id, student_id, number)`; único parcial `(challenge_id, student_id) WHERE status = 'OPEN'`;
  índice `(status, expires_at)` para la tarea. `CHECK`: corregido con nota y veredicto, abierto y
  cancelado sin ellos.
- `challenges_result`: id, organization_id, challenge_id, cohort_id, student_id, status, attempts
  `int`, counted_attempt_id, counted_score `numeric(5,2)`, first_passed_at, last_attempt_at,
  updated_at. Único `(challenge_id, student_id)`.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): el título se recorta y se cuenta en
caracteres (`varchar(100)` cuenta caracteres); la descripción igual con 20.000. Los dos llevan su test
en el largo máximo con caracteres de más de un byte. No se guarda ninguna clave normalizada.

## Qué se toca

| Parte | Cambio |
|---|---|
| `challenges` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Tres tipos en la sección challenges |
| `db/migration/challenges` | Una migración con las cuatro tablas |
| `challenges/ChallengesTestBeans.java` (tests) | Los `ChallengeContent` de prueba (programables por desafío, delegan en el real) y un oyente de prueba de los eventos |
| `docs/mapa-funcionalidades` | Desafíos, intentos y resultados |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 6 | `DesafiosIT`; `ChallengeSettingsTest` (límites en el borde) |
| 7, 8, 10 a 12, 14 | `IntentosIT`, con el contenido de prueba; `AttemptBudgetTest` |
| 9, 13 | `IntentosConcurrentesIT`: dos hilos con un `CountDownLatch`, uno toma el bloqueo y espera (como `InscripcionIT.retirar_espera_al_archivo…`), con `EconomyInvariants` al final |
| 15, 16 | `VencimientoIT` con el `Clock` de prueba; la tarea se llama directo |
| 17 a 20 | `RecompensasIT` con `EconomyInvariants`; `RewardsTest` (monedas y XP en el borde: 99,9 y 100) |
| 21, 22 | `ResultadosIT`; `CountedAttemptTest` |
| 23 | `ArchivoCohorteIT` (por la API de `courses`) |
| 24 | `AislamientoDesafiosIT` con dos organizaciones |

## Riesgos

- **Depende de `economy/T8`** (el `spi` de vidas en juego y premio). Sin él, `challenges/T4` no
  empieza. Si cambia, cambia la apertura y el cierre.
- **El orden de los bloqueos.** Resultado, intento, contenido, cuenta. Si `theoretical` bloquea algo
  suyo y después pide el intento, se traba con la entrega: por eso guardar una respuesta pide primero
  el intento (`AttemptLocks`) y después escribe lo suyo. Queda en el `package-info` del `spi`.
- **La corrección dentro de la transacción.** Corregir un intento teórico es leer unas decenas de
  respuestas y sumar: rápido. Un contenido que tarde (el práctico) contesta `PENDING` en
  `startGrading` y avisa después con `AttemptCompletion` (`practical/T1`,
  `docs/specs/practical/plan.md`). Si el aviso no llega, el intento queda en corrección.
- **Una cuenta de `economy` que se cerró entre medio.** Si `courses` retira al alumno después de que
  `challenges` lo vio validado y antes de liquidar, `economy` responde `account-closed` y la entrega
  se deshace con 409; al reintentar ya no está validado y el intento se cancela. Se acepta.
- **La tarea de vencimiento y el archivo.** Un intento vencido que la tarea no cerró todavía frena el
  archivo hasta un minuto. Se acepta: cerrarlo desde la condición de archivo obligaría a escribir ahí.
- **Los tests de carrera no son deterministas** si no fuerzan el cruce: uno toma el bloqueo y espera.
- **El front cambia de contrato**: rutas en inglés, sin `/entrega`, sin estados intermedios. Se
  adapta en la etapa 6.

## Decisiones para `PLAN.md` §11

Pasadas a `docs/remaster/PLAN.md` §11 como las n.º 130 a 148 (la 138 corrige la cita del viejo: ver ahí); los huecos n.º 1 a 6, como los huecos n.º 12 a 17 de §11.

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El contenido entra por un **puerto invertido** (`challenges.spi.ChallengeContent`) que implementa `theoretical` | `challenges` es la base de `theoretical` y de `practical`; que `challenges` llame a `theoretical.spi` y `theoretical` pregunte a `challenges.spi` por la cohorte sería un ciclo (`PLAN.md` §5) | `challenges` llama a `theoretical.spi`; eventos entre los dos como el viejo (`AttemptFactTransitions.java:68-70`) |
| La entrega es de `challenges` (`POST /attempts/{id}/submit`), y corregir es una llamada al contenido en la misma transacción | Una sola puerta para teóricos y prácticos, y la nota, la vida y las monedas se deciden juntas; en el viejo la entrega era de `theoretical-challenge` y viajaba por Kafka | La entrega en `theoretical` y un evento hacia `challenges` |
| Todo desafío es de una cohorte | Sin cohorte no hay alumnos ni papel; el viejo admitía desafíos del autor solo (`ec-mig/V86:3`) | Desafíos personales sin cohorte |
| La descripción es texto plano | El viejo guardaba HTML crudo y le dejaba la limpieza al cliente (`ChallengeIntroResponse.java:14-15`); una regla de contenido activo va por lista de lo permitido (`AGENTS.md` n.º 7) y no hace falta en el núcleo | HTML con sanitizador ya; HTML crudo como el viejo |
| Obligatorio y vencimiento son datos del desafío | `roadmap` es de la ola C y en el viejo los ponía el nodo (`AttemptOpeningTransactions.java:997`, `AttemptOpeningService.java:108-112`) | Esperar a `roadmap` para abrir intentos |
| Se edita solo en borrador; publicar congela la versión 1 | Editar con versiones nuevas es `challenges-versiones`; la tabla de versiones ya queda para eso | Versionar ya; sin tabla de versiones |
| Archivar un desafío con intentos abiertos es 409 | Un intento abierto de un desafío archivado no se podría entregar sin reglas nuevas; el viejo no lo revisaba (`ChallengePublicationTransactions.java:69-99`) | Archivar igual, como el viejo |
| El intento tiene tres estados (`OPEN`, `GRADED`, `CANCELLED`) | Los otros cuatro del viejo seguían la saga entre servicios (`AttemptStatus.java:8-21`) | Conservar los siete |
| Vida en juego desde el intento `2 + retries`, salvo si ya aprobó; sin vidas, no se abre | Como el viejo (`AttemptOpeningTransactions.java:743-757`, `LifeHoldTransactionServiceImpl.java:86-88`) | Un tope duro de intentos |
| La vida se **reserva** al abrir y se descuenta o se libera al cerrar, en `economy` | Así "vidas agotadas" significa que las perdió, no que las tiene en juego; como el viejo (`acc-mig/V6__create_life_holds.sql:5-34`) | Descontarla al abrir y devolverla al aprobar |
| Al vencer, el intento se entrega solo con lo guardado, por una tarea cada minuto y en el primer acceso | Es la acción por defecto de los teóricos (`AttemptExpirationPolicy.java:25-33`); sin la tarea, un intento abandonado frenaría el archivo para siempre | Cerrar solo en el primer acceso; `MARK_LATE` |
| Un alumno retirado con un intento abierto: el intento se cancela, sin nota y con la vida liberada | No cursa más: no puede ganar ni perder; `economy` ya cerró su cuenta | Corregirlo igual |
| XP: `round(máx × nota / 100)`, con tope `máx − 1` si la nota no es 100; sin IA, ítems, penalidad ni rachas | Es el núcleo del cálculo viejo (`ExperienceEngine.java:41-82`); lo demás depende de `ai`, `economy-items` y `roadmap` | El cálculo viejo completo |
| La XP se calcula y se publica en `AttemptGraded`, pero no se acredita | La acredita `roadmap` (ola C), como en el viejo (`services/roadmap/src/main/java/com/utn/tpi/roadmap/services/ProgressService.java:200`) | Guardar la XP del alumno en `challenges` |
| `PAR-04` no se usa | Tampoco en el viejo (`AttemptRewardParametersSnapshot.java:32`, `:70`) | Implementarlo |
| Sin oyentes de eventos: `challenges` pregunta a `courses.spi` en el momento | Un oyente que falla pierde el evento (no hay outbox entre módulos); preguntar no se pierde | Escuchar `StudentUnenrolled` y `CohortArchived` |
| Crear un desafío no pide `Idempotency-Key` | Un doble clic deja dos borradores, que se archivan; la tabla de idempotencia no vale lo que cuesta (como la n.º 30) | Conservarla (`ChallengeController.java:117-120`) |
| Permisos nuevos `challenges.*` (cinco) | El módulo nuevo es `challenges` (como la n.º 4); el viejo tenía 20 | Conservar `engine-challenge.*` |
| Se publican `ChallengePublished` y `ChallengeArchived` aunque en esta ola nadie los escuche | Los van a necesitar `roadmap` y `notifications` con la forma fija (como la n.º 42) | No publicar sin oyentes |

## Huecos del plan

1. **`reporting` no escucha a nadie todavía.** `ActivityRecorder` espera "intentó" y "resolvió"
   (`reporting/application/ActivityRecorder.java`). Con esta spec, `reporting` tiene que sumar un
   oyente de `AttemptGraded` (→ `attempted`) y de `ChallengeResultChanged` (→ `settled`). Un
   resultado puede pasar de desaprobado a aprobado (con una vida): `settled` suma y no resta, y el
   panel contaría el desafío dos veces. Es una tarea de `reporting` para cuando termine su núcleo; no
   se toca `docs/specs/reporting/` desde acá.
2. **Si el oyente de `reporting` falla, se pierde la actividad.** A `reporting` no le sirve "asegurar
   al primer uso" (son contadores): necesitaría recalcular desde `challenges.spi`. `challenges` puede
   exponer el resultado por alumno (`challenges_result`) para eso; queda para cuando `reporting` lo
   pida.
3. **Ventana, obligatoriedad y recuperación de vidas son de `roadmap`** en el viejo. Esta spec los
   pone en el desafío (obligatorio y vencimiento) o los deja afuera (recuperación). Cuando llegue
   `roadmap`, hay que decidir quién manda.
4. **Sin recuperación de vidas, las vidas solo bajan** (salvo comprarlas en `market`). El viejo las
   recuperaba con desafíos `LIVES` que abría el nodo de `roadmap` (`AttemptType.java:12-13`,
   `acc/services/impl/challenges/ChallengeAttemptSettler.java:269-284`).
5. **El tutorial del IDE y los desafíos personalizados** (`PAR-02`, `PAR-22`) no tienen dueño en el
   plan: el primero es de `practical`, los segundos parecen de `ai`.
6. **`attempts.archive.read`** se exigía en el viejo y no estaba en el registro
   (`ec/attempts/controller/CourseArchiveReadinessController.java:44-46`): desaparece con el puerto
   de archivo.
7. Alineado con `roadmap`: `roadmap` no escucha `ChallengePublished`, `ChallengeArchived` ni
   `AttemptGraded` (pregunta al leer, `docs/specs/roadmap/plan.md`, "Decisiones"); la columna "Quién lo
   va a escuchar" ya no lo nombra. Los huecos n.º 3 y 4 los resuelve `roadmap` (`roadmap/T4` y `T7`:
   `AttemptOpeningCondition`, intento de recuperación y `ChallengeStakes.recoverLife`).
8. Alineado con `roadmap` y `practical`: `ClosedBy` y `ChallengeResultStatus` viven en
   `challenges.spi` desde T2 (los usan `AttemptGraded`, `ChallengeResultChanged`,
   `ChallengeResults.ofStudent` de `roadmap/T4` y `startGrading` de `practical/T1`).
9. Alineado con `practical` (huecos n.º 8) y `reporting`: `AttemptGraded` lleva `challengeKind`
   (`THEORETICAL`, `PRACTICAL`); el `attemptKind` de la recuperación lo suma `roadmap/T7` con ese
   nombre, para que los dos "tipos" no choquen.
10. Alineado con `economy` (código): `ChallengeStakes.settle` recibe un `ChallengeSettlement` con
    `description` (hasta 100); va el título del desafío.
