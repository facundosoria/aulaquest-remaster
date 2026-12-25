# Cuentas

Ver las cuentas de la organización propia, crear otro administrador y cortarle o devolverle el acceso a una cuenta.

## Partes

- Listar, de a páginas: `GET /api/v1/accounts?page=0&size=20` (ordenado por apellido).
- Ver una: `GET /api/v1/accounts/{id}`.
- Crear un administrador con una clave inicial: `POST /api/v1/accounts` con
  `{email, firstNames, lastNames, password}`.

- Corregir el nombre propio (cualquier rol): `PATCH /api/v1/auth/me` con `{firstNames, lastNames}`; hasta 100
  caracteres cada uno (`CorregirNombreIT`). Cada cambio queda en `identity_account_change`.
- Cambiar el rol: `PUT /api/v1/accounts/{id}/role` con `{role}`.
- Suspender y reactivar: `POST` y `DELETE /api/v1/accounts/{id}/suspension`.
- Dar de baja: `POST /api/v1/accounts/{id}/deactivation` con `{currentPassword, email, challengeId?, code?}`. Con
  segundo factor, `challengeId` y `code` salen de un login propio (202).

Las cuentas de los demás roles nacen por invitación (ver [`invitaciones.md`](invitaciones.md)).

## Cómo se llega

Pantalla (modo monolito): La administración de cuentas está en `/admin/users`.

Pantalla (modo monolito): Activar la cuenta (`/activate`) y registrarse con código (`/register`).

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Endpoint | Permiso | Quién lo tiene |
|---|---|---|
| Listar y ver | `identity.accounts.read` | Administrador y gestor |
| Crear | `identity.accounts.create` | Administrador |
| Suspender, reactivar, dar de baja, cambiar el rol | `identity.accounts.invite` | Administrador, sobre cualquiera; gestor, sobre docentes y gestores (y solo entre esos dos roles) |

## Cómo se prueba

Después de entrar como `admin@demo.test` guardando las cookies en `cookies.txt`:

```
curl -b cookies.txt 'http://localhost:8080/api/v1/accounts?size=2'
curl -b cookies.txt -X POST http://localhost:8080/api/v1/accounts \
  -H 'Content-Type: application/json' \
  -d '{"email":"otra@demo.test","firstNames":"Otra","lastNames":"Admin","password":"una clave larga"}'
curl -b cookies.txt -X PUT http://localhost:8080/api/v1/accounts/<id>/role \
  -H 'Content-Type: application/json' -d '{"role":"GESTOR"}'
curl -b cookies.txt -X POST http://localhost:8080/api/v1/accounts/<id>/suspension
curl -b cookies.txt -X DELETE http://localhost:8080/api/v1/accounts/<id>/suspension
```

Los tests que la recorren son `CuentasIT`, `EstadoDeCuentaIT`, `CambiarRolIT` y `AislamientoIT`: desde `backend/`,
`./mvnw verify -Dmodulo=identity`.

## Qué prueba que funciona

- El listado devuelve `{items, page, size, totalItems}` y solo cuentas de la organización de quien
  pregunta. En `demo`, recién creada, `totalItems` es 6.
- Crear responde 201 con la cuenta: rol `ADMIN`, estado `ACTIVE` y `mustChangePassword: true`. Con
  ese email y esa clave se puede entrar.
- Un alumno o un docente reciben 403 al listar; un gestor, 403 al crear.

- La suspendida recibe 403 al entrar y sus sesiones abiertas dejan de servir en el acto; reactivarla no las devuelve.

## Cuidados

- Nadie actúa sobre su propia cuenta (409). Cada acción queda en `identity_account_change`.
- Cambiar el rol cierra las sesiones. Quien da una cohorte sin archivar o está inscripto en una recibe 409: primero
  se lo quita de la cohorte.
- A quien suspendió un administrador, solo un administrador la reactiva: el gestor recibe 403.
- Solo se suspende una cuenta activa. La baja no se deshace, no borra datos y libera el correo.
  Quién puede volver a invitar ese correo depende de quién la dio de baja: ver [`invitaciones.md`](invitaciones.md).

- El correo, los nombres y los apellidos solo aceptan lo de la lista (ver
  [`invitaciones.md`](invitaciones.md)); las cuentas que ya existían se siguen encontrando como están.
- Pedir por id una cuenta de otra organización responde 404, igual que una que no existe.
- La clave lleva 12 caracteres o más, hasta 72 bytes, y no puede ser de las comunes
  (`backend/src/main/resources/identity/common-passwords.txt`): si no, 400.
- Un email que ya tiene una cuenta viva en la organización responde 409. El mismo email en otra
  organización es otra cuenta y no choca.
- `size` va de 1 a 100.
