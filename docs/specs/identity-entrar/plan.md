# Plan: entrar

## Enfoque

`platform` pone las piezas comunes y `identity` las completa, por puerto invertido: `platform`
declara qué necesita saber del usuario y `identity` se lo responde. Así `platform` sigue sin
depender de nadie.

- **Sesión como hoy y como Akine:** token de acceso firmado (JWT HS256, 10 minutos) y token de
  renovación opaco con rotación, los dos en cookies. El JWT se arma a mano como en Akine (firma
  HMAC, comparación en tiempo constante), sin sumar una librería.
- **Los permisos no viajan en el token.** En cada pedido se lee de la base la sesión, la cuenta y
  la organización. Por eso cerrar sesión o suspender una cuenta corta en el acto.
- **Sin Redis:** sesiones y tokens de renovación son tablas de PostgreSQL.
- **Aislamiento automático:** las entities con dueño llevan `@TenantId` y Hibernate las filtra y
  las guarda con la organización del hilo (`TenantScope`). Se eligió sobre el filtro a mano de
  Akine y del sistema viejo porque olvidarse del filtro deja de ser posible.
- **Como hay cookies, vuelve la protección contra pedidos de otro sitio:** `SameSite=Strict` y un
  filtro que rechaza los pedidos que modifican con un `Origin` que no está permitido. Es un cambio
  de seguridad sobre lo que dejó la etapa 1, que desactivaba esa protección porque no había cookies.

## Contratos

### API (`/api/v1`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `POST /auth/login` | público | `{organization, email, password}` | 200 `SessionResponse` + cookies |
| `POST /auth/refresh` | público (cookie de renovación) | — | 200 `{accessExpiresAt}` + cookies nuevas |
| `POST /auth/logout` | público (cookie de renovación) | — | 204 + cookies borradas |
| `GET /auth/me` | con sesión | — | 200 `SessionResponse` |
| `GET /accounts?page=&size=` | `identity.accounts.read` | — | 200 `PageResponse<AccountResponse>` |
| `GET /accounts/{id}` | `identity.accounts.read` | — | 200 `AccountResponse` o 404 |
| `POST /accounts` | `identity.accounts.create` | `{email, firstNames, lastNames, password}` | 201 `AccountResponse` |

- `SessionResponse`: `{account: AccountResponse, organization: {id, slug, name}, permissions: [..], accessExpiresAt}`.
- `AccountResponse`: `{id, email, firstNames, lastNames, role, status, mustChangePassword}`.
- `PageResponse<T>` (de `platform`): `{items, page, size, totalItems}`; `size` de 1 a 100.

### Cookies

| Cookie | Contenido | Path | Dura |
|---|---|---|---|
| `aq_at` | JWT de acceso | `/api` | 10 minutos |
| `aq_rt` | token de renovación | `/api/v1/auth` | 7 días |

Las dos `HttpOnly`, `SameSite=Strict` y `Secure` (salvo en el perfil `local`, que corre sin HTTPS).

### Tipos de error nuevos (`ProblemType`, sección identity)

| Tipo | Status | Cuándo |
|---|---|---|
| `invalid-credentials` | 401 | Email o clave incorrectos |
| `session-closed` | 401 | La sesión venció, se cerró o se detectó reuso del token de renovación |
| `account-suspended` | 403 | Clave correcta, cuenta suspendida |
| `account-pending-activation` | 403 | Clave correcta, cuenta pendiente de email |

### Entre módulos (`platform.spi`)

- `security.AuthenticatedUser(accountId, organizationId, sessionId, role, permissions)`.
- `security.RequestAuthenticator`: `Optional<AuthenticatedUser> authenticate(HttpServletRequest)`.
  Lo implementa `identity`.
- `security.CurrentUser.require()`: el usuario del pedido, para la capa `api`.
- `security.@PublicEndpoint`, `@Authenticated`, `@RequirePermission("modulo.entidad.accion")`: todo
  endpoint lleva exactamente una.
