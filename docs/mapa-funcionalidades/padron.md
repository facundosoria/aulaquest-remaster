# Lista (padrón) de una cohorte

El docente carga a quiénes espera en la cohorte desde el archivo de su planilla y ve qué entró y qué no, fila por fila.

## Partes

- Importar un CSV (`email`, `first_names`, `last_names` y, si se quiere, `student_number`), o ensayarlo con
  `?dryRun=true`, que informa lo mismo y no guarda.
- Agregar una persona (`{email, firstNames, lastNames, studentNumber}`) y borrar una fila sin usar.
- Ver la lista, de a páginas, ordenada por apellido, nombre y correo; se filtra con `?status=`.
- Invitar con un botón: encola las filas y la tarea `RosterInvitationJob` las manda de a poco, hasta 20 por minuto en
  toda la instalación. A quien ya activó su cuenta le llega un aviso de que lo esperan; el listado lo muestra
  `ACTIVATED`.

Quien está en la lista queda validado al inscribirse ([`inscripcion.md`](inscripcion.md)) y su fila pasa a `ENROLLED`.
- Registro propio, sin sesión: la persona manda la organización, el código de la cohorte y su correo. Si está en la
  lista, su fila se encola y la manda la misma tarea, con el mismo tope. De los 20 por minuto, 5 son primero del
  registro y 15 del personal; cada uno usa los del otro solo si el otro no tiene nada en cola.

## Cómo se llega

Pantalla (modo monolito): Participantes del curso: la lista, el CSV y las invitaciones pasan por `core/monolith/adapters/roster.adapter.ts`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Endpoint | Permiso | Quién |
|---|---|---|
| `POST /api/v1/courses/cohorts/{id}/roster/import` (cuerpo `text/csv`) | `courses.roster.write` | Papel `GESTOR` o `PROFESSOR` en la cohorte; el administrador en cualquiera |
| `POST …/roster` y `DELETE …/roster/{entryId}` | `courses.roster.write` | Los mismos que importan |
| `POST …/roster/invitations` (`{entryIds?}`; sin ellos, las nunca invitadas), 202 `{queued}` | `courses.roster.write` | Los mismos que importan |
| `POST /api/v1/auth/registration` (`{organization, invitationCode, email}`), 202 vacío | público | Cualquiera; tope por dirección (`/api/v1/auth/**`) y 3 cada 15 minutos por correo |
| `GET /api/v1/courses/cohorts/{id}/roster?status=&page=&size=` | `courses.enrollments.read` | Quien tiene papel en la cohorte (también el de solo lectura); el administrador en cualquiera |

## Cómo se prueba

Con una cohorte (ver [`cohortes.md`](cohortes.md)) y `docente.jar` con la sesión de `docente@demo.test`:

```
printf 'email;first_names;last_names\nnueva@example.com;Persona;Nueva\n' > lista.csv
curl -b docente.jar -H 'Content-Type: text/csv' --data-binary @lista.csv \
  http://localhost:8080/api/v1/courses/cohorts/<cohorte>/roster/import
curl -b docente.jar http://localhost:8080/api/v1/courses/cohorts/<cohorte>/roster
```

Tests: `PadronIT`, `PadronDeAUnoIT`, `InvitarPadronIT`, `RegistroPropioIT`, `TopeDelRegistroIT` y `RosterCsvTest` (`./mvnw verify -Dmodulo=courses`).

## Qué prueba que funciona

- Importar responde 200 `{rows, added, duplicated, rejected, errors: [{row, field, code}]}`; las filas buenas quedan
  en `NOT_INVITED`. Subir lo mismo otra vez agrega 0.
- Los códigos de fila: los del archivo (`FORMULA`, `INVALID_CHARACTER`, `TOO_LONG`, `REQUIRED`, `COLUMN_COUNT`,
  `DUPLICATE`), los de la cuenta (`invalid_email`, `domain_not_allowed`, `invalid_name`) y `ALREADY_IN_ROSTER`
  (ese correo, o ese legajo, ya está en la lista; la fila de la lista no cambia).

## Cuidados

- Tiene datos personales: no van al log, a los errores ni a los tests (solo `example.com`). El archivo no se guarda.
- El cuerpo es el archivo, no un formulario. Más de 256 KB es 413; más de 1.000 filas, 400; si con las filas nuevas
  la lista pasaría de 350, 409 y no entra ninguna. Cohorte archivada, 409; de otra organización, 404.
- Si ninguna fila es buena igual responde 200, con todo en `errors`.
- De a uno, un dato que no sirve es 400 y uno que ya está, o la lista llena, 409; los dos primeros con
  `errors: [{field, code}]`. Borrar responde 204; una fila ya usada para inscribir es 409.
- Invitar en una cohorte que no está activa es 409. Una fila queda `QUEUED`, después `INVITED` o `CANNOT_INVITE`; esta
  última no se reintenta sola: se vuelve a encolar nombrándola. Con la inscripción cerrada o llena no se manda: la
  fila queda `NOT_INVITED` con `notSentReason` (`NOT_ACTIVE`, `CLOSED` o `FULL`; una ya invitada sigue `INVITED` y muestra el motivo). Con el tope de correos
  de esa persona gastado, el motivo es `RECENTLY_SENT`, igual para cualquier cuenta. El aviso a quien ya activó sale
  como mucho 3 veces cada 15 minutos por persona. `ACTIVATED` no se guarda ni se filtra (400).
- El registro contesta antes de buscar: el mismo 202 esté o no en la lista, exista o no el código. Lo demás va a una
  cola en memoria de 200 pedidos (`RegistrationService`); si está llena o la aplicación se corta, se pide de nuevo.
  El cuarto pedido de un correo en 15 minutos es 429; una organización que no existe, 404.
- El correo sale por la bandeja de salida; en `local`, ver [`invitaciones.md`](invitaciones.md).

De punta a punta, con la app levantada: `e2e/tests/padron.spec.ts` (importar, ver, agregar, borrar y los rechazos) y
`e2e/tests/padron-y-registro.spec.ts` (invitar o registrarse con el código, activar desde el correo y confirmar).
