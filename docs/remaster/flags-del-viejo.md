# Flags del sistema viejo y su destino en el monolito

Inventario del 2026-12-23 sobre `develop`. Parte de [`auditoria-flags.md`](auditoria-flags.md) (2026-12-21) y la reemplaza en lo que
es **destino**: vuelve a enumerar las flags con un extractor que se puede repetir, da una fila por flag y revisa el destino contra el
`backend/` de hoy. Solo lee archivos versionados. No mira el servidor real ni los archivos restaurados sin versionar.

## En una pantalla

**457 flags**, una por fila: 454 nombres distintos (un nombre tiene dos filas si dos servicios le dan otro destino), 506 contando
cada servicio que la define. La misma flag en varios servicios es una sola fila, en «Transversales».

| Destino | Flags | de ellas dudosas |
|---|---|---|
| siempre prendido | 36 | 0 |
| eliminada | 208 | 34 |
| reemplazada por | 18 | 1 |
| módulo pendiente | 187 | 25 |
| perdida | 8 | 3 |
| **Total** | **457** | **63** |

- **siempre prendido**: el comportamiento está en el `backend/` de hoy y no se apaga. **eliminada**: no se trae, con su motivo.
- **reemplazada por**: hay otra propiedad, ajuste o regla. **módulo pendiente**: la trae una spec que todavía no está hecha.
- **perdida**: corría prendida, no está en el código nuevo y ninguna spec la trae ni la descarta. Son 8 flags de 3 funciones.
- **dudosa**: el destino es mi propuesta y falta que el dueño la confirme.

### Perdidas y dudosas: qué hay que decidir

| # | Tema | Flags | Recomiendo | Decide el dueño |
|---|---|---|---|---|
| 1 | Ayuda con manuales cargados (**perdida**) | `helpFromManual`, `llm.help.embedding.provider` | Traerla: el viejo la tenía prendida en producción. Spec propia (`ai-ayuda`). | ¿La plataforma nueva tiene ayuda con manuales, y en qué módulo? |
| 2 | Historial de entradas y aviso de entrada nueva (**perdida**) | `app.geo.auto-download`, `users.login-history.alerts-enabled`, `users.login-history.purge-enabled` | Traer el historial y el aviso por correo en una spec de `identity`; la geolocalización, solo si el aviso la necesita. | ¿Se avisa de una entrada desde un lugar nuevo? |
| 3 | Bienestar del alumno (**perdida**) | `app.bienestar.accounting-backfill.enabled`, `app.bienestar.lives.refresh-enabled`, `app.bienestar.roadmap-sync.enabled` | No portarlo como estaba (corría sin tres de sus componentes); decidir si `reporting` cubre el riesgo y darlo de baja por escrito. | ¿El bienestar se descarta o entra en una spec de `reporting`? |
| 4 | Guardarraíles del tutor | `llm.tutor.intent-classifier.enabled` | Sumar `ai-guardarrailes` a la lista de specs de `ai`, junto con `ai-moderacion` (que hoy solo nombra chat y comunidad), antes de prender el tutor con alumnos reales. | ¿El tutor sale sin clasificador de intención ni moderación de lo que escribe el alumno? |
| 5 | Términos legales | `app.notifications.terms.active-users.enabled`, `users.terms.activation-job-enabled` | Escribir la spec de términos de `identity` antes de abrir: el viejo los exigía al activar la cuenta. | ¿Hacen falta antes de abrir? |
| 6 | Límite de pedidos | `gateway.rate-limit.enabled` | Dejar el tope único; revisar solo si aparece abuso en la activación o la recuperación de clave. | ¿Alcanza 600/min en `/api/v1/auth/**`, sin los topes de 10/min de registro e invitaciones? |
| 7 | Lenguajes y stacks prácticos | 7 (marcadas «dudosa» en las tablas) | Ya decidido solo Java (n.º 320): anotar que los stacks fullstack quedan para después. | ¿Los stacks fullstack y C#/TypeScript tienen fecha? |
| 8 | Cuenta del administrador y agentes | `llm.platform-ai.enabled`, `users.admin-emergency-recovery.notifications-enabled`, `users.admin-emergency-recovery.run`, `users.agent.rubric-write-enabled`, `users.breakglass.run` | Un comando de recuperación junto a `identity-altas/T4`; los tokens de agente, no traerlos. | ¿Cómo se recupera una organización sin administrador? |
| 9 | Vínculo personal con GitHub | `users.git-providers.github.enabled`, `users.git-providers.require-email-match` | No traerlo: estaba apagado. | Confirmar que se descarta. |
| 10 | Créditos y presupuesto de IA | 11 (marcadas «dudosa» en las tablas) | No traerlos: estaban apagados y `ai` tiene topes diarios. | Confirmar que la IA no cobra saldo. |
| 11 | Cuaderno del agente y su clave | `llm.agent.notebook.enabled`, `llm.agent.notebook.pdf.enabled`, `llm.agent.notebook.student-key-default`, `notebookKeyChoiceEnabled` | No traerlo (apagado en el despliegue) y sacar su opción del front. | ¿El cuaderno existe en el sistema nuevo? |
| 12 | Autoría asistida y certificación de plantillas | `app.authoring.llm.dispatch-enabled`, `app.authoring.llm.events-enabled`, `app.grading-contract.mode`, `app.template-certification.async`, `app.template-ledger.baseline-backfill.enabled`, `app.template-validation.mode` | Nombrarlas en `practical-prueba-docente` y `ai-evaluacion-practicos`; las reglas en `shadow` no se traen. | ¿Se conserva la propuesta de autoría por IA? |
| 13 | Fuentes de reportes sin spec | `ingestion.sources.t07.enabled`, `ingestion.sources.t10.enabled`, `reporting.access.t02-course-config-enabled`, `reporting.practice.sync-enabled`, `reporting.risk.*.lives-exhausted-enabled`, `reporting.t08-lives.enabled` | Anotar en `reporting-reportes` el consumo de IA y el avance del camino; lo apagado no se trae. | ¿Los reportes muestran IA y camino? |
| 14 | OpenAPI publicado | `springdoc.api-docs.enabled`, `springdoc.swagger-ui.enabled` | Sumar springdoc cuando empiece la etapa 6, apagado en producción. | ¿Cómo genera el front su cliente? |
| 15 | Ítems, auditoría de cuentas y boosts | `app.audit.query.enabled`, `app.audit.retention.enabled`, `app.audit.size-metrics.enabled`, `app.audit.store.enabled`, `market.offers.ttl-boost.enabled` | Anotar en `economy-reportes` y `economy-items`; comprobar que la tienda nueva no venda un boost que nadie consume. | ¿La auditoría de cuentas se conserva más allá del libro de movimientos? |
| 16 | Sonidos de aviso | `customNotificationSoundsEnabled` | Decidirlo en la etapa 6 (es solo front). | ¿Se conservan? |
| 17 | Apagadas en el viejo o de infraestructura que no se traen | 7 (marcadas «dudosa» en las tablas) | Descartarlas: no corrían o dependían de la arquitectura vieja. | Confirmar en bloque. |

## Cómo leer las tablas

- «Se define» es el primer lugar donde aparece en la configuración base (o la anotación, si no está en ningún archivo). «Se usa» es quien
  la lee; si la lee una librería o no hay lector versionado, lo dice. El nombre del archivo se busca dentro de la carpeta del servicio
  (`git ls-files services/<servicio> | grep /<archivo>$`); si se repite, la cita trae más ruta.
- «De fábrica» es el valor sin variables de entorno. «En el despliegue» sale del perfil `prod`, `platform/` y los compose de servidor
  de `llm-service` y `practical-challenge`. «la de fábrica» quiere decir que ningún archivo del repo la pisa; el servidor real puede
  tener otro valor.
- En «De fábrica» y «En el despliegue» de una fila transversal, entre paréntesis van los servicios que tienen ese valor.

## Por tabla

| Tabla | Flags | prendido | eliminada | reemplazada | pendiente | perdida |
|---|---|---|---|---|---|---|
| Transversales | 9 | 1 | 6 | 0 | 2 | 0 |
| api-gateway | 7 | 0 | 6 | 1 | 0 | 0 |
| accounting | 44 | 16 | 14 | 0 | 14 | 0 |
| backoffice | 23 | 4 | 9 | 0 | 10 | 0 |
| community | 6 | 1 | 2 | 0 | 3 | 0 |
| course | 16 | 1 | 8 | 1 | 6 | 0 |
| engine-challenge | 21 | 2 | 15 | 1 | 3 | 0 |
| llm-service | 118 | 0 | 38 | 3 | 76 | 1 |
| market | 34 | 1 | 12 | 0 | 21 | 0 |
| notifications | 19 | 2 | 10 | 1 | 3 | 3 |
| practical-challenge | 66 | 4 | 39 | 1 | 22 | 0 |
| roadmap | 21 | 1 | 18 | 0 | 2 | 0 |
| sandbox | 17 | 0 | 7 | 5 | 5 | 0 |
| theoretical-challenge | 14 | 1 | 5 | 0 | 8 | 0 |
| users | 25 | 0 | 11 | 5 | 6 | 3 |
| front | 13 | 2 | 4 | 0 | 6 | 1 |
| cliente de escritorio | 4 | 0 | 4 | 0 | 0 | 0 |

## Tablas

