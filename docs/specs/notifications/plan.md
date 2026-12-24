# Plan: la campana y la bandeja de salida del correo

Tamaño de partida (`services/notifications/notificaciones`, contado el 2026-12-19): la parte de
notificaciones (`ntf/notifications/`) tiene 379 archivos y 37.151 líneas de producción y 263
archivos y 40.108 líneas de test; el proceso entero tiene 141 migraciones (`ntf-mig/`, de V1 a V144)
y 87 tablas, de las que 35 son de notificaciones y gobernanza, 41 del chat y 11 del bienestar. De
todo eso, esta spec toma la campana (una tabla en vez de dos), diez avisos y el correo con
reintentos. Rutas abreviadas como en `spec.md` (`ntf/`, `ntf-mig/`, `ntf-res/`, `fe/`, `reg`).

## Enfoque

- **Un solo punto que escribe avisos** (`AGENTS.md`, "Cómo se trabaja" n.º 7):
  `notifications/application/Inbox.deliver(NotificationDraft)`. Revisa que el tipo sea uno de la
  lista (`NotificationKind`), que el destinatario no sea quien causó el hecho, arma el texto con
  `NotificationTexts` (reglas puras: cortan cada dato para que el total entre en la columna) y el
  enlace con `NotificationLinks` (una ruta por tipo de destino, a partir de ids; no acepta un texto),
  y guarda salteando a quien ya tiene ese aviso. Nadie más escribe en la tabla.
- **Texto plano.** El aviso no lleva HTML. No se escapa nada al guardar (el viejo escapaba como HTML
  y el front mostraba `&amp;` literal: `ntf/notifications/templates/engine/NotificationTemplateEngine.java:192-197`);
  el contrato de la API dice que título y cuerpo son texto y el front los interpola, como ya hacía
  (`fe/features/notifications/ui/notification-bell/notification-bell.component.html:180-181`).
- **Oyentes después del commit.** Cada oyente es un `@TransactionalEventListener(phase =
  AFTER_COMMIT)` que corre en la organización del evento (`TenantScope.run`) y abre su propia
  transacción (`REQUIRES_NEW`). Pregunta lo que le falta (alumnos, nombre de la cohorte, título del
  desafío) a los `spi` de los dueños en ese momento. **Nunca lanza**: atrapa todo, deja una línea en
  el log con el tipo de evento y los ids (sin textos ni direcciones) y termina. Así un aviso que falla
  no convierte en 500 un pedido que ya quedó guardado.
- **Regla para los oyentes entre módulos** (la que pidió la coordinación): todo oyente es idempotente
  y, o lo que necesita se reconstruye preguntándole al dueño, o se acepta la pérdida y se dice cuál.
  En la campana se acepta la pérdida: un aviso perdido no se reconstruye (no hay outbox entre
  módulos, `PLAN.md` §5) y la tabla de oyentes de abajo dice qué se pierde en cada caso. La
  idempotencia la da la base: único `(recipient_id, kind, reference_id)`.
- **El correo sale por una bandeja de salida en `platform`.** Es el único outbox que deja el plan, y
  lo usa todo el que manda correo (hoy `identity`). Vive en `platform` porque es infraestructura que
  cada servicio viejo reescribió (`PLAN.md` §5, fila `platform`) y porque `MailSender` ya está ahí
  (`PLAN.md` §10, "Correo antes de `notifications`"); lo hace esta spec porque el envío directo
  dejó el reintento para `notifications` (`SmtpMailSender.java:19`).
- **Sin tiempo real en el núcleo.** El front pide el contador cada tanto (lo decide la etapa 6; el
  chat viejo ya preguntaba cada 30 s sin conexión en vivo: `fe/features/chat/data-access/chat-unread-polling.service.ts:8`).
  SSE llega con `notifications-tiempo-real`.
- Aislamiento por `@TenantId` en la tabla de avisos.

## Contratos

### API (`/api/v1/notifications`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /notifications?unreadOnly=&page=&size=` | `@Authenticated` | — | 200 `PageResponse<NotificationResponse>`, del más nuevo al más viejo |
| `GET /notifications/unread-count` | `@Authenticated` | — | 200 `{count}` |
| `POST /notifications/{id}/read` | `@Authenticated` | — | 200 `NotificationResponse`; 404 si no es de quien pide |
| `POST /notifications/read-all` | `@Authenticated` | — | 200 `{updated}` |

- `NotificationResponse`: `{id, kind, category, title, body, link, createdAt, readAt}`. `kind`:
  `CHALLENGE_PUBLISHED`, `ATTEMPT_GRADED`, `ATTEMPT_CORRECTED`, `COINS_GRANTED`, `COINS_REMOVED`, `COINS_GRANT_VOIDED`,
  `COMMUNITY_ANSWER`, `COMMUNITY_COMMENT`, `COMMUNITY_ANSWER_ACCEPTED`, `COMMUNITY_VALIDATED`,
  `COMMUNITY_HIDDEN`, `COMMUNITY_REPORT`, `COMMUNITY_REPORT_RESOLVED`. `category` sale del tipo:
  `CHALLENGES`, `COINS`, `COMMUNITY` (la usan las preferencias, más adelante). `link`: ruta del front
  o `null`.
