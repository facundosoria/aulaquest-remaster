# Tareas: foros, preguntas y moderación de la cohorte

Identificador para el gate: `community/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo.
De T3 en adelante van de a una: comparten `community/application` y `community/api`.

Dependencias con otras specs: ninguna hacia adelante (usa `courses.spi` e `identity.spi`, que ya
están). `notifications/T6` espera a T4 y T5 de esta spec (los eventos). `testsupport/PostgresTestConfiguration.java`
lo tocan varias specs de la ola B: cada tarea solo suma un `@Bean` y no cambia los que ya están.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras y el conversor de Markdown

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/community/domain/rules`, sus tests unitarios, `backend/pom.xml` (solo
  sumar commonmark-java y, con alcance `test`, jsoup)
- **No puede tocar:** el resto de `community` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `CommunityMarkdown` (Markdown → HTML seguro y extracto de texto plano, plan
  "Enfoque"), `TagNames` (normalizar, clave, largo después de normalizar, sin repetir, hasta 5),
  `ContentLimits` (título, cuerpo, comentario, foro, descripción, motivo, notas, contando
  caracteres) y `VoteRules` (qué deja un voto nuevo sobre el que había: suma, retira, invierte).
- **Listo cuando:** criterios 12 a 14 y la parte pura del 4 (`CommunityMarkdownTest`,
  `TagNamesTest`, `ContentLimitsTest`, `VoteRulesTest`) + gate en verde (completo: toca el `pom`).
- **Evidencia:** nombres de los tests; la lista de formas de romper el criterio 12 con el resultado
  de cada una; los bordes: título 10 y 255 sí, 9 y 256 no; cuerpo 30.000 sí y 30.001 no (también con
  emojis, que cuentan uno); etiqueta de 50 después de normalizar sí, también en hangul y con `İ`, 51
  no. Rotura a propósito: comparar el esquema sin pasar a minúsculas (pasa `JaVaScRiPt:`) y quitar
  `escapeHtml` (pasa `<script>`).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/community/domain` (menos `domain/rules`), `community/infrastructure`,
  `db/migration/community`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, `spi`
- **Qué hacer:** la migración con las nueve tablas del plan, sus `CHECK`, únicos e índices; las
  entities con `@TenantId`; `Post` sabe cerrarse, reabrirse, bloquearse, desbloquearse, ocultarse y
  aceptar una respuesta; los puertos en `domain/port`, con publicación y respuesta bloqueadas
  (`PESSIMISTIC_WRITE`).
- **Listo cuando:** `PostTest` en verde; la aplicación arranca sobre la base vacía (Hibernate valida
  el esquema); las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d community_post` en la base local; rotura a propósito:
  sacar `@TenantId` de una entity (falla `DataOwnershipTest`).

## T3 — Acceso, permisos y foros

- **Depende de:** T1, T2
- **Puede tocar:** `backend/**/community/**` (menos `spi`), `platform/spi/error/ProblemType.java`
  (solo una sección community nueva), tests de `community`
- **No puede tocar:** otros módulos (`courses` e `identity` se usan por su `spi` sin cambiarlos)
- **Qué hacer:** `CommunityAccess` (plan, "Enfoque"), `CommunityPermissions` y su
  `PermissionGrants`, los tres tipos de error, `GET /cohorts/{cohortId}` y los endpoints de foros.
- **Listo cuando:** criterios 1 a 3 + la parte de foros del 21 + gate en verde.
- **Evidencia:** resultado de `ComunidadIT` y `CommunityAccessTest` (la tabla "Quién puede qué" con
  los permisos reales de cada rol y cada papel); con `curl` contra la app levantada en `local`: el
  docente de `demo` crea un foro, el alumno validado ve la comunidad, un alumno pendiente recibe 403,
  una cohorte en borrador da 404.

## T4 — Publicaciones, respuestas, comentarios, votos y aceptar

- **Depende de:** T3
- **Puede tocar:** `backend/**/community/**`, `testsupport/PostgresTestConfiguration.java` (solo para
  registrar el oyente de prueba de `community.spi.event`), tests de `community`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** los endpoints de publicaciones, respuestas, comentarios, votos, aceptar y
  etiquetas del plan, con los bloqueos de fila de "Enfoque"; el listado con sus tres pestañas y el
  extracto; `bodyHtml` por `CommunityMarkdown` en cada respuesta; los eventos `AnswerPosted`,
  `CommentPosted` y `AnswerAccepted` y el `package-info` de `community.spi.event`.
- **Listo cuando:** criterios 4 a 11 + la parte de publicaciones del 21 + gate en verde.
- **Evidencia:** resultado de `PublicacionesIT` y `VotosIT`; la salida de la carrera del criterio
  10 (puntaje 2); el tiempo del listado con 1.000 publicaciones y de un hilo con 100 respuestas de
  30.000 caracteres (anotarlo en "Riesgos" del plan). Con `curl` contra `demo`: un alumno pregunta
  con `[a](javascript:alert(1))` en el cuerpo, otro responde, el primero acepta; el `bodyHtml` no
  tiene el enlace. Roturas a propósito: votar sin bloquear la respuesta (el 10 pierde un voto) y
  dejar votar lo propio (el 9 falla).

## T5 — Moderación, sello docente y reportes

- **Depende de:** T4
- **Puede tocar:** `backend/**/community/**`, tests de `community`
- **No puede tocar:** otros módulos, `ProblemType`, `testsupport/PostgresTestConfiguration.java`
- **Qué hacer:** los endpoints de moderación, validación, reportes y registro de moderación del plan;
  lo oculto fuera de los listados y visible para su autor y los moderadores; los eventos
  `ContentValidated`, `ContentHidden`, `ReportCreated` y `ReportResolved`.
- **Listo cuando:** criterios 15 a 20 + gate en verde.
- **Evidencia:** resultado de `ModeracionIT`, `ReportesIT` y `SoloLecturaIT`; con `curl` contra
  `demo`: un alumno reporta, el docente ve el reporte, oculta el contenido con motivo y resuelve el
  reporte; el autor ve su contenido marcado como oculto y otro alumno ya no lo ve; el docente de solo
  lectura recibe 403 al moderar. Roturas a propósito: dejar moderar al docente de solo lectura (el 16
  falla) y mostrar lo oculto en el listado al autor (el 15 falla).

## T6 — Aislamiento, mapa y cierre

- **Depende de:** T5
- **Puede tocar:** tests de `community`, `docs/mapa-funcionalidades` (archivo nuevo `comunidad.md` y
  su fila en el `README`)
- **No puede tocar:** código de producción (si hace falta, se avisa y se anota acá)
- **Qué hacer:** `AislamientoComunidadIT` completo con dos organizaciones (criterio 21); la entrada
  del mapa: foros, preguntas, votos, moderación, reportes, qué es de solo lectura y cómo se prueba en
  `local`.
- **Listo cuando:** criterio 21 + todos los anteriores siguen en verde + `git gate` en verde con el
  backend completo.
- **Evidencia:** resultado de `AislamientoComunidadIT`; el tiempo de `./mvnw verify -Dmodulo=community`
  y del gate completo; rotura a propósito: sacar `@TenantId` de `Post` (fallan `DataOwnershipTest` y
  el 21).
