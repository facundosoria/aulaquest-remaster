# Plan: planilla, corregir y anular

**Propuesta, sin aprobar.** Rutas abreviadas como en `spec.md`.

## Enfoque

- **Primero lo que necesitan los prácticos.** La primera entrega (T1 a T3) es solo corregir. Trabaja sobre el intento de
  `challenges`, que es igual para teóricos y prácticos: no espera a `practical` ni lo toca. Contesta la pregunta n.º 1 de
  `docs/specs/grading-confianza/spec.md`.
- **El corrector no pisa al docente.** `AttemptCompletion.complete` sobre un intento cerrado ya no hace nada; se fija
  con un test. `practical` conserva la nota automática como dato suyo; la que vale se lee de `challenges`.
- **La planilla se calcula al leer.** Sin tabla ni caché. Una regla pura (`CourseGrade`) recibe las celdas
  de un alumno y da nota y estado. Las lecturas van por lote: desafíos de la cohorte, resultados e intentos
  pendientes de los alumnos de la página.
- **La nota guardada en el intento es la vigente**; lo anterior va a `challenges_grade_revision`, que solo
  se inserta. Así los lectores de hoy (`ofStudent`, `roadmap`) no cambian.
- **Anular (segunda entrega) es una marca** (`annulled_at`, `annulled_by`) sobre un intento `GRADED`, no un estado nuevo del
  `spi`. Un solo lugar define "intento válido" (corregido y sin anular) y lo usan el resultado, el
  presupuesto, "ya aprobó" y la planilla.
- **Un solo servicio, `GradeCorrector`**, hace corregir y anular en una transacción:
  1. cohorte `FOR SHARE` con `CohortMemberships.confirmStudying`; después resultado e intento, y se
     releen. Es el orden de hoy. La hora se toma acá;
  2. pedido repetido (por `id`) antes que nada; después, revisión esperada y estado;
  3. nota, aprobado y experiencia con el umbral y los premios congelados; resultado recalculado desde los
     intentos válidos (camino propio: `Result.settle` no deja bajar un aprobado, y sigue sin dejar);
  4. `ChallengeStakes.adjust`, la cuenta al final;
  5. la revisión, con lo que `economy` movió de verdad, y los eventos.
- **`economy` calcula la diferencia desde su propio libro:** lo que corresponde menos la suma de los
  asientos de ese intento. Ir y volver no acumula errores. Reemplaza a los "estados" del viejo.
- **No se paga dos veces.** Lo no recuperado queda en `challenges_attempt.unrecovered_coins`. Al cobrar
  (corregir o cerrar), el premio es el congelado menos lo no recuperado del alumno en ese desafío, y es 0 si
  otro intento válido ya aprobó. Eso obliga a que `AttemptCloser` lo mire **al cerrar** además de al abrir:
  una corrección puede aprobar el desafío mientras el alumno tiene otro intento abierto.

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
- `CorrectionResponse`: `{attemptId, revision, scoreBefore, scoreAfter, passedBefore, passedAfter,
  coinsMoved, coinsNotRecovered, xpMoved, livesMoved, resultStatus, otherPassedAttempt, finalStatusLoaded}`.
  `finalStatusLoaded` se suma con T8.
- Con `?preview=true` valida y calcula lo mismo, y deshace la transacción: es lo que la pantalla muestra
  antes de confirmar. No publica eventos.
- Celda: `{challengeId, status, countedScore, attemptId, attempts, gradingPending, corrected}`. Fila: datos
  de `RosterStudent`, `finalScore`, `finalGradeStatus`, `finalStatus` (la condición) y las celdas.
- La planilla del alumno usa la misma regla y no muestra desafíos que él no puede ver.
- Un intento tiene hasta 50 revisiones; la siguiente es 409.

### Datos

