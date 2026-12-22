# Orden de implementación de las olas B y C

Revisión cruzada de las specs pendientes (`market`, `challenges`, `theoretical`, `community`,
`notifications`, `chat`, `roadmap`, `grading`, `practical`, `ai`) contra el código ya hecho
(`identity`, `administration`, `courses`, `reporting`, `economy`). Hecha el 2026-12-19, solo sobre
documentos. Para lo implementado mandó el código de `backend/src/main/java/com/aulaquest/*/spi`.

## 1. Grafo de dependencias

Una flecha `A → B` es "A usa `B.spi`" (una llamada, un evento que escucha o un puerto invertido de B
que A implementa). Lo ya implementado sale del código; lo demás, de los planes.

| Módulo | Usa | Implementa (puerto invertido) |
|---|---|---|
| `platform` | — | — |
| `identity` | `platform`; `administration` con `identity-altas` | — |
| `administration` | `platform` | — |
| `grading` | `platform` | — |
| `courses` | `administration`, `identity`, `platform` | — |
| `economy` | `administration`, `courses`, `platform` | — |
| `challenges` | `courses`, `administration`, `economy`, `identity` | `courses.spi.CohortArchiveCondition` |
| `theoretical` | `challenges`, `courses` | `challenges.spi.ChallengeContent` |
| `practical` | `challenges`, `grading`, `courses`, `identity` | `ChallengeContent`, `grading.spi.GradingSources` |
| `roadmap` | `challenges`, `courses`, `economy`, `administration` | `challenges.spi.AttemptOpeningCondition` |
| `ai` | `challenges`, `courses`, `identity` | — |
| `market` | `economy`, `courses` | — |
| `community` | `courses`, `identity` | — |
| `chat` | `courses`, `identity` | — |
| `notifications` | `courses`, `challenges`, `economy`, `community` (eventos y `spi`) | — |
| `reporting` | `courses`, `identity`; con sus oyentes pendientes, `challenges` y `economy` (eventos) | — |

```
platform ← identity, administration, grading
courses → administration, identity
economy → administration, courses
challenges → courses, administration, economy, identity
theoretical, practical, roadmap, ai → challenges (+ courses)
practical → grading
market → economy, courses
community, chat → courses, identity
notifications → courses, challenges, economy, community
reporting → courses, identity, challenges, economy
```

**No hay ciclos.** Orden topológico: `platform`; `identity`, `administration`, `grading`; `courses`;
`economy`; `challenges`; `theoretical`, `practical`, `roadmap`, `ai`, `market`, `community`, `chat`,
`reporting`; `notifications`. Las tres dependencias que serían circulares ya están invertidas
(`CohortArchiveCondition`, `ChallengeContent`, `AttemptOpeningCondition`, `GradingSources`).

**Ciclo que asoma para después** (no está en ninguna spec de esta ola): `ai/plan.md` huecos n.º 2
propone `ai.spi.TutorContextSource`, que implementaría `practical` (`practical → ai`), y
`practical/plan.md` huecos n.º 7 dice que `ai-evaluacion-practicos` va a necesitar un puerto de
lectura en `practical.spi` (`ai → practical`). Juntas forman un ciclo: una de las dos tiene que ser
puerto invertido del otro lado.

## 2. Diferencias encontradas y cómo quedaron

### Corregidas en las specs (cada una anotada en su `plan.md` como "Alineado con …")

