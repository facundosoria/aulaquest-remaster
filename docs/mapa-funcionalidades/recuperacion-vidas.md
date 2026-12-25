# Recuperación de vidas

Un alumno que se quedó sin vidas abre el desafío de un nodo de recuperación y, si lo aprueba, recupera una vida.

## Partes

- Un nodo de desafío con `"livesPolicy": "RECOVERY"` (ver [`camino.md`](camino.md)).
- Se abre solo con **cero vidas**, contando las que están en juego. Si no, da 409 `challenge-locked` con
  `reason: LIVES_AVAILABLE`, y la vista lo muestra `LOCKED` con ese motivo.
- El intento es de recuperación (`attemptKind: RECOVERY`):
  - no pone vida en juego, no paga monedas ni da XP;
  - no cuenta para los intentos gratis ni como "ya aprobó".
- Aprobarlo suma una vida: un asiento `RECOVERY_CREDIT` en `economy` con el intento de referencia, y
  `lifeRecovered: true`. La vida se corta en el máximo de `PAR-12`: en el máximo no suma y no es un error.
- Desaprobarlo no hace nada. Cada intento aprobado suma su vida, también la segunda vez.
- `economy` deja constancia de cada intento que pasó por `recoverLife` (`economy_life_recovery`), haya sumado la vida
  o no: el mismo intento otra vez es repetido y no suma, aunque el alumno haya perdido una vida entre medio, y con
  otra cuenta es 409 `conflict`.

## Cómo se llega

Pantalla (modo monolito): Antes de empezar se avisa la vida en juego y los intentos gratis.

Solo backend, como alumno validado. El intento se abre y se entrega como cualquier otro
([`intentos.md`](intentos.md)).

Código:
- `backend/.../roadmap` (`ProgressEvaluator`, `ProgressReader`, `RoadmapOpeningCondition`);
- `backend/.../challenges` (`AttemptService`, `AttemptCloser`, `Attempt`);
- `backend/.../economy` (`EconomySpiService.recoverLife`, `LedgerSource.RECOVERY`, `LifeRecoveryRecord`).

## Cómo se prueba

Con un nodo de recuperación y el alumno sin vidas (desaprobando un desafío con la vida en juego):

```
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<recuperacion>/attempts
# 201 {lifeAtStake: false, attemptKind: RECOVERY}
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/attempts/<intento>/submit
# 200 {passed: true, coinsAwarded: 0, xpAwarded: 0, lifeRecovered: true}
curl -b alumno.jar http://localhost:8080/api/v1/economy/cohorts/<cohorte>/accounts/me   # lives 1
```

Tests: `RecuperacionIT` (criterios 21 a 25 y que los de recuperación no cuentan para los gratis ni como "ya aprobó",
con `EconomyInvariants` al final), `RecuperarVidaIT` (en `economy`, con la constancia en el máximo y el 409) y
`ProgressEvaluatorTest.la_recuperacion_se_abre_solo_con_cero_vidas`.

## Qué prueba que funciona

- Con una vida, también si está en juego, el `POST` da 409 `LIVES_AVAILABLE`. Con cero, da 201.
- Al aprobar, `economy_life_entry` tiene un `RECOVERY_CREDIT` de +1 con `reference_id` igual al intento.
- Dos entregas a la vez dejan un solo asiento.

## Cuidados

- La apertura lee las vidas sin bloquear la cuenta. Si el alumno compra vidas entre abrir y aprobar, al aprobar no
  suma si ya está en el máximo.
- Un alumno sin cuenta en `economy` cuenta como que tiene vidas: la cuenta se crea con las iniciales.
- Aprobarlo tampoco aprueba el desafío en `results` ni en reportes; devuelve la vida y nada más.
- El nodo de recuperación nunca queda `PASSED`: se vuelve a hacer cada vez que el alumno se queda sin vidas.
- El desafío de recuperación es uno fijo por nodo. Rotarlo entre varios es `roadmap-recuperacion-pool`.
- Pendiente del dueño: un nodo de recuperación acepta una regla propia (se exige además de las cero vidas) y un camino
  puede no tener ninguno. Con cero vidas y la regla sin cumplir, el alumno puede quedar trabado
  (`docs/specs/roadmap/spec.md`, "Pendientes del dueño").
