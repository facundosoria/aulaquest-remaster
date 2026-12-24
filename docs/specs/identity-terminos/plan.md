# Plan: términos legales

**Aprobada por el dueño (2026-12-24).** Rutas abreviadas como en `spec.md`.

## Enfoque

- **Vive en `identity`:** es una condición de la cuenta, y se mira donde ya se mira la clave inicial. No es un módulo nuevo
  (son los del plan) ni un parámetro de `administration`: un parámetro se edita, y esto no se puede editar.
- **Tres tablas, y lo publicado solo se inserta.** El borrador, que sí cambia, está en otra tabla: así la versión no
  necesita ningún método que la modifique.
- **Sin estados ni tarea programada.** La vigente es la de número más alto. "Obligatoria" sale de comparar `required_from`
  con la hora al leer. No hay nada que se pueda quedar sin correr.
- **El freno va en `EndpointAccessInterceptor`,** el único punto por el que pasa todo pedido con sesión, al lado del de la
  clave inicial. Primero la clave, después los términos. Un endpoint queda exento solo con la anotación
  `@AllowedBeforeTerms`: los que no la tienen, frenan.
- **El intento abierto se decide en ese mismo punto,** no en una lista de rutas. El endpoint lleva
  `@AllowedForOpenAttempt("attemptId")`, que dice de qué intento habla. La anotación sola no exime: con la persona frenada,
  el interceptor le pregunta a `OpenAttempts` si ese intento **es suyo y sigue abierto**, y solo entonces deja pasar. Puesta
  por error en otro endpoint abriría ese endpoint, pero solo para el intento propio en curso: por eso un test fija dónde está.
  Si el dato falta en la ruta, no es un id o nadie contesta, frena. **Si `OpenAttempts` lanza, la excepción no se atrapa para
  dejar pasar:** corta el pedido con un error, antes del endpoint.
  - `OpenAttempts` es un puerto de `platform.spi.security` que implementa `challenges`, como `RequestAuthenticator` lo
    implementa `identity`: `platform` no depende de nadie. Abierto es `OPEN` y **no** en corrección.
  - La consulta se hace solo si la persona está frenada: a los demás no les cuesta nada.
  - Hoy la llevan cuatro endpoints: `GET /challenges/attempts/{attemptId}` y `POST …/submit`, y
    `GET /theoretical/attempts/{attemptId}/questions` y `PUT …/answers/{position}`. `practical` la suma en `GET` y `PUT` de
    `…/workspace` cuando los haga.
  - **Qué lo prueba:** `EndpointsFrenadosIT` recorre los endpoints registrados en Spring, sin lista escrita a mano, y
    comprueba: los que no tienen anotación frenan; los que llevan `@AllowedForOpenAttempt` frenan con un intento
    ajeno, cerrado o en corrección; y todo endpoint con `{attemptId}` y permiso `*.attempts.self` la lleva. Esto último hace
    que `practical` no se la pueda olvidar. Además fija **dónde puede estar la anotación: solo en los cuatro previstos**. Esa
    sí es una lista escrita: puesta en el tutor, por ejemplo, da rojo. La tarea de `practical` que haga `…/workspace` suma ahí
    sus dos, y ninguna otra.
- **El dato se lee en cada pedido,** como los permisos: aceptar tiene efecto en el acto. Es una consulta más, por índice, en
  la transacción que `SessionService.authenticate` ya abre. **Trae solo el número más alto y la fecha más cercana de lo que
  falta, nunca el texto** (serían hasta 400 KB por pedido). Sin memoria intermedia; se mide en T5.
- **Aceptar es idempotente:** la clave única es cuenta y versión, y repetir da 204.
- **La clave inicial y los términos no se traban:** cambiar la clave está exento de los términos, y aceptar se puede después
  de cambiarla. El viejo tuvo que arreglar justo eso (`us/auth/controllers/AuthPrivateController.java:153-157`).

## Contratos

### API

