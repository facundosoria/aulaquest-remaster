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

### Cierre de T1

Estado de cada criterio de "Listo cuando": todos `comprobado`.

| Criterio | Test | Rotura a propósito que ese test atrapa |
|---|---|---|
| El personal con su papel (gestor, docente y solo lectura), en el orden en que se asignaron | `CursosSpiIT.el_personal_da_su_papel_en_la_cohorte_en_una_sola_consulta` | sacar `p.cohort.active = true` de `Cohorts.findStaff` (T1-staff-con-baja): el test falla |
| Cohorte de otra organización o inexistente: vacío; dada de baja: vacío; archivada: sí | el mismo test | el mismo |
| Las cohortes del alumno: solo validadas sin retirar, de cualquier estado (la archivada cuenta); pendiente, rechazada, retirada y dada de baja no | `CursosSpiIT.las_cohortes_del_alumno_son_las_validadas_sin_retirar_en_una_sola_consulta` | devolver las inscripciones pendientes (`EnrollmentStatus.PENDING`, T1-pendientes): el test falla |
| Sin organización en el hilo, `IllegalStateException` | `CursosSpiIT.sin_organizacion_en_el_hilo_el_personal_y_las_cohortes_del_alumno_no_se_consultan` | quitar `requireOrganization()` |
| Una consulta por método | los dos primeros, con `Statistics.getPrepareStatementCount() == 1` | una consulta por cuenta en `staff` (T1-una-consulta-por-cuenta): el test falla |

Las consultas que suma (`spring.jpa.show-sql`, `t1-sql-final.log`): `select cp1_0.account_id,cp1_0.role from courses_cohort_professor cp1_0 join courses_cohort c1_0 on c1_0.id=cp1_0.cohort_id … where … cp1_0.cohort_id=? and c1_0.active=true order by cp1_0.created_at,cp1_0.id` y `select e1_0.cohort_id from courses_enrollment e1_0 where e1_0.organization_id = ? and e1_0.account_id=? and e1_0.active=true and e1_0.status=? and exists(select 1 from courses_cohort c1_0 … c1_0.active=true)`.

Lo que cambió en `CursosSpiIT`: solo se sumaron tres tests, un campo (`EntityManagerFactory`) con su parámetro del constructor, imports y el método privado `archivar`; ninguna comprobación que ya estaba se tocó ni se borró.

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

### Cierre de T2

Ampliación de lo que la tarea podía tocar (la autorizó la coordinación): un archivo de entity en `com.aulaquest.platform.domain` (`MailOutboxEntry`, `@GlobalEntity`, tabla `platform_mail_outbox`); el resto, en `platform/infrastructure/mail`, la migración `V202612211400__platform_bandeja_de_correo.sql`, `Mail` (topes), `MailConfig` (el `Executor`), `testsupport/SentMails` y `PostgresTestConfiguration` (el `Executor` sincrónico).

`SmtpMailSender` y `SmtpMailSenderTest` ya existían: el agente anterior los había borrado. La clase pasó a `SmtpMailTransport` (el envío sin hilo propio) y el test **volvió como `SmtpMailSenderIT`** con las mismas comprobaciones (el log del fallo dice `No se pudo mandar el correo "Tu código"` y la clase del error, no trae la dirección ni el código `048213`), ahora sobre `OutboxMailSender` + `MailDispatcher` + `SmtpMailTransport`. Es `*IT` porque la bandeja necesita la base; se arma el camino a mano (el transporte SMTP no existe como bean en los tests). Para que valga lo mismo, el log del intento fallido empieza con el asunto, como el viejo. Rotura: escribir `failure.getMessage()` en ese log (trae la dirección): el test falla. Anotado en `docs/fallos.md`.

