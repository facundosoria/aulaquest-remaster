# Comunidad de la cohorte (foros, preguntas, votos, moderación y reportes)

Cada cohorte activa tiene una comunidad privada: el personal arma foros, los alumnos validados preguntan,
responden, comentan, votan y aceptan la mejor respuesta, y el personal oculta, cierra, bloquea, valida
(sello docente) y resuelve los reportes de los miembros. Con la cohorte archivada, la comunidad es de solo
lectura.

## Partes

- **Comunidad y foros.** `GET /api/v1/community/cohorts/{cohortId}` (el papel de quien pregunta: `MODERATOR`,
  `READ_ONLY_STAFF` o `MEMBER`, si es de solo lectura y qué puede hacer), `GET .../forums`, `POST .../forums`,
  `PATCH /forums/{id}`, `PUT .../forums/order`, `POST /forums/{id}/archive`. Hasta 50 foros por cohorte
  (el archivado cuenta); título de hasta 150 caracteres, descripción de hasta 400.
- **Publicaciones.** `GET .../cohorts/{id}/posts?forumId=&tag=&tab=&page=&size=` (pestañas `RECENT`,
  `UNANSWERED`, `POPULAR`; extracto de texto plano de hasta 200 caracteres), `GET .../cohorts/{id}/tags`,
  `POST /forums/{id}/posts` (título 10 a 255, cuerpo hasta 30.000, hasta 5 etiquetas de hasta 50 caracteres),
  `GET`, `PATCH` y `DELETE /posts/{id}`.
- **Respuestas y comentarios.** `GET`/`POST /posts/{id}/answers`, `PATCH`/`DELETE /answers/{id}`,
  `POST /posts/{id}/comments`, `POST /answers/{id}/comments`, `PATCH`/`DELETE /comments/{id}` (hasta 1.000
  caracteres; hasta 100 comentarios por publicación o por respuesta).
- **Votos y aceptar.** `PUT /posts/{id}/vote` y `PUT /answers/{id}/vote` con `{"value": 1 | -1}` (repetir el
  voto lo retira; lo propio es 409); `POST /answers/{id}/accept` (solo quien preguntó; repetir la quita).
- **Moderación.** `POST /posts|answers|comments/{id}/moderation` con `{"action", "reason"}`: `HIDE`, `RESTORE`
  y, solo en publicaciones, `CLOSE`, `REOPEN`, `LOCK`, `UNLOCK`; ocultar, cerrar y bloquear piden motivo
  (hasta 500). `POST`/`DELETE /posts|answers/{id}/validation` da y quita el sello docente.
  `GET .../cohorts/{id}/moderation-actions` es el registro, lo último primero.
- **Reportes.** `POST /posts|answers|comments/{id}/reports` con `{"reason": SPAM | OFFENSIVE | INAPPROPRIATE |
  OTHER, "description"}` (con `OTHER` la descripción es obligatoria; hasta 500); `GET .../cohorts/{id}/reports?status=`
  (pendientes si no se dice); `POST /reports/{id}/resolve` con `{"status": RESOLVED | DISMISSED, "notes"}`
  (notas de 1 a 500). Resolver uno cierra con lo mismo los demás pendientes sobre la misma cosa.
- **Texto.** El cuerpo se escribe en Markdown y se devuelve como `body` (para editar) y `bodyHtml` (para
  mostrar). El HTML y los enlaces que no sean `http`, `https` o una ruta `/…` salen como texto; las imágenes
  son enlaces; todo enlace lleva `rel="nofollow noopener noreferrer"`. Un solo punto lo hace:
  `domain/rules/CommunityMarkdown`.
- **Eventos** (`community.spi.event`, después del commit; los usa `notifications`): `AnswerPosted`,
  `CommentPosted`, `AnswerAccepted`, `ContentValidated` (solo al dar el sello), `ContentHidden`,
  `ReportCreated`, `ReportResolved` (uno por cada reporte cerrado).

## Cómo se llega

