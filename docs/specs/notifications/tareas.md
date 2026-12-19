# Tareas: la campana y la bandeja de salida del correo

Identificador para el gate: `notifications/T<n>`. T1, T2 y T3 no dependen entre sí y pueden ir en
paralelo. De T4 en adelante van de a una: comparten `notifications/application` y
`notifications/api`.

Dependencias con otras specs:

- `chat/T3` espera a T1 de esta spec (`staff` y `cohortsWhereStudent` en `courses.spi`).
- T5 espera a `challenges/T3` (`ChallengePublished`, `ChallengeDirectory`), `challenges/T4`
  (`AttemptGraded`) y `economy/T4` (`CoinsMoved`). Si alguna no está, T5 escribe primero el oyente
  que tenga su evento y anota en este archivo cuál falta.
- T6 espera a `community/T4` (`AnswerPosted`, `CommentPosted`, `AnswerAccepted`) y `community/T5`
  (`ContentValidated`, `ContentHidden`, `ReportCreated`, `ReportResolved`).
- `testsupport/PostgresTestConfiguration.java` lo tocan varias specs de la ola B: cada tarea solo suma
  un `@Bean` y no cambia los que ya están.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — `courses.spi`: personal de una cohorte y cohortes de un alumno

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/courses/spi/CohortMemberships.java`, `courses/spi/StaffMember.java`
  (nuevo), la implementación de `CohortMemberships` en `courses/application`, consultas de solo
  lectura en `courses/domain/port` y `courses/infrastructure` (`AGENTS.md` n.º 2),
  `backend/src/test/**/courses/CursosSpiIT.java`
- **No puede tocar:** el resto de `courses`, `notifications`, `chat`,
  `testsupport/PostgresTestConfiguration.java` (lo toca T2)
- **Qué hacer:** `CohortMemberships.staff(cohortId)` y `cohortsWhereStudent(accountId)` del plan
  ("Lo que usa de otros módulos"), con su javadoc: qué devuelven con una cohorte dada de baja (nada,
  `PLAN.md` §11 n.º 60), con una archivada (la incluyen) y sin organización en el hilo
  (`IllegalStateException`, como los demás métodos).
- **Listo cuando:** `CursosSpiIT` cubre los dos métodos: el personal con su papel (gestor, docente y
  solo lectura), una cohorte de otra organización da vacío, una dada de baja no aparece, una
  archivada sí; las cohortes del alumno traen solo las validadas sin retirar + gate en verde.
- **Evidencia:** resultado de `CursosSpiIT`; las consultas que suma (una por método, sin una consulta
  por fila: la salida de `spring.jpa.show-sql` en el test); rotura a propósito: devolver también las
  inscripciones pendientes en `cohortsWhereStudent` (el test falla).

## T2 — Bandeja de salida del correo (en `platform`)

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/platform/infrastructure/mail/**`, `platform/spi/mail/Mail.java` (solo
  los topes del constructor), `db/migration/platform` (una migración nueva), `application*.yml`
  (solo las claves del correo que ya existen), `testsupport/SentMails.java`,
  `testsupport/PostgresTestConfiguration.java` (el `Executor` sincrónico y `SentMails` como
  transporte), tests de `platform`
- **No puede tocar:** `identity` (ni su código ni sus tests), `notifications`, `platform/spi/mail/MailSender.java`
- **Qué hacer:** la bandeja del plan ("Bandeja de salida del correo"): `platform_mail_outbox`,
  `OutboxMailSender` como único `MailSender`, `MailTransport` con su implementación SMTP (lo de
  `SmtpMailSender` sin el hilo propio), tomar un correo con `FOR UPDATE SKIP LOCKED` y la reserva de
  60 s, la espera creciente, el descarte a los 15 minutos y la tarea de reintentos cada 10 s.
  `SentMails` pasa a implementar `MailTransport` y se le puede pedir que falle las próximas n
  veces. `SmtpMailSenderTest` se reemplaza por los tests nuevos.
- **Listo cuando:** criterios 16 a 20 + gate en verde (completo: toca `platform`).
- **Evidencia:** resultado de `BandejaCorreoIT`; la salida de la carrera del criterio 19 (un solo
  envío); con la app levantada en `local` y Mailpit apagado, un pedido de código del segundo factor
  (`POST /api/v1/auth/login` de un usuario de prueba con el segundo factor forzado), la fila en
  `platform_mail_outbox` (`psql`, sin copiar el cuerpo a la evidencia), Mailpit prendido y el
  correo que llega en el reintento; la línea del log del descarte sin dirección. Roturas a propósito:
  tomar sin `SKIP LOCKED` ni reserva (el 19 manda dos veces) y no registrar el `afterCommit` (el 16
  manda con la transacción deshecha). `e2e/tests/correo.spec.ts` sigue pasando.

