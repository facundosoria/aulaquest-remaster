# Auditoría de los flags y variables de configuración del sistema viejo

Relevamiento del 2026-12-21 sobre la rama `remaster`. Cubre los 14 servicios de `services/`, `libs/authz-starter`, la carpeta `platform/`, el front `frontend/app` y el cliente de escritorio `clients/practical-challenge-desktop`. Es solo documentación: no cambia código, specs ni `PLAN.md`, y no mira el servidor real (ver «Método y límites»).

## Resumen

- **Hay 416 flags contados** (161 filas de las tablas) entre las unas 3.600 claves de propiedad y 2.700 variables de entorno del sistema viejo (se solapan: una variable suele alimentar una propiedad). El resto (URLs, puertos, credenciales, tamaños, tiempos) no se lista: está contado por servicio en «Cuánto es flag y cuánto es configuración normal».
- **El control de permisos del sistema viejo arrancaba apagado.** `authz.mode` vale `off` por defecto en los 12 servicios que lo definen y en la librería (`libs/authz-starter/.../AuthzProperties.java:8-10`); solo `users` (por compose), `course` y `practical` (en el perfil `prod`) lo prenden solos, y `theoretical` lo deja en `off` también en `prod` (`thc-prod:106`). El servidor lo prende con `AUTHZ_MODE=on` (`platform/.env.server.example:16`). **Ninguna spec ni `PLAN.md` menciona `AUTHZ_MODE`, `MULTI_ORG_MODE` ni el modo `shadow`** (búsqueda vacía): en el monolito el control está siempre prendido por construcción (`@RequirePermission`, `@TenantId`, `CodingConventionsTest`, `DataOwnershipTest`), así que la pregunta del dueño queda contestada por reglas de `AGENTS.md`, no por una spec.
- **Había cuatro controles de «confiar en el encabezado de identidad» apagados por defecto** (`bko-props:359`, `crs-props:228`, `thc-props:68`, `llm-yml:846`). En el monolito no hay gateway ni encabezados de identidad: desaparecen. Lo que **no** tiene reemplazo es el **límite de pedidos y el bloqueo por IP que hacía el gateway** (`gw-yml:439`; `identity-segundo-factor/spec.md:31` dice que lo hacía el gateway y no lo trae): está en la lista de cierre 1.
- **Mocks y simulaciones que son el valor por defecto**: `market` (`mock` en transporte, cliente de contabilidad y créditos de IA; la guarda no revisa nada si no hay perfil, `mkt/ProfileEnvironmentGuard.java:34`), `practical` (`app.tutor.client=fake`, `app.motor.verification.mode=noop`, `app.engine.sandbox.mode=local`, que corre código de alumnos sin aislamiento fuera de `prod`), `llm-service` (`llm.generator.jobs.producer=simulated`), `notifications` (`app.bienestar.simulation.enabled=true`: vidas, ranking y currículo simulados) y el front (`aiCreditsMockEnabled`). Todos desaparecen con el plan (`PLAN.md:31`, `market/spec.md:66-72`), salvo los que dependen de una decisión pendiente (lista de preguntas).
- **Hay flags muertos**: nadie los lee o el código ignora su valor (`gateway.session.legacy-fallback.enabled`, `MULTI_ORG_MODE` en `practical`, `users` y `llm`, `app.clients.inventory.mode` de `roadmap`, `app.channels.telegram.enabled`). Y unos 12 `app.clients.<x>.mode=stub` de `roadmap` que, fuera de los tests, no publican ningún cliente.
- **Funcionalidad a medias sin spec que la cubra**: ver la lista 2 de cierre (por ejemplo, `app.challenge.publication-revision.enabled` de `engine-challenge`, con el que **publicar un desafío falla cerrado por defecto**, y los reemplazos `NoOp` de `backoffice`).
- Al final están los totales por clasificación y por destino, las dos listas pedidas y las preguntas para el dueño.

## Método y límites

- **De dónde sale.** Todo sale del **código y de los ejemplos del repo**: `.env.example`, `.env.server.example`, `.env.demo`, `docker-compose*.yml` y `compose*.yaml`, `application*.properties|yml`, `@Value`, `@ConfigurationProperties`, `@ConditionalOnProperty`, `@ConditionalOnExpression`, `@Profile`, `System.getenv`, los `environment*.ts` del front y `process.env` del cliente de escritorio. **El `.env` real del servidor no está en el repo y no se buscó fuera de él.** Los servicios que corren en servidores de cada equipo (los de `services/` salvo lo que trae `platform/`) pueden tener valores distintos de los que figuran acá.
- **Qué se compara contra el servidor.** Para cada flag la columna «Define» da los nombres de variable de entorno cuando existen; la persona que tenga acceso al servidor solo tiene que mirar si esos **nombres** están definidos, sin copiar valores a ningún documento. La lista de nombres sensibles (claves de cifrado, tokens, credenciales de arranque) está **solo por nombre** y no figura en las tablas.
- **Qué es un flag.** Algo que prende o apaga una función, o elige una implementación: `*.enabled`, `*.mode`, `*.client`, `*.transport`, `*-enabled`, `@Profile`, y las clases `NoOp`, `Mock*`, `Fake*`, `Simulated*` y `Stub*` que se activan por uno de ellos. Lo demás (URL, puerto, credencial, tamaño, tiempo, tope) es configuración normal y solo se cuenta. Es un criterio mío; los casos dudosos (por ejemplo `*.mode` de umbrales) los traté como flag cuando elegían entre dos comportamientos.
- **Cada fila** lleva: `Id`, el flag, `N` (cuántos flags cubre la fila; una fila agrupa los que tienen la misma clase y el mismo destino), dónde se define, dónde se lee, el defecto (con el valor del servidor cuando `platform/.env.server.example` lo trae), qué hace cada rama, la clasificación y el destino.
- **«Lee»** es el `@ConditionalOnProperty`, la clase de propiedades o el `@Value` que decide. Para las familias grandes (`accounting`, `llm-service`, `practical-challenge`) mostré los puntos de lectura más representativos; cuando la lectura es por una clase de propiedades enlazada por prefijo y no la rastreé una por una, la celda dice `—`. Un flag sin ningún punto de lectura se marca `muerta`.
- **Clasificación** (la del encargo): `muerta`, `mock-en-produccion`, `integracion-entre-servicios`, `funcionalidad-a-medias`, `operativa`, `seguridad` (con «OFF por defecto» cuando el control arranca apagado) y `no determinado`. Cuando un flag cabe en dos, elegí la que más pesa para el remaster.
- **Destino**: `desaparece`, `ya resuelta`, `pasa a parámetro`, `queda como flag` y `sin decidir`. **`ya resuelta` solo cuando puedo citar el archivo del `backend/` o la spec**; cuando la función existe en el plan pero no encontré la línea que la confirme, va `sin decidir` con la pregunta. Los interruptores que arrancaban en `true` y solo servían de freno de emergencia van `desaparece (queda encendida)`: el monolito no tiene `@ConditionalOnProperty` (búsqueda en `backend/src/main` vacía). Esa fila **no** dice que la función ya tenga spec; eso lo cubren las listas de cierre.
- **Rutas abreviadas** (todas bajo `services/` salvo indicación; el directorio intermedio se omite):

| Abreviatura | Significa |
|---|---|
| `acc/`, `acc-props`, `acc-prod` | `accounting`, su `application.properties` y su `application-prod.properties` |
| `gw/`, `gw-yml`, `gw-prod` | `api-gateway`, su `application.yml` y su `application-prod.yml` |
| `bko/`, `bko-props`, `bko-prod` | `backoffice` (reportes y administración) |
| `com/`, `com-props` | `community` |
| `crs/`, `crs-props`, `crs-prod` | `course` |
| `eng/`, `eng-yml`, `eng-dev`, `eng-prod` | `engine-challenge` |
| `llm/`, `llm-yml`, `llm-prod` | `llm-service` (`app/src/main/resources/application.yml` y `-prod.yml`) |
| `mkt/`, `mkt-props`, `mkt-prod`, `mkt-dev` | `market` |
| `ntf/`, `ntf-yml`, `ntf-prod` | `notifications/notificaciones` (campana, chat y bienestar) |
| `prc/`, `prc-yml`, `prc-props`, `prc-prod`, `prc-dev` | `practical-challenge` |
| `rdm/`, `rdm-props`, `rdm-prod` | `roadmap` |
| `sbx/`, `sbx-props`, `sbx-prod` | `sandbox` |
| `thc/`, `thc-props`, `thc-prod` | `theoretical-challenge` |
| `usr/`, `usr-props`, `usr-prod` | `users` |
| `authz/` | `libs/authz-starter` |
| `plt/` | `platform/` (`.env.server.example` es `platform/.env.server.example`; `plt-compose` es `platform/docker-compose.yml`) |
| `fe-env`, `fe-prod` | `frontend/app/src/environments/environment.ts` y `environment.production.ts` |
| `dsk/` | `clients/practical-challenge-desktop` |
| `bk-yml`, `bk-local` | `backend/src/main/resources/application.yml` y `application-local.yml` |

  Las citas a specs son `docs/specs/<módulo>/<archivo>:línea`; `PLAN.md` es `docs/remaster/PLAN.md`, con su número de decisión de §11 y la línea.
- **Lo que no se pudo determinar** está al final, con el motivo.

## Cuánto es flag y cuánto es configuración normal

«Claves» es el conteo de nombres de variable de entorno y claves de propiedad distintas que aparecen en el servicio (mi escáner, aproximado: cuenta una clave aunque se repita en varios archivos). «Flags» es la suma de la columna N de las tablas de ese servicio. La diferencia es configuración normal.

| Servicio | Claves de entorno | Claves de propiedad | Flags (suma de N) | Filas |
|---|---|---|---|---|
| `accounting` | 51 | 171 | 43 | 6 |
| `api-gateway` | 75 | 144 | 9 | 8 |
| `backoffice` | 144 | 200 | 24 | 18 |
| `community` | 79 | 122 | 6 | 3 |
| `course` | 121 | 151 | 13 | 6 |
| `engine-challenge` | 177 | 227 | 19 | 10 |
| `llm-service` | 584 | 627 | 83 | 22 |
| `market` | 187 | 227 | 33 | 11 |
| `notifications` | 201 | 301 | 15 | 10 |
| `practical-challenge` | 394 | 440 | 40 | 13 |
| `roadmap` | 251 | 299 | 18 | 6 |
| `sandbox` | 61 | 179 | 16 | 8 |
| `theoretical-challenge` | 110 | 239 | 14 | 5 |
| `users` | 175 | 244 | 21 | 12 |
| `platform/` | 87 | — | 5 | 6 |
| `libs/authz-starter` y transversales | — | — | 38 | 7 |
| front (`frontend/app`) | 0 | 17 | 13 | 6 |
| cliente de escritorio | 6 | 44 | 6 | 4 |

Las claves del front y del cliente de escritorio no son comparables con las del resto (son objetos de entorno y variables de proceso).