- `title` y `body` son texto plano: el cliente no los interpreta como HTML ni Markdown.
- Páginas con `Pages` de `platform` (hasta 100 por página).
- *Cambia:* rutas sin el prefijo del gateway; marcar leído era `PATCH /{id}/read`
  (`ntf/notifications/controller/UserNotificationController.java:318`) y pasa a `POST`, como las
  demás acciones del backend nuevo.

Errores: solo los transversales (`VALIDATION_ERROR`, `NOT_FOUND`). Ningún tipo nuevo en
`ProblemType`.

### Lo que usa de otros módulos

- `courses.spi.CohortRoster.validatedStudents` (alumnos de la cohorte), `courses.spi.CohortDirectory.find`
  (nombre de la cohorte) y, nuevo en T1, `courses.spi.CohortMemberships.staff(cohortId)` (el personal
  de la cohorte con su papel).
- `challenges.spi.ChallengeDirectory.find` (título del desafío; `docs/specs/challenges/plan.md`).
- Los eventos de abajo.

T1 suma a `courses.spi` (lo necesitan esta spec y `chat`):

```java
public interface CohortMemberships {
    // … lo que ya tiene
    /** El personal con papel en la cohorte, con su papel. Vacío si no es de la organización del hilo. */
    List<StaffMember> staff(UUID cohortId);
    /** Las cohortes que la cuenta cursa: inscripción validada y sin retirar, de cualquier estado. */
    Set<UUID> cohortsWhereStudent(UUID accountId);
}
public record StaffMember(UUID accountId, StaffRole role) {}
```

### Eventos que escucha

Todos con `@TransactionalEventListener(AFTER_COMMIT)`, transacción nueva, en la organización del
evento. "Si falla" vale para cualquier excepción del oyente (un `spi` que lanza, la base caída): el
pedido que publicó no se entera y el aviso no se crea.

| Evento | Qué hace | Referencia (único con el destinatario) | Si falla |
|---|---|---|---|
| `challenges.spi.event.ChallengePublished` | Pide el título a `ChallengeDirectory` y el nombre a `CohortDirectory`; un aviso `CHALLENGE_PUBLISHED` por cada alumno de `CohortRoster.validatedStudents`, enlace al desafío | `challengeId` | Ningún alumno recibe el aviso (es una transacción para todos). Se pierde: el desafío sigue visible en su pantalla |
| `challenges.spi.event.AttemptGraded` | Aviso `ATTEMPT_GRADED` al `studentId` con el número de intento y el título, sin la nota; enlace al intento | `attemptId` | Se pierde el aviso; la nota está en la pantalla del intento |
| `challenges.spi.event.AttemptCorrected` | Aviso `ATTEMPT_CORRECTED` al `studentId` con el título, sin las notas, el motivo ni quién; enlace al intento. Un aviso por cambio (`challenges-notas`, `PLAN.md` §11 n.º 752 y 753) | `revisionId` | Se pierde el aviso, sin reintento; el cambio queda en el historial del intento |
| `economy.spi.event.CoinsMoved` (solo `MANUAL_GRANT_CREDIT`, `MANUAL_GRANT_DEBIT`, `REVERSAL`) | Aviso `COINS_GRANTED`, `COINS_REMOVED` o `COINS_GRANT_VOIDED` al `studentId` con el monto y la cohorte; enlace a la cuenta. Los otros tipos se ignoran | `entryId` | Se pierde el aviso; el movimiento está en la cuenta |
| `community.spi.event.AnswerPosted` | Aviso `COMMUNITY_ANSWER` al autor de la publicación, salvo que sea quien respondió | `answerId` | Se pierde el aviso |
| `community.spi.event.CommentPosted` | Aviso `COMMUNITY_COMMENT` al autor de lo comentado, salvo que sea quien comentó | `commentId` | Se pierde el aviso |
| `community.spi.event.AnswerAccepted` | Aviso `COMMUNITY_ANSWER_ACCEPTED` al autor de la respuesta | `answerId` | Se pierde el aviso. Si se acepta, se quita y se vuelve a aceptar, el segundo no da aviso (mismo `answerId`) |
| `community.spi.event.ContentValidated` | Aviso `COMMUNITY_VALIDATED` al autor | `contentId` | Se pierde el aviso |
| `community.spi.event.ContentHidden` | Aviso `COMMUNITY_HIDDEN` al autor, con el motivo (cortado) | `moderationActionId` | Se pierde el aviso; el autor sigue viendo su contenido marcado como oculto |
| `community.spi.event.ReportCreated` | Aviso `COMMUNITY_REPORT` a cada cuenta de `CohortMemberships.staff` con papel `GESTOR` o `PROFESSOR`; enlace a los reportes de la cohorte | `reportId` | Se pierde el aviso; el reporte está en la lista de pendientes |
| `community.spi.event.ReportResolved` | Aviso `COMMUNITY_REPORT_RESOLVED` a quien reportó | `reportId` | Se pierde el aviso |

