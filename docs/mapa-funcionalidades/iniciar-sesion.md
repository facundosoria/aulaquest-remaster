# Iniciar sesión

Una persona entra con el nombre corto de su organización, su email y su clave, y queda con una
sesión que se renueva sola y que puede cerrar.

## Partes

- Entrar: `POST /api/v1/auth/login` con `{organization, email, password}`.
- Saber quién soy y qué puedo hacer: `GET /api/v1/auth/me`.
- Renovar la sesión: `POST /api/v1/auth/refresh`.
- Salir: `POST /api/v1/auth/logout`.

El código por correo después de la clave está en [`segundo-factor.md`](segundo-factor.md); recuperar
o cambiar la clave y el bloqueo por intentos, en [`clave.md`](clave.md). Todavía no hay activación
de cuenta por correo: llega con el registro.

## Cómo se llega

Pantalla: el front en modo monolito entra en `/o/<organización>/login`, lleva a cada rol a su inicio y sale desde el menú de la cuenta.

Solo backend, sin pantalla. Entrar, renovar y salir son públicos; `me` pide sesión.

La sesión son dos cookies que pone el login y que el cliente tiene que devolver:

| Cookie | Qué es | A qué rutas viaja | Dura |
|---|---|---|---|
| `aq_at` | Token de acceso | `/api` | 10 minutos |
| `aq_rt` | Token de renovación | `/api/v1/auth` | 7 días, y se cambia en cada renovación |

## Cómo se prueba

Con la app levantada (ver el índice) y los usuarios de la organización `demo`:

```
curl -c cookies.txt -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"organization":"demo","email":"admin@demo.test","password":"aulaquest-demo"}'
curl -b cookies.txt http://localhost:8080/api/v1/auth/me
curl -b cookies.txt -c cookies.txt -X POST http://localhost:8080/api/v1/auth/refresh
curl -b cookies.txt -X POST http://localhost:8080/api/v1/auth/logout
```

El test que la recorre entera es `SesionIT`: desde `backend/`, `./mvnw verify -Dmodulo=identity`.

## Qué prueba que funciona

- El login responde 200 (202 si la organización pide el código por correo) con `account`, `organization`, `permissions` y `accessExpiresAt`, y dos
  encabezados `Set-Cookie` con `HttpOnly` y `SameSite=Strict`.
- `me` con esas cookies devuelve la misma cuenta; sin cookies, 401.
- Después de salir, `me` y `refresh` con las cookies viejas responden 401.
- En la base queda una fila en `identity_session` por cada login y una en `identity_refresh_token`
  por cada token entregado (solo su hash).

## Cuidados

- Una organización que no existe y una suspendida responden el mismo 404; un email que no existe
  y una clave equivocada, el mismo 401 (`invalid-credentials`). Es a propósito.
- El sexto intento de entrar en 15 minutos responde 429 (`too-many-attempts`): ver
  [`clave.md`](clave.md).
- Una cuenta suspendida o sin activar se entera de su estado (403) solo si la clave es correcta.
- Un token de renovación ya usado se acepta de nuevo durante 30 segundos. Pasado ese tiempo,
  presentarlo cierra la sesión entera (`session-closed`): es la señal de que alguien tiene una copia.
- Un pedido que modifica (POST, PUT, PATCH, DELETE) con un encabezado `Origin` que no está en
  `aulaquest.security.allowed-origins` responde 403 aunque traiga la sesión. `curl` no manda
  `Origin`, así que pasa; un navegador desde otro puerto, no. En local el origen permitido es
  `http://localhost:4200`.
- Fuera del perfil `local` las cookies son `Secure`: sin HTTPS el navegador las descarta.
- Con la base caída, un pedido con sesión responde 503 (`service-unavailable`) y no toca las
  cookies: el cliente reintenta, no da la sesión por terminada. El 401 queda para un token
  inválido o vencido y una sesión cerrada, y un error de SQL o de programación es 500. Lo prueban
  `SecurityProblemIT`, `DatabaseOutageTest` y `BaseCortadaIT`.
- El cuerpo va en JSON y hasta 2 MiB: un formulario es 415 y uno más grande, 413.
- Más de 600 pedidos por minuto de una misma IP a `/api/v1/auth/**` responden 429
  (`too-many-attempts`) con `Retry-After`, antes de mirar el cuerpo o la base. Detrás de un proxy hay
  que configurar `AULAQUEST_TRUSTED_PROXIES`: ver [`backend/README.md`](../../backend/README.md).
  Lo prueban `RateLimitIT`, `RateLimiterTest` y `ClientKeyTest`.
- El permiso no viaja en el token: suspender una cuenta o una organización corta sus sesiones en
  el pedido siguiente.
- Un cuerpo o un parámetro con un carácter nulo (U+0000) es 400 en toda la API, también un cuerpo con medio emoji (un
  surrogate suelto), y una fecha fuera de
  los años 1900 a 9999 también (`PLAN.md` §11 n.º 221 y 222). Al entrar, da igual que la cuenta exista.