## Transversales (`authz`, multi-organización, Eureka, guardas de perfil)

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| TR-1 | `authz.mode` (`AUTHZ_MODE`), uno por servicio: acc, bko, com, crs, eng, llm, mkt, ntf, prc, rdm, sbx, thc y users (por la librería) | 13 | `acc-props:538`, `bko-props:325`, `com-props:45`, `crs-props:51` (`crs-prod:33` `on`), `eng-yml:200` (`eng-dev:51`), `llm-yml:1574`, `mkt-props:306`, `ntf-yml:375`, `prc-yml:717` (`prc-prod:71` `on`), `rdm-props:16`, `sbx-props:40`, `thc-props:353` (`thc-prod:106` sigue `off`); `plt-compose:213-214` (users, `on`); `plt/docker-compose.notifications.yml:58-59` (`on` fijo) | `authz/AuthzProperties.java:8-10` (`Mode { OFF, SHADOW, ON }`) | `off` en la base de los 12 y en la librería; servidor `on` (`.env.server.example:16`) | `off`: no se chequean permisos; `shadow`: se evalúan y se registra sin bloquear; `on`: bloquea | seguridad — OFF por defecto | ya resuelta — `@RequirePermission` en todo endpoint y siempre activo (`AGENTS.md`, regla de `CodingConventionsTest`; `identity-entrar/spec.md:81` criterio 9 y `identity-entrar/plan.md:11-13`: permisos y organización se leen en cada pedido). Ninguna spec habla del modo |
| TR-2 | `authz.kafka.enabled` (`AUTHZ_KAFKA_ENABLED`), uno por servicio (los mismos 13) | 13 | `bko-props:331`, `acc-props:544`, `com-props:50`, `eng-yml:205`, `llm-yml` (junto a `authz.mode`) y los demás en su propio archivo; `.env.server.example:17` | `authz/AuthzKafkaAutoConfiguration.java:20` (sin defecto) | `false` (servidor `false`) | `true`: el servicio escucha cambios de permisos por Kafka para vaciar su caché; `false`: espera a que venza el TTL | integracion-entre-servicios | desaparece (sin Kafka ni caché; `PLAN.md:127`; permisos leídos en cada pedido, `identity-entrar/plan.md:11-13`) |
| TR-3 | `AUTHZ_CACHE_TTL`, `AUTHZ_STALE_GRACE` | 2 | `.env.server.example:18-19` | `authz/AuthzAutoConfiguration.java:26` (propiedades `authz.*`) | valor en el ejemplo (no se copia) | tiempo de vida del permiso en caché y tiempo extra si el servicio de permisos no responde | operativa | desaparece (no hay caché: mismo proceso) |
| TR-4 | `MULTI_ORG_MODE` / `app.multi-org.mode` en `community` | 1 | `com-props:53`; `.env.server.example:15` (`on`); `plt-compose:213` | `com/OrganizationPolicy.java:46` | `on` | `off`/`shadow`/`on`: solo gobierna la guarda de «dueño de fila guardada» | seguridad | ya resuelta — `@TenantId` en toda entity o `@GlobalEntity` (`DataOwnershipTest`, `AGENTS.md`); sin modo |
| TR-5 | `MULTI_ORG_MODE` sin lector: `practical` (enum `MultiOrgMode` documentado como «bound from MULTI_ORG_MODE»; `OrganizationAccess.isMultiOrgMode()` devuelve `true` fijo), `users` y `llm` (el compose lo pasa y nadie lo lee) | 3 | `prc/OrganizationAccess.java:113-115`; `plt-compose:213`; `llm/compose.smoke.yaml:7`, `llm/compose.workbench.yaml:36` | — (no hay lector; búsqueda en `usr/` y `llm/` vacía) | `on` fijo | ninguna rama: el valor se ignora | muerta | desaparece (no hay nada que migrar; no verifiqué `notifications`, que el compose también lo recibe, `plt/docker-compose.notifications.yml:58`) |
| TR-6 | `eureka.client.enabled` (`roadmap` y `sandbox`, con `matchIfMissing`) | 2 | sin definir (lee el defecto de Spring) | `rdm/EurekaReadinessConfig.java:17`, `sbx/EurekaReadinessConfig.java:13` | prendido | prende o apaga la comprobación de disponibilidad contra Eureka | integracion-entre-servicios | desaparece (Eureka no existe: `PLAN.md:127`) |
| TR-7 | guardas `@Profile("prod")` que revisan la configuración al arrancar: `gw/ProdConfigurationGuard.java:41`, `usr/ProdConfigurationGuard.java:24`, `acc/ProductionEnvironmentGuard.java:16`, `bko/ProdRequiredSettingsConfig.java:24` | 4 | — | las propias clases | activas solo con el perfil `prod` | con `prod` rechazan configuraciones peligrosas; sin perfil no revisan nada | seguridad | desaparece (el monolito tiene un solo perfil de trabajo, `local`, y el de tests; `application-local.yml`) |

## Plataforma (`platform/`)

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| PLT-1 | `COMPOSE_PROFILES=kafka`, `COMPOSE_FILE` | 2 | `.env.server.example:12`, `:3` | `plt/docker-compose*.yml` | `kafka` | levanta el bus y los servicios que lo usan | operativa | desaparece (`PLAN.md:127`) |
| PLT-2 | `BULKHEAD_ENABLED`, `GATEWAY_VARIANTS_ENABLED`, `GATEWAY_ASSESSMENT_SSE_ENABLED` | 0 | `plt/config/api-gateway.env:4,14,17` | ver GW-1, GW-2 y GW-4 (no se cuentan de nuevo) | `true`, `true`, `true` | — | operativa | ver GW-1, GW-2 y GW-4 |
| PLT-3 | `COOKIE_SECURE=false` | 1 | `plt/config/users-service.env:3` | `usr-props:155` (`users.cookie.secure=${COOKIE_SECURE:true}`) | `true` por defecto; **el archivo versionado lo deja en `false`** | `false`: la cookie de sesión viaja sin `Secure` | seguridad — OFF en el archivo de ejemplo | ya resuelta — el monolito la pide `true` por defecto (`IdentitySettings.java:39`) y la apaga solo en `local` (`bk-local:41-43`) |
| PLT-4 | `USERS_DEV_FIXED_OTP_CODE` y `USERS_DEV_SEED_*` (bloque «TEST ONLY»: código de segundo factor fijo y cuentas semilla con clave escrita) | 1 | `plt/config/users-service.env:16-25` | `usr/DevFixedOtpConfig.java:35`, `usr/DevUsersSeed.java:25` (`@Profile("dev")`) | solo con el perfil `dev` | con `dev`, las cuentas semilla entran con un código fijo | seguridad | desaparece (el monolito no trae código fijo; los datos de demo viven en `LocalDemoData`, `@Profile("local")`, `LocalDemoData.java:23`). **Aviso:** el archivo está versionado en un repo público con valores de demo escritos; no los copio acá |
| PLT-5 | `SPRING_PROFILES_ACTIVE=prod` de `notifications` | 1 | `plt/docker-compose.notifications.yml:14` | `ntf-yml`, `@Profile("kafka")` en ~25 clases (`spring.profiles.group.prod=kafka`, `ntf-props:16`) | `prod` | `prod` arrastra el perfil `kafka`: oyentes y relés | integracion-entre-servicios | desaparece (sin Kafka) |
| PLT-6 | `CHAT_AGENT_ENABLED` / `CHAT_ENCRYPTION_BACKFILL_ENABLED` (compose) | 0 | `plt/docker-compose.notifications.yml:39` (`false`), `:40` (`true`) | ver NTF-6 y NTF-8 (no se cuentan de nuevo) | `false`, `true` | — | operativa | ver NTF-6 y NTF-8 |

`.env.server.example` también define `TELEGRAM_BOT_TOKEN` (`:54`, «vacío lo apaga»), `GITHUB_LINK_ENABLED` (`:64`), `ASSETS_ENABLED` (`:70`) y varias claves de cifrado y arranque de administración (solo nombres: `CHAT_ENCRYPTION_*`, `ADMIN_BOOTSTRAP_*`, `TOTP_ENCRYPTION_KEY`). Los tres primeros se cuentan en `notifications` (NTF-5) y `users` (USR-5, USR-6). `platform/registry/generated/micros.yml` y `platform.env` no traen flags.

## api-gateway

Todo el servicio desaparece (`PLAN.md:127`); las filas dicen qué hacía y si su función se perdió.

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| GW-1 | `gateway.variants.enabled` (`GATEWAY_VARIANTS_ENABLED`) | 1 | `gw-yml:201`, `gw-prod:57`, `plt/config/api-gateway.env:14` | `gw/VariantHeaderFilter.java:30`, `gw/ServedByHeaderFilter.java:26`, `gw/VariantLaneRoutePredicateFactory.java:25`, `gw/VariantLoadBalancerConfiguration.java:28` | `false` (`true` en prod y en el env) | enruta por «variante» de despliegue (A/B); apagado, todo va al carril normal | operativa | desaparece (un solo desplegable) |
| GW-2 | `gateway.bulkhead.enabled` (`BULKHEAD_ENABLED`) | 1 | `gw-yml:384`, `plt/config/api-gateway.env:4` | — | `true` | limita la concurrencia por ruta | operativa | desaparece (gateway) |
| GW-3 | `gateway.upstream-retry.enabled` | 1 | `gw-yml:396` | `gw/StaleConnectionRetryFilter.java:45` | `true` (con `matchIfMissing`) | reintenta una vez una conexión vencida hacia el servicio | operativa | desaparece (sin red entre servicios) |
| GW-4 | `gateway.resilience.ws-route-enabled`, `gateway.assessment-transport.sse-enabled` (`GATEWAY_ASSESSMENT_SSE_ENABLED`) | 2 | `gw-yml:411`, `gw-yml:427`, `plt/config/api-gateway.env:17` | `gw/ResilienceProperties.java:36` | `false`, `false` (el env pone el SSE en `true`) | rutas de WebSocket y de SSE de la evaluación (asistente del IDE) | funcionalidad-a-medias | sin decidir — ¿el monolito expone SSE para el asistente del IDE? No encontré spec que lo diga |
| GW-5 | `gateway.rate-limit.enabled` | 1 | `gw-yml:439` (valor fijo `true`) | `gw/RateLimitProperties.java:15` | `true` | limita pedidos por cliente y por IP en el borde | seguridad | sin decidir — **no hay spec que traiga el límite de pedidos ni el bloqueo por IP**; `identity-segundo-factor/spec.md:31` lo menciona como cosa del gateway; solo el chat trae su propio tope (`chat/plan.md:71`) |
| GW-6 | `OPENAPI_ENABLED` (`springdoc`) | 1 | `gw-yml:582`, `gw-yml:585`; fijo `false` en `gw-prod:64-66` | `springdoc` | prendido fuera de `prod` | publica la documentación de la API | operativa | desaparece (gateway) |
| GW-7 | `gateway.session.legacy-fallback.enabled` | 1 | `gw-prod:46-53` (defecto `true`) | **ninguno**: el gateway solo lee `session:{userId}:{sid}` (`gw/RedisSessionRepository.java:43`) | `true` | ninguna rama | muerta | desaparece |
| GW-8 | `spring.cloud.circuitbreaker.bulkhead.resilience4j.enabled` | 1 | `gw-yml:41` | Spring Cloud | `false` | apaga el bulkhead de Resilience4j | operativa | desaparece (gateway) |

## backoffice

El sistema viejo tenía además `Default*` (clientes de LLM de mentira), `NoOpExportNameResolver`, `NoOpOrganizationNamePort` y `FailClosedTeacherMembershipAdapter` detrás de estos flags. Mi conteo de reemplazos «apagados»: **6 clases** (3 `Default*` y 3 `NoOp*`/`FailClosed*`), no los 32 que dice `PLAN.md` §8 para el servicio entero; los 32 de `PLAN.md` incluyen las variantes de configuración que acá agrupo.

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| BKO-1 | `parameters.catalog.consumer.enabled` | 1 | `bko-props:100` | `bko/ParameterCatalogConsumer.java:29` | `false` | `true`: escucha el catálogo de parámetros por Kafka | integracion-entre-servicios | desaparece (`administration.spi` entrega el valor en el momento; `PLAN.md:332` n.º 31) |
| BKO-2 | `ingestion.sources.t05/t07/t08/t10.enabled` | 4 | `bko-props:119,121,126,130`; `bko-prod:64-74` (`true`) | `bko/EconomyTransactionConsumer.java:21`, `bko/LlmEventConsumer.java:23`, `bko/RoadmapEventConsumer.java:19` | `false` en base, `true` en `prod` | cada fuente alimenta la proyección de reportes con eventos de otro servicio; apagada, el reporte queda sin esa fuente | integracion-entre-servicios | ya resuelta — la actividad por alumno se guarda en `reporting`, alimentada por eventos de la ola B (`PLAN.md:336` n.º 35) |
| BKO-3 | `reporting.ingestion.t02-survey-enabled`, `t02-cohort-archived-enabled` | 2 | `bko-props:367,370`; `bko-prod:79,83` (`true`) | — | `false` en base, `true` en `prod` | ingiere encuestas y archivado de cohortes | integracion-entre-servicios | sin decidir — no encontré spec de `reporting` que nombre encuestas ni el evento de archivado |
| BKO-4 | `reporting.organization-attestation.enabled` | 1 | `bko-props:138` | `bko/OrganizationAttestationWebConfig.java:21` | `true` | prende la constancia de organización en los PDF | operativa | desaparece (queda encendida) |
| BKO-5 | `reporting.projection.enabled` | 1 | `bko-props:142` | — | `true` | prende la proyección de reportes | operativa | desaparece (queda encendida); `PLAN.md:337` n.º 36: el riesgo se calcula al leer |
| BKO-6 | `reporting.projection.t02-roster-enabled` | 1 | `bko-props:153` | — | `false` | copia el padrón de `course` | funcionalidad-a-medias | ya resuelta — el padrón se pregunta a `courses.spi` (`PLAN.md:335` n.º 34) |
| BKO-7 | `reporting.access.rls-enabled` | 1 | `bko-props:157` | — | `true` | filtra por fila qué ve cada docente | seguridad | ya resuelta — aislamiento por organización siempre activo (`@TenantId`, `AGENTS.md`); el alcance por docente de `reporting` es de su spec y no lo verifiqué |
| BKO-8 | `reporting.access.t02-membership-enabled` | 1 | `bko-props:160` | `bko/T02ClientConfig.java:39`, `bko/T02TeacherMembershipAdapter.java:30`, `bko/FailClosedTeacherMembershipAdapter.java:17` | `true` | `false`: nadie es docente de nada (falla cerrado) | integracion-entre-servicios | ya resuelta — `courses.spi` (`PLAN.md:335` n.º 34) |
| BKO-9 | `reporting.access.t02-course-config-enabled` | 1 | `bko-props:163` | `bko/T02ClientConfig.java:58`, `bko/T02CohortLivesConfigAdapter.java:38`, `bko/GlobalCohortLivesConfigAdapter.java:17` | `false` | `false`: usa la configuración global de vidas, no la de la cohorte | funcionalidad-a-medias | sin decidir — ¿de dónde saca `reporting` la configuración de vidas por cohorte? |
| BKO-10 | `reporting.practice.sync-enabled` | 1 | `bko-props:195` | `bko/PracticeSummarySyncJob.java:19`, `bko/PracticeSummarySyncService.java:27`, `bko/PracticeSummaryFetcher.java:27` | `false` | trae el resumen de práctica de `practical` | funcionalidad-a-medias | sin decidir — la actividad por alumno está resuelta (`PLAN.md:336`), pero no encontré el resumen de práctica |
| BKO-11 | `reporting.access.t01-organization-name-enabled` | 1 | `bko-props:229` | `bko/T01OrganizationClientConfig.java:36`, `bko/T01OrganizationNameAdapter.java:38`, `NoOpOrganizationNamePort` | `false` | `false`: el nombre de la organización sale vacío | funcionalidad-a-medias | sin decidir — ¿`reporting` lo pide a `identity.spi`? |
| BKO-12 | `reporting.export.names-enabled` | 1 | `bko-props:244` | `bko/ExportNamesClientConfig.java:39`, `bko/DirectoryExportNameResolver.java:26`, `NoOpExportNameResolver` | `false` | `false`: las exportaciones no traen nombres | funcionalidad-a-medias | sin decidir — misma pregunta que BKO-11 |
| BKO-13 | `reporting.organization-summary.course-verification` | 1 | `bko-props:257` | `bko/CourseVerificationConfig.java:46,63` | `enforce` | `off`: el PDF dice que los cursos no están verificados | seguridad | sin decidir — no encontré el control en la spec de `reporting` |
| BKO-14 | `reporting.t08-lives.enabled` | 1 | `bko-props:268` | `bko/T08ClientConfig.java:35`, `bko/T08LivesAvailabilityAdapter.java:40` | `false` | trae la disponibilidad de vidas | funcionalidad-a-medias | sin decidir — `economy.spi`, sin spec de `reporting` que lo cite (`reporting/spec.md:61`: «vidas agotadas» queda apagado por defecto) |
| BKO-15 | `app.integration.t07.enabled`, `app.integration.t07.on-behalf-of-enabled` | 2 | `bko-props:335,336` | `bko/T07ClientConfig.java:36`, `bko/LlmCalibrationClientConfig.java:27`, `bko/LlmAdminClientConfig.java:27`, `bko/LlmProviderClientConfig.java:26` | `false`, `false` | apagado: `DefaultLlmCalibrationClient`, `DefaultLlmAdminClient`, `DefaultLlmProviderClient` (devuelven valores vacíos); prendido: los `T07*` reales | funcionalidad-a-medias | sin decidir — la administración de la IA está fuera de `administration` (`administration/spec.md`); toca la spec de `ai` |
| BKO-16 | `audit.course-events.enabled`, `audit.llm-credential-events.enabled` | 2 | `bko-props:373,376` | — | `true`, `true` | registra auditoría de cursos y de credenciales de IA | operativa | sin decidir — la auditoría administrativa quedó para una spec propia (`PLAN.md:329` n.º 29) |
| BKO-17 | `app.scheduling.lock.enabled` | 1 | — | `bko/SchedulerLockConfig.java:21` (con `matchIfMissing`) | `true` | bloqueo distribuido de los trabajos programados | operativa | desaparece (una sola instancia; `PLAN.md:339` n.º 38) |
| BKO-18 | `app.security.gateway.shared-secret` | 1 | `bko-props:359`; `bko-prod:59` (variable declarada **sin valor por defecto**) | comentario `bko-props:351-357` | vacío | vacío: no se comprueba que el pedido venga del gateway | seguridad — OFF por defecto | desaparece (no hay gateway: `PLAN.md:127`) |