Los eventos de `community` los define `docs/specs/community/plan.md`.

### Eventos que no escucha (y por qué)

| Evento | Por qué no |
|---|---|
| `courses` (`CohortActivated`, `CohortArchived`, `StudentEnrolled`, `StudentUnenrolled`, `ProfessorAssigned`, `ProfessorUnassigned`) | El viejo no avisaba nada del ciclo de vida de los cursos: de esos tipos solo aceptaba `COURSE_COHORT_ACTIVATED` (`ntf/notifications/listener/SystemEventsListener.java:89`), y la inscripción pendiente se publicaba sin oyente (`services/course/.../enrollment/EnrollmentRequestPendingDispatcher.java:16`). Va a `notifications-cursos-y-mercado`. *Corrección de la revisión:* `course` sí ponía en la campana la alerta de ausencias, en la fila siguiente |
| Alerta de ausencias (`STUDENT_ABSENCE_ALERT`; `docs/remaster/auditoria-kafka.md`, fila C12a) | El viejo la ponía en la campana: la publicaba `course` (`services/course/src/main/java/ar/edu/utn/frc/tup/p4/services/attendance/StudentAbsenceAlertDispatcher.java:49`) y la aceptaba `ntf/notifications/listener/SystemEventsListener.java:54`. En el nuevo no hay asistencia: llega con `courses-asistencia` (`docs/specs/courses/spec.md:43-44`), que publicará su evento, y la campana suma su aviso entonces. Hasta ahí, no hay aviso |
| Corrección manual por vencer, pasada a la IA o sin sugerencia; pedido de revisión de integridad; repetición práctica terminada (`MANUAL_CORRECTION_DUE_SOON`, `MANUAL_CORRECTION_HANDED_TO_AI`, `MANUAL_CORRECTION_WITHOUT_SUGGESTION`, `INTEGRITY_REVIEW_REQUESTED`, `PRACTICAL_RETEST_FINISHED`; `auditoria-kafka.md`, fila H10b) | El viejo los ponía en la campana (`ntf/notifications/listener/SystemEventsListener.java:51-53`, `:55` y `:72`). En el nuevo, `theoretical` y `practical` no publican esos eventos (`auditoria-kafka.md`, fila «H10a, H10b» de los huecos). **Sin spec que los traiga: decisión del dueño** (ver el informe de la revisión); hasta entonces, no hay aviso |
| Percentil del ranking alcanzado, datos académicos por vencer y vencimiento a 5 años (`RANKING_PERCENTILE_REACHED`, `ACADEMIC_DATA_EXPIRING`, `VENCIMIENTO_5A_CONSERVACION`) | El viejo los aceptaba (`ntf/notifications/listener/SystemEventsListener.java:71`, `:43` y `:48`), pero ningún otro servicio viejo los publicaba (`grep -rln <tipo> services --include=*.java`, sin `services/notifications` ni tests, no da nada; medido el 2026-12-21). Desaparecen |
| Avisos de `backoffice`: exportación lista, alumno en riesgo alto, aviso manual a un alumno, datos por vencer y preaviso de conservación (`EXPORT_READY`, `STUDENT_AT_HIGH_RISK`, `MANUAL_STUDENT_NOTICE_REQUESTED`, `DATA_RETENTION_EXPIRING`, `PREAVISO_90D_CONSERVACION`; `auditoria-kafka.md`, fila B1) | El viejo los ponía en la campana (`ntf/notifications/listener/SystemEventsListener.java:44-47` y `:50`). Son de `reporting`: llegan con `reporting-avisos` (`docs/specs/reporting/spec.md:42-43`, "cuando exista `notifications`"), que publicará sus eventos. Hasta ahí, no hay aviso |
| Clave cambiada (`PASSWORD_CHANGED`; `auditoria-kafka.md`, fila U2) | El viejo ponía un aviso de seguridad en la campana (`ntf/notifications/listener/UserLifecycleEventsListener.java:268`, `processPasswordChangedEnvelope` en `:364`). En el nuevo el aviso es un correo que manda `identity` al cambiar la clave (`backend/.../identity/application/PasswordService.java:126` y `:145`, `IdentityMails.passwordChanged`), que pasa por la bandeja de esta spec. No se suma a la campana: **decisión del dueño** si además lo quiere ahí |
| Dar de baja una cohorte (no hay evento; `PLAN.md` §11 n.º 65) | No hace falta: los avisos ya creados siguen siendo de su destinatario, y el enlace a una cohorte dada de baja responde 404 en su módulo. El viejo no avisaba al darla de baja: solo apagaba el bienestar y el chat (`ntf/bienestar/listener/WellbeingCoursesListener.java:53-55`, `ntf/chat/course/listener/CourseLifecycleEventListener.java:229`). Ver `docs/specs/chat/plan.md` para el chat |
| `economy` `LivesMoved`, `LivesExhausted`; `CoinsMoved` de compra o de premio | Las vidas no avisaban en el viejo (solo las usaba el bienestar: `ntf/bienestar/listener/WellbeingAccountingListener.java:45-51`). La compra la hace el alumno; el premio ya avisa con `AttemptGraded` |
| `challenges` `ChallengeArchived`, `ChallengeResultChanged` | El viejo ignoraba a propósito las correcciones y los cambios de estado (`ntf/notifications/service/NotificationService.java:58-59`) |
| `market` `PurchaseConfirmed` | El viejo no avisaba compras (`ntf/notifications/listener/MarketEventsListener.java:85-90`): la hace el alumno y ve la respuesta |
| Chat | `chat` no publica eventos: lleva su propio contador de no leídos (`docs/specs/chat/plan.md`) |

