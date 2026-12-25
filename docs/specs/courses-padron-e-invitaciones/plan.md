# Plan: padrón, invitaciones y registro

**Preguntas 2, 4 y 5 decididas el 2026-12-24.** Rutas abreviadas como en `spec.md`.

## Enfoque

- **`courses` es dueño de la lista; `identity`, de las cuentas.** `courses` ya usa `identity`, así que
  `identity` no puede llamar a `courses`:
  - para invitar, `courses` llama a un `identity.spi` nuevo;
  - para el registro, `identity` pregunta por un **puerto invertido** que implementa `courses`, como
    `courses.spi.CohortArchiveCondition`.
- **El CSV se lee con un lector de estados propio y estricto** (comillas, separador, saltos), sin expresiones
  regulares ni biblioteca nueva. El archivo llega como cuerpo `text/csv`, no como formulario: `multipart` está
  apagado y los formularios se rechazan (`BodyLimitFilter`).
- **Los correos se reparten en el tiempo.** La bandeja de `platform` manda cada correo apenas se guarda, sin
  límite, y descarta lo que no salió en 15 minutos (`MailDispatcher`). Trescientos juntos pueden chocar con el
  tope del proveedor y perderse. Por eso la cola es la lista: una tarea toma 20 filas por minuto y recién ahí
  crea cuenta, enlace y correo. Los 20 son **de toda la instalación**, por orden de `queued_at`: el límite del proveedor
  es uno solo.
- **Una fila que falla no frena a las demás.** Cada una va en su transacción; si falla, se deshace y **otra**
  transacción la pasa a `CANNOT_INVITE`. No se reintenta sola. Solo queda en cola lo que cortó una caída.
- **Quién puede tener cuenta lo decide `identity`, en un solo punto,** al importar (`problemsWith`) y al invitar. `courses`
  no copia las reglas de `Account` ni la lista de dominios.
- **Suspendidas y dadas de baja.** Primero se mira la cuenta viva con ese correo; si no hay, las `DEACTIVATED`. Es una
  baja si tiene la constancia `DEACTIVATED` en `identity_account_change`; una invitación anulada
  (`InvitationService.cancel`) también queda `DEACTIVATED` pero no deja esa constancia, y no impide invitar.
- **CAMBIO de `develop` (pregunta 6): volver a invitar de a uno a una dada de baja.** Decidido por el agente el 2026-12-24 con la opción recomendada, a confirmar por el dueño. Hoy pueden el
  administrador y el gestor. Ahora se mira quién hizo la última baja de ese correo (`actor_id` de la constancia): si
  hoy es gestor, puede un gestor; si no, o si no hay `actor_id`, solo un administrador. Se decide en
  `AccountManagementPolicy`, al lado de `requireMayReactivate`.
- **Responder antes de buscar.** El registro cuenta el intento, contesta 202 y hace el resto en una cola en
  memoria de hasta 200 pedidos, que atiende un solo hilo. Así ni el texto ni el tiempo dicen quién está. Con la cola
  llena contesta el mismo 202, descarta el pedido y deja en el log la cantidad, sin el correo. En ese caso, o si la
  aplicación se reinicia en ese momento, la persona lo pide otra vez.

## Contratos

### API

| Endpoint | Acceso | Entra / sale |
|---|---|---|
| `POST /api/v1/courses/cohorts/{id}/roster/import?dryRun=` | `courses.roster.write` + quien aprueba inscripciones | `text/csv` → 200 `{rows, added, duplicated, rejected, errors: [{row, field, code}]}` |
| `GET /api/v1/courses/cohorts/{id}/roster?status=&page=&size=` | `courses.enrollments.read` + papel | página de `{id, email, firstNames, lastNames, studentNumber, status}` |
| `POST .../roster` y `DELETE .../roster/{entryId}` | como importar | de a uno; borrar una ya usada es 409 |
| `POST .../roster/invitations` | como importar | `{entryIds?}`; sin nada, todos los no invitados → 202 `{queued}`. Una `CANNOT_INVITE` se vuelve a encolar solo si se la nombra |
| `GET /api/v1/courses/enrollments/available` | `courses.enrollments.self` | cohortes activas que esperan al alumno, con su código |
| `POST /api/v1/courses/enrollments` (existe) | igual | sin cambios de forma; con lista, `status: VALIDATED` |
| `POST /api/v1/auth/registration` | público | `{organization, invitationCode, email}` → 202 vacío; 429; con la fila encolada, la manda la tarea de envío (n.º 829) |

- `status` de la fila: `NOT_INVITED`, `QUEUED`, `INVITED`, `CANNOT_INVITE`, `ENROLLED`. `INVITED` se muestra como
  `ACTIVATED` si `identity` dice que la cuenta ya está activada; no se guarda. No prueba que el correo llegó.
- `/auth/registration` queda bajo el tope por IP que ya tiene `/api/v1/auth/**`. Una organización que no existe
  es 404, como en "olvidé mi clave": no es un secreto. La del código no se distingue.

### Datos (`db/migration/courses`, con fecha posterior a la última de `develop` al juntar; hoy `V202612240100`)

- `courses_roster_entry`: `id`, `version`, `organization_id`, `cohort_id`, `email varchar(255)`,
  `first_names varchar(100)`, `last_names varchar(100)`, `student_number varchar(30)` nulo, `status`,
  `queued_at`, `invited_at`, `account_id` nulo (quién la usó), `created_by`, `created_at`. Único
  `(cohort_id, email)`; único `(cohort_id, student_number)` cuando no es nulo; índice de lo encolado.