- `tenant.TenantScope`: la organización del hilo. `tenant.@GlobalEntity("motivo")`: marca una
  entity que no es de una organización.
- `page.PageResponse<T>`.
- `identity.spi` no expone nada todavía: aparece cuando otro módulo lo necesite.

### Datos (prefijo `identity_`)

- `identity_organization` (global): id, slug, name, status, created_at.
- `identity_account` (por organización): id, organization_id, email, first_names, last_names,
  role, status, password_hash, must_change_password, created_at, deactivated_at. Único
  `(organization_id, email)` entre las no desactivadas.
- `identity_session` (global, se busca por id del token): id, organization_id, account_id,
  created_at, refreshed_at, expires_at, revoked_at, revoked_reason.
- `identity_refresh_token` (global, se busca por hash): id, session_id, token_hash, created_at,
  used_at.

Sesión y token de renovación son globales porque se buscan antes de saber la organización; no
tienen listados y su id no se puede adivinar.

### Configuración (`aulaquest.*`)

`security.allowed-origins`, `identity.jwt.secret` (obligatorio, 32 bytes o más),
`identity.access-ttl` (PT10M), `identity.refresh-ttl` (P7D), `identity.refresh-reuse-grace`
(PT30S), `identity.bcrypt-strength` (12; 4 en tests), `identity.cookies.secure` (true).

## Qué se toca

| Parte | Cambio |
|---|---|
| `platform.spi` | `security`, `tenant`, `page`; tipos nuevos en `ProblemType` |
| `platform.infrastructure` | Filtro de autenticación, interceptor de acceso, rutas públicas por anotación, filtro de `Origin`, resolutor de organización para Hibernate, reloj |
| `platform.api` | `VersionController` pasa a `@PublicEndpoint` |
| `identity` (las cinco capas, menos `spi`) | Todo lo de esta spec |
| `db/migration/identity` | Una migración con las cuatro tablas |
| Tests de arquitectura | Cuatro reglas nuevas: acceso declarado, dueño de cada entity, prefijo de tabla, sin SQL nativo |
| `testsupport` | Organización de prueba con un usuario por rol y cliente con sesión |
| `e2e/` (nuevo) | Preparación de Playwright que guarda una sesión por rol |
| `docs/mapa-funcionalidades` | Iniciar sesión, cuentas |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1, 2, 3, 5, 6, 7, 8 | `SesionIT` |
| 4, 9 | `SesionIT` (el estado se cambia en la base) y `AccountTest` (transiciones) |
| 6, 7 | además `RefreshTokenTest` (la decisión, sin base) |
| 10, 11, 16, 17 | `CuentasIT`; `PasswordPolicyTest` |
| 12, 15 | Reglas de arquitectura; cada una se rompe a propósito una vez y tiene que fallar |
| 13, 14 | `AislamientoIT`; `TenantScopeTest` |
| 18 | `OriginPolicyTest` y un caso en `SesionIT` |
| 19 | Arrancar con el perfil `local` y entrar con cada usuario; `SesionIT` comprueba que `demo` no existe con otro perfil |
| 20 | Correr la preparación de Playwright contra el backend local |
| Token de acceso | `JwtAccessTokensTest`: contenido alterado, vencido, otra clave, `alg: none` |

## Riesgos

- **SQL nativo se salta el filtro de organización.** Se prohíbe con una regla; si un módulo lo
  necesita, va a tener que declararlo a propósito.
- **Cambiar de organización con una transacción abierta no tiene efecto.** `TenantScope` lo
  rechaza con un error en vez de seguir con la anterior.
- **JWT a mano.** Es poco código pero es de seguridad: lleva sus tests de firma y vencimiento.
- **Una consulta más por pedido** (sesión, cuenta y organización). Se mide en el piloto.
- **El filtro de `Origin` deja pasar pedidos sin ese encabezado.** Un navegador siempre lo manda
  en un pedido que modifica; `SameSite=Strict` es la primera barrera.
