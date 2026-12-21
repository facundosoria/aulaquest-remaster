# Plan: ofertas y compra directa

Tamaño de partida (`services/market`, contado el 2026-12-19): 841 archivos y 99.755 líneas de
producción, 753 archivos y 177.805 líneas de test, 58 migraciones. De todo eso, esta spec toma las
plantillas, las ofertas de una cohorte, la compra directa y el listado de compras del alumno. Rutas
abreviadas como en `spec.md` (`mkt/`, `mkt-mig/`, `mkt-props`, `reg`).

## Enfoque

- **La compra es una transacción** con este orden fijo, en `application/PurchaseService`:
  1. busca una compra con la misma clave del mismo alumno: si existe y es de la misma oferta, la
     devuelve (200); si es de otra, 409;
  2. controla la cohorte y el papel del alumno (`courses.spi`);
  3. bloquea la oferta (`SELECT … FOR UPDATE`, como `mkt/repositories/CourseCatalogOfferRepository.java:167`)
     y controla activa, vencimiento y stock;
  4. cobra por `economy.spi.EconomyLedger.charge` (bloquea la cuenta; sin saldo, 409);
  5. entrega: `deliverItem` o `creditPurchasedLives` (sin lugar para las vidas, 409);
  6. baja el stock, suma la venta y guarda la compra confirmada; publica `PurchaseConfirmed`.

  Si cualquier paso lanza, se deshace todo. El cobro va **antes** de la entrega a propósito: así el
  criterio 12 comprueba que un rechazo de la entrega deshace también el cobro.
- **Carreras: bloqueo de fila.** Dos compras de la misma oferta se ordenan por el bloqueo de la
  oferta; dos compras del mismo alumno, por el bloqueo de su cuenta en `economy`. Orden: primero la
  oferta, después la cuenta, siempre (regla del `spi` de `economy`). La oferta ya no necesita el
  `UPDATE … WHERE available_stock > 0` del viejo (`CourseCatalogOfferRepository.java:236-239`): con
  la fila bloqueada, la entity baja el stock y un `CHECK (available_stock >= 0)` en la base hace de
  red.
- **Dos claves iguales a la vez:** el único `(organization_id, student_id, idempotency_key)` hace
  que la segunda falle al guardar; se atrapa **solo** esa restricción, por su nombre (como
  `courses/application/UniqueKeys`), se relee la compra de la primera y se responde como repetida.
- **Un solo punto decide quién puede qué**: `domain/MarketAccess`, con el permiso y el papel de
  `courses.spi.CohortMemberships` (`AGENTS.md`, n.º 7). Las reglas de la oferta (límites y mecánica
  por tipo) viven en `domain/rules/OfferRules`, con la lista de lo permitido por tipo: lo que no
  está en la lista de ese tipo es 400.
- **Plantillas sembradas por migración**, globales (`@GlobalEntity`), sin endpoint de escritura.
- Aislamiento por `@TenantId` en ofertas y compras; contrato a mano, sin generador.

## Contratos

### API (`/api/v1/market`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /templates` | `market.templates.read` | — | 200 `[TemplateResponse]` |
| `GET /cohorts/{cohortId}/offers?active=&page=&size=` | `market.offers.read` + papel, o `market.offers.manage-all` | — | 200 `PageResponse<OfferResponse>` |
| `GET /cohorts/{cohortId}/offers/{offerId}` | ídem | — | 200 `OfferResponse` |
| `POST /cohorts/{cohortId}/offers` | `market.offers.write` + papel de escritura, o `market.offers.manage-all` | `OfferCreateRequest` | 201 `OfferResponse` |
| `PATCH /cohorts/{cohortId}/offers/{offerId}` | ídem | `OfferUpdateRequest` | 200 `OfferResponse` |
| `GET /cohorts/{cohortId}/store?page=&size=` | `market.store.read` + alumno validado, o `market.offers.manage-all` | — | 200 `PageResponse<StoreOfferResponse>` |
| `GET /cohorts/{cohortId}/store/{offerId}` | ídem | — | 200 `StoreOfferResponse` |
| `POST /cohorts/{cohortId}/orders` | `market.orders.purchase` + alumno validado | `{offerId, idempotencyKey}` | 201 `OrderResponse`; 200 si es repetida |
| `GET /orders/me?cohortId=&page=&size=` | `market.orders.self` | — | 200 `PageResponse<OrderResponse>` |
| `GET /orders/me/{orderId}` | `market.orders.self` | — | 200 `OrderResponse` |