Pantalla (modo monolito): La moderación y los reportes usan las pantallas de comunidad.

Pantalla (modo monolito): Las pantallas de foros y publicaciones ocultan lo que el monolito no tiene.

Pantalla (modo monolito): Los foros y las publicaciones pasan por `core/monolith/adapters/community.adapter.ts`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)). Quién puede qué se decide con dos cosas:
el permiso de la sesión y el papel en la cohorte, que `community` le pregunta a `courses` en cada pedido.

| Quién | Qué puede |
|---|---|
| Alumno validado de la cohorte (papel `MEMBER`) | Leer; publicar, responder, comentar, votar, reportar; editar y borrar lo suyo; aceptar si preguntó. No arma foros, no modera (403) |
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte (`MODERATOR`) | Todo lo anterior, más armar foros, moderar, validar, ver y resolver reportes y ver el registro |
| Docente con papel `PROFESSOR_READ_ONLY` (`READ_ONLY_STAFF`) | Participar como un miembro y ver el registro; armar foros, moderar o ver los reportes es 403 |
| Administrador y gestor de la organización | Moderan y arman foros en cualquier cohorte de su organización, sin papel en ella |
| Alumno pendiente o retirado, cuenta sin lugar en la cohorte | 403 |
| Cualquiera, con una cohorte en borrador, dada de baja, inexistente o de otra organización | 404 |

Con la cohorte archivada, escribir y moderar es 409 `community-read-only`; leer (el hilo, el listado, el
registro, los reportes) sigue andando. Un foro archivado frena lo que se escribe en él (409) pero no la
moderación ni los reportes. Una publicación cerrada no recibe respuestas; una bloqueada tampoco recibe
comentarios ni votos y su autor no la edita (409 `post-not-open`, con el `status`).

Código: `backend/.../community` (`PostController`, `AnswerController`, `CommentController`, `ForumController`,
`ModerationController`, `ReportController`; `PostService`, `AnswerService`, `CommentService`, `VoteService`,
`ModerationService`, `ReportService`, `CommunityAccess`, `ContentLocks`; las reglas en `domain/rules`; los
permisos en `domain/CommunityStanding` e `infrastructure/CommunityPermissionGrants`; la migración
`db/migration/community`).

## Cómo se prueba

Con la app en `local`, como `docente@demo.test`, `alumno@demo.test` y `gestor@demo.test` (cookies en
`docente.jar`, `alumno.jar`, `gestor.jar`; ver [`README.md`](README.md)), en una cohorte activa del docente
con el alumno validado (ver [`inscripcion.md`](inscripcion.md)):

```
# el docente arma un foro; el alumno pregunta; el gestor responde
curl -b docente.jar -H 'Content-Type: application/json' -d '{"title":"Dudas"}' http://localhost:8080/api/v1/community/cohorts/<cohorte>/forums
curl -b alumno.jar -H 'Content-Type: application/json' \
  -d '{"title":"Una pregunta de prueba","body":"Como [va](javascript:alert(1)) esto?","tags":["java"]}' \
  http://localhost:8080/api/v1/community/forums/<foro>/posts
curl -b gestor.jar -H 'Content-Type: application/json' -d '{"body":"Asi."}' http://localhost:8080/api/v1/community/posts/<post>/answers
# el alumno reporta; el docente ve el reporte, oculta con motivo y resuelve
curl -b alumno.jar -H 'Content-Type: application/json' -d '{"reason":"SPAM"}' http://localhost:8080/api/v1/community/answers/<respuesta>/reports
curl -b docente.jar http://localhost:8080/api/v1/community/cohorts/<cohorte>/reports
curl -b docente.jar -H 'Content-Type: application/json' -d '{"action":"HIDE","reason":"Fuera de tema"}' \
  http://localhost:8080/api/v1/community/answers/<respuesta>/moderation
curl -b docente.jar -H 'Content-Type: application/json' -d '{"status":"RESOLVED","notes":"Ocultada"}' \
  http://localhost:8080/api/v1/community/reports/<reporte>/resolve
```