## T3 — Reglas puras de la campana

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/notifications/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `notifications`
- **Qué hacer:** `NotificationKind` (los doce tipos, su categoría y su tipo de enlace),
  `NotificationTexts` (el título y el cuerpo de cada tipo a partir de sus datos; corta cada dato con
  "…" para que el total entre en 120 y 500, contando caracteres y no unidades UTF-16) y
  `NotificationLinks` (una ruta por destino: desafío, intento, cuenta de monedas, publicación,
  reportes de la cohorte; solo acepta ids).
- **Listo cuando:** criterios 14 y 15 en su parte pura (`NotificationTextsTest`,
  `NotificationLinksTest`) + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: título de desafío de 200 y nombre de cohorte de
  200 entran en 120; un título de publicación de 255 y un motivo de 500 entran en 500; lo mismo en
  hangul y con emojis (cuentan como un carácter); `<script>` queda como texto; no hay forma de pasar
  una ruta que no sea de la lista (el tipo no lo permite).

## T4 — Datos y la campana

- **Depende de:** T3
- **Puede tocar:** `backend/**/notifications/**` (menos `domain/rules` y `spi`),
  `db/migration/notifications`, tests de `notifications`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** la migración de `notifications_notification` con su único y sus índices; la entity
  con `@TenantId`; `application/Inbox` (el único que escribe avisos, plan "Enfoque"); los cuatro
  endpoints del plan; la tarea de retención (4:00, leídos de más de 90 días).
- **Listo cuando:** criterios 1 a 5 + gate en verde.
- **Evidencia:** resultado de `CampanaIT` y `RetencionCampanaIT`; con `curl` contra `local`, un aviso
  sembrado con `Inbox` desde un test o desde `psql`: el alumno lo lista, el contador da 1, lo marca
  leído y da 0; otro alumno recibe 404 al marcarlo. Rotura a propósito: filtrar por organización y
  no por destinatario (el criterio 2 falla).

## T5 — Oyentes de `challenges` y `economy`

- **Depende de:** T4, T2 (las dos tocan `PostgresTestConfiguration`), `challenges/T3`,
  `challenges/T4`, `economy/T4`
- **Puede tocar:** `backend/**/notifications/**` (menos `spi`), `testsupport/PostgresTestConfiguration.java`
  (solo para registrar sondas de prueba de `notifications`), tests de `notifications`
- **No puede tocar:** otros módulos
- **Qué hacer:** los oyentes de `ChallengePublished`, `AttemptGraded` y `CoinsMoved` de la tabla del
  plan, con `AFTER_COMMIT`, transacción nueva, la organización del evento y sin lanzar nunca; la
  inserción en lote para una cohorte entera.
- **Listo cuando:** criterios 6 a 8 y 11 a 15 + gate en verde.
- **Evidencia:** resultado de `AvisosDesafiosYMonedasIT` y `AvisosIT`; qué respondió el pedido de
  prueba con el oyente que falla y la línea del log; el tiempo de publicar un desafío en una cohorte
  de 500 alumnos (anotarlo en "Riesgos" del plan). Con `curl` contra `local`: el docente de `demo`
  publica un desafío y el alumno ve el aviso. Roturas a propósito: no saltear al pendiente (el 6
  falla), quitar el único de la base (el 11 falla), dejar que la excepción salga del oyente (el 12
  falla).

## T6 — Oyentes de `community`

- **Depende de:** T5, T1, `community/T4`, `community/T5`
- **Puede tocar:** `backend/**/notifications/**` (menos `spi`), tests de `notifications`
- **No puede tocar:** otros módulos, `testsupport/PostgresTestConfiguration.java`
- **Qué hacer:** los siete oyentes de `community.spi.event` de la tabla del plan; el de
  `ReportCreated` avisa a quien `CohortMemberships.staff` da con papel `GESTOR` o `PROFESSOR`.
- **Listo cuando:** criterios 9 y 10 + gate en verde.
- **Evidencia:** resultado de `AvisosComunidadIT`; con `curl` contra `local`: un alumno responde la
  pregunta de otro y el autor ve el aviso; un alumno reporta y el docente lo ve. Rotura a propósito:
  avisar también a quien se responde a sí mismo (el 9 falla) y avisar al docente de solo lectura
  (el 10 falla).

## T7 — Aislamiento, mapa y cierre

- **Depende de:** T6, T2
- **Puede tocar:** tests de `notifications`, `docs/mapa-funcionalidades` (archivo nuevo `campana.md`,
  su fila en el `README` y una línea sobre la bandeja en `segundo-factor.md` y `clave.md`)
- **No puede tocar:** código de producción (si hace falta, se avisa y se anota acá)
- **Qué hacer:** `AislamientoCampanaIT` con dos organizaciones (criterio 21); la entrada del mapa
  con los diez avisos, qué evento dispara cada uno y cómo se prueba en `local`.
- **Listo cuando:** criterio 21 + todos los anteriores siguen en verde + `git gate` en verde con el
  backend completo.
- **Evidencia:** resultado de `AislamientoCampanaIT`; el tiempo del gate completo y el de
  `./mvnw verify -Dmodulo=notifications`; rotura a propósito: sacar `@TenantId` de la entity (falla
  `DataOwnershipTest` y el 21).
