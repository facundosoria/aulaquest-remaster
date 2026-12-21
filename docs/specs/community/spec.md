# Community: foros, preguntas y moderación de la cohorte

Primera spec de `community` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la
comunidad privada de cada cohorte, con sus foros, preguntas, respuestas, comentarios y votos, y la
moderación de todo eso por el personal de la cohorte. Sale de `services/community`, que el plan
señala como el más sano (`PLAN.md` §8). Lo que no entra está al final de "Fuera de alcance".

Rutas del sistema viejo: `com/` es `services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/`,
`com-mig/` es `services/community/src/main/resources/db/migration/`, `com-props` es
`services/community/src/main/resources/application.properties`, `kit/` es
`frontend/ui-kit/projects/tpi-ui/lib/markup-view/`, `fe/` es `frontend/app/src/app/` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/community` (346 archivos y 30.223 líneas de producción, 24
migraciones) es un servicio aparte que, para saber quién es miembro de una cohorte, le pregunta a
Cursos por HTTP con un token de servicio y guarda la respuesta 3 minutos (`com-props:161`,
`com/cohorts/services/CourseMembershipService.java:43-45`); crea y archiva la comunidad escuchando
eventos de Kafka (`com/integration/kafka/consumer/CourseCohortEventsConsumer.java:29-38`,
`:157-172`); avisa por outbox (`com/integration/kafka/CommunityEventPublisher.java:28`); y guarda el
cuerpo de cada publicación tal como lo escribió el autor, en Markdown **o en HTML**, sin revisarlo:
quien lo limpia es el front (`com-mig/V22__content_format.sql:8-10`, `com/posts/domain/ContentFormat.java:15`:
"HTML restricted by the reader to a closed list of tags"; `kit/markup-pipeline.ts:205-208`). Si otro
cliente lee la API, recibe HTML sin limpiar.

El backend nuevo no tiene comunidad.

## Qué se quiere lograr

- Cada cohorte activa tiene su comunidad. Entran sus alumnos validados, su personal y el
  administrador y el gestor de la organización. Cuando la cohorte se archiva, la comunidad queda de
  solo lectura; dada de baja, no existe.
- El personal arma foros. Un miembro pregunta en un foro, otros responden y comentan, votan lo que
  sirve, y quien preguntó acepta la respuesta que lo resolvió.
- Cada uno edita y borra lo suyo.
- El personal modera: oculta y restaura, cierra y bloquea publicaciones, valida una respuesta como
  docente y resuelve los reportes que hacen los miembros. Cada acción queda registrada.
- Lo que escribe un usuario es Markdown, y el servidor lo devuelve convertido a HTML seguro: sin
  HTML propio del autor, sin scripts y con enlaces solo a `http`, `https` o rutas de la aplicación.
  Un solo punto del servidor hace esa conversión.
- `notifications` se entera por eventos de las respuestas, comentarios, aceptaciones, validaciones,
  contenido ocultado y reportes.

## Fuera de alcance

Specs siguientes de `community`, en este orden sugerido:

1. `community-resoluciones`: publicar la resolución de un desafío (pide haber cerrado el intento:
   `com/posts/services/ChallengeResolutionValidator.java:76-90`) y verla cuando el desafío se libera
   en la cohorte (vencida su ventana y sin intentos abiertos: `com/challenges/services/ChallengeReleaseService.java:213-230`,
   `com/posts/repositories/PostVisibilitySql.java:16-27`). La ventana es de `roadmap` (ola C).
2. `community-moderadores`: alumnos moderadores designados por el personal, con vencimiento
   (`com/cohorts/services/CohortModeratorService.java:349-355`, `com-mig/V1__initial_schema.sql:26-37`),
   duplicados (`DUPLICATE`), destacados (`FEATURE`), edición del contenido ajeno con motivo e
   historial de versiones (`com-mig/V5__content_revisions.sql:2-17`), recordatorio de reportes pendientes.
3. `community-busqueda`: búsqueda de texto (`tsvector` en español, `com-mig/V1__initial_schema.sql:92-95`;
   `com/posts/repositories/FeedRepository.java:42-50`) y contador de vistas.
4. `community-adjuntos`: archivos en publicaciones, respuestas y comentarios
   (`com/attachments/services/AttachmentUploadService.java:43-56`), cuando `platform` tenga storage.

Van a otros módulos: las notas del agente que contestan una mención `@agente`
(`com-mig/V4__post_agent_notes.sql:6-36`, `com/agentnotes/`) van a `ai` (ola C); las estadísticas de participación
(`com/stats/controllers/`) se deciden con `reporting`.

Desaparecen:

- Los oyentes de Kafka de cursos, usuarios, desafíos y LLM, el outbox, `processed_events` y las
  llamadas HTTP con token de servicio: se pregunta a `courses.spi` en cada pedido.
- La tabla `cohort_communities`: la comunidad es la cohorte, y su estado sale de `courses.spi`.
- El formato HTML de publicaciones y respuestas (`com-mig/V22__content_format.sql:8-14`): solo
  Markdown.
- La pantalla de administración de comunidades y el "reaprovisionar"
  (`com/cohorts/controllers/AdminCommunityController.java:57-128`): sin tabla, no hay nada que reaprovisionar.
- Los endpoints de diagnóstico (`/whoami`, `/internal`, `/jwks-status`, `/public/ping`) y la caché
  en memoria de membresías y de vistas.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Comunidad**

- Es la de una cohorte. Existe mientras `courses.spi.CohortDirectory` encuentre la cohorte y esté
  activa o archivada. *Cambia:* el viejo la creaba al recibir `COURSE_COHORT_ACTIVATED`
  (`CourseCohortEventsConsumer.java:159-160`) y la guardaba en `cohort_communities`
  (`com-mig/V1__initial_schema.sql:13-22`). Una cohorte en borrador o dada de baja no tiene
  comunidad (404).
- **Archivada = solo lectura:** con la cohorte archivada, toda escritura responde 409, como el viejo
  (`com/cohorts/security/CommunityReadOnlyInterceptor.java:25`; el archivo la pasaba a `READ_ONLY`,
  `CourseCohortEventsConsumer.java:161-162`). Vale para cualquiera, alumno o personal (moderar, armar
  foros, votar, responder), y también para lo que estaba en curso cuando se archivó: no confirma nada
  después del archivo (aclarado después de la revisión, hallazgo A2).

**Foro**

- Lo crea el personal. Título de 1 a 150, descripción de hasta 400, hasta 50 foros por cohorte
  (`com/forums/dtos/CreateForumRequest.java:31-37`, `com/forums/services/ForumService.java:36`).
- Se edita, se ordena y se archiva. En un foro archivado no se publica; lo que tiene se sigue viendo.

**Publicación (pregunta)**

- En un foro no archivado. Título de 10 a 255, cuerpo Markdown de hasta 30.000, hasta 5 etiquetas
  (`com/posts/dtos/CreateQuestionRequest.java:20-29`).
- Etiqueta: hasta 50 caracteres **después de normalizarla** (sin tildes, en minúsculas, espacios y
  `_` como `-`), como el viejo (`com/posts/validation/TagNameValidator.java:13`,
  `com/forums/domain/TagNormalizer.java:194-205`). Una etiqueta repetida en la misma publicación
  cuenta una vez.
- Estado: abierta, cerrada o bloqueada. Cerrada no recibe respuestas; bloqueada no recibe
  respuestas, comentarios ni votos y su autor no la edita (`com/posts/services/AnswerService.java:159-161`,
  `com/posts/services/VoteService.java:221`, `com/posts/services/PostEditService.java:294`).
- *Cambia:* no hay tipo "resolución de desafío" en esta spec (va a `community-resoluciones`).

**Respuesta y comentario**

- Respuesta: Markdown de hasta 30.000 (`com/posts/dtos/CreateAnswerRequest.java:18`), solo en una
  publicación abierta.
- Comentario: Markdown de hasta 1.000 (`com/posts/dtos/CreateCommentRequest.java:18`), sobre una
  publicación o una respuesta; no hay comentarios de comentarios. *Cambia:* hasta 100 comentarios
  por publicación o respuesta (409 al pasarse); el viejo no tenía tope.

**Votos y respuesta aceptada**

- Un voto por persona: +1 o -1, en publicaciones y respuestas. Repetir el mismo voto lo retira;
  votar al revés lo invierte. No se vota lo propio (`VoteService.java:216`) ni lo bloqueado
  (`:221`). El puntaje es la suma.
- Solo el autor de la pregunta acepta una respuesta, y nunca la propia
  (`com/posts/services/AnswerGuards.java:144-163`). Aceptar la misma otra vez la quita; aceptar otra
  reemplaza a la anterior (`com/posts/services/AnswerAcceptance.java:143-161`).

**Lo propio**

- El autor edita su publicación (título, cuerpo, etiquetas), su respuesta y su comentario, sin
  límite de tiempo (`com-props:191-194`: ventana 0 = sin límite).
- El autor borra lo suyo. El borrado es lógico: deja de verse para todos
  (`PostEditService.java:234`, `:264`).
- *Cambia:* el personal no edita ni borra lo ajeno: lo oculta. El viejo dejaba al personal editar
  el cuerpo ajeno con motivo y borrar (`PostEditService.java:298-312`); sin el historial de
  versiones, una edición ajena no deja rastro.

**Contenido activo** (`AGENTS.md`, "Cómo se trabaja" n.º 7)

- Lo que escribe un usuario se guarda como lo escribió (Markdown) y se devuelve también convertido a
  HTML por **un solo punto**, `CommunityMarkdown`, con un parser de Markdown (CommonMark):
  - el HTML que el autor escribe dentro del Markdown se muestra como texto, nunca como etiquetas;
  - un enlace o una dirección se dibuja solo si su esquema está en la lista: `http`, `https`, o una
    ruta que empieza con `/`; cualquier otro (`javascript:`, `data:`, `vbscript:`, con mayúsculas,
    con entidades o con espacios) queda como texto;
  - las imágenes se dibujan como enlace, no como `<img>`;
  - todo enlace lleva `rel="nofollow noopener noreferrer"`.
- El extracto del listado es texto plano de hasta 200 caracteres, sacado del árbol del Markdown, no
  del texto crudo (`com/posts/util/MarkdownExcerpt.java:14`).
- *Cambia:* el viejo aceptaba HTML y lo guardaba sin revisar; el que limpiaba era el front con
  `hast-util-sanitize` (`kit/markup-pipeline.ts:205-208`).

**Moderación**

- Moderan el personal de la cohorte con papel de gestor o docente y, en cualquier cohorte, el
  administrador y el gestor de la organización (`com/cohorts/services/CommunityRole.java:35-37`,
  `com/cohorts/services/CohortPermissionService.java:94-96`). El docente de solo lectura no modera.
- Acciones: ocultar y restaurar (publicación, respuesta, comentario); cerrar y reabrir, bloquear y
  desbloquear (publicación). Ocultar, cerrar y bloquear piden un motivo de hasta 500
  (`com/moderation/domain/ModerationAction.java:10-49`, `com/moderation/dtos/ModerationActionRequest.java:31`).
- **Sello docente:** un moderador valida una publicación o una respuesta y puede quitar la
  validación (`com-mig/V1__initial_schema.sql:71-129`, `is_teacher_validated`).
- Lo oculto no aparece en ningún listado; lo ven abierto los moderadores y su autor, marcado como
  oculto (`com/posts/services/PostVisibilityService.java:105-107`, `:117-120`;
  `PostVisibilitySql.java:13-14`).
- Cada acción de moderación queda registrada con quién, cuándo, qué y el motivo
  (`com/moderation/services/ModerationActionApplier.java:143-151`).

**Reportes**

- Cualquier miembro reporta una publicación, respuesta o comentario: motivo `SPAM`, `OFFENSIVE`,
  `INAPPROPRIATE` u `OTHER`, y descripción de hasta 500, obligatoria con `OTHER`
  (`com/moderation/services/ReportService.java:123-153`, `com/moderation/dtos/CreateReportRequest.java:33`).
  *Cambia:* sale `DUPLICATE` como motivo, porque no hay duplicados en esta spec.
- Un mismo miembro no tiene dos reportes pendientes sobre lo mismo (`com-mig/V19__unique_pending_report.sql:22-24`, único parcial).
- Un moderador lo resuelve (`RESOLVED`) o lo descarta (`DISMISSED`) con notas obligatorias de hasta
  500 (`com/moderation/dtos/ResolveReportRequest.java:22-32`).

## Quién puede qué

En el viejo, el papel en la comunidad salía de la membresía en la cohorte, salvo que la cuenta
tuviera `community.cohort-oversight.read` (ADMIN y GESTOR: `reg` sección `community-service`), que
entraba como personal a cualquier cohorte de su organización (`CohortPermissionService.java:87-116`).
La matriz era `com/cohorts/security/CohortPermissions.java:60-78`: cualquier miembro (también el
docente de solo lectura) publica, responde y vota; el personal y el alumno moderador moderan;
solo el personal valida, bloquea, destaca, designa moderadores y crea foros; ven la auditoría el
personal y el docente de solo lectura.

| Acción | Quién |
|---|---|
| Ver la comunidad, los foros, las publicaciones y responder, comentar, votar, reportar | alumno validado de la cohorte; cualquier papel en la cohorte (también solo lectura); administrador y gestor de la organización |
| Aceptar una respuesta | el autor de la pregunta |
| Editar y borrar | el autor, lo suyo |
| Crear, editar, ordenar y archivar foros | papel de gestor o docente en la cohorte; administrador y gestor de la organización |
| Moderar (ocultar, restaurar, cerrar, bloquear, validar) y ver y resolver los reportes | papel de gestor o docente en la cohorte; administrador y gestor de la organización |
| Ver el registro de moderación | quien modera y el docente de solo lectura (`CohortPermissions.java:77`) |

Una cuenta de la organización sin lugar en la cohorte recibe 403; una cohorte de otra organización,
en borrador o dada de baja, 404.

## Criterios de aceptación

**Comunidad y foros**

1. Dado un alumno validado de una cohorte activa, cuando pide su comunidad, entonces recibe 200 con
   su papel (`MEMBER`) y que no es de solo lectura; un alumno pendiente o retirado recibe 403.
2. Dada una cohorte en borrador o dada de baja, cuando cualquiera pide su comunidad, entonces recibe
   404.
3. Dado un docente con papel, cuando crea un foro, entonces recibe 201; un alumno recibe 403; el
   foro 51 de la cohorte, 409; un título de 151 caracteres, 400 (150 pasa).

**Publicaciones, respuestas y comentarios**

4. Dado un alumno, cuando publica una pregunta con título de 255, cuerpo de 30.000 y 5 etiquetas,
   entonces recibe 201; con título de 9 o de 256, cuerpo de 30.001 o 6 etiquetas, 400. Una etiqueta
   de 50 caracteres después de normalizar pasa, también en hangul y con `İ`; una de 51, 400.
5. Dada una publicación, cuando otro alumno responde y un tercero comenta la respuesta, entonces el
   hilo muestra la respuesta con su comentario y se publican `AnswerPosted` y `CommentPosted`.
6. Dada una publicación cerrada o bloqueada, cuando alguien responde, entonces recibe 409; bloqueada,
   comentar y votar también dan 409.
7. Dada una publicación con 100 comentarios, cuando llega el 101, entonces recibe 409.
8. Dado el autor, cuando edita o borra lo suyo, entonces pasa; otro alumno o un docente reciben 403.
   Lo borrado no aparece en el listado ni en el hilo.

**Votos y respuesta aceptada**

9. Dado un alumno, cuando vota +1 una respuesta ajena, entonces el puntaje sube 1; votar +1 otra vez
   lo retira; votar -1 lo deja en -1. Votar lo propio da 409.
10. Dados dos votos a la vez de dos alumnos sobre la misma respuesta, entonces el puntaje queda en 2.
11. Dado el autor de la pregunta, cuando acepta una respuesta ajena, entonces queda aceptada y se
    publica `AnswerAccepted`; aceptar otra la reemplaza; aceptar la propia da 409; otro alumno recibe
    403.

**Contenido activo**

12. Dado un cuerpo con `<script>alert(1)</script>`, `<img src=x onerror=alert(1)>`,
    `<svg onload=alert(1)>`, `[a](javascript:alert(1))`, `[a](JaVaScRiPt:alert(1))`,
    `[a](java&#115;cript:alert(1))`, `[a]( javascript:alert(1))`, `<javascript:alert(1)>`,
    `[a](data:text/html,…)`, `[a](vbscript:…)`, una referencia `[a]: javascript:…` o
    `![x](https://ejemplo.test/a.png)`, entonces el `bodyHtml` no tiene ninguna etiqueta fuera de la
    lista, ningún atributo `on…`, ningún `href` que no sea `http`, `https` o una ruta `/…`, y ningún
    `<img>`.
13. Dado `[apunte](https://ejemplo.test/apunte)` y `[tema](/community/posts/…)`, entonces el
    `bodyHtml` tiene los dos enlaces con `rel="nofollow noopener noreferrer"`.
14. Dado un cuerpo de 30.000 caracteres de Markdown, entonces el extracto del listado es texto plano de
    hasta 200 caracteres sin marcas de Markdown ni etiquetas.

**Moderación y reportes**

15. Dado un docente con papel, cuando oculta una respuesta con motivo, entonces deja de verse para
    los alumnos, su autor la ve marcada como oculta, queda en el registro de moderación y se publica
    `ContentHidden`; sin motivo, 400; restaurarla la vuelve a mostrar.
16. Dado un docente de solo lectura o un alumno, cuando intenta moderar, entonces recibe 403; el
    administrador y el gestor de la organización sin papel en la cohorte, 200.
17. Dado un alumno, cuando reporta un comentario con `OTHER` sin descripción, recibe 400; con
    descripción, 201 y se publica `ReportCreated`; reportarlo de nuevo con el primero pendiente, 409.
18. Dado un moderador, cuando resuelve el reporte con notas, entonces queda `RESOLVED` y se publica
    `ReportResolved`; sin notas, 400; un alumno no ve la lista de reportes (403).
19. Dado un moderador, cuando valida una respuesta, entonces queda validada y se publica
    `ContentValidated`; un alumno recibe 403.

**Solo lectura y aislamiento**

20. Dada una cohorte archivada, cuando un alumno publica, responde, comenta, vota o reporta, entonces
    recibe 409; leer sigue andando.
21. Dadas dos organizaciones, cuando una pide la comunidad, un foro, una publicación o un reporte de
    una cohorte de la otra, entonces recibe 404.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
