# Desafíos

El docente crea un desafío en una cohorte, lo configura en borrador, lo publica (con su contenido
listo) y lo archiva; el alumno ve los publicados de las cohortes que cursa.

## Partes

- Listar: `GET /api/v1/challenges/cohorts/{cohortId}/challenges` (el personal ve todos los estados;
  el alumno, solo los publicados, con `freeAttemptsLeft`).
- Crear: `POST /api/v1/challenges/cohorts/{cohortId}/challenges` con `{kind, title, description,
  difficulty, mandatory, retries, approvalThreshold, timeLimitMinutes, dueAt, coins, xp,
  countedAttempt, correctionRelease}` (201, en borrador). Por omisión: optativo, 0 reintentos, umbral
  60, `BEST`, `ON_PASS`; `kind` es `THEORETICAL` o `PRACTICAL`, con la misma configuración; monedas de `PAR-03` y XP de `PAR-01` al abrir cada intento.
- Ver: `GET /api/v1/challenges/challenges/{id}`. Editar: `PATCH` (solo en borrador; un campo ausente
  queda como estaba; `kind` no cambia).
- Publicar: `POST .../challenges/{id}/publish`. Pide el contenido listo al módulo del tipo
  (`ChallengeContent.notReadyReason`), lo congela (`freeze`) y congela la versión 1 de la
  configuración. Sin módulo para el tipo, 409 `content-not-ready` con `reason: NO_CONTENT_MODULE` (hoy,
  cualquier práctico); un teórico sin composición, `NO_COMPOSITION`.
- Archivar: `POST .../challenges/{id}/archive` (desde borrador o publicado; con intentos abiertos,
  409 con `reason: OPEN_ATTEMPTS`).
- Eventos después del commit: `ChallengePublished`, `ChallengeArchived`.

## Cómo se llega

Pantalla del docente para el modo monolito: `features/challenges/monolith/challenges-admin-page.component.ts`; su ruta llega con el camino del curso.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permiso | Qué puede |
|---|---|---|
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte | `challenges.challenges.write` | Todo |
| Administrador | `challenges.challenges.manage-all` | Todo, en cualquier cohorte de su organización |
| Docente de solo lectura en la cohorte | `challenges.challenges.read` | Ver |
| Alumno de la cohorte | — | Ver los publicados |
| Sin papel en la cohorte | — | 403 |

Topes (400): título de 1 a 100 caracteres, descripción hasta 20.000, monedas y XP de 0 a 100.000,
reintentos de 0 al techo de `PAR-13`, tiempo de 1 a 10.080 minutos, fecha límite futura, umbral de
0 a 100. Cohorte archivada: 409. Vale para crear, editar, publicar y archivar, también si el archivo de la cohorte está en curso
(`CohorteArchivadaIT`).

Código: `backend/.../challenges` (`ChallengeController`, `ChallengeService`, `ChallengesAccess`,
`ChallengeContents`; las reglas en `domain/rules`: `ChallengeSettings`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`), con una cohorte activa suya:

```
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"kind":"THEORETICAL","title":"Repaso","difficulty":"MEDIUM","approvalThreshold":50}' \
  http://localhost:8080/api/v1/challenges/cohorts/<cohorte>/challenges
curl -b docente.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<desafio>/publish
```

Sin composición, publicar da 409 `NO_COMPOSITION`; ver [`composicion-teorica.md`](composicion-teorica.md).
Tests: `DesafiosIT`, `ChallengeTest`, `ChallengeSettingsTest`, `ChallengesAccessTest`
(`./mvnw verify -Drapido=challenges`).

## Qué prueba que funciona

- Publicar responde 200 con `status: PUBLISHED`, `versionNumber: 1` y `publishedAt`; editarlo
  después da 409.
- El alumno lo ve en el listado de su cohorte; en borrador, no (404 al pedirlo por id).

## Cuidados

- En los tests de integración, `DesafiosIT.Contenido` (`@Primary`) reemplaza al contenido real solo
  para los desafíos que un test programó; el resto pasa por `theoretical`.
