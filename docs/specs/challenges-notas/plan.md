# Plan: planilla, corregir y anular

**Aprobado hasta T3 (T1, T10, T2 y T3) el 2026-12-24.** Rutas abreviadas como en `spec.md`.

## Enfoque

- **Primero lo que necesitan los prácticos.** La primera entrega (T1, T10, T2 y T3) es solo corregir. Trabaja sobre el intento de
  `challenges`, que es igual para teóricos y prácticos: no espera a `practical` ni lo toca. Contesta la pregunta n.º 1 de
  `docs/specs/grading-confianza/spec.md`. T9, de la misma entrega, suma el práctico que quedó sin corregir y sí toca
  `practical`.
- **El corrector no pisa al docente.** `AttemptCompletion.complete` sobre un intento cerrado ya no hace nada; se fija
  con un test. `practical` conserva la nota automática como dato suyo; la que vale se lee de `challenges`.
- **Poner la nota a un práctico sin corregir (T9)** es el mismo `POST corrections`, sobre un intento en corrección:
  1. `GradeCorrector` toma el resultado, el intento y la cohorte, como siempre. Si está en corrección, le pregunta al
     contenido con `ChallengeContent.lockForManualGrade`;
  2. `practical` **bloquea el espacio** (`practical_workspace`), la misma fila que bloquean la entrega del alumno
     (`startGrading`) y la repetición del docente, y bajo ese bloqueo lee las entregas: la más nueva por `created_at`
     tiene que ser `FAILED`, y ninguna estar en cola o con nota. El espacio queda bloqueado hasta el commit;
  3. `AttemptCloser` cierra con esa nota, por el camino de siempre (`ChallengeStakes.settle`, `AttemptGraded`), sin
     pedirla al contenido. `closedBy` queda como estaba anotado. No es un ajuste: es la primera liquidación.
  4. La revisión es de tipo `MANUAL_GRADE`, sin nota anterior.

  | Llegan a la vez | Qué los ordena | Quién pierde |
  |---|---|---|
  | Nota y entrega del alumno | El resultado: los dos lo bloquean primero | La nota: ve una en cola, 409. O la entrega: encuentra el intento cerrado y devuelve lo que hay |
  | Nota y repetición | El espacio | La nota: ve una en cola, 409. O la repetición: **con el espacio ya bloqueado mira el intento** en `AttemptDirectory`, lo ve cerrado y es 409 |
  | Nota y resultado del corrector | Nada: si hay algo en cola, la nota es 409. Uno de una entrega ya `FAILED` se ignora por su clave | — |
  | Dos docentes | El resultado y la revisión esperada | El segundo, 409 |

  El orden es el de todos: resultado, intento, cohorte, espacio (el contenido) y cuenta de `economy`. La repetición toma espacio, entrega y cola, y
  no bloquea nada de `challenges`: no hay ciclo.
- **`gradeNotice` lo decide un solo punto**, `GradeNotice` (lo crea `grading-confianza/T13`). Acá se le suma "la nota que
  se muestra no la puso el docente", y lo usan todas las respuestas nuevas.
- **La planilla se calcula al leer.** Sin tabla ni caché. Una regla pura (`CourseGrade`) recibe las celdas
  de un alumno y da nota y estado. Las lecturas van por lote: desafíos de la cohorte, resultados e intentos
  pendientes de los alumnos de la página.
- **La nota guardada en el intento es la vigente**; lo anterior va a `challenges_grade_revision`, que solo
  se inserta. Así los lectores de hoy (`ofStudent`, `roadmap`) no cambian.
- **Anular (segunda entrega) es una marca** (`annulled_at`, `annulled_by`) sobre un intento `GRADED`, no un estado nuevo del
  `spi`. Un solo lugar define "intento válido" (corregido y sin anular) y lo usan el resultado, el
  presupuesto, "ya aprobó" y la planilla.
