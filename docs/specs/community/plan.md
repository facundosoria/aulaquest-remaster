# Plan: foros, preguntas y moderación de la cohorte

Tamaño de partida (`services/community`, contado el 2026-12-19): 346 archivos y 30.223 líneas de
producción, 294 archivos y 65.860 líneas de test (100 de integración), 24 migraciones. De todo eso,
esta spec toma foros, preguntas, respuestas, comentarios, votos, respuesta aceptada, etiquetas,
moderación, sello docente y reportes. Rutas abreviadas como en `spec.md` (`com/`, `com-mig/`,
`com-props`, `kit/`, `fe/`, `reg`).

## Enfoque

- **Sin tabla de comunidad y sin oyentes.** La comunidad de una cohorte se resuelve en cada pedido
  con `courses.spi`: `CohortDirectory.find` (existe y en qué estado), `CohortMemberships.staffRole`
  e `isValidatedStudent` (quién es). Así no hay evento que se pueda perder, como hicieron
  `challenges` y `theoretical` (`docs/specs/challenges/plan.md`, "Sin oyentes de eventos").
- **Un solo punto que decide el acceso**, `application/CommunityAccess.resolve(cohortId)`: devuelve
  el papel en la comunidad (`MODERATOR`, `MEMBER`, `READ_ONLY_STAFF`), si es de solo lectura y los
  permisos efectivos, o lanza 404 o 403. Lo usan todos los servicios; ninguno pregunta a `courses`
  por su cuenta.
- **Un solo punto que convierte lo que escribe un usuario**, `domain/rules/CommunityMarkdown`
  (`AGENTS.md`, "Cómo se trabaja" n.º 7): commonmark-java con `HtmlRenderer.escapeHtml(true)` (el
  HTML del autor sale como texto), un `NodeRenderer` propio para `Link` e `Image` que dibuja el
  enlace solo si su destino, ya decodificado por el parser, empieza con `http://`, `https://` o `/`
  (sin `//`), comparado en minúsculas y sin espacios; si no, dibuja el texto. Las imágenes son
  enlaces. Todo `<a>` lleva `rel="nofollow noopener noreferrer"`. No hay una segunda revisión con
  expresiones regulares. Se convierte **al leer**: si la regla cambia, vale para todo lo guardado.
- **Contadores bajo bloqueo de fila** (`AGENTS.md` n.º 10): votar bloquea la publicación o la
  respuesta (`@Lock(PESSIMISTIC_WRITE)`), lee el voto que había y cambia voto y puntaje en la misma
  transacción; aceptar bloquea la publicación; responder y comentar bloquean lo que reciben (estado y
  tope de comentarios). La hora se toma después del bloqueo.
- **Reglas puras en `domain/rules`**, probadas sin base: Markdown, extracto, etiquetas, topes, voto.
- **Eventos después del commit** (`community.spi.event`) para `notifications`.
- Aislamiento por `@TenantId` en todas las tablas.

## Contratos

