# Clave: recuperarla, cambiarla y el freno a quien la prueba

Quien olvidó la clave elige otra con un enlace que le llega por correo; quien tiene sesión la
cambia; quien prueba claves contra una cuenta queda frenado.

## Partes

- Pedir el enlace: `POST /api/v1/auth/password/reset` con `{organization, email}`.
- Elegir la clave nueva: `POST /api/v1/auth/password/reset/confirm` con `{token, newPassword}`.
- Cambiar la clave propia: `POST /api/v1/auth/password/change` con `{currentPassword, newPassword}`.
- Clave inicial: una cuenta marcada para cambiar la clave solo puede ver quién es, cambiarla y salir.
- Bloqueo por intentos de entrar.

## Cómo se llega

Solo backend, sin pantalla. Pedir y confirmar son públicos; cambiar pide sesión.

El enlace del correo apunta al front: `{aulaquest.identity.front-url}/o/{organización}/reset?token=…`.
Mientras no haya front, el token se copia del correo.

## Cómo se prueba

Con la app levantada (ver el índice) y la casilla de desarrollo en `http://localhost:8025`:

```
curl -i -X POST http://localhost:8080/api/v1/auth/password/reset -H 'Content-Type: application/json' \
  -d '{"organization":"demo","email":"alumno@demo.test"}'
# 204. El token está en el correo "Elegí una contraseña nueva para AulaQuest".
curl -i -X POST http://localhost:8080/api/v1/auth/password/reset/confirm -H 'Content-Type: application/json' \
  -d '{"token":"…","newPassword":"una clave nueva y larga"}'
```

Para cambiarla con sesión (después de entrar con `-c cookies.txt`):

```
curl -i -b cookies.txt -X POST http://localhost:8080/api/v1/auth/password/change \
  -H 'Content-Type: application/json' \
  -d '{"currentPassword":"aulaquest-demo","newPassword":"una clave nueva y larga"}'
```

Para ver el bloqueo: seis logins seguidos con la clave equivocada; el sexto responde 429.

Tests: `RecuperarClaveIT`, `CambiarClaveIT` y `BloqueoIT` (`./mvnw verify -Dmodulo=identity`); las
duraciones del bloqueo, en `AttemptCounterTest`. En `e2e/`, `correo.spec.ts` pide un enlace y lo
lee de la casilla: es la única prueba que manda un correo de verdad.

## Qué prueba que funciona

- Pedir el enlace responde 204 exista o no el email; si existe, llega el correo.
- Después de confirmar o de cambiar: se entra con la clave nueva y no con la vieja, las sesiones
  que estaban abiertas responden 401 y llega el correo "Cambió tu contraseña de AulaQuest".
- El cambio con sesión además borra las dos cookies: hay que volver a entrar.
- Bloqueado responde 429 con `retryAfterSeconds` y el encabezado `Retry-After`.

## Cuidados

- Los usuarios de `demo` son fijos: si se le cambia la clave a uno, Playwright deja de poder entrar
  con él. Devolverle `aulaquest-demo` o empezar de cero con `docker compose down -v`.
- El enlace vale 15 minutos y una sola vez; pedir otro anula el anterior. Usado, vencido, anulado
  o inventado responden el mismo 400 (`invalid-link`).
- Una clave nueva que no cumple la política (12 caracteres o más, hasta 72 bytes, no común)
  responde 400 y **no** gasta el enlace.
- Se aceptan 3 pedidos de enlace cada 15 minutos por email; el cuarto responde 429 hasta que
  termina la ventana.
- Entrar: 5 intentos cada 15 minutos por organización y email; el sexto bloquea 30 segundos, y
  cada bloqueo siguiente dura el doble, hasta 15 minutos. Mientras dura, ni la clave correcta
  entra. Se cuenta igual contra emails que no existen. Para destrabar a mano una cuenta en local:
  borrar su fila de `identity_attempt_counter` (no guarda el email, guarda su hash con clave) o esperar.
- Una cuenta pendiente de activar recibe de nuevo su invitación en vez del enlace de clave (responde el
  mismo 204, con el mismo límite), y un enlace de clave no le sirve: se activa con su invitación (ver
  [`invitaciones.md`](invitaciones.md)). Si su dominio dejó de estar permitido, no llega nada.
- Una cuenta suspendida también recibe el enlace y cambia la clave, pero sigue sin poder entrar.
- Con clave inicial (`mustChangePassword`), cualquier otro endpoint responde 403
  (`password-change-required`). Un endpoint nuevo que esa cuenta sí tenga que poder usar lleva
  `@AllowedBeforePasswordChange`.
- Los desafíos, enlaces, sesiones y contadores vencidos los borra una tarea todos los días a las
  3:30 (`IdentityHousekeeping`). Vencidos no se usan aunque sigan en la tabla.
- El correo con el enlace sale por la bandeja de salida de `platform` (`platform_mail_outbox`): si el servidor de
  correo falla se reintenta con esperas de 10 s, 30 s, 1, 2, 4 y 8 minutos, la última cortada a los 15 minutos de
  creado (que es lo que dura el enlace): ese es el último intento y, si falla, el correo se descarta. El log del
  descarte no trae la dirección ni el cuerpo. Detalle en
  [`segundo-factor.md`](segundo-factor.md).
