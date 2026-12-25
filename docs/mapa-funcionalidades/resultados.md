# Resultados de un desafío

El resultado de cada alumno en cada desafío: en curso, aprobado o desaprobado, con la nota que
cuenta (`BEST`, `LAST` o `FIRST_PASSED`).

## Partes

- Del desafío, para el personal: `GET /api/v1/challenges/challenges/{id}/results` → página con
  `{studentId, firstNames, lastNames, studentNumber, status, attempts, countedScore, firstPassedAt,
  lastAttemptAt}` (nombre y legajo de `courses.spi.CohortRoster`). En un práctico con nota, además
  `gradeNotice: "ORIENTATIVE"` (la nota automática es orientativa); si no corresponde, el campo no va. Lo decide
  `GradeNotice`.
- Los propios del alumno: `GET /api/v1/challenges/cohorts/{cohortId}/results/me` (sin nombre ni
  legajo).
- Se recalcula al corregir cada intento; si cambia el estado, sale `ChallengeResultChanged`
  (anterior → nuevo).
- Archivar la cohorte con un intento abierto: 409 `cohort-archive-blocked` con
  `reason: OPEN_CHALLENGE_ATTEMPTS` (`courses.spi.CohortArchiveCondition`).

## Cómo se llega

Solo backend. Del desafío: docente con papel en la cohorte o administrador
(`challenges.results.read`); sin papel, 403. Los propios: alumno (`challenges.attempts.self`).

Código: `backend/.../challenges` (`ResultController`, `ResultService`, `ChallengesSpiService`;
reglas `CountedAttempt` y `ResultStatus`).

## Cómo se prueba

```
curl -b docente.jar http://localhost:8080/api/v1/challenges/challenges/<desafio>/results
curl -b alumno.jar http://localhost:8080/api/v1/challenges/cohorts/<cohorte>/results/me
```

Tests: `ResultadosIT`, `AvisoOrientativoIT`, `ArchivoCohorteIT`, `AislamientoDesafiosIT`, `CountedAttemptTest`.

## Qué prueba que funciona

- Con `LAST`, un 40 y después un 70 dejan `FAILED` y después `PASSED` con `countedScore` 70.
- El docente ve una fila por alumno que intentó, con nombre y legajo.

## Cuidados

- Un alumno sin intentos no tiene fila.
- Un intento de recuperación no cuenta para el resultado: quien solo aprobó así sigue en curso y el camino no lo toma
  como aprobado. Lo que ya estaba aprobado gracias a uno se conserva (`RecoveryPass`, `PLAN.md` §11 n.º 835). Test:
  `RecuperacionNoCuentaIT`.