| # | Diferencia | Corrección | Dónde |
|---|---|---|---|
| 1 | `AttemptGraded` iba a tener `kind` con dos significados: `roadmap/T7` lo sumaba como tipo de intento (`NORMAL`, `RECOVERY`) y `practical` (huecos n.º 8) lo pedía como tipo de desafío para `reporting` | `AttemptGraded` lleva `challengeKind` desde `challenges/T4`; `roadmap/T7` suma `attemptKind` en `AttemptGraded` y `AttemptResponse` | `challenges/plan.md` (n.º 9), `roadmap/plan.md` (n.º 7), `practical/plan.md` (n.º 9) |
| 2 | `ClosedBy` y `ChallengeResultStatus` no estaban en `challenges.spi`: `practical/T1` creaba `ClosedBy` y `roadmap/T4` decía "si vive en `spi.event`, pasa a `spi`" | Los dos enums están en el contrato de `challenges.spi` y los crea `challenges/T2`; `practical/T1` ya no crea `ClosedBy` | `challenges/plan.md` (n.º 8), `challenges/tareas.md` T2, `roadmap/plan.md`, `practical/plan.md`, `practical/tareas.md` T1 |
| 3 | `challenges` decía que `roadmap` escucharía `ChallengePublished`, `ChallengeArchived` y `AttemptGraded`; `roadmap` decidió no escuchar nada (pregunta al leer) | La columna "Quién lo va a escuchar" ya no nombra a `roadmap`; los huecos n.º 3 y 4 de `challenges` remiten a `roadmap/T4` y `T7` | `challenges/plan.md` (n.º 7) |
| 4 | `challenges` liquidaba con `settle(…, passed, coins)`, pero el `ChallengeSettlement` del código pide además `description` (hasta 100) | `description` es el título del desafío (hasta 100) | `challenges/plan.md` (n.º 10) |
| 5 | El encabezado de `challenges/tareas.md` decía `theoretical/T3` y `theoretical/T6` donde `theoretical/tareas.md` dice T5, T6 y T7 | Corregido a lo de `theoretical` (T5 espera a T3, T6 a T4, T7 a T5) | `challenges/tareas.md` |
| 6 | `community` publicaba `ContentHidden`, `ReportCreated` y `ReportResolved` sin quién lo hizo, y `notifications` no avisa a quien causó el hecho (criterio 9) | Suman `hiddenBy`, `reporterId` y `resolvedBy` | `community/plan.md` (n.º 5) |
| 7 | El contenido de prueba de `challenges` es solo `THEORETICAL`, y `ai/T6` necesita un desafío `PRACTICAL` publicado en sus tests | `practical/T1` suma un contenido de prueba `PRACTICAL` programable, igual al teórico | `practical/plan.md` (n.º 10), `practical/tareas.md` T1 |
| 8 | `practical/T2` (`ContentRules`) y `T6` usan los máximos de `grading.spi.GradingProfile` pero no esperaban a `grading/T2`, que lo crea | Las dos esperan a `grading/T2` | `practical/plan.md` (n.º 11), `practical/tareas.md` |
| 9 | `practical/T1` solo se cuidaba de `roadmap/T4`, pero `roadmap/T7` también cambia `AttemptCloser` y `AttemptGraded` | No va en paralelo con ninguna de las dos | `practical/plan.md` (n.º 12), `practical/tareas.md` |
| 10 | `grading` pedía sumar `UNAUTHORIZED` "si no existe"; ya existe `ProblemType.UNAUTHENTICATED` (401) | Usa `UNAUTHENTICATED` | `grading/plan.md` (n.º 9) |
| 11 | El `GradingSources` de prueba de `grading/T4` no tenía nombre; si fuera `practical`, el arranque fallaría al llegar el real (dos con el mismo `requester`) | Su `requester` es `prueba` | `grading/plan.md` (n.º 10), `grading/tareas.md` T4 |
| 12 | `roadmap` sumaba `student-not-enrolled` "si `platform` no lo tiene"; no lo tiene | Lo suma `roadmap/T3` en su sección | `roadmap/plan.md` (n.º 8) |
| 13 | `community` (huecos n.º 1) esperaba que se decidiera quién manda en la ventana de las resoluciones; `roadmap` ya lo decidió | El vencimiento es el `dueAt` del desafío | `community/plan.md` (n.º 6) |

### Revisadas y coinciden

- **`ChallengeContent`** (`kind`, `notReadyReason`, `freeze`, `prepare`, `grade`): `theoretical` y
  `practical` implementan los mismos cinco métodos; `practical` suma `startGrading` con un `default`
  que deja a `theoretical` igual.
- **`ChallengeStakes`** (`stakeLife`, `settle`, `releaseLife`): lo que usa `challenges` coincide con
  el código, salvo `description` (fila 4). `recoverLife` **no existe**: lo suma `roadmap/T6` (ver
  §5, `economy`).
- **`AttemptOpeningCondition`**: `roadmap/T4` lo agrega a `challenges.spi` después de
  `challenges/T5`; la apertura lo llama con el resultado bloqueado y antes de reservar la vida, sin
  cambiar el orden de bloqueos. `EconomyAccounts.find` da `lives` con las reservadas incluidas, que es
  lo que pide la recuperación ("cero vidas, contando las que están en juego").
