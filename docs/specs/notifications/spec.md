# Notifications: la campana y la bandeja de salida del correo

Primera spec de `notifications` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la
campana de cada cuenta, los oyentes que la llenan con lo que pasa en otros módulos y la bandeja de
salida del correo, que es el único outbox que deja el plan (`PLAN.md` §5, "queda uno, solo para lo
que sale del proceso"). El chat es otro módulo (`docs/specs/chat/`). Sale de la parte
"notificaciones" de `services/notifications`, que es demasiado grande para una sola spec: las
siguientes están al final de "Fuera de alcance".

Rutas del sistema viejo: `ntf/` es `services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/`,
`ntf-mig/` es `services/notifications/notificaciones/src/main/resources/db/migration/`, `ntf-res/`
es `services/notifications/notificaciones/src/main/resources/`, `fe/` es `frontend/app/src/app/` y
`reg` es `platform/registry/services.yml`.

## Problema

En el sistema viejo `services/notifications` son tres aplicaciones en un proceso: la campana
(`ntf/notifications/`, 379 archivos y 37.151 líneas), el chat (`ntf/chat/`, 566 archivos y 50.100
líneas) y el "bienestar" (`ntf/bienestar/`, 106 archivos y 10.631 líneas), con 141 migraciones en
`ntf-mig/`. La campana recibe eventos por Kafka de ocho tópicos, cada uno con su oyente, su
deduplicación (`processed_events`), sus reintentos y su cola de errores (`ntf/config/KafkaConfig.java:44-59`,
`:126-154`); tiene tres outbox (`ntf-mig/V4`, `V20`, `V31`), dos tablas de notificaciones que se
escriben a la vez (`ntf/notifications/channels/inapp/InAppChannel.java:89-125`), un catálogo de
disparadores y otro de plantillas administrables, envío a Telegram y Discord, WebPush sin firmar
(`ntf/notifications/channels/webpush/WebPushChannel.java:93-118`), un endpoint de prueba
expuesto en producción (`ntf/mock/desafios/package-info.java:4`: "This service does not authorize
the docente") y SSE más un WebSocket que el front no usa.

El correo hoy sale de `platform` por SMTP directo, sin reintentos: si el servidor de correo falla,
el código del segundo factor se pierde y el usuario tiene que pedir otro
(`backend/.../platform/infrastructure/mail/SmtpMailSender.java:19-20`, "Eso lo resuelve el módulo de
notificaciones cuando exista"; `PLAN.md` §11 n.º 13).

## Qué se quiere lograr

- Cada cuenta tiene una campana: ve sus avisos del más nuevo al más viejo, cuántos le faltan leer,
  marca uno o todos como leídos.
- La campana se llena sola con lo que pasa en otros módulos: un desafío publicado, un intento
  corregido, monedas dadas o quitadas a mano, una respuesta o un comentario en la comunidad, un
  contenido propio ocultado, un reporte nuevo para el personal.
- Un aviso es texto plano y lleva, si corresponde, un enlace a una pantalla de la aplicación. Nunca
  lleva HTML ni una dirección que venga de afuera.
- El correo que manda cualquier módulo (hoy solo `identity`) no se pierde si el servidor de correo
  falla un momento: queda en una bandeja de salida y se reintenta mientras su contenido sirve.

## Fuera de alcance

Specs siguientes de `notifications`, en este orden sugerido:

1. `notifications-tiempo-real`: el aviso llega a la campana sin recargar, por SSE (lo que usaba el
   front: `fe/core/realtime/notification-stream.service.ts:17` y `:98`, `EventSource` sobre
   `/api/notifications/stream`). Hasta entonces el front pregunta el contador cada tanto (ver
   "Decisiones" en `plan.md`).
2. `notifications-preferencias`: apagar avisos por categoría y elegir el correo como canal (`PLAN.md`
   §10 las saca de `identity` y las trae acá). En el viejo eran por categoría y canal
   (`ntf-mig/V89`, `notification_channel_preferences`) y los de seguridad no se apagaban
   (`ntf/notifications/preference/service/NotificationPreferenceService.java:194-231`); el canal
   correo nunca se consultaba.
3. `notifications-correos`: plantillas con diseño para los correos (el viejo tenía 21 plantillas
   Thymeleaf, `ntf-res/application.yml:167-278`) y los correos de invitaciones, cuando lleguen.
4. `notifications-cursos-y-mercado`: avisos de inscripción pendiente para el docente (el viejo los
   publicaba y nadie los escuchaba: `services/course/.../enrollment/EnrollmentRequestPendingDispatcher.java:16`,
   sin oyente en `ntf/`), de subastas y metas colectivas (cuando `market` las tenga;
   `ntf/notifications/listener/MarketEventsListener.java:85-90`) y de los demás módulos de la ola C
   (calibración y notas de la IA, `roadmap`).

Avisos que el viejo ponía en la campana y esta spec no trae (detalle y citas en `plan.md`, "Eventos
que no escucha"; filas de `docs/remaster/auditoria-kafka.md` entre paréntesis):

- La alerta de ausencias de `course` (`ntf/notifications/listener/SystemEventsListener.java:54`; C12a):
  llega con `courses-asistencia`.
- Los avisos de `backoffice` (`SystemEventsListener.java:44-47`, `:50`; B1): llegan con
  `reporting-avisos`.
- La corrección manual por vencer, pasada a la IA o sin sugerencia, el pedido de revisión de
  integridad y la repetición práctica terminada (`SystemEventsListener.java:51-53`, `:55`, `:72`;
  H10b): `theoretical` y `practical` no publican esos eventos y ninguna spec los trae todavía
  (decisión del dueño).
- El aviso de seguridad por clave cambiada (`ntf/notifications/listener/UserLifecycleEventsListener.java:268`;
  U2): en el nuevo es un correo de `identity` (`PasswordService.java:126` y `:145`), no un aviso de
  la campana.
- `RANKING_PERCENTILE_REACHED`, `ACADEMIC_DATA_EXPIRING` y `VENCIMIENTO_5A_CONSERVACION`
  (`SystemEventsListener.java:71`, `:43`, `:48`): el viejo los aceptaba pero ningún servicio los
  publicaba. Desaparecen.

Van a otros módulos o quedan sin dueño (ver "Huecos del plan" en `plan.md`): el chat (`chat`), el
bienestar (`ntf/bienestar/`), la gobernanza de la IA (`ntf/notifications/iagovernance/`, a `ai`) y
los avisos por cambio de términos legales (`ntf/notifications/terms/`, con la spec de términos de
`identity`).

Desaparecen:

- Kafka, los ocho oyentes por tópico, `processed_events`, los reintentos, la cola de errores y su
  pantalla (`ntf/notifications/dlt/DeadLetterAdminController.java:22-23`), los tres outbox del
  viejo (queda uno: la bandeja del correo).
- La tabla vieja `notifications`, que se escribía junto con `user_notifications`
  (`ntf/notifications/service/NotificationService.java:236`, `InAppChannel.java:123`), y sus
  endpoints `/system` y `/digest`, que el front no usa.
- El catálogo de disparadores y el de plantillas administrables (`ntf-mig/V6`, `V7`;
  `reg:335`, `:448` y `:455`, permisos de plataforma): el texto de cada aviso está en el código, con la lista de
  avisos que acepta la campana.
- El WebSocket de notificaciones (`ntf/notifications/websocket/NotificationWebSocketConfig.java:46-61`)
  y WebPush: el front no los usa.
- Telegram y Discord (`ntf/notifications/externalgroup/`, `ntf/notifications/useraccount/`):
  Telegram estaba apagado por defecto y Discord sin claves (`ntf-res/application.yml:281-292`).
- El endpoint de prueba de publicación de desafíos (`ntf/notifications/challenge/ChallengePublishController.java:115-130`):
  el aviso sale del evento de `challenges`.
- La caché de Redis del contador (`ntf/notifications/cache/UnreadCountCacheService.java`): una
  consulta con índice alcanza.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Aviso**

- Es de una cuenta (la destinataria) y de su organización. Tiene un tipo de la lista de la campana,
  un título de hasta 120 caracteres, un cuerpo de hasta 500, un enlace opcional a una pantalla y si
  está leído. *Cambia:* el viejo cortaba el título en 100 (`ntf/notifications/model/UserNotification.java:90`,
  `InAppChannel.java:106-107`); 120 deja entrar el nombre de una cohorte sin cortarlo casi nunca.
- El texto lo arma `notifications` con datos que pide a los módulos dueños (nombre de la cohorte,
  título del desafío). Si un dato no entra, se corta con "…" para que el total entre en la columna.
- El enlace lo arma `notifications` a partir de ids, con una lista cerrada de destinos (desafío,
  intento, cuenta de monedas, publicación de la comunidad, reportes de la comunidad). Nunca se copia
  una dirección de un evento. *Cambia:* el viejo guardaba un `target_url` de hasta 2048 que venía en
  el evento y lo normalizaba (`ntf/notifications/channels/inapp/InAppChannel.java:133-140`).
- Un mismo hecho no da dos avisos a la misma cuenta: cada tipo de aviso tiene su referencia (el
  desafío, el intento, el asiento, la respuesta) y la base no acepta dos iguales para la misma
  cuenta. *Cambia:* el viejo deduplicaba por id de evento de Kafka
  (`ntf/notifications/service/ProcessedEventGuard.java:40-42`).
- Nadie se avisa a sí mismo: quien responde su propia publicación o se da monedas no recibe aviso.
- Leído: marcar uno o todos. Marcar uno que ya estaba leído no cambia la hora de lectura.
- Retención: los leídos con más de 90 días se borran en una tarea diaria; los no leídos no se
  borran, como el viejo (`ntf/notifications/retention/NotificationRetentionProperties.java:14-18`,
  `ntf/notifications/retention/UserNotificationRetentionJob.java:68-80`).

**Qué avisa la campana** (cada fila es un oyente; detalle y qué pasa si falla en `plan.md`)

| Hecho (evento) | A quién | Texto (ejemplo) | Sistema viejo |
|---|---|---|---|
| Se publica un desafío (`challenges` `ChallengePublished`) | cada alumno validado de la cohorte | "Nuevo desafío en Álgebra 2027: Matrices" | `ntf/notifications/listener/SystemEventsListener.java:132-134`, `ChallengePublishNotificationService.java:128-142` |
| Un intento queda corregido (`challenges` `AttemptGraded`) | el alumno | "Tu intento 2 de Matrices ya está corregido" | `CHALLENGE_COMPLETED` al alumno (`SystemEventsListener.java:69-73`, `RecipientPolicy.java:30-31`) |
| Monedas dadas o quitadas a mano, o un ajuste anulado (`economy` `CoinsMoved` con tipo `MANUAL_GRANT_CREDIT`, `MANUAL_GRANT_DEBIT` o `REVERSAL`) | el alumno | "Recibiste 50 monedas en Álgebra 2027" | `ntf/notifications/listener/AccountingManualGrantListener.java:63-69` y `:148-195` |
| Respondieron una publicación (`community` `AnswerPosted`) | el autor de la publicación | "Respondieron tu pregunta «Cómo invierto una matriz»" | `COMMUNITY_ANSWER_RECEIVED` (`ntf/notifications/listener/CommunityEventsListener.java:27-40`) |
| Comentaron una publicación o una respuesta (`community` `CommentPosted`) | el autor de lo comentado | "Comentaron tu respuesta en «…»" | `COMMUNITY_COMMENT_RECEIVED` (ídem) |
| Aceptaron una respuesta (`community` `AnswerAccepted`) | el autor de la respuesta | "Aceptaron tu respuesta en «…»" | `COMMUNITY_ANSWER_ACCEPTED` (ídem) |
| Un docente validó un contenido (`community` `ContentValidated`) | el autor | "Un docente validó tu respuesta en «…»" | `COMMUNITY_TEACHER_VALIDATION_CHANGED` (`services/community/.../integration/kafka/CommunityActivityPublisher.java:44-120`) |
| Ocultaron un contenido (`community` `ContentHidden`) | el autor | "Ocultaron tu comentario en «…». Motivo: …" | `COMMUNITY_CONTENT_MODERATED` (`.../CommunityEventPublisher.java:31-70`) |
| Entró un reporte (`community` `ReportCreated`) | el personal de la cohorte (papel de gestor o docente) | "Hay un reporte nuevo en la comunidad de Álgebra 2027" | `COMMUNITY_REPORT_CREATED` (ídem) |
| Se resolvió un reporte (`community` `ReportResolved`) | quien reportó | "Revisaron tu reporte en «…»" | `COMMUNITY_REPORT_REVIEWED` (`CommunityActivityPublisher.java:44-120`) |

Lo demás no avisa en esta spec, con su motivo en `plan.md` ("Eventos que no escucha").

**Bandeja de salida del correo**

- Todo correo de cualquier módulo pasa por `platform.spi.mail.MailSender`, como hoy. *Cambia:*
  `send` deja el correo en una tabla, en la transacción de quien llama si hay una; después del
  commit se intenta mandar enseguida y, si el servidor falla, se reintenta.
- Un correo enviado se borra de la tabla en el acto. Uno que no se pudo mandar se reintenta con
  espera creciente y se descarta a los 15 minutos de creado, con una línea en el log sin la
  dirección: el contenido que más dura (el enlace para cambiar la clave) vence a los 15 minutos
  (`backend/.../identity/domain/OneTimeToken.java:26`) y el código del segundo factor a los 5
  (`LoginChallenge.java:29`).
- Si la transacción de quien llama se deshace, el correo no sale.
- Dos procesos de envío (el intento inmediato y la tarea de reintentos) nunca toman el mismo correo.
- El log nunca guarda la dirección ni el cuerpo, como hoy (`backend/.../platform/infrastructure/mail/SmtpMailSender.java:50-51`).

## Quién puede qué

En el viejo cada endpoint de la campana pedía solo un usuario y su organización
(`ntf/notifications/controller/UserNotificationController.java:360-366`): no había permiso, y cada
cuenta veía solo lo suyo.

| Acción | Quién |
|---|---|
| Ver la campana, el contador y marcar como leído | cualquier cuenta con sesión, solo sus propios avisos (`@Authenticated`) |
| Ver o marcar el aviso de otra cuenta | nadie (404, como si no existiera) |
| Mandar un correo | solo el código de los módulos, por `MailSender`; no hay endpoint |

No hay permisos nuevos: la campana es de quien entra.

## Criterios de aceptación

**Campana**

1. Dada una cuenta con tres avisos (uno leído), cuando pide la campana, entonces los recibe del más
   nuevo al más viejo, y el contador dice 2.
2. Dado un aviso de otra cuenta, o de otra organización, cuando lo quiere marcar como leído,
   entonces recibe 404 y el aviso sigue sin leer.
3. Dada una cuenta, cuando marca todos como leídos, entonces el contador queda en 0 y los avisos
   que ya estaban leídos conservan su hora de lectura.
4. Dado `size=101` o `page=-1`, entonces recibe 400; con `unreadOnly=true`, solo los no leídos.
5. Dado un aviso leído hace 91 días, uno leído hace 89 y uno sin leer de hace 200, cuando corre la
   tarea de retención, entonces solo se borra el primero; la tarea está programada.

**Oyentes**

6. Dado un desafío que se publica en una cohorte con dos alumnos validados, uno pendiente y un
   docente, entonces cada alumno validado recibe un aviso con el título del desafío y el enlace al
   desafío; el pendiente y el docente no reciben nada.
7. Dado un intento que queda corregido, entonces su alumno recibe un aviso con el número de intento
   y el título del desafío, y ninguno más.
8. Dado un ajuste manual de 50 monedas a un alumno, y su anulación, entonces el alumno recibe dos
   avisos; una compra en el mercado y el premio de un desafío no dan aviso.
9. Dada una respuesta a una publicación, entonces su autor recibe un aviso; si el autor responde su
   propia publicación, no recibe nada. Lo mismo para un comentario, una respuesta aceptada, un
   contenido validado, un contenido ocultado y un reporte resuelto.
10. Dado un reporte nuevo en la comunidad de una cohorte, entonces cada cuenta con papel de gestor o
    docente en la cohorte recibe un aviso; el docente de solo lectura y el alumno, no.
11. Dado el mismo evento publicado dos veces, entonces cada destinatario tiene un solo aviso.
12. Dado un oyente que falla (el test lo hace fallar), entonces el pedido que publicó el evento
    responde lo mismo que sin el oyente, lo que guardó queda guardado y el fallo queda en el log.
13. Dada una operación que publica un evento y después se deshace, entonces no hay aviso.
14. Dado un desafío con un título de 200 caracteres en una cohorte con un nombre de 200, entonces el
    aviso se guarda con el título y el cuerpo cortados con "…" y entra en sus columnas.
15. Dado un título con `<script>` o `<b>`, entonces el aviso lo guarda tal cual, como texto, y el
    enlace del aviso es una ruta de la lista, nunca un texto que vino en el evento.

**Correo**

16. Dado un correo que se pide dentro de una transacción que se confirma, entonces sale una vez y
    la tabla queda vacía; si la transacción se deshace, no sale.
17. Dado un servidor de correo que falla dos veces y después anda, entonces el correo sale en el
    tercer intento y la tabla queda vacía.
18. Dado un servidor de correo caído, entonces el correo se descarta a los 15 minutos de creado y el
    log lo dice sin la dirección ni el cuerpo.
19. Dados el intento inmediato y la tarea de reintentos sobre el mismo correo a la vez, entonces el
    correo sale una sola vez.
20. Dado el login con segundo factor y la recuperación de la clave (`identity`), entonces siguen
    andando igual: sus tests pasan sin cambiar lo que comprueban.

**Aislamiento**

21. Dadas dos organizaciones, cuando una cuenta pide la campana, entonces no ve avisos de la otra,
    y un oyente escribe el aviso en la organización del evento.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
