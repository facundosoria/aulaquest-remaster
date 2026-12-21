# Tareas: la sala de la cohorte y los mensajes directos

Identificador para el gate: `chat/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo. De T3
en adelante van de a una: comparten `chat/application` y `chat/api`.

Dependencias con otras specs: T3 espera a `notifications/T1` (`cohortsWhereStudent` y `staff` en
`courses.spi`). Ninguna otra spec espera a esta.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/chat/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `chat` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `MessageText` (normaliza y acepta por categorías Unicode, `spec.md` "Mensaje"; el
  largo en caracteres después de normalizar), `PairKey` (el par ordenado de un directo; rechaza el
  mismo id dos veces), `SendLimit` (10 en 5 s: con la cuenta de los últimos 5 s, si pasa y cuánto
  falta) y `ChatAccessRules` (lee, escribe o nada según el tipo de sala, el estado de la cohorte, el
  papel o la inscripción, la cohorte activa en común y el bloqueo).
- **Listo cuando:** criterios 4 y 5 en su parte pura + `ChatAccessRulesTest` con la tabla "Quién
  puede qué" + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: 2.000 sí y 2.001 no con letras, emojis (un
  carácter cada uno) y sílabas hangul; `\r\n` queda `\n`; U+0000, U+0007, U+202E, U+2066, U+200B,
  U+E000 y un sustituto suelto no; U+200D en un emoji compuesto, una tilde combinada y `<script>` sí.
  Rotura a propósito: aceptar toda la categoría de formato (pasa U+202E) y contar en unidades UTF-16
  (2.000 emojis no pasan).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/chat/domain` (menos `domain/rules`), `chat/infrastructure`,
  `db/migration/chat`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, `spi`
- **Qué hacer:** la migración con las seis tablas del plan, sus `CHECK`, únicos parciales e índices;
  las entities con `@TenantId`; `Room` sabe dar el número siguiente; los puertos en `domain/port`,
  con la sala bloqueada (`PESSIMISTIC_WRITE`) y los mensajes por `(room_id, seq)` en los dos
  sentidos.