- **Un solo servicio, `GradeCorrector`**, hace corregir y anular en una transacción:
  1. los bloqueos, en el orden que ya usa `AttemptService.openLocked` (`challenges/domain/port/RowLocks.java`): desafío
     (compartido), resultado, intento, cohorte `FOR SHARE` con `CohortMemberships.confirmStudying`, contenido (solo T9) y,
     al final, la cuenta de `economy`. Cada fila se relee al bloquearla. La hora se toma después de `confirmStudying`;
  2. pedido repetido (por `id`) antes que nada; después, revisión esperada y estado;
  3. nota, aprobado y experiencia con el umbral y los premios congelados; resultado recalculado desde los
     intentos válidos (camino propio: `Result.settle` no deja bajar un aprobado, y sigue sin dejar);
  4. `ChallengeStakes.adjust`, la cuenta al final;
  5. la revisión, con lo que `economy` movió de verdad, y los eventos.
- **Las monedas siguen una sola fórmula**, la de `spec.md` ("La cuenta de las monedas"). `challenges` decide si cambió el
  veredicto y calcula *lo que corresponde*; `economy` resta los asientos de ese intento desde su propio libro, corta y
  dice cuánto movió y cuánto quedó pagado. **Sin cambio de veredicto no se llama a `economy`:** la constancia es la
  revisión.
- **Lo no recuperado** queda en `challenges_attempt.unrecovered_coins` y se resta solo al pagar **otro** intento. El mismo
  ya lo tiene en sus asientos: restarlo dos veces era el error de la versión anterior.
- **El premio y la vida se deciden al cerrar**, no al abrir. `AttemptCloser` mira, con el resultado bloqueado, si otro
  intento `NORMAL` válido está aprobado, y vuelve a escribir `rewards_suppressed`; corregir hace lo mismo cuando cambia
  el veredicto. Si otro aprobó y este desaprueba, `settle` lleva `keepLife` y la reserva se libera con el motivo
  `ALREADY_PASSED` (decidido, pregunta 4).
- **Qué vida se mueve al corregir** sale de la reserva del intento y de los asientos de vida que ya tiene, con sus ajustes:
  nunca queda en más de una perdida ni en más de una dada. De la reserva: `PASSED` se puede perder, `COMMITTED` se puede
  devolver, y `CANCELLED`, `ACCOUNT_CLOSED` (retiro) y `ALREADY_PASSED` no se tocan. En uno de recuperación, de si
  devolvió una.

## Contratos

### API (`/api/v1/challenges`)

| Endpoint | Acceso | Sale |
|---|---|---|
| `GET /cohorts/{id}/grades?page=&size=` | `challenges.results.read` + papel, o administrador | 200 `{challenges: [...], students: página}` |
| `GET /cohorts/{id}/grades/me` | `challenges.attempts.self` | 200 su fila |
| `POST /attempts/{id}/corrections` | `challenges.results.correct` + papel de escritura | 200 `CorrectionResponse`; 400; 409 |
| `POST /attempts/{id}/annulment` | igual | igual |
| `GET /attempts/{id}/revisions` | el dueño, o quien ve resultados | 200 lista, la más nueva primero |

- `corrections`: `{id, expectedRevision, score, reason}`; `annulment`: `{id, expectedRevision, reason}`.
  `id` es un UUID que pone quien llama. Motivo recortado, de 1 a 500 caracteres.
- `CorrectionResponse`: `{attemptId, revision, before: {score, passed, gradeNotice}, after: {score, passed, gradeNotice},
  coinsMoved, coinsNotRecovered, xpMoved, livesMoved, resultStatus, otherPassedAttempt, finalStatusLoaded}`.
  `finalStatusLoaded` se suma con T8. `before` es nulo si no tenía nota. Cada revisión trae el mismo par `before` y
  `after`.
- `gradeNotice` es `"ORIENTATIVE"` o no viene, pegado a la nota de la que habla. Al alumno no le llega ni nulo.
- Con `?preview=true` valida y calcula lo mismo, y deshace la transacción: es lo que la pantalla muestra
  antes de confirmar. No publica eventos.