## accounting

~38 flags `app.*.enabled` que sirvieron para construir el servicio por partes; el perfil `prod` prende los que el base deja apagados. Los nombres de variable de entorno que **hay que mirar en el servidor** son: `COIN_GRANT_ENABLED`, `COIN_GRANT_DEBIT_ENABLED`, `APP_HOLDS_HTTP_ENABLED`, `HOLD_PARAMETERS_BACKOFFICE_ENABLED`, `APP_CHALLENGES_STALE_RESERVATIONS_ENABLED`, `INSTANCE_LOCK_ENABLED`, `KAFKA_CONSUMERS_ENABLED`, `OUTBOX_RELAY_ON_COMMIT_ENABLED`.

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| ACC-1 | apagados en la base y prendidos en `prod`: `app.accounts.queries-enabled`, `app.lives.history.enabled`, `app.audit.query.enabled`, `app.audit.retention.enabled`, `app.inventory.queries.enabled`, `app.coins.grant.enabled` (`COIN_GRANT_ENABLED`), `app.holds.http.enabled` (`APP_HOLDS_HTTP_ENABLED`), `app.challenges.stale-reservations.enabled`, `accounting.messaging.consumers-enabled` (`KAFKA_CONSUMERS_ENABLED`) | 9 | `acc-props:49,299,314,328,225,98,129,174,481`; `acc-prod:7,10,13,18,25,41,49,56,96` | `acc/AccountController.java:28`, `acc/AuditTrailController.java:30`, `acc/InventoryQueryController.java:33`, `acc/CoinGrantConfiguration.java:10`, `acc/CoinHoldCommandController.java:38`, `acc/StaleReservationReleaseJob.java:47`, `acc/InboundEventsListener.java:26` | `false` base, `true` `prod` | apagado: los controllers y servicios de esa parte **no existen** (el contexto arranca sin ellos); `consumers-enabled`: «prenderlo empieza a confirmar offsets» (`acc-props:481`) | funcionalidad-a-medias | desaparece (queda encendida; economía: `docs/specs/economy/spec.md`). Riesgo hasta que se vaya: un ambiente sin el perfil `prod` sirve un `accounting` incompleto |
| ACC-2 | prendidos por defecto, todos son frenos de una función ya hecha: `app.accounts.lifecycle-enabled`, `app.catalog.publisher.enabled`, `app.lives.writer.enabled`, `app.lives.purchase.enabled`, `app.coins.writer.enabled`, `app.coins.history.enabled`, `app.coins.reconciliation.enabled`, `app.coins.reconciliation.job-enabled`, `app.coins.chest-coin-prize.enabled`, `app.coins.grant.debit-enabled`, `app.holds.commands.enabled`, `app.holds.parameters.backoffice-enabled`, `app.holds.collective.enabled`, `app.holds.queries.enabled`, `app.holds.expiration.enabled`, `app.lifeholds.enabled`, `app.challenges.reservations.enabled`, `app.challenges.resolver.enabled`, `app.challenges.rectification.enabled`, `app.challenges.life-outcomes.enabled`, `app.inventory.writer.enabled`, `app.inventory.expiration.enabled`, `app.inventory.equipment.enabled`, `app.lives.reconciliation.enabled`, `app.lives.reconciliation.job-enabled`, `app.accounts.reserved-reconciliation.enabled`, `app.lives.availability.enabled`, `app.audit.store.enabled`, `app.audit.size-metrics.enabled` | 29 | `acc-props:53,57,60,63,66,67,68,115,82,104,124,143,150,159,165,191,196,241,248,281,213,219,236,255,256,266,277,304,320` | `acc/CoinHoldsConfiguration.java:43,84`, `acc/CollectiveChargeConfiguration.java:27`, `acc/ChestCoinPrizeConfiguration.java:25`, `acc/ChallengeEventsInboundHandler.java:33` (`resolver` gobierna 14 clases del paquete de desafíos), `acc/InventoryExpirationConfiguration.java:29`, `acc/LivesReconciliationJob.java:22`, `acc/JdbcAuditEntryStore.java:30` | `true` | apagados, la parte correspondiente no existe en el contexto | operativa | desaparece (queda encendida). La reconciliación y los trabajos viven en `economy` (`economy/spec.md`); no verifiqué una por una las 29 funciones contra la spec |
| ACC-3 | `app.coins.reversal-handler.enabled` | 1 | `acc-props:73` | `acc/ReversalAuthorizationGuard.java:19`, `acc/CoinReversalRequestHandlerImpl.java:80` | `false` (apagado a propósito) | prendido: anula movimientos por pedido de otro servicio | muerta | desaparece — `economy/spec.md:84` la saca; la anulación de un ajuste manual sí queda |
| ACC-4 | `app.coins.purchase-refund.enabled` | 1 | `acc-props:77` | `acc/PurchaseRefundConfiguration.java:26`, `acc/PurchaseRefundInboundHandler.java:30` | `false` (reglas provisionales a la espera del dueño del producto) | prendido: devuelve monedas por una compra anulada | funcionalidad-a-medias | sin decidir — ¿el reembolso de compras entra en `economy`/`market`? Ni `economy/spec.md` ni `market/spec.md` lo nombran |
| ACC-5 | `app.instance-lock.enabled` (`INSTANCE_LOCK_ENABLED`) | 1 | `acc-props:426` | `acc/InstanceLock.java:44` | `true` | impide dos instancias a la vez | operativa | desaparece (una instancia; `PLAN.md:339` n.º 38) |
| ACC-6 | `accounting.messaging.relay-on-commit-enabled` (`OUTBOX_RELAY_ON_COMMIT_ENABLED`), `accounting.messaging.scheduling-enabled` | 2 | `acc-props:529`; `scheduling-enabled` sin definir (`matchIfMissing`) | `acc/OutboxRelayTrigger.java:42,44`, `acc/MessagingSchedulingConfig.java:27` | `true`, `true` | publica la bandeja de salida al confirmar y por reloj | integracion-entre-servicios | desaparece (un solo outbox para lo que sale del proceso; `PLAN.md:127`) |

Otros del servicio: `app.holds.parameters.backoffice-enabled` ya está arriba (ACC-2). `authz.mode` y `authz.kafka.enabled` van en TR-1 y TR-2.

## community

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| COM-1 | `app.agent-notes.expiration.enabled`, `app.reports.reminders.enabled`, `app.challenges.release-notifications.enabled` | 3 | `com-props:118,122,217` | `com/AgentNoteExpirationJob.java:24`, `com/PendingReportReminderJob.java:17`, `com/ChallengeReleaseNotificationJob.java:9` (todos `matchIfMissing`) | `true` (sin valor en el ejemplo del servidor) | prenden trabajos programados | operativa | desaparece (queda encendida; `community/spec.md`, no verifiqué cada trabajo) |
| COM-2 | `app.outbox.relay.enabled`, `app.outbox.purge.enabled` | 2 | `com-props:202,209` | `com/OutboxRelay.java:34`, `com/OutboxPurgeJob.java:24` | `true` | publica y limpia la bandeja de salida | integracion-entre-servicios | desaparece (sin Kafka, `PLAN.md:127`) |
| COM-3 | `app.moderators.max-duration-days` (0 = sin tope) | 1 | `com-props:199` | — | valor numérico | duración máxima de un moderador temporal | operativa | sin decidir — pasaría a `administration` si la spec de `community` lo trae como parámetro; no lo encontré |

## course

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| CRS-1 | `app.llm.active-calibration-client` (`gateway` / `mock`) | 1 | `crs-props:82` | `crs/GatewayActiveCalibrationClient.java:25`, `crs/MockActiveCalibrationConfig.java:22` | `gateway` | `mock`: «no hay calibración» | mock-en-produccion | desaparece (llamada en proceso a `ai.spi`; `PLAN.md:127`) |
| CRS-2 | `app.calibration-reconcile.enabled`, `app.calibration-due.enabled` | 2 | `crs-props:86,145` | `crs/CalibrationReconcileJob.java:37` | ver archivo | reconcilia y avisa vencimientos de calibración con la IA | integracion-entre-servicios | sin decidir — depende de la spec de `ai`; no encontré mención en `ai/spec.md` |
| CRS-3 | `app.kafka.parameters-catalog-enabled`, `app.kafka.outbox-enabled`, `app.kafka.notify-pending-enrollments`, `app.kafka.listener-auto-startup` | 4 | `crs-props:114,125` y siguientes | — | ver archivo | prenden publicación y oyentes de Kafka | integracion-entre-servicios | desaparece (`PLAN.md:127`) |
| CRS-4 | `app.invitations.alert-enabled` | 1 | `crs-props:138` | — | `false` | avisa invitaciones sin responder | funcionalidad-a-medias | sin decidir — no encontré en `courses/spec.md` |
| CRS-5 | `app.content.reject-github-links`, `app.repair.github-links.enabled` (`dry-run` `true`), `app.repair.student-numbers.enabled`, `app.course-import.jobs.enabled` | 4 | `crs-props:186,187,194,232` | `crs/GithubLinkRepairJob.java:28`, `crs/StudentNumberBackfillJob.java:16` | `true` / `false` / `true` / — | reparaciones de datos viejos y carga por lote | operativa | desaparece (reparaciones de datos del viejo; el monolito parte de datos migrados) |
| CRS-6 | `app.security.gateway-secret` | 1 | `crs-props:228` | `crs/SecurityConfig.java:94` | vacío | vacío: se aceptan los encabezados de identidad sin validar | seguridad — OFF por defecto | desaparece (sin gateway) |