- `courses_enrollment`: el `CHECK` de `type` suma `ROSTER`.

### `spi`

- `identity.spi.StudentInvitations.problemsWith(email, firstNames, lastNames)` → lista de `{field, code}`, vacía si la
  cuenta se podría crear: correo, nombres y dominio con las reglas de `Account`. No dice si el correo ya tiene cuenta.
- `identity.spi.StudentInvitations.invite(email, firstNames, lastNames)` → `INVITED`, `ALREADY_ACTIVE`,
  `NOT_A_STUDENT`, `INVALID` (no pasa `problemsWith`) o `BLOCKED` (suspendida o dada de baja). Las tres últimas son
  `CANNOT_INVITE` en la fila, sin decir cuál. `MANDATORY`. Usa lo que ya hace `InvitationService`; con la cuenta
  pendiente, cambia el enlace. Siempre rol alumno: quien llama no elige el rol.
- `identity.spi.AccountDirectory.activatedStudents(emails)` → cuáles de hasta 350 correos son de un alumno que ya activó
  su cuenta, sin decir por qué los demás no (T3c). Con eso el listado muestra `ACTIVATED`.
- `identity.spi.StudentRegistrationSource` (lo implementa `courses`):
  `request(invitationCode, email)`, sin respuesta: deja en cola la fila de la lista de la cohorte activa (n.º 829).

### Bloqueos

- Importar e inscribir: la cohorte (`FOR UPDATE`, como hoy) y después la fila de la lista.
- La tarea de envío: la fila (`SKIP LOCKED`), después la organización y después la cuenta, de a una por transacción
  (`StudentInvitations.invite` toma las dos últimas). Inscribir también bloquea la cuenta al final. No hay ciclo.
- Ante el 409 o el choque del contador de reenvíos, la tarea de envío (que también manda lo del registro) reintenta **una vez** en una
  transacción nueva; recién después la fila pasa a `CANNOT_INVITE`.
- Inscribir por la lista conserva `requireStillStudent`: la cuenta se toma al final con `AccountLocks` y tiene que seguir
  siendo de alumno. Validada, publica `StudentEnrolled` y llama a `CourseValidations.studentValidated`, igual que aprobar.
- Inscribir valida solo con una fila **sin usar** y el mismo correo de la cuenta. Ese correo está comprobado: la
  cuenta se activó con un enlace que llegó ahí.

## Qué se toca

| Módulo | Cambio |
|---|---|
| `courses` | Lista, lector, tarea de envío, `EnrollmentService.enroll`, puerto |
| `identity` | Dos interfaces en `spi`, endpoint de registro, `AttemptLimit.REGISTRATION`, una consulta de bajas por correo en `domain/port` y quién vuelve a invitar a una dada de baja |
| `platform` | Nada |

`identity` está en la zona de lectura completa: T3 y T6 las lee entera una persona.

## Con qué choca

- **`identity-altas`:** la reusa. Anular sigue siendo de quien puede invitar.
- **`identity-cuentas`:** ya está en `develop`. Se usan sus estados y su constancia, que no cambian. **Sí cambia** quién vuelve a
  invitar a una dada de baja (pregunta 6).
- **`courses-contenidos`:** las dos suman permisos en `CoursesPermissions` y `CoursesPermissionGrants`. **Su T1 va
  primero y T2 de esta después**, nunca en paralelo. Las dos reciben un cuerpo que no es JSON; la de contenidos sube el
  tope de `BodyLimitFilter`, esta no lo necesita.
- **`challenges-notas`:** solo `PLAN.md` y el mapa.
- **Reinscribir** (`POST /enrollments/{id}/reactivate`) ya está en `develop`, en `EnrollmentService`: T5 no lo cambia.

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1 a 4, 19 | `RosterCsvTest`, `ReglasDeAlumnoTest` (en `identity`), `PadronIT` |
| 5, 6, 7 | `PadronIT` (la carga a la vez, con hilos) |
| 8 a 11, 20 | `InvitarPadronIT` |
| 22 | `VolverAInvitarIT` |
| 21 | `InvitacionDeAlumnosIT`, `InvitarPadronIT`, `RegistroPropioIT` |
| 12, 13, 14 | `RegistroPropioIT` |
| 15 a 18 | `InscripcionConPadronIT` |
| Todo junto | `e2e/tests/padron-y-registro.spec.ts`, con la casilla de prueba |

## Riesgos

- **Correos que no llegan.** "Invitado" quiere decir que se mandó, no que llegó. Se dice así en la pantalla.
- **Una carga con correos equivocados** manda enlaces a desconocidos. El dominio permitido y el botón aparte lo
  limitan; el gestor puede anular esas cuentas.
- **Datos personales.** La lista tiene nombre, correo y legajo. No va al log, ni a los errores, ni a los tests.
- **Un docente podría usar la lista para saber si un correo tiene cuenta.** Es personal de la misma
  organización y ve un solo "no se puede invitar", sin el motivo.
- **Alguien dado de baja que vuelve con otro correo.** La regla mira el correo: ese caso lo ve el docente en su lista.
- **Una red compartida** (la facultad) usa un cupo por IP de 600 por minuto entre todos: alcanza.

## Decisiones

`PLAN.md` §11 n.º 632 a 643.