- **`GradingSources`, `GradingQueue`, `GradingJobs` y `GradingFinished`**: los campos, los topes (clave
  de 100, referencias de 500, plan de 256 KiB, 50 suites, 10 MiB descomprimidos) y los estados
  (`DONE`, `INFRA_FAILED`; `COMPLETED`, `TIMEOUT`, `MEMORY_LIMIT`, `REJECTED`) coinciden entre
  `grading` y `practical`. `grading/T8` espera a `practical/T8` y `practical/T8` a `grading/T4` y `T5`:
  sin vuelta.
- **Eventos que escucha `notifications`**: `ChallengePublished` y `AttemptGraded` (con `number`) están
  en `challenges`; `CoinsMoved` con `MANUAL_GRANT_CREDIT`, `MANUAL_GRANT_DEBIT` y `REVERSAL` está en el
  código de `economy`; los siete de `community` existen con los campos que usa (más los actores de la
  fila 6).
- **Los dos métodos de `notifications/T1` en `courses.spi`** (`CohortMemberships.staff` y
  `cohortsWhereStudent`, con `StaffMember`): no chocan con nada del código; los usan `notifications` y
  `chat` (`chat/T3` espera a `notifications/T1`). Es la única tarea pendiente que toca `courses`. Ya está en el
  código `CohortMemberships.confirmOpen` (corrección de `community/T6`, 2026-12-21): la cohorte para compartir sin
  pedir inscripción, para que el personal escriba ordenado contra el archivo; `notifications/T1` suma sus dos
  métodos al lado sin tocarlo.
- **`market` con `EconomyLedger`**: nombre de 1 a 50, usos de 1 a 99, duración de 1 a 20.160,
  multiplicador de 1,10 a 10,00, vidas compradas y `ChargeKind.PURCHASE` coinciden con `ItemDelivery`,
  `LivesPurchase` y `Charge` del código.
- **Montos**: `economy` guarda `numeric(12,2)`; precios (`market`), premios (`challenges`, `PAR-03`) y
  vidas son enteros que entran sin redondeo. `CoinsMoved.amount` puede traer decimales (ajuste manual):
  `notifications` lo tiene que mostrar como decimal.
- **Topes del mismo dato**: títulos y nombres que `notifications` corta (desafío 100, publicación 255,
  motivo 500) entran en lo que prueba `NotificationTexts` (200, 255, 500).

### Lo que `reporting` tiene que escuchar

`reporting` está implementado y su spec no se toca; su tarea de oyentes (`PLAN.md` §11, huecos n.º 6)
no tiene spec ni `tareas.md`. Lo que necesita, con lo que dicen hoy las specs:

| Evento | Llamada | Problema abierto |
|---|---|---|
| `challenges` `AttemptGraded` | `ActivityRecorder.attempted` | Ninguno. Con `challengeKind` alcanza para "prácticas por cohorte" |
| `challenges` `ChallengeResultChanged` | `ActivityRecorder.settled` | Un resultado pasa de `FAILED` a `PASSED` (con una vida) y `settled` suma dos veces (`challenges/plan.md`, huecos n.º 1). Y un desafío de recuperación cuenta como resuelto (`roadmap/plan.md`, huecos n.º 2): el evento no dice si es de recuperación |
| `economy` `LivesExhausted` | `ActivityRecorder.livesExhausted` | Ninguno: ya existe en el código |

## 3. Dos specs que tocan lo mismo

Hoy se trabaja de a un módulo por vez en este checkout (`PLAN.md` §11 n.º 45), así que alcanza con no
hacer dos de estas a la vez. Si se pasa a worktrees, estas no van en paralelo:

| Archivo o `spi` | Tareas | Cómo se ordena |
|---|---|---|
| `challenges` (`spi`, `application`, `db/migration/challenges`) | `challenges/T1`–`T5`, `practical/T1`, `roadmap/T4`, `roadmap/T7` | En ese orden (§4). Cada una suma una migración: con dos a la vez chocan los números de versión |
| `economy` (`spi`, `application`, `db/migration/economy`) | `roadmap/T6` y la revisión de `economy` que está haciendo otro agente | `roadmap/T6` después de esa revisión |
| `courses.spi.CohortMemberships` | `notifications/T1` (ya sumó `confirmOpen` la corrección de `community/T6`) | Sola; antes de `chat/T3` y `notifications/T6` |
| `platform.spi.error.ProblemType` | `challenges/T3`, `market/T3`, `community/T3`, `chat/T3`, `grading/T4`, `roadmap/T3`, `roadmap/T4`, `practical/T5`, `ai/T4` | Ya no choca: `practical` y `ai` declaran los suyos en su `spi` (`PLAN.md` §11 n.º 186) |
| `testsupport/PostgresTestConfiguration.java` | `challenges/T3`, `T4`; `market/T4`; `community/T4`; `notifications/T2`, `T5`; `grading/T4`, `T5`; `practical/T1`, `T4`; `roadmap/T5`; `ai/T3` | Ya no choca: cada módulo tiene sus `TestBeans` (`PLAN.md` §11 n.º 186) |
| `platform/infrastructure/mail` y `db/migration/platform` | `notifications/T2` | Sola, con el gate completo (toca a `identity`) |
| `application*.yml` | `notifications/T2`, `grading/T5`, `practical/T4`, `ai/T3` | Claves distintas; de a una |
| `architecture/CodingConventionsTest.java` y `architecture/probes` | `grading/T1`, `practical/T9` | `grading/T1` primero |
| `backend/pom.xml` | `community/T1` | Sola |
| `docs/mapa-funcionalidades/README.md` | la tarea de cierre de cada spec | Ya no choca: cada módulo agrega filas en su sección (`PLAN.md` §11 n.º 186) |

## 4. Orden propuesto

Las líneas con "∥" pueden ir en paralelo (tocan solo su módulo). El orden pone primero lo que
destraba más tareas después: `challenges` y, en la ola C, `practical/T1`.

**Antes de la ola C, decisiones del dueño** (§5): aceptar el cambio de `practical/T1`; dónde vive el
worker de `grading` (frena `grading/T7` y `T8`); la GitHub App de prueba (solo para la corrida manual
de `practical/T9`).

**Ola B**

1. `challenges/T1` ∥ `challenges/T2` ∥ `theoretical/T1` ∥ `theoretical/T2` ∥ `theoretical/T3` ∥
   `market/T1` ∥ `market/T2` ∥ `community/T1` ∥ `community/T2` ∥ `notifications/T3` ∥ `chat/T1` ∥
   `chat/T2`
2. `challenges/T3`
3. `theoretical/T4`
4. `theoretical/T5` (espera a `challenges/T3`)
5. `challenges/T4`
6. `theoretical/T6` (espera a `challenges/T4`)
7. `challenges/T5`
8. `theoretical/T7` (espera a `challenges/T5`)
9. `market/T3` → `market/T4` → `market/T5` (no esperan a `challenges`; pueden ir en cualquier hueco
   desde el paso 2)
10. `notifications/T1` (`courses.spi`)
11. `notifications/T2` (bandeja del correo en `platform`, gate completo)
12. `community/T3` → `community/T4` → `community/T5` → `community/T6`
13. `notifications/T4` → `notifications/T5` (espera a `challenges/T4`) → `notifications/T6` (espera a
    `community/T5`) → `notifications/T7`
14. `chat/T3` (espera a `notifications/T1`) → `chat/T4` → `chat/T5` → `chat/T6`
15. Oyentes de `reporting` (tarea sin spec; §2 y §5): después de `challenges/T4`

**Ola C**

16. `grading/T1` ∥ `grading/T2` ∥ `grading/T3` ∥ `roadmap/T1` ∥ `roadmap/T2` ∥ `ai/T1` ∥ `ai/T2` ∥
    `practical/T3`
17. `grading/T4` → `grading/T5` → `grading/T6`
18. `practical/T2` (espera a `grading/T2`) ∥ `practical/T4`
19. `practical/T1` (`challenges`; con el cambio aceptado)
20. `roadmap/T3`
21. `roadmap/T4` (`challenges`)
22. `roadmap/T5` ∥ `roadmap/T6` (`economy`, después de su revisión)
23. `roadmap/T7` (`challenges` y `roadmap`)
24. `roadmap/T8`
25. `practical/T5` → `practical/T6` → `practical/T7` → `practical/T8` (espera a `grading/T4` y `T5`) →
    `practical/T9` (después de `grading/T1`)
26. `ai/T3` → `ai/T4` → `ai/T5` → `ai/T6` (espera a `practical/T1`) → `ai/T7`
27. `grading/T7` (con la decisión del dueño) → `grading/T8` (espera a `practical/T8`)

Si el dueño no acepta `practical/T1` a tiempo, `roadmap/T4` pasa antes (paso 19 ↔ 21) y quedan
frenados `practical/T6`–`T9`, `ai/T6` y `grading/T8`.

