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

**Evidencia (2026-12-22).**

| Criterio | Estado | Test |
|---|---|---|
| 1 Matriz, 16 combinaciones | comprobado | `InvitationMatrixTest.quien_invita_a_quien` |
| 2 Invitar un docente, enlace al front, solo el hash | comprobado | `InvitacionesIT.un_administrador_invita_un_docente_y_el_token_solo_viaja_en_el_correo` |
| 3 403 a docente, alumno y gestor que invita administrador | comprobado | `InvitacionesIT.docente_y_alumno_no_invitan_y_el_gestor_no_invita_administradores` |
| 4 Correo repetido 409; en otra organización 201 | comprobado | `InvitacionesIT.un_correo_repetido_es_409_sin_correo_nuevo_y_en_otra_organizacion_es_otra_cuenta` |
| 5 Dominios, dos `@`, topes y máximos | comprobado | `InvitacionesIT.los_topes_el_rol_y_los_dominios_de_la_organizacion`, `InvitationEmailTest` |
| 6 Dos a la vez: 201 y 409, una cuenta, un enlace | comprobado | `InvitacionesIT.dos_invitaciones_a_la_vez_dejan_una_sola_cuenta_y_un_solo_enlace` |

Además: la cuenta pendiente responde 401 con cualquier clave y la recuperación de clave no la toca
(`PLAN.md` §11 n.º 284). No se probó a mano contra la app en `local`: los endpoints se ejercitan por
HTTP real en `InvitacionesIT`.

Reglas rotas a propósito, una por vez:

| Rotura | Falló |
|---|---|
| El gestor puede invitar administradores | `InvitationMatrixTest.quien_invita_a_quien` y el criterio 3 |
| Invitar sin revisar la matriz | criterio 3 |
| El docente con `identity.accounts.invite` | `InvitationMatrixTest.el_permiso_de_invitar_...`, `SessionIssuerTest` (los IT siguen verdes: la matriz da 403) |
| La cuenta pendiente con una clave conocida | criterio 2 |
| Token en claro en la base | criterio 2 |
| Enlace escrito en la salida | criterio 2 |
| Token en la respuesta | criterio 2 |
| Sin revisar el dominio | criterio 5 |
| Dos `@` aceptadas | `InvitationEmailTest` (el IT sigue verde: con dominios cargados también lo frena `PAR-26`) |
| Sin traducir el choque del índice | criterio 6 |
| Enlace de clave a una cuenta pendiente | `InvitacionesIT.la_recuperacion_de_clave_no_sirve_para_una_cuenta_pendiente` |
| Confirmar la clave de una pendiente | el mismo |

**Correcciones de la revisión (2026-12-22)**, `PLAN.md` §11 n.º 285 y 286.

- Correo y nombres por lista de lo permitido: `InvitationEmailTest`, `AccountNameTest`, criterio 5.
- Una cuenta de antes con un correo que hoy no pasaría sigue entrando:
  `InvitacionesIT.una_cuenta_que_ya_existe_entra_aunque_su_correo_no_pase_la_lista`.
- `POST /accounts` a la vez que invitar, con hilos:
  `InvitacionesIT.invitar_a_la_vez_que_el_alta_directa_deja_una_sola_cuenta`.

| Rotura | Falló |
|---|---|
| El correo con la regla vieja | `InvitationEmailTest`, el test de la cuenta que ya existe |
| Nombre sin lista | `AccountNameTest`, criterio 5 |
| Punto en cualquier lado | `AccountNameTest`, criterio 5 |
| Invisibles permitidos en el nombre | `AccountNameTest` |
| Cualquier espacio separa palabras | `AccountNameTest` |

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
