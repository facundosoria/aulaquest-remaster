# La campana (avisos de cada cuenta)

Cada cuenta tiene una campana: ve sus avisos del más nuevo al más viejo, cuántos le faltan leer, y marca uno o
todos como leídos. Los avisos los escriben solos los oyentes de `notifications` cuando pasa algo en otro módulo.

## Partes

- **Ver la campana.** `GET /api/v1/notifications?unreadOnly=&page=&size=`: una página de `{id, kind, category,
  title, body, link, createdAt, readAt}`, del más nuevo al más viejo. `size` va de 1 a 100 (20 si no se dice) y
  `page` desde 0; fuera de rango es 400.
- **Contador.** `GET /api/v1/notifications/unread-count` → `{count}`. No hay tiempo real: el front lo pregunta cada
  tanto.
- **Marcar uno.** `POST /api/v1/notifications/{id}/read` → el aviso con su `readAt`. Marcar uno que ya estaba leído
  no cambia la hora. Un aviso de otra cuenta o de otra organización responde 404, como si no existiera.
- **Marcar todos.** `POST /api/v1/notifications/read-all` → `{updated}` (los que cambió; los ya leídos no cuentan).
- **Retención.** Todos los días a las 4:00 se borran los avisos leídos hace más de 90 días; los no leídos no se
  borran nunca (`NotificationRetentionJob`).
- **Los avisos.** Texto plano (sin HTML ni Markdown) de hasta 120 caracteres el título y 500 el cuerpo; lo que no
  entra se corta con «…». `link` es una ruta del front armada con ids de una lista cerrada, o `null`; nunca viene
  de un evento.

| Aviso (`kind`) | Lo dispara (evento, después del commit) | A quién | Referencia (el mismo hecho no da dos avisos) |
|---|---|---|---|
| `CHALLENGE_PUBLISHED` | `challenges` `ChallengePublished` | cada alumno validado de la cohorte | el desafío |
| `ATTEMPT_GRADED` | `challenges` `AttemptGraded` | el alumno del intento (sin la nota) | el intento |
| `ATTEMPT_CORRECTED` | `challenges` `AttemptCorrected` (corregir o anular) | el alumno del intento (sin las notas, el motivo ni quién) | la revisión: un aviso por cambio |
| `COINS_GRANTED` | `economy` `CoinsMoved` `MANUAL_GRANT_CREDIT` | el alumno | el asiento |
| `COINS_REMOVED` | `economy` `CoinsMoved` `MANUAL_GRANT_DEBIT` | el alumno | el asiento |
| `COINS_GRANT_VOIDED` | `economy` `CoinsMoved` `REVERSAL` | el alumno | el asiento |
| `COMMUNITY_ANSWER` | `community` `AnswerPosted` | el autor de la publicación | la respuesta |
| `COMMUNITY_COMMENT` | `community` `CommentPosted` | el autor de lo comentado | el comentario |
| `COMMUNITY_ANSWER_ACCEPTED` | `community` `AnswerAccepted` | el autor de la respuesta | la respuesta |
| `COMMUNITY_VALIDATED` | `community` `ContentValidated` | el autor | el contenido |
| `COMMUNITY_HIDDEN` | `community` `ContentHidden` | el autor, con el motivo | la acción de moderación |
| `COMMUNITY_REPORT` | `community` `ReportCreated` | el personal de la cohorte con papel de gestor o docente | el reporte |
| `COMMUNITY_REPORT_RESOLVED` | `community` `ReportResolved` | quien reportó | el reporte |
| `TERMS_PUBLISHED` | `identity` `TermsPublished` | cada cuenta activada de la organización, menos quien publicó; de a 500 | la organización y el número de versión |

Nadie se avisa a sí mismo (quien responde su publicación, se da monedas, valida o resuelve lo suyo). No avisan:
una compra, el premio de un desafío, las vidas, ni los eventos de `courses` (`docs/specs/notifications/plan.md`,
"Eventos que no escucha").