### Bandeja de salida del correo (en `platform`, T2)

`platform.spi.mail.MailSender` y `Mail` no cambian de forma; cambia la implementación.

- `platform/infrastructure/mail/OutboxMailSender implements MailSender`. `send(mail)` guarda una fila
  en `platform_mail_outbox` con `expires_at = ahora + 15 min`. Si hay una transacción, en esa
  transacción, y registra un `afterCommit` que pide el envío inmediato; sin transacción, guarda en una
  propia y pide el envío.
- `MailTransport` (público en `platform.infrastructure.mail`): `void deliver(Mail mail)`. La
  implementación SMTP es lo que hoy hace `SmtpMailSender` sin el hilo propio; en los tests la
  implementa `testsupport/SentMails`.
- **Tomar un correo** (el envío inmediato y la tarea de reintentos usan el mismo método): en una
  transacción corta, `SELECT … FOR UPDATE SKIP LOCKED` de las filas con `next_attempt_at <= ahora`
  (por JPA, `@Lock(PESSIMISTIC_WRITE)` con `jakarta.persistence.lock.timeout = -2`; no SQL nativo),
  y a cada una `attempts + 1` y `next_attempt_at = ahora + 60 s` (la reserva). La hora se toma
  después del bloqueo. Fuera de la transacción, `MailTransport.deliver`. Si sale, se borra la fila.
  Si no, `next_attempt_at = ahora + espera(attempts)` (10 s, 30 s, 1 min, 2 min, 4 min, 8 min); si
  eso pasa `expires_at`, el reintento va a `expires_at`: es el último. Si el último falla, se borra y se
  anota en el log sin dirección ni cuerpo. Con el servidor caído, los intentos van a los 0 s, 10 s, 40 s,
  1:40, 3:40, 7:40 y 15:00 de creado. Un correo que se toma vencido sin que sea su último intento, o su
  último intento con más de un minuto de demora (la aplicación estuvo parada), se borra sin mandarlo.
  *Corrección de la revisión* (2026-12-21): antes, el reintento que pasaba `expires_at` descartaba el
  correo en ese momento, a los 7 min 40 s, y no a los 15 que pide la spec.
- **Tarea de reintentos:** `@Scheduled(fixedDelay = 10 s)`, de a 20 filas. Sin ShedLock: una sola
  instancia (`PLAN.md` §11 n.º 18 y 38).
- El envío inmediato corre en un `Executor` (hilos virtuales, como hoy). En los tests es sincrónico
  (un `@Bean` de `PostgresTestConfiguration`), así `SentMails` tiene el correo cuando vuelve el
  pedido y los tests de `identity` no cambian.

### Datos

`notifications_notification` (por organización, `@TenantId`):

- id, organization_id, recipient_id, kind `varchar(40)`, reference_id `uuid`, cohort_id (nulo), title
  `varchar(120)`, body `varchar(500)`, link `varchar(300)` (nulo), created_at, read_at (nulo).
- Único `(recipient_id, kind, reference_id)`. Índice `(recipient_id, created_at DESC)` y uno parcial
  `(recipient_id) WHERE read_at IS NULL` para el contador.

`platform_mail_outbox` (`@GlobalEntity`: es un correo en tránsito, no un dato de la organización):

- id, recipient `varchar(320)`, subject `varchar(200)`, body `text`, created_at, expires_at, attempts
  `int`, next_attempt_at. Índice `(next_attempt_at)`.

Topes contra lo que entra (`AGENTS.md` n.º 8): título y cuerpo los arma `NotificationTexts` y los
corta para que entren (con un test en el largo máximo de cada dato que entra: título de desafío,
nombre de cohorte, título de publicación de 255, motivo de 500). El enlace sale de ids: su largo es
fijo. `Mail` rechaza (`IllegalArgumentException`, error de programación) un destinatario de más de
320 o un asunto de más de 200.

## Qué se toca