### API (`/api/v1/community`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}` | `community.posts.read` + miembro | — | 200 `CommunityResponse` |
| `GET /cohorts/{cohortId}/forums` | `community.posts.read` + miembro | — | 200 `[ForumResponse]` (hasta 50) |
| `POST /cohorts/{cohortId}/forums` | `community.forums.write` + moderador | `ForumRequest` | 201 |
| `PATCH /forums/{forumId}` | ídem | `ForumRequest` | 200 |
| `PUT /cohorts/{cohortId}/forums/order` | ídem | `{forumIds}` (los de la cohorte, sin repetir) | 200 |
| `POST /forums/{forumId}/archive` | ídem | — | 200 |
| `GET /cohorts/{cohortId}/tags` | `community.posts.read` + miembro | — | 200 `[{name, count}]` (hasta 200, las más usadas) |
| `GET /cohorts/{cohortId}/posts?forumId=&tag=&tab=&page=&size=` | `community.posts.read` + miembro | — | 200 `PageResponse<PostSummary>`; `tab`: `RECENT` (por defecto), `UNANSWERED`, `POPULAR` |
| `POST /forums/{forumId}/posts` | `community.posts.write` + miembro | `PostRequest` | 201 `PostResponse` |
| `GET /posts/{postId}` | `community.posts.read` + miembro | — | 200 `PostResponse` con sus comentarios |
| `GET /posts/{postId}/answers?page=&size=` | ídem | — | 200 `PageResponse<AnswerResponse>` con sus comentarios; la aceptada primero, después por puntaje |
| `PATCH /posts/{postId}` · `DELETE` | `community.posts.write` + autor | `PostRequest` | 200 · 204 |
| `POST /posts/{postId}/answers` | `community.posts.write` + miembro | `{body}` | 201 |
| `PATCH /answers/{answerId}` · `DELETE` | `community.posts.write` + autor | `{body}` | 200 · 204 |
| `POST /posts/{postId}/comments` · `POST /answers/{answerId}/comments` | `community.posts.write` + miembro | `{body}` | 201 |
| `PATCH /comments/{commentId}` · `DELETE` | `community.posts.write` + autor | `{body}` | 200 · 204 |
| `PUT /posts/{postId}/vote` · `PUT /answers/{answerId}/vote` | `community.posts.write` + miembro | `{value: 1 \| -1}` | 200 `{score, myVote}` |
| `POST /answers/{answerId}/accept` | `community.posts.write` + autor de la pregunta | — | 200 `{acceptedAnswerId}` (nulo si la quitó) |
| `POST /posts/{id}/moderation` · `/answers/{id}/moderation` · `/comments/{id}/moderation` | `community.moderation.write` + moderador | `{action, reason?}` | 200 |
| `POST /posts/{id}/validation` · `DELETE` (y lo mismo en `/answers/{id}`) | ídem | — | 200 |
| `POST /posts/{id}/reports` · `/answers/{id}/reports` · `/comments/{id}/reports` | `community.posts.write` + miembro | `{reason, description?}` | 201 `ReportResponse` |
| `GET /cohorts/{cohortId}/reports?status=&page=&size=` | `community.moderation.write` + moderador | — | 200 `PageResponse<ReportResponse>` |
| `POST /reports/{reportId}/resolve` | ídem | `{status: RESOLVED \| DISMISSED, notes}` | 200 |
| `GET /cohorts/{cohortId}/moderation-actions?page=&size=` | `community.moderation.read` + moderador o docente de solo lectura | — | 200 `PageResponse<ModerationActionResponse>` |

- `CommunityResponse`: `{cohortId, name, readOnly, myRole, can: {post, moderate, manageForums,
  viewModeration}}`.
- `ForumRequest`: `{title, description?}`. `PostRequest`: `{title, body, tags}`.
- `PostSummary`: `{id, forumId, title, excerpt, tags, author: {id, firstNames, lastNames}, status,
  score, answersCount, accepted, validated, createdAt, lastActivityAt}`.
- `PostResponse` y `AnswerResponse` llevan `body` (el Markdown, para editar) y `bodyHtml` (lo que se
  muestra), `hidden` (solo para el autor y los moderadores, que son los únicos que lo reciben),
  `validated`, `score`, `myVote`, `comments` (cada uno con `body` y `bodyHtml`).
- `action`: `HIDE`, `RESTORE`, `CLOSE`, `REOPEN`, `LOCK`, `UNLOCK` (las tres últimas solo en
  publicaciones). `reason` obligatorio en `HIDE`, `CLOSE` y `LOCK`, hasta 500.
- `reason` del reporte: `SPAM`, `OFFENSIVE`, `INAPPROPRIATE`, `OTHER`.
- Los nombres de los autores salen de `identity.spi.AccountDirectory.findAll`, una consulta por
  página.
- Páginas con `Pages` de `platform`.
- *Cambia:* rutas sin el prefijo del gateway; el formato (`content_format`) desaparece del contrato.

### Errores (`ProblemType`, sección community)