## Cómo se llega

Pantalla (modo monolito): La campana y la pantalla de avisos consultan por sondeo.

Solo backend, con sesión de cualquier rol (`@Authenticated`: no hay permisos nuevos). Cada cuenta ve solo lo suyo.

Código: `backend/.../notifications` (`NotificationController`, `NotificationService`; `Inbox` es el único que
escribe avisos; `ChallengeNotices`, `CoinNotices` y `CommunityNotices` los arman a partir de los eventos, que
escuchan `ChallengeEvents`, `CoinEvents` y `CommunityEvents`; las reglas puras están en `domain/rules`:
`NotificationKind`, `NotificationTexts`, `NotificationLinks`).

## Cómo se prueba

Con la app en `local` (ver el README de esta carpeta), como el docente de `demo`:

```
# entrar como docente y como alumno (cada uno guarda sus cookies)
curl -c docente.txt -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"organization":"demo","email":"docente@demo.test","password":"aulaquest-demo"}'
curl -c alumno.txt  -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"organization":"demo","email":"alumno@demo.test","password":"aulaquest-demo"}'
```

1. El docente arma una cohorte con el alumno validado y publica un desafío (ver [`cohortes.md`](cohortes.md),
   [`inscripcion.md`](inscripcion.md) y [`desafios.md`](desafios.md)): `ChallengePublished` da `CHALLENGE_PUBLISHED`.
2. El alumno mira la campana:
   `curl -b alumno.txt localhost:8080/api/v1/notifications/unread-count` → `{"count":1}`;
   `curl -b alumno.txt localhost:8080/api/v1/notifications` → el aviso con su `link`.
3. `curl -b alumno.txt -X POST localhost:8080/api/v1/notifications/<id>/read` → `readAt` con hora; el contador da 0.
   El mismo id con la sesión del docente es 404.
4. Las respuestas y comentarios de la comunidad y los reportes se prueban con [`comunidad.md`](comunidad.md): un
   alumno responde la pregunta de otro y el autor ve `COMMUNITY_ANSWER`; un alumno reporta y el docente de la
   cohorte ve `COMMUNITY_REPORT`.

Tests de integración (`./mvnw verify -Dmodulo=notifications`): `CampanaIT`, `AvisoDeTerminosIT`, `RetencionCampanaIT`,
`HoraDespuesDelBloqueoCampanaIT`, `AvisosDesafiosYMonedasIT`, `AvisosComunidadIT`, `AvisosIT`,
`AislamientoCampanaIT`,
`AvisoDeCorreccionIT`; las reglas puras, `NotificationTextsTest`, `NotificationLinksTest`, `NotificationKindTest`.

## Qué prueba que funciona

- El alumno ve el aviso en la campana con el texto del desafío y un `link` que es una ruta (`/courses/…`), no una
  dirección; el contador baja al marcarlo.
- Otra cuenta, aunque sea de la misma organización, no puede verlo ni marcarlo.
- En `notifications_notification` queda una fila por aviso (`organization_id`, `recipient_id`, `kind`,
  `reference_id`); repetir el evento no suma otra.

## Cuidados

- Un aviso que falla no rompe el pedido que lo causó: el oyente deja una línea en el log
  (`notifications no pudo avisar por …`, con el tipo de evento y los ids) y el aviso se pierde sin reintento. El
  hecho sigue visible en su pantalla.
- El aviso sale después del commit y en el mismo hilo del pedido: publicar un desafío espera a que se escriban los
  avisos de toda la cohorte.
- Los avisos de la campana no salen por correo. El correo es otra cosa (bandeja de salida en `platform`): ver la
  línea sobre la bandeja en [`segundo-factor.md`](segundo-factor.md) y [`clave.md`](clave.md).
- Todavía no hay preferencias para apagar avisos ni tiempo real (`docs/specs/notifications/spec.md`, "Fuera de
  alcance").
