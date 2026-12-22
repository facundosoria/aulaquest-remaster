# Plan: secciones, nodos, desbloqueo, XP y recuperación de vidas

Tamaño de partida (`services/roadmap`, contado el 2026-12-19): 701 archivos y 70.786 líneas de
producción, 659 archivos y 128.529 líneas de test, 98 migraciones (más 5 por motor en
`db/migration-vendor`), 45 archivos `.feature` con 267 escenarios y 10 esquemas
(`src/test/resources/features`). De todo eso, esta spec toma el camino de una cohorte (secciones,
nodos, reglas), la apertura de un desafío según el camino, la XP con el nivel y la recuperación de
vidas. Rutas abreviadas como en `spec.md` (`rm/`, `rm-mig/`, `rm-props`, `ec/`, `acc/`, `reg`).

## Enfoque

- **Sin Neo4j: el camino entero en memoria.** En el viejo Neo4j era una copia de lectura de
  Postgres que se intentaba leer siempre y se salteaba si estaba caída o atrasada
  (`rm/graph/read/GraphReadSwitch.java`, `rm-props:289-303`). Los ciclos y los caminos ya se
  calculaban en Java sobre Postgres (`rm/services/DependencyGraphService.java:91-99`); los
  recorridos `*1..` de Neo4j (`rm/graph/repositories/GraphNodeRepository.java`) no tienen quién los
  llame. Un camino tiene como mucho 50 secciones y 500 nodos: se carga con tres consultas (camino,
  secciones, nodos) y todo se decide en memoria. No hace falta un CTE recursivo.
- **El estado del alumno no se guarda: se calcula al leer.** Aprobado lo dice `challenges`
  (`challenges_result`), la XP de desafíos también (`xp_awarded` de sus intentos), las vidas
  `economy`. `roadmap` guarda solo la estructura y la XP que le acreditan otros módulos. Así no
  escucha eventos (como `challenges` y `theoretical`: un oyente que falla pierde el evento y no hay
  outbox entre módulos, `PLAN.md` §11 huecos n.º 5), no hay nada que reconstruir y una corrección de
  nota en `challenges` se ve sola.
- **Un solo punto que evalúa** (`AGENTS.md` n.º 7): `application/ProgressEvaluator`. Recibe el
  camino, los resultados del alumno, su XP, sus vidas y la hora, y devuelve el estado de cada sección
  y nodo con lo que falta. Lo usan la vista del alumno, la del personal y la apertura. Las reglas de
  evaluación son puras (`domain/rules`): leen hechos (aprobado, completa, XP) y nunca evalúan otra
  regla, así que un ciclo que se colara no cuelga nada; prohibirlos es para que no queden nodos que
  nadie puede abrir.
- **La apertura, por un puerto invertido de `challenges`.** `challenges` es base de `roadmap`
  (`roadmap` usa `challenges.spi` para saber los desafíos y los resultados). Para que la apertura
  pregunte al camino sin ciclo, `challenges.spi` declara `AttemptOpeningCondition` y `roadmap` la
  implementa, como `courses.spi.CohortArchiveCondition` (`PLAN.md` §11 n.º 43). `challenges` la llama
  al abrir un intento nuevo, con el resultado del alumno ya bloqueado y antes de reservar la vida.
- **Quién manda en la ventana.** El cierre (`dueAt`) y la obligatoriedad son del desafío, como ya
  decidió `challenges` (`docs/specs/challenges/plan.md`, "Decisiones"); `roadmap` no los copia ni los
  pisa. El camino suma lo que el desafío no tiene: la apertura (de la sección y del nodo) y las
  reglas. Así hay una sola fuente por dato, `community-resoluciones` usa el `dueAt` del desafío y
  `challenges` no cambia su vencimiento.
- **Reglas: un parser y la lista de lo permitido** (`AGENTS.md` n.º 7). La regla llega como JSON y
  la lee `domain/rules/RuleParser`: un objeto es un grupo (`op`, `minXp`, `operands`) o una hoja
  (`node` o `section`), nada más; un campo de más, un tipo equivocado o las dos claves a la vez es
  400. Después `RuleLimits` revisa profundidad, operandos, hojas y XP, y la regla se guarda como
  `jsonb` ya normalizada. El enlace de un nodo se lee con `java.net.URI` y pasa solo con esquema
  `http` o `https` y host.
- **Ciclos: un grafo de dependencias**, como el viejo (`rm/services/DependencyGraphService.java:31-42`):
  vértices "completar nodo N", "entrar a sección S" y "completar sección S". Aristas: completar N →
  entrar a su sección y → cada hoja de su regla; entrar a S → cada hoja de la regla de S; completar
  S → entrar a S y → completar cada nodo de desafío de S que no es de recuperación (obligatorio o no:
  la obligatoriedad la cambia `challenges` en borrador sin avisar). Una hoja de nodo apunta a
  "completar N"; de sección, a "completar S". Guardar es buscar un ciclo con DFS sobre el camino
  propuesto (`domain/rules/DependencyGraph`).