- **Listo cuando:** `RoomTest` en verde; la aplicación arranca sobre la base vacía (Hibernate valida
  el esquema); las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d chat_message` en la base local; rotura a propósito: sacar
  `@TenantId` de una entity (falla `DataOwnershipTest`).

## T3 — Sala de la cohorte, mensajes y no leídos

- **Depende de:** T1, T2, `notifications/T1`
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), `platform/spi/error/ProblemType.java` (solo una
  sección chat nueva), tests de `chat`
- **No puede tocar:** otros módulos (`courses` e `identity` se usan por su `spi` sin cambiarlos)
- **Qué hacer:** `ChatAccess` (plan, "Enfoque"), `ChatPermissions` y su `PermissionGrants`, los dos
  tipos de error; `GET /rooms` (solo salas de cohorte por ahora), `GET /cohorts/{cohortId}/room`,
  `GET /rooms/{roomId}`, mensajes (mandar bajo bloqueo de la sala, listar por `after` y `before`),
  leído y `GET /unread`; el límite de envío.
- **Listo cuando:** criterios 1 a 10 (la parte de directos del 10 queda para T4) + la parte de salas
  del 19 + gate en verde.
- **Evidencia:** resultado de `SalaCohorteIT`, `MensajesIT` y `NoLeidosIT`; la salida de la carrera
  del 7 (números seguidos, nadie se saltea uno) y de 20 hilos escribiendo en la misma sala (tiempo
  por mensaje); con `curl` contra la app levantada en `local`: el alumno de `demo` abre la sala de su
  cohorte, manda un mensaje con `<b>hola</b>` (vuelve igual), el docente lo lee con `after` y lo
  marca leído, el contador baja; el mensaje 11 en 5 s da 429. Medir un pedido de `after` con 500
  mensajes en la sala y anotarlo en "Riesgos". Roturas a propósito: tomar el número sin bloquear la
  sala (el 7 repite o saltea un número) y no preguntar a `courses` si el alumno sigue validado (el 2
  falla).

## T4 — Directos y bloqueo

- **Depende de:** T3
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), tests de `chat`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `POST /directs`, los directos en `GET /rooms` y en `/unread`, la regla de escritura
  con cohorte activa en común y bloqueo; `GET`, `PUT` y `DELETE /blocks` (hasta 500 por cuenta).
- **Listo cuando:** criterios 10 a 14 + la parte de directos del 19 + gate en verde.
- **Evidencia:** resultado de `DirectosIT`; con `curl` contra `demo`: dos alumnos de la cohorte
  abren un directo y se escriben; uno bloquea al otro y el siguiente mensaje da 409; el docente
  retira a uno de la cohorte y el directo queda de solo lectura; el administrador recibe 404 al pedir
  el directo. Rotura a propósito: mirar el bloqueo en un solo sentido (el 13 falla) y aceptar una
  cohorte archivada como "en común" (el 12 falla).

## T5 — Moderación de la sala

- **Depende de:** T4
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), tests de `chat`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** reportar un mensaje de la sala de cohorte, listar los reportes de una cohorte,
  resolver o descartar, ocultar y restaurar un mensaje, el registro de cada acción; lo oculto sin
  texto para quien no modera ni es el autor, y fuera de los no leídos.
- **Listo cuando:** criterios 15 a 18 + gate en verde.
- **Evidencia:** resultado de `ModeracionChatIT`; con `curl` contra `demo`: un alumno reporta un
  mensaje, el docente lo ve, lo oculta con motivo y resuelve el reporte; otro alumno recibe el mensaje
  con `body: null`; el docente de solo lectura recibe 403. Rotura a propósito: devolver el texto de un
  oculto a un alumno (el 16 falla) y dejar moderar al docente de solo lectura (el 17 falla).

## T6 — Aislamiento, mapa y cierre

- **Depende de:** T5
- **Puede tocar:** tests de `chat`, `docs/mapa-funcionalidades` (archivo nuevo `chat.md` y su fila en
  el `README`)
- **No puede tocar:** código de producción (si hace falta, se avisa y se anota acá)
- **Qué hacer:** `AislamientoChatIT` completo con dos organizaciones (criterio 19); la entrada del
  mapa: sala de la cohorte, directos, bloqueo, no leídos, moderación, qué es de solo lectura y cómo
  se prueba en `local`.
- **Listo cuando:** criterio 19 + todos los anteriores siguen en verde + `git gate` en verde con el
  backend completo.
- **Evidencia:** resultado de `AislamientoChatIT`; el tiempo de `./mvnw verify -Dmodulo=chat` y del
  gate completo; rotura a propósito: sacar `@TenantId` de `ChatMessage` (fallan `DataOwnershipTest`
  y el 19).

## Resultado de las tareas

Lo que cada tarea entregó, con el test de cada criterio y la rotura a propósito que ese test atrapa.

### T1 — Reglas puras (hecha)

| Criterio o regla | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 4 (parte pura): 2.000 pasan y 2.001 no, con letras, emojis y hangul | `MessageTextTest.el_largo_se_cuenta_en_caracteres`, `los_emojis_cuentan_uno_aunque_ocupen_dos_unidades_utf16` | Contar `text.length()` (unidades UTF-16): fallan los dos con "tiene como mucho 2000 caracteres" |
| 4: el largo es el de después de normalizar | `el_largo_se_cuenta_despues_de_normalizar`, `un_caracter_que_nfc_alarga_cuenta_por_lo_que_se_guarda` | Contar antes de normalizar |
| 4: vacío o solo espacios, 400 | `vacio_o_solo_espacios_es_400`, `solo_marcas_no_es_un_mensaje` | Quitar la comprobación de "algo escrito" |
| 5 (parte pura): control, `U+202E`, `U+200B`, uso privado y sustituto suelto, 400 | `MessageTextTest.rechaza_lo_que_no_esta_en_la_lista` (25 formas), `el_texto_con_un_caracter_prohibido_se_rechaza_en_cualquier_lugar`, y el barrido `ningun_caracter_de_control_formato_privado_o_sin_asignar_esta_en_la_lista` sobre todo Unicode | Aceptar la categoría de formato entera: fallan 11 casos (pasa `U+202E`, `U+200B`, `U+2066`…) y el barrido |
| 5: `<script>`, emoji con `U+200D`, tilde combinada y `data:text/html,…` pasan igual | `MessageTextTest.acepta_y_devuelve_igual_como_texto` | Rechazar `<` o `data:` |
| `\r\n` y `\r` quedan `\n`; NFC | `los_saltos_de_linea_quedan_como_n`, `pasa_a_nfc_y_no_recorta` | — |
| El unificador solo une | `el_unificador_solo_vale_entre_dos_caracteres_que_no_son_espacio` | Aceptar `U+200D` siempre |
| 11 (parte pura): el par ordenado, en cualquier orden; el mismo id dos veces, 400 | `PairKeyTest` | Ordenar con `UUID.compareTo` (con signo): fallan `el_menor_va_primero_como_ordena_postgresql` y `un_par_desordenado_o_repetido_no_se_construye` |
| 8 (parte pura): 10 en 5 s | `SendLimitTest` | Cambiar `< MAX` por `<= MAX`: fallan tres |
| Topes de id propio, motivo, comentario y notas en el largo máximo | `ChatLimitsTest` | — |
| "Quién puede qué" (1 a 3, 11 a 14, 17 en su parte pura) | `ChatAccessRulesTest` (estado de la cohorte × papel, y el directo según cohorte en común y bloqueo) | Dejar moderar a todo el personal (también al de solo lectura): fallan dos |

Decisiones que la spec no daba: `plan.md`, "Decisiones al implementar". Corregida en `plan.md` una afirmación
falsa de la spec ("NFC nunca alarga": `U+0958` pasa a dos caracteres).

### T2 — Datos y entities (hecha)

Migración `db/migration/chat/V202612192700__chat_nucleo.sql` con las seis tablas del plan (más `report_id` en
`chat_moderation_action`, ver `plan.md`, "Decisiones al implementar"). Entities `Room`, `Message`, `ReadState`,
`Block`, `Report` y `ModerationAction`, con `@TenantId`; puertos en `domain/port` (`Rooms`, `Messages`,
`ReadStates`, `Blocks`, `Reports`, `ModerationActions`, `RowLocks`) y sus repositorios en `infrastructure`. La
aplicación arranca sobre la base vacía con el esquema validado por Hibernate (corrida contra el PostgreSQL local, la
base de `\d chat_message` de abajo).

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| `Room` da el número siguiente sin saltos y deja la hora del último | `RoomTest.el_numero_siguiente_no_salta_ninguno`, `deja_la_hora_del_ultimo_mensaje_y_esa_hora_no_retrocede` | Subir `lastSeq` de a dos |
| Toda entity es de una organización | `DataOwnershipTest` (existente) | Sacar `@TenantId` de `Message`: falla `toda_entity_es_de_una_organizacion_o_se_declara_global` |
| La sala bloqueada se relee de la base | `DatosChatIT.la_sala_bloqueada_se_lee_de_la_base_aunque_ya_estuviera_cargada`, `una_sala_ajena_no_se_bloquea` | Devolver la instancia cargada sin `refresh` |
| Una sola sala por cohorte y por par; el par con los dos extremos de uuid entra al `CHECK` | `DatosChatIT.una_sala_de_cohorte_y_un_directo_se_guardan_y_se_leen`, `dos_salas_de_la_misma_cohorte_o_del_mismo_par_chocan`, `la_forma_de_la_sala_la_cuida_la_base` | Ordenar el par con `UUID.compareTo`: el `CHECK` rechaza el directo `ffff…`/`0000…` |
| Número e id propio únicos; texto de hasta 2.000 con emojis y hangul, no 2.001 | `DatosChatIT.un_numero_repetido_en_la_sala_choca_y_en_otra_sala_no`, `el_id_propio_es_unico_por_sala_y_autor_y_sin_id_no_choca`, `el_texto_llega_a_2000_caracteres_en_cualquier_escritura_y_vuelve_igual` | Sacar un único parcial o el `CHECK` del texto |
| Mensajes por `(room_id, seq)` en los dos sentidos | `DatosChatIT.los_mensajes_se_piden_por_numero_en_los_dos_sentidos`, `los_mensajes_de_una_cuenta_despues_de_una_hora_salen_por_su_indice` | — |
| La marca de lectura es una por sala y cuenta, y la primera siempre inserta | `DatosChatIT.la_marca_de_lectura_es_una_por_sala_y_cuenta`, `MensajeYReporteTest.la_marca_de_lectura_sube_y_no_retrocede` | Sacar `Persistable` de `ReadState`: la segunda primera marca hace `merge` y pisa la fila (fallaba antes de la corrección) |
| Un reporte pendiente por miembro y mensaje; el resuelto deja quién y cuándo | `DatosChatIT.un_miembro_no_tiene_dos_reportes_pendientes…`, `la_base_cuida_que_un_reporte_resuelto_tenga_quien_y_cuando` | Sacar el único parcial |
| Aislamiento de los datos | `DatosChatIT.una_sala_de_otra_organizacion_no_se_ve_ni_por_su_id` | — |

`\d chat_message` y `\d chat_room` de la base local: `D:\dev-cache\tmp\chat\T2-d-chat_message.txt`.

Fila que bloquea cada escritura (barrido de `carrera-sin-bloqueo`): T2 no tiene servicios; solo `RowLocks.lockRoom`
(`FOR UPDATE` de `chat_room`, releída con `refresh`). Los servicios de T3 en adelante anotan acá cuál toman.

### T3 — Sala de la cohorte, mensajes y no leídos (hecha)

**T3 usa `notifications/T1` copiado tal cual** (`courses.spi`: `CohortMemberships.staff` y `cohortsWhereStudent`):
por pedido del coordinador se copiaron byte a byte, sin editarlos, desde el checkout principal en un commit aparte
(`ea60d81b`), para que el merge con `notifications/T1` sea idéntico. Nada de eso se tocó después.

Entregó: `ChatAccess` (una sola puerta para "quién puede qué en la sala", sobre `ChatAccessRules` y `courses.spi`),
`ChatPermissions` y `ChatPermissionGrants`, los errores `chat-read-only` (409, con `reason`) y `chat-rate-limited`
(429, con `Retry-After`), `GET /rooms` (solo salas de cohorte; crea las que faltan), `GET /cohorts/{id}/room`,
`GET /rooms/{id}`, `GET` y `POST /rooms/{id}/messages`, `POST /rooms/{id}/read` y `GET /unread`.

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 1: el alumno validado recibe la sala (se crea la primera vez) y escribe: 201; dos pedidos a la vez dejan una sola sala | `SalaCohorteIT.el_alumno_validado_recibe_la_sala_y_escribe`, `dos_pedidos_a_la_vez_dejan_una_sola_sala` | — (no se probó una rotura de este criterio; las tres de T3 están en las filas 2, 7 y 7 «lo que se pregunta a `courses`») |
| 2: pendiente o retirado, 403; el docente de solo lectura la lee y escribe | `SalaCohorteIT.el_pendiente_y_el_retirado_no_entran_y_el_docente_de_solo_lectura_si`, `quien_se_retira_deja_de_ver_la_sala_en_el_acto`, `el_gestor_sin_papel_no_entra_y_el_administrador_lee_y_modera_sin_escribir` | Dejar de preguntar a `courses` si el alumno está validado (`isValidatedStudent` → `true`): fallan 4 (3 de `SalaCohorteIT` y 1 de `CarreraChatIT`) |
| 3: borrador solo para su personal (y el administrador), archivada se lee y da 409 `chat-read-only`, dada de baja 404 | `SalaCohorteIT.en_borrador_la_ve_el_personal_y_el_administrador_y_nadie_mas`, `archivada_se_lee_y_no_se_escribe`, `dada_de_baja_no_existe` | — |
| 4: 2.000 pasan (letras, emojis, hangul) y 2.001, vacío o solo espacios dan 400 y no queda nada | `MensajesIT.mensajes_de_2000_caracteres_pasan_con_letras_emojis_y_hangul_y_vuelven_iguales`, `de_2001_caracteres_vacios_o_solo_espacios_es_400_y_no_queda_nada` | Contar unidades UTF-16 (rotura de T1) |
| 5: control, `U+202E`, `U+200B`, uso privado o sustituto suelto, 400; `<script>`, emoji con `U+200D`, tilde combinada y `data:` pasan y vuelven iguales | `MensajesIT.un_caracter_fuera_de_la_lista_es_400_y_no_queda_nada`, `el_texto_con_formas_de_marcado_pasa_y_vuelve_igual_como_texto`, `la_tilde_combinada_se_guarda_normalizada_y_los_saltos_de_linea_como_n` | Aceptar la categoría de formato entera (rotura de T1) |
| 6: el mismo id propio dos veces deja un mensaje y la segunda respuesta es 200 con el mismo; con otro texto, 409 (regla `idempotencia-con-huecos`) | `MensajesIT.el_mismo_id_propio_dos_veces_deja_un_mensaje_y_la_segunda_respuesta_es_200`, `el_mismo_id_propio_con_otro_texto_es_409_y_otro_autor_puede_usar_el_mismo_id`, `el_id_propio_tiene_tope_y_lista_de_caracteres` (tope en 80 y 81), `un_reintento_con_el_mismo_id_vuelve_aunque_la_sala_ya_sea_de_solo_lectura`, `CarreraChatIT.el_mismo_id_propio_a_la_vez_deja_un_mensaje` | — (no se probó una rotura de este criterio) |
| 7: números seguidos con veinte cuentas a la vez, y quien pide `after` recibe cada mensaje una vez y en orden | `CarreraChatIT.veinte_cuentas_escribiendo_a_la_vez_dejan_numeros_seguidos`, `dos_que_esperan_la_sala_salen_en_orden`, `la_hora_del_mensaje_es_la_de_despues_de_esperar_la_sala` | Tomar el número sin bloquear la sala (`lockRoom` → leer la sala sin `FOR UPDATE`): fallan 7 de `CarreraChatIT` (repite o saltea números) |
| 7 (lo que se pregunta a `courses`, después de esperar): archivo o retiro mientras se espera la sala; archivo sin confirmar mientras se espera la cohorte | `CarreraChatIT.una_cohorte_que_se_archiva_mientras_el_alumno_espera_la_sala_es_409_y_no_se_escribe`, `…_el_docente_espera_…`, `un_alumno_que_se_retira_mientras_espera_la_sala_es_403_y_no_se_escribe`, `una_cohorte_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_y_es_409` | No tomar la cohorte para compartir (`confirmed = true`, sin llamar a `confirmStudying`/`confirmOpen`): falla `una_cohorte_que_se_archiva_sin_confirmar…` ("el mensaje espera la cohorte"). Los otros tres no la atrapan —el archivo ya está confirmado cuando el mensaje lee la cohorte—; ese test se sumó para esto |
| 8: el mensaje 11 en 5 s da 429 con `Retry-After`, no se guarda ni consume número; los de hace más de 5 s no cuentan | `MensajesIT.el_mensaje_11_en_5_segundos_es_429_con_retry_after_y_no_se_guarda`, `los_mensajes_de_hace_mas_de_5_segundos_no_cuentan_y_los_de_hace_menos_si`, `un_mensaje_rechazado_por_el_tope_no_consume_un_numero` | Cambiar `<` por `<=` en `SendLimit` (rotura de T1) |
| 9: sin cursor los últimos 50; `before` los anteriores; `after` los siguientes; `limit=101`, 400 | `MensajesIT.sin_cursor_llegan_los_ultimos_50_con_before_los_anteriores_con_after_los_siguientes`, `un_limite_o_un_cursor_fuera_de_rango_es_400` | — |
| 10 (sala de cohorte): no leídos por sala y total, marcar leído baja y un número menor no sube; marcar más allá del último, 400; lo oculto y lo propio no cuentan | `NoLeidosIT` (5 tests), `CarreraChatIT.marcar_leido_a_la_vez_deja_una_fila_con_el_mayor` | Sacar `Persistable` de `ReadState` (rotura de T2) |
| 19 (salas): una cuenta ve solo las salas de sus cohortes | `SalaCohorteIT` (lista y sala de otra cohorte), el resto en T6 | — |

Fila que bloquea cada método de servicio que escribe (`carrera-sin-bloqueo`):

| Método (`@Transactional`) | Qué lee y escribe | Fila que bloquea | Cuándo toma la hora |
|---|---|---|---|
| `MessageService.send` (transacción de escritura) | número de la sala, el mensaje, la hora de la sala | `chat_room` `FOR UPDATE` (`RowLocks.lockRoom`, releída con `refresh`), y después `courses_cohort` `FOR SHARE` (`confirmOpen`, antes de leer nada de la cohorte; `confirmStudying` para el alumno) hasta el final de la transacción. *Desde la corrección de la revisión:* después, `chat_sender` de quien manda (`FOR UPDATE`, releída) | `clock.instant()` después de los bloqueos y de la idempotencia; el tope de envío se cuenta con esa hora |
| `ReadService.markRead` | `last_read_seq` de quien marca | `chat_read_state` `FOR UPDATE` (`RowLocks.lockReadState`); la primera fila se crea en otra transacción (`REQUIRES_NEW`) y el choque contra el único se captura | la hora de la marca, después del bloqueo |
| `RoomProvisioner.ensureCohortRoom` | crea la sala de la cohorte | ninguna: `REQUIRES_NEW` y el único `(organization_id, cohort_id)`; quien pierde la carrera relee la ganadora | — |
| `MessageService.list`, `RoomService.*`, `ReadService.unread` | solo leen | ninguna | — |

Orden de los bloqueos: sala, después cohorte (y, desde la corrección de la revisión, la fila de envíos de la cuenta).
Quien archiva una cohorte no toma la sala ni la fila de envíos, así que no hay ciclo.

Evidencia, contra la app en `local` (puerto 8082, organización `demo`; salida completa en
`D:\dev-cache	mp\chat\evidencia-T3.txt`): el alumno abre la sala de la cohorte nueva (`canWrite: true`, `unread: 0`);
manda `<b>hola</b>` y vuelve igual (201, `seq: 1`); el docente lo lee con `after=0` (200) y ve `unread: 1` en
`/unread`; lo marca leído con `{"seq":1}` y el contador pasa a 0 (`total: 0`); tras esperar 6 s, el alumno manda 10
mensajes seguidos (201) y el 11.º da 429 con `Retry-After: 5` y `retryAfterSeconds: 5`. (El primer intento de
mandar 11 seguidos con tilde en el cuerpo dio 400 por la codificación de la consola de Windows, no del chat: se
repitió con ASCII.)

Mediciones (tiempos de cliente `curl`, una instancia local, PostgreSQL en Docker; para `plan.md`, "Riesgos"):
20 cuentas a la vez en una sala, 440 ms en total, 22 ms por mensaje (`CarreraChatIT`); `after` con 500 mensajes en la
sala: mediana 17 a 19 ms; lista de salas con 20 cohortes: mediana 44 ms; `/unread` con 20 salas: 14 ms.

Gate: `git gate --agente=sonnet-5.5-alto --tarea=chat/T3` **verde en 199 s** (`D:\dev-cache\tmp\chat\gate-T3.log`);
el paso "backend" corrió los módulos `chat`, `courses` y `platform` (por el `ProblemType` y por haber tocado `courses` la
copia de `notifications/T1`) en 191 s: no salió como rojo, pero está por encima de los 120 s por módulo del `PLAN.md`
§6 porque son tres módulos juntos. Avisos: el cambio es de 3.191 líneas (la tarea incluye los controladores,
servicios, cinco suites de integración y la ayuda de tests) y se corrió antes de commitear.

### T4 — Directos y bloqueo (hecha)

Entregó: `POST /directs` (201 el nuevo, 200 el que ya estaba), los directos en `GET /rooms` y `GET /unread`,
`GET`, `PUT` y `DELETE /blocks`, `DirectService`, `BlockService`, la rama de directos de `ChatAccess` (lectura y
escritura), la migración `V202612192710__chat_directos.sql` (tabla `chat_block_owner` y un índice por bloqueado) y las
entities `BlockOwner`. No se tocó `ProblemType`: el tope de 500 bloqueos es `CONFLICT` (409) y abrir sin cohorte en
común o con un bloqueo es `FORBIDDEN` (403).

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 10 (directos): 3 de la sala y 2 de un directo suman 5; marcar la sala deja 2; un número menor no lo sube; marcar el directo deja 0 | `DirectosIT.los_no_leidos_suman_la_sala_y_los_directos` | — |
| 11: dos alumnos de la misma cohorte activa abren un directo (201), otra vez el mismo (200), también desde el otro; docente-alumno y personal entre sí | `DirectosIT.dos_alumnos_de_la_misma_cohorte_abren_un_directo_y_abrirlo_otra_vez_devuelve_el_mismo`, `el_docente_abre_un_directo_con_su_alumno_y_el_alumno_con_su_docente`, `CarreraChatIT.abrir_el_mismo_directo_a_la_vez_deja_una_sola_sala` | — |
| 11: con un alumno de otra cohorte, un pendiente o una cuenta suelta, 403; consigo mismo o sin cuenta, 400; cuenta inexistente, 404 | `DirectosIT.sin_cohorte_activa_en_comun_no_se_abre_y_los_pedidos_mal_formados_se_rechazan` | — |
| 12: retirado de la única cohorte en común, el directo se lee y escribir da 409 `NO_SHARED_ACTIVE_COHORT`; con dos en común sigue hasta dejar las dos | `DirectosIT.retirado_de_la_unica_cohorte_en_comun_el_directo_se_lee_y_no_se_escribe`, `con_dos_cohortes_en_comun_el_directo_sigue_hasta_que_deja_de_haber_una_activa` | — |
| 12: una cohorte archivada no cuenta como "en común" | `DirectosIT.una_cohorte_archivada_no_cuenta_como_en_comun` | Aceptar una cohorte no borrador como "en común" (`status != DRAFT` en `Sharing.isActive`): falla (`abrir` con el docente da 201 en vez de 403) |
| 13: un bloqueo en cualquier sentido corta el directo (409 `BLOCKED` para los dos), no abre uno nuevo (403), la sala de la cohorte sigue; desbloqueado, vuelven | `DirectosIT.un_bloqueo_en_cualquier_sentido_corta_el_directo_y_la_sala_de_la_cohorte_sigue`, `con_un_bloqueo_no_se_abre_un_directo_nuevo` | Mirar el bloqueo en un solo sentido (sacar `blocker = second AND blocked = first` de `existsBetween`): fallan 3 |
| Bloqueos: cada cuenta ve los suyos, bloquear o desbloquear dos veces es 204, consigo mismo 400, cuenta ajena 404 | `DirectosIT.cada_cuenta_lleva_sus_bloqueos_y_bloquear_o_desbloquear_dos_veces_no_falla` | — |
| Hasta 500 bloqueos por cuenta: el 500 entra, el 501 es 409 | `DirectosIT.hasta_500_bloqueos_por_cuenta`, `CarreraChatIT.dos_bloqueos_a_la_vez_con_un_solo_lugar_dejan_500_y_un_409` | No tomar la fila de quien bloquea (`lockBlockOwner`): falla la carrera ("los dos bloqueos esperan la fila de la cuenta") |
| 14: un tercero, también el administrador, el gestor y el docente de la cohorte, recibe 404 de la sala, los mensajes, el envío y la marca; no aparece en su lista ni en sus no leídos | `DirectosIT.un_tercero_incluido_el_administrador_recibe_404_del_directo_ajeno` | — |
| La lista de salas trae los directos con el otro, el estado de cada uno y el orden por último mensaje, paginados | `DirectosIT.la_lista_trae_los_directos_con_el_otro_y_lo_que_puedo_hacer` | — |
| 7, en directos: el bloqueo o el retiro que se confirma mientras el mensaje espera la sala decide con lo de después de esperar; una cohorte que se archiva sin confirmar hace esperar al mensaje | `CarreraChatIT.un_bloqueo_que_se_confirma_mientras_el_mensaje_espera_la_sala_es_409`, `un_retiro_que_se_confirma_mientras_el_mensaje_espera_la_sala_es_409`, `una_cohorte_en_comun_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_del_directo` | No tomar la cohorte en común (`stillOpenFor` → `true`): falla la última ("el mensaje espera la cohorte") |
| 19 (directos): una organización no ve ni toca los directos, los bloqueos ni las cuentas de otra | `DirectosIT.los_directos_y_los_bloqueos_no_cruzan_organizaciones` (*borrado en la corrección de la revisión, hallazgo 7*: repetía `AislamientoChatIT.un_directo_o_un_bloqueo_con_una_cuenta_de_otra_organizacion_es_404` y `las_listas_de_cada_organizacion_traen_solo_lo_suyo`, que lo cubren) | — (el resto del 19 es de T6) |

Fila que bloquea cada método de servicio que escribe (`carrera-sin-bloqueo`):

| Método | Qué lee y escribe | Fila que bloquea | Cuándo toma la hora |
|---|---|---|---|
| `MessageService.send` en un directo (el mismo método de T3) | número de la sala y el mensaje; lee bloqueos y quién cursa o enseña | `chat_room` `FOR UPDATE` y, después, `courses_cohort` `FOR SHARE` de la primera cohorte activa en común que las dos cuentas siguen compartiendo (*desde la corrección de la revisión:* cada cohorte en común, en orden por id, se toma con `confirmOpen` antes de leerla, y después se confirman las dos cuentas); el bloqueo entre las cuentas se lee con lo confirmado después de esperar la sala; al final, `chat_sender` de quien manda | `clock.instant()` después de todos los bloqueos |
| `BlockService.block` | cuenta los bloqueos de quien bloquea y guarda uno | `chat_block_owner` de quien bloquea (`FOR UPDATE`, releída); la fila se crea la primera vez en otra transacción (`REQUIRES_NEW`) y quien pierde contra la clave usa la del otro | después del bloqueo de la fila |
| `BlockService.unblock` | borra el bloqueo de quien lo hizo | la misma fila de quien bloquea | — |
| `DirectService.open` | crea la sala del par | ninguna: `REQUIRES_NEW` y el único `(organization_id, account_low, account_high)`; quien pierde relee y devuelve 200 | la hora de creación, tomada dentro de su transacción |
| `RoomService.list`, `ReadService.unread`, `BlockService.list` | solo leen | ninguna | — |

**Un bloqueo y un mensaje a la vez no se ordenan por la sala**: bloquear no toma la sala del directo (puede no existir
ni haber ninguno), así que son concurrentes y cualquiera de los dos órdenes es válido. Lo que se garantiza es que un
mensaje que ya esperaba la sala decide con el bloqueo que esté confirmado cuando le toca
(`CarreraChatIT.un_bloqueo_que_se_confirma_mientras_el_mensaje_espera_la_sala_es_409`).

Evidencia, contra la app en `local` (puerto 8082, organización `demo`; `D:\\dev-cache\\tmp\\chat\\evidencia-T4.txt`): la
demo tiene **un solo alumno**, así que el par de la prueba es alumno-docente (el par alumno-alumno lo cubren los
tests). El alumno abre el directo con el docente (201); el docente lo abre otra vez desde su lado (200, el mismo id);
se escriben y el contador del alumno es 1; el administrador pide la sala y los mensajes del directo y recibe 404; el
alumno bloquea al docente y el siguiente mensaje de cada uno da 409 con `reason: BLOCKED`, `GET /blocks` lo lista y al
desbloquear vuelven a escribirse; el docente retira al alumno de **todas** las cohortes que comparten (por una sola
seguía escribiendo, porque la demo ya tenía las de la tarea anterior en común: es el criterio 12) y entonces el
alumno y el docente reciben 409 `NO_SHARED_ACTIVE_COHORT`, el alumno sigue leyendo y la sala dice
`canWrite: false`.

Mediciones (una instancia local, PostgreSQL en Docker, `curl`, 15 pedidos; el docente de la demo con 22 cohortes y
200 directos, los 200 creados por SQL con cuentas que no comparten cohortes, así que cada una cuesta lo de las dos
consultas de sus cohortes pero sin filas): `GET /rooms?size=20` mediana 143 ms (máximo 166 ms); `size=100`, 301 ms;
`GET /unread`, 16 ms. Con la página de 20, solo las 20 salas devueltas calculan su acceso; el resto solo se ordena.

Gate: `git gate --agente=sonnet-5.5-alto --tarea=chat/T4` **verde en 228 s** (`D:\dev-cache\tmp\chat\gate-T4.log`); el
paso "backend" (`chat`, `courses` y `platform`) tardó 222 s, contra 191 s en T3: las suites de integración de `chat`
crecen con cada tarea (`DirectosIT` 14 tests, 34 s; `CarreraChatIT` 14 tests, 29 s). No salió como rojo, pero queda
muy por encima de los 120 s por módulo del `PLAN.md` §6: se vuelve a medir y se informa en T6. El aviso de tamaño
(5.840 líneas) cuenta lo acumulado de la rama contra `remaster`; esta tarea sola son 1.317 líneas agregadas.

### T5 — Moderación de la sala (hecha)

Entregó: `POST /messages/{id}/reports`, `GET /cohorts/{id}/reports`, `POST /reports/{id}/resolve`,
`POST /messages/{id}/hide` y `/restore`, `ChatModerationService` (con el prefijo `Chat` porque los nombres de bean son
globales: `community` ya tiene un `ModerationController` y el contexto no arrancó con el mismo nombre),
`MessageViews` (el único punto que decide si un mensaje oculto llega con texto: lo usan la lista, el envío y los
reportes), el puerto `Reports.findByCohortIdAndStatus`, `Messages.findByIdIn` y los bloqueos del mensaje y del reporte
(`RowLocks.lockMessage` y `lockReport`). Sin cambios de migración ni de `ProblemType`: el reporte repetido o propio y el
reporte ya cerrado son `CONFLICT` (409).

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 15: `OTHER` sin comentario o en blanco, 400; con comentario, 201; repetirlo pendiente, 409; uno propio, 409; otro miembro sí puede | `ModeracionChatIT.un_miembro_reporta_un_mensaje_ajeno_y_solo_una_vez_mientras_siga_pendiente` | — |
| 15: uno de un directo, 404 (también para sus dos cuentas); quien no es de la sala (otra cohorte, pendiente, administrador sin lugar), 403 | `ModeracionChatIT.un_mensaje_de_un_directo_no_se_reporta_y_quien_no_es_de_la_sala_tampoco` | — |
| Tope del comentario, del motivo de ocultar y de las notas: 500 pasan, 501 y los caracteres de control son 400 | `ModeracionChatIT.el_comentario_el_motivo_y_las_notas_tienen_tope_en_500` | — |
| 16: oculto, los alumnos lo ven sin texto, el autor y los moderadores entero, deja de contar como no leído; restaurarlo lo devuelve | `ModeracionChatIT.lo_oculto_se_ve_sin_texto_salvo_para_su_autor_y_los_moderadores_y_restaurarlo_lo_devuelve`, `el_moderador_ve_el_texto_de_un_mensaje_oculto_en_el_reporte_y_quien_reporto_no` | Devolver siempre el texto (`MessageViews`): fallan los dos (líneas 146 y 326) |
| 16: ocultar dos veces o restaurar uno visible no cambia nada ni registra dos veces; mensaje inexistente, 404; de un directo, 404 | `ModeracionChatIT.ocultar_o_restaurar_dos_veces_no_cambia_nada_ni_registra_dos_veces`, `un_mensaje_de_un_directo_no_se_oculta` | — |
| 17: el docente de solo lectura, el alumno, quien no tiene papel en la cohorte y el gestor sin papel reciben 403 al ocultar, restaurar, ver reportes y resolver; el administrador sin papel, el gestor y el docente con papel, 200; el de solo lectura sí lee, escribe y reporta | `ModeracionChatIT.solo_modera_el_personal_con_papel_de_gestor_o_docente_y_el_administrador` | Dejar moderar a todo el personal (`role != null` en `ChatAccessRules.cohortRoom`): falla este (línea 215: 200 en vez de 403) y fallan dos de `ChatAccessRulesTest` |
| 18: resolver con notas queda resuelto (quién y cuándo); sin notas o en blanco, 400; descartar; estado `PENDING` o ninguno, 400; ya cerrado, 409; el registro lleva mensaje, notas, actor y reporte | `ModeracionChatIT.un_moderador_resuelve_o_descarta_un_reporte_con_notas_y_queda_registrado` | — |
| Los reportes de la cohorte: pendientes por defecto, por estado, el más nuevo primero, paginados, solo de esa cohorte; `status` o `size` inválidos, 400; cohorte inexistente, 404 | `ModeracionChatIT.la_lista_de_reportes_es_de_la_cohorte_filtra_por_estado_y_se_pagina` | — |
| En una cohorte archivada se reporta, se oculta y se resuelve; escribir sigue siendo 409 | `ModeracionChatIT.en_una_cohorte_archivada_se_reporta_se_oculta_y_se_resuelve` | — |
| Reportar a la vez deja un solo pendiente | `ModeracionChatIT.reportar_el_mismo_mensaje_a_la_vez_deja_un_solo_reporte_pendiente` | Sacar el único parcial de `chat_report`: dos reportes (no se probó) |
| Ocultar a la vez deja un solo cambio y un solo registro | `ModeracionChatIT.ocultar_a_la_vez_deja_un_solo_registro` | No bloquear el mensaje (`findById` en vez de `lockMessage`): falla ("todos los pedidos esperan la fila") |
| Resolver a la vez cierra una vez (uno 200, los demás 409) y deja un solo registro | `ModeracionChatIT.resolver_a_la_vez_cierra_el_reporte_una_sola_vez` | No bloquear el reporte (`findById` en vez de `lockReport`): falla ("todos los pedidos esperan la fila") |

Fila que bloquea cada método de servicio que escribe (`carrera-sin-bloqueo`):

| Método | Qué lee y escribe | Fila que bloquea | Cuándo toma la hora |
|---|---|---|---|
| `ChatModerationService.hide` y `restore` | la marca de oculto del mensaje y el registro | `chat_message` del mensaje (`FOR UPDATE`, releída con `refresh`); solo registra si cambió | `clock.instant()` después del bloqueo |
| `ChatModerationService.resolve` | el estado del reporte y el registro | `chat_report` del reporte (`FOR UPDATE`, releída); `Report.close` lanza 409 si ya no está pendiente | después del bloqueo |
| `ChatModerationService.report` | un reporte nuevo | ninguna: lee el mensaje, que no cambia lo que se escribe, y el único parcial `(organization_id, reporter_id, message_id) WHERE status = 'PENDING'` decide entre dos a la vez (el segundo es 409) | la hora de creación, dentro de su transacción |
| `ChatModerationService.reports` | solo lee | ninguna | — |

Quién modera no se vuelve a confirmar después de bloquear: lo que se escribe (el oculto, el cierre) no depende de ello,
y una cohorte archivada o un papel que cambia en el medio no cambian el resultado.

Evidencia, contra la app en `local` (puerto 8082, organización `demo`; `D:\\dev-cache\\tmp\\chat\\evidencia-T5.txt`). La demo
tiene un solo alumno, así que el autor del mensaje es el gestor de la demo, que se asignó a la cohorte como docente de
solo lectura (sirve a la vez para la prueba del 403). El alumno reporta ese mensaje: `OTHER` sin comentario da 400, con
comentario 201 y repetirlo 409; el docente ve el reporte en `GET /cohorts/{id}/reports`, oculta el mensaje con motivo
(200) y el alumno lo recibe con `hidden: true` y `body: null`, mientras el autor lo ve entero; resolver sin notas da
400 y con notas 200 (`RESOLVED`); el docente de solo lectura recibe 403 al ocultar, al ver los reportes y al resolver,
y el alumno 403 al ver los reportes (sin el permiso); la tabla `chat_moderation_action` tiene `HIDE` ("fuera de
tema") y `RESOLVE_REPORT` (con el reporte y las notas); restaurado, el alumno vuelve a ver el texto. Un primer intento
con tilde en el cuerpo de `curl` (Windows) dio 400 ("no se puede interpretar") y se repitió con ASCII.

Gate: `git gate --agente=sonnet-5.5-alto --tarea=chat/T5` **verde en 226 s** (`D:\dev-cache\tmp\chat\gate-T5.log`); el paso
"backend" (`chat`, `courses` y `platform`) tardó 219 s. Mismo aviso de tamaño y de "sin commitear" que en T3 y T4.

### T6 — Aislamiento, mapa y cierre (hecha)

Entregó `AislamientoChatIT` (4 tests, sin tocar código de producción) y la entrada del mapa de funcionalidades
(`docs/mapa-funcionalidades/chat.md` y su fila en el `README`).

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 19: pedir la sala de una cohorte ajena (por la cohorte o por su id), sus mensajes, escribir o marcar leído, es 404 para el alumno, el docente, el gestor y el administrador de la otra organización; pedir desde afuera no crea la sala | `AislamientoChatIT.la_sala_los_mensajes_y_las_marcas_de_otra_organizacion_son_404` | Sacar `@TenantId` de `Message`: falla `DataOwnershipTest.toda_entity_es_de_una_organizacion_o_se_declara_global`, y los 4 tests de `AislamientoChatIT` (corridos sin los tests unitarios) también, pero porque la base rechaza el mensaje sin organización (409 al mandar el primero), no por un 404 que se vuelva 200: **la barrera de aislamiento la comprueba `DataOwnershipTest`, y estos tests comprueban de punta a punta que ningún endpoint la saltea** |
| 19: reportar, ver los reportes, resolver, ocultar o restaurar lo de la otra organización es 404 y el dato queda como estaba | `AislamientoChatIT.los_mensajes_y_los_reportes_de_otra_organizacion_no_se_reportan_ni_se_moderan` | ídem |
| 19: abrir un directo con una cuenta de la otra, o bloquearla, es 404 (en los dos sentidos); el directo ajeno es 404 para todos (sala, mensajes, escribir, leído); no queda ni un directo ni un bloqueo | `AislamientoChatIT.un_directo_o_un_bloqueo_con_una_cuenta_de_otra_organizacion_es_404` (`DirectosIT.los_directos_y_los_bloqueos_no_cruzan_organizaciones` lo repetía; se borró en la corrección de la revisión, hallazgo 7) | ídem |
| 19: las listas, los no leídos, los bloqueos y los reportes de cada organización traen solo lo suyo | `AislamientoChatIT.las_listas_de_cada_organizacion_traen_solo_lo_suyo` | ídem |

Cierre de la spec, criterio por criterio (cada uno tiene su test arriba): 1 a 3 `SalaCohorteIT`; 4 y 5 `MensajesIT`
(y `MessageTextTest`); 6 `MensajesIT` y `CarreraChatIT`; 7 `CarreraChatIT`; 8 `MensajesIT`; 9 `MensajesIT`; 10
`NoLeidosIT` y `DirectosIT`; 11 a 14 `DirectosIT` y `CarreraChatIT`; 15 a 18 `ModeracionChatIT`; 19
`AislamientoChatIT`. Las filas de las tareas anteriores tienen su rotura a propósito.

Tiempos (esta máquina, Docker local; sin otros procesos pesados al medir):

| Qué | Tiempo |
|---|---|
| `./mvnw -B clean verify -Dmodulo=chat` (196 tests unitarios y de arquitectura; 97 de integración: 94 de `chat` y 3 del presupuesto de contextos) | **1 min 32 s** en total (`BUILD SUCCESS`); las ocho suites de integración de `chat`, 37 s entre todas (`CarreraChatIT` 9 s, `DirectosIT` 7 s, `ModeracionChatIT` 5 s, `AislamientoChatIT` 5 s, `MensajesIT` 5 s, `SalaCohorteIT` 4 s, `NoLeidosIT` 1 s, `DatosChatIT` 1 s). ~~Cumple "los tests de chat solos, menos de 60 s"~~ *Corregido en la revisión (hallazgo 5):* no cumple; esa cuenta dejaba afuera el arranque del contexto (21 s) y la compilación. Medido de nuevo en "Corrección de la revisión" |
| `./mvnw -B clean verify` del backend completo (918 tests unitarios y de arquitectura, 521 de integración, todos los módulos) | **3 min 38 s**, verde. Cumple los 15 minutos del gate completo |
| `git gate` con el cambio de la rama (módulos `chat`, `courses` y `platform`) | 226 s en T5, 228 s en T4 y 199 s en T3, con otros trabajos corriendo en la máquina; **no cumple los 120 s por módulo** del `PLAN.md` §6, pero tampoco salió como rojo: el gate corre los tres módulos juntos porque la rama toca `courses` (la copia de `notifications/T1`) y `platform` (`ProblemType`), y `platform` sube el límite a 900 s. Corrido a solas, `chat` tarda 92 s |

Los tiempos de `DirectosIT` (34 s) y `CarreraChatIT` (29 s) que figuran en T4 se midieron con la máquina cargada por
otros workers; a solas son 7 s y 9 s.

Fila que bloquea, resumen de las seis tareas (`carrera-sin-bloqueo`): `chat_room` (`FOR UPDATE`) y después la cohorte
(`FOR SHARE`) al mandar un mensaje; `chat_read_state` al marcar leído; `chat_block_owner` al bloquear o desbloquear;
`chat_message` al ocultar o restaurar; `chat_report` al resolver o descartar; ninguna (único en la base) al crear una
sala de cohorte, un directo o un reporte. Detalle por método en T3, T4 y T5.

Gate: `git gate --agente=sonnet-5.5-alto --tarea=chat/T6` **verde en 209 s** (`D:\dev-cache\tmp\chat\gate-T6.log`); el paso
"backend" (`chat`, `courses` y `platform`) tardó 204 s. Como el gate solo corre los módulos que toca la rama, el
backend completo se corrió aparte con `./mvnw -B clean verify` (arriba): verde, 3 min 38 s.

**Las tareas que quedan siguen valiendo**: no quedan tareas de esta spec. Las specs siguientes (`chat-cifrado` antes de
producción, `chat-tiempo-real`, `chat-grupos`, `chat-sala-extras`, `chat-moderacion-automatica`, `chat-retencion`) siguen
como las describe la spec. Para el `PLAN.md` §11, las decisiones están en `plan.md` ("Decisiones para `PLAN.md` §11" y
"Decisiones al implementar"): esta rama no tocó `PLAN.md`.

### Corrección de la revisión (hecha)

La revisión independiente de T1 a T6 (`D:\dev-cache\tmp\rev-chat\informe.md`) dejó nueve hallazgos. Para cada uno de
código, primero un test que lo reproduce y falla con el código de `4a653a82`, después el arreglo y el test en verde.
`courses` no se tocó. Las filas están en `docs/fallos.md`.

| Hallazgo | Estado | Test | ¿Fallaba antes? |
|---|---|---|---|
| 1 (bloqueante): con la cohorte cambiando en el medio, el mensaje daba 409 `concurrent-modification` | corregido: `resolveForWrite` llama primero a `confirmOpen` y después lee estado, papel e inscripción; en un directo, cada cohorte en común se toma antes de leerla | `CarreraChatIT.un_cambio_de_la_cohorte_sin_confirmar_no_rechaza_el_mensaje_que_la_espera` (alumno y docente), `un_cambio_de_la_cohorte_en_comun_sin_confirmar_no_rechaza_el_mensaje_del_directo`, y `una_cohorte_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_y_es_409` y `una_cohorte_en_comun_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_del_directo`, que ahora archivan subiendo `version` como lo hace `courses` al guardar | sí, los cuatro: `concurrent-modification` en vez de 201 o `chat-read-only` |
| 2: ningún test atrapaba contar el tope antes de bloquear la sala | test nuevo | `CarreraChatIT.dos_envios_de_la_misma_cuenta_que_esperan_la_sala_cuentan_despues_de_esperar` (9 mensajes en la ventana, dos envíos de la misma cuenta esperan la sala: un 201 y un 429) | con el código de antes pasaba (era correcto); con la rotura del revisor (`checkRate` antes de `lockRoom`), falla: `[201, 201]`. También con la rotura sobre el código nuevo |
| 3: el tope se pasaba con envíos a la vez en salas distintas | corregido: fila por cuenta `chat_sender` (`V202612192720__chat_envio.sql`), creada la primera vez en su transacción y tomada `FOR UPDATE` después de la sala y la cohorte; la hora, después | `CarreraChatIT.la_misma_cuenta_en_seis_salas_a_la_vez_no_pasa_el_tope` (9 en la ventana, seis salas soltadas juntas: un 201 y cinco 429) | sí: `[201, 201, 201, 201, 201, 201]`. Sin `lockSender` sobre el código nuevo, falla igual |
| 4: comentarios que mentían | corregido: `SendLimit`, `ChatAccess`, `MessageService`, `plan.md` ("Riesgos" y T3), y `CarreraChatIT.trabar` ya no duerme 300 ms: espera que el reloj avance; los sondeos de `pg_stat_activity` esperan una condición con tope de 5 s | — (texto) | — |
| 5: los 60 s | medido de nuevo (abajo); no se cumple | — | — |
| 6: comentario, motivo y notas por un filtro de lo prohibido | corregido: `ChatLimits` usa `MessageText.otherText`, la misma lista y la misma normalización que el mensaje, más el recorte de las puntas | `ChatLimitsTest.lo_que_no_esta_en_la_lista_no_entra_en_el_motivo_el_comentario_ni_las_notas` (`U+202E`, `U+200B`, `U+2066`, `U+E000`, sustitutos sueltos alto y bajo, `U+00A0`, `U+2028`, `U+200D` suelto o al final, tabulador) y `el_motivo_el_comentario_y_las_notas_aceptan_lo_mismo_que_el_mensaje_y_se_normalizan` | sí: 10 de los 11 casos (el tabulador ya era 400) y el de normalizar |
| 7: tests repetidos | corregido: se borraron `SalaCohorteIT.una_sala_de_otra_organizacion_es_404` y `DirectosIT.los_directos_y_los_bloqueos_no_cruzan_organizaciones`; el total de no leídos de la otra organización, que solo comprobaba el segundo, pasó a `AislamientoChatIT.las_listas_de_cada_organizacion_traen_solo_lo_suyo` | — | — |
| 8: el aviso por un reporte nuevo | no se implementa: declarado en `spec.md` ("Fuera de alcance") y en `plan.md` como decisión del dueño, con la cita | — | — |
| 9: el tope de 500 bloqueos sin cita | corregido en `spec.md`: *Cambia*, con la cita del viejo y el motivo | — | — |

Contra la app en `local` (PostgreSQL propio en el puerto 5446 y la app en el 8086, con los datos y los scripts del
revisor; salidas en `D:\dev-cache\tmp\corr-chat\`):

- `version.out` (hallazgo 1, el script del revisor): con una transacción que sube la versión de la cohorte abierta 2 s,
  el alumno y el docente escriben (201, antes 409 `concurrent-modification`); con un archivo que sube la versión, 409
  `chat-read-only` / `COHORT_ARCHIVED` (antes `concurrent-modification`). `tope.out`: lo mismo en un directo (201, y
  409 `NO_SHARED_ACTIVE_COHORT` con el archivo).
- `race3.out`: tres cuentas escribiendo mientras se archiva por la API, cinco corridas: solo 201, 429 y 409
  `chat-read-only`; ningún 201 después del archivo, y `app.log` sin ningún "conflicting version" (el revisor lo vio 2
  veces en 5).
- `tope.out` (hallazgo 3): 12 envíos a la vez de la misma cuenta en 12 salas, cinco tandas: pasan 10 y dos son 429 en
  las cinco (el revisor vio 10, **12** y 10). 14 a la vez en la misma sala: 10 y cuatro 429.
- `textos.out` (hallazgo 6): reportar con `{"comment":"a\ud800b"}` (JSON crudo), con un sustituto bajo, `U+202E`,
  `U+200B` y `U+E000`, y ocultar con esos motivos: 400 en todos; resolver con notas con `U+202E`, 400; un comentario
  normal con espacios en las puntas, 201 y guardado recortado.
- `grande.out` (hallazgo 4): un cuerpo de 25 MB llega a `MessageText` y responde 400 en 0,24 s.

Tiempos, medidos de nuevo (esta máquina, compartida con otros agentes):

| Qué | Tiempo |
|---|---|
| `./mvnw -B verify -Dmodulo=chat` (208 tests unitarios y de arquitectura; 99 de integración: 96 de `chat` y 3 del presupuesto de contextos) | **1 min 18 s** (81,7 s de reloj), `BUILD SUCCESS`. **No cumple los 60 s.** Las ocho suites de `chat` suman 38,4 s (`CarreraChatIT` 8,3 s con 18 tests, `DirectosIT` 7,2 s, `ModeracionChatIT` 6,4 s, `MensajesIT` 5,8 s, `AislamientoChatIT` 4,7 s, `SalaCohorteIT` 3,3 s, `NoLeidosIT` 1,6 s, `DatosChatIT` 1,0 s); el arranque del contexto (`AulaQuestApplicationIT`), 20 s; el resto, compilación y unitarios. Se sacaron 2,1 s de esperas fijas y dos tests repetidos, y se sumaron cuatro tests de carrera (hallazgos 1 a 3). Bajar de 60 s pide compartir el armado de las organizaciones entre tests o achicar el arranque del contexto, fuera del alcance de esta corrección |
| `git gate --agente=opus-5.5-alto --tarea=chat/T6` | **verde en 206 s** (`D:\dev-cache\tmp\corr-chat\gate.log`); el paso "backend" (`chat`, `courses` y `platform`, porque la rama toca los tres) tardó 199 s. Mismo aviso de tamaño y de "sin commitear" que en T3 a T6 |