**`identity-altas`** (escrita después de este orden; sin ella no hay producción). Aprobada por el dueño el
2026-12-22 y va `T1` → `T2` → `T3` → `T4`, sola en `identity`. Suma `identity → administration`, sin ciclo.
La spec `courses-padron-e-invitaciones` va después: pide las invitaciones por un `identity.spi` nuevo.

## 5. Lo que queda por decidir

**Para el dueño**

1. **Corrección asíncrona en `challenges`** (`practical/T1`: `startGrading`, `AttemptCompletion`,
   `gradingPending`). Frena `practical/T6`–`T9`, `ai/T6` y `grading/T8`. No choca con ninguna otra
   spec revisada: `theoretical` usa el `default`, el archivo de la cohorte sigue frenado por un intento
   en corrección, y la recuperación de `roadmap/T7` pasa por `AttemptCloser`, que también usa
   `complete`. Un efecto a saber: la tarea de vencimiento de `challenges` encola en `grading`, y con la
   cola llena (`grading-busy`, `grading-queue-full`) ese intento falla y se reintenta al minuto.
2. **Qué puede el gestor de la organización sin papel en la cohorte.** Cada spec decidió distinto:
   `roadmap` lo deja editar cualquier camino (`roadmap.roadmaps.manage-all`) y `community` moderar
   cualquier comunidad (`community.cohorts.oversee`); `challenges`, `theoretical`, `practical`,
   `market` y `chat` no. Con eso, un gestor sin papel arma un nodo de `roadmap` con un desafío que no
   puede ver en `challenges` (403).
3. **Qué puede el administrador sobre el contenido de un desafío.** En `practical` edita y verifica
   el contenido de cualquier desafío (`practical.content.manage-all`); en `theoretical` no ve el banco
   ni compone (`theoretical/plan.md`, "Decisiones"), aunque en `challenges` puede publicar.
4. **A quién avisa un reporte de la comunidad.** Moderan el papel de gestor o docente y también el
   administrador y el gestor de la organización (`community`), pero `notifications` avisa solo a quien
   tiene papel de gestor o docente en la cohorte.
5. **El día de los topes de `ai`** es el día UTC; `courses` (`PLAN.md` §11 n.º 54) tomó el día en la
   zona de la organización para lo mismo ("hoy").
6. **Ciclo futuro entre `ai` y `practical`** (§1): decidir cuál de los dos puertos se invierte antes
   de `practical-tutor` o `ai-evaluacion-practicos`.
7. **El `slug` de la organización para el callback de GitHub.** `practical` lo saca de
   `identity.spi.OrganizationDirectory`, que hoy solo tiene `activeIds()`. O una tarea de `practical`
   suma un método de solo lectura a `identity.spi` (como hizo `reporting`, n.º 80), o el callback
   redirige sin `slug` y el front lo completa con la sesión.

**Para `economy`** (no se tocó `docs/specs/economy`; lo revisa otro agente)

8. `ChallengeStakes.recoverLife`, `LifeRecovery`, `RecoveryReceipt` y el asiento `RECOVERY_CREDIT`
   (`roadmap/T6`): no existen. El javadoc de `LivesMoved.type` también tiene que sumar
   `RECOVERY_CREDIT`. `roadmap/T6` espera a que termine esa revisión.
9. `CoinsMoved` no dice quién hizo el ajuste, y `notifications` promete que "quien se da monedas no
   recibe aviso". O `CoinsMoved` suma el actor, o `notifications` saca esa promesa (si una cuenta no
   puede ser a la vez personal y alumno de la misma cohorte, no hace falta).
10. Recuperación sin cuenta: si `EconomyAccounts.find` da vacío (cuenta no abierta todavía), `roadmap`
    no dice si eso cuenta como "cero vidas". La cuenta abre con las vidas de `PAR-12`, así que lo
    conservador es `LIVES_AVAILABLE`; queda para `roadmap/T7`.

**Para `reporting`** (spec implementada; la tarea de oyentes no está escrita)

11. Quién escribe la tarea de oyentes y cuándo; cómo cuenta `settled` un resultado que pasa de
    desaprobado a aprobado; y si `ChallengeResultChanged` suma algo que diga "recuperación" (hoy solo
    `AttemptGraded` lo dice, con `attemptKind`, desde `roadmap/T7`).
