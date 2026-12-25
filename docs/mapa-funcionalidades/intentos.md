# Intentos de un desafío

El alumno abre un intento de un desafío publicado, lo responde en el módulo del tipo y lo entrega;
`challenges` lo corrige (en el momento o, si el contenido todavía no tiene la nota, cuando avisa),
paga monedas y XP y pone o devuelve la vida en juego.

## Partes

- Abrir: `POST /api/v1/challenges/challenges/{id}/attempts`. 201 con el intento nuevo; si ya tenía
  uno abierto y en hora, 200 con el mismo. Antes de abrir cierra uno vencido. Congela las monedas
  (`PAR-03` o las del desafío) y la XP máxima (`PAR-01` o la del desafío) del momento.
- Vida en juego: desde el intento `2 + retries`, si todavía no aprobó (`economy.spi.ChallengeStakes`).
  Sin vidas, 409 `no-lives-left`.
- Entregar: `POST /api/v1/challenges/attempts/{id}/submit` → 200 con `score`, `passed`,
  `coinsAwarded`, `xpAwarded`, `lifeLost`. Entregar otra vez un intento cerrado devuelve lo mismo.
- En corrección: si el contenido contesta `PENDING` (`ChallengeContent.startGrading`), entregar o
  vencer deja el intento `OPEN` con `gradingPending: true`, sin nota ni liquidación. No se puede
  escribir en él (409 `attempt-closed`), no vence, abrir devuelve ese mismo y frena el archivo del
  desafío y de la cohorte. Se cierra cuando el contenido avisa (`AttemptCompletion.complete`) o si
  otra entrega encuentra la nota lista. Hoy ningún módulo contesta `PENDING`: llega con `practical`.
- Ver: `GET /api/v1/challenges/attempts/{id}` (el dueño o el personal con papel) y
  `GET .../challenges/{id}/attempts/me`. Cuando el personal ve el intento de un práctico con nota, trae
  `gradeNotice: "ORIENTATIVE"`; al alumno el campo no le llega.
- Vencimiento: con tiempo o fecha límite, `expiresAt`. La tarea `AttemptExpiryJob` (cada minuto)
  los cierra corregidos (`closedBy: EXPIRY`) o los deja en corrección; el primer acceso a uno vencido
  también.
- Un alumno que ya no cursa: el intento se cancela (`CANCELLED`) y la vida vuelve.
- Recompensa: aprobar paga monedas (`CHALLENGE_CREDIT`) y XP `round(máx × nota / 100)`, con tope
  `máx − 1` si la nota no es 100; solo la primera aprobación. Desaprobar con vida en juego la pierde
  (`CHALLENGE_DEBIT`).
- El premio y la vida se deciden **al cerrar**: si otro intento normal ya tiene aprobado el desafío, este no paga ni
  da XP, y desaprobado no pierde la vida que puso (`ALREADY_PASSED`); si el aprobado dejó de estarlo, paga. Del premio
  se resta lo no recuperado de los otros intentos (`PrizeDue`, `challenges-notas/T2`).
- **Corregir la nota** (`POST /api/v1/challenges/attempts/{id}/corrections`, con `?preview=true` para ver qué
  pasaría; `CorrectionController`, `GradeCorrector`; `challenges-notas/T3`): el gestor o el
  docente con papel de escritura cambia la nota de un intento corregido, con motivo. Se acomodan experiencia y
  resultado y, si cambia el veredicto, monedas y vida (`ChallengeStakes.adjust`); queda una revisión y sale
  `AttemptCorrected`.
- **Anular** (`POST /api/v1/challenges/attempts/{id}/annulment`, con `?preview=true`; `GradeCorrector.annul`;
  `challenges-notas/T4`): quien puede corregir. El intento corregido deja de contar para el resultado, los intentos
  usados y "ya aprobó" (`Attempt.counts` y las consultas "sin anular" de `Attempts`), pierde la experiencia y el
  premio, y se acomoda la vida. Sigue a la vista con `annulledAt`; no se corrige ni se anula de nuevo.
- **Historial de la nota** (`GET /api/v1/challenges/attempts/{id}/revisions`, `GradeHistory`): el dueño y el
  personal con papel; al dueño no le llegan quién corrigió, lo no recuperado, si había otro aprobado ni
  `gradeNotice`.
- Eventos después del commit: `AttemptGraded`, `ChallengeResultChanged`.

## Cómo se llega

Pantalla (modo monolito): El alumno ve que su intento quedó anulado.

Pantalla (modo monolito): El docente anula un intento desde el detalle de la entrega.

Solo backend. Abrir, entregar y lo propio: alumno validado de la cohorte
(`challenges.attempts.self`). Ver un intento ajeno: personal con papel en la cohorte
(`challenges.results.read`); el resto, 404.

Código: `backend/.../challenges` (`AttemptController`, `AttemptService`, `AttemptCloser` — el único
que cierra —, `AttemptCompletionService`, `AttemptExpirySweep`, `infrastructure/AttemptExpiryJob`; reglas en `domain/rules`:
`AttemptBudget`, `AttemptExpiry`, `Verdict`, `Rewards`). Orden de los bloqueos: desafío → resultado →
intento → cohorte → contenido → cuenta de `economy`.

## Cómo se prueba

Como `alumno@demo.test` (cookies en `alumno.jar`), con un desafío teórico publicado en una cohorte
donde está validado (ver [`responder-desafio-teorico.md`](responder-desafio-teorico.md)):

```
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<desafio>/attempts
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/attempts/<intento>/submit
curl -b alumno.jar http://localhost:8080/api/v1/economy/cohorts/<cohorte>/accounts/me
```

Tests: `IntentosIT`, `IntentosConcurrentesIT` (dos aperturas y dos entregas a la vez),
`VencimientoIT`, `AvisoOrientativoIT`, `EnCorreccionIT` y `EnCorreccionConcurrenteIT` (la corrección pendiente), `RecompensasIT` (con `EconomyInvariants`), `PremioAlCerrarIT`, `AttemptTest`, `AttemptBudgetTest`,
`RewardsTest`.

## Qué prueba que funciona

- Reabrir da 200 con el mismo `id`; entregar da la nota y, si aprobó, el saldo en `economy` sube en
  `coinsAwarded` con un movimiento `CHALLENGE_CREDIT` cuyo `referenceId` es el intento.
- Un intento con vida en juego muestra `lifeAtStake: true` y `reservedLives: 1` en la cuenta.

## Cuidados

- En `local` la tarea de vencimiento corre cada minuto: un intento vencido puede aparecer cerrado
  por `EXPIRY` antes de que lo pida nadie.
