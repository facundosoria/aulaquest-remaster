# Tareas: altas

En orden, una por PR, todas en `identity`. Identificador para el gate: `identity-altas/T<n>`.
Tamaños estimados: código de producción + tests, en líneas.

Común a todas: **No puede tocar** otros módulos, `platform`, `db/migration`, `architecture/`,
`scripts/`. Puede anotar en `PLAN.md` §11 y §12. **Riesgo:** alto (login y permisos, lectura
completa). **Evidencia:** un estado por criterio, los tests que corrieron, cada regla de seguridad
rota a propósito una vez, y el recibo del gate.

## T1 — Invitar (250 + 200)

- **Depende de:** spec aprobada
- **Puede tocar:** `backend/**/identity/**`, `SessionIssuerTest`, `SesionIT` (solo sumar el permiso
  nuevo a las listas exactas), `docs/mapa-funcionalidades`
- **Qué hacer:** `identity.accounts.invite`; matriz rol contra rol; regla de dominios con `PAR-26`;
  clave inservible; propósito `ACTIVATION` (7 días); correo; `POST /accounts/invitations`.
- **Listo cuando:** criterios 1 a 6 + `git gate` en verde.

## T2 — Activar (170 + 230)

- **Depende de:** T1
- **Puede tocar:** `backend/**/identity/**`, `docs/mapa-funcionalidades`
- **Qué hacer:** `POST /auth/activation`, `lockAccount`, orden de bloqueos.
- **Listo cuando:** criterios 7 a 12 + gate en verde + en `local`: invitar, leer el correo en
  Mailpit, activar y entrar.

## T3 — Reenviar, anular y recuperación de una pendiente (170 + 230)

- **Depende de:** T2
- **Puede tocar:** `backend/**/identity/**`, `docs/mapa-funcionalidades`
- **Qué hacer:** los dos endpoints de `/accounts/{id}/invitation`, contador de 3 cada 15 minutos,
  `PasswordService.requestReset` para una pendiente.
- **Listo cuando:** criterios 13 a 16 + gate en verde.

## T4 — Primer administrador (200 + 200)

- **Depende de:** T2
- **Puede tocar:** `backend/**/identity/**`, `backend/README.md`, `docs/mapa-funcionalidades`
- **Qué hacer:** servicio, bloqueo de la organización y el `ApplicationRunner` del comando.
- **Listo cuando:** criterios 17 a 21 + gate en verde.

Si T3 y T4 van a la vez chocan en `identity`: una después de la otra.
