# Plan: segundo factor y recuperación

## Enfoque

- **Todo lo que antes era Redis son tres tablas de PostgreSQL** con su vencimiento: contadores de
  intentos, desafíos del segundo factor y enlaces de un solo uso. Una tarea diaria borra lo vencido.
- **El contador de intentos es una regla pura** (`AttemptCounter`): dado el estado y la hora, dice
  si el intento pasa o hasta cuándo queda bloqueado. Se prueba sin base. La usan el login, el envío
  de códigos y el pedido de recuperación, cada uno con su límite.
- **El login puede terminar de dos formas:** sesión abierta o código pendiente. En el código es un
  tipo con dos casos; en HTTP, 200 o 202.
- **El correo es un puerto de `platform`** (`MailSender`) con un adaptador SMTP. Manda aparte del
  pedido: no lo frena ni lo hace fallar. En `local` apunta a una casilla de desarrollo (Mailpit,
  sumado a `compose.yaml`); en los tests lo reemplaza uno que guarda los correos en memoria.
- **La obligación de cambiar la clave la hace cumplir `platform`**, en el mismo interceptor que
  mira los permisos: el usuario del pedido lleva la marca y el endpoint que se puede usar igual lo
  declara con una anotación.

## Contratos

### API (`/api/v1/auth`), todos públicos salvo el cambio de clave

| Endpoint | Entra | Sale |
|---|---|---|
| `POST /login` (cambia) | igual | 200 `SessionResponse` + cookies, o **202** `ChallengeResponse` sin cookies |
| `POST /2fa/verify` | `{challengeId, code}` | 200 `SessionResponse` + cookies |
| `POST /2fa/resend` | `{challengeId}` | 200 `ChallengeResponse` |
| `POST /password/reset` | `{organization, email}` | 204 siempre |
| `POST /password/reset/confirm` | `{token, newPassword}` | 204 |
| `POST /password/change` (con sesión) | `{currentPassword, newPassword}` | 204 + cookies borradas |

- `ChallengeResponse`: `{challengeId, maskedEmail, expiresAt}`. El email enmascarado deja la
  primera letra y el dominio: `a***@demo.test`.
- El código se acepta con espacios o guiones en el medio.

### Tipos de error nuevos (`ProblemType`)

| Tipo | Status | Cuándo |
|---|---|---|
| `too-many-attempts` | 429 | Se pasó un límite. Lleva `retryAfterSeconds` y el encabezado `Retry-After` |
| `invalid-code` | 400 | Código del segundo factor equivocado, vencido o ya usado; desafío desconocido |
| `invalid-link` | 400 | Token de un enlace usado, vencido, anulado o inventado |
| `password-change-required` | 403 | La cuenta tiene que cambiar la clave antes de usar ese endpoint |

`too-many-attempts` y `password-change-required` van en la sección transversal del catálogo: los
usa `platform`.

### Entre módulos (`platform.spi`)

- `mail.MailSender.send(Mail)` y `mail.Mail(to, subject, text)`.
- `security.AuthenticatedUser` suma `passwordChangeRequired`.
- `security.@AllowedBeforePasswordChange`: se suma a `@Authenticated` o `@RequirePermission` en los
  endpoints que una cuenta con clave inicial sí puede usar.

### Límites (constantes en `identity.domain`, no configuración)

| Qué | Límite | Clave | Al entrar bien |
|---|---|---|---|
| Intentos de login | 5 cada 15 min | organización + email | se borra |
| Códigos enviados | 5 cada 15 min | organización + email | no se borra |
| Pedidos de recuperación | 3 cada 15 min | organización + email | no se borra |

El login bloquea: 30 s que se duplican hasta 15 min; los bloqueos acumulados se olvidan a las 24 h
del último, y después de cada bloqueo hay cinco intentos más. Los otros dos son un cupo simple: el
que se pasa espera a que termine la ventana de 15 minutos. Código: 6 dígitos, 5 min, 5 errores.
Enlace de recuperación: 15 min.