| Parte | Cambio |
|---|---|
| `courses.spi`, `courses.application`, `courses.domain.port` | T1: `staff` y `cohortsWhereStudent` (solo lectura) |
| `platform.infrastructure.mail` | T2: `OutboxMailSender`, `MailTransport`, la tarea de reintentos; sale `SmtpMailSender` como `MailSender` |
| `db/migration/platform` | T2: `platform_mail_outbox` |
| `testsupport/SentMails.java`, `PostgresTestConfiguration.java` | T2: `SentMails` pasa a ser el transporte; el `Executor` sincrónico. T5: registrar las sondas de prueba de `notifications` |
| `notifications` (las cinco capas) | T3 a T6 |
| `db/migration/notifications` | T3: una migración |
| `docs/mapa-funcionalidades` | T7: campana; correo (en la de segundo factor y clave, una línea) |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 4 | `CampanaIT`; `PagesTest` ya cubre el tope |
| 5 | `RetencionCampanaIT` (llama a la tarea con un `Clock` del test) y un test que lee el `@Scheduled` de la tarea |
| 6 a 8 | `AvisosDesafiosYMonedasIT`: publica los eventos reales desde una transacción de prueba (como `courses` con su oyente anidado) con datos sembrados por los `spi` de prueba |
| 9, 10 | `AvisosComunidadIT`, con los eventos de `community.spi.event` |
| 11, 13 | `AvisosIT` (publicar dos veces; publicar y deshacer) |
| 12 | `AvisosIT`: un `ChallengeDirectory` de prueba que lanza; el pedido que publica responde igual y el log tiene la línea |
| 14, 15 | `NotificationTextsTest` y `NotificationLinksTest` (unitarios, en el borde), y una vuelta en `AvisosIT` |
| 16 a 19 | `BandejaCorreoIT` con un `SentMails` programable (falla n veces); la carrera del 19 con dos hilos y un `CountDownLatch`; el 18 con `Clock` |
| 20 | Los IT de `identity` sin cambios en lo que comprueban |
| 21 | `AislamientoCampanaIT` con dos organizaciones |

## Riesgos

- **El oyente corre en el hilo del pedido.** `AFTER_COMMIT` es sincrónico: el docente que publica un
  desafío espera que se escriban los avisos de toda la cohorte antes de recibir su respuesta.
  **Medido en T5** (2026-12-21, base de prueba en memoria, una cohorte de 499 alumnos validados, publicar el
  evento en una transacción de prueba, tres veces seguidas): **211, 124 y 73 ms** (la primera, en frío) con la
  inserción en tandas de 500, contra 453, 345 y 321 ms con el tamaño de tanda en 1. Pasa de largo el tope de
  300 ms solo sin tandas; el oyente se queda en el hilo del pedido. El tamaño de tanda se fija en la sesión
  de la transacción (`NotificationWriter`, `Session.setJdbcBatchSize`) y no con `hibernate.jdbc.batch_size`:
  esa propiedad es de toda la aplicación y T5 no puede tocar `application.yml`. La medición no es un test de la
  suite (sembrar 500 cuentas lo haría lento): la hizo un test temporal, y la rotura que lo prueba es
  `NotificationWriter.BATCH = 1`.
- **`TenantScope` en el oyente.** La transacción del pedido sigue enganchada al hilo durante
  `AFTER_COMMIT`; `TenantScope.call` lanza si cambia de organización con una transacción abierta.
  El oyente usa la organización del evento, que es la misma del pedido, y abre su transacción
  después (`docs/specs/economy/plan.md`, "Riesgos", vio lo mismo).
- **Que una excepción del oyente llegue al pedido.** Lo que se pensó (que Spring propaga a quien publicó la
  excepción de un oyente `AFTER_COMMIT`) **no es lo que pasa en esta versión**: los oyentes `AFTER_COMMIT` corren
  como `afterCompletion` y el marco aísla y registra la excepción
  (`TransactionSynchronization.afterCompletion threw exception`), de modo que el pedido responde igual aunque el
  oyente lance (comprobado en T5: con la excepción saliendo del oyente, el criterio 12 sigue pasando salvo por
  esa línea del log). Igual el oyente atrapa todo: así el log lleva una sola línea con el tipo de evento, los ids
  y la clase del error, y no el mensaje ni la traza, que pueden traer texto de un usuario (`EventScope`). El
  criterio 12 lo comprueba con un oyente que falla de verdad: exige que la línea del marco no esté y que el log
  no traiga el mensaje del error ni su traza (`AvisosIT`). *Corrección de la revisión* (2026-12-21): hasta
  entonces `EventScope` escribía la excepción entera.