## engine-challenge

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| ENG-1 | `app.challenge.publication-revision.enabled` | 1 | `eng-yml:92` | `eng/GatewayPracticalFreezePort.java:34`, `eng/UnavailablePracticalFreezePort.java:12` | `false` | `false`: `UnavailablePracticalFreezePort` — «ninguna publicación puede salir por acá» (falla cerrado) | funcionalidad-a-medias | sin decidir — `challenges` publica desafíos prácticos en proceso con `practical`; confirmar que el congelado de la revisión práctica está en `challenges/spec.md` |
| ENG-2 | `app.progress.student-course-check.enabled` | 1 | `eng-yml:134` | `eng/ChallengeIntro.java:40,96` | `false` | `false`: no se comprueba que el alumno esté inscripto | seguridad — OFF por defecto | ya resuelta — solo el alumno validado de la cohorte abre un intento (`challenges/spec.md:147`, `courses.spi.CohortMemberships.isValidatedStudent`) |
| ENG-3 | `app.practical-challenge.reconciliation.enabled`, `app.theoretical-challenge.reconciliation.enabled`, `app.challenge-copy.enabled`, `app.challenge.opening.enabled` | 4 | `eng-yml:51,95,81,87` | `eng/PracticalAttemptRecovery.java:22`, `eng/TheoreticalAttemptRecovery.java:20`, `eng/ChallengeCopyRecoveryWorker.java:10`, `eng/ChallengeOpeningWorker.java:10` | ver archivo | recuperan estados cuando el otro servicio no contestó | integracion-entre-servicios | desaparece (un solo proceso: no hay respuesta que perder) |
| ENG-4 | `app.administration.events-enabled`, `app.administration.catalog-publisher-enabled` | 2 | `eng-yml:159,164` | `eng/AdministrationParametersEventConsumer.java:18` | ver archivo | parámetros por evento | integracion-entre-servicios | pasa a parámetro — `administration.spi` entrega el valor en el momento (`PLAN.md:332` n.º 31) |
| ENG-5 | `app.correction.expiration-enabled`, `app.correction.auto-evaluation.enabled`, `app.correction.ai-wait.tutor-enabled` | 3 | `eng-yml:166,173,176` | `eng/AttemptExpirationSweep.java:37`, `eng/AutoEvaluationTimeoutWorker.java:16` | `ai-wait.tutor-enabled` `false` | barridos de vencimiento y espera de la IA | operativa | sin decidir — el vencimiento de intentos es de `challenges`; no verifiqué el tope de espera de la IA |
| ENG-6 | `app.attempts.async-provisioning.enabled` | 1 | `eng-yml:187` | — | `false` | aprovisiona intentos en segundo plano | funcionalidad-a-medias | sin decidir — no encontré en `challenges/spec.md` |
| ENG-7 | `app.outbox.publisher-enabled`, `app.outbox.purge-enabled` | 2 | `eng-yml:264,266` | `eng/OutboxPublisher.java:37`, `eng/OutboxPurgeJob.java:28` | `true`, `false` | publica y limpia la bandeja | integracion-entre-servicios | desaparece (sin Kafka; `PLAN.md:127`) |
| ENG-8 | `app.accounting.life-outcome-reconciliation.enabled`, `app.accounting.economic-outcome.enabled` | 2 | `eng-yml:299,307` | — | `false`, `false` | informar resultado de vidas y economía a `accounting` | integracion-entre-servicios | ya resuelta — llamadas en proceso a `economy.spi` (`challenges/spec.md`, `PLAN.md:127`); la reconciliación manual desaparece |
| ENG-9 | `challenge.stubs.enabled` (perfil `dev & !prod`: `DevStubServiceTokenProvider`, `BusEventsDevListener`, controllers de mentira) | 1 | `eng-dev` | `eng/DevStubServiceTokenProvider.java:16`, `eng/BusEventsDevListener.java:21`, `eng/CorrectionStubController.java:41` | solo en `dev` | simula otros servicios | mock-en-produccion | desaparece (`PLAN.md:31`) |
| ENG-10 | `app.attempts.node-ai-override`, `app.attempts.node-item-override` | 2 | `eng-yml` (`true` ambos) | — | `true` | permite que el nodo de la hoja de ruta cambie la IA o los ítems del intento | operativa | sin decidir — no encontré en `challenges` ni `roadmap` |

## market

`mkt/ProfileEnvironmentGuard.java:34,112` rechaza `mock` en las 4 propiedades «mockeables» (`:63`) **solo si hay un perfil activo distinto de `dev`**; sin perfil «no se revisa nada», y el valor de base es `mock`. Un servidor que arranque sin perfil sirve con 20 `Mock*` (los que hay en `clients/impl`, entre ellos `MockBankHoldClient`, `MockBankBalances`, `MockOrderEventPublisher`, `MockItemRevokeClient`, `MockPurchaseRefundClient`, `MockLlmCreditMarketClient` y `LoopbackDispatcher`) más `DevMockBankController` (`@Profile("dev")`).

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| MKT-1 | `market.messaging.transport` (`mock` / `kafka`) | 1 | `mkt-props:80`; `mkt-prod:29` (`kafka`); `mkt-dev:35` | `mkt/KafkaConfig.java:31`, `mkt/MockOrderEventPublisher.java:38`, `mkt/LoopbackDispatcher.java:21` y 12 clases más | `mock` | `mock`: los eventos se tiran en el mismo proceso, sin publicar | mock-en-produccion | desaparece (`market/spec.md:66-72`) |
| MKT-2 | `market.accounting.client` (`mock` / `gateway`) | 1 | `mkt-props:122`; `mkt-prod:39` (`gateway`); `mkt-dev:50` | `mkt/OrderHoldClientConfig.java:43,60`, `mkt/MockAccountingEquipSummaryClient.java:19` | `mock` | `mock`: saldos y reservas de mentira | mock-en-produccion | desaparece (`market/spec.md:66-72`) |
| MKT-3 | `market.holds.orders.transport` (`kafka` / `http` / `mock`) | 1 | `mkt-props:133`; `mkt-prod:45`; `mkt-dev:60` (`http`) | `mkt/OrderHoldClientConfig.java:29,71` | `kafka` | elige cómo se pide la reserva de monedas | integracion-entre-servicios | desaparece (llamada a `economy.spi`) |
| MKT-4 | `market.ai-credits.client` (`mock` / `gateway`) | 1 | `mkt-props:413`; `mkt-prod:48` (`gateway`) | `mkt/HttpLlmCreditMarketClient.java:50`, `mkt/MockLlmCreditMarketClient.java:30` | `mock` | `mock`: créditos de IA de mentira | mock-en-produccion | desaparece (`market/spec.md:59`: los créditos de IA van a `ai`, ola C) |
| MKT-5 | `market.ai-credits.enabled`, `.auctions.enabled`, `.chests.enabled`, `.refund.enabled`, `.closure.enabled` | 5 | `mkt-props:410,411,412,425,427` | `mkt/AiCreditDeliveryJob.java:27` | `false` | los créditos de IA del mercado: premios de subasta y cofre, devolución y cierre | funcionalidad-a-medias | sin decidir — `market/spec.md:59` los manda a `ai` (ola C); `ai/spec.md` no los nombra |
| MKT-6 | `market.robot-skins.enabled` | 1 | `mkt-props:172`; `mkt-prod:65` (`false`) | — | `true` base, `false` en `prod` | aspectos del robot apagados en producción | funcionalidad-a-medias | sin decidir — `market/spec.md:56` lista los aspectos como parte de `market` (`market-aspectos`) y recuerda que estaban apagados en prod; no dice si salen prendidos |
| MKT-7 | `market.chests.coin-prizes.enabled`, `market.chests.xp-prizes.enabled` | 2 | `mkt-props:159,166`; `mkt-prod:59`; `mkt-dev:65` | — | `false` base | premios de cofre en monedas y en XP | funcionalidad-a-medias | sin decidir — el front tiene los espejos `chestCoinPrizesEnabled`/`chestXpPrizesEnabled` (FE-6) |
| MKT-8 | `market.auctions.losing-bids-pay.enabled` | 1 | `mkt-props:152` | — | `false` | quien pierde una subasta también paga | funcionalidad-a-medias | sin decidir |
| MKT-9 | `market.auctions.opening/notices/closure/loser-release/winner-evaluation/settlement.enabled` | 6 | `mkt-props:218,225,238,248,257,266` | `mkt/AuctionOpeningJob.java:21`, `mkt/AuctionClosureJob.java:25`, `mkt/AuctionLoserReleaseJob.java:24`, `mkt/AuctionWinnerEvaluationJob.java:28`, `mkt/AuctionWinnerSettlementJob.java:26` | `true` (frenos) | apagan cada paso de la subasta | operativa | desaparece (queda encendida) |
| MKT-10 | `bank-hold.reconciliation.enabled`, `purchase.confirmation-deadline.enabled`, `market.credit-retry.enabled`, `purchase.membership-check.enabled`, `purchase.hold-request-timeout.enabled`, `market.messaging.accounting-events-retry.enabled`, `market.offers.ttl-boost.enabled`, `market.events.item-confirmed.icon.enabled`, `market.goals.item-credit-check-enabled`, `market.goals.notifications.dispatch.enabled`, `market.goals.closing-soon.enabled`, `market.goals.closure.enabled`, `market.course.breaker-enabled` | 13 | `mkt-props:26,39,50,58,66,101,144,177,198,202,212,330` (`bank-hold` `false` base, `true` en `prod` `mkt-prod:52`; `goals.closure` sin definir) | `mkt/BankHoldReconciliationJob.java:25`, `mkt/ConfirmationDeadlineJob.java:23`, `mkt/CreditRetryJob.java:22`, `mkt/PurchaseMembershipCheckJob.java:22`, `mkt/HoldRequestTimeoutJob.java:23`, `mkt/GoalClosureJob.java:23` | casi todos `true` | trabajos programados y reintentos de compras y metas | integracion-entre-servicios | desaparece (reintentos y tiempos de espera entre servicios; en proceso no hacen falta). Las metas y compras como funciones: `market/spec.md` |
| MKT-11 | `purchase.hold-request-timeout.query-accounting` | 1 | `mkt-props` (junto a `:66`) | `mkt/HoldRequestTimeoutJob.java:23` | `false` | pregunta a `accounting` si la reserva existió antes de vencer la compra | integracion-entre-servicios | desaparece |

## users

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| USR-1 | `users.bootstrap.enabled` | 1 | `usr-props:113` | — | `true` | crea al administrador inicial con variables `ADMIN_BOOTSTRAP_*` | operativa | sin decidir — no encontré en las specs de `identity` ni en `backend/src/main` cómo se crea el administrador inicial |
| USR-2 | `users.admin-emergency-recovery.run`, `users.breakglass.run` (corredores de línea de comandos) | 2 | — | `usr/AdminEmergencyRecoveryRunner.java:18`, `usr/AdminRecoveryRunner.java:19` | `false` | recupera la cuenta del administrador | seguridad | sin decidir — ¿cómo se recupera la cuenta de administrador en el monolito? |
| USR-3 | `users.admin-emergency-recovery.notifications-enabled` | 1 | `usr-props:136` | — | `false` | avisa de una recuperación de emergencia | seguridad — OFF por defecto | sin decidir (junto con USR-2) |
| USR-4 | `users.agent.rubric-write-enabled` | 1 | `usr-props:105` | — | `false` | permite al agente escribir rúbricas | funcionalidad-a-medias | sin decidir — no encontré en `ai/spec.md` |
| USR-5 | `users.git-providers.github.enabled`, `.bitbucket.enabled`, `.gitlab.enabled` (`GITHUB_LINK_ENABLED`, `BITBUCKET_LINK_ENABLED`, `GITLAB_LINK_ENABLED`) | 3 | `usr-props:226,241,248`; `.env.server.example:64` (`false`); `plt-compose:231,237,241` | — | `false` | vinculan la cuenta con el proveedor de código | funcionalidad-a-medias | sin decidir — la integración con GitHub está fuera de `administration`; `practical/plan.md:212-217` pide la configuración de Git vacía = apagada |
| USR-6 | `users.assets.enabled` (`ASSETS_ENABLED`), `users.assets.sweep-enabled` | 2 | `usr-props:364,373`; `.env.server.example:70` (`true`); `plt-compose:248` | `usr/StorageConfig.java:65`, `usr/AssetController.java:32`, `usr/PublicAssetController.java:34` | `false` en props, `true` en compose y servidor | prende subida de imágenes; comentario: apagado «hasta que el gateway aísle las rutas» | funcionalidad-a-medias | sin decidir — no encontré spec de logos ni de imágenes de organización |
| USR-7 | `users.git-providers.require-email-match` | 1 | `usr-props:238` | — | `true` | exige que el correo de Git coincida con el de la cuenta | seguridad | sin decidir (junto con USR-5) |
| USR-8 | `users.courses.reconcile-enabled`, `users.organizations.status-reconciliation.enabled`, `users.whitelist.requests.expiration-job-enabled`, `users.terms.activation-job-enabled`, `users.login-history.purge-enabled` | 5 | `usr-props:332` (cursos), `:484`, `:391`, `:444` (purga); el de términos, sin línea anotada | `usr/PendingCourseReconciler.java:35`, `usr/OrganizationStatusReconciler.java:34`, `usr/WhitelistRequestExpirationJob.java:20`, `usr/TermsVersionActivationJob.java:33`, `usr/LoginHistoryPurgeJob.java:20` | `true` | trabajos programados y reconciliaciones con otros servicios | operativa | desaparece (queda encendida); reconciliaciones entre servicios desaparecen. Retención del historial de entrada: `PAR-16` (`administration`) |
| USR-9 | `users.login-history.alerts-enabled` (`USERS_LOGIN_HISTORY_ALERTS_ENABLED`) | 1 | `usr-props:445`; `plt/config/users-service.env:14` (`true`) | — | `false` en props, `true` en el env | avisa de entradas desde un lugar nuevo | seguridad — OFF por defecto | sin decidir — los dispositivos de confianza son `PAR-27` (`identity-segundo-factor`), pero no el aviso de entrada |
| USR-10 | `users.outbox.poller-enabled`, `users.outbox.purge.enabled` | 2 | `usr-props:378` | `usr/OutboxPoller.java:14`, `usr/OutboxPurgeJob.java:27` | `true` | publica y limpia la bandeja de salida | integracion-entre-servicios | desaparece (sin Kafka) |
| USR-11 | `app.geo.auto-download` | 1 | `usr-props:434` | `usr/GeoDatabaseUpdater.java:42` | `true` | baja la base de geolocalización de IP al arrancar | operativa | sin decidir — depende de si el aviso de entrada nueva (USR-9) entra |
| USR-12 | `springdoc` (`users`) | 1 | `usr-props:417,419`; `usr-prod:42-43` (`false`) | — | prendido fuera de `prod` | documentación de la API | operativa | desaparece |

