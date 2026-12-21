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
| `MessageService.send` (transacción de escritura) | número de la sala, el mensaje, la hora de la sala | `chat_room` `FOR UPDATE` (`RowLocks.lockRoom`, releída con `refresh`), y después `courses_cohort` `FOR SHARE` (`confirmStudying` o `confirmOpen`) hasta el final de la transacción | `clock.instant()` después de los dos bloqueos y de la idempotencia; el tope de envío se cuenta con esa hora |
| `ReadService.markRead` | `last_read_seq` de quien marca | `chat_read_state` `FOR UPDATE` (`RowLocks.lockReadState`); la primera fila se crea en otra transacción (`REQUIRES_NEW`) y el choque contra el único se captura | la hora de la marca, después del bloqueo |
| `RoomProvisioner.ensureCohortRoom` | crea la sala de la cohorte | ninguna: `REQUIRES_NEW` y el único `(organization_id, cohort_id)`; quien pierde la carrera relee la ganadora | — |
| `MessageService.list`, `RoomService.*`, `ReadService.unread` | solo leen | ninguna | — |

Orden de los bloqueos: sala, después cohorte. Quien archiva una cohorte no toma la sala, así que no hay ciclo.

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