| Criterio | Test (`BandejaCorreoIT` salvo que se diga otro) | Rotura a propósito que lo atrapa |
|---|---|---|
| 16 sale una vez y la tabla queda vacía | `un_correo_pedido_en_una_transaccion_que_se_confirma_sale_una_vez_y_la_tabla_queda_vacia` | no registrar el `afterCommit` (T2-sin-aftercommit): este falla. El test del rollback no lo atrapa solo: el envío corre en otra transacción y no ve la fila sin confirmar, así que no la manda aunque se pida antes |
| 16 con la transacción deshecha no sale | `si_la_transaccion_se_deshace_el_correo_no_sale_ni_queda_en_la_tabla` | guardar el correo fuera de la transacción de quien llama (`REQUIRES_NEW`): queda en la tabla y el test falla |
| 17 falla dos veces y sale a la tercera, con la espera creciente | `un_servidor_que_falla_dos_veces_y_despues_anda_manda_en_el_tercer_intento` | espera fija de 10 s: falla el chequeo de 30 s |
| 18 descarte a los 15 minutos, sin dirección ni cuerpo en el log | `con_el_servidor_caido_se_reintenta_hasta_los_15_minutos_de_creado_y_ahi_se_descarta` (la serie entera con un reloj del test: intentos a los 0 s, 10 s, 40 s, 1:40, 3:40, 7:40 y 15:00, y un microsegundo antes de cada uno no está listo), `si_el_servidor_vuelve_antes_de_los_15_minutos_el_correo_sale_en_el_ultimo_intento` y `con_el_servidor_caido_el_correo_se_descarta_a_los_15_minutos_y_el_log_no_trae_direccion_ni_cuerpo` (el que se toma ya vencido) | el código de antes (descartar cuando el reintento pasa `expires_at`): fallan los dos primeros, el correo se iba a los 7:40 tras 6 intentos (`D:\dev-cache\tmp\corr-notifications\antes.log`); último intento sin la demora máxima (m6) y sin último intento (m7): falla el segundo y los dos, respectivamente; escribir la dirección en `logDiscarded`: fallan los tres. *Corrección de la revisión*, hallazgos 1 y 6: antes la fila decía este criterio con un `expires_at` forzado, y el descarte real era a los 7 min 40 s |
| 19 un solo envío con tres a la vez | `tres_envios_a_la_vez_sobre_el_mismo_correo_lo_mandan_una_sola_vez` (tres hilos y dos `CountDownLatch`) | tomar sin `SKIP LOCKED` ni reserva (T2-sin-skip-locked): manda dos veces y falla *Corrección de la revisión*, hallazgo 2: esa rotura quitaba también la reserva, pero sacando **solo** la reserva (`row.reserve(now, Duration.ZERO)`) este test seguía verde: los tres llegan juntos a la transacción corta de tomar. El cruce real lo cubre `la_tarea_de_reintentos_no_toma_el_correo_que_el_envio_inmediato_esta_mandando` (la tarea corre entera mientras el inmediato está en el servidor): con solo la reserva quitada falla con «la tarea de reintentos tomó el correo que el envío inmediato estaba mandando» (`corr-notifications\m1-sin-reserva.log`) |
| La hora se toma después del bloqueo | `el_reintento_se_agenda_con_la_hora_de_despues_de_esperar_la_fila` | tomar la hora antes de esperar la fila: falla |
| El reintento corre solo | `la_tarea_de_reintentos_esta_programada_cada_10_segundos` | sacar `@Scheduled`: falla |
| Los topes de `Mail` y de las columnas | `MailTest` (5 tests, unitarios) y `BandejaCorreoIT.el_correo_mas_grande_que_admite_mail_entra_en_la_bandeja_y_sale` | subir el tope del asunto a 201: `MailTest` y el IT fallan |
| 20 `identity` sigue andando igual | `SegundoFactorIT`, `ClaveIT` y los demás de `identity`, sin cambios en lo que comprueban (corren en `./mvnw verify`) | — |

Filas que bloquea cada método que escribe (`AGENTS.md` n.º 10):

