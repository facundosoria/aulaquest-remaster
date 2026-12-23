# Plan: corrección manual de las preguntas abiertas

**Aprobado por el dueño el 2026-12-23.** Rutas abreviadas como en `spec.md`.

## Enfoque

- **Sin estado nuevo del intento.** `theoretical` contesta `PENDING` en `startGrading` y avisa con
  `AttemptCompletion.complete`; `challenges` ya hace el resto (`challenges/spi/package-info.java`,
  "Corrección asíncrona"). `theoretical` sigue sin publicar ni escuchar eventos.
- **Una tabla, `theoretical_grading`**, una fila por intento que tuvo que esperar. Es la lista del
  docente y la fila que se bloquea al corregir. Los puntos van en la columna `earned` que ya existe y
  la devolución en una columna nueva.
- **Guardar y publicar son dos transacciones**, porque `complete` abre la suya y quien llama no puede
  tener filas bloqueadas:
  1. Se bloquea la fila de `theoretical_grading` (y se relee), se valida, se escriben puntos y
     devoluciones, `graded_at` y `graded_by`. Commit. No se usa `AttemptLocks` (además rechazaría).
  2. `AttemptCompletion.complete(attemptId)`; al volver, `done_at`.
- **Si el paso 2 falla**, la fila queda sin `done_at`: se ve como `UNPUBLISHED` y repetir el mismo
  guardado reintenta. No hay tarea programada.
- `startGrading` crea la fila si no está (única por intento) y, si ya está corregida, contesta
  `READY` y marca `done_at` en la transacción de `challenges`. No bloquea la fila: el orden
  intento y después `theoretical` queda como está.
- `grade` recalcula las automáticas como hoy y, en las abiertas, toma lo que puso el docente; sin
  texto, 0. Una abierta con texto y sin puntos es `IllegalStateException` (no debería llegar).
- El orden de los bloqueos no cambia: la corrección solo bloquea su fila y la suelta antes de
  `complete`.

## Contratos

### API (`/api/v1/theoretical`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/gradings?challengeId=&page=&size=` | `theoretical.attempts.read` + papel, o `theoretical.compositions.read-all` | — | 200 `PageResponse<GradingSummaryResponse>` |
| `PUT /attempts/{attemptId}/grading` | `theoretical.attempts.grade` + papel de escritura | `GradingRequest` | 200 `GradingResponse`; 400; 409 |
| `GET /attempts/{attemptId}/review` (existe) | como hoy, y el dueño también con el intento en corrección | — | suma `gradingPending` y, por pregunta, `feedback` |

- `GradingRequest`: `{scores: [{position, points, feedback?}]}`, de 1 a 100 elementos. La devolución
  se recorta; en blanco es sin devolución; se cuenta en caracteres.
- `GradingResponse`: `{attemptId, outcome}` con `outcome` `GRADED` o `CANCELLED`, leído de
  `AttemptDirectory` después de `complete`.
- `GradingSummaryResponse`: `{attemptId, challengeId, challengeTitle, studentId, studentName,
  submittedAt, openQuestions, state}` con `state` `PENDING` o `UNPUBLISHED`. `studentName` sale de
  `courses.spi.CohortRoster` y es nulo si ya no cursa. Una fila cuyo intento ya no está abierto no se
  muestra.
- El detalle para corregir es la revisión del personal que ya existe: trae la respuesta, los puntos
  posibles y la clave (ahí, la rúbrica).
- Comparar un guardado repetido: mismas posiciones, puntos iguales como números y devoluciones
  iguales después de recortar.
- 409 `conflict`: intento que no está en corrección, o corregido con otro contenido.

### Datos (migración en `db/migration/theoretical`)

- `theoretical_question`: el `CHECK` del tipo suma `OPEN_ANSWER`.
- `theoretical_attempt_question`: `feedback varchar(2000)`.
- `theoretical_grading`: `id`, `organization_id`, `attempt_id`, `cohort_id`, `challenge_id`,
  `student_id`, `submitted_at`, `open_questions`, `graded_by`, `graded_at`, `done_at`. Único
  `(organization_id, attempt_id)`; índice `(organization_id, cohort_id, submitted_at, id)` donde
  `done_at` es nulo. Sin claves foráneas a otros módulos.

### `spi`

- `challenges.spi.event.AttemptGraded` suma `Instant studentActedAt`: la hora en que se pidió la
  corrección si el intento esperó, y si no, `occurredAt`. Se agrega un constructor con la forma
  anterior (`studentActedAt = occurredAt`) para no tocar tests que ya existen.
  `reporting` usa `studentActedAt` en `ActivityRecorder.attempted`.