"Otro alumno no la ve" se prueba con `alumno2@demo.test` (`e2e/tests/comunidad.spec.ts`); la
evidencia de la corrida está en `docs/specs/community/tareas.md`. Los tests que lo recorren, desde `backend/`:
`./mvnw verify -Dmodulo=community` (unos 75 s): `ComunidadIT`, `PublicacionesIT`, `VotosIT`, `ModeracionIT`,
`ReportesIT`, `SoloLecturaIT`, `AislamientoComunidadIT`, `HoraDespuesDelBloqueoComunidadIT`, más los unitarios
de `domain` (`CommunityMarkdownTest`, `TagNamesTest`, `ContentLimitsTest`, `VoteRulesTest`, `PostTest`,
`CommunityAccessTest`).

## Qué prueba que funciona

- El alumno publica `[va](javascript:alert(1))`: el `bodyHtml` no tiene ese enlace (queda el texto), y
  `<script>` sale escapado como texto.
- El alumno reporta una respuesta: 201 `PENDING`; repetirlo con el primero pendiente, 409; `OTHER` sin
  descripción, 400. El docente la ve en la lista con el extracto.
- El docente oculta con motivo: 200, `hidden: true`; sin motivo, 400; otra vez, 409. Otro alumno ya no la ve
  en las respuestas; su autor y quien modera la ven con `hidden: true`. La línea queda en
  `moderation-actions` y `community_moderation_action`.
- Resolver con notas: `RESOLVED` con `resolvedBy` y `resolvedAt`; otra vez, 409; un alumno, 403.
- Dar el sello docente: `validated: true`; darlo otra vez, 200 sin otra línea en el registro.
- Con la cohorte archivada: publicar, responder, comentar, votar, reportar, ocultar, validar y resolver dan
  409 `community-read-only`; el hilo, el listado, el registro y los reportes se leen (200).

## Cuidados

- La comunidad no existe en una cohorte en borrador o dada de baja (404), y no hay tabla ni evento que la
  abra: se resuelve en cada pedido con `courses.spi`.
- Todo lo que cambia algo compartido (puntaje, cupo de comentarios, estado, aceptada, reporte pendiente, el
  foro) se toma con bloqueo de fila y se relee: la hora y la decisión son de después de esperar. Editar,
  ordenar y archivar foros bloquean el foro (ordenar, todos los de la cohorte): una edición a la vez que un
  archivo no lo desarchiva.
- Dos pedidos iguales a la vez se ordenan. Ocultar, reportar o resolver lo mismo dejan una sola fila y un solo
  evento (el segundo es 409); dar el sello dos veces deja una sola línea (el segundo es 200 sin cambios).
- **Votar y aceptar no son idempotentes**, como pide la spec (criterios 9 y 11) y hacía el viejo: repetir el
  mismo voto lo retira y aceptar la que ya está aceptada la quita. Dos votos iguales de la misma persona a la
  vez se ordenan y el segundo retira el primero: el puntaje vuelve a 0 y no queda fila
  (`VotosIT.el_mismo_voto_pedido_dos_veces_a_la_vez_deja_el_puntaje_igual_a_la_suma_de_los_votos`). Un
  cliente que reintenta un voto deshace el primero.
- Cualquier escritura, del alumno o del personal, toma la cohorte para compartir al final: un archivo de la
  cohorte espera a lo que está en curso, y lo que llega después es 409 `community-read-only`.
- Ocultar no libera el lugar del tope de comentarios; borrar sí. Lo borrado no se ve nunca ni se modera.
- El personal no edita ni borra lo ajeno: lo oculta. El autor no edita ni borra lo que la moderación ocultó.
- Alumnos moderadores, resoluciones de desafíos, duplicados, destacados, búsqueda de texto y adjuntos del
  sistema viejo no están: son especificaciones aparte (`docs/specs/community/spec.md`, "Fuera de alcance").
- Cada cohorte y cada organización es un mundo: con el id de lo de otra organización, todo es 404.