- **Lo que escribe Hibernate cuando dos publicaciones chocan contra el único** (pendiente del dueño). Cuando dos
  oyentes escriben a la vez los avisos del mismo hecho, el segundo choca contra
  `notifications_notification_reference_key` dentro de la inserción en tandas. pgjdbc arma el mensaje de
  `BatchUpdateException` con la sentencia y sus valores ("Batch entry 0 insert into notifications_notification
  … values (('Se publicó el desafío «…» en ….'), …)"): título y cuerpo del aviso, con el nombre de la cohorte y
  el título del desafío o de la publicación. Hibernate lo registra en WARN (`org.hibernate.orm.jdbc.error`), por
  defecto, en la app y en los tests: no lo enciende ninguna configuración de log. `Inbox` atrapa el error y
  rehace la transacción, así que el aviso se escribe bien. **Pasa solo en esa carrera**: en el camino normal
  (el mismo evento repetido de a uno) `Inbox` saltea a quien ya tiene el aviso antes de insertar y no hay error
  (`AvisosIT.el_mismo_evento_publicado_dos_veces_…` lo comprueba); en la corrida de `notifications` la línea
  aparece solo en `AvisosIT.dos_publicaciones_a_la_vez_…`. Lo que lo quita vale para toda la aplicación
  (`logServerErrorDetail=false` en el driver, o bajar el nivel de ese logger), así que lo decide el dueño.
- **El correo guarda el cuerpo en claro mientras no sale.** Los correos de `identity` llevan el
  código del segundo factor y el enlace para cambiar la clave, y `PLAN.md` §11 n.º 17 eligió que un
  volcado de la base no sirva para entrar. Un correo que salió se borra en el acto, y uno que no sale
  vive como mucho 15 minutos, que es lo que dura su contenido. Un volcado tomado en esa ventana con
  el servidor de correo caído sí ve códigos vigentes.
- **Un correo puede salir dos veces** si la aplicación se cae entre el envío y el borrado: la
  entrega es "al menos una vez", como cualquier outbox.
- **Cambiar `platform` corre el gate completo** y toca a `identity`. Por eso T2 va sola, con los
  tests de `identity` como prueba de que nada cambió para ella.
- **Avisos a cohortes grandes.** Un desafío publicado en una cohorte de 2.000 alumnos son 2.000
  filas. No hay tope (la lista la da `courses`, no un pedido de afuera); se mide con la del riesgo
  de arriba.

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El núcleo de `notifications` es la campana, diez avisos y la bandeja del correo; preferencias, tiempo real, correos con diseño y los avisos de cursos y mercado van en specs siguientes | Es lo mínimo que usa alguien en la ola B; cada spec siguiente depende de algo que no está (preferencias de `identity`, plantillas, eventos de la ola C) | Migrar `ntf/notifications/` entero |
| **Sin tiempo real en el núcleo**: el front pide `unread-count` cada tanto; SSE llega con `notifications-tiempo-real` | Es lo más simple que cubre el uso (enterarse de un aviso con un minuto de demora no rompe nada), no necesita Redis ni conexiones abiertas, y el viejo ya caía a preguntar sin conexión en vivo (`fe/features/chat/data-access/chat-unread-polling.service.ts:8`). El viejo tenía SSE (`ntf/notifications/controller/UserNotificationController.java:294`), que el front usaba (`fe/core/realtime/notification-stream.service.ts:98`), y un WebSocket que no usaba | SSE en el núcleo, con su registro de conexiones y su reparto entre instancias |
| Una sola tabla de avisos | El viejo escribía cada aviso en dos tablas y el front leía una (`ntf/notifications/service/NotificationService.java:236`, `InAppChannel.java:123`) | Conservar las dos |
| El texto de cada aviso está en el código; desaparecen el catálogo de disparadores y el de plantillas administrables | Eran permisos de la cuenta de plataforma (`reg:448`, `:455`), que todavía no existe; con la lista en el código el tipo de aviso es una regla que se prueba | Migrar los dos catálogos con su pantalla |
| El enlace del aviso sale de una lista cerrada de destinos armados con ids; nunca se copia uno del evento | Es la regla de seguridad del aviso en un solo punto, con la lista de lo permitido (`AGENTS.md` n.º 7). El viejo copiaba `target_url` del evento y lo limpiaba (`InAppChannel.java:133-140`) | Guardar una URL y validarla |
| Título y cuerpo son texto plano y se guardan sin escapar | El front los interpola; el viejo escapaba como HTML y el front mostraba las entidades (`NotificationTemplateEngine.java:192-197`) | Escapar al guardar, como el viejo |
| Título de hasta 120 y cuerpo de hasta 500, cortados con "…" por `NotificationTexts` | El viejo cortaba en 100 y 512 (`UserNotification.java:90`, `:100`); 120 deja entrar el nombre de la cohorte casi siempre | 100 y 512, como el viejo |
| Los oyentes **aceptan la pérdida** del aviso si fallan, y la tabla de oyentes dice cuál se pierde en cada caso; son idempotentes por `(recipient_id, kind, reference_id)` | Un aviso no se puede reconstruir preguntando al dueño sin recorrer todo lo que pasó; el hecho siempre queda visible en la pantalla de su módulo. Es la regla general propuesta por la coordinación, en su rama "se acepta la pérdida" | Una cola de eventos en PostgreSQL entre módulos; reintentos propios |
| Un oyente **nunca lanza**: atrapa todo y deja una línea en el log | Un aviso no puede convertir en error un pedido que ya se guardó | Dejar que la excepción llegue a quien publicó |
| El aviso del intento corregido **no lleva la nota** | La nota se ve en la pantalla del intento con las reglas de `challenges`; así la campana no tiene que saber qué puede ver el alumno | Poner la nota en el aviso |
| No se escucha ningún evento de `courses` ni `PurchaseConfirmed` | El viejo no avisaba nada del ciclo de vida de los cursos (`SystemEventsListener.java:89`) ni de compras (`MarketEventsListener.java:85-90`). Sí ponía en la campana la alerta de ausencias de `course` (`SystemEventsListener.java:54`), que llega con `courses-asistencia`; ver "Eventos que no escucha" | Avisar la inscripción aprobada y la compra |
| **Dar de baja una cohorte no necesita evento** para `notifications` (`PLAN.md` §11 n.º 65) | Ningún aviso depende de que la cohorte siga existiendo, y el enlace responde 404 en su módulo. El viejo no avisaba nada al darla de baja | Sumar `CohortDeactivated` a `courses` |
| `courses.spi` suma `CohortMemberships.staff(cohortId)` y `cohortsWhereStudent(accountId)` en una tarea de esta spec (T1) | Lo necesitan `notifications` (avisar al personal) y `chat` (sala de la cohorte, mis salas); `courses.spi` no tenía cómo listar el personal ni las cohortes de un alumno | Que `community` mande la lista de destinatarios en cada evento; una tarea en cada spec que toque el mismo archivo |
| La bandeja del correo vive en `platform` (`platform_mail_outbox`) y la usa todo `MailSender` | Es infraestructura que cada servicio viejo reescribió (los seis outbox, `PLAN.md` §5) y `MailSender` ya está en `platform`; así `identity` no cambia | Ponerla en `notifications` y mover ahí el SMTP (`SmtpMailSender.java:19-20` decía que "lo resuelve el módulo de notificaciones") |
| Un correo vive en la bandeja **como mucho 15 minutos** y se borra al salir | Lo que más dura de su contenido son 15 minutos (`OneTimeToken.java:26`); así un volcado de la base casi nunca ve un código vigente (`PLAN.md` §11 n.º 17) | Reintentar por horas, como los tópicos de reintento del viejo (`ntf-res/application.yml:155-166`) |
| Dos envíos no toman el mismo correo: `FOR UPDATE SKIP LOCKED` y una reserva de 60 s | El envío inmediato y la tarea de reintentos corren a la vez (`AGENTS.md` n.º 10) | Confiar en que no se crucen |
| Sin bitácora de correos | El log no guarda direcciones (`SmtpMailSender.java:50-51`); la bitácora del viejo las guardaba 30 días (`ntf-mig/V2__mailing.sql:4`, `ntf/notifications/channels/mail/retention/MailLogPurgeJob.java:24`) | Migrar `mail_log` |
| La retención de la campana borra los leídos con más de 90 días, todos los días a las 4:00, como constantes | Son los valores del viejo (`NotificationRetentionProperties.java:14-18`, `UserNotificationRetentionJob.java:68`); como la n.º 14 | Propiedades de configuración |
| Los avisos de la campana no salen por correo | El viejo no mandaba ningún aviso de la campana por correo: el correo era solo transaccional (`ntf-res/application.yml:167-278`) y el canal correo de las preferencias nunca se consultaba | Mandar por correo los avisos de cierta categoría |

## Diferencias con lo planeado, anotadas al implementar (T1 a T7)

| Qué | Plan | Qué se hizo y por qué |
|---|---|---|
| Entity de la bandeja | T2 solo tocaba `platform/infrastructure/mail` | Un archivo en `platform.domain` (`MailOutboxEntry`, `@GlobalEntity`, tabla `platform_mail_outbox`): `CodingConventionsTest` pide las entities en `domain`. Lo autorizó la coordinación |
| `SmtpMailSenderTest` | "se reemplaza por los tests nuevos" | No se borró (`AGENTS.md` n.º 13): volvió como `SmtpMailSenderIT` con las mismas comprobaciones (el log del fallo no trae la dirección ni el código) sobre `OutboxMailSender` + `MailDispatcher` + `SmtpMailTransport`. Para que valga lo mismo, el log del intento fallido dice el asunto entre comillas, como el de `SmtpMailSender` |
| Topes de `Mail` | destinatario 320 y asunto 200 | Además el texto, hasta 20.000 (`AGENTS.md` n.º 8: la columna `body` lo acota con un `CHECK`); cuenta caracteres, no unidades UTF-16 |
| Tamaño de tanda de los avisos | `hibernate.jdbc.batch_size` | `Session.setJdbcBatchSize(500)` en `NotificationWriter`: ver "Riesgos" |
| Quién escribe | `Inbox` | `Inbox` es el único que arma el aviso y decide qué se escribe; el `INSERT` en tandas lo hace `NotificationWrites` (puerto de `domain/port`, implementado por `NotificationWriter`, un `@Repository` para que un único violado salga como `DataIntegrityViolationException`) |
| Oyentes | uno por evento | `infrastructure/ChallengeEvents`, `CoinEvents` y `CommunityEvents` (el oyente: `EventScope` pone la organización del evento y atrapa todo) llaman a `application/ChallengeNotices`, `CoinNotices` y `CommunityNotices` (preguntan a los `spi` en una transacción de solo lectura nueva, `FreshReads`, y arman los pedidos a `Inbox`) |
| Dos publicaciones a la vez del mismo evento | "la idempotencia la da la base" | Además de saltear a quien ya tiene el aviso, `Inbox` rehace (hasta 3 veces) la transacción entera si una publicación concurrente le ganó de mano contra el único (`notifications_notification_reference_key`) |
| Título de desafío de 200 | el criterio 14 lo pide | `challenges` admite hasta 100 (`ChallengeSettings.MAX_TITLE`, `ChallengeSettings.java:30`) y `courses` mide el nombre de la cohorte en unidades UTF-16 (`courses/domain/Texts.java:27`: 200 emojis no entran, 100 sí). Los 200 de `AvisosIT` entran por un `ChallengeDirectory` de prueba; el borde real de cada dato lo prueba `NotificationTextsTest` |
| Cuerpo cortado en el criterio 14 | "título y cuerpo cortados con …" | Con un título y un nombre de 200, el cuerpo («Se publicó el desafío «…» en ….») mide unos 430 y **entra entero**: lo que se corta es el título. El cuerpo se corta cuando los datos pasan de 500 (un motivo de 500 en un contenido oculto; `NotificationTextsTest`) |
| Las monedas con decimales | no dice | `NotificationTexts.coins` muestra el monto con punto decimal y solo si lo tiene («5.5 monedas»); no hay formato por idioma todavía |
| Evento de otra organización | no dice | Un evento cuya organización no es la del hilo que lo publica no deja avisos (`TenantScope` no cambia de organización dentro de una transacción): queda la línea del log, `AislamientoCampanaIT` |

Eventos y flags del viejo que esta spec deja afuera, con su destino ya escrito arriba y en `docs/remaster/auditoria-kafka.md`
y `auditoria-flags.md`: términos legales (`NTF-3`), bienestar (`NTF-1`, `NTF-2`), chat (`NTF-6` a `NTF-8`), avisos de
mercado (subastas y metas: `ntf/notifications/listener/MarketEventsListener.java:233`), de cursos y de la IA. Telegram
(`NTF-5`), el reparto por Redis (`NTF-9`) y el perfil `kafka` (`NTF-10`) desaparecen. La fila `NTF-4` de
`auditoria-flags.md` cita `SmtpMailSender`, que ya no existe: el transporte es `SmtpMailTransport` (esa auditoría
no es de esta tarea y no se tocó).

## Huecos del plan

1. **`PLAN.md` dice dos cosas distintas sobre quién manda el correo.** §10 pone el puerto en
   `platform` ("que `identity` usa directo y `notifications` usa después") y `SmtpMailSender.java:19-20`
   dice que el reintento "lo resuelve el módulo de notificaciones". Esta spec deja la bandeja en
   `platform` (decisión de arriba); conviene que §5 lo diga.
2. **No hay regla general para los oyentes entre módulos.** `docs/specs/economy/plan.md` ("Huecos",
   n.º 1) la pidió; esta spec la aplica: "todo oyente entre módulos es idempotente y, o lo que
   necesita se reconstruye preguntando al dueño, o la spec dice qué se pierde". Conviene que §5 la
   tenga.
3. **El bienestar no tiene dueño.** `PLAN.md` §5 manda `notifications` a `notifications` y `chat`,
   pero el proceso viejo tenía una tercera aplicación: un estado por alumno y curso (triste, neutro,
   feliz) con cuatro componentes, 11 tablas y ocho tareas programadas (`ntf/bienestar/`,
   `ntf-mig/V70__create_wellbeing.sql`), que en producción corría sin tres de sus componentes
   (`ntf-res/application-prod.properties:48`). Se parece al
   riesgo que ya calcula `reporting`; se propone una spec de `reporting` en la ola C, cuando existan
   XP (`roadmap`) y notas de la IA (`ai`).
4. **La gobernanza de la IA y la calibración** (`ntf/notifications/iagovernance/`,
   `ntf/notifications/calibration/`, `ntf/notifications/evaluationreview/`) avisaban al docente
   desde `notifications`. Son de `ai` (ola C): ahí van sus eventos, y la campana suma sus avisos.
5. **Los avisos por cambio de términos legales** (`ntf/notifications/terms/`) esperan la spec de
   términos de `identity` (`PLAN.md` §10, "se deciden en su spec").
6. **Telegram y Discord** no tienen dueño en el plan. Esta spec los da por desaparecidos (estaban
   apagados por defecto: `ntf-res/application.yml:281-292`).
7. **`reporting` y `notifications` escuchan los mismos eventos de `challenges`.** Si los dos crecen,
   conviene un solo lugar que diga qué eventos hay y quién los escucha (hoy está repartido en cada
   `plan.md`).