| Método | Qué hace | Fila que bloquea |
|---|---|---|
| `OutboxMailSender.send` | inserta un correo nuevo | ninguna: es una fila nueva; el envío se pide después del commit |
| `MailDispatcher.process` (`dispatch`, `dispatchDue`) | toma, cuenta el intento y reserva 60 s | las filas listas, `SELECT … FOR UPDATE SKIP LOCKED` (`lockDue`, `lockDueById`); la hora de la reserva se toma después del bloqueo |
| `MailDispatcher.send` (salió) | borra la fila | `findForUpdateById`: la releé esperando a quien la tenga |
| `MailDispatcher.failed` | agenda el reintento o descarta | `findForUpdateById`; la hora y el cálculo de la espera, después del bloqueo |

Evidencia con la app en `local` (segundo factor prendido con `AULAQUEST_IDENTITY_SECONDFACTOR_EMAILENABLED=true`, Mailpit apagado), 2026-12-21: `POST /api/v1/auth/login` de `alumno@demo.test` → 202; en `platform_mail_outbox` una fila con `attempts = 1`, `next_attempt_at` a 8,7 s, vida de 15 min; el log: `No se pudo mandar el correo "Tu código para entrar a AulaQuest" (e2dc9735-…, intento 1): java.net.ConnectException`. Con Mailpit prendido, a los pocos segundos la tabla queda vacía y Mailpit tiene el correo "Tu código para entrar a AulaQuest". Descarte: con Mailpit apagado se pidió otro código y se forzó `expires_at = now()` con `psql`; la tarea lo descartó (`Correo 1188e20d-… descartado sin enviar a los 15 minutos de creado, tras 1 intentos (asunto "Tu código para entrar a AulaQuest").`), la tabla quedó vacía y la dirección aparece **0** veces en el log (`app-final.log`). `e2e/tests/correo.spec.ts`: pasa (`e2e-correo.log`).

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

### Cierre de T3

Criterios 14 y 15 en su parte pura: `comprobado`.

| Qué | Test | Rotura a propósito |
|---|---|---|
| Título de desafío de 200 y nombre de cohorte de 200 entran en 120, cortados con «…» | `NotificationTextsTest.un_titulo_de_desafio_de_200_y_una_cohorte_de_200_entran_en_120_cortados_con_puntos_suspensivos` | contar unidades UTF-16 en vez de caracteres: falla con hangul y emoji |
| Título de publicación de 255 y motivo de 500 entran en 500 | `una_publicacion_de_255_y_un_motivo_de_500_entran_en_500` | cortar en 499: falla |
| Hangul y emojis cuentan como un carácter y no se parten | `hangul_y_emojis_cuentan_como_un_caracter_y_no_se_parten` | `String.length()` en `cut`: falla |
| El borde exacto no se corta y uno más sí | `el_borde_exacto_no_se_corta_y_uno_mas_si` | `<` por `<=`: falla |
| `<script>` queda como texto, sin escapar | `el_html_de_un_dato_queda_como_texto_sin_escapar` | escapar `<` en `data()`: falla |
| El dato más largo de cada aviso entra | `con_el_dato_mas_largo_de_cada_aviso_todo_entra` | subir el fijo de un texto: falla |
| No hay forma de pasar una ruta que no sea de la lista | `NotificationLinksTest.no_hay_forma_de_pasar_un_texto_ni_una_ruta_ajena` (el tipo `LinkTarget` es un `enum` y los métodos solo reciben `UUID`; el test lo comprueba por reflexión) | agregar un método que reciba `String`: falla |
| Los doce tipos con su categoría y su pantalla | `NotificationKindTest` | sacar uno: falla |

Los textos de los ejemplos de la spec (`los_textos_de_los_ejemplos_de_la_spec`) son los de arriba, palabra por palabra.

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

### Cierre de T4

Criterios 1 a 5: `comprobado`. Tests: `CampanaIT` (6), `RetencionCampanaIT` (2), `HoraDespuesDelBloqueoCampanaIT` (3).

