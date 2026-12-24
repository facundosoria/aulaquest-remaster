# Chat: la sala de la cohorte y los mensajes directos

Primera spec de `chat` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la sala de
cada cohorte, los mensajes directos entre quienes comparten una cohorte activa, el bloqueo, y la
moderación de la sala por el personal. Sale de la parte `chat/` de `services/notifications`
(`PLAN.md` §5: "notifications, chat"). El chat con el agente de IA es de `ai` (vive en
`services/llm-service`, `.../adapter/in/web/agent/AgentChatController.java:43`). Lo que no entra
está al final de "Fuera de alcance".

Rutas del sistema viejo: `cht/` es `services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/chat/`,
`ntf-mig/` es `services/notifications/notificaciones/src/main/resources/db/migration/`, `ntf-res/`
es `services/notifications/notificaciones/src/main/resources/`, `fe/` es `frontend/app/src/app/` y
`reg` es `platform/registry/services.yml`.

## Problema

En el sistema viejo el chat son 566 archivos y unas 50.100 líneas dentro del proceso de
notificaciones, con 41 tablas. Tiene siete tipos de sala (`cht/conversation/ConversationPolicy.java:25-45`),
solicitudes de mensaje, grupos de amistad, difusiones, encuestas, mensajes fijados, audio en el disco
local (`cht/audio/LocalAudioStorage.java:20-41`), cifrado en reposo, una retención académica de
cinco años que nunca se activó (`cht/retention/job/RetentionExpirationJob.java:15-19`,
`cht/course/listener/CourseLifecycleEventListener.java:304`), moderación con diccionario y con la
IA, y tiempo real por STOMP con Redis para repartir entre instancias
(`cht/websocket/ChatWebSocketConfig.java:128-160`, `cht/live/ChatFanout.java:35-48`). La sala de la
cohorte se arma con una copia local de la cohorte alimentada por Kafka, y esa copia no conoce la
baja de la cohorte ni las bajas de alumnos (`cht/roster/CourseRosterProjector.java:112-121`). Al
abrir una conversación, el rol de quien la abre lo manda el cliente en el cuerpo
(`cht/conversation/ConversationBodies.java:40-44`, `cht/controller/ConversationController.java:89-93`).

El backend nuevo no tiene chat.

## Qué se quiere lograr

- Cada cohorte tiene su sala. Escriben sus alumnos validados y su personal. Cuando la cohorte se
  archiva, la sala queda de solo lectura; dada de baja, no existe.
- Dos personas que comparten una cohorte activa se escriben en privado. Si dejan de compartirla, la
  conversación queda de solo lectura. Cualquiera de las dos puede bloquear a la otra.
- Un mensaje es texto plano de hasta 2.000 caracteres. Nunca se interpreta como HTML ni como
  Markdown.
- Cada uno ve cuántos mensajes le faltan leer en cada sala y en total, y marca hasta dónde leyó.
- En la sala de la cohorte, un miembro reporta un mensaje y el personal lo oculta o descarta el
  reporte.
- La sala se actualiza preguntando cada tanto; el tiempo real llega después.

## Fuera de alcance

Specs siguientes de `chat`, en este orden sugerido:

1. `chat-cifrado` (hecha: `docs/specs/chat-cifrado`): el texto cifrado en la base, con claves por entorno, como el viejo (AES-256-GCM:
   `cht/message/crypto/MessageCipher.java:38-112`). **Tiene que estar antes de producción** (ver
   "Huecos del plan").
2. `chat-tiempo-real`: los mensajes nuevos llegan sin preguntar. El viejo usaba STOMP con un broker
   en memoria y Redis para varias instancias; la spec decide entre SSE y WebSocket con una sola
   instancia.
3. `chat-grupos`: grupos de amistad de 2 a 50 (`cht/group/FriendGroupService.java:48-51`),
   solicitudes de mensaje a quien no comparte cohorte (`cht/request/MessageRequestService.java:132-150`),
   salas de soporte que abre el administrador, conversaciones entre el personal sin cohorte en común.
4. `chat-sala-extras`: responder a un mensaje, menciones, fijar mensajes (hasta 3 por sala:
   `cht/pin/ChatPinService.java:36`), encuestas, silenciar una sala, vaciar mi vista, audios (cuando
   `platform` tenga storage), difusión del docente a varios alumnos.
5. `chat-moderacion-automatica`: diccionario y revisión por la IA (`cht/service/ModerationService.java:204-303`),
   con `ai` (ola C).
