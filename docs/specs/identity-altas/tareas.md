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

**Evidencia (2026-12-22).**

| Criterio | Estado | Test |
|---|---|---|
| 7 Antes de activar, 401 | comprobado | `ActivacionIT.activar_deja_entrar_sin_abrir_sesion_y_el_alumno_queda_pendiente_de_curso` |
| 8 204, entra, `ACTIVE` o `PENDING_COURSE` (los cuatro roles), sin sesión | comprobado | el mismo |
| 9 Usado, vencido, inventado, de clave, organización suspendida o invitación anulada: el mismo 400 | comprobado | `ActivacionIT.un_enlace_que_no_sirve_responde_siempre_lo_mismo` |
| 10 Clave o dominio que no sirven: 400 y el enlace sigue | comprobado | `ActivacionIT.una_clave_o_un_dominio_que_no_sirven_no_gastan_el_enlace` |
| 11 El mismo enlace dos veces a la vez: 204 y 400 | comprobado | `ActivacionIT.el_mismo_enlace_dos_veces_a_la_vez_activa_una_sola` |
| 12 Vence esperando la fila (la de la cuenta y la del token) | comprobado | `ActivacionIT.un_enlace_que_vence_mientras_espera_la_fila_no_sirve` |
| A mano en `local` con Mailpit: invitar, leer el correo, activar, entrar | comprobado | alumno y docente |

El orden de `PLAN.md` §11 n.º 287 (revisión, menor 1):
`ActivacionIT.con_un_enlace_inventado_la_clave_que_no_sirve_se_rechaza_igual` y
`ActivacionIT.con_un_enlace_usado_o_anulado_no_se_dice_nada_del_dominio`.

Además: `el_bloqueo_de_la_cuenta_relee_una_entity_ya_cargada`, `ActivationRequestTest` y
`AccountNameTest.el_apostrofo_que_deja_el_teclado_entra`. Que BCrypt corre fuera de la transacción **no tiene test**: se
ve leyendo `InvitationService.activate`.

`lockAccount` no usa una consulta con bloqueo como los demás de `RowLocks`: sobre una cuenta ya cargada que otro cambió,
Hibernate falla por la versión antes de poder releerla. Usa `find` y `refresh` con bloqueo.

A mano: antes de activar 401; clave corta 400 `validation-error`; activar 204 sin `Set-Cookie`; otra vez 400
`invalid-link`; después entra (`PENDING_COURSE` el alumno, `ACTIVE` el docente); ni token ni clave en el log de la app
con pedidos bien formados (con un cuerpo mal armado, el manejador de errores de `platform` registra fragmentos: se arregla
aparte).

Reglas rotas a propósito, una por vez:

| Rotura | Falló |
|---|---|
| Orden token y después cuenta | criterios 11 y 12 |
| La hora antes del bloqueo | criterio 12 |
| `lockAccount` sin releer | el test de la relectura, criterios 11 y 12 |
| La cuenta sin bloqueo | criterios 11 y 12 |
| Sin mirar la organización, el propósito o el estado de la cuenta (una por vez) | criterio 9 |
| Sin revisar el dominio, la política de claves o el tope del token (una por vez) | criterio 10 |
| Sin marcar el token usado | criterio 8 |
| Token y clave en la salida | criterio 8 |
| `toString` sin tapar | `ActivationRequestTest` |
| Sin los apóstrofos nuevos | `AccountNameTest` |
| La política de claves después de mirar el enlace | `con_un_enlace_inventado_la_clave_que_no_sirve_se_rechaza_igual` |
| El dominio antes del estado y la vigencia | `con_un_enlace_usado_o_anulado_no_se_dice_nada_del_dominio` |

## T3 — Reenviar, anular y recuperación de una pendiente (170 + 230)

- **Depende de:** T2
- **Puede tocar:** `backend/**/identity/**`, `docs/mapa-funcionalidades`
- **Qué hacer:** los dos endpoints de `/accounts/{id}/invitation`, contador de 3 cada 15 minutos,
  `PasswordService.requestReset` para una pendiente. Anular y reenviar bloquean en el mismo orden que activar: la
  cuenta (`RowLocks.lockAccount`) y después el token.