| Criterio | Test | Rotura a propósito que lo atrapa (log en `D:\dev-cache\tmp\notifications\roturas\`) |
|---|---|---|
| 1 del más nuevo al más viejo, contador 2 | `CampanaIT.la_campana_da_los_avisos_del_mas_nuevo_al_mas_viejo_y_cuenta_los_que_faltan_leer` | ordenar ascendente (T4-c1-orden-asc): falla |
| 2 de otra cuenta u otra organización: 404 y sigue sin leer | `CampanaIT.un_aviso_de_otra_cuenta_es_404_y_sigue_sin_leer` (otra cuenta de la misma organización, un id que no existe, 401 sin sesión); lo de otra organización, `AislamientoCampanaIT.una_cuenta_no_ve_los_avisos_de_la_otra_organizacion_y_el_oyente_escribe_en_la_del_evento` | **filtrar por organización y no por destinatario** (T4-c2-sin-destinatario): falla el de `CampanaIT`. *Corrección de la revisión*, hallazgo 7: los dos tests comprobaban el 404 desde otra organización y su contador en 0; quedó solo en `AislamientoCampanaIT`, que lo hace para todos los papeles |
| 3 marcar todos deja el contador en 0 y no toca la hora de los leídos | `CampanaIT.marcar_todos_deja_el_contador_en_cero_y_los_leidos_conservan_su_hora` y `marcar_un_aviso_ya_leido_no_cambia_su_hora_de_lectura` | pisar la hora de lectura (T4-c3-pisa-la-hora) falla el segundo; pisarla también en marcar todos (T4-c3-todos-pisa-leidos), los tres de marcar |
| 4 `size=101` y `page=-1` dan 400; `unreadOnly` | `CampanaIT.una_pagina_o_un_tamano_fuera_de_rango_es_400` y la parte de `unreadOnly` del primero | saltear `Pages.request` (T4-c4-sin-tope): falla |
| 5 retención: solo el leído hace 91 días; está programada | `RetencionCampanaIT.la_tarea_borra_los_leidos_de_mas_de_90_dias_y_nada_mas` y `la_tarea_queda_programada_todos_los_dias_a_las_4` | 80 días (T4-c5-80-dias) y sacar `@Scheduled` (T4-c5-sin-programar): cada uno falla el suyo |
| La hora de lectura es de después del bloqueo | `HoraDespuesDelBloqueoCampanaIT` (tres tests con otra transacción que sostiene la fila 600 ms) | tomar la hora antes de bloquear (T4-carrera-hora-antes): falla el primero |

Filas que bloquea cada método que escribe (`AGENTS.md` n.º 10; no hay contador guardado, se cuenta con el índice parcial de no leídos):

| Método | Fila que bloquea |
|---|---|
| `NotificationService.markRead` | el aviso: `SELECT … FOR UPDATE` por id y destinatario (`NotificationRowLocking.lockOwn`) y `refresh` de la fila antes de decidir; la hora, después |
| `NotificationService.markAllRead` | tandas de hasta 500 avisos sin leer de la cuenta, en orden de id, `FOR UPDATE` + `refresh`; la hora, después de cada bloqueo |
| `Inbox.deliverAll` | ninguna fila compartida: solo inserta. El único `(recipient_id, kind, reference_id)` lo hace cumplir la base y una publicación concurrente que choca contra él rehace la transacción (`AvisosIT.dos_publicaciones_a_la_vez_…`) |
| `NotificationRetention.purge` | ninguna: un solo `DELETE … WHERE read_at < corte`; nadie cambia la hora de un aviso ya leído |
| `list` y `unreadCount` | solo leen |

Evidencia con `curl` contra `local` (`evidencia-local-campana-1.txt`, 2026-12-21): el docente de `demo` arma una cohorte con el alumno validado y publica un desafío; el alumno: `GET /unread-count` → `{"count":1}` (antes 0); `GET /notifications?unreadOnly=true` → el aviso `CHALLENGE_PUBLISHED` con `link` `/courses/<cohorte>/challenges/<desafío>`; `POST /{id}/read` con la sesión del docente → **404** `not-found` y el contador del alumno sigue en 1; con la del alumno → 200 con `readAt`, contador 0; `size=101` y `page=-1` → 400.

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

### Cierre de T5

Faltaba `challenges/T3`, `challenges/T4` y `economy/T4`: están hechas (los eventos `ChallengePublished`, `AttemptGraded` y `CoinsMoved` y `ChallengeDirectory` existen), no hizo falta escribir uno antes que otro.

Criterios 6 a 8 y 11 a 15: `comprobado`. Tests: `AvisosDesafiosYMonedasIT` (4), `AvisosIT` (7). Los hechos son los de verdad por la API (publicar, entregar, dar y anular monedas); solo lo que la API no permite se publica a mano. Sonda de prueba (`AvisosIT.Directorio`, un `ChallengeDirectory` `@Primary` programable que delega en el real) registrada en `PostgresTestConfiguration` (solo se sumó un `@Bean`).

| Criterio | Test | Rotura a propósito |
|---|---|---|
| 6 cada alumno validado, con título y enlace; el pendiente y el docente no | `AvisosDesafiosYMonedasIT.un_desafio_publicado_avisa_a_cada_alumno_validado_y_a_nadie_mas` | **avisar también al alumno pendiente** (T5-c6-pendiente: usar la lista de inscripciones sin filtrar por validadas): falla |
| 7 el intento corregido: número y título, sin la nota, solo su alumno | `un_intento_corregido_avisa_a_su_alumno_con_el_numero_y_el_titulo` | sacar el `@TransactionalEventListener` de `AttemptGraded` (T5-c7-sin-oyente): falla |
| 8 un ajuste de 50 y su anulación dan dos avisos; compra y premio, no | `un_ajuste_manual_de_monedas_y_su_anulacion_avisan_al_alumno` y `una_compra_un_premio_un_tipo_desconocido_y_el_autoajuste_no_avisan` | sumar `PURCHASE_DEBIT` a los tipos que avisan (T5-c8-compras): falla el segundo |
| 11 el mismo evento dos veces, un solo aviso por alumno | `AvisosIT.el_mismo_evento_publicado_dos_veces_deja_un_solo_aviso_por_alumno` y `dos_publicaciones_a_la_vez_del_mismo_evento_dejan_un_solo_aviso_y_ninguna_falla` | **quitar el único de la base** (T5-c11-sin-unico): falla el de las dos a la vez (el de dos seguidas lo cubre además la consulta previa `findRecipientsAlreadyNotified`) |
| 12 un oyente que falla: el pedido responde lo mismo, lo guardado queda, el fallo en el log | `si_el_oyente_falla_el_pedido_responde_lo_mismo_y_lo_guardado_queda_guardado` | **dejar que la excepción salga del oyente** (T5-c12-lanza): falla, porque el marco (Spring 7) la aísla y registra aparte con mensaje y traza (`TransactionSynchronization.afterCompletion threw exception`); el pedido responde igual con o sin esa rotura, y el test exige que esa línea no esté. Ver `plan.md`, "Riesgos" |
| 13 operación deshecha: sin aviso | `si_la_operacion_se_deshace_no_hay_aviso` | `AFTER_COMPLETION` en vez de `AFTER_COMMIT` (T5-c13-after-completion): falla |
| 14 título y nombre de 200 (también hangul y emoji) entran | `un_titulo_y_un_nombre_de_200_caracteres_se_cortan_y_entran_en_sus_columnas` | no cortar (T5-c14-sin-cortar): el aviso no se escribe y el test falla. **Diferencia con la spec**: el cuerpo de 200+200 mide unos 430 y entra entero; lo que se corta es el título |
| 15 `<script>` queda como texto y el enlace es una ruta de la lista | `un_titulo_con_html_se_guarda_como_texto_y_el_enlace_es_una_ruta_de_la_lista` | escapar el HTML en `NotificationTexts.data` (lo atrapa también `el_html_de_un_dato_queda_como_texto_sin_escapar`): falla |

Idempotencia y "nunca lanza" (n.º 10): los tres oyentes pasan por `EventScope` (organización del evento y `catch (RuntimeException)`); el mismo evento dos veces deja un solo aviso por la base; si falla se pierde el aviso y la tabla de oyentes del plan dice cuál. Lo que se lee de otro módulo va por su `spi` en una transacción de solo lectura nueva (`FreshReads`), no por una entity ya cargada.

**Medición para "Riesgos"** (cohorte de 499 alumnos): 211, 124 y 73 ms con tandas de 500; 453, 345 y 321 ms sin tandas. Anotada en `plan.md`.

Evidencia con `curl` contra `local` (`evidencia-local-campana-1.txt`, `-2.txt` y `-3.txt`): el docente publica el desafío y el alumno ve el aviso (ver T4); el alumno entrega el intento (`GRADED`, aprobado) y su campana suma `ATTEMPT_GRADED` «Tu intento 1 de Matrices … ya está corregido» con `link` `/attempts/<id>/review`; el docente da 50 monedas y el alumno ve `COINS_GRANTED` «Recibiste 50 monedas en Algebra 2027 …» con `link` `/accounting/<cohorte>`.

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

### Cierre de T6

Criterios 9 y 10: `comprobado`. Test: `AvisosComunidadIT` (2), con los hechos hechos por la API de la comunidad con cuentas distintas.

| Criterio | Test | Rotura a propósito |
|---|---|---|
| 9 respuesta, comentario (de la publicación y de una respuesta), respuesta aceptada, contenido validado y ocultado (con el motivo) y reporte resuelto, cada uno a su autor; quien actúa sobre lo suyo no recibe nada | `AvisosComunidadIT.cada_hecho_de_la_comunidad_avisa_al_autor_y_quien_actua_sobre_lo_suyo_no_se_avisa` | **avisar también a quien se responde a sí mismo** (T6-c9-se-avisa-a-si-mismo, `actorId = null` en `answerPosted`): falla. *Corrección de la revisión*, hallazgo 4: lo propio en una respuesta aceptada, un contenido validado, uno ocultado y un reporte resuelto no tenía test. `AvisosComunidadIT.quien_acepta_valida_oculta_o_resuelve_lo_suyo_no_se_avisa` (aceptar la propia se publica a mano: la API da 409). Roturas, una por vez, `actorId = null` en `answerAccepted` (m2), `contentValidated` (m3), `contentHidden` (m4) y `reportResolved` (m5): falla en las cuatro (`corr-notifications\m2…m5-*.log`) |
| 10 el reporte avisa al gestor y al docente de la cohorte; no al de solo lectura, ni al alumno, ni a quien reportó; si reporta alguien del personal, él no se avisa | `un_reporte_nuevo_avisa_al_personal_con_papel_de_gestor_o_docente_y_su_resolucion_a_quien_reporto` | **avisar al docente de solo lectura** (T6-c10-solo-lectura): falla |

Evidencia con `curl` contra `local` (`evidencia-local-campana-2.txt`): el docente hace una pregunta, el alumno la responde y el docente ve `COMMUNITY_ANSWER` «Respondieron tu pregunta «Como invierto una matriz?»» con `link` `/courses/<cohorte>/community/posts/<post>`; el alumno la reporta y el docente ve `COMMUNITY_REPORT` «Hay un reporte nuevo en la comunidad de Algebra 2027 …» (enlace `/courses/<cohorte>/community/moderation`) y el alumno, que reportó, no; el docente la resuelve y el alumno ve `COMMUNITY_REPORT_RESOLVED`. Con el perfil `local` hay un solo alumno: «un alumno responde la pregunta de otro» se probó con el docente como autor; con dos alumnos, lo prueba el test.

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

### Cierre de T7

Criterio 21: `comprobado`. Test: `AislamientoCampanaIT` (2). El mapa: `docs/mapa-funcionalidades/campana.md` (nuevo), su fila en el `README` y una línea sobre la bandeja en `segundo-factor.md` y `clave.md`. No se tocó código de producción en esta tarea.

| Qué | Test | Rotura a propósito |
|---|---|---|
| Una cuenta no ve los avisos de la otra organización; ni el contador ni marcar todos cruzan; un id ajeno en la ruta es 404; el oyente escribe en la organización del evento | `una_cuenta_no_ve_los_avisos_de_la_otra_organizacion_y_el_oyente_escribe_en_la_del_evento` | **sacar `@TenantId` de la entity**: falla `DataOwnershipTest.toda_entity_es_de_una_organizacion_o_se_declara_global` (T7-sin-tenantid) y, corriendo solo el IT, el del 21 (T7-sin-tenantid-it) |
| Un evento de otra organización que la del hilo no deja avisos | `un_evento_de_otra_organizacion_no_deja_avisos_en_la_del_hilo` | correr el oyente sin `TenantScope.run` (T7-evento-sin-organizacion): escribe en la del hilo y falla |

Tiempos: ver "Gates" abajo.

## Gates

`git gate --agente=sonnet-5.5-alto --tarea=notifications/T<n>`, uno por tarea, sobre el árbol sin commitear (el gate avisa que ese verde no prueba el commit). Los siete dieron `GATE VERDE`; ningún paso quedó en rojo, tampoco "nombres reales". `./mvnw -B clean verify` completo: `BUILD SUCCESS`, 463 tests sin fallas, 3 min 6 s (los de `identity` sin cambios).

| Tarea | Gate | Paso "backend completo" | Pasos chicos (pruebas del gate, código viejo, secretos, ip públicas, nombres reales, agents-corto) |
|---|---|---|---|
| T1 | 212 s | 206 s | 1, 0, 2, 0, 0, 0 s |
| T2 | 260 s | 250 s | 2, 1, 3, 0, 1, 0 s |
| T3 | 228 s | 221 s | 2, 0, 3, 0, 1, 0 s |
| T4 | 211 s | 205 s | 1, 1, 2, 0, 0, 0 s |
| T5 | 214 s | 206 s | 2, 1, 3, 0, 0, 0 s |
| T6 | 229 s | 222 s | 1, 0, 3, 0, 0, 1 s |
| T7 | 227 s | 219 s | 2, 0, 4, 0, 0, 0 s |

Los tiempos corren con otros agentes usando Docker a la vez (contenedores de `chat` y `roadmap`), así que no son medidas limpias.

## Corrección de la revisión (2026-12-21)

La revisión independiente devolvió el cambio con dos hallazgos bloqueantes y cinco no bloqueantes. Cada uno tiene su
fila en `docs/fallos.md`. Para cada uno se escribió primero el test y se lo vio fallar (con el código de antes o con la
rotura); después vino el arreglo y el test quedó en verde. Las roturas se hicieron en una copia de `backend/`
(`D:\dev-cache\tmp\corr-notifications\mut\`, un log por rotura).

| Hallazgo | Qué se cambió | Test | Antes del arreglo / rotura |
|---|---|---|---|
| 1 (bloqueante): el correo se descartaba a los 7 min 40 s y no a los 15 | `MailOutboxEntry.retryAfter`: un reintento que pasaría `expires_at` se adelanta a `expires_at` y es el último; si falla, se descarta. `sendableAt`: ese último intento se manda aunque se lo tome al vencer, con hasta un minuto de demora (`MailDispatcher.LAST_CALL_GRACE`); un correo vencido que no está en su último intento se descarta sin mandarlo, como antes. Plan, mapa (`clave.md`, `segundo-factor.md`) y javadoc dicen la serie: 0 s, 10 s, 40 s, 1:40, 3:40, 7:40 y 15:00 | `BandejaCorreoIT.con_el_servidor_caido_se_reintenta_hasta_los_15_minutos_de_creado_y_ahi_se_descarta`, `si_el_servidor_vuelve_antes_de_los_15_minutos_el_correo_sale_en_el_ultimo_intento` | con el código de antes fallaban los dos: tras el intento 6 la fila ya no estaba, «descartado … tras 6 intentos» (`antes.log`). Roturas: sin la demora máxima (`m6`) falla el segundo; sin último intento (`m7`) fallan los dos |
| 2 (bloqueante): la reserva de 60 s no tenía test | nada en el código | `BandejaCorreoIT.la_tarea_de_reintentos_no_toma_el_correo_que_el_envio_inmediato_esta_mandando` (dos hilos: la tarea corre entera mientras el inmediato está en el servidor) | `row.reserve(now, Duration.ZERO)` (`m1`): falla, «la tarea de reintentos tomó el correo que el envío inmediato estaba mandando». Con el código de hoy pasa |
| 3: el oyente escribía el mensaje y la traza del error | `EventScope` escribe una línea con el tipo de evento, los ids y la clase del error. `plan.md` («Riesgos») y el comentario de `AvisosIT` dicen qué queda: el WARN de Hibernate con los valores de la tanda cuando dos publicaciones chocan contra el único, que pasa solo en esa carrera y es de toda la aplicación (pendiente del dueño) | `AvisosIT.si_el_oyente_falla_…` (el log trae la clase y no el mensaje ni la traza) y `AvisosIT.el_mismo_evento_publicado_dos_veces_…` (el camino normal no deja ese WARN) | el primero fallaba con el código de antes (`antes.log`); devolver la excepción al log (`m8`): falla |
| 4: el criterio 9 sin test para lo propio en aceptada, validada, oculta y reporte resuelto | nada en el código | `AvisosComunidadIT.quien_acepta_valida_oculta_o_resuelve_lo_suyo_no_se_avisa` | `actorId = null` en `answerAccepted` (`m2`), `contentValidated` (`m3`), `contentHidden` (`m4`) y `reportResolved` (`m5`): falla en las cuatro |
| 5: avisos del viejo no declarados y una afirmación falsa sobre cursos | `plan.md` («Eventos que no escucha» y la decisión de `courses`) y `spec.md` («Fuera de alcance»), con cita del viejo | — (documentación) | — |
| 6: el 18 solo se probaba con un `expires_at` forzado | lo cierra el 1: la serie entera con un reloj del test | los del hallazgo 1 | ídem |
| 7: dos tests probaban lo mismo | lo de otra organización queda en `AislamientoCampanaIT`; `CampanaIT.un_aviso_de_otra_cuenta_es_404_y_sigue_sin_leer` prueba otra cuenta de la misma organización, un id que no existe y 401 sin sesión. No se perdió ninguna comprobación: el 404 desde otra organización y su contador en 0 ya estaban en `AislamientoCampanaIT` (el contador, para todos los papeles) | — | — |

Tiempos: `./mvnw clean verify -Dmodulo=notifications`: 58 s de reloj («Total time 55.7 s»), con un test más en
`AvisosComunidadIT`. La revisión había medido 66,7 s. `CampanaIT` pasó de 2,0 s a 1,3 s, y los IT de `notifications`
suman 11,8 s (antes, 14,7 s). La diferencia es mayor que lo que se sacó, una organización y dos pedidos: la corrida
varía de una vez a otra (`D:\dev-cache\tmp\corr-notifications\verify-notifications-1.log`).

Contra la app en `local` (2026-12-21). La app mandaba el correo por un proxy local hacia Mailpit, que podía cortar o
demorar el servidor de correo sin reiniciarla (`D:\dev-cache\tmp\corr-notifications\app\`: `escenario.out`,
`app.log`, `proxy.log`):

- **Hallazgo 1.** Con el servidor caído, el correo A (pedido de clave nueva) se intentó a los 0 s, 13 s, 43 s, 1:43,
  3:43, 7:44 y 15:04 de creado. Ahí se descartó: «descartado sin enviar a los 15 minutos de creado, tras 7 intentos».
  Hasta los 15 minutos la fila siguió en `platform_mail_outbox`. Los segundos de más salen de la tarea, que corre cada
  10 s. El correo B se pidió 6 minutos después. El servidor volvió a los 9:43 de creado B y B salió en su último
  intento, a los 15:02, una sola vez (Mailpit). Antes se habría borrado a los 7:40. El log no tiene ninguna dirección
  ni ningún `token=`.
- **Hallazgo 2.** Con el servidor lento (9 s por conexión), cinco pedidos espaciados. Mientras cada envío inmediato
  esperaba al servidor, su fila tenía `attempts = 1` y el próximo intento a +53…59 s (la reserva). La tarea de
  reintentos corrió al menos dos veces en esos 26 s y no tomó ninguna fila. El proxy vio una conexión por correo y
  Mailpit recibió cada correo una vez.
