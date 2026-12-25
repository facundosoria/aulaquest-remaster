# Corrección manual de las preguntas abiertas

El docente carga preguntas abiertas, el alumno las responde y la nota sale cuando alguien del personal las
corrige.

## Partes

- Cargar una abierta: en el banco, `type: OPEN_ANSWER`, con consigna (`payload.instructions`, la ve el alumno) y
  rúbrica (`answerKey.rubric`, nunca) optativas ([`banco-teorico.md`](banco-teorico.md)).
- En corrección: un intento entregado o vencido con una abierta respondida queda `OPEN` con `gradingPending`,
  sin nota, monedas ni XP.
- Lista de pendientes: `GET /api/v1/theoretical/cohorts/{cohortId}/gradings?challengeId=&page=&size=`, del
  entregado primero al último, `PENDING` o `UNPUBLISHED` (nota guardada y sin publicar).
- Corregir: `PUT /api/v1/theoretical/attempts/{attemptId}/grading` con `{scores: [{position, points, feedback}]}`,
  todas las abiertas respondidas de una vez. Publica la nota, las monedas, la XP y la vida.
- Revisión: `GET /api/v1/theoretical/attempts/{attemptId}/review`. El alumno ve la devolución con el intento
  corregido; los puntos, según `correctionRelease`; la rúbrica, nunca.

## Cómo se llega

Pantalla: el front en modo monolito usa estas rutas en la cola de corrección del docente.

Solo backend. Corrigen el docente y el gestor de la cohorte (`theoretical.attempts.grade`); la lista la ven
además el de solo lectura y el administrador. Sin papel, 403; otra organización, 404.

Código: `backend/.../theoretical` (`ManualGradingController`, `ManualGradingService`, `PendingGradingService`,
`GradingRules`, `TheoreticalContent`, `AttemptContentService`); la tabla es `theoretical_grading`.

## Cómo se prueba

Punta a punta, con la app levantada: `cd e2e && npx playwright test desafio-abierto`.

Tests: `AbiertasIT`, `EnCorreccionTeoricaIT`, `GradingRulesTest`, `CorregirIT`, `CorregirConcurrenteIT`,
`PublicarNotaIT`, `ColaCorreccionIT`, `RevisionAbiertasIT`, `AislamientoTeoricoIT`.

## Qué prueba que funciona

- Al entregar, `gradingPending: true` y `score: null`; después de corregir, `GRADED` con la nota, las monedas en
  la cuenta, un aviso `ATTEMPT_GRADED` y la devolución en la revisión.
- El cuerpo que recibe el alumno nunca tiene el texto de la rúbrica.

## Cuidados

- Repetir el mismo guardado es 200 y no mueve nada; con otro contenido, 409. Una nota guardada no se cambia.
- Una fila `UNPUBLISHED` se destraba repitiendo el guardado igual (la revisión del personal muestra lo guardado).
- Si el alumno fue retirado, el guardado responde `CANCELLED` y libera la vida. Si el intento ya se había
  cancelado antes (el retirado volvió a entregar), el guardado es 409.
- Mientras no se corrija, el alumno no puede abrir otro intento del desafío y la cohorte no se archiva.