- **Carreras: bloqueo de la fila del camino.** Toda escritura (crear, editar o borrar sección o nodo)
  bloquea `roadmap_roadmap` (`SELECT … FOR UPDATE`) antes de leer la estructura, y recién ahí revisa
  topes, referencias y ciclos, como el viejo (`rm/repositories/RoadmapRepository.java:108`, `:118`).
  Dos ediciones que juntas cerrarían un ciclo esperan una a la otra, y la segunda ve la primera. El
  camino nace en `RoadmapOpener.ensure(cohortId)` con su propia transacción (`REQUIRES_NEW`): si dos
  lo crean a la vez, el que pierde contra el único `(cohort_id)` vuelve a leer, sin error (como
  `economy.application.AccountOpener`).
- **La apertura no bloquea nada.** Lee el camino, los resultados y las vidas confirmados, dentro de
  la transacción de `challenges`. Un cambio de regla que llega a la vez se ve en la próxima apertura.
  El orden de bloqueos de `challenges` (resultado, intento, contenido, cuenta) no cambia.
- **Recuperación, en tres módulos y sin reservas.** `roadmap` dice que el intento es de recuperación;
  `challenges` lo abre sin vida en juego, sin monedas ni XP, y al aprobarlo llama a
  `economy.spi.ChallengeStakes.recoverLife`; `economy` suma la vida con un asiento nuevo
  `RECOVERY_CREDIT`, idempotente por intento, cortado en el máximo.
- **La hora viene del `Clock`** de `platform`; la curva de niveles, de
  `administration.spi.Parameters` (`PAR-09`).
- Aislamiento por `@TenantId` en todas las tablas. `roadmap` no publica eventos en esta spec.

## Contratos

### API (`/api/v1/roadmap`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/roadmap` | `roadmap.roadmaps.read` + papel, o `roadmap.roadmaps.manage-all` | — | 200 `RoadmapResponse` (sin secciones si no hay camino) |
| `POST /cohorts/{cohortId}/roadmap/sections` | `roadmap.roadmaps.write` + papel de escritura, o `manage-all` | `SectionRequest` | 201 `SectionResponse` |
| `PUT /sections/{id}` | como crear | `SectionRequest` | 200 `SectionResponse` |
| `DELETE /sections/{id}` | como crear | — | 204; 409 `section-not-empty` o `referenced-by-rule` |
| `POST /sections/{id}/nodes` | como crear | `NodeRequest` | 201 `NodeResponse` |
| `PUT /nodes/{id}` | como crear | `NodeRequest` (sin `type` ni `challengeId`, o iguales) | 200 `NodeResponse` |
| `DELETE /nodes/{id}` | como crear | — | 204; 409 `referenced-by-rule` |
| `GET /cohorts/{cohortId}/roadmap/me` | `roadmap.progress.self` + alumno validado | — | 200 `StudentRoadmapResponse` |
| `GET /cohorts/{cohortId}/roadmap/students/{studentId}` | `roadmap.progress.read` + papel, o `roadmap.progress.read-all` | — | 200 `StudentRoadmapResponse` |

- `SectionRequest`: `{name, position, availableFrom?, rule?}`. `PUT` reemplaza todo: lo que no viene
  queda sin valor (sin apertura, sin regla). `position` de 0 a 999.
- `NodeRequest`: `{sectionId, type, title, description?, resourceUrl?, challengeId?, livesPolicy?,
  position, availableFrom?, rule?}`. `type`: `CONTENT` o `CHALLENGE`. `challengeId` solo y siempre
  con `CHALLENGE`; `livesPolicy` (`STANDARD` por defecto, `RECOVERY`) solo con `CHALLENGE`. `PUT`
  puede cambiar la sección (mover el nodo) y reemplaza el resto.
- Regla: `{"op": "AND"|"OR", "minXp"?: 1..10000000, "operands": [ … ]}`; un operando es otro grupo,
  `{"node": "<id>"}` o `{"section": "<id>"}`.
- `RoadmapResponse`: `{cohortId, sections: [SectionResponse]}`. `SectionResponse`: `{id, name,
  position, availableFrom, rule, nodes: [NodeResponse]}`. `NodeResponse`: `{id, sectionId, type,
  title, description, resourceUrl, challengeId, livesPolicy, position, availableFrom, rule,
  challenge: {title, status, mandatory, dueAt}?}`.
- `StudentRoadmapResponse`: `{cohortId, studentId, xp: {challenges, credited, total}, level:
  {level, xpRequired, nextLevelXp, xpToNextLevel, maxLevel}, sections: [{id, name, position,
  availableFrom, state, complete, missing?, nodes: [{id, type, title, description?, resourceUrl?,
  challengeId, mandatory, dueAt, livesPolicy, state, missing?}]}]}`.
  - Estado de una sección: `OPEN`, `NOT_YET_OPEN`, `LOCKED`.
  - Estado de un nodo, en este orden de precedencia: `PASSED`, `UNAVAILABLE` (desafío en borrador o
    archivado), `CLOSED` (venció el desafío), `NOT_YET_OPEN`, `LOCKED`, `AVAILABLE`. Un nodo de
    contenido solo es `NOT_YET_OPEN`, `LOCKED` o `AVAILABLE`, y fuera de `AVAILABLE` no lleva
    `description` ni `resourceUrl`.
  - `missing`: `{nodes: [id], sections: [id], xp, reason}`, con `reason` `RULE_NOT_MET` o
    `LIVES_AVAILABLE`, como el `RuleGap` del viejo (`rm/rules/RuleEvaluator.java:75-80`).