| Endpoint | Acceso | Entra / sale |
|---|---|---|
| `GET /api/v1/auth/terms?organization=` | público | `{version, content, summary, publishedAt, requiredFrom}`; sin texto, `version: null` y lo demás no va |
| `GET /api/v1/auth/terms/{number}?organization=` | público | una versión publicada; 404 |
| `POST /api/v1/auth/activation` (existe) | público | suma `termsVersion`, opcional; 409 `terms-outdated` |
| `GET /api/v1/auth/me` (existe) | con sesión, exento | suma `terms: {version, requiredFrom, blocking}` si falta aceptar: la última versión, y la fecha más cercana de las que no aceptó. Si no falta, no va. La respuesta de entrar no lo trae |
| `POST /api/v1/auth/terms/acceptances` | con sesión, exento | `{version}` → 204; 409 `terms-outdated` |
| `GET /api/v1/auth/terms/acceptances?page=&size=` | con sesión, exento | página de `{version, acceptedAt}` propias |
| `GET`, `PUT`, `DELETE /api/v1/terms/draft` | administrador | `{id, revision, content, summary}`. Cambiar y descartar mandan `id` y `revision` del que se leyó (`DELETE`, en la dirección); sin ellos, `PUT` crea, y es 409 si ya hay uno. Otro `id` u otra `revision`: 409 |
| `POST /api/v1/terms/versions` | administrador | `{draftId, draftRevision, graceDays?, accept: true}` → 201 con la versión; 400; 409 |
| `GET /api/v1/terms/versions?page=&size=` | administrador | página de `{version, publishedAt, publishedBy, requiredFrom, accepted, missing}` |

- **Permiso:** `identity.accounts.create`, que hoy tiene solo el administrador. Uno nuevo cambiaría la lista exacta que
  comprueban `SesionIT` y `SessionIssuerTest`, que no se tocan (mismo criterio que §11 n.º 560).
- Una organización que no existe o está suspendida es 404 en los públicos, como en "olvidé mi clave".
- **Publicar exige el `id` del borrador, no solo la revisión:** al descartarlo o publicarlo la fila se borra, y el siguiente
  vuelve a empezar en la misma revisión. El `id` es siempre otro.
- Errores nuevos en `ProblemType`: `terms-not-accepted` (403) y `terms-outdated` (409, con `currentVersion`).
- En la activación, el número se mira **después** de saber que el enlace sirve y con la cuenta y el token bloqueados; si no
  va, la transacción se deshace y el enlace no se gasta.
- El cuerpo entra en el tope general de 2 MB (`SecuritySettings`): 100.000 caracteres (contados como la base, un emoji
  es uno) son como mucho 400 KB, o 1,2 MB escapados en JSON.

### Datos (`db/migration/identity`, con fecha posterior a la última de `develop` al juntar; hoy `V202612241400`)

- `identity_terms_draft`: `id`, `organization_id` único, `revision` (`@Version`), `content text`, `summary varchar(1000)`,
  `updated_by`, `updated_at`. `CHECK` de largo del texto.
- `identity_terms_version`: `id`, `organization_id`, `number`, `content text`, `content_sha256 char(64)`, `summary`,
  `published_by`, `published_at`, `required_from`. Único `(organization_id, number)`. `CHECK`: `number >= 1`,
  `required_from >= published_at + 7 días`, largo del texto.
- `identity_terms_acceptance`: `id`, `organization_id`, `account_id`, `version_id`, `number`, `step` (`ACTIVATION`,
  `SESSION`, `PUBLICATION`), `accepted_at`. Único `(account_id, number)`.

Las dos últimas, con todas las columnas `updatable = false` y sin borrado en su repositorio. Las tres, `@TenantId`.
`IdentityHousekeeping` no las toca.

### Entre módulos

- `platform.spi.security.AuthenticatedUser` suma `termsPending`, con un constructor sin él para los tests que ya lo arman.
- `platform.spi.security.AllowedBeforeTerms`: anotación, como `AllowedBeforePasswordChange`.
- `platform.spi.security.AllowedForOpenAttempt(String value)`: anotación con el nombre del dato de la ruta.
- `platform.spi.security.OpenAttempts.isOwnOpen(UUID accountId, UUID attemptId)` → `boolean`. Lo implementa `challenges`, en
  la organización del hilo.
- `identity.spi.event.TermsPublished` `{organizationId, version, requiredFrom, publishedBy, occurredAt}`, después del commit.
- `identity.spi.AccountDirectory.activatedIds(after, limit)`: de a 500, para avisar. Activadas son `ACTIVE` y
  `PENDING_COURSE`: las que ya eligieron su clave.

### Configuración

En un record propio, `TermsSettings` (prefijo `aulaquest.identity.terms`), y no en `IdentitySettings`.

`aulaquest.identity.terms.enforced` (`true`). En `false`, `termsPending` es siempre falso y activar no pide el número; si
viene uno vigente, se guarda igual. Al arrancar apagada, lo dice el log.

### Bloqueos

- Publicar: la organización (`RowLocks.lockOrganization`), después el borrador. El número y la hora se toman con el bloqueo.
  Inserta la versión, la aceptación de quien publica, y borra el borrador.
- Activar: cuenta y token, como hoy; lee la vigente después. Si en ese instante se publica otra, la persona queda con la
  anterior aceptada y tiene el plazo: no hace falta bloquear la organización en cada activación.
- Aceptar: no bloquea; la clave única resuelve los dos pedidos a la vez.