- **Listo cuando:** criterios 13 a 16 + gate en verde.

**Evidencia (2026-12-22).**

| Criterio | Estado | Test |
|---|---|---|
| 13 Reenviar: 204, correo nuevo, el anterior 400, 429 la cuarta, 409 activa, 404 otra organización, 403 gestor sobre administrador | comprobado | `ReenvioIT.reenviar_manda_un_enlace_nuevo_y_el_anterior_deja_de_servir`, `la_cuarta_vez_en_quince_minutos_es_429_y_al_cumplirse_se_puede_de_nuevo`, `reenviar_y_anular_solo_valen_sobre_una_pendiente_que_quien_pide_puede_invitar` |
| 14 Anular: 204, enlace 400, correo libre, 409 activa, misma regla de rol y organización | comprobado | `ReenvioIT.anular_desactiva_la_cuenta_borra_su_enlace_y_libera_el_correo`, `reenviar_y_anular_solo_valen_...` |
| 15 "Olvidé mi clave" de una pendiente manda la invitación, 204 igual que un correo que no existe, 429 el cuarto | comprobado | `ReenvioIT.olvide_mi_clave_de_una_pendiente_manda_la_invitacion_y_no_se_distingue`, `..._con_el_dominio_fuera_de_la_lista_responde_igual_y_no_manda` |
| 16 Reenviar y anular contra activar, a la vez | comprobado, en los dos órdenes | `ReenvioIT.reenviar_contra_activar_queda_activada_o_con_el_enlace_nuevo`, `anular_contra_activar_queda_anulada_o_activada` |

Además: dos reenvíos a la vez (`dos_reenvios_a_la_vez_...`), dos anulaciones (`dos_anulaciones_a_la_vez_...`), dos pedidos
con un solo reenvío por gastar (`con_un_reenvio_por_gastar_...`), "olvidé mi clave" detrás de anular o activar
(`olvide_mi_clave_que_llega_detras_...`), el dominio al reenviar (`reenviar_con_un_dominio_...`) y la cuenta borrada
mientras se espera la fila (`una_cuenta_borrada_...`; hoy ningún código borra cuentas). Decisiones: `PLAN.md` §11 n.º 340 a 344.

**Un test que ya existía cambió**, con permiso del coordinador de la tarea:
`InvitacionesIT.la_recuperacion_de_clave_no_sirve_para_una_cuenta_pendiente`. Tenía el comportamiento provisorio de la
n.º 284. Antes esperaba 1 correo después de "olvidé mi clave"; ahora espera 2 y que el último sea un enlace `/activate`.
Cambió también su comentario. La mitad del enlace de clave quedó igual.

A mano en `local` con Mailpit (base descartable): reenviar tres veces 204 y la cuarta 429; el primer enlace 400 y el
último activa; anular 204, el enlace 400, anular otra vez 409 y el correo se puede invitar de nuevo; "olvidé mi clave"
de una pendiente y de un correo inexistente, el mismo 204 sin cuerpo, llega la invitación, el enlace anterior 400 y el
cuarto pedido 429; un docente recibe 403 al reenviar. Ninguno de los 5 tokens ni la clave elegida aparecen en el log.

Reglas rotas a propósito, una por vez; en todas falló `ReenvioIT`:

| Rotura | Falló |
|---|---|
| Reenviar sin borrar el enlace anterior | reenvío, dos reenvíos, contra activar, olvidé mi clave |
| Reenviar o anular sin el permiso `identity.accounts.invite` (una por vez) | la regla de rol y organización |
| Sin la tabla de roles con la fila tomada | la regla de rol y organización |
| Contar antes de mirar quién pide | el cupo |
| Sin mirar que la cuenta esté pendiente | regla, anular, los dos cruces |
| Sin contador, cupo de 2 o de 4, ventana de 14 minutos, cupo por organización | el cupo, incluido el de dos a la vez |
| El contador dentro de la transacción del reenvío | el dominio (el intento cuenta), dos reenvíos |
| La cuenta sin bloqueo | los cruces, dos reenvíos, dos anulaciones, borrada |
| El contador sin bloqueo | dos pedidos con un reenvío por gastar |
| Anular: token antes que la cuenta | los cruces, dos anulaciones, borrada |
| Anular sin borrar el enlace | anular, olvidé mi clave detrás de anular |
| La hora antes del bloqueo, al anular y al reenviar (una por vez) | dos anulaciones; dos reenvíos |
| Reenviar sin revisar el dominio | el dominio |
| El token en la salida | reenvío |
| "Olvidé mi clave" sin reenviar, sin mirar el estado o con el cupo de reenvío | olvidé mi clave |
| "Olvidé mi clave" sin revisar el dominio, o fallando por él | olvidé mi clave con el dominio fuera de la lista |
| Cuenta borrada: sin atrapar la excepción, o sin descartar la transacción | cuenta borrada |

**Correcciones de la revisión (2026-12-22).** Sin cambios en el código de producción.

`ReenvioIT.una_cuenta_que_no_esta_pendiente_no_se_reenvia_ni_se_anula_ni_recibe_otra_invitacion` recorre todos los estados
menos `PENDING_EMAIL`: reenviar y anular dan 409, el estado no cambia y "olvidé mi clave" no manda una invitación.

| Rotura | Falló |
|---|---|
| Reenviar y anular solo rechazan `ACTIVE` y `DEACTIVATED` | ese test (`PENDING_COURSE` y `SUSPENDED`) |
| La invitación de "olvidé mi clave" solo excluye `ACTIVE` y `DEACTIVATED` | el mismo |
| "Olvidé mi clave" trata como pendiente a un `PENDING_COURSE` | el mismo |

Además: `PLAN.md` §11 n.º 340 (deuda por tiempo de respuesta) y 341 (alcance real del tope).

## T4 — Primer administrador (200 + 200)

- **Depende de:** T2
- **Puede tocar:** `backend/**/identity/**`, `backend/README.md`, `docs/mapa-funcionalidades`
- **Qué hacer:** servicio, bloqueo de la organización y el `ApplicationRunner` del comando.
- **Listo cuando:** criterios 17 a 21 + gate en verde.

**Evidencia (2026-12-22).**

| Criterio | Estado | Test |
|---|---|---|
| 17 El alta crea organización, cuenta pendiente y enlace; activa y entra como administrador | comprobado | `PrimerAdministradorIT.el_comando_crea_organizacion_y_administrador_y_el_enlace_solo_va_a_la_salida` |
| 18 Con administrador activo o suspendido, organización suspendida, otro nombre, correo de un no administrador o dominio: falla y no cambia nada | comprobado | `PrimerAdministradorIT.cuando_no_corresponde_falla_y_no_cambia_nada` |
| 19 Repetir con el mismo correo anula el enlace; con otro, anula al pendiente | comprobado | `PrimerAdministradorIT.repetir_con_el_mismo_correo_renueva_el_enlace_y_con_otro_anula_al_pendiente` |
| 20 Dos a la vez: una organización, un administrador no desactivado, un enlace vivo | comprobado | `PrimerAdministradorIT.dos_altas_a_la_vez_de_una_organizacion_nueva_dejan_una_sola`, `..._que_ya_esta_se_deciden_de_a_una` |
| 21 El comando real imprime el enlace, no lo escribe en el log y termina; sin parámetros arranca como siempre | comprobado a mano (abajo) | además `FirstAdminCommandConfigTest`, `PrimerAdministradorIT.en_la_aplicacion_levantada_no_esta_el_comando` |

Además: activar mientras el comando espera (`si_el_pendiente_se_activa_...`), sin abrazo mortal con "olvidé mi clave"
(`no_se_traba_con_la_persona_que_pide_su_enlace_a_la_vez`), códigos de salida y entradas rechazadas sin crear nada
(`sin_los_parametros_o_con_uno_rechazado_...`), topes (`el_nombre_mas_largo_y_el_correo_mas_largo_entran`) y el nombre de
la organización (`OrganizationNameTest`). Decisiones: `PLAN.md` §11 n.º 345 a 349.

