# Invitaciones: dar de alta una cuenta por correo

Un administrador o un gestor invita por correo; la cuenta nace pendiente y la persona la activa con
el enlace. Mientras no la activó, la invitación se puede reenviar o anular.

## Partes

- Invitar: `POST /api/v1/accounts/invitations` con `{email, firstNames, lastNames, role}`.
- Activar: `POST /api/v1/auth/activation` con `{token, password}`.
- Reenviar: `POST /api/v1/accounts/{id}/invitation`. Anular: `DELETE /api/v1/accounts/{id}/invitation`.
- La persona la vuelve a pedir con "olvidé mi clave" (ver [`clave.md`](clave.md)).
- El primer administrador de una organización: ver [`primer-administrador.md`](primer-administrador.md).

## Cómo se llega

Solo backend. Invitar, reenviar y anular piden sesión y el permiso `identity.accounts.invite`
(administrador y gestor); activar es público. El enlace del correo apunta al front; mientras no haya, el token se copia del correo.

| Quien invita | Puede invitar |
|---|---|
| Administrador | `ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT` |
| Gestor | `GESTOR`, `PROFESSOR`, `STUDENT` |
| Docente, alumno | nadie |

La tabla está en un solo lugar: `InvitationPolicy`.

**Volver a invitar a alguien dado de baja** (decidido por el agente, a confirmar por el dueño): el gestor puede si la
última baja de ese correo la hizo quien hoy es gestor; si no, o si la hizo un comando del servidor, solo un
administrador (el gestor recibe 409). Una invitación anulada no es una baja. Tests: `VolverAInvitarIT`.

## Cómo se prueba

Con la app levantada (ver el índice), después de entrar como `admin@demo.test`:

```
curl -i -b cookies.txt -X POST http://localhost:8080/api/v1/accounts/invitations \
  -H 'Content-Type: application/json' \
  -d '{"email":"nueva@demo.test","firstNames":"Persona","lastNames":"Nueva","role":"PROFESSOR"}'
```

El correo "Activá tu cuenta de AulaQuest" queda en `http://localhost:8025`. Con su token:

```
curl -i -X POST http://localhost:8080/api/v1/auth/activation -H 'Content-Type: application/json' \
  -d '{"token":"…","password":"una clave nueva y larga"}'
```

Para reenviar o anular, con el `id` que devolvió invitar:

```
curl -i -b cookies.txt -X POST http://localhost:8080/api/v1/accounts/{id}/invitation
curl -i -b cookies.txt -X DELETE http://localhost:8080/api/v1/accounts/{id}/invitation
```

De punta a punta, con la app levantada: `e2e/tests/invitaciones.spec.ts`.

Tests: `InvitacionesIT`, `ActivacionIT` y `ReenvioIT` (`./mvnw verify -Dmodulo=identity`), `InvitationMatrixTest`,
`InvitationEmailTest` y `ActivationRequestTest`.

## Desde otro módulo

`identity.spi.StudentInvitations` es lo que usan los demás módulos para invitar alumnos (la lista del curso). No tiene
endpoint propio. Tests: `InvitacionDeAlumnosIT` y `ReglasDeAlumnoTest`.

- `problemsWith` contesta con las reglas de las cuentas (`Account`): `invalid_email`, `domain_not_allowed`,
  `invalid_name`. No dice si el correo ya tiene cuenta.
- `invite` siempre invita con rol alumno, en la organización del hilo y dentro de la transacción de quien llama:

| Qué hay con ese correo | Respuesta | Correo |
|---|---|---|
| Nada, o solo una invitación anulada | `INVITED`, cuenta nueva | Enlace |
| Alumno pendiente | `INVITED` | Enlace nuevo; agotado el cupo (3 cada 15 minutos, el mismo del reenvío), ninguno |
| Alumno activado | `ALREADY_ACTIVE` | Ninguno |
| Cuenta de otro rol | `NOT_A_STUDENT` | Ninguno |
| Cuenta suspendida, o ninguna viva y una dada de baja | `BLOCKED` | Ninguno |
| Organización suspendida | `BLOCKED` | Ninguno |
| Datos que no pasan `problemsWith` | `INVALID` | Ninguno |

`identity.spi.AccountDirectory.activatedStudents` contesta, de hasta 350 correos, cuáles son de un alumno de la
organización que ya activó su cuenta (aunque esté suspendida). Los demás se ven todos igual. Tests: `CuentasActivadasIT`.

## Qué prueba que funciona

- Responde 201 con la cuenta en `PENDING_EMAIL`. La respuesta no trae el token ni el enlace.
- Llega el correo con `{front}/o/{organización}/activate?token=…`. En la base queda solo el hash.
- Antes de activar, entrar con esa cuenta responde 401 (`invalid-credentials`) con cualquier clave.
- Activar responde 204 sin cookies; después se entra con la clave elegida. Un alumno queda
  `PENDING_COURSE` y el resto `ACTIVE`. El alumno pasa a `ACTIVE` cuando se le aprueba una inscripción
  (ver [`inscripcion.md`](inscripcion.md)).
- Reenviar responde 204, llega un correo nuevo y el enlace anterior da 400. Anular responde 204, el
  enlace da 400, la cuenta queda `DEACTIVATED` y el correo se puede invitar de nuevo.

## Cuidados

- Invitar un rol que no le toca: 403. Un correo que ya tiene cuenta viva en la organización: 409 (si
  está pendiente, el detalle dice que se reenvíe). En otra organización es otra cuenta.
- El correo, hasta 255 caracteres: letras (también `ñ` y las acentuadas), números, `_%+'-` y puntos, con una sola `@` y un dominio sin acentos
  (`Account.normalizeEmail`); con dominios cargados en `PAR-26` tiene que ser exactamente de uno.
- Nombres y apellidos, hasta 100: letras de cualquier alfabeto, números, espacios, apóstrofos, guiones,
  y puntos de abreviatura (`Jr.`, `J.R.R.`). Nada con forma de dirección (`Account.requireName`).
- El rol, por su nombre exacto. Todo lo anterior que no cumpla es 400.
- Un enlace usado, vencido, inventado, de otra cosa, de una invitación anulada o de una organización
  suspendida responde el mismo 400 (`invalid-link`).
- Una clave que no cumple la política, o un dominio que dejó de estar en `PAR-26`, responde 400
  (`validation-error`) y **no** gasta el enlace.
- El enlace vale 7 días y sirve una vez. Si el correo no sale en 15 minutos se descarta y la cuenta
  queda pendiente.
- Reenviar y anular siguen la misma tabla de roles (403). Sobre una cuenta que no está pendiente, 409;
  sobre la de otra organización, 404.
- Se reenvía hasta 3 veces cada 15 minutos por cuenta; la cuarta es 429. Ese cupo es aparte del de
  "olvidé mi clave".
- Reenviar con un dominio que dejó de estar en `PAR-26` es 400.