6. `chat-retencion`: conservar por años las conversaciones docente-alumno si la institución lo pide
   (`services/notifications/notificaciones/docs/retention-lifecycle.md:13-19`, `PAR-16` y `PAR-17`).

Van a otros módulos: el chat con el agente y el de ayuda (`ai`); los grupos externos de Telegram y
Discord desaparecen (ver `docs/specs/notifications/spec.md`).

Desaparecen: Kafka, el outbox del chat (`cht/outbox/ChatOutboxWriter.java:36`) y sus eventos, la
copia local de cohortes y membresías (`ntf-mig/V33__create_course_projections.sql:11-34`, `ntf-mig/V35__chat_course_roster.sql:4-14`), el directorio global copiado cada noche
(`ntf-res/application.yml:346-350`), la presencia en Redis, "escribiendo…", los efectos de sonido,
la reconciliación de salas (`reg:470`).

**Decisión del dueño, pendiente de confirmar:** desaparece el aviso al personal por un reporte
nuevo. En el viejo, el evento `MODERATION_INCIDENT_CREATED` de gravedad `HIGH` mandaba una
notificación a los docentes del curso, menos a quien escribió el mensaje
(`services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/notifications/listener/ModerationIncidentAlertListener.java:42`, `:45`,
`:128-130`, `:178-186`, `:193-196`). El evento con gravedad lo emitían la revisión por la IA de un
reporte (`cht/incident/service/IncidentAiReviewService.java:240-262`) y la moderación automática
(`cht/service/ModerationService.java:412`), que acá no están (`chat-moderacion-automatica`). Ahora el personal se entera de un reporte solo si mira
`GET /cohorts/{id}/reports`. No se implementa en esta spec: si el dueño lo quiere, va con
`chat-moderacion-automatica` o con una spec de `notifications`.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Sala de la cohorte**

- Una por cohorte, de la organización. Se crea la primera vez que alguien la pide. *Cambia:* el
  viejo la creaba al procesar los eventos de la cohorte (`cht/channel/CourseChannelProvisioningListener.java:37-40`).
- Miembros: los alumnos validados de la cohorte y quien tenga cualquier papel en ella (gestor,
  docente, docente de solo lectura). Se pregunta a `courses.spi` en cada pedido: quien deja de cursar
  deja de ver la sala en el acto. *Cambia:* el viejo mantenía una lista de miembros con altas y bajas
  por eventos (`cht/service/ConversationService.java:540-549`).
- Según la cohorte: en borrador la ve solo su personal (`cht/service/ConversationService.java:608-614`);
  activa, todos los miembros leen y escriben; archivada, se lee y no se escribe; dada de baja, no
  existe (404). *Cambia:* el viejo ocultaba la sala de una cohorte archivada
  (`cht/conversation/ConversationPolicy.java:62-64`).

**Mensaje directo**

- Entre dos cuentas que comparten una cohorte activa: cada una es alumno validado o tiene un papel
  en ella. Abrirlo de nuevo devuelve el mismo; uno con uno mismo, 400.
- Se escribe mientras compartan una cohorte activa y ninguno haya bloqueado al otro. Si no, se lee y
  no se escribe. *Cambia:* el viejo tenía reglas distintas para alumno-alumno (curso activo:
  `ConversationPolicy.java:247-260`), docente-alumno (el docente siempre; el alumno, si el docente ya
  había escrito: `cht/message/TeacherDirectAuthorizationRule.java:76-80`) y personal entre sí, sin
  curso en común (`ConversationPolicy.java:29-31`).
- *Cambia:* quién es cada uno sale de la sesión y de `courses.spi`, nunca del cuerpo del pedido
  (`ConversationBodies.java:40-44` lo tomaba del cliente).

**Bloqueo**

- Una cuenta bloquea a otra de su organización. Mientras dure, ninguna de las dos abre un directo con
  la otra ni le escribe en el que ya tienen (`cht/block/PeerBlockRule.java:42-57`). En la sala de la
  cohorte no cambia nada, como el viejo (`PeerBlockRule.java:44-46`).
- Se desbloquea cuando quiere quien bloqueó.
- *Cambia:* hasta 500 bloqueos por cuenta. El viejo no tenía tope: `ChatUserBlockService.block`
  guarda sin contar (`cht/block/ChatUserBlockService.java:53-61`) y ningún archivo de `cht/block/`
  tiene un máximo. Se pone porque toda entrada de afuera lleva tope (`AGENTS.md`, "Cómo se trabaja"
  n.º 8, `entrada-sin-limite`): una cuenta no llena la tabla con bloqueos. 500 es más de lo que una
  persona bloquea de verdad.