### Transversales (la misma flag en varios servicios)

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:!prod` | practical-challenge: `LocalRegradeRunner.java:35`, theoretical-challenge: `ServiceTokenFallbackConfig.java:13` | practical-challenge: `LocalRegradeRunner.java:35`, theoretical-challenge: `ServiceTokenFallbackConfig.java:13` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:dev` | llm-service: `MockChallengeEnablementAdapter.java:13`, practical-challenge: `DevDeadlineController.java:46`, theoretical-challenge: `H2IdentifierConfiguration.java:22`, users: `DevFixedOtpConfig.java:35` | llm-service: `MockChallengeEnablementAdapter.java:13`, practical-challenge: `DevDeadlineController.java:46`, theoretical-challenge: `H2IdentifierConfiguration.java:22`, users: `DevFixedOtpConfig.java:35` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:prod` | accounting: `ProductionEnvironmentGuard.java:16`, api-gateway: `ProdConfigurationGuard.java:41`, backoffice: `ProdRequiredSettingsConfig.java:24`, engine-challenge: `ProductionRuntimeConfigurationValidator.java:13`, llm-service: `DisabledChallengeEnablementAdapter.java:17`, roadmap: `IntegratedClientsValidator.java:18`, theoretical-challenge: `AuthzModeWarning.java:22`, users: `ProdConfigurationGuard.java:24` | accounting: `ProductionEnvironmentGuard.java:16`, api-gateway: `ProdConfigurationGuard.java:41`, backoffice: `ProdRequiredSettingsConfig.java:24`, engine-challenge: `ProductionRuntimeConfigurationValidator.java:13`, llm-service: `DisabledChallengeEnablementAdapter.java:17`, roadmap: `IntegratedClientsValidator.java:18`, theoretical-challenge: `AuthzModeWarning.java:22`, users: `ProdConfigurationGuard.java:24` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:test` | llm-service: `MockChallengeEnablementAdapter.java:13`, theoretical-challenge: `H2IdentifierConfiguration.java:22` | llm-service: `MockChallengeEnablementAdapter.java:13`, theoretical-challenge: `H2IdentifierConfiguration.java:22` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `authz.kafka.enabled` | accounting: `application.properties:544`, authz-starter: `AuthzKafkaAutoConfiguration.java:20`, backoffice: `application.properties:331`, community: `application.properties:50`, course: `application.properties:56`, engine-challenge: `application.properties:205`, notifications: `application.yml:388`, roadmap: `application.properties:21`, sandbox: `api/…/application.properties:57`, theoretical-challenge: `application.properties:358` | accounting: `AuthzKafkaAutoConfiguration.java:20`, authz-starter: `AuthzKafkaAutoConfiguration.java:20`, backoffice: `AuthzKafkaAutoConfiguration.java:20`, community: `AuthzKafkaAutoConfiguration.java:20`, course: `AuthzKafkaAutoConfiguration.java:20`, engine-challenge: `AuthzKafkaAutoConfiguration.java:20`, notifications: `AuthzKafkaAutoConfiguration.java:20`, roadmap: `AuthzKafkaAutoConfiguration.java:20`, sandbox: `AuthzKafkaAutoConfiguration.java:20`, theoretical-challenge: `AuthzKafkaAutoConfiguration.java:20` | false (accounting, backoffice, community, course, engine-challenge, notifications, roadmap, sandbox, theoretical-challenge); sin valor (no se activa) (authz-starter) | false (`.env.server.example:17`) | invalida por Kafka la caché de permisos | **eliminada**: no hay caché ni Kafka: los permisos se leen en cada pedido |
| `authz.mode` | accounting: `application.properties:538`, backoffice: `application.properties:325`, community: `application.properties:45`, course: `application.properties:51`, engine-challenge: `application.properties:200`, llm-service: `app/…/application.yml:1574`, market: `application.properties:306`, notifications: `application.yml:375`, practical-challenge: `application.yml:717`, roadmap: `application.properties:16`, sandbox: `api/…/application.properties:40`, theoretical-challenge: `application.properties:353` | accounting: `AuthzProperties.java:8`, backoffice: `AuthzProperties.java:8`, community: `AuthzProperties.java:8`, course: `AuthzProperties.java:8`, engine-challenge: `AuthzProperties.java:8`, llm-service: `AuthzProperties.java:8`, market: `AuthzProperties.java:8`, notifications: `AuthzProperties.java:8`, practical-challenge: `AuthzProperties.java:8`, roadmap: `AuthzProperties.java:8`, sandbox: `AuthzProperties.java:8`, theoretical-challenge: `AuthzProperties.java:8` | off | on (`.env.server.example:16`); on (`docker-compose.notifications.yml:59`) (accounting, backoffice, community, engine-challenge, llm-service, market, notifications, roadmap, sandbox); on (`application-prod.properties:33`); on (`.env.server.example:16`) (course); on (`application-prod.properties:71`); on (`docker-compose.yml:47`) (practical-challenge); off (`application-prod.properties:106`); on (`.env.server.example:16`) (theoretical-challenge) | `on`: bloquea lo que el permiso no permite; `shadow`: solo registra; `off`: no chequea | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/platform/spi/security/RequirePermission.java:18` |
| `eureka.client.enabled` | backoffice: `application-dev.properties:17`, course: `application.properties:39`, engine-challenge: `application.properties:217`, market: `application-dev.properties:26`, notifications: `application.yml:452`, roadmap: `EurekaReadinessConfig.java:17`, sandbox: `application-dev.properties:17` | backoffice: `ProdRequiredSettingsConfig.java:51`, course: lo lee la librería, engine-challenge: `ProductionRuntimeConfigurationValidator.java:45`, market: lo lee la librería, notifications: `StartupConfigurationGuard.java:118`, roadmap: `EurekaReadinessConfig.java:17`, sandbox: `EurekaReadinessConfig.java:13` | false (backoffice, market, notifications, sandbox); true (course, engine-challenge); prendida si falta (roadmap) | la de fábrica (backoffice, course, engine-challenge, notifications, roadmap); true (`application-prod.properties:21`) (market); false (`application-prod.properties:20`) (sandbox) | registra el servicio en Eureka | **eliminada**: un solo desplegable, sin registro de servicios |
| `springdoc.api-docs.enabled` | accounting: `application-prod.properties:2`, api-gateway: `application.yml:582`, community: `application-dev.properties:26`, course: `application-prod.properties:8`, roadmap: `application-prod.properties:35`, users: `application.properties:417` | accounting: lo lee la librería, api-gateway: `ProdConfigurationGuard.java:59`, community: lo lee la librería, course: lo lee la librería, roadmap: lo lee la librería, users: lo lee la librería | false (accounting, course, roadmap); true (api-gateway, community, users) | false (`application-prod.properties:2`) (accounting); false (`application-prod.yml:64`) (api-gateway); false (`application-prod.properties:14`) (community); false (`application-prod.properties:8`) (course); false (`application-prod.properties:35`) (roadmap); false (`application-prod.properties:42`) (users) | publica la documentación OpenAPI | **módulo pendiente (dudosa)**: etapa 6 (front): `PLAN.md` §5 pide un cliente generado desde el OpenAPI y `backend/pom.xml` no trae springdoc; en producción estaba apagada |
| `springdoc.swagger-ui.enabled` | accounting: `application-prod.properties:3`, api-gateway: `application.yml:585`, community: `application-dev.properties:27`, course: `application-prod.properties:9`, practical-challenge: `application-prod.properties:88`, roadmap: `application-prod.properties:36`, users: `application.properties:419` | accounting: lo lee la librería, api-gateway: `ProdConfigurationGuard.java:60`, community: lo lee la librería, course: lo lee la librería, practical-challenge: lo lee la librería, roadmap: lo lee la librería, users: lo lee la librería | false (accounting, course, practical-challenge, roadmap); true (api-gateway, community, users) | false (`application-prod.properties:3`) (accounting); false (`application-prod.yml:66`) (api-gateway); false (`application-prod.properties:15`) (community); false (`application-prod.properties:9`) (course); false (`application-prod.properties:88`) (practical-challenge); false (`application-prod.properties:36`) (roadmap); false (`application-prod.properties:43`) (users) | publica la documentación OpenAPI | **módulo pendiente (dudosa)**: etapa 6 (front): `PLAN.md` §5 pide un cliente generado desde el OpenAPI y `backend/pom.xml` no trae springdoc; en producción estaba apagada |

### api-gateway

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `gateway.assessment-transport.sse-enabled` | `application.yml:427` | `AssessmentTransportProperties.java:34` | false | true (`api-gateway.env:17`) | transporte SSE del examen supervisado | **eliminada (dudosa)**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `gateway.bulkhead.enabled` | `application.yml:384` | `BulkheadProperties.java:29` | true | true (`api-gateway.env:4`) | limita la concurrencia por ruta | **eliminada**: sin gateway |
| `gateway.rate-limit.enabled` | `application.yml:439` | `RateLimitProperties.java:15` | true | la de fábrica | tope de pedidos por IP y por ruta | **reemplazada por (dudosa)**: `aulaquest.security.rate-limit` (`backend/src/main/java/com/aulaquest/platform/infrastructure/security/RateLimitFilter.java:28`), siempre activo, solo en `/api/v1/auth/**` |
| `gateway.resilience.ws-route-enabled` | `application.yml:411` | `ResilienceProperties.java:36` | false | la de fábrica | ruta de WebSocket por el gateway | **eliminada**: apagada en el viejo; sin gateway |
| `gateway.session.legacy-fallback.enabled` | `application-prod.yml:53` | sin lector en los archivos versionados | true | true (`application-prod.yml:53`) | ninguna: no tenía lector | **eliminada**: flag muerta |
| `gateway.upstream-retry.enabled` | `application.yml:396` | `StaleConnectionRetryFilter.java:45` | true | la de fábrica | reintenta una conexión vencida hacia un servicio | **eliminada**: sin red entre servicios |
| `gateway.variants.enabled` | `application.yml:201` | `ServedByHeaderFilter.java:26` | false | false (`application-prod.yml:57`); true (`api-gateway.env:14`) | enruta por variante de despliegue (A/B) | **eliminada**: un solo desplegable |

### accounting

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `accounting.messaging.consumers-enabled` | `application.properties:481` | `ChallengeEventsListener.java:21` | false | true (`application-prod.properties:96`) | oyentes, relé y reloj de Kafka | **eliminada**: sin Kafka |
| `accounting.messaging.relay-on-commit-enabled` | `application.properties:529` | `OutboxRelayTrigger.java:44` | true | la de fábrica | oyentes, relé y reloj de Kafka | **eliminada**: sin Kafka |
| `accounting.messaging.scheduling-enabled` | `MessagingSchedulingConfig.java:27` | `MessagingSchedulingConfig.java:27` | prendida si falta | la de fábrica | oyentes, relé y reloj de Kafka | **eliminada**: sin Kafka |
| `app.accounts.lifecycle-enabled` | `application.properties:53` | `AccountArchiveExecutionConfiguration.java:10` | true | la de fábrica | archiva las cuentas al archivar la cohorte | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/infrastructure/CoursesEvents.java:34` |
| `app.accounts.queries-enabled` | `application.properties:49` | `AccountController.java:28` | false | true (`application-prod.properties:7`) | endpoints de consulta de cuentas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/EconomyAccountController.java:32` |
| `app.accounts.reserved-reconciliation.enabled` | `application.properties:266` | `ReservedReconciliationJob.java:31` | true | la de fábrica | conciliaciones de saldos (solo diagnosticaban) | **eliminada**: `docs/specs/economy/spec.md:23` |
| `app.audit.query.enabled` | `application.properties:314` | `AuditTrailController.java:30` | false | true (`application-prod.properties:13`) | guarda, consulta, mide y purga la auditoría de cuentas | **módulo pendiente (dudosa)**: `economy-reportes` trae la auditoría de una cuenta (`docs/specs/economy/spec.md:61`); el libro de movimientos es permanente, la retención no se trae |
| `app.audit.retention.enabled` | `application.properties:328` | `JdbcArchivedCohortReader.java:19` | false | true (`application-prod.properties:18`) | guarda, consulta, mide y purga la auditoría de cuentas | **módulo pendiente (dudosa)**: `economy-reportes` trae la auditoría de una cuenta (`docs/specs/economy/spec.md:61`); el libro de movimientos es permanente, la retención no se trae |
| `app.audit.size-metrics.enabled` | `application.properties:320` | `JdbcAuditTableSizeReader.java:19` | true | la de fábrica | guarda, consulta, mide y purga la auditoría de cuentas | **módulo pendiente (dudosa)**: `economy-reportes` trae la auditoría de una cuenta (`docs/specs/economy/spec.md:61`); el libro de movimientos es permanente, la retención no se trae |
| `app.audit.store.enabled` | `application.properties:304` | `JdbcAuditEntryStore.java:30` | true | la de fábrica | guarda, consulta, mide y purga la auditoría de cuentas | **módulo pendiente (dudosa)**: `economy-reportes` trae la auditoría de una cuenta (`docs/specs/economy/spec.md:61`); el libro de movimientos es permanente, la retención no se trae |
| `app.catalog.publisher.enabled` | `application.properties:57` | `ParameterCatalogPublisher.java:26` | true | la de fábrica | publica el catálogo de parámetros por Kafka | **eliminada**: cada módulo declara sus parámetros en `administration` |
| `app.challenges.life-outcomes.enabled` | `application.properties:281` | `ChallengeEconomicOutcomeController.java:26` | true | la de fábrica | vida en juego y liquidación del desafío | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:12` |
| `app.challenges.rectification.enabled` | `application.properties:248` | `ChallengeEventsInboundHandler.java:67` | true | la de fábrica | rectifica el resultado de un desafío | **módulo pendiente**: `economy-items` y `challenges-notas` (`docs/specs/economy/spec.md:51`) |
| `app.challenges.reservations.enabled` | `application.properties:196` | `ChallengeReservationsConfiguration.java:22` | true | la de fábrica | vida en juego y liquidación del desafío | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:12` |
| `app.challenges.resolver.enabled` | `application.properties:241` | `ChallengeEventsInboundHandler.java:33` | true | la de fábrica | vida en juego y liquidación del desafío | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:12` |
| `app.challenges.stale-reservations.enabled` | `application.properties:174` | `StaleReservationReleaseJob.java:47` | false | true (`application-prod.properties:56`) | libera vidas en juego que quedaron colgadas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/challenges/infrastructure/AttemptExpiryJob.java:28` |
| `app.coins.chest-coin-prize.enabled` | `application.properties:82` | `ChestCoinPrizeConfiguration.java:25` | true | la de fábrica | premio en monedas de un cofre | **módulo pendiente**: `market-cofres` / `roadmap-cofre` (`docs/specs/economy/spec.md:68`) |
| `app.coins.grant.debit-enabled` | `application.properties:104` | `CoinGrantProperties.java:27` | true | la de fábrica | ajuste manual de monedas (dar y quitar) | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/GrantController.java:44` |
| `app.coins.grant.enabled` | `application.properties:98` | `CoinGrantConfiguration.java:10` | false | true (`application-prod.properties:41`) | ajuste manual de monedas (dar y quitar) | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/GrantController.java:44` |
| `app.coins.history.enabled` | `application.properties:67` | `CoinsHistoryController.java:32` | true | la de fábrica | historial de monedas y de vidas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/EconomyAccountController.java:38` |
| `app.coins.purchase-refund.enabled` | `application.properties:77` | `PurchaseRefundConfiguration.java:26` | false | la de fábrica | devuelve monedas por una compra anulada | **eliminada (dudosa)**: estaba apagada (reglas provisionales); con cobro y entrega en una transacción no hay compra a medias y ninguna spec trae reembolsos |
| `app.coins.reconciliation.enabled` | `application.properties:68` | `CoinsReconciliationController.java:29` | true | la de fábrica | conciliaciones de saldos (solo diagnosticaban) | **eliminada**: `docs/specs/economy/spec.md:23` |
| `app.coins.reconciliation.job-enabled` | `application.properties:115` | `CoinsReconciliationJob.java:23` | true | la de fábrica | conciliaciones de saldos (solo diagnosticaban) | **eliminada**: `docs/specs/economy/spec.md:23` |
| `app.coins.reversal-handler.enabled` | `application.properties:73` | `ReversalAuthorizationGuard.java:19` | false | la de fábrica | anula movimientos por pedido de otro servicio | **eliminada**: `docs/specs/economy/spec.md:84` |
| `app.coins.writer.enabled` | `application.properties:66` | `ChestCoinPrizeConfiguration.java:25` | true | la de fábrica | escribe movimientos de monedas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:12` |
| `app.holds.collective.enabled` | `application.properties:150` | `CollectiveChargeConfiguration.java:27` | true | la de fábrica | reservas de monedas (subastas y compras colectivas) y de compra directa | **módulo pendiente**: `economy-reservas` para subastas y metas; la reserva de compra directa se va con la saga (`docs/specs/economy/spec.md:58`) |
| `app.holds.commands.enabled` | `application.properties:124` | `CoinHoldsConfiguration.java:43` | true | la de fábrica | reservas de monedas (subastas y compras colectivas) y de compra directa | **módulo pendiente**: `economy-reservas` para subastas y metas; la reserva de compra directa se va con la saga (`docs/specs/economy/spec.md:58`) |
| `app.holds.expiration.enabled` | `application.properties:165` | `CoinHoldExpirationConfiguration.java:28` | true | la de fábrica | reservas de monedas (subastas y compras colectivas) y de compra directa | **módulo pendiente**: `economy-reservas` para subastas y metas; la reserva de compra directa se va con la saga (`docs/specs/economy/spec.md:58`) |
| `app.holds.http.enabled` | `application.properties:129` | `CoinHoldsConfiguration.java:152` | false | true (`application-prod.properties:49`) | reservas de monedas (subastas y compras colectivas) y de compra directa | **módulo pendiente**: `economy-reservas` para subastas y metas; la reserva de compra directa se va con la saga (`docs/specs/economy/spec.md:58`) |
| `app.holds.parameters.backoffice-enabled` | `application.properties:143` | `CoinHoldsConfiguration.java:84` | true | la de fábrica | toma los parámetros de las reservas desde backoffice | **eliminada**: sin cliente entre servicios; los parámetros salen de `administration.spi` |
| `app.holds.queries.enabled` | `application.properties:159` | `CoinHoldQueryConfiguration.java:19` | true | la de fábrica | reservas de monedas (subastas y compras colectivas) y de compra directa | **módulo pendiente**: `economy-reservas` para subastas y metas; la reserva de compra directa se va con la saga (`docs/specs/economy/spec.md:58`) |
| `app.instance-lock.enabled` | `application.properties:426` | `InstanceLock.java:44` | true | la de fábrica | impide dos instancias a la vez | **eliminada**: una sola instancia (`PLAN.md` §11 n.º 38) |
| `app.inventory.equip.require-confirmed-purchase` | `InventoryPurchaseAdapter.java:37` | `InventoryPurchaseAdapter.java:37` | true | la de fábrica | solo se equipa un ítem con compra confirmada | **módulo pendiente**: `economy-items` (`docs/specs/economy/spec.md:51`) |
| `app.inventory.equipment.enabled` | `application.properties:236` | `InventoryEquipmentController.java:29` | true | la de fábrica | equipar ítems y vencerlos | **módulo pendiente**: `economy-items` (`docs/specs/economy/spec.md:51`) |
| `app.inventory.expiration.enabled` | `application.properties:219` | `InventoryExpirationConfiguration.java:29` | true | la de fábrica | equipar ítems y vencerlos | **módulo pendiente**: `economy-items` (`docs/specs/economy/spec.md:51`) |
| `app.inventory.queries.enabled` | `application.properties:225` | `InventoryQueryController.java:33` | false | true (`application-prod.properties:25`) | consultar y entregar ítems comprados | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/EconomyAccountController.java:54` |
| `app.inventory.writer.enabled` | `application.properties:213` | `InventoryClockConfiguration.java:17` | true | la de fábrica | consultar y entregar ítems comprados | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/EconomyAccountController.java:54` |
| `app.lifeholds.enabled` | `application.properties:191` | `LifeHoldsConfiguration.java:29` | true | la de fábrica | vida en juego y liquidación del desafío | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:12` |
| `app.lives.availability.enabled` | `application.properties:277` | `LivesAvailabilityController.java:28` | true | la de fábrica | consulta de vidas disponibles para otros servicios | **eliminada**: `docs/specs/economy/spec.md:88` |
| `app.lives.history.enabled` | `application.properties:299` | `LivesHistoryController.java:31` | false | true (`application-prod.properties:10`) | historial de monedas y de vidas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/api/EconomyAccountController.java:38` |
| `app.lives.purchase.enabled` | `application.properties:63` | `LifePurchaseConfirmedInboundHandler.java:27` | true | la de fábrica | escribe vidas y acredita la vida comprada | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/market/application/PurchaseService.java:143` |
| `app.lives.reconciliation.enabled` | `application.properties:255` | `LivesReconciliationController.java:30` | true | la de fábrica | conciliaciones de saldos (solo diagnosticaban) | **eliminada**: `docs/specs/economy/spec.md:23` |
| `app.lives.reconciliation.job-enabled` | `application.properties:256` | `LivesReconciliationJob.java:22` | true | la de fábrica | conciliaciones de saldos (solo diagnosticaban) | **eliminada**: `docs/specs/economy/spec.md:23` |
| `app.lives.writer.enabled` | `application.properties:60` | `InitialLivesAdapter.java:26` | true | la de fábrica | escribe vidas y acredita la vida comprada | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/market/application/PurchaseService.java:143` |

### backoffice

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `app.integration.t07.enabled` | `application.properties:335` | `LlmCalibrationClientConfig.java:27` | false | la de fábrica | administración de IA real en vez de valores vacíos | **módulo pendiente**: `ai-proveedores` / `ai-calibracion` (`docs/specs/ai/spec.md:80`); estaban apagadas |
| `app.integration.t07.on-behalf-of-enabled` | `application.properties:336` | `T07ClientProperties.java:38` | false | la de fábrica | administración de IA real en vez de valores vacíos | **módulo pendiente**: `ai-proveedores` / `ai-calibracion` (`docs/specs/ai/spec.md:80`); estaban apagadas |
| `app.scheduling.lock.enabled` | `SchedulerLockConfig.java:21` | `SchedulerLockConfig.java:21` | prendida si falta | la de fábrica | bloqueo distribuido de tareas | **eliminada**: una sola instancia |
| `audit.course-events.enabled` | `application.properties:373` | `CourseAuditProperties.java:18` | true | la de fábrica | registra la auditoría administrativa de cursos y credenciales | **módulo pendiente**: `administration-auditoria` (`docs/specs/administration/spec.md:38`) |
| `audit.llm-credential-events.enabled` | `application.properties:376` | `LlmCredentialAuditProperties.java:22` | true | la de fábrica | registra la auditoría administrativa de cursos y credenciales | **módulo pendiente**: `administration-auditoria` (`docs/specs/administration/spec.md:38`) |
| `ingestion.sources.t05.enabled` | `application.properties:130` | `PracticeChallengeIngestor.java:88` | false | true (`application-prod.properties:74`) | alimenta los reportes con práctica y economía | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/reporting/infrastructure/ActivityEvents.java:35` |
| `ingestion.sources.t07.enabled` | `application.properties:126` | `LlmEventConsumer.java:23` | false | true (`application-prod.properties:64`) | alimenta los reportes con consumo de IA y avance del camino | **módulo pendiente (dudosa)**: ninguna spec trae esas dos fuentes; `reporting` hoy escucha `challenges` y `economy`; decidir si van a `reporting-reportes` |
| `ingestion.sources.t08.enabled` | `application.properties:119` | `EconomyTransactionConsumer.java:21` | false | true (`application-prod.properties:65`) | alimenta los reportes con práctica y economía | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/reporting/infrastructure/ActivityEvents.java:35` |
| `ingestion.sources.t10.enabled` | `application.properties:121` | `RoadmapEventConsumer.java:19` | false | true (`application-prod.properties:70`) | alimenta los reportes con consumo de IA y avance del camino | **módulo pendiente (dudosa)**: ninguna spec trae esas dos fuentes; `reporting` hoy escucha `challenges` y `economy`; decidir si van a `reporting-reportes` |
| `parameters.catalog.consumer.enabled` | `application.properties:100` | `ParameterCatalogConsumer.java:29` | false | la de fábrica | escucha el catálogo de parámetros | **eliminada**: sin Kafka: `administration.spi` |
| `reporting.access.rls-enabled` | `application.properties:157` | `ReportAccessProperties.java:22` | true | la de fábrica | cada docente ve solo lo suyo | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/reporting/application/CohortReportGuard.java:32` |
| `reporting.access.t01-organization-name-enabled` | `application.properties:229` | `T01OrganizationClientConfig.java:36` | false | la de fábrica | nombres de alumnos y de organización en los reportes | **módulo pendiente**: `reporting-reportes`; estaban apagadas |
| `reporting.access.t02-course-config-enabled` | `application.properties:163` | `T02ClientConfig.java:58` | false | la de fábrica | toma la configuración y las vidas de la cohorte de otro servicio | **eliminada (dudosa)**: apagadas en el viejo; las prácticas y vidas por cohorte quedan para `practical` y `economy` (`reporting/spec.md`) |
| `reporting.access.t02-membership-enabled` | `application.properties:160` | `T02ClientConfig.java:39` | true | la de fábrica | copia el padrón y la condición de docente desde `course` | **eliminada**: sin copias: `courses.spi` (`docs/specs/reporting/spec.md:49`) |
| `reporting.export.names-enabled` | `application.properties:244` | `ExportNamesClientConfig.java:27` | false | la de fábrica | nombres de alumnos y de organización en los reportes | **módulo pendiente**: `reporting-reportes`; estaban apagadas |
| `reporting.ingestion.t02-cohort-archived-enabled` | `application.properties:370` | `SurveyIngestionProperties.java:23` | false | true (`application-prod.properties:83`) | avisa a reportes que la cohorte se archivó | **eliminada**: el estado se pregunta a `courses.spi` en cada pedido |
| `reporting.ingestion.t02-survey-enabled` | `application.properties:367` | `SurveyIngestionProperties.java:20` | false | true (`application-prod.properties:79`) | ingiere las encuestas de la cohorte | **módulo pendiente**: `reporting-encuestas` (`docs/specs/reporting/spec.md:39`), después de `courses-encuestas` |
| `reporting.organization-attestation.enabled` | `application.properties:138` | `OrganizationAttestationWebConfig.java:26` | true | la de fábrica | constancia de organización y verificación de cursos en el PDF | **módulo pendiente**: `reporting-reportes` (`docs/specs/reporting/spec.md:41`) |
| `reporting.practice.sync-enabled` | `application.properties:195` | `PracticeClientConfig.java:31` | false | la de fábrica | trae el resumen de práctica | **eliminada (dudosa)**: apagada en el viejo |
| `reporting.projection.enabled` | `application.properties:142` | `ReadModelProjectionProperties.java:49` | true | la de fábrica | guarda la actividad por alumno para los reportes | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/reporting/api/PanelController.java:18` |
| `reporting.projection.t02-roster-enabled` | `application.properties:153` | `ReadModelProjectionProperties.java:92` | false | la de fábrica | copia el padrón y la condición de docente desde `course` | **eliminada**: sin copias: `courses.spi` (`docs/specs/reporting/spec.md:49`) |
| `reporting.risk.*.lives-exhausted-enabled` | `RiskProperties.java:61` | `RiskProperties.java:61` | false | la de fábrica | suma «vidas agotadas» a la regla de riesgo | **eliminada (dudosa)**: apagada en el viejo; la regla nueva está en `reporting` |
| `reporting.t08-lives.enabled` | `application.properties:268` | `T08ClientConfig.java:35` | false | la de fábrica | toma la configuración y las vidas de la cohorte de otro servicio | **eliminada (dudosa)**: apagadas en el viejo; las prácticas y vidas por cohorte quedan para `practical` y `economy` (`reporting/spec.md`) |

### community

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `app.agent-notes.expiration.enabled` | `application.properties:118` | `AgentNoteExpirationJob.java:24` | true | la de fábrica | vence las notas del agente en las publicaciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `app.challenges.release-notifications.enabled` | `application.properties:217` | `ChallengeReleaseNotificationJob.java:9` | true | la de fábrica | avisa que la resolución de un desafío quedó visible | **módulo pendiente**: `community-resoluciones` (`docs/specs/community/spec.md:49`) |
| `app.multi-org.mode` | `application.properties:53` | `OrganizationPolicy.java:46` | on | on (`.env.server.example:15`); on (`docker-compose.notifications.yml:58`) | controla que una organización no vea datos de otra | **siempre prendido**: confirmado en `backend/src/test/java/com/aulaquest/architecture/DataOwnershipTest.java:28` |
| `app.outbox.purge.enabled` | `application.properties:209` | `OutboxPurgeJob.java:24` | true | la de fábrica | publica y limpia la bandeja de eventos | **eliminada**: sin Kafka |
| `app.outbox.relay.enabled` | `application.properties:202` | `OutboxRelay.java:34` | true | la de fábrica | publica y limpia la bandeja de eventos | **eliminada**: sin Kafka |
| `app.reports.reminders.enabled` | `application.properties:122` | `PendingReportReminderJob.java:17` | true | la de fábrica | recuerda a los moderadores los reportes pendientes | **módulo pendiente**: `community-moderadores` (`docs/specs/community/spec.md:56`) |

### course

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `app.calibration-due.enabled` | `application.properties:145` | `CalibrationDueJob.java:47` | true | la de fábrica | avisa vencimientos y reconcilia la calibración | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `app.calibration-reconcile.enabled` | `application.properties:86` | `CalibrationReconcileJob.java:93` | true | la de fábrica | avisa vencimientos y reconcilia la calibración | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `app.content.reject-github-links` | `application.properties:182` | `CourseContentService.java:144` | true | la de fábrica | rechaza enlaces de GitHub en los contenidos | **módulo pendiente**: `courses-contenidos` (`docs/specs/courses/spec.md:37`) |
| `app.course-import.jobs.enabled` | `application.properties:232` | `CourseImportController.java:48` | true | la de fábrica | importación de cursos en segundo plano | **módulo pendiente**: `courses-configuracion` (`docs/specs/courses/spec.md:48`) |
| `app.git.default-provider` | `application.properties:159` | `GitProviderProperties.java:20` | GITHUB | la de fábrica | proveedor de Git por defecto | **reemplazada por**: la conexión de GitHub de la organización (`backend/src/main/java/com/aulaquest/practical/domain/GitProvider.java:5`) |
| `app.invitations.alert-enabled` | `application.properties:138` | `InvitationProperties.java:39` | false | la de fábrica | avisa de invitaciones sin usar | **módulo pendiente**: `courses-padron-e-invitaciones` (`docs/specs/courses/spec.md:39`); estaba apagada |
| `app.kafka.listener-auto-startup` | `application.properties:122` | `KafkaIntegrationProperties.java:71` | true | la de fábrica | publica y escucha Kafka | **eliminada**: sin Kafka |
| `app.kafka.notify-pending-enrollments` | `application.properties:116` | `KafkaIntegrationProperties.java:62` | true | la de fábrica | publica y escucha Kafka | **eliminada**: sin Kafka |
| `app.kafka.outbox-enabled` | `application.properties:125` | `KafkaIntegrationProperties.java:91` | true | la de fábrica | publica y escucha Kafka | **eliminada**: sin Kafka |
| `app.kafka.parameters-catalog-enabled` | `application.properties:114` | `KafkaIntegrationProperties.java:55` | true | la de fábrica | publica y escucha Kafka | **eliminada**: sin Kafka |
| `app.llm.active-calibration-client` | `application.properties:82` | `GatewayActiveCalibrationClient.java:25` | gateway | la de fábrica | elige el cliente de calibración (`mock`: no hay calibración) | **eliminada**: sin cliente HTTP: llamada en proceso cuando exista `ai-calibracion` |
| `app.organization.require-context` | `OrganizationScope.java:38` | `OrganizationScope.java:38` | true | la de fábrica | exige organización en el pedido | **siempre prendido**: confirmado en `backend/src/test/java/com/aulaquest/architecture/DataOwnershipTest.java:28` |
| `app.repair.github-links.dry-run` | `application.properties:187` | `GithubLinkRepairJob.java:74` | true | la de fábrica | reparaciones de datos viejos | **eliminada**: el monolito arranca con base vacía (`PLAN.md` §2) |
| `app.repair.github-links.enabled` | `application.properties:186` | `GithubLinkRepairJob.java:28` | false | la de fábrica | reparaciones de datos viejos | **eliminada**: el monolito arranca con base vacía (`PLAN.md` §2) |
| `app.repair.student-numbers.enabled` | `application.properties:194` | `StudentNumberBackfillJob.java:16` | true | la de fábrica | reparaciones de datos viejos | **eliminada**: el monolito arranca con base vacía (`PLAN.md` §2) |
| `attendance.ticket.cookie-secure` | `application.properties:209` | `AttendanceExitPublicApiController.java:67` | true | la de fábrica | cookie `Secure` del ticket de asistencia | **módulo pendiente**: `courses-asistencia` (`docs/specs/courses/spec.md:44`) |

### engine-challenge

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:dev&!prod` | `DevCorsConfig.java:24` | `DevCorsConfig.java:24` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `app.accounting.economic-outcome.enabled` | `application.properties:307` | `AttemptEconomicBreakdownQuery.java:36` | false | la de fábrica | informa el resultado a `accounting` y lo reconcilia | **eliminada**: llamada en proceso a `economy.spi` |
| `app.accounting.life-outcome-reconciliation.enabled` | `application.properties:299` | `AttemptLifeOutcomeReconciler.java:63` | false | la de fábrica | informa el resultado a `accounting` y lo reconcilia | **eliminada**: llamada en proceso a `economy.spi` |
| `app.administration.catalog-publisher-enabled` | `application.properties:164` | `ParameterCatalogPublisher.java:80` | true | la de fábrica | parámetros por eventos | **eliminada**: sin Kafka: `administration.spi` |
| `app.administration.events-enabled` | `application.properties:159` | `AdministrationParametersEventConsumer.java:18` | true | la de fábrica | parámetros por eventos | **eliminada**: sin Kafka: `administration.spi` |
| `app.attempts.async-provisioning.enabled` | `application.properties:187` | `AsyncProvisioningProperties.java:19` | false | la de fábrica | prepara el intento en segundo plano | **eliminada**: `docs/specs/challenges/spec.md:87` |
| `app.attempts.node-ai-override` | `application.properties:185` | `NodeOverrideProperties.java:26` | true | la de fábrica | el nodo del camino cambia la IA del intento | **módulo pendiente**: nodos con IA, con `ai` (`docs/specs/roadmap/spec.md:94`) |
| `app.attempts.node-item-override` | `application.properties:186` | `NodeOverrideProperties.java:27` | true | la de fábrica | el nodo del camino cambia los ítems permitidos | **módulo pendiente**: `challenges-items` (`docs/specs/challenges/spec.md:66`) |
| `app.challenge-copy.enabled` | `application.properties:81` | `ChallengeCopyRecoveryWorker.java:10` | true | la de fábrica | barridos que recuperan estados cuando otro servicio no contestó | **eliminada**: `docs/specs/challenges/spec.md:83` |
| `app.challenge.opening.enabled` | `application.properties:87` | `ChallengeOpeningWorker.java:10` | true | la de fábrica | barridos que recuperan estados cuando otro servicio no contestó | **eliminada**: `docs/specs/challenges/spec.md:83` |
| `app.challenge.publication-revision.enabled` | `application.properties:92` | `GatewayPracticalFreezePort.java:34` | false | la de fábrica | congela la revisión práctica al publicar (apagada: ningún práctico se publica) | **reemplazada por**: el congelado al publicar, siempre activo (`docs/specs/practical/spec.md:149`) |
| `app.correction.ai-wait.tutor-enabled` | `application.properties:176` | `AttemptAiWaitProperties.java:32` | false | la de fábrica | tiempo máximo de la autoevaluación y de la espera de la IA | **eliminada (dudosa)**: `docs/specs/challenges/spec.md:83` |
| `app.correction.auto-evaluation.enabled` | `application.properties:173` | `AutoEvaluationTimeoutWorker.java:16` | true | la de fábrica | tiempo máximo de la autoevaluación y de la espera de la IA | **eliminada (dudosa)**: `docs/specs/challenges/spec.md:83` |
| `app.correction.expiration-enabled` | `application.properties:166` | `AttemptExpirationSweep.java:37` | true | la de fábrica | cierra los intentos vencidos | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/challenges/infrastructure/AttemptExpiryJob.java:28` |
| `app.correction.manual-expiration-enabled` | `AttemptExpirationProperties.java:104` | `AttemptExpirationProperties.java:104` | false | la de fábrica | vence la corrección manual | **módulo pendiente**: `challenges-notas` (`docs/specs/challenges/spec.md:61`); estaba apagada |
| `app.outbox.publisher-enabled` | `application.properties:264` | `OutboxConfiguration.java:40` | true | la de fábrica | publica y limpia la bandeja de eventos | **eliminada**: sin Kafka |
| `app.outbox.purge-enabled` | `application.properties:266` | `OutboxPurgeJob.java:28` | false | la de fábrica | publica y limpia la bandeja de eventos | **eliminada**: sin Kafka |
| `app.practical-challenge.reconciliation.enabled` | `application.properties:51` | `PracticalAttemptRecovery.java:22` | true | la de fábrica | barridos que recuperan estados cuando otro servicio no contestó | **eliminada**: `docs/specs/challenges/spec.md:83` |
| `app.progress.student-course-check.enabled` | `application.properties:134` | `ChallengeIntro.java:40` | false | la de fábrica | exige inscripción para abrir un intento | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/courses/spi/CohortMemberships.java:29` |
| `app.theoretical-challenge.reconciliation.enabled` | `application.properties:95` | `TheoreticalAttemptRecovery.java:20` | true | la de fábrica | barridos que recuperan estados cuando otro servicio no contestó | **eliminada**: `docs/specs/challenges/spec.md:83` |
| `challenge.stubs.enabled` | `application-dev.properties:21` | `DevStubServiceTokenProvider.java:16` | true | la de fábrica | simula a los otros servicios en desarrollo | **eliminada**: sin mocks en producción (`PLAN.md` §2) |

### llm-service

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:!demo` | `AssignedModerationClassifiers.java:41` | `AssignedModerationClassifiers.java:41` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:!dev&!test` | `EmbeddingPortProductionGuard.java:16` | `EmbeddingPortProductionGuard.java:16` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:default` | `DisabledChallengeEnablementAdapter.java:17` | `DisabledChallengeEnablementAdapter.java:17` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:demo` | `ModerationDemoConsoleController.java:33` | `ModerationDemoConsoleController.java:33` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:local-demo` | `OpenAiCompatibleAutoConfiguration.java:25` | `OpenAiCompatibleAutoConfiguration.java:25` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:workbench` | `WorkbenchCalibrationSeed.java:23` | `WorkbenchCalibrationSeed.java:23` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `MULTI_ORG_MODE` | `llm-service/compose.smoke.yaml:7` | sin lector en los archivos versionados | off | on (`.env.server.example:15`); on (`docker-compose.notifications.yml:58`) | alias sin lector en este servicio | **eliminada**: flag muerta |
| `NOTIFICATIONS_ENABLED` | `shadow/compose.smoke.yaml:16` | sin lector en los archivos versionados | false | la de fábrica | alias de `llm.notifications.enabled` | **eliminada**: sin Kafka |
| `app.security.trust-unsigned-bearer` | `app/…/application.yml:1572` | `GatewayIdentityFilter.java:55` | false | false (`application-prod.yml:86`) | acepta un token sin firmar | **eliminada**: sin tokens entre servicios |
| `llm.agent.chat.enabled` | `app/…/application.yml:877` | `AgentChatController.java:68` | true | la de fábrica | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.agent.conversational.enabled` | `app/…/application.yml:866` | `AgentMentionService.java:261` | true | la de fábrica | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.agent.enablement-mode` | `app/…/application.yml:851` | `AgentEnablementService.java:41` | all | la de fábrica | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.agent.enforce-gateway-identity` | `app/…/application.yml:846` | `AgentGatewayAuthorization.java:49` | false | la de fábrica | comprueba la identidad que manda el gateway | **eliminada**: sin gateway |
| `llm.agent.mentions.enabled` | `app/…/application.yml:934` | `AgentEnablementService.java:42` | false | la de fábrica | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.agent.notebook.enabled` | `app/…/application.yml:884` | `NotebookIngestionWorker.java:49` | false | false (`compose.server.yaml:110`) | cuaderno del agente, sus PDF y la clave por defecto | **eliminada (dudosa)**: apagadas en el despliegue (`compose.server.yaml`); `ai-agente` no nombra el cuaderno |
| `llm.agent.notebook.pdf.enabled` | `app/…/application.yml:913` | `NotebookPdfProperties.java:21` | false | false (`compose.server.yaml:112`) | cuaderno del agente, sus PDF y la clave por defecto | **eliminada (dudosa)**: apagadas en el despliegue (`compose.server.yaml`); `ai-agente` no nombra el cuaderno |
| `llm.agent.notebook.student-key-default` | `app/…/application.yml:901` | `NotebookInstitutionDefaults.java:28` | false | la de fábrica | cuaderno del agente, sus PDF y la clave por defecto | **eliminada (dudosa)**: apagadas en el despliegue (`compose.server.yaml`); `ai-agente` no nombra el cuaderno |
| `llm.agent.public-material-filter` | `app/…/application.yml:859` | `AgentMentionServiceConfig.java:43` | true | true (`compose.server.yaml:213`) | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.agent.section-backfill.enabled` | `app/…/application.yml:923` | `MaterialSectionBackfillWorker.java:23` | false | la de fábrica | agente mencionable en el chat: conversación, menciones, material y relleno de secciones | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`) |
| `llm.authoring.retry-jitter` | `app/…/application.yml:457` | `AuthoringJobProperties.java:40` | true | la de fábrica | azar en la espera entre reintentos | **eliminada**: detalle interno; los reintentos de `ai` tienen `aulaquest.ai.retry` |
| `llm.calibration.drift.enabled` | `app/…/application.yml:173` | `CalibrationDriftProperties.java:17` | true | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.calibration.effect.enabled` | `app/…/application.yml:238` | `CalibrationEffectProperties.java:14` | true | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.calibration.verdict.mode` | `app/…/application.yml:160` | `CalibrationVerdictProperties.java:21` | points | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.calibrations.promote-evaluator.enabled` | `app/…/application.yml:285` | `CalibratedEvaluatorPromotion.java:71` | false | false (`compose.server.yaml:190`) | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.calibrations.verification.enabled` | `app/…/application.yml:275` | `CalibrationVerificationScheduler.java:23` | true | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.consumption.async-persist` | `app/…/application.yml:375` | `AiCallLogWriter.java:38` | true | la de fábrica | anota el consumo en segundo plano | **eliminada**: `ai` lo anota en la misma llamada |
| `llm.consumption.course-ai-enabled` | `app/…/application.yml:373` | sin lector en los archivos versionados | true | la de fábrica | endpoints de IA y consumo por curso | **reemplazada por**: ajustes y consumo de IA de la organización (`backend/src/main/java/com/aulaquest/ai/api/SettingsController.java:18`) |
| `llm.consumption.course-budget.enabled` | `app/…/application.yml:384` | `CourseBudgetGate.java:43` | false | la de fábrica | presupuesto por curso y vista de consumo por usuario | **eliminada (dudosa)**: apagadas; `ai` tiene topes por organización y usuario |
| `llm.consumption.user-view-enabled` | `app/…/application.yml:379` | `UserConsumptionService.java:62` | false | false (`compose.server.yaml:152`) | presupuesto por curso y vista de consumo por usuario | **eliminada (dudosa)**: apagadas; `ai` tiene topes por organización y usuario |
| `llm.course-ai.enforce` | `app/…/application.yml:334` | `GatewayExecutor.java:112` | true | la de fábrica | exige la IA prendida para usarla | **reemplazada por**: `enabled` y `tutorEnabled` por organización (`backend/src/main/java/com/aulaquest/ai/application/Gateway.java:276`) |
| `llm.courses.ai-enabled-events.enabled` | `app/…/application.yml:1124` | `CourseAiToggledListener.java:27` | false | false (`compose.server.yaml:198`) | oye cambios de cursos por Kafka | **eliminada**: se pregunta a `courses.spi` |
| `llm.courses.membership-events.enabled` | `app/…/application.yml:1127` | `CourseProfessorMembershipListener.java:33` | true | la de fábrica | oye cambios de cursos por Kafka | **eliminada**: se pregunta a `courses.spi` |
| `llm.courses.require-approved-calibration` | `app/…/application.yml:1146` | `CourseAiModeService.java:37` | false | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.credentials.audit-events.enabled` | `app/…/application.yml:134` | `NoOpProviderAdminEvents.java:39` | false | false (`compose.server.yaml:82`) | audita cambios de credenciales de IA | **eliminada**: la clave ya no se administra por la API: es configuración de la instalación (`docs/specs/ai/spec.md:4`, modelo y clave) |
| `llm.credits.balance-mode` | `app/…/application.yml:342` | `CreditBalanceSettings.java:15` | LEDGER | la de fábrica | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.credits.http-enabled` | `app/…/application.yml:346` | `CreditEconomyController.java:25` | false | la de fábrica | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.credits.managed-activation-enabled` | `app/…/application.yml:347` | `ManagedCreditController.java:28` | false | la de fábrica | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.credits.market.enabled` | `app/…/application.yml:352` | `MarketPoolController.java:41` | false | la de fábrica | créditos de IA del mercado | **módulo pendiente**: créditos de IA del mercado (`docs/specs/ai/spec.md:86`); estaban apagadas |
| `llm.credits.market.finality-enabled` | `app/…/application.yml:351` | `MarketWithdrawalController.java:27` | false | la de fábrica | créditos de IA del mercado | **módulo pendiente**: créditos de IA del mercado (`docs/specs/ai/spec.md:86`); estaban apagadas |
| `llm.demo.institutional-calibration.enabled` | `app/…/application.yml:1517` | `DemoCalibrationPromotionGuard.java:11` | false | false (`application-prod.yml:73`); false (`compose.server.yaml:184`) | semilla de calibración de demostración | **eliminada**: sin datos demo en producción (`PLAN.md` §2) |
| `llm.evaluation.score-corrected-event.enabled` | `app/…/application.yml:736` | `EvaluationCorrectionService.java:76` | false | false (`compose.server.yaml:130`) | evaluación con IA del código práctico y sus eventos | **módulo pendiente**: `ai-evaluacion-practicos` (`docs/specs/ai/spec.md:73`); estaban apagadas |
| `llm.evaluations.calibration-gate-enabled` | `app/…/application.yml:1508` | `CalibrationGate.java:42` | false | false (`compose.server.yaml:128`) | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.gateway.economy.balance-protection-enabled` | `app/…/application.yml:507` | `GatewayEconomicSettings.java:40` | false | false (`compose.server.yaml:157`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.gateway.economy.charging-enabled` | `app/…/application.yml:505` | `GatewayEconomicExecutor.java:34` | false | false (`compose.server.yaml:155`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.gateway.economy.credential-availability-enabled` | `app/…/application.yml:509` | `CredentialEconomicAvailability.java:68` | false | false (`compose.server.yaml:159`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.gateway.economy.individual.mode` | `app/…/application.yml:514` | `IndividualBudgetSettings.java:21` | OFF | OFF (`compose.server.yaml:161`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.gateway.economy.observation-enabled` | `app/…/application.yml:504` | `GatewayEconomicExecutor.java:33` | false | false (`compose.server.yaml:154`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.gateway.economy.recovery-enabled` | `app/…/application.yml:508` | `GatewayEconomicRecoveryReadiness.java:11` | false | false (`compose.server.yaml:158`) | libro de créditos de IA: observar, cobrar y proteger el saldo por llamada | **eliminada (dudosa)**: apagadas en el despliegue; `ai` limita con topes diarios, sin saldo |
| `llm.generator.demo-material.all-cohorts` | `app/…/application.yml:421` | `GeneratorDemoMaterialConfiguration.java:39` | false | false (`application-prod.yml:45`) | generador de borradores de evaluaciones (con `real`, usa el modelo) | **módulo pendiente**: `ai-generador` (`docs/specs/ai/spec.md:70`) |
| `llm.generator.jobs.enabled` | `app/…/application.yml:433` | `GenerationJobsEnabled.java:19` | false | ${LLM_GENERATOR_JOBS_ENABLED} (`application-prod.yml:48`); sin defecto (obligatoria) (`compose.server.yaml:218`) | generador de borradores de evaluaciones (con `real`, usa el modelo) | **módulo pendiente**: `ai-generador` (`docs/specs/ai/spec.md:70`) |
| `llm.generator.material.cover-filter-enabled` | `app/…/application.yml:428` | `GenerationJobConfiguration.java:122` | true | la de fábrica | generador de borradores de evaluaciones (con `real`, usa el modelo) | **módulo pendiente**: `ai-generador` (`docs/specs/ai/spec.md:70`) |
| `llm.generator.material.source` | `GeneratorRagMaterialConfiguration.java:35` | `GeneratorRagMaterialConfiguration.java:35` | sin valor (no se activa) | vacío (`compose.server.yaml:219`) | generador de borradores de evaluaciones (con `real`, usa el modelo) | **módulo pendiente**: `ai-generador` (`docs/specs/ai/spec.md:70`) |
| `llm.generator.require-membership` | `app/…/application.yml:401` | `CourseAuthorization.java:43` | true | true (`compose.server.yaml:223`) | generador de borradores de evaluaciones (con `real`, usa el modelo) | **módulo pendiente**: `ai-generador` (`docs/specs/ai/spec.md:70`) |
| `llm.golden-set-proposal.target-mode` | `app/…/application.yml:261` | `GoldenSetProposalProperties.java:14` | LEVELS | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.golden-set.eligible-interactions-enabled` | `app/…/application.yml:1591` | `EligibleInteractionsService.java:20` | false | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.help.embedding.provider` | `app/…/application.yml:652` | `FixedModelEmbeddingService.java:54` | onnx-local | la de fábrica | proveedor de embeddings de la ayuda con manuales | **perdida**: ver `helpFromManual` |
| `llm.inference.practical.enabled` | `app/…/application.yml:788` | `PracticalInferenceEnabled.java:16` | false | false (`compose.server.yaml:134`) | evaluación con IA del código práctico y sus eventos | **módulo pendiente**: `ai-evaluacion-practicos` (`docs/specs/ai/spec.md:73`); estaban apagadas |
| `llm.inference.practical.events.enabled` | `app/…/application.yml:828` | `NoOpInferenceStatusAnnouncer.java:12` | false | false (`compose.server.yaml:140`) | evaluación con IA del código práctico y sus eventos | **módulo pendiente**: `ai-evaluacion-practicos` (`docs/specs/ai/spec.md:73`); estaban apagadas |
| `llm.inference.practical.provider-retry-window-from-first-failure` | `app/…/application.yml:810` | `PracticalInferenceConfiguration.java:86` | false | false (`compose.server.yaml:142`) | evaluación con IA del código práctico y sus eventos | **módulo pendiente**: `ai-evaluacion-practicos` (`docs/specs/ai/spec.md:73`); estaban apagadas |
| `llm.kafka.enabled` | `app/…/application.yml:1483` | `AgentMentionKafkaConfiguration.java:27` | false | ${LLM_KAFKA_ENABLED} (`application-prod.yml:70`); sin defecto (obligatoria) (`compose.server.yaml:99`) | oyentes, relé y avisos por Kafka | **eliminada**: sin Kafka |
| `llm.moderation.classifiers.llama-guard.enabled` | `app/…/application.yml:1358` | `GroqSafeguardAdapter.java:37` | true | false (`application-prod.yml:66`) | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.classifiers.onnx-toxicity.enabled` | `app/…/application.yml:1368` | sin lector en los archivos versionados | false | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.classifiers.onnx-toxicity.score-mode` | `app/…/application.yml:1375` | `ToxicityOnnxConfig.java:35` | CATEGORY_MAX | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.fallback.deterministic.enabled` | `app/…/application.yml:1386` | `FallbackRuleEngine.java:97` | true | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.fallback.deterministic.self-harm-alert` | `app/…/application.yml:1388` | `FallbackRuleEngine.java:98` | false | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.policy.refresh-enabled` | `ActivePolicyRefreshJob.java:15` | `ActivePolicyRefreshJob.java:15` | prendida si falta | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.retention.enabled` | `app/…/application.yml:1470` | `ModerationEvidencePurgeJob.java:16` | true | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.routing.mode` | `app/…/application.yml:1435` | `ModerationRoutingProperties.java:21` | PRIORITY | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.moderation.via-gateway` | `app/…/application.yml:1330` | `AssignedModerationClassifiers.java:42` | true | la de fábrica | moderación automática: clasificadores, reparto, respaldo y retención de evidencia | **módulo pendiente**: `ai-moderacion` (`docs/specs/ai/spec.md:68`) |
| `llm.notifications.enabled` | `app/…/application.yml:1520` | `NotificationKafkaConfiguration.java:23` | false | la de fábrica | oyentes, relé y avisos por Kafka | **eliminada**: sin Kafka |
| `llm.notifications.score-applied-confirmation.enabled` | `app/…/application.yml:1527` | `ScoreModifierAppliedListener.java:39` | false | la de fábrica | oyentes, relé y avisos por Kafka | **eliminada**: sin Kafka |
| `llm.open-answer.ai.course-budget.enabled` | `app/…/application.yml:1069` | `OpenAnswerAiProperties.java:19` | false | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.ai.enabled` | `app/…/application.yml:1064` | `OpenAnswerAiConfiguration.java:24` | false | false (`compose.server.yaml:230`) | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.coverage.length-adjusted` | `app/…/application.yml:1033` | `OpenAnswerCoverageProperties.java:22` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.coverage.negation` | `app/…/application.yml:1028` | `OpenAnswerCoverageProperties.java:21` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.coverage.term-weights` | `app/…/application.yml:1029` | `OpenAnswerCoverageProperties.java:21` | false | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.enabled` | `app/…/application.yml:989` | `OpenAnswerCorrectionEnabled.java:18` | false | false (`compose.server.yaml:229`) | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.key-terms.exclude-statement-terms` | `app/…/application.yml:1008` | `OpenAnswerKeyTermsProperties.java:19` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.key-terms.statement-terms-when-covered` | `app/…/application.yml:1009` | `OpenAnswerKeyTermsProperties.java:20` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.key-terms.unlimited-reference-terms` | `app/…/application.yml:1012` | `OpenAnswerKeyTermsProperties.java:21` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.language.detect` | `app/…/application.yml:1019` | `OpenAnswerLanguageProperties.java:10` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.material.lexical-any-term` | `app/…/application.yml:1053` | `OpenAnswerMaterialProperties.java:31` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.material.lexical-without-stopwords` | `app/…/application.yml:1056` | `OpenAnswerMaterialProperties.java:32` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.material.statement-terms-first` | `app/…/application.yml:1049` | `OpenAnswerMaterialProperties.java:30` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.open-answer.material.without-repeated-lines` | `app/…/application.yml:1059` | `OpenAnswerMaterialProperties.java:33` | true | la de fábrica | corrección de respuestas abiertas (por reglas y con IA) | **módulo pendiente**: `ai-corrector-abiertas` (`docs/specs/ai/spec.md:70`); la flag principal estaba apagada |
| `llm.personal-keys.cleanup-overrides.enabled` | `app/…/application.yml:326` | `PersonalKeyOverrideCleanup.java:23` | true | la de fábrica | claves propias de docentes y alumnos | **módulo pendiente**: `ai-claves-propias` (`docs/specs/ai/spec.md:81`) |
| `llm.personal-keys.membership-reconciler.enabled` | `app/…/application.yml:330` | `PersonalKeyMembershipReconciler.java:21` | true | la de fábrica | claves propias de docentes y alumnos | **módulo pendiente**: `ai-claves-propias` (`docs/specs/ai/spec.md:81`) |
| `llm.platform-ai.enabled` | `app/…/application.yml:124` | `PlatformAiProperties.java:15` | false | la de fábrica | IA de la plataforma, sin organización | **eliminada (dudosa)**: apagada; no hay cuentas de plataforma |
| `llm.provider.fake.enabled` | `application-prod.yml:33` | `FakeFunctionDefaultsSeed.java:24` | false | false (`application-prod.yml:33`); false (`compose.server.yaml:179`) | proveedor de IA de mentira en el código de producción | **eliminada**: solo en tests (`backend/src/main/java/com/aulaquest/ai/infrastructure/config/AiConfig.java:8`) |
| `llm.provider.onnx-local.enabled` | `app/…/application.yml:663` | `OnnxLocalAutoConfiguration.java:13` | false | true (`compose.server.yaml:240`) | embeddings locales para el material del curso | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.providers.allow-private-endpoints` | `app/…/application.yml:287` | sin lector en los archivos versionados | false | false (`application-prod.yml:30`) | refresco de capacidades y endpoints privados de proveedores | **módulo pendiente**: `ai-proveedores` (`docs/specs/ai/spec.md:80`) |
| `llm.providers.capability-refresh.enabled` | `app/…/application.yml:311` | `DeploymentCapabilityRefreshWorker.java:34` | true | la de fábrica | refresco de capacidades y endpoints privados de proveedores | **módulo pendiente**: `ai-proveedores` (`docs/specs/ai/spec.md:80`) |
| `llm.rag.index.lexical.by-language` | `app/…/application.yml:1183` | `RagIndexProperties.java:21` | false | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.index.mode` | `app/…/application.yml:1178` | `RagIndexProperties.java:12` | both | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.modality.fallback-enabled` | `app/…/application.yml:1189` | `RagModalityProperties.java:13` | true | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.modality.mode` | `app/…/application.yml:1188` | `RagModalityProperties.java:13` | con-ia | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.object-storage.enabled` | `LocalObjectStorageAdapter.java:35` | `LocalObjectStorageAdapter.java:35` | false | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.ocr.enabled` | `app/…/application.yml:1224` | `Tess4jOcrAdapter.java:62` | false | true (`compose.server.yaml:260`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.ocr.fail-fast` | `app/…/application.yml:1232` | `OcrStartupValidator.java:37` | true | true (`compose.server.yaml:265`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.quality.enforce` | `app/…/application.yml:1238` | `RagQualityService.java:39` | false | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.reindex.enabled` | `app/…/application.yml:1195` | `RagReindexWorker.java:13` | true | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.repository.index-source-code` | `app/…/application.yml:1285` | sin lector en los archivos versionados | false | false (`compose.server.yaml:277`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.section-availability.enabled` | `app/…/application.yml:1173` | `TutorSectionAvailability.java:20` | false | false (`compose.server.yaml:108`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.sources.link-enabled` | `app/…/application.yml:1271` | `RagSourceProperties.java:11` | true | true (`compose.server.yaml:270`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.sources.repository-enabled` | `app/…/application.yml:1277` | `RagSourceProperties.java:11` | false | false (`compose.server.yaml:275`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.sources.video-enabled` | `app/…/application.yml:1272` | `RagSourceProperties.java:11` | true | true (`compose.server.yaml:271`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.staging.enabled` | `app/…/application.yml:1201` | `LocalMaterialStagingAdapter.java:56` | true | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.unit-scope.enabled` | `app/…/application.yml:1159` | `TutorUnitScope.java:76` | false | false (`compose.server.yaml:105`) | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.rag.video.enabled` | `app/…/application.yml:1254` | `RagIngestionJobWorkerConfig.java:155` | true | la de fábrica | búsqueda en el material del curso: fuentes, índice, modalidad, OCR y calidad | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`) |
| `llm.shadow.enabled` | `ShadowRunWorker.java:13` | `ShadowRunWorker.java:13` | sin valor (no se activa) | la de fábrica | calibración del evaluador, golden set, controles y corrida en sombra | **módulo pendiente**: `ai-calibracion` (`docs/specs/ai/spec.md:75`) |
| `llm.student-keys.allow-insecure-http` | `app/…/application.yml:92` | `ByokProviderService.java:70` | false | la de fábrica | claves propias de docentes y alumnos | **módulo pendiente**: `ai-claves-propias` (`docs/specs/ai/spec.md:81`) |
| `llm.tutor.intent-classifier.enabled` | `app/…/application.yml:1112` | `TutorIntentClassifier.java:109` | true | la de fábrica | clasifica la intención antes de responder (guardarraíl anti-solución) | **módulo pendiente (dudosa)**: `ai-guardarrailes` (`ai/plan.md`, Riesgos): no está en la lista de specs siguientes |
| `llm.tutor.quota-enabled` | `app/…/application.yml:1095` | `TutorQuotaPolicy.java:46` | true | la de fábrica | tope de mensajes al tutor | **reemplazada por**: topes por organización y por usuario, siempre activos (`backend/src/main/java/com/aulaquest/ai/infrastructure/config/AiProperties.java:66`) |
| `llm.tutor.retrieval.enabled` | `app/…/application.yml:1100` | `TutorMaterialLookup.java:57` | false | true (`compose.server.yaml:256`) | el tutor busca material del curso | **módulo pendiente**: `ai-rag` (`docs/specs/ai/spec.md:77`); en el despliegue estaba prendida |
| `llm.tutor.rules-fallback.enabled` | `app/…/application.yml:1106` | `TutorRulesFallback.java:23` | false | la de fábrica | pregunta guía por reglas si el proveedor falla | **eliminada**: apagada en el viejo (`docs/specs/ai/spec.md:158`) |
| `llm.workbench.enabled` | `application-demo.yml:4` | `GatewayIdentityFilter.java:44` | false | la de fábrica | consola de pruebas para desarrollo | **eliminada**: herramienta de laboratorio |
| `moderation.retention.enabled` | `ModerationEvidencePurgeJob.java:16` | `ModerationEvidencePurgeJob.java:16` | sin valor (no se activa) | la de fábrica | purga la evidencia de moderación | **módulo pendiente**: `ai-moderacion` |
| `spring.task.scheduling.enabled` | `RagHeartbeatScheduler.java:17` | `RagHeartbeatScheduler.java:17` | prendida si falta | la de fábrica | apaga las tareas programadas | **eliminada**: las tareas del backend están siempre prendidas |

### market

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `bank-hold.reconciliation.enabled` | `application.properties:26` | `BankHoldReconciliationJob.java:25` | false | true (`application-prod.properties:52`) | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `market.accounting.client` | `application.properties:122` | `GatewayAccountingEquipSummaryClient.java:45` | mock | gateway (`application-prod.properties:39`) | eventos, saldos y reservas reales o de mentira | **eliminada**: sin mocks ni Kafka: llamada a `economy.spi` (`docs/specs/market/spec.md:63`) |
| `market.ai-credits.auctions.enabled` | `application.properties:411` | `AiCreditsProperties.java:67` | false | la de fábrica | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.ai-credits.chests.enabled` | `application.properties:412` | `AiCreditsProperties.java:67` | false | la de fábrica | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.ai-credits.client` | `application.properties:413` | `HttpLlmCreditMarketClient.java:50` | mock | gateway (`application-prod.properties:48`) | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.ai-credits.closure.enabled` | `application.properties:427` | `AiCreditsProperties.java:67` | false | la de fábrica | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.ai-credits.enabled` | `application.properties:410` | `AiCreditDeliveryJob.java:27` | false | la de fábrica | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.ai-credits.refund.enabled` | `application.properties:425` | `AiCreditsProperties.java:67` | false | la de fábrica | créditos de IA como premio, su entrega, devolución y cierre | **módulo pendiente**: créditos de IA del mercado (`docs/specs/market/spec.md:16`); estaban apagadas |
| `market.auctions.closure.enabled` | `application.properties:238` | `AuctionClosureJob.java:25` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.loser-release.enabled` | `application.properties:248` | `AuctionLoserReleaseJob.java:24` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.losing-bids-pay.enabled` | `application.properties:152` | `LosingBidsPayPolicy.java:33` | false | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.notices.enabled` | `application.properties:225` | `AuctionNoticeDispatchJob.java:18` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.opening.enabled` | `application.properties:218` | `AuctionOpeningJob.java:21` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.settlement.enabled` | `application.properties:266` | `AuctionSettlementRetryJob.java:23` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.auctions.winner-evaluation.enabled` | `application.properties:257` | `AuctionWinnerEvaluationJob.java:28` | true | la de fábrica | subastas: apertura, avisos, cierre, ganador y perdedores | **módulo pendiente**: `market-subastas` (`docs/specs/market/spec.md:53`) |
| `market.chests.coin-prizes.enabled` | `application.properties:159` | `ChestCoinPrizePolicy.java:27` | false | false (`application-prod.properties:59`) | premios de cofre en monedas y XP | **módulo pendiente**: `market-cofres` (`docs/specs/market/spec.md:49`); apagadas en producción |
| `market.chests.xp-prizes.enabled` | `application.properties:166` | `ChestXpPrizePolicy.java:27` | false | false (`application-prod.properties:60`) | premios de cofre en monedas y XP | **módulo pendiente**: `market-cofres` (`docs/specs/market/spec.md:49`); apagadas en producción |
| `market.course.breaker-enabled` | `application.properties:330` | `CourseClientProperties.java:205` | true | la de fábrica | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `market.credit-retry.enabled` | `application.properties:50` | `CreditRetryJob.java:22` | true | la de fábrica | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `market.events.item-confirmed.icon.enabled` | `application.properties:177` | `ItemConfirmedIconPolicy.java:28` | true | la de fábrica | manda el ícono en el evento de compra | **eliminada**: sin evento entre servicios |
| `market.goals.closing-soon.enabled` | `application.properties:212` | `GoalClosingSoonJob.java:20` | true | la de fábrica | compras colectivas: cierre, avisos y entrega | **módulo pendiente**: `market-metas` (`docs/specs/market/spec.md:53`) |
| `market.goals.closure.enabled` | `GoalClosureJob.java:23` | `GoalClosureJob.java:23` | prendida si falta | la de fábrica | compras colectivas: cierre, avisos y entrega | **módulo pendiente**: `market-metas` (`docs/specs/market/spec.md:53`) |
| `market.goals.item-credit-check-enabled` | `application.properties:198` | `GoalItemDeliveryTimeoutJob.java:23` | true | la de fábrica | compras colectivas: cierre, avisos y entrega | **módulo pendiente**: `market-metas` (`docs/specs/market/spec.md:53`) |
| `market.goals.notifications.dispatch.enabled` | `application.properties:202` | `GoalNotificationDispatchJob.java:21` | true | la de fábrica | compras colectivas: cierre, avisos y entrega | **módulo pendiente**: `market-metas` (`docs/specs/market/spec.md:53`) |
| `market.holds.orders.transport` | `application.properties:133` | `OrderHoldClientConfig.java:29` | kafka | kafka (`application-prod.properties:45`) | eventos, saldos y reservas reales o de mentira | **eliminada**: sin mocks ni Kafka: llamada a `economy.spi` (`docs/specs/market/spec.md:63`) |
| `market.messaging.accounting-events-retry.enabled` | `application.properties:101` | `MessagingProperties.java:234` | true | la de fábrica | eventos, saldos y reservas reales o de mentira | **eliminada**: sin mocks ni Kafka: llamada a `economy.spi` (`docs/specs/market/spec.md:63`) |
| `market.messaging.relay.wake-on-commit` | `application.properties:85` | `MessagingProperties.java:185` | true | la de fábrica | eventos, saldos y reservas reales o de mentira | **eliminada**: sin mocks ni Kafka: llamada a `economy.spi` (`docs/specs/market/spec.md:63`) |
| `market.messaging.transport` | `application.properties:80` | `HttpBankHoldQueryClient.java:48` | mock | kafka (`application-prod.properties:29`) | eventos, saldos y reservas reales o de mentira | **eliminada**: sin mocks ni Kafka: llamada a `economy.spi` (`docs/specs/market/spec.md:63`) |
| `market.offers.ttl-boost.enabled` | `application.properties:144` | `TtlBoostPolicy.java:49` | true | la de fábrica | publicar y comprar multiplicadores con vencimiento por tiempo | **módulo pendiente (dudosa)**: `economy-items` (ítems que vencen por tiempo, `docs/specs/economy/spec.md:53`); confirmar que el mercado nuevo no los ofrezca antes |
| `market.robot-skins.enabled` | `application.properties:172` | `RobotSkinOfferSeeder.java:69` | true | false (`application-prod.properties:65`) | venta de aspectos del robot | **módulo pendiente**: `market-aspectos` (`docs/specs/market/spec.md:56`); apagada en producción |
| `purchase.confirmation-deadline.enabled` | `application.properties:39` | `ConfirmationDeadlineJob.java:23` | true | la de fábrica | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `purchase.hold-request-timeout.enabled` | `application.properties:66` | `HoldRequestTimeoutJob.java:23` | true | la de fábrica | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `purchase.hold-request-timeout.query-accounting` | `application.properties:75` | `HoldRequestTimeoutSettings.java:25` | false | la de fábrica | reintentos, plazos y reconciliación de la saga de compra | **eliminada**: `docs/specs/market/spec.md:63` |
| `purchase.membership-check.enabled` | `application.properties:58` | `PurchaseMembershipCheckJob.java:22` | true | la de fábrica | comprueba la inscripción al comprar | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/market/domain/MarketAccess.java:29` |

### notifications

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:kafka` | `WellbeingAccountingListener.java:34` | `WellbeingAccountingListener.java:34` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `@Profile:retention` | `RetentionExpirationJob.java:19` | `RetentionExpirationJob.java:19` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `app.bienestar.accounting-backfill.enabled` | `application.yml:125` | `WellbeingAccountingBackfillJob.java:72` | false | true (`application-prod.properties:50`) | alimenta el bienestar del alumno (estado triste, neutro o feliz) | **perdida (dudosa)**: el bienestar no tiene módulo ni spec (`docs/specs/notifications/plan.md:311`) |
| `app.bienestar.lives.refresh-enabled` | `application.yml:121` | `WellbeingLivesMaxRefreshJob.java:38` | true | la de fábrica | alimenta el bienestar del alumno (estado triste, neutro o feliz) | **perdida (dudosa)**: el bienestar no tiene módulo ni spec (`docs/specs/notifications/plan.md:311`) |
| `app.bienestar.roadmap-sync.enabled` | `application.yml:108` | `WellbeingRoadmapSyncJob.java:61` | false | true (`application-prod.properties:49`) | alimenta el bienestar del alumno (estado triste, neutro o feliz) | **perdida (dudosa)**: el bienestar no tiene módulo ni spec (`docs/specs/notifications/plan.md:311`) |
| `app.bienestar.simulation.enabled` | `application.yml:91` | `BienestarSimulationProperties.java:47` | true | false (`application-prod.properties:48`) | inventa vidas, ranking y currículo del bienestar | **eliminada**: mock (`PLAN.md` §2); apagada en producción |
| `app.channels.telegram.enabled` | `application.yml:289` | `StartupConfigurationGuard.java:126` | false | la de fábrica | avisos por Telegram (mandaba el token; el flag no apagaba nada) | **eliminada**: `docs/specs/notifications/spec.md:24` |
| `app.chat.agent.enabled` | `application.yml:306` | `DefaultAgentInvocationLimiter.java:33` | false | false (`docker-compose.notifications.yml:39`) | agente de IA dentro del chat | **módulo pendiente**: `ai-agente` (`docs/specs/ai/spec.md:78`); apagada |
| `app.chat.course-rooms.reconcile-enabled` | `CourseRoomReconciliationJob.java:35` | `CourseRoomReconciliationJob.java:35` | true | la de fábrica | salas, directorio y reparto en vivo entre instancias | **eliminada**: sin copias y una sola instancia (`docs/specs/chat/spec.md:72`) |
| `app.chat.course.backfill.silent` | `application.yml:363` | `CourseProjectionWriter.java:69` | false | la de fábrica | salas, directorio y reparto en vivo entre instancias | **eliminada**: sin copias y una sola instancia (`docs/specs/chat/spec.md:72`) |
| `app.chat.encryption.backfill-enabled` | `application.yml:341` | `MessageEncryptionBackfill.java:77` | true | true (`docker-compose.notifications.yml:40`) | cifra los mensajes guardados sin cifrar | **módulo pendiente**: `chat-cifrado` (`docs/specs/chat/spec.md:49`): el backfill no hace falta con base vacía, el cifrado sí |
| `app.chat.global-directory.sync-enabled` | `application.yml:349` | `DirectoryReconciliationJob.java:40` | true | la de fábrica | salas, directorio y reparto en vivo entre instancias | **eliminada**: sin copias y una sola instancia (`docs/specs/chat/spec.md:72`) |
| `app.chat.live.fanout.enabled` | `ChatLiveConfig.java:29` | `ChatLiveConfig.java:29` | prendida si falta | la de fábrica | salas, directorio y reparto en vivo entre instancias | **eliminada**: sin copias y una sola instancia (`docs/specs/chat/spec.md:72`) |
| `app.chat.rate-limit.enabled` | `application.yml:352` | `RedisSendRateLimiter.java:38` | true | la de fábrica | tope de mensajes por persona | **reemplazada por**: tope fijo del chat, siempre activo (`backend/src/main/java/com/aulaquest/chat/domain/rules/SendLimit.java:30`) |
| `app.mailing.transport` | `application.yml:147` | `MailingProperties.java:10` | smtp | la de fábrica | envía el correo por SMTP | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/platform/infrastructure/mail/SmtpMailTransport.java:12` |
| `app.notifications.retention.*.enabled` | `NotificationRetentionProperties.java:14` | `NotificationRetentionProperties.java:14` | true | la de fábrica | borra los avisos leídos viejos | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/notifications/infrastructure/NotificationRetentionJob.java:31` |
| `app.notifications.terms.active-users.enabled` | `application.yml:141` | `TermsNotificationConfig.java:34` | true | la de fábrica | avisa del cambio de términos legales | **módulo pendiente (dudosa)**: spec de términos de `identity`, todavía sin escribir (`docs/specs/notifications/spec.md:87`) |
| `app.notifications.webpush.*.enabled` | `WebPushProperties.java:21` | `WebPushProperties.java:21` | true | la de fábrica | notificaciones WebPush | **eliminada**: `docs/specs/notifications/spec.md:24` |
| `notifications.realtime.redis-fanout.enabled` | `RedisConfig.java:43` | `RedisConfig.java:43` | sin valor (no se activa) | la de fábrica | reparte avisos en vivo por Redis | **eliminada**: una sola instancia, sin Redis |

### practical-challenge

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `TUTOR_REFERENCE_FIXTURE` | `tutor-reference-e2e/compose.yaml:68` | sin lector en los archivos versionados | true | la de fábrica | referencia de prueba del tutor | **eliminada**: solo pruebas |
| `app.assessment.activation.require-desktop-ready` | `application.yml:406` | `AttemptActivationService.java:163` | true | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.course-cohort.enabled` | `application.yml:619` | `CourseCohortProperties.java:15` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.deadline-freeze.enabled` | `application.yml:546` | `DeadlineFreezeSweeper.java:37` | true | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.deadline-upload.*.enabled` | `DeadlineUploadProperties.java:20` | `DeadlineUploadProperties.java:20` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.enabled` | `application.properties:42` | `AssessmentProperties.java:35` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.evidence.ai.*.enabled` | `AiEvidenceProperties.java:111` | `AiEvidenceProperties.java:111` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.evidence.audit-enabled` | `application.yml:581` | `EvidenceProperties.java:22` | true | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.evidence.process.*.enabled` | `ProcessSignalProperties.java:34` | `ProcessSignalProperties.java:34` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.gap.accept-sequence-gaps` | `application.yml:557` | `SequenceGapIngestion.java:67` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.gap.sweep-enabled` | `GapSweeper.java:25` | `GapSweeper.java:25` | sin valor (no se activa) | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.mock.enabled` | `application.yml:457` | `AttemptCloseAdapter.java:32` | false | false (`docker-compose.yml:55`) | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.mock.in-memory-events` | `application.yml:463` | `JdbcSessionEventSink.java:30` | true | false (`docker-compose.yml:57`) | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.similarity.enabled` | `SimilarityWorker.java:12` | `SimilarityWorker.java:12` | prendida si falta | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assessment.stack.component-labels.enabled` | `application.properties:82` | `ConfiguredChallengeEnvironmentAdapter.java:181` | false | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.assistant.allow-socratic` | `application.yml:176` | `AssistantProperties.java:31` | false | la de fábrica | respuesta por partes y tutor socrático del asistente del IDE | **eliminada (dudosa)**: apagadas; el tutor nuevo es `ai` |
| `app.assistant.streaming-enabled` | `application.yml:178` | `AssistantProperties.java:32` | false | la de fábrica | respuesta por partes y tutor socrático del asistente del IDE | **eliminada (dudosa)**: apagadas; el tutor nuevo es `ai` |
| `app.attempts.name-reservation.sweep-enabled` | `AttemptNameReservationSweeper.java:27` | `AttemptNameReservationSweeper.java:27` | prendida si falta | la de fábrica | libera nombres de repositorio reservados | **eliminada**: barrido entre servicios |
| `app.authoring.llm.dispatch-enabled` | `application.yml:145` | `AuthoringLlmProperties.java:41` | true | la de fábrica | propuestas de autoría hechas por la IA | **módulo pendiente (dudosa)**: `ai-evaluacion-practicos` nombra `pc/llm/`; la autoría asistida no está nombrada |
| `app.authoring.llm.events-enabled` | `application.yml:152` | `AuthoringStatusListener.java:27` | false | la de fábrica | propuestas de autoría hechas por la IA | **módulo pendiente (dudosa)**: `ai-evaluacion-practicos` nombra `pc/llm/`; la autoría asistida no está nombrada |
| `app.authoring.require-base-revision` | `application.yml:140` | `AuthoringProperties.java:70` | true | la de fábrica | exige la revisión base al guardar la plantilla | **módulo pendiente**: `practical-autoria-web` (`docs/specs/practical/spec.md:79`) |
| `app.demo.enabled` | `DemoConfiguration.java:29` | `DemoConfiguration.java:29` | sin valor (no se activa) | la de fábrica | datos de demostración | **eliminada**: sin datos demo en producción (`PLAN.md` §2) |
| `app.engine.grading.inference.events-enabled` | `application-prod.properties:29` | `GradingInferenceStatusListener.java:22` | false | false (`application-prod.properties:29`) | estado de la inferencia de la IA por eventos | **módulo pendiente**: `ai-evaluacion-practicos`; apagada |
| `app.engine.grading.recovery.enabled` | `application-prod.properties:36` | `GradingRecoveryJob.java:25` | true | true (`application-prod.properties:36`) | recupera correcciones que quedaron sin respuesta | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/grading/infrastructure/LeaseExpiryJob.java:28` |
| `app.engine.local-node-runner.enabled` | `application.properties:163` | `LocalNodeRunnerClient.java:20` | false | la de fábrica | corre código de alumnos en el proceso, sin aislamiento | **eliminada**: `docs/specs/grading/spec.md:101` |
| `app.engine.sandbox.mode` | `application.properties:11` | `LocalRegradeRunner.java:36` | local | kafka (`application-prod.properties:20`) | corre código de alumnos en el proceso, sin aislamiento | **eliminada**: `docs/specs/grading/spec.md:101` |
| `app.events.kafka.enabled` | `application.yml:334` | `PlatformEventBusKafkaConfiguration.java:25` | false | true (`application-prod.properties:53`) | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.fullstack.*.dispatch-component-stacks` | `WebStackProperties.java:40` | `WebStackProperties.java:40` | false | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.aspnet-core-efcore-sqlite.enabled` | `application.properties:239` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.aspnet-core.enabled` | `application.properties:235` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.javascript-frontend.enabled` | `application.properties:245` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.spring-boot-jpa-h2.enabled` | `application.properties:228` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.spring-boot.enabled` | `application.properties:224` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.fullstack.stacks.typescript-frontend.enabled` | `application.properties:247` | `WebStackProperties.java:22` | true | la de fábrica | stacks fullstack ofrecidos al crear un desafío (seis prendidos) | **módulo pendiente (dudosa)**: perfiles de `grading` para después (`grading/tareas.md`) y `grading-composicion`; hoy solo `java21-junit` (`PLAN.md` §11 n.º 320) |
| `app.git.*.generate-ready-fixed-interval` | `WorkspaceGitProperties.java:171` | `WorkspaceGitProperties.java:171` | false | la de fábrica | cadencia y paralelismo al preparar repositorios | **eliminada**: detalle del aprovisionamiento viejo |
| `app.git.*.template-patch-parallel` | `WorkspaceGitProperties.java:216` | `WorkspaceGitProperties.java:216` | true | la de fábrica | cadencia y paralelismo al preparar repositorios | **eliminada**: detalle del aprovisionamiento viejo |
| `app.git.allow-unscoped-preflight` | `application-dev.properties:23` | `WorkspaceGitProperties.java:120` | true | la de fábrica | Git de mentira y fuentes de curso e identidad por servicio | **eliminada**: en el nuevo es la conexión de la organización; el Git de mentira solo en tests |
| `app.git.course-source` | `CoursesServiceGitCourseConfigAdapter.java:36` | `CoursesServiceGitCourseConfigAdapter.java:36` | sin valor (no se activa) | la de fábrica | Git de mentira y fuentes de curso e identidad por servicio | **eliminada**: en el nuevo es la conexión de la organización; el Git de mentira solo en tests |
| `app.git.default-provider` | `application.yml:674` | `DemoEnvironmentPostProcessor.java:123` | github | la de fábrica | GitHub como proveedor | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/practical/domain/GitProvider.java:5` |
| `app.git.identity-source` | `HttpUsersStudentIdentityProvider.java:26` | `HttpUsersStudentIdentityProvider.java:26` | prendida si falta | la de fábrica | Git de mentira y fuentes de curso e identidad por servicio | **eliminada**: en el nuevo es la conexión de la organización; el Git de mentira solo en tests |
| `app.git.properties-fixture-enabled` | `application-dev.properties:28` | `PropertiesCourseGitConfigAdapter.java:25` | true | la de fábrica | Git de mentira y fuentes de curso e identidad por servicio | **eliminada**: en el nuevo es la conexión de la organización; el Git de mentira solo en tests |
| `app.grade-adjustments.criteria.enabled` | `application.yml:68` | `AttemptGradeAdjustmentService.java:114` | true | la de fábrica | ajustes de nota por criterios | **módulo pendiente**: `ai-evaluacion-practicos` (`docs/specs/practical/spec.md:95`) |
| `app.grading-contract.mode` | `application.properties:170` | `GradingContractProperties.java:21` | shadow | la de fábrica | `shadow`: mide las reglas nuevas sin hacerlas cumplir | **eliminada (dudosa)**: en el nuevo el contenido se verifica y se cumple (`docs/specs/practical/spec.md:148`) |
| `app.integrity-sanction.enabled` | `IntegritySanctionJob.java:24` | `IntegritySanctionJob.java:24` | sin valor (no se activa) | la de fábrica | examen supervisado: sesión, evidencia, similitud, sanciones y sus mocks | **eliminada**: el examen supervisado queda fuera (`PLAN.md` §2) |
| `app.llm.evaluation-delivery.not-evaluated-ready` | `application.yml:223` | `LlmOutboxHeldMonitor.java:71` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.llm.evaluation-snapshot.enabled` | `application.yml:220` | `TutorEvaluationSnapshotProperties.java:7` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.llm.kafka.enabled` | `application.yml:227` | `LlmKafkaConfiguration.java:30` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.llm.motor.enabled` | `application.yml:206` | `MotorDeliveryDispatcher.java:28` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.llm.motor.no-chat-terminal-enabled` | `application.yml:210` | `NoChatRecoveryJob.java:13` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.llm.outbox-recovery.enabled` | `application.yml:213` | `AttemptClosedRecoveryJob.java:16` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.motor.verification.mode` | `application.yml:375` | `HttpMotorAuthoringContextClient.java:26` | noop | http (`application-prod.properties:56`) | verifica el desafío contra el motor (`noop`: no verifica) | **eliminada**: en proceso: `challenges.spi` |
| `app.parameters.kafka.enabled` | `application.yml:365` | `ParameterEventListener.java:13` | false | la de fábrica | pegamento por Kafka con el motor y la IA | **eliminada**: sin Kafka |
| `app.publication.*.freeze-enabled` | `PublicationProperties.java:22` | `PublicationProperties.java:22` | false | la de fábrica | congela lo publicado | **reemplazada por**: el congelado al publicar, siempre activo (`docs/specs/practical/spec.md:149`) |
| `app.regrade.enabled` | `application.properties:51` | `AttemptRegradeController.java:46` | true | false (`application-prod.properties:50`) | el docente vuelve a corregir | **módulo pendiente**: `practical-recorreccion` (`docs/specs/practical/spec.md:77`); apagada en producción |
| `app.sql.enabled` | `application.properties:176` | `DemoSqlSeeder.java:39` | true | la de fábrica | desafíos de SQL: corrección, respuestas por Git y reintento | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); en el viejo estaban prendidas |
| `app.sql.git-answers.enabled` | `application.properties:181` | `SqlGitAnswersFeature.java:23` | true | la de fábrica | desafíos de SQL: corrección, respuestas por Git y reintento | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); en el viejo estaban prendidas |
| `app.sql.pending-retry.enabled` | `application.properties:202` | `PendingSqlCorrectionRetrier.java:27` | true | la de fábrica | desafíos de SQL: corrección, respuestas por Git y reintento | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); en el viejo estaban prendidas |
| `app.sql.sandbox.enabled` | `application.properties:177` | `SqlSandboxProperties.java:15` | true | la de fábrica | desafíos de SQL: corrección, respuestas por Git y reintento | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); en el viejo estaban prendidas |
| `app.template-certification.async` | `TemplateCertificationExecutorConfiguration.java:40` | `TemplateCertificationExecutorConfiguration.java:40` | true | la de fábrica | certifica la plantilla en segundo plano y rellena su historial | **módulo pendiente (dudosa)**: `practical-prueba-docente` (`docs/specs/practical/spec.md:75`); el relleno de datos viejos no hace falta |
| `app.template-ledger.baseline-backfill.enabled` | `ProvisionedBaselineBackfill.java:34` | `ProvisionedBaselineBackfill.java:34` | prendida si falta | la de fábrica | certifica la plantilla en segundo plano y rellena su historial | **módulo pendiente (dudosa)**: `practical-prueba-docente` (`docs/specs/practical/spec.md:75`); el relleno de datos viejos no hace falta |
| `app.template-validation.mode` | `application.properties:209` | `TemplateValidationProperties.java:55` | shadow | la de fábrica | `shadow`: mide las reglas nuevas sin hacerlas cumplir | **eliminada (dudosa)**: en el nuevo el contenido se verifica y se cumple (`docs/specs/practical/spec.md:148`) |
| `app.toolchain.csharp.enabled` | `application.properties:74` | nombre armado al ejecutar; no determinado | true | la de fábrica | desafíos en C# y TypeScript (prendidos en el viejo) | **módulo pendiente**: perfiles para después, a pedido del dueño (`grading/tareas.md`; `PLAN.md` §11 n.º 320) |
| `app.toolchain.java.enabled` | `application.properties:60` | nombre armado al ejecutar; no determinado | true | la de fábrica | desafíos en Java | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/grading/spi/GradingProfile.java:54` |
| `app.toolchain.javascript.enabled` | `application.properties:62` | nombre armado al ejecutar; no determinado | false | la de fábrica | desafíos en JavaScript | **módulo pendiente**: perfil `node22-vitest` para después; apagada en el viejo |
| `app.toolchain.typescript.enabled` | `application.properties:66` | nombre armado al ejecutar; no determinado | true | la de fábrica | desafíos en C# y TypeScript (prendidos en el viejo) | **módulo pendiente**: perfiles para después, a pedido del dueño (`grading/tareas.md`; `PLAN.md` §11 n.º 320) |
| `app.tutor.client` | `application.yml:157` | `AssistantHttpConfiguration.java:36` | fake | http (`application-prod.properties:60`); http (`docker-compose.yml:41`) | tutor real en vez de respuestas inventadas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/ai/api/TutorController.java:24` |

### roadmap

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:integrated` | `IntegratedClientsValidator.java:18` | `IntegratedClientsValidator.java:18` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `app.clients.chest-reward.mode` | `application.properties:124` | `ChestRewardConfig.java:27` | http | http (`application-prod.properties:40`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-cohorts.mode` | `application.properties:197` | `CourseCohortsConfig.java:27` | http | la de fábrica | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-groups.mode` | `application.properties:213` | `CourseGroupsConfig.java:27` | http | http (`application-prod.properties:45`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-materials.mode` | `application.properties:185` | `CoursesMaterialConfig.java:27` | http | http (`application-prod.properties:44`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-materials.stub-unavailable` | `application.properties:186` | `CoursesMaterialProperties.java:36` | false | la de fábrica | simula material no disponible | **eliminada**: mock |
| `app.clients.course-parameters.mode` | `application.properties:171` | `CourseParametersConfig.java:24` | http | la de fábrica | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-participants.mode` | `application.properties:251` | `CourseParticipantsConfig.java:28` | http | http (`application-prod.properties:47`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-restrictions.mode` | `application.properties:225` | `CourseRestrictionsConfig.java:27` | http | http (`application-prod.properties:46`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.course-sections.mode` | `application.properties:163` | `CourseSectionsConfig.java:26` | http | http (`application-prod.properties:43`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.courses.mode` | `application.properties:104` | `CoursesCatalogConfig.java:33` | http | http (`application-prod.properties:42`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.inventory.mode` | `application-integrated.properties:5` | sin lector en los archivos versionados | http | la de fábrica | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.lost-lives.mode` | `application.properties:117` | `LostLivesConfig.java:29` | http | http (`application-prod.properties:39`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.motor.mode` | `application.properties:101` | `MotorCatalogConfig.java:31` | http | http (`application-prod.properties:41`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.clients.user-profiles.mode` | `application.properties:268` | `UserProfilesConfig.java:27` | http | http (`application-prod.properties:48`) | cliente HTTP real o ninguno | **eliminada**: sin clientes entre servicios (`docs/specs/roadmap/spec.md:39`) |
| `app.kafka.enabled` | `application.properties:468` | `CoursesLifecycleEventListener.java:30` | true | la de fábrica | oyentes, relé y barridos de sincronización | **eliminada**: `docs/specs/roadmap/spec.md:108` |
| `app.recovery.auto-provision-without-ai` | `application.properties:395` | `RecoveryProperties.java:22` | true | la de fábrica | arma solo el desafío de recuperación | **módulo pendiente**: `roadmap-recuperacion-pool` (`docs/specs/roadmap/spec.md:82`) |
| `app.recovery.enabled` | `application.properties:394` | `RecoveryProperties.java:21` | true | la de fábrica | desafíos de recuperación de vidas | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/economy/spi/ChallengeStakes.java:49` |
| `app.recovery.system-managed` | `application.properties:396` | `RecoveryProperties.java:23` | true | la de fábrica | arma solo el desafío de recuperación | **módulo pendiente**: `roadmap-recuperacion-pool` (`docs/specs/roadmap/spec.md:82`) |
| `app.sync.jobs.enabled` | `application.properties:380` | `SyncJobProperties.java:28` | true | la de fábrica | oyentes, relé y barridos de sincronización | **eliminada**: `docs/specs/roadmap/spec.md:108` |
| `org.neo4j.migrations.enabled` | `application.properties:406` | lo lee la librería | false | la de fábrica | Neo4j | **eliminada**: sin Neo4j (`docs/specs/roadmap/spec.md:39`) |

### sandbox

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `app.github.allow-insecure-http` | `GitHubActionsGrader.java:95` | `GitHubActionsGrader.java:95` | false | la de fábrica | corrección por Jenkins y HTTP sin TLS hacia CI | **eliminada**: `docs/specs/grading/spec.md:93` |
| `app.github.practical.allow-insecure-http` | `api/…/application.properties:179` | `PracticalGitHubTokenProperties.java:28` | false | la de fábrica | corrección por Jenkins y HTTP sin TLS hacia CI | **eliminada**: `docs/specs/grading/spec.md:93` |
| `app.github.practical.enabled` | `api/…/application.properties:173` | `GitHubConfiguration.java:40` | true | true (`application-prod.properties:40`) | acceso a GitHub para los prácticos | **reemplazada por**: `aulaquest.practical.github.*`: vacía, Git apagado (`backend/src/main/java/com/aulaquest/practical/infrastructure/github/GitHubAppProperties.java:6`) |
| `app.grading.coordinator.dispatched-timeout-check-enabled` | `api/…/application.properties:111` | `DispatchedJobWatchdog.java:29` | true | la de fábrica | coordinador que despacha a CI y vigila trabajos vencidos | **reemplazada por**: cola de `grading` con lease, siempre activa (`backend/src/main/java/com/aulaquest/grading/infrastructure/LeaseExpiryJob.java:28`) |
| `app.grading.coordinator.enabled` | `api/…/application.properties:106` | `DispatchedJobWatchdog.java:28` | false | la de fábrica | coordinador que despacha a CI y vigila trabajos vencidos | **reemplazada por**: cola de `grading` con lease, siempre activa (`backend/src/main/java/com/aulaquest/grading/infrastructure/LeaseExpiryJob.java:28`) |
| `app.grading.coordinator.running-timeout-check-enabled` | `api/…/application.properties:122` | `RunningJobWatchdog.java:28` | true | la de fábrica | coordinador que despacha a CI y vigila trabajos vencidos | **reemplazada por**: cola de `grading` con lease, siempre activa (`backend/src/main/java/com/aulaquest/grading/infrastructure/LeaseExpiryJob.java:28`) |
| `app.jenkins.allow-insecure-http` | `api/…/application.properties:333` | `JenkinsProperties.java:24` | false | la de fábrica | corrección por Jenkins y HTTP sin TLS hacia CI | **eliminada**: `docs/specs/grading/spec.md:93` |
| `app.jenkins.enabled` | `api/…/application.properties:329` | `JenkinsEndpointConfiguration.java:12` | false | la de fábrica | corrección por Jenkins y HTTP sin TLS hacia CI | **eliminada**: `docs/specs/grading/spec.md:93` |
| `app.multi-org.events.enabled` | `api/…/application.properties:59` | `OrganizationStatusKafkaConfiguration.java:19` | false | la de fábrica | oyente de organización y relé por Kafka | **eliminada**: sin Kafka |
| `app.outbox.relay.enabled` | `OutboxRelay.java:64` | `OutboxRelay.java:64` | prendida si falta | la de fábrica | oyente de organización y relé por Kafka | **eliminada**: sin Kafka |
| `app.retention.enabled` | `api/…/application.properties:163` | `RetentionConfiguration.java:14` | false | false (`application-prod.properties:44`) | purga el resultado crudo y la salida | **módulo pendiente**: `grading-retencion` (`docs/specs/grading/spec.md:85`); apagada en producción |
| `app.security.agent-job-token.enabled` | `api/…/application.properties:313` | `JobTokenConfiguration.java:23` | false | la de fábrica | exige una credencial al corrector | **reemplazada por**: `aulaquest.grading.worker-token`, obligatoria (`backend/src/main/java/com/aulaquest/grading/application/WorkerSettings.java:14`) |
| `app.security.oidc.warm-up-enabled` | `OidcConfiguration.java:56` | `OidcConfiguration.java:56` | prendida si falta | la de fábrica | precalienta las claves OIDC | **eliminada**: sin tokens entre servicios |
| `app.sql.enabled` | `api/…/application.properties:345` | `SqlOperationProperties.java:19` | false | la de fábrica | corrector de SQL | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); apagada |
| `app.sql.worker-enabled` | `api/…/application.properties:346` | `SqlRunnerConfiguration.java:15` | false | la de fábrica | corrector de SQL | **módulo pendiente**: `grading-sql` (`docs/specs/grading/spec.md:78`); apagada |
| `sandbox.composition.enabled` | `api/…/application.properties:131` | `GradingClaimConfiguration.java:34` | true | la de fábrica | desafíos con varios componentes | **módulo pendiente**: `grading-composicion` (`docs/specs/grading/spec.md:84`); apagadas |
| `sandbox.composition.per-component.enabled` | `api/…/application.properties:140` | `GradingClaimConfiguration.java:36` | true | la de fábrica | desafíos con varios componentes | **módulo pendiente**: `grading-composicion` (`docs/specs/grading/spec.md:84`); apagadas |

### theoretical-challenge

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `@Profile:!test` | `EngineChallengeClient.java:46` | `EngineChallengeClient.java:46` | perfil no activo | la de fábrica | activa las clases de ese perfil (mocks, semillas, guardas de arranque) | **eliminada**: el backend solo tiene los perfiles `local` y `test` (ver «Opciones del backend nuevo») |
| `app.attempts.time-limit-sweep.enabled` | `application.properties:291` | `TimeLimitSweepSchedulingConfig.java:15` | true | la de fábrica | entrega sola al vencer el tiempo | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/challenges/infrastructure/AttemptExpiryJob.java:28` |
| `app.correction.handoff.notifications-enabled` | `application.properties:312` | `CorrectionHandoffSettings.java:39` | false | la de fábrica | plazo y sugerencias de la corrección manual, traspaso y recálculo | **módulo pendiente**: `theoretical-correccion` (`docs/specs/theoretical/spec.md:49`) |
| `app.correction.manual-deadline.sweep-enabled` | `application.properties:283` | `CorrectionExpirationConfig.java:14` | true | la de fábrica | plazo y sugerencias de la corrección manual, traspaso y recálculo | **módulo pendiente**: `theoretical-correccion` (`docs/specs/theoretical/spec.md:49`) |
| `app.correction.suggestion.sweep-enabled` | `application.properties:423` | `CorrectionSuggestionConfig.java:14` | true | la de fábrica | plazo y sugerencias de la corrección manual, traspaso y recálculo | **módulo pendiente**: `theoretical-correccion` (`docs/specs/theoretical/spec.md:49`) |
| `app.events.consumer.enabled` | `application.properties:247` | `CourseLifecycleListener.java:19` | false | true (`application-prod.properties:100`) | publica y escucha eventos | **eliminada**: sin Kafka |
| `app.events.publisher.enabled` | `application.properties:232` | `EventPublishingConfig.java:13` | false | true (`application-prod.properties:99`) | publica y escucha eventos | **eliminada**: sin Kafka |
| `app.integrity.contact.notifications-enabled` | `application.properties:484` | `IntegrityContactSettings.java:17` | false | la de fábrica | evaluación de integridad, sus avisos y la purga de capturas | **módulo pendiente**: `theoretical-correccion` (incluye integridad, `docs/specs/theoretical/spec.md:20`) |
| `app.integrity.evaluation.enabled` | `application.properties:493` | `IntegrityEvaluationSchedulingConfig.java:10` | true | la de fábrica | evaluación de integridad, sus avisos y la purga de capturas | **módulo pendiente**: `theoretical-correccion` (incluye integridad, `docs/specs/theoretical/spec.md:20`) |
| `app.points-sync.enabled` | `application.properties:489` | `EarlierVersionPointsSyncScheduler.java:11` | true | la de fábrica | propaga los puntos a versiones anteriores del desafío | **módulo pendiente**: `challenges-versiones` (`docs/specs/challenges/spec.md:58`) |
| `app.production.trusted-gateway-mode` | `application-prod.properties:130` | `ProductionProperties.java:36` | sin defecto (`app.security.trusted-gateway.mode`) | ${app.security.trusted-gateway.mode} (`application-prod.properties:130`) | comprueba que el pedido venga del gateway | **eliminada**: sin gateway |
| `app.recalculation.enabled` | `application.properties:235` | `RecalculationSchedulingConfig.java:10` | true | la de fábrica | plazo y sugerencias de la corrección manual, traspaso y recálculo | **módulo pendiente**: `theoretical-correccion` (`docs/specs/theoretical/spec.md:49`) |
| `app.retention.integrity-snapshot-sweep.enabled` | `application.properties:198` | `IntegritySnapshotSchedulingConfig.java:14` | true | la de fábrica | evaluación de integridad, sus avisos y la purga de capturas | **módulo pendiente**: `theoretical-correccion` (incluye integridad, `docs/specs/theoretical/spec.md:20`) |
| `app.security.trusted-gateway.mode` | `application.properties:68` | `TrustedGatewaySettings.java:28` | off | report (`application-prod.properties:111`) | comprueba que el pedido venga del gateway | **eliminada**: sin gateway |

### users

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `app.geo.auto-download` | `application.properties:434` | `GeoDatabaseUpdater.java:42` | true | false (`application-prod.properties:48`) | historial de entradas, aviso de entrada desde un lugar nuevo, su purga y la base de geolocalización | **perdida**: no hay historial, aviso ni spec (el viejo: `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/users/services/LoginHistoryPurgeJob.java:22`); `PLAN.md` §10 deja la geolocalización «para su spec», que no existe |
| `users.admin-emergency-recovery.notifications-enabled` | `application.properties:136` | `AdminEmergencyAudit.java:70` | false | la de fábrica | recupera la cuenta del administrador por consola (se corre a mano) | **eliminada (dudosa)**: apagadas; `identity-altas` la deja fuera y sin spec siguiente |
| `users.admin-emergency-recovery.run` | `AdminEmergencyRecoveryRunner.java:18` | `AdminEmergencyRecoveryRunner.java:18` | sin valor (no se activa) | la de fábrica | recupera la cuenta del administrador por consola (se corre a mano) | **eliminada (dudosa)**: apagadas; `identity-altas` la deja fuera y sin spec siguiente |
| `users.agent.rubric-write-enabled` | `application.properties:105` | `AgentProperties.java:22` | false | la de fábrica | un agente externo escribe rúbricas | **eliminada (dudosa)**: apagada; los tokens de agente no tienen spec |
| `users.assets.enabled` | `application.properties:364` | `StorageConfig.java:65` | false | true (`.env.server.example:70`); true (`docker-compose.yml:248`) | subida de imágenes y limpieza de huérfanas | **módulo pendiente**: storage en `platform` cuando un módulo lo necesite (`PLAN.md` §10); el logo ya es el ajuste `SYS-07` |
| `users.assets.sweep-enabled` | `application.properties:373` | `AdminEmergencyEnvironment.java:21` | true | la de fábrica | subida de imágenes y limpieza de huérfanas | **módulo pendiente**: storage en `platform` cuando un módulo lo necesite (`PLAN.md` §10); el logo ya es el ajuste `SYS-07` |
| `users.bootstrap.enabled` | `application.properties:113` | `AdminBootstrap.java:37` | true | la de fábrica | crea el administrador inicial al arrancar | **módulo pendiente**: comando de `identity-altas/T4` (`docs/specs/identity-altas/spec.md:53`), sin clave en variables |
| `users.breakglass.run` | `AdminBootstrap.java:37` | `AdminBootstrap.java:37` | sin valor (no se activa) | la de fábrica | recupera la cuenta del administrador por consola (se corre a mano) | **eliminada (dudosa)**: apagadas; `identity-altas` la deja fuera y sin spec siguiente |
| `users.cookie.secure` | `application.properties:155` | `CookieProperties.java:14` | true | false (`users-service.env:3`) | cookie con `Secure` | **reemplazada por**: `aulaquest.identity.cookies.secure` (`backend/src/main/java/com/aulaquest/identity/application/IdentitySettings.java:39`) |
| `users.courses.reconcile-enabled` | `application.properties:332` | `PendingCourseReconciler.java:35` | true | la de fábrica | reconcilia cursos y organizaciones entre servicios | **eliminada**: un solo proceso |
| `users.git-providers.bitbucket.enabled` | `application.properties:241` | `BitbucketProviderProperties.java:25` | false | false (`docker-compose.yml:237`) | vincula Bitbucket o GitLab | **módulo pendiente**: `practical-git-otros` (`docs/specs/practical/spec.md:84`); apagadas |
| `users.git-providers.github.enabled` | `application.properties:226` | `GitProviderProperties.java:40` | false | false (`.env.server.example:64`); false (`docker-compose.yml:231`) | vincula la cuenta personal de GitHub y exige el mismo correo | **eliminada (dudosa)**: vínculo apagado en el despliegue; `PLAN.md` §10 lo manda a `practical`, que solo conecta la organización |
| `users.git-providers.gitlab.enabled` | `application.properties:248` | `GitlabProviderProperties.java:27` | false | false (`docker-compose.yml:241`) | vincula Bitbucket o GitLab | **módulo pendiente**: `practical-git-otros` (`docs/specs/practical/spec.md:84`); apagadas |
| `users.git-providers.require-email-match` | `application.properties:238` | `GitProviderLinkProperties.java:17` | true | la de fábrica | vincula la cuenta personal de GitHub y exige el mismo correo | **eliminada (dudosa)**: vínculo apagado en el despliegue; `PLAN.md` §10 lo manda a `practical`, que solo conecta la organización |
| `users.invitations.staff.institutional-email-required.ADMIN` | `application.properties:147` | `StaffInvitationProperties.java:62` | true | la de fábrica | el personal se invita solo con correo de un dominio permitido | **reemplazada por**: parámetro `PAR-26` para todo invitado (`backend/src/main/java/com/aulaquest/identity/domain/InvitationPolicy.java:42`) |
| `users.invitations.staff.institutional-email-required.GESTOR` | `application.properties:148` | `StaffInvitationProperties.java:62` | true | la de fábrica | el personal se invita solo con correo de un dominio permitido | **reemplazada por**: parámetro `PAR-26` para todo invitado (`backend/src/main/java/com/aulaquest/identity/domain/InvitationPolicy.java:42`) |
| `users.invitations.staff.institutional-email-required.PROFESSOR` | `application.properties:149` | `StaffInvitationProperties.java:62` | true | la de fábrica | el personal se invita solo con correo de un dominio permitido | **reemplazada por**: parámetro `PAR-26` para todo invitado (`backend/src/main/java/com/aulaquest/identity/domain/InvitationPolicy.java:42`) |
| `users.kafka.listener-auto-startup` | `KafkaConfig.java:88` | `KafkaConfig.java:88` | true | la de fábrica | Kafka y bandeja de salida | **eliminada**: sin Kafka |
| `users.login-history.alerts-enabled` | `application.properties:445` | `LoginHistoryProperties.java:28` | false | true (`users-service.env:14`) | historial de entradas, aviso de entrada desde un lugar nuevo, su purga y la base de geolocalización | **perdida**: no hay historial, aviso ni spec (el viejo: `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/users/services/LoginHistoryPurgeJob.java:22`); `PLAN.md` §10 deja la geolocalización «para su spec», que no existe |
| `users.login-history.purge-enabled` | `application.properties:444` | `LoginHistoryPurgeJob.java:20` | true | la de fábrica | historial de entradas, aviso de entrada desde un lugar nuevo, su purga y la base de geolocalización | **perdida**: no hay historial, aviso ni spec (el viejo: `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/users/services/LoginHistoryPurgeJob.java:22`); `PLAN.md` §10 deja la geolocalización «para su spec», que no existe |
| `users.organizations.status-reconciliation.enabled` | `application.properties:484` | `OrganizationStatusReconciler.java:34` | true | la de fábrica | reconcilia cursos y organizaciones entre servicios | **eliminada**: un solo proceso |
| `users.outbox.poller-enabled` | `application.properties:378` | `OutboxPoller.java:14` | true | la de fábrica | Kafka y bandeja de salida | **eliminada**: sin Kafka |
| `users.outbox.purge.enabled` | `OutboxPurgeJob.java:27` | `OutboxPurgeJob.java:27` | prendida si falta | la de fábrica | Kafka y bandeja de salida | **eliminada**: sin Kafka |
| `users.terms.activation-job-enabled` | `TermsVersionActivationJob.java:33` | `TermsVersionActivationJob.java:33` | prendida si falta | la de fábrica | activa la versión nueva de los términos legales en su fecha | **módulo pendiente (dudosa)**: spec de términos de `identity`, sin escribir (`identity-altas/spec.md`: «si hacen falta») |
| `users.whitelist.requests.expiration-job-enabled` | `application.properties:391` | `WhitelistRequestExpirationJob.java:20` | true | la de fábrica | vence las solicitudes de invitación | **reemplazada por**: vencimiento del token de invitación y purga de lo vencido (`backend/src/main/java/com/aulaquest/identity/application/IdentityHousekeeping.java:38`) |

### front (`frontend/app`)

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `aiCreditsMockEnabled` | `environment.production.ts:27` | `ai-credits-mock.flag.ts:10` | false | false (`environment.production.ts:27`) | plantilla de créditos de IA inventados | **eliminada**: mock |
| `chestCoinPrizesEnabled` | `environment.production.ts:22` | `chest-coin-prizes.flag.ts:7` | true | true (`environment.production.ts:22`) | premios de cofre en el formulario | **módulo pendiente**: `market-cofres` |
| `chestXpPrizesEnabled` | `environment.production.ts:25` | `chest-xp-prizes.flag.ts:7` | true | true (`environment.production.ts:25`) | premios de cofre en el formulario | **módulo pendiente**: `market-cofres` |
| `courseJsonImportEnabled` | `environment.production.ts:31` | `course-import.flag.ts:7` | true | true (`environment.production.ts:31`) | importar un curso desde JSON | **módulo pendiente**: `courses-configuracion` (`docs/specs/courses/spec.md:49`) |
| `customNotificationSoundsEnabled` | `environment.production.ts:16` | `notification-sound-engine.service.ts:544` | true | true (`environment.production.ts:16`) | sonidos de aviso elegibles | **módulo pendiente (dudosa)**: front nuevo (etapa 6); ninguna spec lo nombra |
| `godMode` | `environment.production.ts:3` | `dev-mock-bank.service.ts:15` | false | false (`environment.production.ts:3`) | control de banco de mentira en desarrollo | **eliminada**: `docs/specs/market/spec.md:69` |
| `gradingPlanEnabled` | `environment.production.ts:19` | `grading-plan.flag.ts:7` | true | true (`environment.production.ts:19`) | muestra el plan de corrección del práctico | **siempre prendido**: confirmado en `backend/src/main/java/com/aulaquest/practical/domain/rules/ContentRules.java:52` |
| `helpFromManual` | `environment.production.ts:9` | `help-source.config.ts:8` | true | true (`environment.production.ts:9`) | la ayuda se sirve desde los manuales cargados (búsqueda y visor) | **perdida**: el viejo sirve los manuales (`services/llm-service/app/src/main/java/ar/edu/utn/frc/tup/piv/llm/adapter/in/web/help/HelpManualController.java:38`) y ninguna spec ni módulo nuevo los trae |
| `notebookKeyChoiceEnabled` | `environment.production.ts:37` | `notebook-key-choice.flag.ts:7` | true | true (`environment.production.ts:37`) | elegir de quién es la clave de IA del cuaderno | **módulo pendiente (dudosa)**: `ai-claves-propias`; el cuaderno no está en ninguna spec |
| `organizationLogoEnabled` | `environment.production.ts:11` | `main-layout.component.ts:765` | true | true (`environment.production.ts:11`) | logo de la organización | **siempre prendido**: confirmado en `backend/src/main/resources/db/migration/administration/V202612191500__administration_parametros.sql:140` |
| `surveyCommentsEnabled` | `environment.production.ts:34` | `survey-comments.flag.ts:7` | false | false (`environment.production.ts:34`) | comentarios en las encuestas | **módulo pendiente**: `courses-encuestas` (`docs/specs/courses/spec.md:46`); apagada en producción |
| `variantsEnabled` | `environment.production.ts:29` | `challenge-variants.flag.ts:7` | false | false (`environment.production.ts:29`) | variantes de despliegue y sorteo de variantes | **eliminada**: apagada en producción; variantes fuera de la primera spec (`practical/spec.md`) |
| `vpcrEnabled` | `environment.production.ts:39` | `vpcr.flag.ts:7` | false | false (`environment.production.ts:39`) | función no publicada en producción | **eliminada (dudosa)**: apagada en producción; sin spec |

### Cliente de escritorio (`clients/practical-challenge-desktop`)

| Flag | Se define | Se usa | De fábrica | En el despliegue | Al prenderla | Destino |
|---|---|---|---|---|---|---|
| `TPI_TUTOR_FAKE_MODE` | `.env.example:24` | `index.ts:696` | sin definir | no se despliega en los servidores | simula las fallas del tutor de IA | **eliminada**: el cliente de escritorio queda fuera (`PLAN.md` §2) |
| `TPI_RUNTIME` | `Dockerfile:129` | `runtime-flavour.ts:44` | sin definir (`container` en la imagen) | no se despliega en los servidores | elige el entorno de ejecución (contenedor o microVM) | **eliminada**: el cliente de escritorio queda fuera (`PLAN.md` §2) |
| `TPI_DEV_BUILD` | `electron.vite.config.ts:123` | `electron.vite.config.ts:123` | apagada | no se despliega en los servidores | habilita las funciones de desarrollo del cliente | **eliminada**: el cliente de escritorio queda fuera (`PLAN.md` §2) |
| `TPI_IDE_TUTORIAL` | `docker-ide-provider.ts:176` | `docker-ide-provider.ts:176` | sin definir | no se despliega en los servidores | muestra el tutorial del IDE | **eliminada**: el cliente de escritorio queda fuera (`PLAN.md` §2) |

## Opciones para prender y apagar del backend nuevo

Rutas bajo `backend/src/`. `yml` es `main/resources/application.yml` y `local` es `application-local.yml`.

| Opción | De fábrica | Apagada | Test prendida | Test apagada |
|---|---|---|---|---|
| `aulaquest.identity.second-factor.email-enabled` (`IdentitySettings.java:46`) | prendida; `local` y tests la apagan (`local:37`) | se entra solo con la clave; cada organización puede forzarlo (`Organization.java:81`) | `IdentitySettingsTest.java:30`, `OrganizationTest.java:40`, `SegundoFactorIT.java:48` | `OrganizationTest.java:40`; toda la suite de integración entra así |
| `aulaquest.identity.cookies.secure` (`IdentitySettings.java:39`, y `GitConnectionController`) | `true`; `local` la apaga (`local:43`) | la cookie viaja sin `Secure` | `SesionIT.java:47`, `ConexionGitIT.java:342` | **falta** |
| `spring.mail.properties.mail.smtp.starttls.*` (`AULAQUEST_SMTP_STARTTLS`, `yml:57`) | `true`; `local` la apaga (`local:20`) | el correo puede salir sin cifrar | **falta** | **falta** |
| `aulaquest.ai.provider` (`yml:153`) | `none` | no sale nada y la IA responde «no disponible»; `openai-compatible` la prende | `SecretosIaIT.java:87`, `AiPropertiesTest.java:85` | `SinProveedorIT.java:29`, `AiPropertiesTest.java:54` |
| IA de la organización: `enabled` y `tutorEnabled` (por API) | apagadas | 403 `ai-disabled` | `TutorIT` | `AjustesIaIT.java:64`, `TopesIT.java:63` y `:65` |
| GitHub App `aulaquest.practical.github.*` (`yml:139`) | vacía | Git apagado: 503 `git-not-configured`; a medias no arranca | `ConexionGitIT` | `SinGitHubAppTest.java:25`, `GitHubAppPropertiesTest.java:65` |
| `aulaquest.practical.github.allow-insecure-localhost` | `false`; `local` la prende (`local:51`) | solo `https` | `GitHubAppPropertiesTest.java:124` | `GitHubAppPropertiesTest.java:124` y siguientes |
| `aulaquest.grading.worker-token` (`yml:149`) | vacío | el API del worker responde 401 a todo | `WorkerCredentialTest.java:46` | `WorkerCredentialTest.java:36` |
| `aulaquest.security.rate-limit.trusted-proxies` (`yml:123`) | vacío | no se cree ningún `X-Forwarded-For` | `ClientKeyTest.java:31` | `ClientKeyTest.java:19`, `RateLimiterTest.java:29` |
| Umbral de alerta `enabled` (por API, `AlertThreshold.java:55`) | prendido al crearlo | no abre alertas | `AlertasIT.java:277` | `AlertasIT.java:369` |
| `spring.threads.virtual.enabled` (`ConnectionPoolSizing.java:26`) | apagada | es el único estado admitido: prendida, no arranca | `ConnectionPoolSizingTest.java:72` | `ConnectionPoolSizingTest.java:31` |
| `spring.servlet.multipart.enabled` y `spring.mvc.formcontent.filter.enabled` (`yml:63`, `:69`) | apagadas | 415 a un multipart o un formulario | no se prenden | `BodyLimitIT.java:150` y `:155` |
| `management.health.mail.enabled` (`yml:106`) | apagada | la salud no depende del correo | no se prende | `AulaQuestApplicationIT.java:33` (con el correo apuntando a un host inexistente) |
| `spring.flyway.out-of-order` (`local:25`) | apagada; solo `local` | una migración atrasada falla | **falta** | **falta** |
| `@Profile("local")`: datos de demostración (`LocalDemoData.java:29`) | sin perfil, no corre | no siembra nada | **falta** | **falta** (ningún test afirma que no se sembró) |
| `@Profile("!test")`: SMTP real y envío en otro hilo (`SmtpMailTransport.java:11`, `MailConfig.java:23`) | prendidos | los tests usan correo en memoria | `SmtpMailSenderIT` (arma el transporte a mano) | toda la suite de integración |

**Les falta el test de uno o de los dos estados:** `cookies.secure=false`, STARTTLS (los dos), `flyway.out-of-order` (los dos) y
`LocalDemoData` (los dos). `spring.jpa.hibernate.ddl-auto: validate` no es un interruptor: lo ejerce cada arranque de integración.

## Variables de entorno que son alias de una flag

84 pares (servicio, variable) que no suman a la cuenta porque prenden una flag de las tablas.

| Variable | Flag |
|---|---|
| `ACCOUNTING_COURSE_ACCOUNTS_CLIENT_MODE` | `app.clients.lost-lives.mode` |
| `ASSESSMENT_ENABLED` | `app.assessment.enabled` |
| `ASSESSMENT_MOCK_ENABLED` | `app.assessment.mock.enabled` |
| `ASSESSMENT_MOCK_IN_MEMORY_EVENTS` | `app.assessment.mock.in-memory-events` |
| `ASSETS_ENABLED` | `users.assets.enabled` |
| `AUTHZ_KAFKA_ENABLED` | `authz.kafka.enabled` |
| `AUTHZ_MODE` | `authz.mode` |
| `BITBUCKET_LINK_ENABLED` | `users.git-providers.bitbucket.enabled` |
| `BULKHEAD_ENABLED` | `gateway.bulkhead.enabled` |
| `CHAT_AGENT_ENABLED` | `app.chat.agent.enabled` |
| `CHAT_ENCRYPTION_BACKFILL_ENABLED` | `app.chat.encryption.backfill-enabled` |
| `COOKIE_SECURE` | `users.cookie.secure` |
| `COURSES_CLIENT_MODE` | `app.clients.courses.mode` |
| `COURSES_GROUPS_CLIENT_MODE` | `app.clients.course-groups.mode` |
| `COURSES_MATERIALS_CLIENT_MODE` | `app.clients.course-materials.mode` |
| `COURSES_MATERIALS_STUB_UNAVAILABLE` | `app.clients.course-materials.stub-unavailable` |
| `COURSES_RESTRICTIONS_CLIENT_MODE` | `app.clients.course-restrictions.mode` |
| `COURSES_SECTIONS_CLIENT_MODE` | `app.clients.course-sections.mode` |
| `EVENTS_KAFKA_ENABLED` | `app.events.kafka.enabled` |
| `GATEWAY_ASSESSMENT_SSE_ENABLED` | `gateway.assessment-transport.sse-enabled` |
| `GATEWAY_VARIANTS_ENABLED` | `gateway.variants.enabled` |
| `GITHUB_LINK_ENABLED` | `users.git-providers.github.enabled` |
| `GITLAB_LINK_ENABLED` | `users.git-providers.gitlab.enabled` |
| `GIT_PROVIDER` | `app.git.default-provider` |
| `KAFKA_ENABLED` | `app.kafka.enabled` |
| `LLM_AGENT_ENABLEMENT_MODE` | `llm.agent.enablement-mode` |
| `LLM_AGENT_ENFORCE_GATEWAY_IDENTITY` | `llm.agent.enforce-gateway-identity` |
| `LLM_AGENT_PUBLIC_MATERIAL_FILTER` | `llm.agent.public-material-filter` |
| `LLM_AGENT_SECTION_BACKFILL_ENABLED` | `llm.agent.section-backfill.enabled` |
| `LLM_CALIBRATIONS_PROMOTE_EVALUATOR_ENABLED` | `llm.calibrations.promote-evaluator.enabled` |
| `LLM_CONSUMPTION_USER_VIEW_ENABLED` | `llm.consumption.user-view-enabled` |
| `LLM_COURSES_AI_ENABLED_EVENTS_ENABLED` | `llm.courses.ai-enabled-events.enabled` |
| `LLM_CREDENTIALS_AUDIT_EVENTS_ENABLED` | `llm.credentials.audit-events.enabled` |
| `LLM_DEMO_INSTITUTIONAL_CALIBRATION_ENABLED` | `llm.demo.institutional-calibration.enabled` |
| `LLM_EVALUATIONS_CALIBRATION_GATE_ENABLED` | `llm.evaluations.calibration-gate-enabled` |
| `LLM_EVALUATION_SCORE_CORRECTED_EVENT_ENABLED` | `llm.evaluation.score-corrected-event.enabled` |
| `LLM_GATEWAY_ECONOMY_BALANCE_PROTECTION_ENABLED` | `llm.gateway.economy.balance-protection-enabled` |
| `LLM_GATEWAY_ECONOMY_CHARGING_ENABLED` | `llm.gateway.economy.charging-enabled` |
| `LLM_GATEWAY_ECONOMY_CREDENTIAL_AVAILABILITY_ENABLED` | `llm.gateway.economy.credential-availability-enabled` |
| `LLM_GATEWAY_ECONOMY_INDIVIDUAL_MODE` | `llm.gateway.economy.individual.mode` |
| `LLM_GATEWAY_ECONOMY_OBSERVATION_ENABLED` | `llm.gateway.economy.observation-enabled` |
| `LLM_GATEWAY_ECONOMY_RECOVERY_ENABLED` | `llm.gateway.economy.recovery-enabled` |
| `LLM_GENERATOR_JOBS_ENABLED` | `llm.generator.jobs.enabled` |
| `LLM_GENERATOR_JOBS_PRODUCER` | `llm.generator.jobs.producer` |
| `LLM_GENERATOR_REQUIRE_MEMBERSHIP` | `llm.generator.require-membership` |
| `LLM_INFERENCE_PRACTICAL_ENABLED` | `llm.inference.practical.enabled` |
| `LLM_INFERENCE_PRACTICAL_EVENTS_ENABLED` | `llm.inference.practical.events.enabled` |
| `LLM_INFERENCE_PRACTICAL_RETRY_WINDOW_FROM_FIRST_FAILURE` | `llm.inference.practical.provider-retry-window-from-first-failure` |
| `LLM_KAFKA_ENABLED` | `llm.kafka.enabled` |
| `LLM_MODERATION_LLAMA_GUARD_ENABLED` | `llm.moderation.classifiers.llama-guard.enabled` |
| `LLM_MODERATION_ONNX_TOXICITY_ENABLED` | `llm.moderation.classifiers.onnx-toxicity.enabled` |
| `LLM_MODERATION_ONNX_TOXICITY_SCORE_MODE` | `llm.moderation.classifiers.onnx-toxicity.score-mode` |
| `LLM_NOTEBOOK_ENABLED` | `llm.agent.notebook.enabled` |
| `LLM_NOTEBOOK_PDF_ENABLED` | `llm.agent.notebook.pdf.enabled` |
| `LLM_ONNX_LOCAL_ENABLED` | `llm.provider.onnx-local.enabled` |
| `LLM_OPEN_ANSWER_AI_ENABLED` | `llm.open-answer.ai.enabled` |
| `LLM_OPEN_ANSWER_ENABLED` | `llm.open-answer.enabled` |
| `LLM_PROVIDER_FAKE_ENABLED` | `llm.provider.fake.enabled` |
| `LLM_RAG_OCR_ENABLED` | `llm.rag.ocr.enabled` |
| `LLM_RAG_OCR_FAIL_FAST` | `llm.rag.ocr.fail-fast` |
| `LLM_RAG_REINDEX_ENABLED` | `llm.rag.reindex.enabled` |
| `LLM_RAG_REPOSITORY_INDEX_SOURCE_CODE` | `llm.rag.repository.index-source-code` |
| `LLM_RAG_SECTION_AVAILABILITY_ENABLED` | `llm.rag.section-availability.enabled` |
| `LLM_RAG_SOURCES_LINK_ENABLED` | `llm.rag.sources.link-enabled` |
| `LLM_RAG_SOURCES_REPOSITORY_ENABLED` | `llm.rag.sources.repository-enabled` |
| `LLM_RAG_SOURCES_VIDEO_ENABLED` | `llm.rag.sources.video-enabled` |
| `LLM_RAG_UNITSCOPE_ENABLED` | `llm.rag.unit-scope.enabled` |
| `LLM_TUTOR_RETRIEVAL_ENABLED` | `llm.tutor.retrieval.enabled` |
| `MAIL_AUTH` | `spring.mail (autenticación SMTP)` |
| `MAIL_TLS` | `spring.mail (STARTTLS)` |
| `MAIL_TRANSPORT` | `app.mailing.transport` |
| `MOTOR_CLIENT_MODE` | `app.clients.motor.mode` |
| `MOTOR_VERIFICATION_MODE` | `app.motor.verification.mode` |
| `MULTI_ORG_MODE` | `app.multi-org.mode` |
| `NEO4J_HEALTH_ENABLED` | `management.health.neo4j.enabled` |
| `NEO4J_MIGRATIONS_ENABLED` | `org.neo4j.migrations.enabled` |
| `TRUST_UNSIGNED_BEARER` | `app.security.trust-unsigned-bearer` |
| `TUTOR_CLIENT` | `app.tutor.client` |
| `USERS_LOGIN_HISTORY_ALERTS_ENABLED` | `users.login-history.alerts-enabled` |
| `USERS_PROFILE_CLIENT_MODE` | `app.clients.user-profiles.mode` |

## Lo que el extractor encuentra y no es una flag

263 pares excluidos por estos patrones. Cualquiera se puede revisar con el comando de abajo.

| Motivo | Pares (área, clave) | Patrón |
|---|---|---|
| configuración del framework Spring | 93 | `^spring\.(?!task\.scheduling\.enabled)` |
| configuración de actuator, servidor web o resiliencia | 29 | `^(management\|server\|logging\|resilience4j)\.` |
| detalle de presentación de la documentación OpenAPI | 24 | `^springdoc\.(?!(api-docs\|swagger-ui)\.enabled)` |
| detalle del registro en Eureka (la flag es `eureka.client.enabled`) | 55 | `^eureka\.(client\.(fetch-registry\|register-with-eureka\|healthcheck)\|instance)` |
| nombre del productor de eventos (texto, no prende nada) | 18 | `(^\|\.)(producer\|parameters\.catalog\.producer\|parameters-catalog-producer\|courses-producer)$` |
| tope numérico | 7 | `max-(batches\|pages\|per\|cohorts\|seeds)` |
| URL, credencial, tarifa o dato: no elige comportamiento | 14 | `^(llm\.gateway\.pricing\|app\.cors\|OTEL_\|authz\.service-token\|app\.github\.token\|app\.engine\.grading\.inference\.base-url\|llm\.kafka\.required-resources\|gateway\.static-services\|production$)` |
| mismo valor que `llm.rag.repository.index-source-code` | 1 | `^llm\.rag\.repository\.\*\.index-code$` |
| dato de la simulación (la flag es `app.bienestar.simulation.enabled`) | 2 | `^app\.bienestar\.simulation\.\*\.` |
| arranque del oyente de `authz.kafka.enabled` | 1 | `^authz\.\*\.auto-startup$` |
| variable de infraestructura o alias usado en compose de pruebas | 19 | `^(TS_USERSPACE\|GF_SERVER_\|KAFKA_AUTO_CREATE\|EUREKA_\|MOCK_NAME\|SPRING_\|ADMIN_BOOTSTRAP_ENABLED\|OUTBOX_POLLER_ENABLED\|APP_KAFKA_LISTENER)` |

## Método: cómo repetirlo

Desde la raíz del repo, con Git Bash y Python 3 con PyYAML. Candidato es: una clave de `application*.{properties,yml}` con valor
booleano o nombre de interruptor (`enabled`, `mode`, `client`, `transport`, `provider`, …); lo mismo en compose y `.env`; un
`@ConditionalOnProperty`, `@ConditionalOnExpression`, `@Value` o `@Profile`; un booleano de una clase `@ConfigurationProperties`; y un
booleano de `environment*.ts`. Salen 849 pares (área, clave).

1. Guardá este script como `ext.py` fuera del repo y corré `python ext.py > cand.tsv` (tarda unos 2 minutos).

```python
import subprocess,re,sys,collections,yaml
def files():
    return subprocess.check_output(['git','ls-files','services','libs','clients','platform','frontend'],text=True,encoding='utf-8').split('\n')
F=[f for f in files() if f and not re.search(r'(/src/test/|/test/|\.spec\.ts$|\.test\.ts$|/tests/|test-fixtures|/fixtures/)',f)]
SUF=re.compile(r'(^|[._-])(enabled|disabled|mode|transport|client|provider|strategy|enforce|fallback|gate|shadow|demo|mock|fake|stub|run|producer|fixture)$',re.I)
BOOL=re.compile(r'^\s*["\']?(\$\{[A-Z0-9_]+:?-?)?(true|false|off|on|shadow|mock|fake|stub|noop)\}?["\']?\s*$',re.I)
keys=collections.defaultdict(list)  # (area,key)->[(file,line,value)]
def area(f):
    p=f.split('/')
    return p[1] if p[0] in('services','libs') else ('front' if p[0]=='frontend' else p[0] if p[0]!='clients' else 'desktop')
def add(f,n,k,v):
    add_(f,n,k,v)
def add_(f,n,k,v):
    keys[(area(f),k)].append((f,n,v))
def flat(node,pre,f):
    if isinstance(node,yaml.MappingNode):
        for k,v in node.value:
            name=str(k.value); p=pre+'.'+name if pre else name
            if isinstance(v,yaml.MappingNode): flat(v,p,f)
            elif isinstance(v,yaml.ScalarNode):
                if SUF.search(p) or BOOL.match(v.value): add(f,k.start_mark.line+1,p,v.value)
F=[f for f in F if re.search(r'(\.java|\.properties|\.ya?ml|\.env(\.[a-z.]+)?|/environments/environment[^/]*\.ts)$|(^|/)\.env',f)]
for f in F:
    base=f.split('/')[-1]
    try: t=open(f,encoding='utf-8',errors='replace').read()
    except OSError: continue
    if re.match(r'application.*\.properties$',base):
        for n,l in enumerate(t.split('\n'),1):
            m=re.match(r'^\s*([A-Za-z0-9_.\[\]-]+)\s*[=:]\s*(.*?)\s*$',l)
            if m and not l.lstrip().startswith('#') and (SUF.search(m[1]) or BOOL.match(m[2])): add(f,n,m[1],m[2])
    elif re.match(r'application.*\.ya?ml$',base):
        for d in yaml.compose_all(t,Loader=yaml.SafeLoader): flat(d,'',f)
    elif re.search(r'compose[^/]*\.ya?ml$|\.env($|\.)',base) or base.endswith('.env'):
        for n,l in enumerate(t.split('\n'),1):
            m=re.match(r'^\s*(?:-\s*)?["\']?([A-Z][A-Z0-9_]+)\s*[=:]\s*(.*?)["\']?\s*$',l)
            if m and (SUF.search(m[1].lower()) or BOOL.match(m[2])): add(f,n,m[1],m[2])
    elif '/environments/environment' in f:
        for n,l in enumerate(t.split('\n'),1):
            m=re.match(r'^\s*([A-Za-z0-9_]+)\s*:\s*(true|false|\'mock\')\s*,?',l)
            if m: add(f,n,m[1],m[2])
    if f.endswith('.java'):
        for m in re.finditer(r'@ConditionalOnProperty\s*\(((?:[^()"]|"[^"]*"|\([^()]*\))*)\)',t):
            a=m[1]; n=t[:m.start()].count('\n')+1
            pre=re.search(r'prefix\s*=\s*"([^"]*)"',a)
            names=re.search(r'(?:name|value)\s*=\s*(\{[^}]*\}|"[^"]*")',a)
            names=re.findall(r'"([^"]*)"',names[1]) if names else re.findall(r'^\s*(?:\{)?\s*"([^"]*)"',a)
            for x in names:
                add(f,n,(pre[1].rstrip('.')+'.' if pre else '')+x,'@ConditionalOnProperty')
        for m in re.finditer(r'@ConditionalOnExpression\s*\(\s*"((?:[^"\\]|\\.)*)"',t):
            for x in re.findall(r'\$\{([A-Za-z0-9_.-]+)',m[1]): add(f,t[:m.start()].count('\n')+1,x,'@ConditionalOnExpression')
        for m in re.finditer(r'@Value\(\s*"\$\{([A-Za-z0-9_.-]+)(?::([^}"]*))?',t):
            if SUF.search(m[1]) or BOOL.match(m[2] or ''): add(f,t[:m.start()].count('\n')+1,m[1],m[2] or '')
        for m in re.finditer(r'@Profile\(\s*([^)]*)\)',t):
            for x in re.findall(r'"([^"]*)"',m[1]): add(f,t[:m.start()].count('\n')+1,'@Profile:'+x.replace(' ',''),'')
# booleanos declarados solo en clases @ConfigurationProperties (sin clave en ningun archivo)
def kebab(x): return re.sub(r'(?<=[a-z0-9])([A-Z])',r'-\1',x).lower()
FIELD=re.compile(r'(?:^\s*(?:private\s+)?|[(,]\s*)(?:@\w+(?:\([^)]*\))?\s+)*(?:boolean|Boolean)\s+(\w+)\s*(?=[;=,)]|$)',re.M)
for f in F:
    if not f.endswith('.java'): continue
    t=open(f,encoding='utf-8',errors='replace').read()
    m=re.search(r'@ConfigurationProperties\(\s*(?:prefix\s*=\s*)?"([^"]+)"',t)
    if not m: continue
    for x in FIELD.finditer(t):
        line=t[:x.start(1)].count('\n')+1
        decl=t.split('\n')[line-1].strip()
        if re.match(r'(public|protected|static)?\s*(static\s+)?(boolean|Boolean)\s+\w+\s*\(',decl) or re.search(r'\b(public|static)\b.*\(.*(boolean|Boolean)\s+'+x[1],decl) or 'void set' in decl or decl.startswith('return'): continue
        k=kebab(x[1]); a=area(f); pre=m[1].rstrip('.')
        if any(ar==a and kk.startswith(pre+'.') and (kk.endswith('.'+k) or kk.endswith('-'+k)) for ar,kk in keys): continue
        add_(f,line,pre+'.*.'+k,'@ConfigurationProperties')
if __name__=='__main__':
    print(len(keys),'pares (area,clave)')
    c=collections.Counter(a for a,k in keys); print(c)
    for (a,k),v in sorted(keys.items()):
        f,n,val=v[0]
        print(f'{a}\t{k}\t{len(v)}\t{val[:40]}\t{f.split("/")[-1]}:{n}')
```

2. Comprobá que no falte ninguna: cada candidato está en el documento o cae en un patrón de exclusión. No debe imprimir nada.

```bash
python - <<'PY'
import re
doc = open('docs/remaster/flags-del-viejo.md', encoding='utf-8').read()
tablas = doc.split('## Método')[0]
fuera = [
 '^spring\\.(?!task\\.scheduling\\.enabled)',
 '^(management|server|logging|resilience4j)\\.',
 '^springdoc\\.(?!(api-docs|swagger-ui)\\.enabled)',
 '^eureka\\.(client\\.(fetch-registry|register-with-eureka|healthcheck)|instance)',
 '(^|\\.)(producer|parameters\\.catalog\\.producer|parameters-catalog-producer|courses-producer)$',
 'max-(batches|pages|per|cohorts|seeds)',
 '^(llm\\.gateway\\.pricing|app\\.cors|OTEL_|authz\\.service-token|app\\.github\\.token|app\\.engine\\.grading\\.inference\\.base-url|llm\\.kafka\\.required-resources|gateway\\.static-services|production$)',
 '^llm\\.rag\\.repository\\.\\*\\.index-code$',
 '^app\\.bienestar\\.simulation\\.\\*\\.',
 '^authz\\.\\*\\.auto-startup$',
 '^(TS_USERSPACE|GF_SERVER_|KAFKA_AUTO_CREATE|EUREKA_|MOCK_NAME|SPRING_|ADMIN_BOOTSTRAP_ENABLED|OUTBOX_POLLER_ENABLED|APP_KAFKA_LISTENER)',
]
for linea in open('cand.tsv', encoding='utf-8').read().split('\n')[2:]:
    if not linea: continue
    clave = linea.split('\t')[1]
    if not any(re.search(r, clave) for r in fuera) and f'`{clave}`' not in tablas:
        print(linea)
PY
```

3. Controles cruzados, para lo que el extractor podría no ver:

```bash
git grep -nE '@ConditionalOn(Property|Expression)' -- services libs ':!*/src/test/*'
git grep -nE 'getenv\("' -- 'services/*/src/main/*' libs
git grep -nE "process\.env(\.|\[')TPI_" -- clients                 # el cliente de escritorio va aparte
git grep -niE 'help.?manual|login.?history|wellbeing|bienestar' -- backend/src   # las tres perdidas: vacío
```

Contar filas por destino: `grep -c '\*\*perdida' docs/remaster/flags-del-viejo.md` (cambiando la palabra).

Los destinos los decidí leyendo las specs, `PLAN.md` y el código: el script comprueba que no falte un nombre, no que el destino sea
correcto.

## Lo que no se pudo comprobar

- El `.env` real de los servidores, y si algún servicio corre con valores distintos de los del repo.
- Las flags que solo estén en los archivos restaurados sin versionar (`adapter/out` de `llm-service` y los demás de `PLAN.md` §3).
  Donde una fila dice «sin lector en los archivos versionados», el lector puede estar ahí.
- «siempre prendido» se comprobó leyendo que el comportamiento existe (la cita), no ejecutándolo.
- Qué lenguajes y stacks prácticos se ofrecían de verdad: el nombre de la propiedad se arma al ejecutar.
