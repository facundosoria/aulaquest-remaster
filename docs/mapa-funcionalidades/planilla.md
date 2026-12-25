# La planilla de la cohorte

Alumnos por desafíos, con la nota final y el estado de cada cursada. Se calcula al leer.

## Partes

- Del personal: `GET /api/v1/challenges/cohorts/{id}/grades?page=&size=` → `{challenges: [{id, title, mandatory,
  status}], students: página}`. Cada fila trae `accountId`, nombres, apellidos, legajo, `enrolledAt`, `finalScore`,
  `finalGradeStatus` (`NOT_STARTED`, `IN_PROGRESS`, `APPROVED`, `FAILED`), `finalStatus` (la condición que cargó el
  docente: `PROMOTED`, `REGULAR`, `NOT_REGULAR`, `DROPPED_OUT` o `null`) y una celda por desafío: `{challengeId,
  status, countedScore, attemptId, attempts, gradingPending, corrected, gradeNotice}`. Una fila por alumno validado,
  en el orden en que se inscribió; hasta 100 por página.
- La propia del alumno que cursa: `GET .../grades/me` → su fila, sin `gradeNotice`; cada celda suma `title` y
  `mandatory`.
- Columnas: los publicados y los archivados que alguien rindió (en la del alumno, los que rindió él), por título.
- Nota final: promedio de las notas que cuentan de los obligatorios, se aprueba con 60; lo no rendido no baja la nota y
  deja la cursada en curso (`CourseGrade`).
- Los intentos de recuperación, los anulados y los cancelados no cuentan.
- La condición no sale de la nota final ni cambia sola. Corregir o anular un intento de quien ya la tiene responde
  `finalStatusLoaded: true` para que el docente la revise (se carga en `courses`, ver [cursos](cursos.md)).

## Cómo se llega

Pantalla (modo monolito): La planilla del curso (`/courses/<id>/grades`) usa estas rutas.

Solo backend. La de la cohorte: personal con papel (también solo lectura) o administrador
(`challenges.results.read`); sin papel, 403; de otra organización, 404. La propia: alumno que cursa
(`challenges.attempts.self`); retirado o pendiente, 403.

Código: `backend/.../challenges` (`GradesheetController`, `GradesheetService`; regla `CourseGrade`).

## Cómo se prueba

```
curl -b docente.jar "http://localhost:8080/api/v1/challenges/cohorts/<cohorte>/grades?size=100"
curl -b alumno.jar http://localhost:8080/api/v1/challenges/cohorts/<cohorte>/grades/me
```

Tests: `PlanillaIT`, `FilaPropiaIT`, `CourseGradeTest`, `CondicionFinalEnPlanillaIT`, `e2e/tests/planilla.spec.ts`,
`e2e/tests/planilla-y-correccion.spec.ts`.

## Qué prueba que funciona

- Con dos obligatorios en 80 y 50 y un optativo en 100, la nota final es 65 y el estado `APPROVED`.
- Un alumno sin intentos tiene fila, con nota vacía y `NOT_STARTED`.

## Cuidados

- La celda puede no coincidir con `results` en quien ya estaba aprobado gracias a una recuperación: allí lo conserva
  (`PLAN.md` §11 n.º 835).
- La cantidad de columnas no tiene tope: es la de desafíos de la cohorte.
