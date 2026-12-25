# Chat (sala de la cohorte, mensajes directos, bloqueo, no leídos y moderación)

Cada cohorte tiene su sala de chat, y dos personas que comparten una cohorte activa se escriben en privado. Un
mensaje es texto plano de hasta 2.000 caracteres; cada uno ve cuántos le faltan leer; el personal de la cohorte
reporta, oculta y resuelve. No hay tiempo real: el cliente pregunta cada tanto (`after=` y `/unread`).

## Partes

- **Sala de la cohorte.** `GET /api/v1/chat/cohorts/{cohortId}/room` (la crea la primera vez que alguien la pide; dos
  pedidos a la vez dejan una sola), `GET /api/v1/chat/rooms/{roomId}`, `GET /api/v1/chat/rooms?page=&size=` (las salas
  de mis cohortes y mis directos, la que tuvo el último mensaje primero). Cada sala dice si la cuenta puede escribir
  (`canWrite`), por qué no (`readOnlyReason`: `COHORT_ARCHIVED`, `NO_SHARED_ACTIVE_COHORT` o `BLOCKED`), si modera
  (`canModerate`) y cuánto le falta leer (`unread`).
- **Mensajes.** `POST /rooms/{roomId}/messages` con `{"body", "clientMessageId"?}` (201; con el mismo
  `clientMessageId` y el mismo texto devuelve el mismo, 200; con otro texto, 409), `GET /rooms/{roomId}/messages?after=&before=&limit=`
  (sin cursor, los últimos 50; `limit` de 1 a 100; `after` y `before` no van juntos). Cada mensaje lleva un número
  (`seq`) sin saltos, en el orden en que se confirman. El texto se acepta por categorías Unicode (letras, marcas,
  números, puntuación, símbolos, el espacio, el salto de línea y `U+200D`) y se devuelve tal cual: **hay que mostrarlo
  como texto, nunca como HTML**. Hasta 10 mensajes cada 5 segundos por cuenta, contando todas sus salas, también
  con pedidos a la vez (429 con `Retry-After`).
- **No leídos.** `POST /rooms/{roomId}/read` con `{"seq"}` (la marca no retrocede; más allá del último, 400),
  `GET /unread` (`{total, rooms: [{roomId, unread}]}`, solo las que tienen). No cuentan los mensajes propios ni los
  ocultos.
- **Directos.** `POST /directs` con `{"peerId"}`: 201 el nuevo, 200 el que ya existía (también desde la otra cuenta).
  Se abre con quien se comparte una cohorte activa (cada una, alumno validado o con un papel en ella) y sin bloqueo (403
  si no); consigo mismo, 400; con una cuenta que no es de la organización, 404. Se escribe mientras compartan una cohorte
  activa y nadie haya bloqueado a nadie; si no, se lee y escribir es 409 `chat-read-only` con el motivo.
- **Bloqueo.** `GET /blocks`, `PUT /blocks/{accountId}` y `DELETE /blocks/{accountId}` (204; repetirlos no falla; hasta
  500 por cuenta, el 501 es 409). Mientras dure, en cualquier sentido, ninguna de las dos abre un directo con la otra ni
  le escribe en el que tienen. En la sala de la cohorte no cambia nada.
- **Moderación de la sala.** `POST /messages/{id}/reports` con `{"reason": SPAM | OFFENSIVE | INAPPROPRIATE | OTHER,
  "comment"?}` (con `OTHER` el comentario es obligatorio; no se reporta lo propio ni dos veces mientras el primero
  esté pendiente; un mensaje de un directo es 404); `GET /cohorts/{id}/reports?status=&page=&size=` (pendientes si no se
  dice `status`); `POST /reports/{id}/resolve` con `{"status": RESOLVED | DISMISSED, "notes"}`;
  `POST /messages/{id}/hide` con `{"reason"}` y `POST /messages/{id}/restore`. El comentario, el motivo y las notas
  (hasta 500) aceptan los mismos caracteres que el mensaje. Un mensaje oculto llega con `hidden: true`
  y `body: null` salvo para su autor y para los moderadores. Cada acción queda en `chat_moderation_action`.