- Celda: `{challengeId, status, countedScore, attemptId, attempts, gradingPending, corrected,
  gradeNotice}`. Fila: datos
  de `RosterStudent`, `finalScore`, `finalGradeStatus`, `finalStatus` (la condición) y las celdas.
- La planilla del alumno usa la misma regla y no muestra desafíos que él no puede ver.
- Un intento tiene hasta 50 revisiones; la siguiente es 409.

### Datos

- Toda migración lleva una fecha posterior a la última de `develop` al juntar (hoy `V202612240100`).
- `db/migration/challenges`: `challenges_attempt` suma `revision` (0) y `unrecovered_coins numeric(12,2)` (0, no negativo); con la
  segunda entrega, `annulled_at` y `annulled_by`, con `CHECK` de que solo se anula lo corregido.
  `challenges_grade_revision`: `id` (el del pedido), `organization_id`, `attempt_id`, `number`, `kind`
  (`CORRECTION`, `ANNULMENT` y, con T9, `MANUAL_GRADE`, la única sin valores anteriores), `reason varchar(500)`, antes y después de nota, aprobado y experiencia,
  monedas y vidas movidas, monedas sin recuperar, `created_by`, `created_at`. Único
  `(organization_id, attempt_id, number)`.
- `db/migration/economy`: tipos `CHALLENGE_ADJUST_CREDIT` y `CHALLENGE_ADJUST_DEBIT` de moneda y de vida en
  los `CHECK`; `economy_settlement_adjustment` (constancia: revisión, cuenta, **intento**, lo pedido y los asientos que
  dejó; con el intento se suman sus asientos), único `(organization_id, revision_id)`, también
  cuando no movió nada. El motivo `ALREADY_PASSED` en el `CHECK` de `economy_life_hold`. `Settlement` sigue inmutable.

### `spi`

- `economy.spi.ChallengeStakes.adjust(SettlementAdjustment)`: `{revisionId, attemptId, cohortId, studentId,
  passed, targetCoins, lifeOutcome (LOST, NOT_LOST, RECOVERED, NOT_RECOVERED, UNTOUCHED), description}` →
  `{coinsMoved, coinsKept, livesMoved, repeated}`. `coinsKept` es lo que el intento sigue teniendo pagado: si quedó
  desaprobado, es lo no recuperado. `MANDATORY`. Misma revisión con otro contenido, 409. Primero
  asegura la cuenta con `AccountOpener.ensure`, como `settle`: si el alumno cursa y estaba cerrada, la reabre; con la
  cohorte archivada o el alumno retirado, 409.
  El débito se corta en las monedas disponibles; la vida, en las no reservadas y en `PAR-12`.
- `economy.spi.ChallengeSettlement` suma `keepLife`, con un constructor sin él para quien ya lo usa.
- `challenges.spi.ChallengeContent.lockForManualGrade(UUID attemptId)` → `boolean`, por defecto `false`. Se llama con el
  resultado y el intento bloqueados: dice si el docente puede poner la nota y deja frenada cualquier entrega nueva hasta
  el fin de la transacción. Solo `practical` lo implementa.
- `challenges.spi.event.AttemptCorrected` `{organizationId, attemptId, revisionId, cohortId, challengeId,
  studentId, annulled, occurredAt}`. **No se reusa `AttemptGraded`**: `reporting` y `notifications` lo
  cuentan una vez por intento. `ChallengeResultChanged` sale si cambia el estado.
- `ChallengeResults.gradedAttempts` deja de contar los anulados: puede bajar, y su comentario se corrige.
- `courses.spi.FinalStatuses.of(cohortId, studentIds)`: la condición cargada. Solo lectura.

## Qué se toca