- *Cambia:* rutas en inglés y sin prefijo de gateway; la cohorte va como `cohortId` (el viejo decía
  `courses/{courseId}`).

### Errores (`ProblemType`, sección roadmap)

| Tipo | Status | Cuándo |
|---|---|---|
| `rule-cycle` | 409 | Guardar una regla, mover un nodo o cambiar una sección cierra un ciclo |
| `referenced-by-rule` | 409 | Borrar un nodo o una sección que nombra una regla; el detalle dice quién |
| `section-not-empty` | 409 | Borrar una sección con nodos |
| `challenge-already-in-roadmap` | 409 | Agregar un desafío que ya está en otro nodo |
| `xp-credit-mismatch` | 409 | `XpCredits.credit` con una referencia usada con otra XP, otro alumno u otra cohorte |

Lo demás usa los transversales: `VALIDATION_ERROR` (topes, regla mal formada, desafío de otra
cohorte o archivado), `FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (cohorte archivada).
`student-not-enrolled` es el 409 del criterio 20; `platform` no lo tiene, así que entra en esta sección.

`challenge-locked` (409) es de la sección challenges: lo lanza `challenges` cuando una condición
niega la apertura, con `reason` en el detalle (`RULE_NOT_MET`, `NOT_YET_OPEN`, `LIVES_AVAILABLE`).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `roadmap.roadmaps.read` | administrador, gestor, docente (filtrado por papel) | `roadmap.graph.read` (`reg:2502-2508`) |
| `roadmap.roadmaps.write` | administrador, gestor, docente (filtrado por papel de escritura) | `roadmap.graph.write` (`reg:2509-2515`) |
| `roadmap.roadmaps.manage-all` | administrador, gestor | `roadmap.cohort.read` y `roadmap.cohort.write` (`reg:2459-2473`) |
| `roadmap.progress.self` | alumno | `roadmap.student-progress.read` (`reg:2552-2558`) |
| `roadmap.progress.read` | docente (filtrado por papel, cualquiera) | `roadmap.students-progress.read` (`reg:2567-2573`) |
| `roadmap.progress.read-all` | administrador | ídem, sin papel (el administrador tenía `roadmap.cohort.read`) |

Se declaran con `PermissionGrants`. Una sola clase, `RoadmapAccess`, decide con el permiso y el papel
(`courses.spi.CohortMemberships`). *Cambia:* son seis en vez de veintidós (`reg:2347-2573`); los que
no tienen funcionalidad en esta spec no se crean.

### Entre módulos

`roadmap.spi`:

```java
public interface StudentProgress {                               // de la organización del hilo
    ProgressView of(UUID cohortId, UUID studentId);
}
public record ProgressView(UUID cohortId, UUID studentId, long challengeXp, long creditedXp,
                           long totalXp, int level) {}

public interface XpCredits {                                     // MANDATORY: en la transacción de quien llama
    XpReceipt credit(XpCredit credit);
}
public enum XpSource { MARKET_CHEST }                            // la lista de lo permitido
public record XpCredit(UUID cohortId, UUID studentId, XpSource source, UUID referenceId, int xp) {}
public record XpReceipt(UUID creditId, long totalXp, boolean repeated) {}
```

- Todo lanza `IllegalStateException` sin organización en el hilo.
- `credit`: XP de 1 a 1.000.000 (si no, `IllegalArgumentException`: es un error de programación de
  quien llama); exige que el alumno curse (`courses.spi.CohortMemberships.isValidatedStudent`), si
  no 409 `student-not-enrolled`; la cohorte de otra organización, `NOT_FOUND`. La misma referencia
  con los mismos datos devuelve el crédito con `repeated`; con otros, `xp-credit-mismatch`.
- **Quien llama tiene bloqueada su referencia** (la orden de `market`): dos créditos de la misma
  referencia no llegan a la vez. El único `(organization_id, source, reference_id)` queda de respaldo;
  si salta, la transacción de quien llama se deshace con 500 (es un error de quien llama). Queda en
  el `package-info`.

`roadmap` implementa `challenges.spi.AttemptOpeningCondition` (abajo) y usa:
`challenges.spi.ChallengeDirectory` y `ChallengeResults` (abajo), `courses.spi.CohortMemberships`,
`courses.spi.CohortDirectory` (estado de la cohorte), `economy.spi.EconomyAccounts` (vidas, solo si
hay nodos de recuperación), `administration.spi.Parameters` (`PAR-09`).

**Cambios en `challenges.spi`** (tarea T4, sobre el contrato de `docs/specs/challenges/plan.md`):

```java
public enum AttemptKind { NORMAL, RECOVERY }