**Mensaje**

- Texto plano de 1 a 2.000 caracteres, como el viejo (`cht/message/TextOnlyFilter.java:22`,
  `ntf-mig/V20__create_chat_core_schema.sql:106`), contados después de normalizar.
- **Un solo punto que lo revisa** (`AGENTS.md`, "Cómo se trabaja" n.º 7), `MessageText`: pasa a NFC,
  cambia `\r\n` y `\r` por `\n`, y acepta solo caracteres de la lista: letras, marcas, números,
  puntuación, símbolos (los emojis están ahí), el espacio, el salto de línea y el unificador de
  emojis (U+200D). Rechaza todo lo demás: caracteres de control, de formato (los que invierten la
  dirección del texto o no se ven), de uso privado, sin asignar y sustitutos sueltos. Un mensaje
  vacío o solo de espacios, 400.
- *Cambia:* el viejo tenía una lista cerrada de emojis (`cht/message/AllowedEmojis.java:42-55`) y
  rechazaba imágenes en `data:` y textos con pinta de base64 con expresiones regulares
  (`TextOnlyFilter.java:50-54`, `:87-155`). Como el mensaje nunca se interpreta, un `data:` es texto.
- Se devuelve tal cual; quien lo muestra lo trata como texto, como ya hacía el front viejo
  (`fe/features/chat/ui/channel-message-item/channel-message-item.component.ts:244-262`).
- No se edita ni lo borra su autor, como el viejo (el contenido era inmutable:
  `ntf-mig/V20__create_chat_core_schema.sql:224-249`).
- El que lo manda puede poner un id propio (hasta 80 caracteres): el mismo id en la misma sala
  devuelve el mismo mensaje (`ntf-mig/V20__create_chat_core_schema.sql:94`, `:136-137`).
- Cada sala numera sus mensajes sin saltos y en el orden en que se confirman: quien pregunta "lo
  nuevo desde el 41" nunca se saltea uno.
- Hasta 10 mensajes cada 5 segundos por cuenta, como el viejo (`ntf-res/application.yml:351-354`);
  el que se pasa recibe 429 con `Retry-After`.

**Leído**

- Cada miembro marca hasta qué mensaje leyó en una sala; la marca no retrocede. No leídos de una sala:
  los mensajes de otros, no ocultos, después de su marca. *Cambia:* el viejo guardaba un recibo por
  mensaje y por persona (`ntf-mig/V20__create_chat_core_schema.sql:139-160`).

**Moderación de la sala de la cohorte**

- Modera el personal con papel de gestor o docente en la cohorte y el administrador de la
  organización. El docente de solo lectura no modera.
- Un miembro reporta un mensaje ajeno de la sala de la cohorte: motivo `SPAM`, `OFFENSIVE`,
  `INAPPROPRIATE` u `OTHER` y un comentario de hasta 500, obligatorio con `OTHER`. No se reporta lo
  propio (`cht/incident/service/ReportMessageUseCase.java:303-305`). Un mismo miembro no tiene dos
  reportes pendientes sobre el mismo mensaje.
- Un moderador oculta un mensaje con un motivo de hasta 500 y puede restaurarlo; resuelve o descarta
  un reporte con notas de hasta 500. Lo oculto se ve como "mensaje oculto" para todos menos los
  moderadores y su autor. Cada acción queda registrada.
- *Cambia:* en el viejo un reporte lo resolvía solo la IA, sin endpoint para una persona
  (`cht/incident/service/IncidentAiReviewService.java:121-123`).
- *Cambia:* los mensajes directos no se reportan ni se moderan: la defensa es el bloqueo. El viejo
  dejaba reportar en la sala del curso y en docente-alumno (`ReportMessageUseCase.java:279-281`) y no
  moderaba alumno-alumno (`cht/message/SendMessageUseCase.java:401-403`).

## Quién puede qué

En el viejo usaban el chat el alumno y el docente (`reg:358-365`: `notifications.chat.use` en `PROFESSOR` y
`STUDENT`); el administrador abría salas de soporte; los incidentes los veía el docente de su curso
y el administrador de toda la organización (`cht/moderation/service/ChatModerationIncidentService.java:143-160`).