## llm-service

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| LLM-1 | `llm.generator.jobs.producer` (`simulated` / `real` / `demo`) y `llm.generator.jobs.enabled` | 2 | `llm-yml:438,433`; `llm-prod` (`real`) | `llm/SimulatedDraftProducer.java:21`, `llm/GenerationJobsEnabled.java:19` | `simulated`, `false` (el compose de servidor exige el segundo con `:?`) | `simulated`: el generador de borradores devuelve contenido de mentira | mock-en-produccion | desaparece (`ai/spec.md`; `PLAN.md:31`) |
| LLM-2 | `llm.provider.fake.enabled`, `llm.provider.onnx-local.enabled` (`LLM_PROVIDER_FAKE_ENABLED`) | 2 | `llm-prod:32-33` (`false`); `llm-yml:663` | `llm/FakeAutoConfiguration.java:12`, `llm/OnnxLocalAutoConfiguration.java:13`, `FakeFunctionDefaultsSeed`, `RagSupportLabDefaultsSeed` | `fake` solo en `dev`/`test`; `onnx-local` `false` (el compose del servidor lo pone en `true`) | `fake`: un proveedor de IA de prueba en el código de producción | mock-en-produccion | desaparece (`ai/spec.md:40-44`, `ai/spec.md:86-90`: el proveedor de prueba solo en tests) |
| LLM-3 | `llm.platform-ai.enabled` | 1 | `llm-yml:124` | — | `false` | IA de la plataforma (no de una organización) | funcionalidad-a-medias | sin decidir |
| LLM-4 | `llm.credentials.audit-events.enabled` | 1 | `llm-yml:134` | `llm/NoOpProviderAdminEvents.java:39`, `llm/ProviderCredentialAuditOutboxAdapter.java:25` | `false` | `false`: los cambios de credenciales no auditan | seguridad — OFF por defecto | sin decidir — la auditoría administrativa es spec propia (`PLAN.md:329` n.º 29) |
| LLM-5 | `llm.calibration.verdict.mode`, `llm.calibration.drift.enabled`, `llm.calibration.effect.enabled`, `llm.golden-set-proposal.target-mode`, `llm.calibrations.verification.enabled`, `llm.calibrations.promote-evaluator.enabled`, `llm.evaluations.calibration-gate-enabled`, `llm.golden-set.eligible-interactions-enabled`, `llm.demo.institutional-calibration.enabled` | 9 | `llm-yml:160,173,238,261,275,285,1508,1591,1517` | `llm/CalibrationVerificationScheduler.java:23`, `llm/DemoCalibrationPromotionGuard.java:11`, `llm/InstitutionalCalibrationDemoSeed.java:26` | `promote-evaluator` y los de calibración `false` o `points` | calibración del evaluador y su control de calidad | funcionalidad-a-medias | sin decidir — `ai/spec.md` no los trae; el demo (`InstitutionalCalibrationDemoSeed`) desaparece por `PLAN.md:31` |
| LLM-6 | `llm.providers.capability-refresh.enabled`, `llm.personal-keys.cleanup-overrides.enabled`, `llm.personal-keys.membership-reconciler.enabled`, `llm.moderation.policy.refresh-enabled`, `llm.shadow.enabled` | 5 | `llm-yml:311,326,330` (los otros sin cita) | `llm/DeploymentCapabilityRefreshWorker.java:34`, `llm/PersonalKeyOverrideCleanup.java:23`, `llm/PersonalKeyMembershipReconciler.java:21`, `llm/ActivePolicyRefreshJob.java:15`, `llm/ShadowRunWorker.java:13` | `true` | trabajos programados | operativa | desaparece (queda encendida donde la spec trae la función) |
| LLM-7 | `llm.course-ai.enforce` | 1 | `llm-yml:334` | — | `true` | exige que el curso tenga la IA prendida | seguridad | ya resuelta — la IA prendida por organización, apagada por defecto (`ai/spec.md:132`; `ai/plan.md:222`) |
| LLM-8 | `llm.credits.balance-mode`, `llm.credits.http-enabled`, `llm.credits.managed-activation-enabled`, `llm.credits.market.finality-enabled`, `llm.credits.market.enabled`, `llm.consumption.course-ai-enabled`, `llm.consumption.user-view-enabled`, `llm.consumption.course-budget.enabled` | 8 | `llm-yml:342,346,347,351,352,373,379,384` | `llm/CreditEconomyController.java:25`, `llm/ManagedCreditController.java:28`, `llm/MarketPoolController.java:41`, `llm/MarketWithdrawalController.java:27`, `llm/AccountingHoldVerifier.java:31` | `LEDGER` y `false` | el libro de créditos de IA y su mercado; apagado, esos controllers no existen | funcionalidad-a-medias | sin decidir — créditos de IA van a `ai` en la ola C (`market/spec.md:59`) |
| LLM-9 | `llm.gateway.economy.observation`, `.charging`, `.enabled-functions`, `.balance-protection`, `.recovery-enabled`, `.credential-availability`, `.individual.mode` | 7 | `llm-yml:504-514` | `llm/GatewayEconomicRecoveryWorker.java:18`, `llm/GatewayEconomicRecoveryReadiness.java:11` | todos `false`/`off` | cobrar y proteger el saldo por llamada a la IA | funcionalidad-a-medias | sin decidir (junto con LLM-8) |
| LLM-10 | `llm.agent.enforce-gateway-identity` | 1 | `llm-yml:846` | — | `false` | `false`: confía en encabezados de identidad sin comprobarlos | seguridad — OFF por defecto | desaparece (sin gateway) |
| LLM-11 | `llm.agent.enablement-mode`, `llm.agent.conversational.enabled`, `llm.agent.chat.enabled`, `llm.agent.notebook.enabled`, `llm.agent.pdf.enabled`, `llm.agent.section-backfill.enabled`, `llm.agent.mentions.enabled` | 7 | `llm-yml:851,866,877,884,913,923,934` | `llm/NotebookIngestionWorker.java:49`, `llm/NotebookPdfWorker.java:33`, `llm/NotebookReindexWorker.java:23`, `llm/MaterialSectionBackfillWorker.java:23` | `all`; los dos primeros `true`; el resto `false` | agente conversacional, cuaderno, PDF y menciones | funcionalidad-a-medias | sin decidir — `ai/spec.md` trae el tutor, no el agente de cuaderno |
| LLM-12 | `llm.open-answer.enabled`, `llm.open-answer.ai.enabled`, `llm.open-answer.ai.course-budget.enabled` | 3 | `llm-yml:989,1064,1069` | `llm/OpenAnswerCorrectionEnabled.java:18`, `llm/OpenAnswerAiConfiguration.java:24` | `false` | corrección de respuesta abierta con IA | funcionalidad-a-medias | sin decidir |
| LLM-13 | `llm.tutor.quota-enabled`, `llm.tutor.retrieval.enabled`, `llm.tutor.intent-classifier.enabled` | 3 | `llm-yml:1095,1100,1112` | — | `true`, `false`, valor en archivo | cuota, búsqueda en material y clasificador de intención del tutor | funcionalidad-a-medias | sin decidir — el tutor está en `ai/spec.md`; `retrieval` e intención no los vi nombrados |
| LLM-14 | `llm.tutor.rules-fallback.enabled` | 1 | `llm-yml:1106` | — | `false` | `false`: si el proveedor falla, el tutor dice que no está disponible | funcionalidad-a-medias | ya resuelta — decisión del plan: sin respuesta por reglas, el viejo la tenía apagada (`ai/spec.md:157-159`; `ai/plan.md:231` «Traerla» queda como alternativa descartada) |
| LLM-15 | `llm.courses.ai-enabled-events.enabled`, `llm.courses.membership-events.enabled` | 2 | `llm-yml:1124,1127` | `llm/CourseAiToggledListener.java:22`, `llm/CourseProfessorMembershipListener.java:28` | `false`, `true` | oyen cambios de cursos por Kafka | integracion-entre-servicios | desaparece (`PLAN.md:127`) |
| LLM-16 | `llm.rag.unit-scope.enabled`, `llm.rag.section-availability.enabled`, `llm.rag.index.mode`, `llm.rag.modality.mode`, `llm.rag.modality.fallback-enabled`, `llm.rag.reindex.enabled`, `llm.rag.staging.enabled`, `llm.rag.ocr.enabled`, `llm.rag.quality.enforce`, `llm.rag.video.enabled`, `llm.rag.sources.link-enabled`, `llm.rag.sources.video-enabled`, `llm.rag.sources.repository-enabled` | 13 | `llm-yml:1159,1173,1178,1188,1189,1195,1201,1224,1238,1254,1271,1272,1277` | `llm/RagReindexWorker.java:13` | mezcla de `true` y `false` | búsqueda en el material del curso: qué fuentes y cuánta calidad | funcionalidad-a-medias | sin decidir — `ai/spec.md` no detalla el RAG (qué fuentes entran) |
| LLM-17 | `llm.help.embedding.provider` (`onnx-local`), `llm.rag.*` con `FakeEmbeddingAdapter` y `EmbeddingPortProductionGuard` (`!dev & !test`) | 1 | `llm-yml:652` | `llm/EmbeddingPortProductionGuard` | `onnx-local` | el proveedor de embeddings; `Fake` solo en dev y tests | mock-en-produccion | sin decidir — qué embeddings usa `ai` |
| LLM-18 | `llm.moderation.via-gateway`, `llm.moderation.classifiers.llama-guard.enabled`, `llm.moderation.classifiers.onnx-toxicity.enabled`, `llm.moderation.fallback.deterministic.enabled`, `llm.moderation.routing.mode`, `llm.moderation.retention.enabled` | 6 | `llm-yml:1330,1358,1368,1386,1435,1470`; `llm-prod:73` (`llama-guard` `false`) | `llm/AssignedModerationClassifiers.java:42`, `llm/ModerationGatewayFactory.java:16`, `llm/GroqSafeguardAdapter.java:37`, `llm/ModerationRoundRobinConfig.java:54,84,117,134`, `llm/ModerationEvidencePurgeJob` | `true`/`false`/`PRIORITY` según clave | elige qué clasificadores moderan y cómo se reparten | seguridad | sin decidir — la moderación de la IA (`ai/spec.md`) no define la selección ni la retención; retención de evidencia: `PAR-16` |
| LLM-19 | `llm.kafka.enabled` (`LLM_KAFKA_ENABLED`) y `llm.notifications.enabled`, `llm.notifications.score-applied-confirmation.enabled` | 3 | `llm-yml:1483,1520,1527`; `llm-prod:70`; el compose de servidor lo exige con `:?` (`compose.server.yaml:99`) | `llm/EventOutboxRelay.java:36`, `llm/SchedulingConfiguration.java:17`, `llm/AgentMentionListener.java:41` y 12 clases más | `false` base, `true` en servidor | prende los 15 oyentes y el relé de Kafka | integracion-entre-servicios | desaparece (`PLAN.md:127`) |
| LLM-20 | `llm.inference.practical.enabled`, `llm.inference.practical.events.enabled`, `llm.evaluation.score-corrected-event.enabled` | 3 | `llm-yml:788,828,736` | `llm/PracticalInferenceEnabled.java:16`, `llm/InferenceStatusEvents.java:16`, `llm/NoOpInferenceStatusAnnouncer.java:12` | `false` | inferencia sobre el código práctico y eventos de estado; apagado, `NoOp` | funcionalidad-a-medias | sin decidir — `ai/spec.md` trae el tutor del intento práctico (`ai/tareas.md:111`); la inferencia por evento no |
| LLM-21 | `llm.generator.material.cover-filter-enabled`, `llm.student-keys.allow-insecure-http`, `app.security.trust-unsigned-bearer` (`TRUST_UNSIGNED_BEARER`) | 3 | `llm-yml:428,92,1572`; `llm-prod:86` (`false`) | — | `false` | aceptar un token sin firmar o un HTTP sin TLS | seguridad | desaparece (sin gateway ni tokens entre servicios: `PLAN.md:127`) |
| LLM-22 | `SPRING_PROFILES_ACTIVE` del compose: `dev` por defecto | 1 | `llm/compose.yaml:105` (`dev`); `compose.server.yaml:178` (`prod`); `compose.mesh.yaml:113` (`prod`); `compose.server.moderacion-fake.yaml` (`prod,moderacion-fake`) | perfiles `@Profile` de las clases `Fake*`/`Mock*` (por ejemplo `MockChallengeEnablementAdapter` en `dev`/`test`, `DisabledChallengeEnablementAdapter` en `default`/`prod`) | `dev` en el compose base | `dev` prende el proveedor falso y los datos demo | mock-en-produccion | desaparece (`PLAN.md:31`) |