| Módulo | Cambio |
|---|---|
| `challenges` | Planilla, `GradeCorrector`, "intento válido", premio al cerrar, permiso, evento |
| `economy` | `adjust`, tipos de asiento, constancia, `EconomyInvariants` |
| `courses` | Un lector en `spi` |
| `notifications` | `ATTEMPT_CORRECTED`, único por revisión |
| `reporting` | Escucha `AttemptCorrected` y vuelve a copiar los números |
| `practical` | `lockForManualGrade`, y que repetir mire el intento con el espacio bloqueado (T9) |
| `roadmap` | Nada: calcula al leer. Suma un test |

## Con qué choca

- **`grading-confianza`** (su spec y su T13 ya están en `develop`; T14 falta): no se cambia. Su lista de entregas para mirar es donde
  el docente encuentra qué corregir. La corrección de acá tiene que estar **antes de usar prácticos que deciden una
  aprobación**. `GradeNotice` ya existe y acá se amplía. T9 va después de su T14, porque
  cambia "repetir", y de `practical/T8`. Su spec nombra T1 a T3 como lo que hace falta: ahora es T1, T10, T2, T3 y T9.
- **`practical`** (sus entregas todavía no están en el código): cuando muestre la nota de una entrega tiene que decir que
  es la automática y tomar de `challenges` la vigente. Va en la tarea de `practical` que haga esa pantalla.
- **`theoretical-correccion`:** sin cambios. Con la clave visible solo al aprobar, una corrección puede
  mostrarla u ocultarla.
- **`courses-padron-e-invitaciones` y `courses-contenidos`:** no comparten archivos salvo `courses.spi`,
  donde cada una suma el suyo, `PLAN.md` y el mapa. Orden sugerido entre las tres: T1, T10, T2 y T3 de esta y la primera entrega
  de material; después la lista del curso; al final T9 y los archivos.
- **`market`:** devolver una compra después de una corrección acredita normalmente; lo no recuperado no se
  cobra de ahí.

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1, 2, 3 | `CourseGradeTest` |
| 4, 5, 6 | `PlanillaIT` (cuenta consultas) |
| 7 a 13 | `CorregirNotaIT`, `CorrectionRulesTest` (la tabla de monedas, fila por fila), `AjusteDeLiquidacionIT`, `AjusteDeVidasIT` |
| 30 | `AjusteDeVidasIT`, `CorregirNotaIT` |
| 31, 32 | `PremioAlCerrarIT` (la regla), `CorregirNotaIT` (con la corrección de verdad) |
| 33 | `CorregirNotaIT` |
| 14 a 17 | `AnularIntentoIT` |
| 18, 19, 20 | `CorregirConcurrenteIT` (hilos y transacciones reales) |
| 23, 24, 25 | `CorregirPracticoIT`, con el contenido `PRACTICAL` de prueba de `challenges` |
| 26 | `NotaSinCorreccionIT`, en `practical` |
| 27 | `NotaSinCorreccionConcurrenteIT`, en `practical`, con hilos y transacciones reales |
| 28, 29 | `GradeNoticeTest`, `CorregirPracticoIT`; la celda, en `PlanillaIT` |
| 21 | `AvisoDeCorreccionIT`, `ActividadPorEventosIT` |
| 22 | `CondicionFinalEnPlanillaIT` |

## Riesgos

- **Plata y vidas** (zona de lectura completa). Una diferencia mal calculada crea o borra monedas. Se cubre
  con `EconomyInvariants` después de cada test, la tabla de casos y una secuencia larga de idas y vueltas.
- **Un lugar que siga contando anulados.** Hoy hay tres consultas en `AttemptService` y `ChallengeService`;
  T4 las pasa todas por la misma definición.
- **El alumno gasta rápido.** Con lo decidido en la pregunta 1, quien gasta antes de la corrección sale
  ganando. Queda a la vista del docente.
- **Aviso perdido a `reporting`:** los números se copian de `challenges` en el siguiente evento del alumno.
- **Alumno retirado con una nota mal puesta:** no se corrige. Si vuelve a cursar, sí.

## Decisiones

`PLAN.md` §11 n.º 620 a 631 y 657 a 659.
