# Plan: la sala de la cohorte y los mensajes directos

Tamaño de partida (`services/notifications/notificaciones`, contado el 2026-12-19): el chat
(`cht/`) son 566 archivos y 50.100 líneas de producción y 302 archivos y 47.661 líneas de test, con
41 de las 87 tablas del proceso. De todo eso, esta spec toma la sala de la cohorte, los directos, el
bloqueo, los no leídos y la moderación de la sala por personas. Rutas abreviadas como en `spec.md`
(`cht/`, `ntf-mig/`, `ntf-res/`, `fe/`, `reg`).

## Enfoque

- **Sin copia de las cohortes y sin oyentes.** Quién es miembro de una sala se pregunta a
  `courses.spi` en cada pedido (`CohortDirectory`, `CohortMemberships`, `CohortRoster`). El viejo
  mantenía una copia por Kafka que no conocía la baja de la cohorte
  (`cht/roster/CourseRosterProjector.java:112-121`); preguntando, no hay nada que se desincronice ni
  un evento que se pueda perder.
- **Un solo punto que decide el acceso**, `application/ChatAccess`: para una sala y la cuenta del
  pedido, devuelve si lee, si escribe (con el motivo si no) y si modera, o lanza 404 o 403. Lo usan
  todos los servicios.
- **Un solo punto que revisa el texto**, `domain/rules/MessageText` (`AGENTS.md`, "Cómo se trabaja"
  n.º 7): normaliza y acepta por la lista de categorías Unicode de `spec.md`. No busca lo prohibido.
- **Numeración sin saltos bajo bloqueo de fila** (`AGENTS.md` n.º 10). Mandar un mensaje bloquea la
  sala (`@Lock(PESSIMISTIC_WRITE)` sobre `chat_room`), toma la hora y el número después del bloqueo
  (`seq = last_seq + 1`), guarda el mensaje y sube `last_seq`. El bloqueo dura hasta el commit, así
  que el número sigue el orden en que se confirman los mensajes, y "después del 41" nunca se saltea
  uno que se confirmó tarde. Las salas son de una clase: dos mensajes a la vez en la misma sala
  esperan milisegundos.
- **Sin tiempo real.** El cliente pregunta: la sala abierta pide `after=<último>` cada pocos
  segundos y la lista de salas pide `/unread` cada tanto (lo fija la etapa 6). Es lo que ya hacía el
  front viejo sin conexión en vivo (`fe/features/chat/data-access/chat-unread-polling.service.ts:8-11`).
- **Reglas puras en `domain/rules`**: texto, clave del par, límite de envío, acceso según el estado de
  la cohorte.
- Aislamiento por `@TenantId` en todas las tablas. `chat` no publica eventos.

## Contratos

### API (`/api/v1/chat`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /rooms?page=&size=` | `chat.rooms.use` | — | 200 `PageResponse<RoomResponse>`: las salas de mis cohortes y mis directos, por último mensaje |
| `GET /cohorts/{cohortId}/room` | `chat.rooms.use` + miembro, o `chat.moderation.all` | — | 200 `RoomResponse` (la crea la primera vez) |
| `POST /directs` | `chat.rooms.use` | `{peerId}` | 201 `RoomResponse`; 200 si ya existía |
| `GET /rooms/{roomId}` | `chat.rooms.use` + miembro, o `chat.moderation.all` en una sala de cohorte | — | 200 `RoomResponse` |
| `GET /rooms/{roomId}/messages?after=&before=&limit=` | ídem | — | 200 `[MessageResponse]`; sin cursor, los últimos `limit`; `limit` de 1 a 100, 50 por defecto |
| `POST /rooms/{roomId}/messages` | `chat.rooms.use` + miembro que escribe | `{clientMessageId?, body}` | 201 `MessageResponse`; 200 si el `clientMessageId` se repite |
| `POST /rooms/{roomId}/read` | `chat.rooms.use` + miembro | `{seq}` | 200 `{unread}` |
| `GET /unread` | `chat.rooms.use` | — | 200 `{total, rooms: [{roomId, unread}]}` (solo las que tienen) |
| `GET /blocks` | `chat.rooms.use` | — | 200 `[{accountId, firstNames, lastNames, since}]` |
| `PUT /blocks/{accountId}` · `DELETE` | `chat.rooms.use` | — | 204 |
| `POST /messages/{messageId}/reports` | `chat.rooms.use` + miembro de la sala de cohorte | `{reason, comment?}` | 201 `ReportResponse` |
| `GET /cohorts/{cohortId}/reports?status=&page=&size=` | `chat.moderation.write` + papel, o `chat.moderation.all` | — | 200 `PageResponse<ReportResponse>` con el mensaje |
| `POST /reports/{reportId}/resolve` | ídem | `{status: RESOLVED \| DISMISSED, notes}` | 200 |
| `POST /messages/{messageId}/hide` · `/restore` | ídem | `{reason}` (solo en `hide`) | 200 `MessageResponse` |