A mano con el jar, sin perfil (como una instalación), base vacía y Mailpit, desde Windows PowerShell 5.1:

- Sobre la base vacía aplica las migraciones, imprime el enlace y sale con 0, sin puerto HTTP. El nombre con tildes,
  `N.º`, comillas y paréntesis quedó igual en la base.
- Con el correo andando, sale **antes** de que termine el proceso (llegó a Mailpit y la bandeja quedó vacía). Sin
  `mail.smtp.localhost`, JavaMail tarda unos 10 segundos en Windows: el comando los espera al cerrar.
- Con Mailpit parado: avisa "No se pudo mandar el correo", sale con 0, la fila queda en la bandeja y la aplicación en
  marcha la mandó al volver el correo.
- Con la aplicación en el 8080: el comando no choca. Error de tipeo y corrección; dos procesos a la vez sobre una
  organización nueva (un administrador pendiente, el otro anulado; con correos distintos, el enlace que imprimió el
  primero queda muerto). Activar 204, entrar con código por correo, y repetir sale con 1. El token no está en el log de
  la aplicación.

Reglas rotas a propósito, una por vez, corriendo solo la clase que la tiene que atrapar:

| Rotura | Falló |
|---|---|
| Nombre sin lista de caracteres, sin regla del punto, con invisibles o con `:` libre | `OrganizationNameTest.lo_que_puede_formar_un_enlace_...` |
| Tope de 161, o contado antes de sacar los bordes | `OrganizationNameTest.el_tope_es_de_160_...` |
| El comando sin la condición, sin cerrar el puerto o perdiendo contra `server.port` | `FirstAdminCommandConfigTest` |
| El enlace al log; el enlace en el `toString` | criterio 17; el de repetir |
| Salir con 0 al fallar; no exigir los parámetros; validar el correo después de crear la organización | códigos de salida (y criterio 18 en la primera) |
| Sin mirar el administrador activo, el suspendido, la organización suspendida, el nombre, el dominio o el correo de un no administrador | criterio 18 |
| No anular al pendiente; no borrar el enlace anterior | criterios 19 y 20 |
| Sin atrapar el choque al crear la organización | criterio 20 y el nombre de otra organización |
| La organización sin bloqueo | criterio 20 |
| La organización con `FOR UPDATE` | `no_se_traba_con_la_persona_que_pide_su_enlace_a_la_vez` |
| Las cuentas sin bloqueo | `si_el_pendiente_se_activa_mientras_tanto_el_comando_no_lo_anula` |

**Correcciones de la revisión (2026-12-22)**, `PLAN.md` §11 n.º 345 a 347.

- Con un administrador activo o suspendido **y** otro pendiente no cambia nada:
  `PrimerAdministradorIT.con_un_administrador_activo_o_suspendido_y_otro_pendiente_no_cambia_nada`.
- Se anulan todos los pendientes y el resultado nombra sus correos: `anula_a_todos_los_pendientes_y_dice_a_que_correos`.
- El comando se activa y lee solo de la línea de comandos: `FirstAdminCommandConfigTest`.
- A mano: con las cinco variables de entorno la aplicación arranca como siempre y no crea nada; el paso de activar del
  README, en Windows PowerShell 5.1 con una clave con `ñ` y tildes, responde 204 y con esa clave se entra.

| Rotura | Falló |
|---|---|
| Activo o suspendido más pendiente deja pasar | `con_un_administrador_activo_o_suspendido_y_otro_pendiente_...` |
| Anular solo al primer pendiente; no nombrar al anulado | `anula_a_todos_los_pendientes_...` |
| Rechazar el correo solo si es de un docente | criterio 18 |
| El enlace con `log.debug` o `log.trace` | criterio 17 |
| Activarse por el `Environment`, o siempre | `FirstAdminCommandConfigTest` |
| El rechazo del nombre sin decir cómo escribirlo | `OrganizationNameTest.el_rechazo_dice_como_escribirlo_y_asi_entra` |

Si T3 y T4 van a la vez chocan en `identity`: una después de la otra.