- `TemplateResponse`: `{key, itemType, name, description, defaultPrice, defaults: {uses,
  durationMinutes, multiplier, challengeScope, usableInExams, consumptionRule, livesGranted}}`.
- `OfferCreateRequest`: `{templateKey, name, description?, price, totalStock?, expiresAt?,
  uses?, durationMinutes?, multiplier?, challengeScope?, usableInExams?, consumptionRule?,
  livesGranted?}`. Lo que no viene se copia de la plantilla.
- `OfferUpdateRequest`: los mismos campos menos `templateKey`, más `active`. Un campo ausente o en
  `null` queda como estaba (como la n.º 57 de `PLAN.md` §11); por eso no se puede volver a "sin
  stock" ni a "sin vencimiento" con un `PATCH`.
- `OfferResponse`: `{id, cohortId, templateKey, itemType, name, description, price, totalStock,
  availableStock, unitsSold, active, expiresAt, …mecánica, createdAt, updatedAt}`.
- `StoreOfferResponse`: lo que el alumno necesita: `{id, itemType, name, description, price,
  availableStock, expiresAt, …mecánica, purchasable, unavailableReason}`. La tienda lista las activas
  y no vencidas, también las agotadas (con `purchasable: false` y `SOLD_OUT`).
- `OrderResponse`: `{id, cohortId, offerId, offerName, itemType, quantity, price, status,
  idempotencyKey, itemId, createdAt}`. `status` es siempre `CONFIRMED`.
- Páginas hasta 100 (`mkt/controllers/StudentOrderController.java:83`, `mkt/models/CatalogListQuery.java:32`).
- *Cambia:* rutas en inglés plural, `cohortId` en vez de `courseId`, `camelCase` en vez de
  `snake_case`, 201 en vez de 202 al comprar, sin `/orders/{id}/cancel` ni `/orders/stream`.

### Errores (`ProblemType`, sección market)

| Tipo | Status | Cuándo |
|---|---|---|
| `offer-unavailable` | 409 | La oferta no se puede comprar. Lleva `reason`: `COHORT_NOT_ACTIVE`, `INACTIVE`, `EXPIRED`, `SOLD_OUT` |