## notifications

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| NTF-1 | `app.bienestar.simulation.enabled` | 1 | `ntf-yml:91`; `ntf-prod:48` (`false`) | `ntf/BienestarSimulationProperties.java:47`; `SimulatedLivesPort`, `SimulatedRankingPort`, `SimulatedCurriculumPort` | **`true`** | `true`: vidas, ranking y currículo del bienestar son inventados | mock-en-produccion | desaparece (`notifications/spec.md:84-86`; `PLAN.md:31`) |
| NTF-2 | `app.bienestar.roadmap-sync.enabled`, `app.bienestar.accounting-backfill.enabled`, `app.bienestar.lives.refresh-enabled` | 3 | `ntf-yml:108,125,121`; `ntf-prod:49,50` (`true`) | — | `false` base, `true` en `prod` | trae datos de otros servicios para el bienestar | integracion-entre-servicios | desaparece (el bienestar pregunta por `spi`; sin copia) |
| NTF-3 | `app.notifications.terms.active-users.enabled` | 1 | `ntf-yml:141` | — | `true` | avisa del cambio de términos legales | operativa | sin decidir — espera la spec de términos de `identity` (`notifications/plan.md:262-268`) |
| NTF-4 | `app.mailing.transport` (`smtp`) | 1 | `ntf-yml:147` | `ntf/MailTransportFactory.java:31` | `smtp` | elige el medio de correo | operativa | ya resuelta — `SmtpMailSender` (`@Profile("!test")`, `SmtpMailSender.java:25`) |
| NTF-5 | `app.channels.telegram.enabled` (`TELEGRAM_BOT_TOKEN`) | 1 | `ntf-yml:289`; `.env.server.example:54` (vacío lo apaga) | solo `ntf/StartupConfigurationGuard.java:126` (exige token y usuario); el canal está activo cuando el token no está vacío (`ntf/TelegramChannel.java:85`) | `false` | el flag no apaga nada: manda el token | muerta | desaparece (Telegram y Discord sin dueño; `notifications/spec.md:86`; `notifications/plan.md:266`) |
| NTF-6 | `app.chat.agent.enabled` (`CHAT_AGENT_ENABLED`) | 1 | `ntf-yml:306`; `plt/docker-compose.notifications.yml:39` (`false`) | — | `false` | agente de IA dentro del chat | funcionalidad-a-medias | sin decidir — `chat/plan.md` no lo trae |
| NTF-7 | `app.chat.rate-limit.enabled` | 1 | `ntf-yml:352` (fijo `true`) | `ntf/RedisSendRateLimiter.java:38`, `ntf/UnlimitedSendRateLimiter.java:13` | `true` | `false`: sin tope de mensajes | seguridad | ya resuelta — `chat-rate-limited` 429 (`chat/plan.md:71`) |
| NTF-8 | `app.chat.encryption.backfill-enabled` (`CHAT_ENCRYPTION_BACKFILL_ENABLED`), `app.chat.global-directory.sync-enabled` | 2 | `ntf-yml:341,349`; `plt/docker-compose.notifications.yml:40` (`true`) | — | ver archivo | migra mensajes viejos al cifrado y copia el directorio | integracion-entre-servicios | desaparece (el chat nuevo no migra el cifrado; el directorio se pregunta por `spi`) |
| NTF-9 | `notifications.realtime.redis-fanout.enabled`, `app.chat.live.fanout.enabled` | 2 | `ntf-yml` | `ntf/RedisConfig.java:43`, `ntf/ChatLiveConfig.java:29` | ver archivo | reparte mensajes en vivo entre instancias por Redis | operativa | desaparece (una instancia) |
| NTF-10 | perfil `kafka` (`@Profile("kafka")` en ~25 oyentes y relés) y `@Profile("retention")` (`RetentionExpirationJob`) | 2 | `ntf-props:16` (`spring.profiles.group.prod=kafka`) | — | `prod` arrastra `kafka` | prende los oyentes de eventos de otros servicios | integracion-entre-servicios | desaparece (`PLAN.md:127`); retención: `PAR-16` |

## practical-challenge

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| PRC-1 | `app.engine.sandbox.mode` (`local` / `kafka`) | 1 | `prc-props:11`; `prc-prod:20` (`kafka`) | `@Profile("!prod")` en `prc/LocalRunnerClient.java:14-23` y `LocalNodeRunnerClient` | `local` | `local`: compila y corre código de alumnos **sin aislamiento** fuera de `prod` | seguridad — OFF por defecto | ya resuelta — `grading/plan.md:16-17` y `:297-298`: no vuelve el corredor local sin aislamiento; en local también corre el worker en Docker |
| PRC-2 | `app.engine.local-node-runner.enabled` | 1 | `prc-props:163` | `prc/LocalNodeRunnerClient` | `false` | corre nodos de JavaScript sin contenedor | seguridad | ya resuelta — igual que PRC-1 (`grading/plan.md:16-17`) |
| PRC-3 | `app.tutor.client` (`fake` / `http`) | 1 | `prc-yml:157`; `prc-prod:60` (`http`); compose `:41` | `FakeAssistantLlmClient` | `fake` | `fake`: el tutor devuelve respuestas de mentira | mock-en-produccion | desaparece (el tutor del práctico lo da `ai`; `PLAN.md:127`) |
| PRC-4 | `app.motor.verification.mode` (`noop` / `http`) | 1 | `prc-yml:375`; `prc-prod:56` (`http`) | `NoopMotorAuthoringContext`, `NoopMotorVerifier` | `noop` | `noop`: no se verifica el desafío del motor | mock-en-produccion | desaparece (clientes HTTP entre servicios: `PLAN.md:127`) |
| PRC-5 | `app.assessment.enabled`, `app.assessment.mock.enabled` (`ASSESSMENT_MOCK_ENABLED`), `app.assessment.deadline-freeze.enabled`, `app.assessment.evidence.audit-enabled`, `app.assessment.course-cohort.enabled` | 5 | `prc-yml:391,457,546,581,619`; `prc-dev:19` (mock `true`); compose `:55` (`false`) | siete `Mock*Adapter` | `false`, `false`, `true`, ver archivo, `false` | `mock`: cohorte, curso, consumo y economía de mentira | mock-en-produccion | desaparece (`PLAN.md:31`); evaluación: `practical/spec.md` |
| PRC-6 | `app.regrade.enabled` | 1 | `prc-props:51`; `prc-prod:50` (`false`) | — | `true` base, `false` en `prod` | reevaluar un intento | funcionalidad-a-medias | sin decidir — apagado en producción; no encontré en `practical/spec.md` |
| PRC-7 | `app.grading-contract.mode`, `app.template-validation.mode` (`shadow`) | 2 | `prc-props:170,209` | — | `shadow` | `shadow`: mide el contrato nuevo sin hacerlo cumplir | funcionalidad-a-medias | sin decidir — ¿entra el contrato como regla dura? |
| PRC-8 | `app.sql.enabled`, `app.sql.sandbox.enabled`, `app.sql.git-answers.enabled`, `app.sql.pending-retry.enabled` | 4 | `prc-props:176,177,181,202` | — | `true` | desafíos de SQL, con corrección en el sandbox | operativa | desaparece (queda encendida); la corrección de SQL es de `grading` (`grading/spec.md:50-52`) |
| PRC-9 | `app.toolchain.{java,javascript,typescript,csharp}.enabled`, `app.fullstack.stacks.*.enabled` | 4+ | `prc-props:60-74,224-247` | se lee con el nombre armado en tiempo de ejecución (no determinado) | ver archivo | qué lenguajes y stacks se ofrecen | no determinado | sin decidir — falta saber cuáles están prendidos en el servidor |
| PRC-10 | `app.demo.enabled` (`DemoController`, `DemoDataSeeder`) | 1 | `prc` | las dos clases | `false` | datos de demostración | mock-en-produccion | desaparece (`PLAN.md:31`) |
| PRC-11 | `app.integrity-sanction.enabled`, `app.assessment.gap.sweep-enabled`, `app.assessment.shared-state.enabled` (defecto: `spring.flyway.enabled`), `app.grade-adjustments.criteria.enabled` | 4 | `prc-yml:68` y los demás sin definir | — | siguen a Flyway o `true` | integridad, huecos y estado compartido de la evaluación | operativa | sin decidir — no verifiqué cada uno contra `practical/spec.md` |
| PRC-12 | `app.authoring.llm.dispatch-enabled`, `.events-enabled`, `app.assistant.streaming-enabled`, `app.llm.motor.enabled`, `app.llm.no-chat-terminal-enabled`, `app.llm.outbox-recovery.enabled`, `app.llm.evaluation-snapshot.enabled`, `app.llm.kafka.enabled`, `app.llm.evaluation-delivery.not-evaluated-ready`, `app.events.kafka.enabled`, `app.parameters.kafka.enabled`, `app.engine.grading.recovery.enabled`, `app.engine.grading.inference.events-enabled` | 13 | `prc-yml:145,152,178,206,210,213,220,227,334,365`; `prc-prod:53` (`events.kafka` `true`), `:29` (`inference.events-enabled` `false`) | `prc/LlmOutboxHeldMonitor.java:71` | ver archivo | pegamento entre `practical` y `llm`/Kafka | integracion-entre-servicios | desaparece (`PLAN.md:127`); streaming del asistente (`app.assistant.streaming-enabled`): ver GW-4 |
| PRC-13 | `app.git.default-provider`, `app.git.properties-fixture-enabled` | 2 | `prc-yml:674` | `FakeGitHub` | ver archivo | proveedor de Git por defecto y un falso para pruebas | mock-en-produccion | ya resuelta — `practical/plan.md:50-55` (`FakeGitHub` solo en tests) y `practical/plan.md:212-217` (configuración de Git vacía = apagado) |

## roadmap

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| RDM-1 | `app.clients.{motor, courses, lost-lives, chest-reward, course-sections, course-parameters, course-materials, course-cohorts, course-groups, course-restrictions, course-participants, user-profiles}.mode` (`http` / `stub`) | 12 | `rdm-props:101,104,117,124,163,171,185,197,213,225,251,268`; `rdm-prod:39-48` (todos `http`) | `rdm/MotorCatalogConfig.java:31,52,74`, `rdm/CoursesCatalogConfig.java:33,51`, `rdm/ChestRewardConfig.java:27` y otros 9 `*Config`; guarda `rdm/IntegratedClientsValidator.java:18` (`@Profile({"integrated","prod"})`) | `http` | `stub`: no publica ningún cliente (los stubs están en `src/test`) | muerta | desaparece (`roadmap/spec.md:106-110`: los clientes HTTP entre servicios desaparecen) |
| RDM-2 | `app.clients.inventory.mode=http` (en `application-integrated.properties:5`) | 1 | `rdm/application-integrated.properties:5` | **ninguno**: `InventoryProperties` no tiene campo `mode` | `http` | ninguna | muerta | desaparece |
| RDM-3 | `app.clients.course-materials.stub-unavailable` | 1 | `rdm-props:186` | — | `false` | simula el material no disponible | mock-en-produccion | desaparece |
| RDM-4 | `app.kafka.enabled` | 1 | `rdm-props:468` | `rdm/KafkaConsumerConfig.java:31`, `rdm/RoadmapEventListener.java:37` y 8 clases más | `true` | prende oyentes y relé de Kafka | integracion-entre-servicios | desaparece (`roadmap/spec.md:106-110`; `PLAN.md:127`) |
| RDM-5 | `app.sync.jobs.enabled`, `app.recovery.enabled` (más `auto-provision-without-ai`, `system-managed`) | 2 | `rdm-props:380,394` | — | ver archivo | trabajos de sincronización y recuperación | integracion-entre-servicios | desaparece (sin copias que sincronizar; `roadmap/spec.md:106-110`) |
| RDM-6 | `org.neo4j.migrations.enabled` | 1 | `rdm-props:406` | Neo4j | `false` | migraciones del grafo | operativa | desaparece (Neo4j se va: `PLAN.md:127`) |