| Tipo | Status | Cuándo |
|---|---|---|
| `community-read-only` | 409 | Cualquier escritura con la cohorte archivada |
| `post-not-open` | 409 | Responder una publicación cerrada o bloqueada; comentar o votar una bloqueada. Lleva `status` |
| `community-limit` | 409 | El foro 51, el comentario 101. Lleva `limit` |

Lo demás usa los transversales: `VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (votar lo
propio, aceptar la propia, reporte pendiente repetido, publicar en un foro archivado).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `community.posts.read` | los cuatro (filtrado por miembro) | `community.cohort.read`, `community.post.read`, `community.author.read` (`reg`, sección `community-service`) |
| `community.posts.write` | los cuatro (filtrado por miembro) | `community.post.write`, `answer.write`, `comment.write`, `vote.write`, `report.write` |
| `community.forums.write` | administrador, gestor, docente (filtrado por papel) | `community.forum.write` |
| `community.moderation.write` | administrador, gestor, docente (filtrado por papel) | `community.content.moderate`, `content.hide`, `report.read`, `report.resolve` |
| `community.moderation.read` | administrador, gestor, docente (filtrado por papel, también solo lectura) | `community.audit.read` |
| `community.cohorts.oversee` | administrador, gestor | `community.cohort-oversight.read` |

Se declaran con `PermissionGrants`. *Cambia:* el viejo daba `community.content.hide` y
`community.report.resolve` también al alumno (para el alumno moderador); sin alumnos moderadores, no.

### Entre módulos

`community.spi` no expone consultas en esta spec. Eventos (`community.spi.event`, después del
commit, todos con `organizationId`, `cohortId`, `postId`, `postTitle` y `occurredAt`):

| Evento | Cuándo | Datos extra |
|---|---|---|
| `AnswerPosted` | Una respuesta nueva | `answerId`, `postAuthorId`, `answerAuthorId` |
| `CommentPosted` | Un comentario nuevo | `commentId`, `targetType` (`POST`, `ANSWER`), `targetAuthorId`, `commentAuthorId` |
| `AnswerAccepted` | Se acepta una respuesta (no al quitarla) | `answerId`, `answerAuthorId`, `acceptedBy` |
| `ContentValidated` | Un moderador valida (no al quitarla) | `contentType`, `contentId`, `authorId`, `validatedBy` |
| `ContentHidden` | Un moderador oculta | `moderationActionId`, `contentType`, `contentId`, `authorId`, `reason`, `hiddenBy` |
| `ReportCreated` | Un reporte nuevo | `reportId`, `contentType`, `contentId`, `reporterId` |
| `ReportResolved` | Un reporte resuelto o descartado | `reportId`, `reporterId`, `status`, `resolvedBy` |

`postTitle` va en el evento (hasta 255) para que `notifications` no tenga que preguntar por una
publicación. Lo escucha `notifications` (`docs/specs/notifications/plan.md`).

Usa: `courses.spi.CohortDirectory` (existe y estado), `courses.spi.CohortMemberships` (papel y
alumno validado), `identity.spi.AccountDirectory` (nombres de los autores).

### Datos (prefijo `community_`, todas por organización)

- `community_forum`: id, organization_id, cohort_id, title `varchar(150)`, description
  `varchar(400)`, display_order `int`, archived, created_by, created_at, updated_at.
- `community_post`: id, organization_id, cohort_id, forum_id, author_id, title `varchar(255)`, body
  `text` `CHECK (char_length(body) <= 30000)`, status (`OPEN`, `CLOSED`, `LOCKED`), hidden, deleted,
  validated, accepted_answer_id (nulo), score `int`, answers_count `int`, comments_count `int`,
  created_at, updated_at, last_activity_at. Índices `(cohort_id, forum_id, last_activity_at DESC)` y
  `(cohort_id, score DESC)`.
- `community_answer`: id, organization_id, cohort_id, post_id, author_id, body `text`
  `CHECK (char_length(body) <= 30000)`, hidden, deleted, validated, score, comments_count,
  created_at, updated_at.
- `community_comment`: id, organization_id, cohort_id, post_id, answer_id (nulo), author_id, body
  `varchar(1000)`, hidden, deleted, created_at, updated_at.
- `community_tag`: id, organization_id, cohort_id, name `varchar(50)`, name_key `varchar(50)`.
  Único `(cohort_id, name_key)`. `community_post_tag`: post_id, tag_id; PK de los dos.
- `community_vote`: id, organization_id, target_type (`POST`, `ANSWER`), target_id, voter_id, value
  `smallint` `CHECK (value IN (1, -1))`, created_at. Único `(target_type, target_id, voter_id)`.
- `community_report`: id, organization_id, cohort_id, target_type (`POST`, `ANSWER`, `COMMENT`),
  target_id, reporter_id, reason, description `varchar(500)`, status (`PENDING`, `RESOLVED`,
  `DISMISSED`), resolution_notes `varchar(500)`, resolved_by, resolved_at, created_at. Único parcial
  `(reporter_id, target_type, target_id) WHERE status = 'PENDING'`.
- `community_moderation_action`: id, organization_id, cohort_id, target_type, target_id, action,
  reason `varchar(500)`, actor_id, created_at.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): todos los textos se cuentan en
caracteres (`codePointCount`), igual que PostgreSQL. La clave de la etiqueta se normaliza con NFD,
sin marcas, **NFC de nuevo** y minúsculas con `Locale.ROOT`, y su largo se revisa **después** de
normalizar: una sílaba hangul sin recomponer son tres letras y una `İ` en minúscula son dos
(`courses/T3`, `entrada-sin-limite` en `docs/fallos.md`). Test en el largo máximo de cada campo.

## Qué se toca

| Parte | Cambio |
|---|---|
| `backend/pom.xml` | commonmark-java (T1) |
| `community` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Tres tipos en la sección community (T3) |
| `db/migration/community` | Una migración con las nueve tablas (T2) |
| `testsupport/PostgresTestConfiguration.java` | El oyente de prueba de los eventos de `community` (T4) |
| `docs/mapa-funcionalidades` | Comunidad (T6) |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 3 | `ComunidadIT`; `CommunityAccessTest` (la tabla "Quién puede qué" con los papeles de `courses`) |
| 4 a 8 | `PublicacionesIT`; `ContentLimitsTest`, `TagNamesTest` (bordes en hangul e `İ`) |
| 5, 11, 15, 17 a 19 | Los IT con el oyente de prueba anidado de `community.spi.event` |
| 9 a 11 | `VotosIT` (la carrera del 10 con dos hilos y un `CountDownLatch`); `VoteRulesTest` |
| 12 a 14 | `CommunityMarkdownTest`: cada forma de romperlo del criterio 12 es un caso; el resultado se revisa con un parser de HTML del test (jsoup, solo en test) contra la lista de etiquetas y atributos permitidos, no con expresiones regulares |
| 15 a 19 | `ModeracionIT`, `ReportesIT` |
| 20 | `SoloLecturaIT`, con la cohorte archivada por la API de `courses` |
| 21 | `AislamientoComunidadIT` con dos organizaciones |

## Riesgos

- **Tres preguntas a `courses` por pedido** (cohorte, papel, alumno validado). Son lecturas por
  clave; si el feed se vuelve lento, `CommunityAccess` puede guardar la respuesta durante el pedido.
  **Medido en T4** (2026-12-21, base local, JSON incluido, mediana de 7 pedidos con la app caliente):
  listado de 1.000 publicaciones de 2.000 caracteres, `size=20`: 34 ms (12 KB); `size=100`: 43 ms (62 KB);
  pestaña `POPULAR` con `size=100`: 35 ms; página 49: 21 ms; `UNANSWERED`: 19 ms. Con 100 publicaciones de
  30.000 caracteres y `size=100`: 181 ms (63 KB, porque el listado manda solo el extracto). **No se midió** la
  cohorte de 500 alumnos: las preguntas a `courses` son por clave y no dependen del tamaño de la cohorte,
  pero el número no está medido.
- **Convertir Markdown al leer.** Un hilo con 100 respuestas de 30.000 caracteres son 3 MB de
  Markdown por pedido. **Medido en T4**: una publicación de 30.000 caracteres, 20 ms; 20 respuestas (la
  página por defecto) de 30.000 caracteres, 94 ms (1,7 MB); 100 respuestas de 30.000 (`size=100`), 243 ms de
  mediana y 377 ms el peor (8,9 MB). Alcanza para el uso real; el peso de la respuesta, no el
  conversor, es lo que pesa, y el hilo se pagina de a 20.
- **commonmark-java y los esquemas.** El destino de un enlace llega decodificado del parser (las
  entidades ya resueltas), pero un cambio de versión puede cambiar eso. Por eso la lista de lo
  permitido se aplica sobre lo que el parser entrega, y el criterio 12 prueba las formas con
  entidades y con mayúsculas.
- **Un oyente de `notifications` que falla** no afecta a `community`: el evento sale después del
  commit (`docs/specs/notifications/plan.md`, "Riesgos").
- **El front de la etapa 6 tiene que usar `bodyHtml`.** Si vuelve a convertir el Markdown por su
  cuenta, hay dos puntos que revisar.
- **Orden de los bloqueos.** Siempre el mismo (`RowLocks`): foro (`FOR SHARE`) → publicación
  (`FOR UPDATE`, o `FOR SHARE` si solo se lee su estado para escribir una respuesta o un comentario) →
  respuesta (`FOR UPDATE`) → comentario (`FOR UPDATE`) → cohorte (`CommunityAccess.resolveForWrite`, al
  final). La hora se toma después del último. **Cambió contra lo escrito antes:** votar una respuesta
  ya no bloquea solo la respuesta, sino la publicación (`FOR SHARE`) y después la respuesta, porque el
  estado `LOCKED` de la publicación se lee fresco y decide el 409 (criterio 6); `FOR SHARE` no frena
  a los demás votos, que siguen en fila por la respuesta (criterio 10).
- **Armar foros (corrección de la revisión, A1).** Editar y archivar toman el foro `FOR UPDATE` y lo
  releen; ordenar toma todos los foros de la cohorte `FOR UPDATE` en el orden de su id. Después, la
  cohorte y la hora. Antes leían el foro sin bloqueo y guardaban la fila entera: una edición o un orden
  que esperaba a quien escribía en el foro pisaba un archivo que confirmó mientras tanto, y el foro
  quedaba abierto. Ordenar frena por un instante a quien escribe en cualquier foro de la cohorte, como
  el viejo (`ForumService.java:134-135`).
- **La cohorte, también para el personal (corrección de la revisión, A2).** La spec dice que la
  comunidad de una cohorte archivada es de solo lectura para todos (criterio 20 y "Archivada = solo
  lectura"). `CommunityAccess.resolveForWrite` toma la cohorte para compartir también cuando escribe el
  personal, con `courses.spi.CohortMemberships.confirmOpen` (spi nuevo): un archivo espera lo que está en
  curso, y lo que llega después es 409 `community-read-only`. Antes solo el alumno pasaba por
  `confirmStudying`, y un voto, una moderación o un foro del personal podía confirmar después del archivo.

## Diferencias con el sistema viejo y con este plan (T4)

Lo que se hizo distinto de `services/community` (`posts/`, citado por archivo y línea) o de lo que
decía este plan. Las reglas que se copian enteras no se repiten acá.

| Qué | Viejo | Nuevo | Por qué |
|---|---|---|---|
| Foro archivado | Bloquea publicar, responder, comentar y editar con 409 (`AnswerGuards.java:172-176`, `CommentWriter.java:174`, `CommentEditService.java:276`, `PostEditService.java:437`) | Igual, y suma votar, borrar y aceptar | Se copia la regla entera: un foro archivado se lee y no se toca |
| Orden "recientes" del listado | `created_at DESC, id` (`FeedRepository.java:258-269`) | `last_activity_at DESC, id DESC`: sube la que recibe una respuesta; un comentario no la sube | Es lo que decide la spec; el índice `community_post_cohort_idx` lo sirve |
| Sin respuestas | `answers_count = 0` (`FeedRepository.java:244`) | Igual; `answers_count` no cuenta las borradas | Misma regla |
| Hilo de una publicación borrada | Los moderadores todavía la abren (`PostVisibilityService.java:94-96`) | 404 para todos, también para el personal | La spec dice que lo borrado no aparece en el hilo (criterio 8); borrar es del autor y no se audita acá |
| Lo oculto | Lo ve quien tiene permiso de ver oculto y el autor (`PostVisibilityService.java:117-121`) y no se edita (409, `PostVisibilityService.java:141-149`) | Igual (`CommunityStanding.canSee`); tampoco se borra | Si no, el autor deshace la moderación |
| Votar una respuesta | Solo bloquea la respuesta | Bloquea la publicación (`FOR SHARE`) y la respuesta | Ver "Riesgos", orden de los bloqueos |
| Etiqueta nueva a la vez | Sin regla | Reintento sobre el único `community_tag_name_key` | Dos publicaciones con la misma etiqueta nueva a la vez se publican las dos (`PublicacionesIT.dos_publicaciones_con_la_misma_etiqueta_nueva_a_la_vez_se_publican`) |
| `PATCH` de publicación, respuesta y comentario | — | Parcial: lo que no viene no cambia; título y cuerpo vacíos son 400 | `name` en el foro es una sola columna; el cuerpo vacío no se guarda |
| Publicación cerrada | — | Bloquea solo las respuestas; comentar y votar siguen | Criterio 6 |
| Aceptar | — | Alterna: la misma respuesta otra vez la quita y no publica evento; la propia es 409 solo si no estaba aceptada | Criterio 11; así quien se equivoca puede deshacer |

**Moderación, sello y reportes (T5)**

| Qué | Viejo | Nuevo | Por qué |
|---|---|---|---|
| Resolver un reporte | Cierra con el mismo resultado y las mismas notas los demás pendientes sobre lo mismo y avisa a cada reportante (`ReportModerationService.java:251-255`, `:385-400`) | Igual: un `ReportResolved` por cada reporte cerrado. **No estaba en la spec**: se copió entera la regla | Si no, quedan pendientes que ya se resolvieron al ocultar o descartar |
| Resolver con el reporte ya cerrado | 409 `El reporte ya fue resuelto` (`ReportModerationService.java:299-306`) | Igual (`Report.resolve`) | |
| Registro de un reporte descartado | Una línea `DISMISS_REPORT` en la auditoría (`ReportModerationService.java:253-255`, `:269-283`) | **No hay línea**: el registro tiene las ocho acciones del plan; quién, cuándo y las notas quedan en la fila del reporte (`resolved_by`, `resolved_at`, `resolution_notes`) | Lo dice el plan (`ModerationKind`); `ReportesIT.resolver_uno_cierra…` y `resolver_con_notas…` lo comprueban |
| Moderar y resolver el reporte en un solo pedido | `reportId` en la acción de moderación (`ModerationActionApplier.java:118-122`) | **No está**: son dos pedidos (`/moderation` y `/reports/{id}/resolve`) | El plan define la API así; no se pierde nada, pero el cliente hace dos llamadas |
| Motivo de lo que deshace | `RESTORE`, `REOPEN` y `UNLOCK` sin motivo guardan uno genérico (`ModerationActionApplier.java:94-96`) | Sin motivo se guarda nulo; con motivo, hasta 500 | No inventar un texto que nadie escribió |
| Quién recibe aviso de una moderación | Se avisa al autor por cualquier acción menos destacar, salvo a quien la hizo (`ModerationActionApplier.java:124-135`) | `ContentHidden` solo al ocultar, con `hiddenBy`; el que escucha decide si avisa | Spec y `notifications/plan.md`: restaurar, cerrar y bloquear no avisan |
| Cerrar o bloquear una publicación oculta | 409: `HIDDEN` era un estado y no es abierta ni cerrada (`PostStatusStateService.java:140-149`) | Se puede: `hidden` es una bandera aparte | Decisión del plan §11 ("un solo `hidden`") |
| Restaurar una publicación | Vuelve al estado de antes de ocultarla, sacado de la auditoría (`ContentHiddenStateService.java:303-310`) | No toca el estado | El estado no se pisó al ocultar |
| Reportar | Pide poder abrir lo reportado y que sea de la cohorte (`ReportService.java:130`, `:146`); no mira el foro archivado | Igual: 404 si no se abre; el foro archivado no frena reportar ni moderar ni resolver | Se copia la regla entera |
| Moderar en una cohorte archivada | 409 (`ContentHiddenStateService.java:155`, `PostStatusStateService.java:92`) | 409 `community-read-only` | Criterio 20 |
| Validar | Da el sello sin más y no publica nada si ya lo tenía (`TeacherValidationService.java:110-116`); publica al dar y al quitar | Igual al dar; **al quitar no publica** y deja la línea `UNVALIDATE` | Spec: `ContentValidated` solo al dar el sello |
| Lista de reportes | Por estado, con búsqueda de texto (`ReportModerationService.java:114-136`) | Por estado (pendientes si no se dice), lo último primero, con el extracto de lo reportado; sin búsqueda de texto | La búsqueda queda para `community-busqueda` |
| Bloqueos | Un `findByIdForUpdate` por fila y `lockCohort` para serializar reportes (`ReportModerationService.java:240`, `:346`) | Orden único (`RowLocks`); resolver toma el reporte y los demás pendientes de lo mismo juntos y por id | Dos resoluciones de reportes distintos de lo mismo no se traban (`ReportesIT.dos_resoluciones_de_reportes_distintos…`); sin bloquear la cohorte |

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El núcleo es foros, preguntas, respuestas, comentarios, votos, aceptar, etiquetas, moderación del personal, sello docente y reportes. Quedan fuera resoluciones de desafíos, alumnos moderadores, duplicados, destacados, edición ajena con historial, búsqueda, vistas, adjuntos, notas del agente y estadísticas | Lo que queda fuera depende de otro módulo (`roadmap`, `ai`, storage) o se suma sin cambiar el núcleo | Migrar `services/community` entero |
| **Sin tabla de comunidad ni oyentes**: la comunidad es la cohorte y se pregunta a `courses.spi` en cada pedido | Un oyente que falla pierde el evento (no hay outbox entre módulos); preguntar no se pierde. El viejo escuchaba activar, archivar, retirar y desasignar (`CourseCohortEventsConsumer.java:29-38`) | Una tabla alimentada por eventos de `courses`, como el viejo |
| **Una cohorte dada de baja no tiene comunidad (404); no hace falta evento** (`PLAN.md` §11 n.º 65) | `courses.spi` ya no la encuentra (n.º 60) y la comunidad se resuelve en cada pedido | `CohortDeactivated` para pasar la comunidad a solo lectura |
| Una cohorte en borrador no tiene comunidad | El viejo la creaba al activarse (`CourseCohortEventsConsumer.java:159-160`) | Abrirla al personal en borrador |
| **Solo Markdown**; el servidor lo convierte a HTML seguro en un solo punto (`CommunityMarkdown`), con el HTML del autor como texto y una lista de esquemas para los enlaces | Es la regla de seguridad del contenido en un solo punto, con parser y lista de lo permitido (`AGENTS.md` n.º 7). El viejo guardaba Markdown o HTML sin revisar y limpiaba en el front (`com-mig/V22__content_format.sql:8-14`, `kit/markup-pipeline.ts:205-208`) | Aceptar HTML con una lista de etiquetas en el servidor; dejar la limpieza al front |
| Las imágenes del Markdown se dibujan como enlace | Una imagen externa avisa a un tercero quién lee el hilo, y no hay adjuntos hasta `community-adjuntos` | `<img>` solo con `https` |
| Se convierte al leer, no se guarda el HTML | Si la regla cambia, vale para todo lo ya escrito sin migrar datos | Guardar el HTML al escribir |
| El personal **no edita ni borra** lo ajeno: lo oculta | Sin historial de versiones (va a `community-moderadores`), una edición ajena no deja rastro. El viejo lo permitía con motivo (`PostEditService.java:298-312`) | Edición y borrado ajenos con motivo, sin historial |
| Hasta 100 comentarios por publicación o respuesta | El viejo no tenía tope, y el hilo los devuelve todos (`AGENTS.md` n.º 8) | Sin tope; paginar los comentarios |
| Un solo `hidden` para publicación, respuesta y comentario; el estado de la publicación es abierta, cerrada o bloqueada | El viejo tenía `HIDDEN` como estado en la publicación y como bandera en lo demás (`com-mig/V1__initial_schema.sql:71-152`); ocultar y cerrar a la vez quedaba sin estado | `HIDDEN` como estado, como el viejo |
| Moderan el papel de gestor o docente y el administrador y el gestor de la organización; el docente de solo lectura no modera pero ve el registro | Como el viejo (`CohortPermissions.java:60-78`, `CohortPermissionService.java:94-96`) | Que el gestor de la organización no modere sin papel |
| Sale el motivo de reporte `DUPLICATE` | No hay duplicados en el núcleo | Conservarlo sin acción que lo resuelva |
| Permisos nuevos `community.*` (seis en vez de diecisiete) | El módulo es `community` y varios permisos viejos eran uno por acción del mismo miembro (`reg`, sección `community-service`) | Conservar los diecisiete |
| Los eventos llevan `postTitle` | `notifications` arma el texto del aviso sin un `community.spi` de consulta | Un `community.spi.PostDirectory` para que `notifications` pregunte |
| El puntaje se guarda en la publicación y la respuesta y se cambia bajo bloqueo de fila | Ordenar por puntaje sin sumar votos en cada listado; dos votos a la vez no pierden uno (`AGENTS.md` n.º 10) | Sumar los votos al leer |

## Huecos del plan

1. **Las resoluciones de desafíos dependen de `roadmap`.** En el viejo se liberaban cuando vencía la
   ventana del desafío en `roadmap` y no quedaban intentos abiertos en el motor
   (`ChallengeReleaseService.java:213-230`). En el backend nuevo el vencimiento lo tiene el desafío
   (`docs/specs/challenges/plan.md`, "Huecos", n.º 3); hay que decidir cuál manda antes de
   `community-resoluciones`.
2. **`platform` no tiene storage** (`PLAN.md` §10 lo deja "cuando un módulo lo necesite"): los
   adjuntos de la comunidad y los audios del chat lo van a pedir.
3. **Las estadísticas de participación** (`com/stats/controllers/`) no tienen dueño claro:
   `reporting` o `community`.
4. **Las notas del agente** (`com/agentnotes/`) son de `ai`, pero se muestran en el hilo: cuando
   lleguen, `community.spi` va a exponer la publicación para que `ai` la lea, y un puerto invertido
   para mostrar la nota.
5. Alineado con `notifications`: `ContentHidden` suma `hiddenBy`, `ReportCreated` suma `reporterId` y
   `ReportResolved` suma `resolvedBy`. `notifications` no avisa a quien causó el hecho
   (`docs/specs/notifications/spec.md`, criterio 9; `Inbox.deliver`), y sin el actor en el evento no
   puede saber quién fue: un moderador que oculta lo propio, o un docente que reporta, se avisaría a
   sí mismo.
6. Alineado con `roadmap`: para el hueco n.º 1, el vencimiento es el `dueAt` del desafío
   (`docs/specs/roadmap/plan.md`, "Decisiones": el cierre es del desafío y el camino suma la
   apertura).