`insufficient-funds` y `life-cap-reached` llegan de `economy` tal cual. Lo demás usa los
transversales: `VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (clave repetida con otra
oferta).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `market.templates.read` | administrador, gestor, docente | `market.template.read` (`reg:2939-2945`) |
| `market.offers.read` | administrador, gestor, docente (filtrado por papel) | `market.catalog-management.read` (`reg:2823-2829`) |
| `market.offers.write` | administrador, gestor, docente (filtrado por papel de escritura) | `market.offer.write` (`reg:2887-2893`) |
| `market.offers.manage-all` | administrador | el administrador sin asignación (`mkt/services/impl/CourseCatalogManageServiceImpl.java:89`, `StorefrontCatalogServiceImpl.java:71-72`) |
| `market.store.read` | administrador, gestor, alumno (filtrado: alumno validado) | `market.store.read` (`reg:2932-2938`) |
| `market.orders.purchase` | administrador, gestor, alumno (filtrado: alumno validado) | `market.order.purchase` (`reg:2902-2908`) |
| `market.orders.self` | alumno | `market.order.read` (`reg:2910-2916`) |

Se declaran con `PermissionGrants`.

### Entre módulos

`market.spi` no expone nada todavía.

Eventos (`market.spi.event`, después del commit):

| Evento | Cuándo | Datos |
|---|---|---|
| `PurchaseConfirmed` | Una compra queda confirmada | `organizationId`, `cohortId`, `studentId`, `orderId`, `offerId`, `itemType`, `price`, `occurredAt` |

Como el `PURCHASE_CONFIRMED` del viejo (`mkt/services/impl/PurchaseNoticeServiceImpl.java:55`).

No escucha eventos: el viejo escuchaba el archivo de la cohorte y el retiro de un alumno
(`mkt/listeners/CoursesEventHandler.java:50` y `:56`) solo para cancelar metas y subastas
(`:153-154`, `:228`), que no están en esta spec. Que la cohorte esté activa se pregunta al comprar.

Usa:

- `economy.spi.EconomyLedger` (`charge`, `deliverItem`, `creditPurchasedLives`) y sus tipos
  (`ItemKind`, `ChallengeScope`, `ConsumptionRule`), de `economy/T4`.
- `courses.spi.CohortDirectory` (estado de la cohorte) y `courses.spi.CohortMemberships` (papel y
  alumno validado).

### Datos (prefijo `market_`)

- `market_template` (global, `@GlobalEntity`): id, key `varchar(50)` único, item_type, name
  `varchar(150)`, description `varchar(500)`, default_price `int`, default_uses, default_duration_minutes,
  default_multiplier `numeric(4,2)`, default_challenge_scope, default_usable_in_exams,
  default_consumption_rule, default_lives_granted. Las cuatro filas del viejo, sembradas en la misma
  migración.
- `market_offer` (por organización): id, organization_id, cohort_id, template_key, item_type
  (`SHIELD`, `BOOST_XP`, `BOOST_COINS`, `LIFE`), name `varchar(50)`, description `varchar(500)`,
  price `int` `CHECK (price BETWEEN 1 AND 999999)`, total_stock `int` (nulo o 1 a 500),
  available_stock `int` `CHECK (available_stock >= 0 AND available_stock <= total_stock)`,
  units_sold `int` `CHECK (units_sold >= 0)`, active, expires_at, uses `int` (1 a 99),
  duration_minutes `int` (1 a 20.160), multiplier `numeric(4,2)` (1,10 a 10,00), challenge_scope,
  usable_in_exams, consumption_rule, lives_granted `int` (1 a 10), created_at, created_by,
  updated_at, updated_by. `CHECK` por tipo: la vida solo con `lives_granted`; el escudo con `uses`;
  el multiplicador con `multiplier` y o `uses` o `duration_minutes`.
- `market_order` (por organización): id, organization_id, cohort_id, student_id, offer_id,
  idempotency_key `varchar(100)`, offer_name `varchar(50)`, item_type, quantity `int`, price `int`,
  status (`CONFIRMED`), coin_entry_id, item_id (nulo para vidas), created_at. Único
  `(organization_id, student_id, idempotency_key)` con nombre fijo.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): el nombre se recorta y se cuenta en
caracteres, como `varchar(50)` en Postgres; la descripción igual con 500; la clave de idempotencia se
guarda tal cual llega (sin recortar: es un identificador) y se rechaza vacía o de más de 100. Cada
uno lleva su test en el largo máximo, también con caracteres de más de un byte.

## Qué se toca

| Parte | Cambio |
|---|---|
| `market` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Un tipo en la sección market |
| `db/migration/market` | Una migración con las tres tablas y las cuatro plantillas |
| `testsupport/PostgresTestConfiguration.java` | Registrar el oyente de prueba de `PurchaseConfirmed` |
| `docs/mapa-funcionalidades` | Ofertas y compra |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 5 | `OfertasIT`; `OfferRulesTest` (límites en el borde y la lista de lo permitido por tipo) |
| 6, 7, 14 | `CompraIT`, con `EconomyInvariants` de `economy` al final y un oyente de prueba de `PurchaseConfirmed` |
| 8, 11, 12, 13 | `CompraIT` (cada motivo; el saldo, el stock y las compras no cambian) |
| 9, 10 | `CompraConcurrenteIT`: dos hilos con un `CountDownLatch`, como `InscripcionIT.retirar_espera_al_archivo…` |
| 15 | `AislamientoMercadoIT` con dos organizaciones |

## Riesgos

- **Depende del `spi` de `economy`.** `market/T4` no puede empezar hasta `economy/T4`. Si el `spi`
  cambia, cambia la compra.
- **Orden de bloqueos.** Siempre la oferta antes que la cuenta. Si una spec futura (subastas, metas)
  bloquea primero la cuenta, se traba con la compra.
- **Los tests de carrera no son deterministas.** Un test que pasa porque los hilos no llegaron a
  cruzarse no prueba nada: el test tiene que forzar el cruce (un hilo toma el bloqueo y espera), como
  el de `courses`.
- **El front cambia de contrato**: 201 en vez de 202, sin SSE, sin cancelar, `camelCase`. Se adapta
  en la etapa 6.
- **El gestor deja de ver el detalle de cualquier oferta en la tienda.** El viejo se lo dejaba ver
  sin inscripción (`StorefrontCatalogServiceImpl.java:64-65`), pero no el listado (`:68-72`): acá
  la tienda entera pide alumno validado o administrador. El gestor con papel ve las ofertas por
  `/offers`.

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| La compra es una transacción y responde 201 con la compra confirmada; sin estados intermedios, sin cancelar y sin SSE | En un proceso no hay saga; los diez estados, la cancelación y el SSE existían para seguir la saga (`mkt/models/enums/OrderStatus.java:21-74`, `OrderCancellationServiceImpl.java:126-163`, `PurchaseOrderController.java:296-300`) | Conservar la orden en curso con 202 y SSE |
| Una compra que no pasa no deja fila; el motivo va en la respuesta | No hay nada que compensar ni que mostrar en un historial; el viejo guardaba la rechazada (`mkt-mig/V1__baseline.sql:116-120`) | Guardar compras rechazadas |
| Quedan fuera del núcleo: ventas, cofres, subastas, metas, aspectos del robot y créditos de IA | Cada una depende de otra spec (`economy-reservas`, `roadmap`, `ai`) o es lectura; ver `spec.md` | Migrar `market` entero en una spec |
| Las plantillas se siembran por migración, globales, sin endpoint de escritura | Como el viejo (`mkt-mig/V1__baseline.sql:48-77` y `:156-182`) | Plantillas por organización |
| `PAR-06` y `PAR-07` no se leen; el precio lo pone la oferta | Tampoco los leía el mercado viejo (`mkt/configs/ParameterCatalog.java:16-17`) | Precio de la vida y del equipamiento desde `administration` |
| La tienda la ven el alumno validado y el administrador; el gestor y el docente no, ni el detalle | Como el listado del viejo (`StorefrontCatalogServiceImpl.java:68-72`); una sola regla para listado y detalle (el viejo dejaba al gestor ver el detalle, `:64-65`) | Que el gestor vea el detalle sin inscripción |
| `market.orders.purchase` se da a administrador, gestor y alumno, pero comprar pide ser alumno validado | Como el viejo (`reg:2902-2908`, `PurchaseValidationServiceImpl.java:94-97`) | Darlo solo al alumno |
| Un campo que no es del tipo de la oferta se rechaza (400) | Un campo que nadie lee no se guarda (como la n.º 49) | Ignorarlo |
| Salen la duración de publicación con sus contadores y el ícono de la oferta; queda el vencimiento por fecha | Simplifica la oferta; el ícono lo elige el front por tipo | Conservarlos (`mkt-mig/V7__offer_publication_duration.sql:4-14`, `mkt-mig/V29__offer_icon.sql:4-8`) |
| Se publica `PurchaseConfirmed` aunque en esta ola nadie lo escuche | Como el viejo (`PurchaseNoticeServiceImpl.java:55`) y como la n.º 42; `notifications` lo va a necesitar | No publicar sin oyentes |
| Sin oyentes de `courses`: la cohorte activa se pregunta al comprar | El viejo escuchaba el archivo y el retiro solo para metas y subastas (`CoursesEventHandler.java:153-154`, `:228`) | Escucharlos ya, sin nada que hacer |
| Permisos nuevos `market.*` (siete) | El módulo nuevo es `market` y los nombres del viejo mezclaban `offer`, `catalog-management` y `store` para lo mismo (como la n.º 4) | Conservar los nombres viejos |
| Ids `uuid` generados por Hibernate | Como el resto del backend nuevo (n.º 6); el viejo usaba `bigint` de identidad (`mkt-mig/V1__baseline.sql:12`) | `bigint` de identidad |
| Publicar y editar en una cohorte que no está activa es 409 `conflict` con `reason: COHORT_NOT_ACTIVE` | La regla del viejo se copia entera (la tienda de una cohorte no activa no se cambia: `services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/CourseCatalogManageServiceImpl.java:319` al publicar y `:416` al editar); cambia solo el código de estado, para que sea el mismo que la compra en una cohorte no activa (criterio 11). `offer-unavailable` es de la compra (`ProblemType`) | 403 `course-market-disabled`, como el viejo (`services/market/src/main/java/ar/edu/utn/frc/tup/p4/exceptions/CourseMarketDisabledException.java:36`, `services/market/src/main/java/ar/edu/utn/frc/tup/p4/controllers/GlobalExceptionHandler.java:172-178`) |
| Ver las ofertas de una cohorte se puede en cualquier estado de la cohorte | Lo que se publicó en una cohorte archivada se sigue pudiendo consultar; solo la escritura pide la cohorte activa | Pedir la cohorte activa también para ver, como el viejo (`services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/CourseCatalogManageServiceImpl.java:200` en la lista y `:254` en el detalle) |
| La compra se guarda (la clave de idempotencia) antes de mirar el stock y el vencimiento, todo en la misma transacción | Un doble clic sobre la última unidad choca contra la clave y devuelve la compra en vez de ver la oferta agotada por su propio primer pedido; si después no hay stock, se deshace todo y no queda fila | Mirar el stock antes de guardar, como el viejo (reserva el stock en `services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/PurchaseOrderServiceImpl.java:384` y guarda la orden en `:409`) |
| Un campo entero del cuerpo (precio, stock, cargas, duración, vidas) solo acepta un entero: `349.99`, `350.0` o `"350"` es 400 | Como el viejo para el precio (`services/market/src/main/java/ar/edu/utn/frc/tup/p4/dtos/manage/CatalogOfferPublishDto.java:98`, `services/market/src/main/java/ar/edu/utn/frc/tup/p4/dtos/manage/StrictCoinPriceDeserializer.java:33-44`); la regla vale para toda la app, en `platform` (`JsonConfig`) | Dejar que Jackson trunque (publicaba 349 con 201) o un deserializador por campo, como el viejo |

## Huecos del plan

1. **`PAR-06` y `PAR-07` no los lee nadie**, ni en el viejo ni en el nuevo, aunque `administration`
   los ofrece (`docs/specs/administration/plan.md`, catálogo sembrado). O se borran del catálogo, o
   alguna spec los usa como precio por defecto de las plantillas.
2. **Las subastas y las metas necesitan `economy-reservas`**, que no está en ninguna ola del plan:
   `PLAN.md` §5 dice que `economy` sale de `accounting`, pero no que las reservas largas sigan
   existiendo sin saga.
3. **Los cofres dan XP**, que es de `roadmap` (ola C): `market-cofres` no se puede cerrar en la ola B.
4. **Los aspectos del robot los leen `practical` y `roadmap`** (`reg:1808`, `:2378`), de la ola C:
   cuando llegue `market-aspectos`, `market.spi` va a exponer una consulta.
5. **El panel de administración del front muestra ventas** (`frontend/app/src/app/core/config/api.config.ts:279-281`):
   hasta `market-ventas`, esa pantalla no tiene backend.
