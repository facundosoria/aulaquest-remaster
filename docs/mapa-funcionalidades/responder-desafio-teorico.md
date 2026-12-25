# Responder un desafío teórico

El alumno, con un intento abierto, ve sus preguntas sin la clave, guarda sus respuestas de a una y
entrega; después ve la revisión (con la corrección si el desafío la libera).

## Partes

- Preguntas: `GET /api/v1/theoretical/attempts/{attemptId}/questions` → `[{position, type,
  statement, points, payload, answer}]` con `Cache-Control: no-store`. El `payload` es la
  proyección pública (`PublicView`): nunca la clave. Lo sorteado y el orden mostrado (emparejar y
  ordenar) quedan guardados al abrir; ordenar nunca sale en el orden correcto.
- Guardar: `PUT .../attempts/{attemptId}/answers/{position}` con `{answer}` (200 con `savedAt`).
  Guardar otra vez reemplaza. La respuesta tiene la forma de su tipo y hasta 5.000 caracteres (400; en la abierta se cuentan
  los del texto);
  cerrado o vencido, 409 `attempt-closed`.
- Entregar: por `challenges` (ver [`intentos.md`](intentos.md)); corrige con la versión que vio el
  alumno: lo obtenido por pregunta es puntos × fracción a dos decimales y la nota, de 0 a 100.
- En corrección: si al entregar (o vencer) hay una abierta con texto, el intento queda `OPEN` con
  `gradingPending`, sin nota ni premio, con la vida reservada, y se anota en `theoretical_grading`
  (`startGrading`). Sin texto en ninguna, se cierra en el momento y las abiertas valen 0.
  Test: `EnCorreccionTeoricaIT`.
- Pendientes: `GET .../cohorts/{cohortId}/gradings?challengeId=&page=&size=` (`PendingGradingService`), del que
  se entregó primero al último, `PENDING` o `UNPUBLISHED`; la ve el personal con papel o el administrador.
  Test: `ColaCorreccionIT`.
- Corregir: `PUT .../attempts/{attemptId}/grading` con `{scores: [{position, points, feedback}]}`,
  una entrada por cada abierta con texto (200 con `{attemptId, outcome}`: `GRADED` o `CANCELLED`).
  Docente o gestor de la cohorte (`theoretical.attempts.grade`). Publica la nota en el momento;
  repetir lo mismo es 200 y otra cosa, 409. Test: `CorregirIT`, `CorregirConcurrenteIT`.
- Revisión: `GET .../attempts/{attemptId}/review` (`no-store`). El dueño, con el intento cerrado o en
  corrección (`gradingPending`): sus preguntas y respuestas, y `earned` y `answerKey` solo si la corrección es
  visible (`ON_PASS`, `AFTER_DUE_DATE`, `NEVER`); abierto, 409. La devolución del docente (`feedback`) la ve con el
  intento `GRADED`, se vea o no la corrección. De una abierta el alumno nunca recibe `answerKey` (es la rúbrica). El
  personal con papel (o el administrador): todo, también lo guardado sin publicar. Test: `RevisionIT`,
  `RevisionAbiertasIT`.

| Tipo | Respuesta |
|---|---|
| Opción múltiple | `{selected: [ids]}` |
| Verdadero o falso | `{value: true}` |
| Respuesta corta | `{text}` |
| Numérica | `{value: 3.14}` |
| Emparejar | `{pairs: {izquierda: derecha}}` |
| Ordenar | `{order: [ids]}` |
| Abierta | `{text}` |

## Cómo se llega

Pantalla: el front en modo monolito rinde el desafío y muestra la revisión contra estas rutas.

Solo backend. Preguntas y respuestas: el alumno dueño del intento (`theoretical.attempts.self`);
otro alumno, 404. Revisión: el dueño, o el personal con papel en la cohorte
(`theoretical.attempts.read`); sin papel, 403.

Código: `backend/.../theoretical` (`AttemptContentController`, `AttemptContentService`,
`AttemptQuestionView` — `forStudent` no recibe la clave —, `TheoreticalContent`; correctores en
`domain/grading`). Guardar pide `challenges.spi.AttemptLocks.lockOpen` antes de escribir.

## Cómo se prueba

Punta a punta, con la app levantada: `cd e2e && npx playwright test desafio-teorico`. A mano:

```
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<desafio>/attempts
curl -b alumno.jar http://localhost:8080/api/v1/theoretical/attempts/<intento>/questions
curl -b alumno.jar -X PUT -H 'Content-Type: application/json' -d '{"answer":{"value":true}}' \
  http://localhost:8080/api/v1/theoretical/attempts/<intento>/answers/1
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/attempts/<intento>/submit
curl -b alumno.jar http://localhost:8080/api/v1/theoretical/attempts/<intento>/review
```

Tests: `PreguntasDelIntentoIT` (busca los valores de la clave en el cuerpo crudo), `RespuestasIT`,
`RespuestasConcurrentesIT`, `CorreccionIT`, `RevisionIT`, `AislamientoTeoricoIT`, los
`*CorrectorTest` y `GradeTest`.

## Qué prueba que funciona

- El cuerpo de las preguntas no tiene `answerKey`, `accepted`, `correct` ni ningún valor de la clave.
- Con `ON_PASS`, la revisión de un intento aprobado trae `answerKey` y `earned`; la de uno
  desaprobado, no.

## Cuidados

- Una respuesta que llega después de entregar el mismo intento da 409 y no queda guardada.
