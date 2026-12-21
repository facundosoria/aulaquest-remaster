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