### Datos (prefijo `identity_`)

- `identity_attempt_counter` (global): organization_id, bucket, key_hash (SHA-256 de la clave: no
  se guardan emails de gente que no tiene cuenta), window_started_at, attempts, strikes,
  last_strike_at, locked_until. Único `(organization_id, bucket, key_hash)`.
- `identity_login_challenge` (global, se busca por id): organization_id, account_id, code_hash,
  failed_attempts, created_at, expires_at, consumed_at.
- `identity_one_time_token` (global, se busca por hash): organization_id, account_id, purpose,
  token_hash, created_at, expires_at, used_at.
- `identity_organization` suma `email_second_factor` (nulo = según la instalación).

Las tres son globales por lo mismo que la sesión: se buscan antes de saber la organización, o se
purgan todas juntas. Ninguna se lista ni sale por la API.

### Configuración

| Propiedad | Default | `local` | tests |
|---|---|---|---|
| `aulaquest.identity.second-factor.email-enabled` | `true` | `false` | `false` |
| `aulaquest.identity.front-url` (base de los enlaces) | obligatoria | `http://localhost:4200` | `https://app.aulaquest.test` |
| `aulaquest.mail.from` | obligatoria | `no-responder@aulaquest.test` | igual |
| `spring.mail.host` / `port` | obligatorio / 587 | `localhost` / `1025` (Mailpit) | no se usa |

`application.yml` fija además el remitente de la sesión de correo y tres esperas máximas de SMTP
(10 s); `application-local.yml`, el nombre con el que la aplicación se presenta al servidor. Sin
eso JavaMail averigua el nombre de la máquina dos veces por correo, y en Windows cada correo
tardaba 20 segundos en salir.

## Qué se toca

| Parte | Cambio |
|---|---|
| `platform.spi` | `mail`; marca y anotación de cambio de clave; cuatro tipos en `ProblemType` |
| `platform.infrastructure` | Adaptador SMTP; el interceptor de acceso mira la marca |
| `platform.api.error` | `Retry-After` en `too-many-attempts` |
| `identity` | Contador, desafío, enlace de un solo uso, servicios y endpoints del contrato, purga diaria |
| `db/migration/identity` | Una migración: tres tablas y una columna |
| `testsupport` | Correos en memoria; organización de prueba con segundo factor |
| `backend/pom.xml`, `compose.yaml` | `spring-boot-starter-mail`; servicio `mailpit` |
| `docs/mapa-funcionalidades` | Segundo factor, recuperar y cambiar la clave |
| `e2e` | Una prueba que pide un enlace y lo lee de la casilla de desarrollo |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 6 | `SegundoFactorIT`; `LoginChallengeTest` (vencimiento, intentos, un solo uso) |
| 7 a 9 | `BloqueoIT` |
| 10 y los límites | `AttemptCounterTest` (regla pura, con la hora como dato) |
| 11 a 15 | `RecuperarClaveIT`; `OneTimeTokenTest` |
| 16 a 18 | `CambiarClaveIT` |
| 19 | `e2e/tests/correo.spec.ts`, con la app y Mailpit levantados; y a mano, con el segundo factor prendido |
| 20 | `PurgaIT`: se vencen las filas de una organización, corre la purga y quedan solo las de la otra |

## Riesgos

- **El correo sale aparte y puede fallar sin que el usuario se entere.** Queda en el log; el
  usuario puede pedir otro código o enlace. Los reintentos llegan con `notifications`.
- **El adaptador SMTP no entra en el gate.** Lo prueba `e2e/tests/correo.spec.ts` contra Mailpit,
  que necesita la app levantada (criterio 19).
- **Un contador por fila con muchos intentos a la vez:** la fila se bloquea al leerla. Si dos
  pedidos crean la misma fila al mismo tiempo, el que pierde reintenta una vez, ya con la fila.
- **Sin Redis no hay vencimiento automático:** lo hace la purga diaria. Si no corre, las filas
  vencidas no se usan igual, porque cada lectura mira la fecha.