## sandbox

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| SBX-1 | `app.grading.coordinator.enabled` (y los `dispatched-timeout-check-enabled`, `running-timeout-check-enabled`) | 3 | `sbx-props:106` | `sbx/GradingCoordinator.java:25`, `sbx/DispatchedJobWatchdog.java:28-29`, `sbx/RunningJobWatchdog.java:27-28`, `sbx/JobTimeoutConfiguration.java:22`, `sbx/PendingJobStepConfiguration.java:28` | `false` | `false`: el coordinador y los vigilantes de trabajos vencidos no existen | funcionalidad-a-medias | sin decidir — `grading/spec.md:56` registra que arrancaba apagado; la spec define un worker que pide trabajo (`grading/plan.md:287`), no un coordinador con vigilantes |
| SBX-2 | `app.retention.enabled` | 1 | `sbx-props:163`; `sbx-prod:44` (`false`) | `sbx/RetentionSweeper.java:36`, `sbx/RetentionConfiguration.java:14` | `false` | `false`: el resultado crudo y la salida no se purgan | funcionalidad-a-medias | sin decidir — `grading/plan.md:333` lo deja para `grading-retencion` |
| SBX-3 | `app.github.practical.enabled` | 1 | `sbx-props:173`; `sbx-dev:22` (`false`) | `sbx/GitHubConfiguration.java:40,52,65` | `true` | prende o apaga el acceso a GitHub (dos clases de mentira si está apagado) | mock-en-produccion | ya resuelta — `practical/plan.md:212-217` (configuración de Git vacía = apagado) |
| SBX-4 | `app.security.agent-job-token.enabled` | 1 | `sbx-props:313` | `sbx/JobTokenConfiguration.java:23` | `false` | `false`: el agente de corrección no presenta token de trabajo | seguridad — OFF por defecto | sin decidir — ¿el corrector de `grading` autentica cada trabajo? (`grading/spec.md`, regla de la credencial de máquina `grading/plan.md:331`) |
| SBX-5 | `app.jenkins.enabled` | 1 | `sbx-props:329` | `sbx/JenkinsGrader.java:46`, `sbx/JenkinsEndpointConfiguration.java:12` | `false` | corrección por Jenkins | funcionalidad-a-medias | desaparece (`grading/plan.md:287`: desaparecen GitHub Actions, Jenkins, sus destinos y sus tokens) |
| SBX-6 | `app.sql.enabled`, `app.sql.worker-enabled` | 2 | `sbx-props:345,346` | `sbx/SqlWorker.java:33`, `sbx/SqlRunnerConfiguration.java:15` | `false`, `false` | el corrector de SQL (mismo jar que la `api`) | funcionalidad-a-medias | ya resuelta — `grading/spec.md:50-52` (`sql-runner` y `sqlops`) |
| SBX-7 | `app.multi-org.events.enabled`, `app.outbox.relay.enabled` | 2 | `sbx-props:59` | `sbx/OrganizationStatusListener.java:17`, `sbx/OutboxRelay.java:64` | `false`, `true` | oyente del estado de organización y relé de salida | integracion-entre-servicios | desaparece (`PLAN.md:127`) |
| SBX-8 | `sandbox.composition.enabled`, `sandbox.composition.per-component.enabled`, `app.security.oidc.warm-up-enabled`, `allow-insecure-http` (dos) | 5 | `sbx-props:131,140,179,333` | `sbx/OidcConfiguration.java:56` | `true`, `true`, `true`, `false`, `false` | composición del corrector por componente, precalentado OIDC y HTTP sin TLS | operativa | desaparece (queda encendida) los dos primeros; los `allow-insecure-http` y OIDC: sin tokens entre servicios |

## theoretical-challenge

| Id | Flag | N | Define | Lee | Defecto (servidor) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| THC-1 | `app.security.trusted-gateway.mode` (`off` / `report` / `enforce`) | 1 | `thc-props:68`; `thc-prod:111` (`report`) | `thc/ProductionProperties.java:83` | `off` | `off`: no comprueba nada; `report`: solo registra; `enforce`: 403 | seguridad — OFF por defecto | desaparece (sin gateway) |
| THC-2 | `app.events.publisher.enabled`, `app.events.consumer.enabled` | 2 | `thc-props:232,247`; `thc-prod:99,100` (`true`) | `thc/OutboxEventPublisher.java:47`, `thc/PlatformEventListener.java:17`, `thc/CourseLifecycleListener.java:19` | `false` base, `true` en `prod` | publica y escucha eventos | integracion-entre-servicios | desaparece (`PLAN.md:127`) |
| THC-3 | `app.recalculation.enabled`, `app.correction.manual-deadline.sweep-enabled`, `app.attempts.time-limit-sweep.enabled`, `app.correction.suggestion.sweep-enabled`, `app.integrity.evaluation.enabled`, `app.retention.integrity-snapshot-sweep.enabled`, `app.points-sync.enabled` | 7 | `thc-props:235,283,291,423,493,198,489` | `thc/RecalculationWorker.java:24`, `thc/CorrectionExpirationScheduler.java:17`, `thc/TimeLimitSubmitScheduler.java:14`, `thc/CorrectionSuggestionScheduler.java:15`, `thc/IntegrityEvaluationScheduler.java:11`, `thc/IntegritySnapshotRetentionScheduler.java:14`, `thc/EarlierVersionPointsSyncScheduler.java:11` | ver archivo (la sincronización de puntos con `matchIfMissing`) | trabajos programados de corrección, límite de tiempo e integridad | operativa | desaparece (queda encendida donde el trabajo existe en `challenges`/`theoretical`; `theoretical/spec.md`) |
| THC-4 | `app.correction.handoff.notifications-enabled`, `app.integrity.contact.notifications-enabled` | 2 | `thc-props:312,484` | — | `false`, `false` | avisa del traspaso de corrección y de contactos de integridad | funcionalidad-a-medias | sin decidir — depende de que `notifications` los reciba (`notifications/spec.md`) |
| THC-5 | `DispatchSignatureValidatorStub` (`dev`/`test`) frente a `ServiceTokenDispatchValidator` (`prod`); `ServiceTokenFallbackConfig` (`!prod`) | 2 | perfiles | las clases | `dev`/`test` usan el stub | valida la firma del despacho entre servicios | mock-en-produccion | desaparece (sin tokens entre servicios: `PLAN.md:127`) |

## Los flags que ya tiene el monolito

`backend/` no tiene ningún `@ConditionalOnProperty` ni `System.getenv` en `backend/src/main` (búsqueda vacía). Estos son todos los interruptores y perfiles que existen hoy:

| Id | Flag | N | Define | Lee | Defecto | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| BK-1 | `aulaquest.identity.second-factor.email-enabled` | 1 | `bk-yml:83-84` (comentario); `bk-local:34-37` (apagado) | `IdentitySettings.java:46` | `true` (apagado en `local` y en tests) | prende o apaga el segundo factor por correo para toda la instalación; una organización puede forzarlo o apagarlo | seguridad | queda como flag — `identity-segundo-factor/spec.md:50-51` (prendido por defecto; apagado en `local` y tests); `identity-segundo-factor/tareas.md:110`: hay un test que prueba que está prendido por defecto |
| BK-2 | `aulaquest.identity.cookies.secure` | 1 | `bk-local:41-43` (`false`) | `IdentitySettings.java:39` | `true` | `false`: la cookie viaja sin `Secure` (solo para desarrollo sobre HTTP) | seguridad | queda como flag (solo `local`) |
| BK-3 | `mail.smtp.starttls.enable`, `mail.smtp.starttls.required` (`AULAQUEST_SMTP_STARTTLS`) | 2 | `bk-yml:41-45` | Jakarta Mail | `true` | exige STARTTLS en el envío de correo | seguridad | queda como flag |
| BK-4 | `management.health.mail.enabled` | 1 | `bk-yml:64-65` | Actuator | `false` | el control de salud no toca el servidor de correo | operativa | queda como flag |
| BK-5 | `spring.jpa.hibernate.ddl-auto: validate` | 1 | `bk-yml:21` | Hibernate | `validate` | el esquema solo lo cambian las migraciones | operativa | queda como flag |
| BK-6 | `spring.flyway.out-of-order: true` | 1 | `bk-local:25` | Flyway | solo en `local` | deja correr migraciones de ramas en paralelo | operativa | queda como flag (solo `local`) |
| BK-7 | `@Profile("local")` en `LocalDemoData` | 1 | `LocalDemoData.java:23` | Spring | solo `local` | siembra datos de demo con una clave visible | seguridad | queda como flag (el perfil `local` nunca es el de producción) |
| BK-8 | `@Profile("!test")` en `SmtpMailSender` | 1 | `SmtpMailSender.java:25` | Spring | todo menos tests | los tests no mandan correo | operativa | queda como flag |

Configuración normal que también está: `aulaquest.security.allowed-origins`, `aulaquest.mail.from`, `aulaquest.identity.front-url` y el secreto del JWT (solo el nombre).

## front (`frontend/app`)

Los `environment*.ts` son objetos de TypeScript que se compilan dentro del paquete: **no se cambian en el servidor**; el valor sale del `environment.production.ts` que se haya compilado.

| Id | Flag | N | Define | Lee | Defecto (dev / prod) | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| FE-1 | `godMode` | 1 | `fe-env` | `dev-mock-bank.service.ts:15` | `true` solo en dev | habilita el control de banco de mentira del desarrollo | mock-en-produccion | desaparece (`market/spec.md:66-72`: `DevMockBankController` también se va) |
| FE-2 | `aiCreditsMockEnabled` | 1 | `fe-env`, `fe-prod` | `ai-credits-mock.flag.ts:10` | `true` / `false` | muestra una plantilla de créditos de IA de mentira en el formulario | mock-en-produccion | desaparece (`PLAN.md:31`) |
| FE-3 | `gradingPlanEnabled` | 1 | `fe-env`, `fe-prod`, `grading-plan.preview.ts` | `grading-plan.flag.ts:7` | `false` / `true` | muestra el plan de corrección | operativa | desaparece (queda encendida) |
| FE-4 | `variantsEnabled`, `vpcrEnabled`, `surveyCommentsEnabled` | 3 | `fe-env`, `fe-prod` | `survey-comments.flag.ts:7` | `true` / `false` | funciones aún no publicadas en producción | funcionalidad-a-medias | sin decidir — ¿entran al front nuevo? (`variantsEnabled` va con GW-1) |
| FE-5 | `helpFromManual`, `organizationLogoEnabled`, `customNotificationSoundsEnabled`, `courseJsonImportEnabled`, `notebookKeyChoiceEnabled` | 5 | `fe-env`, `fe-prod` | `help-source.config.ts:8`, `course-import.flag.ts:7`, `notebook-key-choice.flag.ts:7` | `true` / `true` | prenden funciones que ya están terminadas | operativa | desaparece (queda encendida) |
| FE-6 | `chestCoinPrizesEnabled`, `chestXpPrizesEnabled` | 2 | `fe-env`, `fe-prod` | `chest-coin-prizes.flag.ts:7` (nombre del archivo: `chest-coin-prizes`), `challenge-pool-count.service.ts:99` | `true` / `true` | espejo de `market.chests.*` | operativa | sin decidir (junto con MKT-7) |

## cliente de escritorio (`clients/practical-challenge-desktop`)

| Id | Flag | N | Define | Lee | Defecto | Qué hace cada rama | Clase | Destino |
|---|---|---|---|---|---|---|---|---|
| DSK-1 | `TPI_TUTOR_FAKE_MODE` | 1 | `.env.example:24` (comentado) | `dsk/src/main/index.ts:696`, `dsk/src/main/config.ts:338` | sin definir | simula al tutor de IA en el cliente (solo desarrollo) | mock-en-produccion | sin decidir — el cliente de escritorio no está en el plan del monolito |
| DSK-2 | `TPI_ASSISTANT_REVIEW_UI`, `TPI_IDE_TUTORIAL` | 2 | `dsk/agent/assistant-extension/extension.mjs:38,77` | las mismas líneas | sin definir | muestran la interfaz de revisión y el tutorial en el IDE | funcionalidad-a-medias | sin decidir |
| DSK-3 | `TPI_RUNTIME` | 1 | `dsk/…/runtime-flavour.ts:265` | la misma línea | sin definir | elige el entorno de ejecución | operativa | sin decidir |
| DSK-4 | `TPI_GUEST_DEV_SIGNING_KEY`, `TPI_GUEST_DEV_SIGNING_KEY_ID` (valor `dev-only`) | 2 | `dsk/images/guest/build/sign-image.mjs:23-29` | la misma | `dev-only` como respaldo | firma la imagen de la máquina invitada con una clave de desarrollo; la aplicación empaquetada se niega a arrancar con `dev-only` | seguridad | sin decidir — depende de la decisión sobre el cliente de escritorio |

## Totales

Los totales cuentan flags (la suma de la columna N), no filas. Las filas con `N` en 0 (PLT-2 y PLT-6) repiten flags que ya están contados en su servicio. Los 9 interruptores y perfiles del monolito (BK-1 a BK-8) **no** entran en estos totales: son del sistema nuevo y todos quedan como flag.

**Por clasificación**

| Clasificación | Flags |
|---|---|
| `muerta` | 19 |
| `mock-en-produccion` | 29 |
| `integracion-entre-servicios` | 93 |
| `funcionalidad-a-medias` | 111 |
| `operativa` | 110 |
| `seguridad` | 50 |
| `no determinado` | 4 |
| **Total** | **416** |

**Por destino en el remaster**

| Destino | Flags |
|---|---|
| `desaparece` | 236 |
| `ya resuelta` | 36 |
| `pasa a parámetro` | 2 |
| `queda como flag` | 0 |
| `sin decidir` | 142 |
| **Total** | **416** |

**Cruce clasificación × destino**

| Clasificación | `desaparece` | `ya resuelta` | `pasa a parámetro` | `queda como flag` | `sin decidir` | Total |
|---|---|---|---|---|---|---|
| `muerta` | 19 | 0 | 0 | 0 | 0 | 19 |
| `mock-en-produccion` | 24 | 3 | 0 | 0 | 2 | 29 |
| `integracion-entre-servicios` | 80 | 7 | 2 | 0 | 4 | 93 |
| `funcionalidad-a-medias` | 10 | 4 | 0 | 0 | 97 | 111 |
| `operativa` | 91 | 1 | 0 | 0 | 18 | 110 |
| `seguridad` | 12 | 21 | 0 | 0 | 17 | 50 |
| `no determinado` | 0 | 0 | 0 | 0 | 4 | 4 |
| **Total** | **236** | **36** | **2** | **0** | **142** | **416** |