## Cómo se llega

Pantalla (modo monolito): El chat del front (panel de la barra superior) consulta por sondeo.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)). Los permisos de la sesión son `chat.rooms.use`
(todos los roles), `chat.moderation.write` (administrador, gestor y docente) y `chat.moderation.all` (administrador);
además, `chat` le pregunta a `courses` en cada pedido quién es la cuenta en la cohorte, así que dejar de cursar o ser
retirado corta el acceso en el acto.

| Quién | Qué puede |
|---|---|
| Alumno validado de una cohorte activa | Leer y escribir en la sala; abrir directos con quien comparte cohorte activa; bloquear; reportar mensajes ajenos de la sala |
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte | Todo lo anterior, más ver y resolver reportes, ocultar y restaurar |
| Docente con papel `PROFESSOR_READ_ONLY` | Como un alumno en la sala (lee, escribe y reporta); ver reportes, ocultar o resolver es 403 |
| Administrador | Lee y modera cualquier sala de su organización aunque no sea miembro; no escribe ni reporta ahí (403) |
| Alumno pendiente o retirado, cuenta sin lugar en la cohorte | 403 en la sala |
| Cohorte archivada | La sala se lee, se reporta y se modera; escribir es 409 `COHORT_ARCHIVED` |
| Cohorte en borrador | La ve solo su personal (y el administrador) |
| Cohorte dada de baja, inexistente o de otra organización; directo ajeno (incluido el administrador) | 404 |

Código: `backend/.../chat` (`RoomController`, `MessageController`, `BlockController`, `ChatModerationController`;
`RoomService`, `MessageService`, `ReadService`, `DirectService`, `BlockService`, `ChatModerationService`, `ChatAccess`,
`MessageViews`; las reglas en `domain/rules` (`MessageText`, `ChatAccessRules`, `SendLimit`, `PairKey`, `ChatLimits`);
los permisos en `domain/ChatPermissions` e `infrastructure/ChatPermissionGrants`; la migración `db/migration/chat`).
Usa de `courses.spi` `CohortDirectory`, `CohortMemberships` y de `identity.spi` `AccountDirectory`.

## Cómo se prueba

Con la app en `local`, como `docente@demo.test`, `alumno@demo.test` y `gestor@demo.test` (cookies en `docente.jar`,
`alumno.jar` y `gestor.jar`; ver [`README.md`](README.md)), en una cohorte activa del docente con el alumno validado
(ver [`inscripcion.md`](inscripcion.md)). Para el par alumno-alumno están `alumno@demo.test` y
`alumno2@demo.test`.

```
# el alumno abre la sala y manda un mensaje (vuelve igual, como texto)
curl -b alumno.jar http://localhost:8080/api/v1/chat/cohorts/<cohorte>/room
curl -b alumno.jar -H 'Content-Type: application/json' -d '{"body":"<b>hola</b>"}' http://localhost:8080/api/v1/chat/rooms/<sala>/messages
# el docente lo lee desde el último que vio, ve el contador y marca leído
curl -b docente.jar 'http://localhost:8080/api/v1/chat/rooms/<sala>/messages?after=0'
curl -b docente.jar http://localhost:8080/api/v1/chat/unread
curl -b docente.jar -H 'Content-Type: application/json' -d '{"seq":1}' http://localhost:8080/api/v1/chat/rooms/<sala>/read
# directo, bloqueo
curl -b alumno.jar -H 'Content-Type: application/json' -d '{"peerId":"<docente>"}' http://localhost:8080/api/v1/chat/directs
curl -b alumno.jar -X PUT http://localhost:8080/api/v1/chat/blocks/<docente>
# el mensaje 11 en 5 segundos da 429 con Retry-After
```

Los cuerpos con tildes por `curl` en Windows pueden llegar mal codificados (400 "no se puede interpretar"): para probar
a mano, texto sin tildes.