## Qué se toca

| Módulo | Cambio |
|---|---|
| `identity` | Tres tablas, publicar, leer, aceptar, activar, dato propio, evento |
| `platform` | Dos anotaciones, un puerto, un campo en `AuthenticatedUser`, el freno en `EndpointAccessInterceptor` y su configuración, dos `ProblemType` |
| `challenges` | Implementa `OpenAttempts` y marca dos endpoints (T4) |
| `theoretical` | Marca dos endpoints (T4) |
| `notifications` | Un oyente y su tipo de aviso (T6) |

`identity` y el control de acceso son zona de lectura completa: una persona lee T1 a T5 enteras.

Orden de entrega: con T1 a T3 se publica, se acepta al activar y con la sesión, y nadie queda frenado todavía. T4
deja armado el freno, con todas sus exenciones, sin que frene a nadie. T5 lo prende. T6 avisa.

## Con qué choca

- **`identity-altas`, `identity-cuentas` y la lista del curso:** la activación es una sola para todos los caminos; se cambia
  ahí. `StudentInvitations` no cambia.
- **`practical`** (T7 y T8 de su spec): sus endpoints del espacio llevan `@AllowedForOpenAttempt`. Se lo recuerda
  `EndpointsFrenadosIT`.
- **`notifications-tiempo-real`**, cuando exista: hoy no hay conexiones que queden abiertas, y el freno rige en el pedido
  siguiente. Una conexión abierta tendrá que volver a mirar los términos.
- **`notifications`:** contesta la bandera `NTF-3` (`docs/remaster/auditoria-flags.md`) y el "fuera de alcance" de su spec:
  aviso en la campana, sin bandera.
- **Las pantallas:** cuando haya front, el formulario de activar tiene que mandar `termsVersion` **antes** de publicar el
  primer texto. Si no, nadie nuevo puede activar. Va en la lista de antes de abrir.

### Tests que ya existen y no se tocan

| Test | Cómo se evita romperlo |
|---|---|
| `ActivationRequestTest:13` | `ActivationRequest` conserva un constructor de dos datos (enlace y clave), sin versión. Si pide `@JsonCreator`, va en el completo |
| `JwtAccessTokensTest:78` | `IdentitySettings` no cambia: la llave va en `TermsSettings` |
| `SessionIssuerTest:64` | `SessionIssuer` conserva sus seis datos: lo que falta aceptar lo lee `SessionService`, que completa `SessionView` (con un constructor de tres) |
| Los que arman `AuthenticatedUser` con seis datos | Conserva ese constructor, con `termsPending` en falso |
| `SesionIT`, `SessionIssuerTest:28` | Ningún permiso nuevo (n.º 779) |

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1 | `TerminosIT` y los tests de activación que ya existen, sin cambios |
| 2, 3, 5 | `PublicarTerminosIT`, `TermsTextTest` |
| 4 | `PublicarTerminosConcurrenteIT`, con hilos |
| 6, 7, 8 | `ActivarConTerminosIT` |
| 9, 13 | `FrenoDeTerminosIT` |
| 10, 20 | `EndpointsFrenadosIT`, `EndpointAccessInterceptorTest`; el 20 por HTTP, en `TerminarIntentoFrenadoIT` |
| 11 | `AceptarTerminosIT`, con hilos |
| 12 | `TermsRuleTest` (la regla pura), `FrenoDeTerminosIT` |
| 14, 15, 16 | `NadieAfueraIT` |
| 17, 18 | `ConstanciaDeTerminosIT` |
| 19 | `AvisoDeTerminosIT`, en `notifications` |

Los textos de los tests dicen "Texto de prueba": nada que parezca legal.

## Riesgos

- **Frenar a todos por error.** Plazo mínimo, quien publica ya aceptó, la salida siempre exenta y la llave de apagado.
- **Un endpoint que tenía que quedar exento y no quedó.** `EndpointsFrenadosIT` los recorre todos.
- **Un alumno frenado en medio de un intento.** Lo puede terminar (criterio 20). Si pierde la dirección del intento, acepta y
  sigue: la lista de sus intentos está frenada.
- **Avisar a toda la organización dentro del pedido de publicar.** Es el mecanismo de hoy con mucha más gente. T6 mide
  cuánto tarda; si pasa de 2 segundos con 5.000 cuentas, se avisa y se decide antes de juntarlo.
- **Un texto equivocado publicado.** Queda a la vista para siempre, como tiene que ser. Se corrige con otra versión.
- **Una consulta más por pedido.** Se mide antes y después en T5; si pesa, se une a la de la cuenta.

## Decisiones

`PLAN.md` §11 n.º 770 a 779.