| Acción | Quién |
|---|---|
| Leer y escribir en la sala de una cohorte activa | alumno validado; cualquier papel en la cohorte |
| Ver la sala en borrador | papel en la cohorte |
| Abrir un directo y escribirle | quien comparte una cohorte activa con la otra cuenta y no está bloqueado |
| Bloquear y desbloquear | cualquier cuenta con sesión |
| Reportar un mensaje de la sala | miembro de la sala, sobre un mensaje ajeno |
| Ver los reportes, ocultar y restaurar mensajes, resolver reportes | papel de gestor o docente en la cohorte; el administrador de la organización, en cualquiera, aunque no sea miembro |
| Leer la sala sin ser miembro | el administrador, para moderar |
| Leer un directo ajeno | nadie |

Una cuenta de la organización sin lugar en la sala recibe 403; una sala o un mensaje de otra
organización, o de una cohorte dada de baja, 404.

## Criterios de aceptación

**Sala de la cohorte**

1. Dado un alumno validado de una cohorte activa, cuando pide la sala, entonces la recibe (se crea
   la primera vez; dos pedidos a la vez dejan una sola sala) y escribe un mensaje: 201.
2. Dado un alumno pendiente o retirado, cuando pide la sala, entonces recibe 403; un docente de solo
   lectura la lee y escribe.
3. Dada una cohorte en borrador, el docente con papel la ve y cualquier otra cuenta de la organización,
   salvo el administrador, recibe 403; archivada, leer anda y escribir da 409 `chat-read-only`; dada
   de baja, 404.

**Mensajes**

4. Dados mensajes de 2.000 caracteres (también 2.000 emojis y 2.000 sílabas hangul), entonces pasan;
   de 2.001, vacíos o solo espacios, 400.
5. Dado un mensaje con un carácter de control, U+202E, U+200B, uno de uso privado o un sustituto
   suelto, entonces recibe 400; con `<script>alert(1)</script>`, un emoji con U+200D, una tilde
   combinada o `data:text/html,…`, pasa y se devuelve igual, como texto.
6. Dado el mismo id propio enviado dos veces en una sala, entonces hay un mensaje y la segunda
   respuesta es 200 con el mismo.
7. Dados dos alumnos que escriben a la vez en la misma sala, entonces los números de sus mensajes son
   seguidos y quien pide "después del último que vi" recibe los dos, en el orden en que se
   confirmaron.
8. Dada una cuenta que manda 10 mensajes en 5 segundos, entonces el 11 recibe 429 con `Retry-After`.
9. Dada una sala con 120 mensajes, cuando se piden sin cursor, entonces llegan los últimos 50;
   con `before`, los anteriores; con `after`, los siguientes; `limit=101`, 400.

**Leído**

10. Dado un alumno con 3 mensajes ajenos sin leer en la sala y 2 en un directo, entonces su total es
    5; cuando marca leído hasta el último de la sala, queda en 2; marcar un número menor no lo sube.

**Directos y bloqueo**

11. Dados dos alumnos validados de la misma cohorte activa, cuando uno abre un directo, entonces
    recibe 201 y abrirlo otra vez devuelve el mismo (200); con un alumno de otra cohorte, 403; consigo
    mismo, 400.
12. Dado un alumno retirado de la única cohorte que compartía, entonces el directo se lee y escribir
    da 409 `chat-read-only`.
13. Dado un bloqueo de A a B, entonces ninguno de los dos le escribe al otro (409) ni abre un directo
    nuevo (403); en la sala de la cohorte los dos escriben. Desbloqueado, vuelven a escribirse.
14. Dado un tercero (incluido el administrador), cuando pide un directo ajeno o sus mensajes,
    entonces recibe 404.

**Moderación**

15. Dado un alumno, cuando reporta un mensaje ajeno de la sala con `OTHER` sin comentario, recibe
    400; con comentario, 201; reportarlo otra vez con el primero pendiente, 409; reportar uno propio,
    409; reportar uno de un directo, 404.
16. Dado un docente con papel, cuando oculta un mensaje con motivo, entonces los alumnos lo ven como
    oculto sin su texto, el autor y los moderadores lo ven entero, y deja de contar como no leído;
    restaurarlo lo devuelve.
17. Dado un docente de solo lectura o un alumno, cuando intenta ocultar o ver los reportes, entonces
    recibe 403; el administrador sin papel, 200.
18. Dado un moderador, cuando resuelve un reporte con notas, entonces queda resuelto; sin notas, 400.

**Aislamiento**

19. Dadas dos organizaciones, cuando una pide la sala, un mensaje, un reporte o abre un directo con
    una cuenta de la otra, entonces recibe 404.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
