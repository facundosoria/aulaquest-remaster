# Inscripción

El alumno se inscribe a una cohorte con su código y su legajo; un docente de la cohorte aprueba,
rechaza o retira la inscripción (y puede deshacer el retiro) y, al final, carga la condición final de cada alumno.

## Partes

- Inscribirse: `POST /api/v1/courses/enrollments` con `{invitationCode, studentNumber}`. Queda
  `PENDING`. Si está en la lista de la cohorte ([`padron.md`](padron.md)) con el correo de su cuenta, queda
  `VALIDATED` y con `type: ROSTER`, sin que nadie apruebe.
- Ver las cohortes en cuya lista está y todavía no confirmó: `GET …/enrollments/available` →
  `[{cohortId, name, startDate, endDate, invitationCode, studentNumber}]`.
- Ver las propias (pendientes y validadas): `GET …/enrollments/me`.
- Ver las de una cohorte (`?status=`; las retiradas, con `?withdrawn=true`):
  `GET …/cohorts/{id}/enrollments`. Cada una lleva, además, `firstNames`, `lastNames` y `email` de la cuenta; las
  demás respuestas de inscripción, no.
- Reinscribir a un retirado, sin cuerpo: `POST …/enrollments/{id}/reactivate`.
- Aprobar, rechazar y retirar, siempre con `{reason}`: `POST …/enrollments/{id}/approve`,
  `…/reject` y `…/withdraw`.
- Condición final por lote: `PUT …/cohorts/{id}/final-statuses` con
  `{items: [{enrollmentId, status}]}`; `status` es `PROMOTED`, `REGULAR`, `NOT_REGULAR` o
  `DROPPED_OUT`.

## Cómo se llega

Pantalla (modo monolito): Inscribirse con código: `/enroll`, desde el menú de la cuenta.

Pantalla (modo monolito): Las inscripciones y los nombres de los alumnos se ven en participantes del curso.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Acción | Permiso | Quién |
|---|---|---|
| Inscribirse y ver las propias | `courses.enrollments.self` | Alumno y administrador |
| Ver las de una cohorte | `courses.enrollments.read` | Quien tiene papel en la cohorte (también el de solo lectura); el administrador en cualquiera |
| Aprobar, rechazar, retirar, reinscribir, condición final | `courses.enrollments.write` | Papel `GESTOR` o `PROFESSOR` en la cohorte; el administrador en cualquiera |

Código: `backend/.../courses` (`EnrollmentController`, `EnrollmentService`, `Enrollment`, reglas en
`domain/rules/EnrollmentRules` y `domain/FinalStatusBatch`). Aprobar y confirmar estando en la lista llaman a `identity.spi.CourseValidations`
(`CourseValidationService`).

## Cómo se prueba

Con una cohorte activa y su código (ver [`cohortes.md`](cohortes.md)); `alumno.jar` y
`docente.jar` con las sesiones de `alumno@demo.test` y `docente@demo.test`:

```
curl -b alumno.jar -H 'Content-Type: application/json' \
  -d '{"invitationCode":"<código>","studentNumber":"12345"}' http://localhost:8080/api/v1/courses/enrollments
curl -b docente.jar -H 'Content-Type: application/json' -d '{"reason":"Legajo verificado"}' \
  http://localhost:8080/api/v1/courses/enrollments/<id>/approve
curl -b alumno.jar http://localhost:8080/api/v1/courses/enrollments/me
curl -b docente.jar -X PUT -H 'Content-Type: application/json' \
  -d '{"items":[{"enrollmentId":"<id>","status":"PROMOTED"}]}' \
  http://localhost:8080/api/v1/courses/cohorts/<cohorte>/final-statuses
```

Los tests que la recorren son `InscripcionIT`, `ReinscripcionIT`, `ReinscripcionCuentaIT`, `ArchivoIT`, `EnrollmentTest`,
`EnrollmentRulesTest`, `FinalStatusBatchTest`, `ActivarAlumnoIT`, `InscripcionConPadronIT`, `NombresEnInscripcionesIT` y `CourseValidationTest`: desde `backend/`, `./mvnw verify -Dmodulo=courses`.

## Qué prueba que funciona

- Inscribirse responde 201 `PENDING` y aparece en `/me`; aprobar responde 200 `VALIDATED` con
  `type: MANUAL_TEACHER` y el motivo, y desde ahí el alumno ve la cohorte con `myRole: STUDENT`.
- Estando en la lista, inscribirse responde 201 `VALIDATED` con el legajo de la lista (el que escriba vale solo si la
  lista no lo trae), pasa lo mismo que al aprobar y la fila queda `ENROLLED`. Coincidir solo en el legajo no valida.
- No valida la lista: una fila ya usada, ni a quien está retirado de esa cohorte. Quedan `PENDING`.
- Si la cuenta del alumno estaba en `PENDING_COURSE`, al aprobar queda `ACTIVE`, en la misma transacción. Cualquier
  otro estado no cambia, y retirarlo no la vuelve atrás.
- Inscribirse a un borrador, fuera del período o sin lugar responde 409 `cohort-not-open` con
  `reason` `NOT_ACTIVE`, `CLOSED` o `FULL`; con un código que no existe, 404.
- Retirar deja la inscripción con `active: false` y una fila en `courses_enrollment_withdrawal`
  con el motivo y quién.
- Reinscribir responde 200 con `active: true` y el estado, legajo y condición final de antes; si
  estaba validada, su cuenta de monedas y vidas se reabre como estaba. Ya activa, con otra
  inscripción de la cuenta, con el legajo tomado, sin lugar (`reason: FULL`) o con la cohorte
  archivada, 409.
- La condición final responde 200 con las inscripciones del lote y su `finalStatus`; si un ítem no
  es una validada y sin retirar de esa cohorte, 409 con `enrollmentId` y no cambia ninguna.

## Cuidados

- La lista compara el correo de la cuenta, que se comprobó al activarla; nunca el legajo, que lo escribe el alumno.
- Si el legajo de la lista ya lo usa otra inscripción de la cohorte, confirmar es 409 hasta que el docente la resuelva.
- Aprobar a mano no marca la fila de la lista.
- El código se compara sin espacios ni mayúsculas, dentro de la organización de la sesión.
- Un alumno rechazado no se vuelve a inscribir con el código; uno retirado, sí. El legajo no se
  repite entre las pendientes y validadas de la cohorte.
- Aprobar y rechazar piden la cohorte activa; la condición final también. En una archivada no
  cambia nada.
- El lote de condiciones finales lleva de 1 a 500 ítems, sin repetir una inscripción (400).
- El docente de solo lectura ve las inscripciones pero recibe 403 al resolverlas; el administrador
  las ve y las resuelve en cualquier cohorte, como en el sistema viejo; el gestor sin papel no las
  ve ni las resuelve.
- Retirar bloquea la fila de la cohorte, como archivar y la condición final: si el archivo entra a
  la vez, el retiro espera y responde 409.
- Solo se anuncian la aprobación, la confirmación por la lista y la reinscripción de una validada (`StudentEnrolled`) y el retiro
  de una validada (`StudentUnenrolled`).
- La vida que estaba en juego al retirarlo no vuelve a jugarse al reinscribirlo.