- `db/migration/challenges`: `challenges_attempt` suma `revision` (0) y `unrecovered_coins` (0, no negativo); con la
  segunda entrega, `annulled_at` y `annulled_by`, con `CHECK` de que solo se anula lo corregido.
  `challenges_grade_revision`: `id` (el del pedido), `organization_id`, `attempt_id`, `number`, `kind`
  (`CORRECTION`, `ANNULMENT`), `reason varchar(500)`, antes y después de nota, aprobado y experiencia,
  monedas y vidas movidas, monedas sin recuperar, `created_by`, `created_at`. Único
  `(organization_id, attempt_id, number)`.
- `db/migration/economy`: tipos `CHALLENGE_ADJUST_CREDIT` y `CHALLENGE_ADJUST_DEBIT` de moneda y de vida en
  los `CHECK`; `economy_settlement_adjustment` (constancia), único `(organization_id, revision_id)`, también
  cuando no movió nada. `Settlement` sigue inmutable.

### `spi`

- `economy.spi.ChallengeStakes.adjust(SettlementAdjustment)`: `{revisionId, attemptId, cohortId, studentId,
  targetCoins, lifeOutcome (LOST, NOT_LOST, RECOVERED, NOT_RECOVERED, UNTOUCHED), description}` →
  `{coinsMoved, coinsMissing, livesMoved, repeated}`. `MANDATORY`. Misma revisión con otro contenido, 409.
  El débito se corta en las monedas disponibles; la vida, en las no reservadas y en `PAR-12`.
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
| `roadmap` | Nada: calcula al leer. Suma un test |

## Con qué choca

- **`grading-confianza`** (rama `tarea/grading-confianza-spec`): no se cambia. Su lista de entregas para mirar es donde
  el docente encuentra qué corregir. La corrección de acá tiene que estar **antes de usar prácticos que deciden una
  aprobación**.
- **`practical`** (sus entregas todavía no están en el código): cuando muestre la nota de una entrega tiene que decir que
  es la automática y tomar de `challenges` la vigente. Va en la tarea de `practical` que haga esa pantalla.
- **`theoretical-correccion`:** sin cambios. Con la clave visible solo al aprobar, una corrección puede
  mostrarla u ocultarla.
- **`courses-padron-e-invitaciones` y `courses-contenidos`:** no comparten archivos salvo `courses.spi`,
  donde cada una suma el suyo, `PLAN.md` y el mapa.
- **`market`:** devolver una compra después de una corrección acredita normalmente; lo no recuperado no se
  cobra de ahí.

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1, 2, 3 | `CourseGradeTest` |
| 4, 5, 6 | `PlanillaIT` (cuenta consultas) |
| 7 a 13 | `CorregirNotaIT`, `CorrectionRulesTest`, `AjusteDeLiquidacionIT` |
| 14 a 17 | `AnularIntentoIT` |
| 18, 19, 20 | `CorregirConcurrenteIT` (hilos y transacciones reales) |
| 23, 24, 25 | `CorregirPracticoIT`, con el contenido `PRACTICAL` de prueba de `challenges` |
| 21 | `AvisoDeCorreccionIT`, `ActividadPorEventosIT` |
| 22 | `CondicionFinalEnPlanillaIT` |

## Riesgos

- **Plata y vidas** (zona de lectura completa). Una diferencia mal calculada crea o borra monedas. Se cubre
  con `EconomyInvariants` después de cada test y una secuencia larga de idas y vueltas.
- **Un lugar que siga contando anulados.** Hoy hay tres consultas en `AttemptService` y `ChallengeService`;
  T4 las pasa todas por la misma definición.
- **El alumno gasta rápido.** Con la recomendación de la pregunta 1, quien gasta antes de la corrección sale
  ganando. Queda a la vista del docente.
- **Aviso perdido a `reporting`:** los números se copian de `challenges` en el siguiente evento del alumno.
- **Alumno retirado con una nota mal puesta:** no se corrige. Si vuelve a cursar, sí.

## Decisiones

`PLAN.md` §11 n.º 620 a 631 y 657.
