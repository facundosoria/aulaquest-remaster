# Términos legales

El administrador de una organización escribe el texto que le da la institución y lo publica. Lo publicado no se edita ni
se borra. Todavía no hay forma de leerlo desde afuera, ni se pide al activar, ni frena a nadie
(`docs/specs/identity-terminos/tareas.md`).

## Partes

- El borrador, uno por organización: `GET`, `PUT` y `DELETE /api/v1/terms/draft`. Cambiar y descartar mandan el `id` y la
  `revision` del que se leyó.
- Publicar: `POST /api/v1/terms/versions` con `{draftId, draftRevision, graceDays?, accept: true}`. Guarda la versión y la
  aceptación de quien publica.

## Cómo se llega

Solo backend, con la sesión de un administrador (permiso `identity.accounts.create`).

## Cómo se prueba

```
curl -b admin.jar -X PUT -H 'Content-Type: application/json' -d '{"content":"Texto de prueba"}' \
  http://localhost:8080/api/v1/terms/draft
curl -b admin.jar -H 'Content-Type: application/json' -d '{"draftId":"<id>","draftRevision":0,"accept":true}' \
  http://localhost:8080/api/v1/terms/versions
```

Tests: `PublicarTerminosIT`, `PublicarTerminosConcurrenteIT` y `TermsTextTest` (`./mvnw verify -Dmodulo=identity`).

## Qué prueba que funciona

- Publicar responde 201 `{version, content, summary, publishedAt, requiredFrom}` y el borrador deja de estar.
- Otro `id` u otra `revision` que la leída, 409. Sin aceptar, plazo fuera de 7 a 90 días, o sin resumen desde la segunda
  versión, 400.

## Cuidados

- El texto es simple: no se interpreta. Hasta 100.000 caracteres, sin caracteres de control salvo saltos de línea y
  tabulaciones.
- Ningún test, dato de ejemplo ni documento lleva un texto que parezca legal.
