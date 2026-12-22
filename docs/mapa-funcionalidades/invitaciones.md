# Invitaciones: dar de alta una cuenta por correo

Un administrador o un gestor invita por correo; la cuenta nace pendiente y la persona la activa con
el enlace.

## Partes

- Invitar: `POST /api/v1/accounts/invitations` con `{email, firstNames, lastNames, role}`.
- Activar, reenviar, anular y el primer administrador todavía no están (spec
  [`identity-altas`](../specs/identity-altas/spec.md), T2 a T4).

## Cómo se llega

Solo backend, con sesión y el permiso `identity.accounts.invite` (administrador y gestor).

| Quien invita | Puede invitar |
|---|---|
| Administrador | `ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT` |
| Gestor | `GESTOR`, `PROFESSOR`, `STUDENT` |
| Docente, alumno | nadie |

La tabla está en un solo lugar: `InvitationPolicy`.

## Cómo se prueba

Con la app levantada (ver el índice), después de entrar como `admin@demo.test`:

```
curl -i -b cookies.txt -X POST http://localhost:8080/api/v1/accounts/invitations \
  -H 'Content-Type: application/json' \
  -d '{"email":"nueva@demo.test","firstNames":"Persona","lastNames":"Nueva","role":"PROFESSOR"}'
```

El correo "Activá tu cuenta de AulaQuest" queda en `http://localhost:8025`.

Tests: `InvitacionesIT` (`./mvnw verify -Dmodulo=identity`), `InvitationMatrixTest` e
`InvitationEmailTest`.

## Qué prueba que funciona

- Responde 201 con la cuenta en `PENDING_EMAIL`. La respuesta no trae el token ni el enlace.
- Llega el correo con `{front}/o/{organización}/activate?token=…`. En la base queda solo el hash.
- Entrar con esa cuenta responde 401 (`invalid-credentials`) con cualquier clave.

## Cuidados

- Invitar un rol que no le toca: 403. Un correo que ya tiene cuenta viva en la organización: 409 (si
  está pendiente, el detalle dice que se reenvíe). En otra organización es otra cuenta.
- El correo, hasta 255 caracteres: letras (también `ñ` y las acentuadas), números, `_%+'-` y puntos, con una sola `@` y un dominio sin acentos
  (`Account.normalizeEmail`); con dominios cargados en `PAR-26` tiene que ser exactamente de uno.
- Nombres y apellidos, hasta 100: letras de cualquier alfabeto, números, espacios, apóstrofos, guiones,
  y puntos de abreviatura (`Jr.`, `J.R.R.`). Nada con forma de dirección (`Account.requireName`).
- El rol, por su nombre exacto. Todo lo anterior que no cumpla es 400.
- El enlace vale 7 días y sirve una vez. Si el correo no sale en 15 minutos se descarta y la cuenta
  queda pendiente.
- "Olvidé mi clave" de una cuenta pendiente responde 204 y no manda nada, hasta que exista el
  reenvío.