## Lista de cierre 1: flags de `seguridad` que ninguna spec cubre

Son los que arrancan apagados o sin dueño y cuya función hay que decidir. «Sin spec» quiere decir que no encontré la línea de una spec o de `PLAN.md` que los nombre.

- **GW-5** — `gateway.rate-limit.enabled`. Destino: sin decidir — **no hay spec que traiga el límite de pedidos ni el bloqueo por IP**; `identity-segundo-factor/spec.md:31` lo menciona como cosa del gateway; solo el chat trae su propio tope (`chat/plan.md:71`)
- **BKO-13** — `reporting.organization-summary.course-verification`. Destino: sin decidir — no encontré el control en la spec de `reporting`
- **USR-2** — `users.admin-emergency-recovery.run`, `users.breakglass.run` (corredores de línea de comandos). Destino: sin decidir — ¿cómo se recupera la cuenta de administrador en el monolito?
- **USR-3** — `users.admin-emergency-recovery.notifications-enabled`. Destino: sin decidir (junto con USR-2)
- **USR-7** — `users.git-providers.require-email-match`. Destino: sin decidir (junto con USR-5)
- **USR-9** — `users.login-history.alerts-enabled` (`USERS_LOGIN_HISTORY_ALERTS_ENABLED`). Destino: sin decidir — los dispositivos de confianza son `PAR-27` (`identity-segundo-factor`), pero no el aviso de entrada
- **LLM-4** — `llm.credentials.audit-events.enabled`. Destino: sin decidir — la auditoría administrativa es spec propia (`PLAN.md:329` n.º 29)
- **LLM-18** — `llm.moderation.via-gateway`, `llm.moderation.classifiers.llama-guard.enabled`, `llm.moderation.classifiers…. Destino: sin decidir — la moderación de la IA (`ai/spec.md`) no define la selección ni la retención; retención de evidencia: `PAR-16`
- **SBX-4** — `app.security.agent-job-token.enabled`. Destino: sin decidir — ¿el corrector de `grading` autentica cada trabajo? (`grading/spec.md`, regla de la credencial de máquina `grading/plan.md:331`)
- **DSK-4** — `TPI_GUEST_DEV_SIGNING_KEY`, `TPI_GUEST_DEV_SIGNING_KEY_ID` (valor `dev-only`). Destino: sin decidir — depende de la decisión sobre el cliente de escritorio

## Lista de cierre 2: flags `funcionalidad-a-medias` que ninguna spec cubre

- **GW-4** — `gateway.resilience.ws-route-enabled`, `gateway.assessment-transport.sse-enabled` (`GATEWAY_ASSESSMENT_SSE_…. Destino: sin decidir — ¿el monolito expone SSE para el asistente del IDE? No encontré spec que lo diga
- **BKO-9** — `reporting.access.t02-course-config-enabled`. Destino: sin decidir — ¿de dónde saca `reporting` la configuración de vidas por cohorte?
- **BKO-10** — `reporting.practice.sync-enabled`. Destino: sin decidir — la actividad por alumno está resuelta (`PLAN.md:336`), pero no encontré el resumen de práctica
- **BKO-11** — `reporting.access.t01-organization-name-enabled`. Destino: sin decidir — ¿`reporting` lo pide a `identity.spi`?
- **BKO-12** — `reporting.export.names-enabled`. Destino: sin decidir — misma pregunta que BKO-11
- **BKO-14** — `reporting.t08-lives.enabled`. Destino: sin decidir — `economy.spi`, sin spec de `reporting` que lo cite (`reporting/spec.md:61`: «vidas agotadas» queda apagado por defecto)
- **BKO-15** — `app.integration.t07.enabled`, `app.integration.t07.on-behalf-of-enabled`. Destino: sin decidir — la administración de la IA está fuera de `administration` (`administration/spec.md`); toca la spec de `ai`
- **ACC-4** — `app.coins.purchase-refund.enabled`. Destino: sin decidir — ¿el reembolso de compras entra en `economy`/`market`? Ni `economy/spec.md` ni `market/spec.md` lo nombran
- **CRS-4** — `app.invitations.alert-enabled`. Destino: sin decidir — no encontré en `courses/spec.md`
- **ENG-1** — `app.challenge.publication-revision.enabled`. Destino: sin decidir — `challenges` publica desafíos prácticos en proceso con `practical`; confirmar que el congelado de la revisión práctica está en `challenges/spec.md`
- **ENG-6** — `app.attempts.async-provisioning.enabled`. Destino: sin decidir — no encontré en `challenges/spec.md`
- **MKT-5** — `market.ai-credits.enabled`, `.auctions.enabled`, `.chests.enabled`, `.refund.enabled`, `.closure.enabled`. Destino: sin decidir — `market/spec.md:59` los manda a `ai` (ola C); `ai/spec.md` no los nombra
- **MKT-6** — `market.robot-skins.enabled`. Destino: sin decidir — `market/spec.md:56` lista los aspectos como parte de `market` (`market-aspectos`) y recuerda que estaban apagados en prod; no dice si salen prendidos
- **MKT-7** — `market.chests.coin-prizes.enabled`, `market.chests.xp-prizes.enabled`. Destino: sin decidir — el front tiene los espejos `chestCoinPrizesEnabled`/`chestXpPrizesEnabled` (FE-6)
- **MKT-8** — `market.auctions.losing-bids-pay.enabled`. Destino: sin decidir
- **USR-4** — `users.agent.rubric-write-enabled`. Destino: sin decidir — no encontré en `ai/spec.md`
- **USR-5** — `users.git-providers.github.enabled`, `.bitbucket.enabled`, `.gitlab.enabled` (`GITHUB_LINK_ENABLED`, `BITB…. Destino: sin decidir — la integración con GitHub está fuera de `administration`; `practical/plan.md:212-217` pide la configuración de Git vacía = apagada
- **USR-6** — `users.assets.enabled` (`ASSETS_ENABLED`), `users.assets.sweep-enabled`. Destino: sin decidir — no encontré spec de logos ni de imágenes de organización
- **LLM-3** — `llm.platform-ai.enabled`. Destino: sin decidir
- **LLM-5** — `llm.calibration.verdict.mode`, `llm.calibration.drift.enabled`, `llm.calibration.effect.enabled`, `llm.gol…. Destino: sin decidir — `ai/spec.md` no los trae; el demo (`InstitutionalCalibrationDemoSeed`) desaparece por `PLAN.md:31`
- **LLM-8** — `llm.credits.balance-mode`, `llm.credits.http-enabled`, `llm.credits.managed-activation-enabled`, `llm.cred…. Destino: sin decidir — créditos de IA van a `ai` en la ola C (`market/spec.md:59`)
- **LLM-9** — `llm.gateway.economy.observation`, `.charging`, `.enabled-functions`, `.balance-protection`, `.recovery-ena…. Destino: sin decidir (junto con LLM-8)
- **LLM-11** — `llm.agent.enablement-mode`, `llm.agent.conversational.enabled`, `llm.agent.chat.enabled`, `llm.agent.noteb…. Destino: sin decidir — `ai/spec.md` trae el tutor, no el agente de cuaderno
- **LLM-12** — `llm.open-answer.enabled`, `llm.open-answer.ai.enabled`, `llm.open-answer.ai.course-budget.enabled`. Destino: sin decidir
- **LLM-13** — `llm.tutor.quota-enabled`, `llm.tutor.retrieval.enabled`, `llm.tutor.intent-classifier.enabled`. Destino: sin decidir — el tutor está en `ai/spec.md`; `retrieval` e intención no los vi nombrados
- **LLM-16** — `llm.rag.unit-scope.enabled`, `llm.rag.section-availability.enabled`, `llm.rag.index.mode`, `llm.rag.modali…. Destino: sin decidir — `ai/spec.md` no detalla el RAG (qué fuentes entran)
- **LLM-20** — `llm.inference.practical.enabled`, `llm.inference.practical.events.enabled`, `llm.evaluation.score-correcte…. Destino: sin decidir — `ai/spec.md` trae el tutor del intento práctico (`ai/tareas.md:111`); la inferencia por evento no
- **NTF-6** — `app.chat.agent.enabled` (`CHAT_AGENT_ENABLED`). Destino: sin decidir — `chat/plan.md` no lo trae
- **PRC-6** — `app.regrade.enabled`. Destino: sin decidir — apagado en producción; no encontré en `practical/spec.md`
- **PRC-7** — `app.grading-contract.mode`, `app.template-validation.mode` (`shadow`). Destino: sin decidir — ¿entra el contrato como regla dura?
- **SBX-1** — `app.grading.coordinator.enabled` (y los `dispatched-timeout-check-enabled`, `running-timeout-check-enabled`). Destino: sin decidir — `grading/spec.md:56` registra que arrancaba apagado; la spec define un worker que pide trabajo (`grading/plan.md:287`), no un coordinador con vigilantes
- **SBX-2** — `app.retention.enabled`. Destino: sin decidir — `grading/plan.md:333` lo deja para `grading-retencion`
- **THC-4** — `app.correction.handoff.notifications-enabled`, `app.integrity.contact.notifications-enabled`. Destino: sin decidir — depende de que `notifications` los reciba (`notifications/spec.md`)
- **FE-4** — `variantsEnabled`, `vpcrEnabled`, `surveyCommentsEnabled`. Destino: sin decidir — ¿entran al front nuevo? (`variantsEnabled` va con GW-1)
- **DSK-2** — `TPI_ASSISTANT_REVIEW_UI`, `TPI_IDE_TUTORIAL`. Destino: sin decidir

## Preguntas para el dueño

1. **Límite de pedidos y bloqueo por IP** (GW-5). El gateway lo hacía y ninguna spec lo trae, salvo el tope del chat. ¿Va a una spec de `platform` o se da por perdido?
2. **Recuperación de la cuenta de administrador** (USR-2, USR-3). Los corredores de emergencia y su aviso estaban apagados. ¿Qué mecanismo la reemplaza en `identity`?
3. **Aviso de entrada desde un lugar nuevo y geolocalización** (USR-9, USR-11). El viejo lo traía apagado en el código y prendido en el servidor. ¿Entra a `identity`, o los dispositivos de confianza (`PAR-27`) alcanzan?
4. **Créditos de IA y su mercado** (MKT-5, LLM-8, LLM-9). Hay unos 20 flags apagados que ninguna spec trae; `market/spec.md:59` los manda a `ai` en la ola C. ¿Se traen, y en qué ola?
5. **Aspectos del robot y premios de cofre en monedas y XP** (MKT-6, MKT-7, FE-6): estaban apagados en producción. ¿Salen prendidos?
6. **Reembolso de compras** (ACC-4): sus reglas eran provisionales. ¿Existe en `economy`/`market`?
7. **Publicación de desafíos prácticos** (ENG-1) y **coordinador de corrección y retención** (SBX-1, SBX-2): ¿están cubiertos por `challenges` y `grading`? En el viejo arrancaban apagados o fallando cerrados.
8. **Reportes** (BKO-9 a BKO-15): nombre de organización, nombres en las exportaciones, configuración de vidas por cohorte, resumen de práctica y verificación de cursos del PDF. ¿De qué módulos los pide `reporting`?
9. **Auditoría** (BKO-16, LLM-4): auditoría de cursos y de credenciales de IA estaban prendidas o apagadas según el servicio. `PLAN.md:329` (n.º 29) la deja para una spec propia: ¿cuándo?
10. **Cliente de escritorio** (DSK-1 a DSK-4): ¿se mantiene? Trae una clave de firma de desarrollo como respaldo.
11. **Archivo `platform/config/users-service.env`**: está versionado en un repo público con un código de segundo factor fijo y cuentas semilla con claves de demo (PLT-4). ¿Se limpia de la historia? No copio los valores en este documento.
12. **Los 12 flags de `llm.rag.*` y el resto de la IA que no está en `ai/spec.md`** (LLM-5, LLM-11 a LLM-13, LLM-16): ¿qué parte del agente de cuaderno, del RAG y de la calibración entra al módulo `ai`?

## Lo que no pude determinar

- **Los valores reales del servidor.** Solo vi lo que trae `platform/.env.server.example`. Para cada flag, la persona con acceso al servidor tiene que comparar **nombres** de variable (columna «Define» y la lista de ACC) y decir si están definidos; no hace falta pasar valores.
- **Los flags `app.toolchain.*.enabled` y `app.fullstack.stacks.*.enabled`** de `practical` (PRC-9): el código arma el nombre en tiempo de ejecución, así que no pude decir cuáles están prendidos ni dónde se leen uno por uno.
- **Los puntos de lectura de las familias grandes** de `llm-service` y `practical` (celdas `—`): se leen por clases de propiedades enlazadas por prefijo y no los rastreé uno por uno. No cambia la clasificación porque el flag existe y tiene su línea de definición.
- **`MULTI_ORG_MODE` en `notifications`**: el compose lo pasa (`plt/docker-compose.notifications.yml:58`) y no verifiqué si el servicio lo lee.
- **Los envs reales de los servicios que corren en servidores de cada equipo** (`platform/registry/generated/micros.yml` y `platform.env` no traen flags).
- **El estado de las specs que no existen todavía** (`theoretical`, `reporting` de la ola B, `ai` de la ola C): donde dice `sin decidir` o `desaparece (queda encendida)` hay que releer la fila cuando exista la spec.