- `RoomResponse`: `{id, kind: COHORT \| DIRECT, cohortId?, title, peer?: {id, firstNames,
  lastNames}, canWrite, readOnlyReason?, canModerate, lastSeq, lastReadSeq, unread, lastMessageAt}`.
  `title`: el nombre de la cohorte o el del otro. `readOnlyReason`: `COHORT_ARCHIVED`,
  `NO_SHARED_ACTIVE_COHORT`, `BLOCKED`.
- `MessageResponse`: `{id, seq, author: {id, firstNames, lastNames}, body, hidden, sentAt}`. Con
  `hidden` y quien pide no modera ni es el autor, `body` es `null`.
- `body` es texto plano: el cliente lo muestra como texto, no como HTML ni Markdown.
- Nombres de `identity.spi.AccountDirectory.findAll`, una consulta por página.
- *Cambia:* rutas sin el prefijo del gateway (`/api/notifications/chat/...`); un solo `POST` para
  mandar, sin el envío por STOMP.

### Errores (`ProblemType`, sección chat)

| Tipo | Status | Cuándo |
|---|---|---|
| `chat-read-only` | 409 | Escribir donde solo se lee. Lleva `reason` (los de `readOnlyReason`) |
| `chat-rate-limited` | 429 | Más de 10 mensajes en 5 s. Con `Retry-After` |

