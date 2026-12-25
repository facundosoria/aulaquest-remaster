# Cohortes

Abrir una cursada de una materia con fechas y docentes, activarla para que los alumnos se
inscriban con su código, y archivarla cuando termina.

## Partes

- Listar (`?status=`, `?courseBaseId=`) y ver: `GET /api/v1/courses/cohorts`, `GET …/cohorts/{id}`.
  El docente ve las suyas, el alumno las que cursa, el administrador todas.
- Crear en borrador: `POST …/cohorts` con `{courseBaseId, startDate, endDate, displayName,
  enrollmentStartDate, enrollmentDeadline, maxStudents, professors: [{accountId, role}]}`.
- Editar: `PATCH …/cohorts/{id}` (lo que viene en `null` o no viene queda como estaba).
- Activar (genera el código si no tiene uno): `POST …/cohorts/{id}/activate`.
- Código: generar otro con `POST …/cohorts/{id}/invitation-code`, poner uno propio con
  `PUT …/cohorts/{id}/invitation-code` y `{code}`.
- Docentes: `GET`, `POST {accountId, role}` en `…/cohorts/{id}/professors`; cambiar el papel con
  `PATCH …/professors/{accountId}` y `{role}`; quitar con `DELETE …/professors/{accountId}`.
  Papeles: `GESTOR`, `PROFESSOR`, `PROFESSOR_READ_ONLY`.
- Dar de baja: `DELETE …/cohorts/{id}`.
- Archivar: `POST …/cohorts/{id}/archive`.
- Desde otro módulo: `courses.spi.CohortDirectory`, `CohortMemberships`, `CohortRoster`; para
  frenar el archivo, implementar `CohortArchiveCondition`. Eventos en `courses.spi.event`.

## Cómo se llega

Pantalla (modo monolito): La configuración de la cursada, la condición final y el archivado están en `/courses/<id>/settings`.

El alta del front en modo monolito (botón de crear en `/courses`) pide solo lo que el monolito guarda.

Pantalla: el front compilado en modo monolito (`npm run dev:monolith`) lista las cursadas y abre una
en `/courses` y `/courses/<id>`; hasta que entre el inicio de sesión del front (T2 de
`docs/specs/front-monolito`) no se puede entrar por ahí.

Por la API, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)). El permiso dice qué se
puede intentar; el papel en la cohorte, en cuál.

| Acción | Permiso | Quién |
|---|---|---|
| Ver una | `courses.cohorts.read` | Quien tiene papel, el alumno validado, el administrador |
| Crear | `courses.cohorts.create` | Administrador, gestor y docente |
| Editar y cambiar el código | `courses.cohorts.write` | Papel `GESTOR` o `PROFESSOR`; administrador en cualquiera (`courses.cohorts.write-all`) |
| Activar, dar de baja, sumar, cambiar y quitar docentes | `courses.cohorts.write` | Papel `GESTOR` o `PROFESSOR`; administrador y gestor de la organización en cualquiera (`courses.cohorts.manage-all`) |
| Ver los docentes | `courses.cohorts.read` | Quien ve la cohorte, y el gestor y el administrador en cualquiera |
| Archivar | `courses.cohorts.write` | Papel `GESTOR` o `PROFESSOR`; administrador en cualquiera |

Código: `backend/.../courses` (`CohortController`, `CohortService`, `CohortArchiveService`,
`CohortGuard`, `CohortAccess`, `Cohort`; el spi en `CoursesSpiService`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`), con una materia ya creada:

```
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"courseBaseId":"<materia>","startDate":"<mañana>","endDate":"<en cuatro meses>"}' \
  http://localhost:8080/api/v1/courses/cohorts
curl -b docente.jar -X POST http://localhost:8080/api/v1/courses/cohorts/<id>/activate
curl -b docente.jar -X POST http://localhost:8080/api/v1/courses/cohorts/<id>/archive
```

Los tests que la recorren son `CohortesIT`, `ArchivoIT`, `CursosSpiIT`, `AislamientoCursosIT`,
`CohortTest`, `CohortAccessTest` e `InvitationCodesTest`: desde `backend/`,
`./mvnw verify -Dmodulo=courses`.

## Qué prueba que funciona

- Crear responde 201 en `DRAFT`, sin código y con quien la creó como `PROFESSOR` (o `GESTOR`, si
  es gestor o administrador).
- Activar responde 200 en `ACTIVE` con un código de 10 caracteres; activarla otra vez, 409.
- Archivar con una inscripción pendiente responde 409 `cohort-archive-blocked` con
  `reason: PENDING_ENROLLMENTS` y `count`; con un alumno validado sin condición final,
  `reason: MISSING_FINAL_STATUS`. Con todo cargado, 200 en `ARCHIVED` y `invitationCode: null`; el
  alumno que usa el código viejo recibe 409 `cohort-not-open` `NOT_ACTIVE`, y otra cohorte puede
  tomar ese código.

## Cuidados

- Las fechas se comparan con el día de la zona de la organización (`SYS-02`), no con el del
  servidor.
- El código no se repite entre las cohortes vivas (borrador o activa) de la organización; se
  guarda en mayúsculas.
- El gestor de la organización activa, da de baja y maneja los docentes de cualquier cohorte, pero
  sin papel en ella no la ve, no la lista, no la edita (`PATCH`, también vacío) ni le cambia el
  código: 403, como en el sistema viejo.
- El papel de quien hoy es alumno no cuenta, ni para ver la cohorte ni para los demás módulos
  (`courses/application/ProfessorAccounts`, `ExDocenteIT`); la asignación queda y vuelve con su rol.
- Activar pide que la materia esté activa (409 si no).
- El nombre visible de una archivada sigue tomado.
- Hasta 50 docentes por cohorte; no se quita al último, y siempre queda un `GESTOR` o `PROFESSOR`:
  quitar al último con escritura o pasarlo a `PROFESSOR_READ_ONLY` responde 409.
- Dar de baja una cohorte activa con alumnos no publica ningún evento (`PLAN.md` §11 n.º 65).