Los tests de integración, con Docker: `cd backend && ./mvnw verify -Dmodulo=chat`. Cada uno recorre una parte:
`SalaCohorteIT` (la sala y la lista), `MensajesIT` (texto, id propio, numeración, tope de envío, cursores),
`NoLeidosIT`, `DirectosIT` (directos, bloqueo, tope de 500, no leídos de directos), `ModeracionChatIT` (reportes,
ocultar, resolver, quién modera), `CarreraChatIT` (veinte cuentas a la vez, esperas de la sala, de la cohorte y de las
filas), `AislamientoChatIT` (dos organizaciones) y `DatosChatIT` (la base).

## Qué prueba que funciona

- El mensaje mandado vuelve con `seq` consecutivo y `body` igual al enviado (`<b>hola</b>` incluido); quien pide
  `after=<último visto>` recibe cada mensaje una vez y en orden.
- `GET /unread` baja al marcar leído y no sube con un número menor; un mensaje oculto no cuenta.
- El 11.º mensaje en 5 segundos da 429 con `Retry-After`; el 10.º no. Doce envíos a la vez de la misma cuenta en
  doce salas: pasan 10 y dos son 429.
- Un bloqueo corta el directo para las dos cuentas (409 con `reason: BLOCKED`) y la sala de la cohorte sigue igual.
- Retirado de la única cohorte en común o archivada esa cohorte, el directo se lee y escribir da 409
  `NO_SHARED_ACTIVE_COHORT`.
- Un mensaje oculto llega con `body: null` a un alumno y entero a su autor y a un moderador; restaurarlo lo devuelve.
- La tabla `chat_moderation_action` tiene la acción, el actor, el motivo o las notas y, si fue un reporte, su id.
  El motivo y las notas se guardan cifrados (`reason_sealed`): no se ven con SQL. El registro de la sala de una cohorte
  lo devuelve `GET /cohorts/{id}/moderation-actions?page=&size=` a quien ve sus reportes.

## Cuidados

- **El texto se guarda cifrado** (`chat_message.body_sealed`, AES-256-GCM; `docs/specs/chat-cifrado`). Hacen falta
  `AULAQUEST_CHAT_ENCRYPTION_KEYS` y `AULAQUEST_CHAT_ENCRYPTION_ACTIVE_KEY` (en `local`, la de desarrollo ya está).
  No se busca por texto desde la base. Un valor que no se descifra llega como "[mensaje no disponible]", deja una línea
  de error y sube `chat.encryption.decrypt.failures`; al arrancar se avisa si falta una clave usada. El comentario
  del reporte, las notas y el motivo de moderación también (columnas `..._sealed`).
- **El front tiene que mostrar `body` como texto**, no con `[innerHTML]`: la lista de caracteres acepta `<` y `>`.
- No hay tiempo real: la sala abierta pide `after=` cada pocos segundos y la lista pide `/unread`. Las salas sin
  mensajes y los directos sin cohorte en común siguen en la lista.
- Los directos no se reportan ni se moderan; la defensa es el bloqueo. Sin grupos, difusiones, audios, fijados ni
  encuestas: son las specs siguientes (`docs/specs/chat/spec.md`, "Fuera de alcance").
- Una cohorte archivada no oculta la sala: se lee. Dada de baja, no existe (404) y sus directos quedan de solo lectura.
- Quien se desbloquea es quien bloqueó; la otra cuenta no ve que fue bloqueada más que por el motivo del directo.
- Con un reporte ya cerrado, el mismo miembro puede reportar de nuevo el mensaje (es uno nuevo); con uno pendiente, no.
- Un reporte nuevo no avisa a nadie: el personal lo ve en `GET /cohorts/{id}/reports`. El viejo avisaba a los docentes
  por los de gravedad alta; que no vuelva lo decide el dueño (`docs/specs/chat/spec.md`, "Fuera de alcance").
- Dos mensajes de la misma cuenta a la vez se esperan uno al otro, aunque sean en salas distintas: el tope de envío
  se cuenta bajo una fila por cuenta (`chat_sender`).
