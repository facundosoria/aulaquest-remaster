# Términos legales

El administrador de una organización escribe el texto que le da la institución y lo publica. Lo publicado no se edita ni
se borra. Cualquiera lo puede leer y quien tiene sesión lo puede aceptar. Se pide al activar la cuenta, y a quien ya
estaba se le da un plazo y después se lo frena hasta que acepte (`docs/specs/identity-terminos`).

## Partes

- El borrador, uno por organización: `GET`, `PUT` y `DELETE /api/v1/terms/draft`. Cambiar y descartar mandan el `id` y la
  `revision` del que se leyó.
- Publicar: `POST /api/v1/terms/versions` con `{draftId, draftRevision, graceDays?, accept: true}`. Guarda la versión y la
  aceptación de quien publica.
- Las publicadas, para el administrador: `GET /api/v1/terms/versions` con cuántas cuentas activadas aceptaron esa o una
  posterior (`accepted`) y a cuántas les falta (`missing`).
- Leer, sin sesión: `GET /api/v1/auth/terms?organization=` (la vigente; sin texto, `{"version": null}`) y
  `GET /api/v1/auth/terms/{n}?organization=`.
- Aceptar y ver lo aceptado: `POST` y `GET /api/v1/auth/terms/acceptances`. El `POST` lleva `{version}`.
- Publicar anuncia `identity.spi.event.TermsPublished`.
- Activar (`POST /api/v1/auth/activation`) lleva `termsVersion` si hay texto publicado, y guarda la constancia junto
  con la activación. `aulaquest.identity.terms.enforced=false` apaga la exigencia.

- El freno (`EndpointAccessInterceptor`, con `AuthenticatedUser.termsPending`): frenada, una persona solo anda por lo
  marcado `@AllowedBeforeTerms` (datos propios, cambiar la clave, aceptar y ver lo aceptado) y por su intento abierto
  (`@AllowedForOpenAttempt`, con `OpenAttempts` de `challenges`).
- A quien le falta aceptar, `GET /api/v1/auth/me` le dice `terms: {version, requiredFrom, blocking}`; vencida la fecha
  más cercana de lo que le falta, queda frenado (`domain/TermsRule`). Aceptar tiene efecto en el pedido siguiente.

## Cómo se llega

Pantalla (modo monolito): Los términos de la organización se publican en `/admin/legal/terms`.

Pantalla (modo monolito): La aceptación de términos (`/accept-terms`) usa estas rutas.

Solo backend. El borrador, publicar y la lista de versiones, con la sesión de un administrador (permiso
`identity.accounts.create`); aceptar, con cualquier sesión; leer, sin sesión.

## Cómo se prueba

```
curl -b admin.jar -X PUT -H 'Content-Type: application/json' -d '{"content":"Texto de prueba"}' \
  http://localhost:8080/api/v1/terms/draft
curl -b admin.jar -H 'Content-Type: application/json' -d '{"draftId":"<id>","draftRevision":0,"accept":true}' \
  http://localhost:8080/api/v1/terms/versions
curl 'http://localhost:8080/api/v1/auth/terms?organization=demo'
curl -b alumno.jar -H 'Content-Type: application/json' -d '{"version":1}' \
  http://localhost:8080/api/v1/auth/terms/acceptances
```

Tests: `TerminosIT`, `AceptarTerminosIT`, `ConstanciaDeTerminosIT`, `PublicarTerminosIT`, `PublicarTerminosConcurrenteIT`, `ActivarConTerminosIT`, `EndpointsFrenadosIT`, `EndpointAccessInterceptorTest`, `FrenoDeTerminosIT`, `NadieAfueraIT`, `TerminarIntentoFrenadoIT`, `TermsRuleTest` y `TermsTextTest` (`./mvnw verify -Dmodulo=identity`).

De punta a punta, con la app levantada: `e2e/tests/terminos.spec.ts` (`cd e2e && npx playwright test`), en una organización
que crea él: publicar en `demo` dejaría a los demás recorridos con términos por aceptar.

## Qué prueba que funciona

- Publicar responde 201 `{version, content, summary, publishedAt, requiredFrom}` y el borrador deja de estar.
- Otro `id` u otra `revision` que la leída, 409. Sin aceptar, plazo fuera de 7 a 90 días, o sin resumen desde la segunda
  versión, 400.
- Aceptar la vigente es 204, también repetido; otra, 409 `terms-outdated` con `currentVersion`.
- Activar sin el número o con uno viejo: 409 `terms-outdated` y el mismo enlace sirve después. Con un enlace que no
  sirve, la respuesta es la de siempre.

## Cuidados

- El texto es simple: no se interpreta. Hasta 100.000 caracteres, sin caracteres de control salvo saltos de línea y
  tabulaciones.
- Ningún test, dato de ejemplo ni documento lleva un texto que parezca legal.
