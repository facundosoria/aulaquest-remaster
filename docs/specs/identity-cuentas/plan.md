# Plan: cuentas

## Enfoque

Todo en `identity`. Cada acción bloquea **las dos cuentas** (quien pide y a quién), en orden de id, y decide con lo
releído: quien hace algo sigue activo mientras lo hace, así que siempre queda al menos un administrador activo, sin
contar ni bloquear la organización. Abrir una sesión también bloquea la cuenta. Para lo que otros módulos atan al rol,
`identity.spi` declara la pregunta y `courses` la contesta (`identity` no puede usar `courses`: sería un ciclo).

## Contratos

- `POST /api/v1/accounts/{id}/suspension` y `DELETE` de lo mismo: 204.
- `POST /api/v1/accounts/{id}/deactivation` `{currentPassword, email, challengeId?, code?}`: 204.
- `PUT /api/v1/accounts/{id}/role` `{role}`: 200 con la cuenta.
- Permiso: el que ya tienen administrador y gestor, `identity.accounts.invite`.
- Tabla `identity_account_change(organization_id, actor_id, account_id, action, previous_value, new_value, created_at)`.
- `identity.spi.RoleCommitments` (la implementa `courses`) y `identity.spi.AccountRoles.lockForRole` (la usa `courses`).
- `POST /api/v1/auth/admin-recovery` `{token, email, password}`: 204. El token lo emite solo el comando.
- `PATCH /api/v1/auth/me` `{firstNames, lastNames}`: 200 con la cuenta.

## Qué se toca

| Parte | Cambio |
|---|---|
| `identity` | Los endpoints, el comando y la migración |
| `courses` | Contesta `RoleCommitments` y bloquea la cuenta al inscribir y al asignar docentes (T2) |

## Cómo se verifica

`EstadoDeCuentaIT` (1-8), `CambiarRolIT` (9-12), `RecuperarAdministradorIT` (13-15), `CorregirNombreIT` (16), y a mano
en `local` con `curl`.

## Riesgos

- El login toma ahora la fila de la cuenta para abrir la sesión: dos entradas de la misma cuenta se ordenan.
- Una sesión que se abra por un camino nuevo sin ese bloqueo vuelve a abrir la carrera del criterio 6.