public record OpeningRequest(UUID challengeId, UUID cohortId, UUID studentId, Instant at) {}
public record OpeningDecision(boolean allowed, String reason, AttemptKind kind) {
    public static OpeningDecision allow() { … }                  // NORMAL
    public static OpeningDecision allowRecovery() { … }          // RECOVERY
    public static OpeningDecision deny(String reason) { … }
}

/** Puerto invertido: lo implementa quien pone condiciones para abrir (roadmap). */
public interface AttemptOpeningCondition {                       // MANDATORY; no escribe ni bloquea
    OpeningDecision check(OpeningRequest request);
}

public record StudentChallengeResult(UUID challengeId, ChallengeResultStatus status, int xpAwarded) {}
public interface ChallengeResults {                              // de la organización del hilo
    List<StudentChallengeResult> ofStudent(UUID cohortId, UUID studentId);
}

// ChallengeDirectory suma:
List<ChallengeSummary> inCohort(UUID cohortId);                  // todos los estados
```

- `ChallengeResultStatus` es el estado que ya publica `ChallengeResultChanged` (`IN_PROGRESS`,
  `PASSED`, `FAILED`); vive en `challenges.spi` desde `challenges/T2`.
- `xpAwarded`: la suma de `xp_awarded` de los intentos del alumno en ese desafío.
- Al abrir un intento **nuevo**, con el resultado ya bloqueado y antes de reservar la vida,
  `challenges` llama a todas las condiciones: la primera que niega corta con 409 `challenge-locked`
  y su `reason`; si alguna dice `RECOVERY`, el intento es de recuperación. Retomar el abierto no
  pregunta. Sin condiciones (ningún bean), todo se abre como hoy.

**Recuperación en `challenges`** (tarea T7):

- `challenges_attempt` suma `kind` (`NORMAL` por defecto). Un intento `RECOVERY` nunca pone vida en
  juego, no cuenta para los intentos gratis, no da monedas ni XP y no cuenta como "ya aprobó".
- Al corregirlo aprobado, llama a `ChallengeStakes.recoverLife`; desaprobado o cancelado, nada.
- `AttemptResponse` y `AttemptGraded` suman `attemptKind` y `lifeRecovered` (no `kind`: `AttemptGraded`
  ya lleva `challengeKind`).

**Cambios en `economy.spi`** (tarea T6, sobre `docs/specs/economy/plan.md`, "Vidas en juego y premio"):

```java
// ChallengeStakes suma:
RecoveryReceipt recoverLife(LifeRecovery recovery);              // MANDATORY, como el resto
public record LifeRecovery(UUID cohortId, UUID studentId, UUID attemptId) {}
public record RecoveryReceipt(UUID lifeEntryId, int livesAfter, boolean recovered, boolean repeated) {}
```

- Asegura y bloquea la cuenta, exige abierta. Si `lives < maxLives` (`PAR-12`), escribe
  `RECOVERY_CREDIT` de +1 con `reference_id = attemptId` y publica `LivesMoved`; si no, no escribe y
  devuelve `recovered = false`. Repetido: el asiento existente con `repeated`.
- *Corregido después de la revisión (hallazgo 4):* en los dos casos deja constancia del intento en
  `economy_life_recovery`, con la cuenta bloqueada. El mismo intento otra vez devuelve lo de la primera
  con `repeated` y no suma, aunque el alumno haya perdido una vida entre medio; con otra cuenta (otro
  alumno u otra cohorte) es 409 `conflict` y no escribe nada.
- `RECOVERY_CREDIT` entra en la lista de lo permitido de `ChallengeStakes` en el `Ledger` y en el
  `CHECK` de signo del libro de vidas.

### Datos (prefijo `roadmap_`, todas por organización)

- `roadmap_roadmap`: id, organization_id, cohort_id, created_at, updated_at. Único `(cohort_id)`.
- `roadmap_section`: id, organization_id, roadmap_id, name `varchar(80)`, position `int`
  `CHECK (0..999)`, available_from nulo, rule `jsonb` nulo, created_at, updated_at.
- `roadmap_node`: id, organization_id, roadmap_id, section_id, type (`CONTENT`, `CHALLENGE`), title
  `varchar(80)`, description `text` `CHECK (char_length(description) <= 2000)`, resource_url
  `varchar(2000)`, challenge_id nulo, lives_policy (`STANDARD`, `RECOVERY`), position `int`
  `CHECK (0..999)`, available_from nulo, rule `jsonb` nulo, created_at, updated_at. `CHECK`:
  `CHALLENGE` con `challenge_id` y `CONTENT` sin él; `RECOVERY` solo con `CHALLENGE`. Único parcial
  `(roadmap_id, challenge_id) WHERE challenge_id IS NOT NULL`.
- `roadmap_xp_credit`: id, organization_id, cohort_id, student_id, source (`MARKET_CHEST`),
  reference_id, xp `int` `CHECK (xp BETWEEN 1 AND 1000000)`, created_at. Único
  `(organization_id, source, reference_id)`; índice `(cohort_id, student_id)`. Entity `@Immutable`.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): nombre, título y enlace se recortan y
se cuentan en caracteres (`varchar` cuenta caracteres); los tres llevan su test en el largo máximo
con caracteres de más de un byte. No se guarda ninguna clave normalizada. La regla guardada no pasa
de 50 hojas en 5 niveles.

## Qué se toca

| Parte | Cambio |
|---|---|
| `roadmap` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Sección roadmap (cinco tipos, y `student-not-enrolled` si falta) |
| `db/migration/roadmap` | Una migración con las cuatro tablas |
| `challenges` | `spi` (condición de apertura, resultados por alumno, `inCohort`, `AttemptKind`); la llamada a las condiciones al abrir; el intento de recuperación; una migración (`kind`); `challenge-locked` en `ProblemType` |
| `economy` | `ChallengeStakes.recoverLife`, `RECOVERY_CREDIT` en el `Ledger`; una migración (el `CHECK` del libro de vidas y, desde la corrección de la revisión, la tabla `economy_life_recovery`) |
| `testsupport/PostgresTestConfiguration.java` | Un solo `@Bean`, la condición de apertura de prueba de `challenges` (`condicionDeApertura`, T4, autorizado; ver `tareas.md`). No hizo falta la sonda que este plan anunciaba: `XpCreditsIT` y `RecuperarVidaIT` llaman a `XpCredits` y a `recoverLife` dentro de un `TransactionTemplate` |
| `docs/mapa-funcionalidades` | Camino de la cohorte, progreso del alumno, recuperación de vidas |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 4, 7, 8 | `EstructuraRoadmapIT`; `RoadmapLimitsTest` (nombres en el borde, en hangul; enlaces); `RuleParserTest` (cada forma mal formada) |
| 5 | `DependencyGraphTest` (cada ciclo del criterio y los que no lo son); `EstructuraRoadmapIT` (el 409) |
| 6 | `CiclosConcurrentesIT`: dos hilos con un `CountDownLatch`, uno toma el bloqueo del camino y espera (como `InscripcionIT.retirar_espera_al_archivo…`); al final se relee el camino y no hay ciclo |
| 9, 19, 26 | `ProgresoRoadmapIT` con desafíos reales de `challenges` (contenido de prueba con nota programada); `LevelCurveTest`; `NodeStateTest` (precedencia) |
| 10 a 18 | `AperturaRoadmapIT` por la API de `challenges` con la hora fija; `RuleEvaluatorTest` |
| 20 | `XpCreditsIT` con la sonda, una vez confirmada y otra deshecha |
| 21 a 25 | `RecuperacionIT` por la API de `challenges`, con `EconomyInvariants` al final; la carrera del 25 con dos hilos |
| 27 | `AislamientoRoadmapIT` con dos organizaciones |

Sin mocks de servicios (`PLAN.md` §6): los tests de apertura y recuperación pasan por `challenges` y
`economy` reales; solo el contenido teórico es el de prueba que ya tiene `challenges`.

## Riesgos

- **Depende de `challenges` y `economy` terminados.** T4 y T7 tocan `challenges` después de
  `challenges/T5`; T6 toca `economy` después de `economy/T9`. Si el contrato de la ola B cambia,
  cambian estas tareas.
- **Tres módulos en una tarea (T7).** El intento de recuperación cambia la apertura y el cierre de
  `challenges`. Se acota: el `kind` se decide en un solo lugar (la apertura) y se congela en el
  intento; el resto lee el campo.
- **`recoverLife` deja constancia por intento** (corregido después de la revisión, hallazgo 4,
  `idempotencia-con-huecos`). Antes, en el máximo no dejaba rastro: si se llamaba otra vez con el
  mismo intento después de que el alumno perdiera una vida, sumaba; y el mismo intento con otra cuenta
  escribía en ella. Ahora `economy_life_recovery` guarda una fila por intento (con el asiento, si lo
  hubo, y las vidas con que quedó), leída y escrita con la cuenta bloqueada y releída: repetido no
  suma, y otra cuenta es 409 `conflict`. `Ledger.creditLives` no cambió. Queda un hueco acotado: dos
  cuentas distintas con el mismo intento **a la vez** no se esperan (bloquean filas distintas); el
  único `(organization_id, attempt_id)` hace de respaldo y la transacción de quien llama se deshace
  con 500. No pasa porque `challenges` cierra el intento una sola vez, con el intento bloqueado; queda
  en el javadoc de `ChallengeStakes.recoverLife`.
- **La apertura de recuperación lee las vidas sin bloquear la cuenta.** Si el alumno compra una vida
  en el mismo instante, puede abrir la recuperación con una vida; al aprobarla, suma otra si no está
  en el máximo. Bloquear la cuenta en la apertura rompería el orden (la cuenta es lo último que se
  bloquea, `docs/specs/economy/plan.md`, "Riesgos"). Se acepta: el viejo tampoco lo revisaba al
  liquidar (`rm/services/GateEvaluator.java:276-277`).
- **El costo de la vista del alumno.** Siete consultas por pedido (camino ×3, desafíos de la cohorte,
  resultados del alumno, créditos, parámetro) y una más con recuperación. Con 500 nodos y 50 alumnos
  pidiendo a la vez hay que medirlo en T5 contra una organización de prueba grande.
- **La XP del ranking** (`roadmap-ranking`) va a pedir la XP de todos los alumnos de una cohorte:
  `ChallengeResults` va a necesitar una consulta agrupada. No entra acá.
- **El front cambia de contrato**: sin grafo de Neo4j, sin aristas planas, estados nuevos. Se adapta
  en la etapa 6.

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| Neo4j se reemplaza por el camino entero en memoria sobre PostgreSQL | Era una copia de lectura con respaldo en Postgres (`GraphReadSwitch.java`, `rm-props:289-303`), y ciclos y caminos ya se calculaban en Java (`DependencyGraphService.java:91-99`); un camino tiene como mucho 500 nodos | CTE recursivo; conservar Neo4j |
| El cierre y la obligatoriedad son del desafío; el camino suma apertura y reglas | Una sola fuente por dato; `challenges` ya los tiene (`docs/specs/challenges/plan.md`) y `community-resoluciones` usa el cierre. En el viejo los ponía el nodo (`AttemptOpeningService.java:108-111`) | Ventana y obligatoriedad en el nodo, como el viejo, intersecando con el desafío |
| La apertura pregunta al camino por un puerto invertido (`challenges.spi.AttemptOpeningCondition`) | `roadmap` depende de `challenges.spi`; lo contrario sería un ciclo (`PLAN.md` §5). Como `CohortArchiveCondition` (n.º 43) | Que `challenges` llame a `roadmap.spi`; un evento |
| Un desafío fuera del camino se abre como hasta ahora | Es lo que hace `challenges` hoy; obligar a que todo desafío esté en el camino rompería la ola B | Rechazar desafíos que no están en un nodo |
| El estado del alumno se calcula al leer; `roadmap` no copia la XP ni los aprobados | Sin oyentes no se pierde nada; una corrección en `challenges` se ve sola. El viejo copiaba la XP de un evento (`ProgressService.java:154-221`) con revisiones y reversiones | Un libro de XP alimentado por `AttemptGraded`, con reconstrucción al primer uso |
| `roadmap` no escucha `ChallengePublished` ni `ChallengeArchived` | Pregunta el estado del desafío al leer; el viejo necesitaba un barrido cada 5 minutos por los eventos perdidos (`ChallengePublicationSweep.java:50-54`) | Escucharlos, como preveía `docs/specs/challenges/plan.md` |
| Un camino por cohorte | Es el caso de uso del núcleo; varios caminos con principal (`rm-mig/V27`) van con `roadmap-estructura` | Varios caminos ya |
| Topes nuevos: 50 secciones, 500 nodos, 20 operandos por grupo, 50 hojas por regla, XP mínima hasta 10.000.000 | El viejo no los tenía; una lista sin tope es una entrada sin límite (`AGENTS.md` n.º 8) | Sin tope, como el viejo |
| La regla se guarda en `jsonb`, leída por un parser con la lista de lo permitido | Se lee y se escribe entera; el camino se carga entero. El viejo tenía dos tablas (`UnlockRuleGroupEntity`, `UnlockRuleOperandEntity`) y aristas planas aparte | Grupos y operandos en tablas; conservar las aristas planas |
| Para los ciclos, completar una sección pide **todos** sus desafíos que no son de recuperación | La obligatoriedad cambia en `challenges` sin avisar a `roadmap`; con solo los obligatorios, un cambio de obligatoriedad podía dejar un ciclo guardado. El viejo usaba los obligatorios (`CompletionCountability.java:18-20`) | Solo los obligatorios, como el viejo |
| Borrar un nodo o una sección que nombra una regla es 409 | Nada cambia sin que el docente lo vea. El viejo podaba las hojas muertas al leer (`PrerequisiteService.java`, `aliveOnly`) | Podar en silencio |
| Un desafío archivado sin aprobar no impide completar su sección y su hoja se da por cumplida | Archivar un desafío no puede trabar a los alumnos para siempre; es lo más cercano a la poda del viejo | Que siga contando |
| Un nodo de contenido cerrado no muestra su descripción ni su enlace | Si se muestra, la regla no cierra nada | Mostrar todo, cerrado o no |
| Nodo de contenido sin "leído" | Marcar leído y usarlo de requisito es `roadmap-lecturas`; en el núcleo una hoja a un contenido es 400 | Traer la lectura ya (`SectionReadingProgressService.java`) |
| Gestor sin acceso al progreso de un alumno | Como el viejo (`reg:2567-2573`, `[ADMIN, PROFESSOR]`) | Darle el mismo acceso que al docente |
| Administrador y gestor editan cualquier camino de su organización | Como el viejo (`reg:2459-2473`) | Solo con papel |
| La recuperación entra en esta spec: un nodo `RECOVERY` se abre con cero vidas (contando las que están en juego) y aprobarlo suma una vida cortada en el máximo, sin monedas ni XP, cada vez | Como el viejo (`GateEvaluator.java:276-279`, `AttemptRewardRules.java:52`, `:126-127`, `ExperienceEngine.java:44-46`, `ChallengeAttemptSettler.java:269-285`); sin ella las vidas solo bajan (`PLAN.md` §11 huecos n.º 7) | Dejarla para otra spec |
| El desafío de recuperación es uno fijo por nodo | Rotarlo entre varios y generarlo con IA es `roadmap-recuperacion-pool` (`RecoveryChallengeResolver.java:43-89`) | Rotar ya |
| La vida recuperada es un asiento `RECOVERY_CREDIT` por `ChallengeStakes.recoverLife`, sin reserva | La recuperación nunca pone vida en juego (`AttemptRewardRules.java:141-142`); el asiento con referencia al intento la hace idempotente | Un `ChargeKind` nuevo en `EconomyLedger` |
| La apertura de recuperación lee las vidas sin bloquear la cuenta | Bloquearla rompería el orden de bloqueos de `challenges` y `economy` | Bloquear la cuenta al abrir |
| La XP acreditada por otro módulo (`XpCredits`) suma al nivel y no a las reglas | Como el viejo con los cofres (`RuleXpService.java:42-61`) | Que sume también a las reglas |
| La curva de niveles (`PAR-09`) sale de la organización | El valor por cohorte no existe todavía; como `economy` con `PAR-12` (n.º 89) | Esperar a `courses-configuracion` |
| `roadmap` no publica eventos en esta spec | No hay escritura que los produzca: el estado se calcula al leer; los avisos de nivel y de nodo van con `notifications` (huecos) | Publicar `NodeCompleted` y `LevelUp` desde un oyente de `AttemptGraded` |
| Permisos nuevos `roadmap.*` (seis) | El módulo nuevo es `roadmap` (como la n.º 4); el viejo tenía veintidós (`reg:2347-2573`) | Conservar los nombres viejos |

## Huecos del plan

1. **`PAR-08` ("XP para desbloquear") no lo lee nadie**, ni el viejo `roadmap` (no aparece en
   `rm/`; lee `PAR-01`, `PAR-09`, `PAR-13` y `PAR-20`, `rm/clients/courses/HttpCourseParametersClient.java:24-25`)
   ni esta spec: la XP mínima es de cada regla. Como `PAR-06` y `PAR-07` (`docs/specs/market/plan.md`,
   huecos n.º 1): o se borra del catálogo, o se usa como valor por defecto de la XP mínima.
2. **`reporting` va a contar los desafíos de recuperación como resueltos.** Un intento `RECOVERY`
   actualiza el resultado del alumno como cualquier otro y `ChallengeResultChanged` no dice el tipo.
   `AttemptGraded` sí lo dice desde T7. Es una tarea de `reporting` cuando sume sus oyentes de
   `challenges` (`PLAN.md` §11, huecos n.º 6).
3. **Los avisos "subiste de nivel" y "completaste una sección"** no tienen quién los publique: el
   estado se calcula al leer. Cuando `notifications` los pida, hay dos caminos: calcular antes y
   después de cada `AttemptGraded` en un oyente de `roadmap` (y aceptar que un aviso perdido no se
   recupera), o que `notifications` pregunte a `roadmap.spi.StudentProgress`.
4. **Las secciones del camino no están atadas a las de la materia.** El viejo las sincronizaba con
   `course` (`rm/services/CourseSectionSyncService.java`, `rm/entities/SectionEntity.java:55`). En el
   backend nuevo las secciones de la materia llegan con `courses-contenidos`, sin fecha.
5. **El fin propio de un alumno** (`roadmap-excepciones`) necesita que `challenges` acepte un
   vencimiento por alumno: hoy el cierre es uno por desafío.
6. **Los 267 escenarios BDD del viejo** (`PLAN.md` §6 los nombra como especificación) cubren mucho
   más que este núcleo (insignias, ranking, cofres, IA). Se usaron como referencia de reglas; no se
   portan como tests.
7. Alineado con `challenges`: el tipo de intento se llama `attemptKind` en `AttemptResponse` y
   `AttemptGraded`, porque `AttemptGraded` ya lleva `challengeKind` (`THEORETICAL`, `PRACTICAL`).
   `ChallengeResultStatus` y `ClosedBy` ya están en `challenges.spi` (`challenges/T2`).
8. Alineado con el código de `platform`: `student-not-enrolled` no existe en `ProblemType` y lo suma
   `roadmap/T3` en su sección.

## Lo que se encontró al implementar (T1 a T8)

Diferencias con el sistema viejo que la spec no decía, con su cita. Las de cada tarea con la spec están en
`tareas.md`, "Evidencia".

1. **Regla perdida del viejo: un nodo de recuperación no tiene reglas propias, y el camino tiene al menos uno.** En el
   viejo:
   - darle prerrequisitos a un nodo de recuperación es 400 `node.recovery-has-prerequisites`
     (`rm/services/RuleLeafEligibility.java:139-156`: "se ofrece apenas el alumno se queda sin vidas");
   - pasar a recuperación un nodo que tiene prerrequisitos es 409 `node.recovery-node-has-prerequisites` (`:157-180`);
   - borrar el último nodo de recuperación, o sacarlo de `RECOVERY`, es 409 `roadmap.recovery-node-required`
     (`rm/services/GraphValidator.java:447`).

   La spec solo trajo que una hoja no puede apuntar a un nodo de recuperación (`:133-137` del mismo archivo). En el
   backend nuevo, un nodo de recuperación acepta una regla propia (se exige además de las cero vidas) y un camino puede
   no tener ninguno. No se cambió: la estructura es de T3, ya cerrada, y T8 no puede tocarla. Lo decide el dueño:
   traer las dos reglas como una tarea de `roadmap` (400 y 409 en `RoadmapStructureService`, con sus tests), o
   anotar en §11 que se dejan.

   *La revisión lo confirmó (hallazgo 1) y encontró una cuarta (hallazgo 2).* Las dos quedan como pendientes del
   dueño en `spec.md`, "Pendientes del dueño", con sus citas:
   - **El alumno puede quedar trabado.** Con cero vidas y los intentos gratis usados, si el único nodo de
     recuperación tiene una regla que pide un nodo B que pone vida en juego, B da `no-lives-left` y la recuperación
     409 `RULE_NOT_MET` (`D:\dev-cache\tmp\rev-roadmap\s7.out`). Lo mismo en un camino sin nodos de recuperación.
   - **Una hoja puede apuntar a un nodo optativo.** En el viejo era 400 `rule.optional-prerequisite`
     (`rm/services/RuleLeafEligibility.java:125-128`, llamada desde `:77` y `:98`); acá se guarda. La obligatoriedad
     es del desafío y cambia en borrador sin avisar a `roadmap`: un control solo al guardar no alcanzaría.
2. **Las vidas se leen en la transacción, sin caché.**
   - En el viejo, el gate las pedía a Accounting por HTTP, con una caché de 30 s (`rm-props:131-136`,
     `rm/clients/inventory/HttpInventoryClient.java:94-99`), que invalidaba un oyente de `accounting.events`
     (`rm/events/lives/AccountingEventsListener.java:93-112`). Una respuesta inválida era una excepción (`:124-131`):
     no se abría.
   - En el nuevo, `roadmap` lee `economy.spi.EconomyAccounts` en la transacción de `challenges`, solo si el camino tiene
     nodos de recuperación, y sin caché. Un alumno sin cuenta cuenta como que tiene vidas: tampoco se abre.
3. **El nodo de recuperación nunca está `PASSED` en la vista.** Aprobarlo no lo cierra: se vuelve a hacer cada vez que
   el alumno se queda sin vidas (criterio 23). No busqué qué mostraba el viejo: queda dicho solo lo del nuevo.
4. **Auditoría de Kafka y de los flags del viejo.**

   Oyentes de Kafka del viejo:
   - `challenges.events` (`rm/events/RoadmapEventListener.java:158-160`: cierre, rectificación, aborto, publicación y
     archivo de desafíos) y su barrido (`ChallengePublicationSweep.java:50-54`): no se escucha nada. El estado y la XP se
     leen de `challenges.spi` en cada pedido.
   - `accounting.events` (`AccountingEventsListener.java:93-112`: la caché de vidas y las reversiones de liquidación):
     sin caché y sin libro de XP copiado, no hay nada que invalidar ni que revertir.
   - `market.events` (`rm/events/market/MarketEventsListener.java:89-102`: la XP de los cofres): la reemplaza
     `roadmap.spi.XpCredits.credit`. **Nadie la llama todavía**: el backend nuevo no tiene cofres en `market`
     (no hay ninguna referencia a `roadmap.spi` fuera de `roadmap`). La tarea que sume los cofres tiene que llamarla
     en su transacción, con la referencia de la apertura.
   - `courses.events` (`rm/events/CoursesLifecycleEventListener.java:92-135`: alta y baja de alumnos, archivo de la
     cohorte): `roadmap` pregunta a `courses.spi` en cada pedido (`CohortMemberships`, `CohortDirectory`).
   - `administration.events` (`rm/events/ParRefreshListener.java:54-69`,
     `rm/parameters/DynamicParameterListener.java:28-32`: la caché de parámetros): `PAR-09` se lee de
     `administration.spi.Parameters` en cada pedido.
   - `users.events` (`authz.kafka.enabled`, `rm-props:21-22`): los permisos vienen de la sesión.

   Lo que publicaba el viejo (`roadmap.events`, outbox y DLT, `rm-props:474-487`): nada. Lo dice "Fuera de alcance"
   de la spec.

   Flags del viejo:
   - `app.kafka.enabled` (`rm-props:468`) y `org.neo4j.migrations.enabled` / `management.health.neo4j.enabled`
     (`:406-409`): no aplican.
   - `app.sync.jobs.enabled` (`:380-390`, sincronizar unidades con `course`): fuera de alcance (huecos n.º 4).
   - `app.recovery.enabled`, `auto-provision-without-ai` y `system-managed` (`:394-400`, el trabajo que genera el
     desafío de recuperación): fuera de alcance (`roadmap-recuperacion-pool`). El nuevo no tiene flags en `roadmap`.