- `theoretical` no suma `spi`.

## Qué se toca

| Parte | Cambio |
|---|---|
| `theoretical` | Tipo nuevo, tabla, `startGrading`, `grade`, dos endpoints, revisión, permiso |
| `challenges` | `AttemptGraded` y quien lo publica; un lector de la hora en `Attempt` |
| `reporting` | El oyente usa la hora de la entrega |
| `docs/mapa-funcionalidades`, `e2e` | Entrada nueva y recorrido |

Orden de entrega: T1 es independiente. Con T2 hay preguntas abiertas en el banco, pero no se puede
publicar un desafío que las use. Sigue bloqueado hasta T4, cuando el docente ya puede corregir: así nunca
queda en `develop` un intento que nadie pueda resolver.

## Cómo se verifica

| Criterios de la spec | Verificación |
|---|---|
| 1, 2 | `QuestionShapesTest`, `PublicViewTest`, `AbiertasIT` |
| 3, 4, 5 | `EnCorreccionTeoricaIT` |
| 6, 16 | `RevisionAbiertasIT` |
| 7, 8, 9, 11, 12, 13 | `CorregirIT`, `GradingRulesTest` |
| 10 | `CorregirConcurrenteIT` (hilos y transacciones reales) |
| 14 | `TheoreticalAccessTest`, `ColaCorreccionIT`, `CorregirIT` |
| 15 | `ColaCorreccionIT`, `CorregirIT` |
| 17 | `ActividadPorEventosIT` |
| 18 | `e2e/tests/desafio-abierto.spec.ts` |

## Riesgos

- **Primer uso real de la corrección asíncrona.** Los tests de `challenges` la prueban con un
  contenido de mentira. Se nota en `EnCorreccionTeoricaIT`.
- **La rúbrica viaja al alumno** por la revisión, que hoy manda la clave entera cuando la corrección
  es visible. Se corta en T2, antes de que exista un intento con abiertas, con su test.
- **Intentos olvidados** bloquean el archivo de la cohorte y nadie avisa. Depende de la pregunta 1.
- **La lista filtra filas** cuyo intento ya no está abierto (un retirado que volvió a entregar): una
  página puede venir incompleta. Es raro y la fila desaparece al corregirla.
- **Retirado y reinscripto antes de la corrección** no pierde la vida aunque desapruebe, porque el retiro
  ya liberó la reserva (`ACCOUNT_CLOSED`); la espera al docente agranda la ventana. Es de `challenges` y
  `economy`: lo decide el dueño (revisión de T3).

## Decisiones (aprobadas con la spec, `PLAN.md` §11 n.º 390)

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| Se corrige el intento entero en un guardado | Sin estado a medias, sin reclamo de trabajos y con una sola regla para dos docentes | Puntaje de a una, como el viejo (`th/services/ManualGradingService.java:154-160`) |
| Sin tomar ni soltar trabajos; gana el primero que guarda | El viejo tampoco lo tenía | Reserva con vencimiento |
| La abierta sin responder o en blanco vale 0 sola | No hay nada que leer. Cambia respecto de `th/services/GradingService.java:176-178` | Que la puntúe el docente |
| Sin abiertas respondidas, el intento se cierra en el momento | Como el viejo sin ninguna respuesta (`th/services/EvaluationService.java:784-794`), por pregunta | Esperar al docente igual |
| La devolución es por pregunta | Como el viejo | Una sola por intento |
| Se ve el alumno al corregir | Como el viejo desde D25 (`th/dtos/corrections/PendingCorrectionResponse.java:13`) | Corrección a ciegas |
| Permiso nuevo `theoretical.attempts.grade` | Ver respuestas y ponerles nota no es lo mismo | Reusar `compositions.write` |
| Consigna y rúbrica de hasta 5.000 caracteres | El viejo solo tenía el tope del JSON total (`th-props:503`) | Sin tope propio |
| El tope de la respuesta abierta se mide en el texto; el del JSON sube para este tipo | 5.000 caracteres con saltos de línea pasan de 5.000 serializados | Dejar el tope común y aceptar menos texto |
| La última actividad es la hora de la entrega, en el evento `AttemptGraded` | Es lo que hizo el alumno | Un evento nuevo al entregar (mostraría la entrega antes de corregir; más código) |
| Sin tarea que reintente publicar | La fila queda a la vista y el mismo guardado la publica | Una tarea programada |
