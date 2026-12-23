# Plan: padrón, invitaciones y registro

**Propuesta, sin aprobar.** Rutas abreviadas como en `spec.md`.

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
  crea cuenta, enlace y correo.
- **Responder antes de buscar.** El registro cuenta el intento, contesta 202 y hace el resto en una cola en
  memoria acotada. Así ni el texto ni el tiempo dicen quién está. Si la aplicación se reinicia en ese momento,
  la persona lo pide otra vez.

## Contratos

### API

| Endpoint | Acceso | Entra / sale |
|---|---|---|
| `POST /api/v1/courses/cohorts/{id}/roster/import?dryRun=` | `courses.roster.write` + quien aprueba inscripciones | `text/csv` → 200 `{rows, added, duplicated, rejected, errors: [{row, field, code}]}` |
| `GET /api/v1/courses/cohorts/{id}/roster?status=&page=&size=` | `courses.enrollments.read` + papel | página de `{id, email, firstNames, lastNames, studentNumber, status}` |
| `POST .../roster` y `DELETE .../roster/{entryId}` | como importar | de a uno; borrar una ya usada es 409 |
| `POST .../roster/invitations` | como importar | `{entryIds?}`; sin nada, todos los no invitados → 202 `{queued}` |
| `GET /api/v1/courses/enrollments/available` | `courses.enrollments.self` | cohortes activas que esperan al alumno, con su código |
| `POST /api/v1/courses/enrollments` (existe) | igual | sin cambios de forma; con lista, `status: VALIDATED` |
| `POST /api/v1/auth/registration` | público | `{organization, invitationCode, email}` → 202 vacío; 429 |

- `status` de la fila: `NOT_INVITED`, `QUEUED`, `INVITED`, `CANNOT_INVITE`, `ENROLLED`. `INVITED` se muestra como
  `ACTIVATED` si `identity` dice que la cuenta ya está activada; no se guarda. No prueba que el correo llegó.
- `/auth/registration` queda bajo el tope por IP que ya tiene `/api/v1/auth/**`. Una organización que no existe
  es 404, como en "olvidé mi clave": no es un secreto. La del código no se distingue.

### Datos (`db/migration/courses`)

- `courses_roster_entry`: `id`, `version`, `organization_id`, `cohort_id`, `email varchar(255)`,
  `first_names varchar(100)`, `last_names varchar(100)`, `student_number varchar(30)` nulo, `status`,
  `queued_at`, `invited_at`, `account_id` nulo (quién la usó), `created_by`, `created_at`. Único
  `(cohort_id, email)`; único `(cohort_id, student_number)` cuando no es nulo; índice de lo encolado.
- `courses_enrollment`: el `CHECK` de `type` suma `ROSTER`.

### `spi`

- `identity.spi.StudentInvitations.invite(email, firstNames, lastNames)` → `INVITED`, `ALREADY_ACTIVE`,
  `NOT_A_STUDENT`, `DOMAIN_NOT_ALLOWED`. `MANDATORY`. Usa lo que ya hace `InvitationService`; con la cuenta
  pendiente, cambia el enlace. Siempre rol alumno: quien llama no elige el rol.
- `identity.spi.StudentRegistrationSource` (lo implementa `courses`):
  `Optional<Registrant> find(invitationCode, email)`, solo lectura, cohorte activa.

### Bloqueos

- Importar e inscribir: la cohorte (`FOR UPDATE`, como hoy) y después la fila de la lista.
- La tarea de envío: la fila (`SKIP LOCKED`) y después la cuenta, de a una por transacción. Inscribir también
  bloquea la cuenta al final. No hay ciclo.
- Inscribir valida solo con una fila **sin usar** y el mismo correo de la cuenta. Ese correo está comprobado: la
  cuenta se activó con un enlace que llegó ahí.

## Qué se toca

| Módulo | Cambio |
|---|---|
| `courses` | Lista, lector, tarea de envío, `EnrollmentService.enroll`, puerto |
| `identity` | Dos interfaces en `spi`, endpoint de registro, `AttemptLimit.REGISTRATION` |
| `platform` | Nada |

`identity` está en la zona de lectura completa: T3 y T6 las lee entera una persona.

## Con qué choca

- **`identity-altas`:** la reusa. Anular sigue siendo de quien puede invitar.
- **`courses-contenidos`:** ninguna toca los archivos de la otra. Las dos reciben un cuerpo que no es JSON; la
  de contenidos sube el tope de `BodyLimitFilter`, esta no lo necesita.
- **`challenges-notas`:** solo `PLAN.md` y el mapa.
- **`EnrollmentService`** lo cambia también la función n.º 10; van una después de la otra.

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1 a 4 | `RosterCsvTest`, `PadronIT` |
| 5, 6, 7 | `PadronIT` (la carga a la vez, con hilos) |
| 8 a 11 | `InvitarPadronIT` |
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
- **Una red compartida** (la facultad) usa un cupo por IP de 600 por minuto entre todos: alcanza.

## Decisiones

`PLAN.md` §11 n.º 632 a 643.