Lo demás usa los transversales: `VALIDATION_ERROR` (texto fuera de la lista, largo, cursor), 
`FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (reporte repetido o de un mensaje propio).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `chat.rooms.use` | los cuatro (filtrado por miembro) | `notifications.chat.use`, `chat-history.read`, `participant-directory.read` (`reg:358-365` y siguientes) |
| `chat.moderation.write` | administrador, gestor, docente (filtrado por papel de gestor o docente) | `notifications.moderation.read` |
| `chat.moderation.all` | administrador | el `admin` de `ChatModerationIncidentService.java:160` y `notifications.moderation-history.read` |

Se declaran con `PermissionGrants`. *Cambia:* el viejo no dejaba usar el chat al administrador ni
al gestor; acá usa el chat quien es miembro de la sala por su papel, tenga el rol que tenga.

### Entre módulos

`chat.spi` no expone nada y `chat` no publica eventos: nadie los escucharía (como la n.º 31). El
contador de no leídos es del chat; la campana no cuenta mensajes (`docs/specs/notifications/plan.md`).

Usa:

- `courses.spi.CohortDirectory.find` (existe y estado), `CohortMemberships.staffRole`,
  `isValidatedStudent` y, nuevos en `notifications/T1`, `cohortsWhereStudent` (mis salas) y `staff`
  (con `cohortsWhereStaff`, para saber con quién comparto una cohorte).
- `identity.spi.AccountDirectory` (nombres; que el otro del directo y el bloqueado sean de la
  organización).

**Dar de baja una cohorte** (`PLAN.md` §11 n.º 65): `chat` no necesita evento. La sala responde 404
porque `CohortDirectory.find` ya no la encuentra (n.º 60), y un directo que dependía de esa cohorte
queda de solo lectura porque deja de haber una cohorte activa en común. El viejo pasaba la sala a
solo lectura al recibir `COURSE_COHORT_DEACTIVATED` (`cht/course/listener/CourseLifecycleEventListener.java:229`).

### Datos (prefijo `chat_`, todas por organización)

- `chat_room`: id, organization_id, kind (`COHORT`, `DIRECT`), cohort_id (nulo en `DIRECT`),
  account_low, account_high (nulos en `COHORT`; el menor y el mayor id del par), last_seq `bigint`,
  last_message_at, created_at. Único parcial `(cohort_id) WHERE kind = 'COHORT'`; único parcial
  `(account_low, account_high) WHERE kind = 'DIRECT'`; `CHECK` de que cada tipo tenga sus columnas y
  `account_low < account_high`.
- `chat_message`: id, organization_id, room_id, seq `bigint`, author_id, body `varchar(2000)`
  `CHECK (char_length(body) BETWEEN 1 AND 2000)`, client_message_id `varchar(80)` (nulo), hidden,
  sent_at. Único `(room_id, seq)`; único parcial `(room_id, author_id, client_message_id) WHERE
  client_message_id IS NOT NULL`; índice `(author_id, sent_at)` para el límite de envío.
- `chat_read_state`: organization_id, room_id, account_id, last_read_seq `bigint`, updated_at. PK
  `(room_id, account_id)`.
- `chat_block`: id, organization_id, blocker_id, blocked_id, created_at. Único `(blocker_id,
  blocked_id)`.
- `chat_report`: id, organization_id, room_id, cohort_id, message_id, reporter_id, reason, comment
  `varchar(500)`, status (`PENDING`, `RESOLVED`, `DISMISSED`), resolution_notes `varchar(500)`,
  resolved_by, resolved_at, created_at. Único parcial `(reporter_id, message_id) WHERE status =
  'PENDING'`.
- `chat_moderation_action`: id, organization_id, room_id, message_id, action (`HIDE`, `RESTORE`,
  `RESOLVE_REPORT`, `DISMISS_REPORT`), reason `varchar(500)`, actor_id, created_at.
- *Sumada en T4:* `chat_block_owner` (account_id, organization_id, created_at), la fila de quien bloquea.
  *Sumada en la corrección de la revisión:* `chat_sender` (account_id, organization_id, created_at), la fila de
  quien manda, para el tope de envío exacto (`V202612212220__chat_envio.sql`; ver "Corrección de la revisión").

Topes contra lo que entra (`AGENTS.md` n.º 8): el texto se cuenta en caracteres (`codePointCount`)
después de NFC, igual que `char_length` de PostgreSQL, y es lo que se guarda. *Corregido en T1:* este
párrafo decía que NFC nunca alarga un texto; sí lo alarga (`U+0958`, devanagari QA, pasa a dos caracteres),
así que el largo se mide **después** de normalizar y 1.001 de ellos son 400, no un error de la base
(`MessageTextTest.un_caracter_que_nfc_alarga_cuenta_por_lo_que_se_guarda`). `clientMessageId` hasta 80, motivo,
comentario y notas hasta 500. Test en el largo máximo con letras de un byte, emojis y hangul.

## Qué se toca

| Parte | Cambio |
|---|---|
| `chat` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Dos tipos en la sección chat (T3) |
| `db/migration/chat` | Una migración con las seis tablas (T2) |
| `docs/mapa-funcionalidades` | Chat (T6) |

`courses.spi` lo amplía `notifications/T1`; esta spec no lo toca.

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 3 | `SalaCohorteIT`; `ChatAccessRulesTest` (estado de la cohorte × papel); la carrera de crear la sala con dos hilos |
| 4, 5 | `MessageTextTest` (cada carácter de la lista y de fuera, en el borde) y una vuelta en `MensajesIT` |
| 6 a 9 | `MensajesIT`; la carrera del 7 con dos hilos y un `CountDownLatch`; el 8 con un `Clock` del test |
| 10 | `NoLeidosIT` |
| 11 a 14 | `DirectosIT`; `PairKeyTest` |
| 15 a 18 | `ModeracionChatIT` |
| 19 | `AislamientoChatIT` con dos organizaciones |

## Riesgos

- **Preguntar cada pocos segundos.** Con 500 personas con la sala abierta y un pedido cada 5 s son
  100 pedidos por segundo, cada uno con tres preguntas a `courses` (por clave) y una consulta por
  índice `(room_id, seq)`. Se mide en T3 contra `local` y se anota; si no alcanza, `chat-tiempo-real`
  sube de lugar en la lista. **Medido en T3** (una instancia local, PostgreSQL en Docker, cliente `curl`
  en la misma máquina, 20 pedidos): `after` con 500 mensajes en la sala, mediana 17 ms con nada nuevo y 19 ms con
  uno nuevo (máximo 45 ms); los 50 más viejos, 18 ms; `GET /unread` 14 ms con 20 salas. A 100 pedidos por segundo
  son unos 2 s de trabajo por segundo en un solo hilo de servidor: alcanza para la clase, no para 500 personas con
  un solo núcleo; no se probó con carga concurrente de pedidos, así que no se afirma más que lo medido.
- **El bloqueo de la sala serializa los envíos** en una sala. Con una clase escribiendo a la vez son
  milisegundos; se mide en T3 con 20 hilos sobre la misma sala. **Medido en T3**: 20 cuentas a la vez en una
  sala, 440 ms en total, 22 ms por mensaje (`CarreraChatIT.veinte_cuentas_escribiendo_a_la_vez_dejan_numeros_seguidos`;
  entre 297 y 734 ms en las corridas de esta tarea).
- **El límite de envío es exacto y cuesta un bloqueo por cuenta.** *Corregido en la revisión:* este riesgo decía que
  se contaba antes de bloquear la sala y que dos envíos a la vez en dos salas podían pasar los dos el número 10 (y
  se pasaba: 12 de 12, hallazgo 3). Ahora cuenta los mensajes de la cuenta en los últimos 5 s después de bloquear
  la sala, la cohorte y la fila de envíos de la cuenta (`chat_sender`), con la hora tomada después de ese último
  bloqueo; dos envíos a la vez de la misma cuenta se esperan aunque sean en salas distintas. Es lo que pide el
  criterio 8 ("el que se pasa recibe 429") y lo que hacía el viejo con un contador atómico
  (`cht/message/ratelimit/RedisSendRateLimiter.java:18`, `:118-119`). El costo: un bloqueo de fila más por envío,
  que solo hace esperar a la misma cuenta. Si el dueño prefiere un freno aproximado, se vuelve a contar sin esa
  fila y se cambia el criterio 8.
- **Mis salas cruza dos módulos.** `GET /rooms` arma la lista con `cohortsWhereStudent`,
  `cohortsWhereStaff` y los directos propios. Se mide con una cuenta en 20 cohortes y 200 directos.
  **Medido en T3, sin directos** (aún no existen): una cuenta en 20 cohortes, `GET /rooms` mediana 44 ms (la
  primera vez, que crea las 19 salas que faltan, 140 ms). **Medido en T4, con 200 directos más** (cuenta con 22
  cohortes; los directos con cuentas sintéticas que no comparten cohortes): página de 20, 143 ms; página de 100,
  301 ms. Subió de 44 a 143 ms porque cada directo de la página pregunta dos veces a `courses` con quién comparte;
  por eso solo se calcula para las salas de la página. Es lo que hay que mirar si el front pide la lista seguido:
  el contador de no leídos (`/unread`, 16 ms) es lo que se pregunta cada pocos segundos, no la lista.
- **El texto queda en claro en la base hasta `chat-cifrado`.** El viejo lo cifraba
  (`cht/message/crypto/MessageCipher.java:38-112`). Un volcado de la base expone las conversaciones
  privadas: no se sale a producción sin esa spec.
- **El front de la etapa 6 tiene que tratar `body` como texto.** Si lo pinta con `[innerHTML]`, la
  lista de caracteres no alcanza (acepta `<`).

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El núcleo es la sala de la cohorte, los directos entre quienes comparten una cohorte activa, el bloqueo, los no leídos y la moderación de la sala por personas | Es lo que usa una clase; el resto se suma sin cambiar el núcleo (ver "Fuera de alcance") | Migrar los siete tipos de sala, grupos, difusiones, encuestas, fijados, audio y retención |
| **Sin tiempo real en el núcleo**: el cliente pregunta por `after` y por `/unread`; el tiempo real va en `chat-tiempo-real` | Es lo más simple que cubre el uso, sin conexiones abiertas ni Redis. El viejo tenía STOMP con broker en memoria y Redis para repartir entre instancias (`cht/websocket/ChatWebSocketConfig.java:128-160`, `cht/live/ChatFanout.java:35-48`), y su front ya caía a preguntar cada 30 s sin conexión (`chat-unread-polling.service.ts:8`) | STOMP o SSE en el núcleo |
| **Sin copia de las cohortes ni oyentes**: se pregunta a `courses.spi` en cada pedido | Un oyente que falla pierde el evento (no hay outbox entre módulos); la copia del viejo no conocía la baja de la cohorte ni las bajas de alumnos (`CourseRosterProjector.java:112-121`) | Una copia alimentada por eventos de `courses` |
| **Dar de baja una cohorte no necesita evento** (`PLAN.md` §11 n.º 65): la sala da 404 y el directo que dependía de ella queda de solo lectura | `courses.spi` ya no la encuentra (n.º 60) y el chat pregunta en cada pedido | `CohortDeactivated` en `courses` para pasar la sala a solo lectura, como el viejo (`CourseLifecycleEventListener.java:229`) |
| La sala de una cohorte archivada **se lee**, no se oculta | Es el historial de la clase, como la comunidad archivada; el viejo la ocultaba (`ConversationPolicy.java:62-64`) | Ocultarla, como el viejo |
| Una sola regla para los directos: se escribe mientras compartan una cohorte activa y no haya bloqueo | Una regla con un test; el viejo tenía tres (`ConversationPolicy.java:29-31`, `:247-260`, `TeacherDirectAuthorizationRule.java:76-80`) | Las tres reglas del viejo |
| Quién es cada uno sale de la sesión y de `courses.spi` | El viejo tomaba el rol del cuerpo del pedido (`ConversationBodies.java:40-44`) | — |
| El texto se acepta por **categorías Unicode** (letras, marcas, números, puntuación, símbolos, espacio, salto de línea y U+200D) en un solo punto | Lista de lo permitido con un parser de caracteres (`AGENTS.md` n.º 7); deja pasar cualquier emoji y cualquier idioma, y frena lo que invierte o esconde texto | La lista cerrada de emojis del viejo (`AllowedEmojis.java:42-55`) y sus expresiones regulares contra `data:` y base64 (`TextOnlyFilter.java:50-54`) |
| El mensaje no se edita ni lo borra su autor; el moderador lo oculta | Como el viejo (`ntf-mig/V20__create_chat_core_schema.sql:224-249`) | Editar o borrar lo propio |
| Cada sala numera sus mensajes sin saltos bajo bloqueo de la sala | Así "lo nuevo desde el 41" no pierde un mensaje que se confirmó tarde (`AGENTS.md` n.º 10) | Cursor por hora de envío o por una secuencia global |
| Marca de lectura por sala en vez de recibos por mensaje | Un número por persona y sala alcanza para contar no leídos; el viejo guardaba una fila por mensaje y persona (`ntf-mig/V20__create_chat_core_schema.sql:139-160`) | Recibos por mensaje |
| Límite de 10 mensajes cada 5 s por cuenta, como constantes, contado en la base | Son los valores del viejo (`ntf-res/application.yml:351-354`); sin Redis, una consulta por índice; como la n.º 14 | Redis o un contador en memoria |
| Los reportes los resuelven personas: el personal de la cohorte y el administrador | En el viejo solo la IA resolvía (`IncidentAiReviewService.java:121-123`) y la IA llega en la ola C | Esperar a `ai` para moderar |
| Los directos no se reportan ni se moderan; la defensa es el bloqueo | Moderar un directo es que un tercero lea una conversación privada. El viejo tampoco moderaba alumno-alumno (`SendMessageUseCase.java:401-403`) | Reportar también en directos, como el viejo en docente-alumno (`ReportMessageUseCase.java:279-281`) |
| Ve todos los reportes y lee la sala sin ser miembro solo el administrador | El docente veía solo su curso y el administrador la organización (`ChatModerationIncidentService.java:143-160`) | Dárselo también al gestor |
| Usa el chat quien es miembro por su papel o su inscripción, sin mirar el rol de la cuenta | Una regla menos; el viejo dejaba afuera al administrador y al gestor (`reg:358-365`) | Solo alumno y docente, como el viejo |
| Cifrado en reposo, retención, audio y moderación automática quedan fuera del núcleo | Cada uno depende de algo que no está (claves por entorno, storage, `ai`, una decisión de la institución) | Traerlos al núcleo |
| `chat` no publica eventos | Nadie los escucharía (como la n.º 31); el contador de no leídos es del chat | Publicar `MessageSent` para la campana, como el viejo (`cht/service/ChatMessageEventPublisher.java:42`) |
| **Decisión del dueño, pendiente** (hallazgo 8 de la revisión): desaparece el aviso al personal por un reporte nuevo; el personal mira `GET /cohorts/{id}/reports` | En el viejo, `MODERATION_INCIDENT_CREATED` de gravedad `HIGH` avisaba a los docentes del curso (`ModerationIncidentAlertListener.java:42`, `:128-130`, `:178-186`), y la gravedad la ponían la IA y la moderación automática, que no están (ver `spec.md`, "Fuera de alcance") | Avisar a la campana por cada reporte, o esperar a `chat-moderacion-automatica` |

## Huecos del plan

1. **El chat viejo cifraba los mensajes y el plan no lo menciona.** El cifrado en reposo era una
   protección real (`MessageCipher.java:38-112`) con claves por entorno, y su clave de desarrollo
   estaba versionada (`ntf-res/application-dev.properties:20`). Hace falta decidir si
   `chat-cifrado` es requisito para salir a producción (esta spec propone que sí) y dónde viven las
   claves.
2. **La retención académica de cinco años** (`PAR-16`, `PAR-17`, que `administration` ya ofrece:
   `docs/specs/administration/plan.md`, catálogo sembrado) era un requisito declarado
   (`services/notifications/notificaciones/docs/retention-lifecycle.md:13-19`) que nunca se activó. Si
   la institución lo necesita, define qué se conserva del chat; si no, esos dos parámetros sobran.
3. **No hay storage en `platform`** para los audios (en el viejo, en el disco local:
   `cht/audio/LocalAudioStorage.java:20-41`).
4. **La moderación automática necesita `ai`** (ola C): el diccionario con expresiones regulares del
   viejo (`cht/moderation/service/LexicalFilterServiceImpl.java:75-85`) choca con `AGENTS.md` n.º 7
   si se usa como regla de seguridad; como ayuda a la moderación humana no.
5. **Tiempo real con una sola instancia.** `chat-tiempo-real` supone una instancia (como `PLAN.md`
   §10, "Redis"); con dos, hace falta un reparto entre ellas que hoy no existe.
6. **`courses.spi` no tenía "las cohortes de un alumno" ni "el personal de una cohorte".** Lo suma
   `notifications/T1` para las dos specs.

## Decisiones al implementar

Lo que la spec no decía y se resolvió al escribir el código. Cada una tiene su test.

### T1 — Reglas puras

- **El unificador `U+200D` solo vale entre dos caracteres** que no son espacio, salto de línea ni otro
  unificador. La spec lo acepta sin más; solo, al borde o junto a un espacio, no une nada y es un carácter que no
  se ve (un mensaje de solo `U+200D` pasaría por "no vacío"). Lo cubre
  `MessageTextTest.el_unificador_solo_vale_entre_dos_caracteres_que_no_son_espacio`; los emojis compuestos y la
  consonante con virama siguen pasando (`acepta_y_devuelve_igual_como_texto`).
- **"Algo escrito" es una letra, un número, una puntuación o un símbolo**: un mensaje de solo marcas
  (`U+0301`) o de solo espacios es 400. Un carácter que se ve en blanco pero es letra o símbolo (`U+3164`,
  `U+2800`) pasa: la categoría no lo distingue y la regla no mantiene una lista de lo prohibido. Es un límite
  conocido de la lista (el mensaje no se ve, pero cuenta para el tope de envío y se puede ocultar).
- **El único espacio es `U+0020`**, como dice la spec. Los demás (`U+00A0`, `U+3000`, el tabulador) son 400: quien
  pega texto con un espacio duro lo ve rechazado. Las etiquetas de `U+E0000` también (son de formato), así que las
  banderas de Inglaterra, Escocia y Gales (`🏴` + etiquetas) no pasan; las banderas de países (dos indicadores
  regionales) sí.
- **`PairKey` ordena como PostgreSQL**: los 16 bytes sin signo. `UUID.compareTo` compara con signo y ordenaría
  distinto del `CHECK (account_low < account_high)`; `PairKeyTest.el_menor_va_primero_como_ordena_postgresql`.
- **`clientMessageId` es un identificador**: letras ASCII, dígitos y `- _ . :`, hasta 80. *Cambia:* el viejo solo
  tenía la columna `varchar(80)` (`ntf-mig/V20__create_chat_core_schema.sql:94`) y no restringía los caracteres.
- **Sala en borrador: el personal escribe.** La spec dice que la ve solo su personal y no que se lea sin
  escribir; el viejo la trataba como la sala que el docente arma antes de empezar
  (`cht/service/ConversationService.java:595-599`). Una sala de solo lectura en borrador necesitaría un motivo que
  `readOnlyReason` no tiene.
- **El administrador sin lugar en la sala la lee y la modera, pero no escribe**: escribir es 403, no 409, y
  `readOnlyReason` va vacío (no es una sala de solo lectura: no tiene lugar).
- **Un directo con las dos faltas (sin cohorte en común y bloqueado) dice `NO_SHARED_ACTIVE_COHORT`**: no cuenta
  nada del bloqueo.

### T2 — Datos y entities

- **Los únicos incluyen la organización** (`unico-sin-organizacion`, `docs/fallos.md`): `(organization_id, cohort_id)`,
  `(organization_id, account_low, account_high)`, `(organization_id, room_id, author_id, client_message_id)`,
  `(organization_id, blocker_id, blocked_id)` y `(organization_id, reporter_id, message_id)`. El plan los daba sin
  ella; los ids son uuid y no chocarían de todos modos, pero así ninguna organización se entera de lo de otra por un
  409.
- **`chat_moderation_action` suma `report_id`** (nulo en ocultar y restaurar, con el reporte en resolver y
  descartar, con un `CHECK` que lo exige). El plan decía "message_id"; sin el reporte, el registro no dice cuál
  de varios reportes de un mismo mensaje se resolvió.
- **`ReadState` es `Persistable`**: tiene la clave puesta por quien la crea y, sin eso, Spring Data guarda con `merge`:
  la primera marca de dos pedidos a la vez no chocaría contra la clave sino que la segunda pisaría la primera (la misma
  clase de fallo que `economy/CoinGrant`, `idempotencia-con-huecos`).
- Versión de las migraciones: `V202612212200`, `…2210` y `…2220`. Al principio eran `V202612192700` (seguía a `community`, `…2600`), pero `grading` eligió la misma versión en paralelo y, con una sola carpeta de Flyway, la app no arranca con las dos. Se pasaron después de las de `notifications` (`…211400`, `…211410`) y `roadmap` (`…211900` a `…212100`), así una base local que ya tenga esas no las ve fuera de orden.

### T3 — Sala de la cohorte, mensajes y no leídos

- **`ChatAccess` es la única puerta**: resuelve la sala, la cohorte y lo que cada cuenta puede hacer con
  `ChatAccessRules` y `courses.spi`; los servicios no vuelven a preguntar. Para escribir, `resolveForWrite` corre
  *después* de bloquear la sala: toma la cohorte para compartir (`confirmOpen`) y recién ahí la lee (estado, papel
  e inscripción; `confirmStudying` para el alumno). Leerla antes de esperar la sala dejaba en la transacción una
  entity con el estado de antes; si la cohorte cambiaba mientras tanto, la consulta con bloqueo fallaba con
  "conflicting version" (409 `concurrent-modification` en vez de escribir o de `chat-read-only`). *Corregido en la
  revisión (hallazgo 1):* este párrafo ya lo decía, pero el código llamaba a `staffRole` (que carga la cohorte)
  antes de `confirmOpen`/`confirmStudying`, y el test archivaba sin subir la versión. Orden de los bloqueos: sala,
  luego cohorte, luego la fila de envíos de la cuenta.
- **`GET /rooms` crea las salas de cohorte que faltan** (con `RoomProvisioner`, en su propia transacción), y la
  lista es la de `cohortsWhereStudent` + `cohortsWhereStaff`, ordenada por última actividad y paginada en memoria
  (tamaño de página de 1 a `PageResponse.MAX_SIZE`). Una cuenta con muchas cohortes paga una pregunta a `courses` por cohorte; con 20 son 44 ms.
- **Los directos devuelven 404 hasta T4**: `ChatAccess.resolve` no tiene todavía su regla; T4 la completa (404 para
  el tercero, incluido el administrador).
- **El tope de envío se cuenta después de los bloqueos y con la hora tomada ahí**: contarlo antes (como pedía el
  riesgo) dejaba pasar la ráfaga de la misma cuenta a la vez en la misma sala; dos pedidos de la misma cuenta se
  ordenan por el bloqueo de la sala (`CarreraChatIT.dos_envios_de_la_misma_cuenta_que_esperan_la_sala_cuentan_despues_de_esperar`).
  *Corregido en la revisión (hallazgo 3):* este punto decía que entre salas distintas seguía siendo inexacto; ahora
  también se ordenan por la fila de envíos de la cuenta (`chat_sender`) y es exacto
  (`CarreraChatIT.la_misma_cuenta_en_seis_salas_a_la_vez_no_pasa_el_tope`).
- **Un reintento con el mismo `clientMessageId` y el mismo texto vuelve aunque la sala ya sea de solo lectura**
  (devuelve el mensaje que ya existe, 200); con otro texto es 409. *Cambia:* el viejo no comparaba el texto
  (`ntf-mig/V20__create_chat_core_schema.sql:94` solo tenía la columna).
- **`after` y `before` son excluyentes** y `limit` va de 1 a 100 (por defecto 50); sin cursor llegan los últimos 50,
  en orden ascendente. Marcar leído más allá del último número es 400; marcar uno menor no cambia nada (200).
- **Lo oculto no cuenta como no leído**, ni lo propio, ni lo de una sala de la que la cuenta ya no es miembro
  (queda fuera de `/unread`, como pide el criterio 10).
- **Sin tope propio de tamaño del cuerpo del pedido**: el tope de 2.000 caracteres lo pone `MessageText` después
  de normalizar; el del cuerpo HTTP es el general de Spring/Jackson, igual que en los otros módulos. *Corregido en la
  revisión (hallazgo 4):* este punto decía que un cuerpo de decenas de MB lo paraba el servidor antes de llegar al
  chat; no es así: uno de 25 MB se lee entero y llega a `MessageText`, que responde su 400 ("El mensaje tiene como
  mucho 2000 caracteres") en 0,24 s (contra la app, `D:\dev-cache\tmp\corr-chat\grande.out`; el revisor midió
  0,34 s). La app no se cae, pero el cuerpo entero pasa por la memoria.
- **Permisos**: `chat.rooms.use` (alumno, docente, gestor, administrador), `chat.moderation.write` (docente, gestor,
  administrador) y `chat.moderation.all` (administrador), concedidos por `ChatPermissionGrants`.
- **Errores nuevos**: `chat-read-only` (409, con la propiedad `reason`) y `chat-rate-limited` (429, con
  `retryAfterSeconds`; `GlobalExceptionHandler` lo vuelve el encabezado `Retry-After`).

### T4 — Directos y bloqueo

- **"Comparten una cohorte activa" se pregunta por cuenta, no por cohorte**: la unión de `cohortsWhereStudent` y
  `cohortsWhereStaff` de cada una, la intersección, y de esas, las que `CohortDirectory.find` dice `ACTIVE`. Dos
  consultas por la otra cuenta (las de la propia se hacen una vez por pedido). Para la lista, solo se calcula para
  las salas de la página (ver "Riesgos"). Un papel de solo lectura cuenta: la spec dice "tiene un papel en ella".
- **Escribir en un directo toma una cohorte en común**: con la sala bloqueada, recorre las cohortes en común (por id,
  solo los ids) y toma cada una para compartir (`confirmOpen`) antes de leerla; se queda con la primera que sigue
  activa y en la que las dos cuentas tienen un papel o la cursan (`confirmStudying`). Queda tomada hasta el
  commit. *Corregido en la revisión (hallazgo 1):* antes leía el estado de cada una con `CohortDirectory.find`
  antes de tomarla, y un cambio de la cohorte en el medio daba "conflicting version". Si ninguna confirma, 409 `NO_SHARED_ACTIVE_COHORT`. Así un retiro o un archivo en curso termina antes de que
  el mensaje decida, o espera al mensaje (el mismo orden que la sala de la cohorte: sala, después cohorte).
- **Abrir un directo que ya existe devuelve 200 aunque ahora haya un bloqueo o ya no compartan cohorte**: el directo se
  lee, no se vuelve a crear; las condiciones (cohorte activa en común y sin bloqueo) valen solo para crear uno nuevo
  (403 si no se cumplen) y para escribir (409). Una cuenta inexistente o de otra organización es 404; consigo misma, 400.
- **Un directo con una cuenta que ya no existe** sigue en la lista, sin nombre (`title` nulo, `peer` sin nombres; sin test propio): la
  conversación es de las dos.
- **El tope de 500 bloqueos se ordena con una fila por cuenta** (`chat_block_owner`, migración
  `V202612212210__chat_directos.sql`) que el plan no tenía: sin ninguna fila que tomar la primera vez (cero
  bloqueos), no hay cómo ordenar dos altas a la vez, y contar y guardar sin bloqueo deja pasar el 501. Mismo patrón que
  la marca de lectura (se crea en `REQUIRES_NEW`; quien pierde contra la clave usa la del otro). Se descartó
  `SERIALIZABLE` con reintento (depende de cómo se traduce el fallo al confirmar) y un número de lugar por bloqueo con
  único (cambia la tabla de T2 y los tests que ya existían).
- **Bloquear no toma la sala del directo**: ni siquiera existe siempre. Un bloqueo y un mensaje a la vez son
  concurrentes y vale cualquier orden; lo que no puede pasar es que un mensaje que esperaba la sala decida con un
  bloqueo anterior a esa espera (`CarreraChatIT`).
- **Bloquear a quien ya está bloqueado, y desbloquear a quien no lo está, es 204**: son idempotentes. Quien fue
  bloqueado no ve que lo bloquearon más que por el motivo `BLOCKED` del directo (la spec lo pide para las dos puntas).
- **`GET /blocks` solo lista los que esa cuenta bloqueó**, el último primero; quién la bloqueó a ella no se expone.
- **`GET /rooms` ordena por último mensaje y calcula el acceso solo de la página**: las salas sin mensajes van al
  final, por título y por id. Los directos entran siempre (también los de solo lectura).
- **`POST /directs` toma `peerId` del cuerpo y nada más**: quién es cada cuenta sale de la sesión y de `courses.spi`.

### T5 — Moderación de la sala

- **Se puede moderar una cohorte archivada** (ocultar, restaurar, resolver y descartar, y reportar si se es miembro): la
  sala es de solo lectura para escribir mensajes, no para el personal que limpia el historial ni para cerrar los
  reportes que quedaron pendientes. Una cohorte dada de baja es 404 para todo, como siempre.
- **Los directos no se reportan ni se moderan**: un mensaje de un directo es 404 para reportar y para ocultar o
  restaurar, también para sus dos cuentas y para el administrador (el que no tiene el permiso de moderar recibe 403
  antes de llegar a mirar el mensaje).
- **Reportar lo hace un miembro de la sala**: el administrador sin lugar en ella recibe 403 (la spec dice "un miembro
  reporta"; modera, pero no reporta). Reportar un mensaje ya oculto se puede, y la respuesta no trae el texto para
  quien no lo ve.
- **Ocultar uno ya oculto, o restaurar uno visible, es 200 y no hace nada**: no suma un segundo registro. Los dos
  moderadores que lo hacen a la vez se ordenan por la fila del mensaje: el primero registra, el segundo no cambia nada.
  *Cambia:* nada en el viejo (no tenía endpoint para personas). Un reporte ya cerrado, en cambio, es 409 (resolverlo dos
  veces es un error de quien lo hace, no una repetición).
- **`GET /cohorts/{id}/reports` sin `status` trae los pendientes**: es la cola de trabajo del personal; los resueltos y
  descartados se piden con `status=RESOLVED` o `DISMISSED`. El orden es el más nuevo primero, por el índice de la cohorte.
- **El registro de moderación se guarda y no se expone**: el plan no pedía un endpoint para leerlo y esta tarea no lo
  suma; está en `chat_moderation_action` (quién, qué, cuándo, el mensaje y el reporte).
- **Los nombres de bean son globales**: `ModerationController` chocaba con el de `community`; los de `chat` que pueden
  repetirse llevan el prefijo `Chat` (`ChatModerationController`, `ChatModerationService`).

### Corrección de la revisión

Lo que cambió la corrección de la revisión independiente de T1 a T6 (el detalle, con los tests y si fallaban antes, en
`tareas.md`, "Corrección de la revisión").

- **`ChatAccess.resolveForWrite` toma la cohorte antes de leer nada de ella** (hallazgo 1): `confirmOpen` primero,
  después el estado, el papel y la inscripción. `courses` no se tocó: el `spi` ya alcanzaba, el error era el orden.
- **Tope de envío exacto con `chat_sender`** (hallazgo 3): una fila por cuenta que manda, creada la primera vez en su
  transacción (como `chat_block_owner`), tomada `FOR UPDATE` después de la sala y de la cohorte; la hora se toma
  después. Se descartó contar con `SERIALIZABLE` (los mismos motivos que en T4) y bloquear por cuenta con un
  `pg_advisory_xact_lock` (es SQL nativo).
- **Motivo, comentario y notas pasan por la regla de `MessageText`** (hallazgo 6): `ChatLimits` llama a
  `MessageText.otherText`, que normaliza igual, recorta las puntas y acepta la misma lista. Antes los revisaba un
  filtro de lo prohibido (`Character.isISOControl`): pasaban `U+202E`, `U+200B` y el uso privado, y un sustituto suelto
  se guardaba como `?` con 201. Ahora son 400. Rechaza también un comentario que antes pasaba con un espacio duro
  (`U+00A0`) en el medio, como ya pasa con el mensaje (ver la decisión de T1 sobre el espacio).
- **El aviso al personal por un reporte nuevo no está** (hallazgo 8): ver `spec.md`, "Fuera de alcance". Es decisión
  del dueño.
