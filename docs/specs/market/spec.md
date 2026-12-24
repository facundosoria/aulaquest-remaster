# Market: ofertas y compra directa

Primera spec de `market` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: el docente
arma la tienda de su cohorte a partir de plantillas, y el alumno compra con sus monedas un escudo,
un multiplicador o vidas. Sale de `services/market`, que es demasiado grande para una sola spec: las
siguientes están al final de "Fuera de alcance".

Rutas del sistema viejo: `mkt/` es `services/market/src/main/java/ar/edu/utn/frc/tup/p4/`,
`mkt-mig/` es `services/market/src/main/resources/db/migration/`, `mkt-props` es
`services/market/src/main/resources/application.properties` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/market` es la tienda, pero también subastas, cofres, compras
colectivas, aspectos del robot, créditos de IA, reportes de ventas y las tablas archivadas de un
casino sin código (`mkt-mig/V57__archive_casino_tables.sql:4-5`). Son 841 archivos y 99.755 líneas
de producción. Una compra es una saga con `accounting`: la orden pasa por diez estados
(`mkt/models/enums/OrderStatus.java:21-74`), pide una reserva de monedas por Kafka o HTTP
(`mkt/services/impl/OrderHoldServiceImpl.java:173-274`), espera que el ítem se acredite, confirma la
reserva y, si algo falla, compensa con trabajos programados
(`mkt/services/impl/PurchaseRollbackServiceImpl.java:94-156`). Por eso la API responde 202 y el
alumno sigue la orden por SSE (`mkt/controllers/PurchaseOrderController.java:213` y `:296-300`).
Además trae 20 clases `Mock*` en producción, con `mock` como valor por defecto del transporte y del
cliente de contabilidad (`mkt-props:80` y `:122`).

El backend nuevo no tiene tienda. Las monedas de `economy` no tienen en qué gastarse.

## Qué se quiere lograr

- El docente de una cohorte ve las plantillas de la plataforma y publica ofertas en la tienda de su
  cohorte: nombre, descripción, precio, stock opcional, vencimiento opcional y la mecánica del ítem.
  Las edita, las desactiva y las vuelve a activar.
- El alumno validado de la cohorte ve la tienda y compra una oferta. La compra se resuelve en el
  momento: o queda confirmada, con las monedas descontadas, el stock actualizado y el ítem en su
  inventario (o las vidas sumadas), o no pasa nada y recibe el motivo.
- El alumno ve sus compras.
- Un doble clic no compra dos veces.

## Fuera de alcance

Specs siguientes de `market`, en este orden sugerido:

1. `market-ventas`: resumen e historial de ventas de una cohorte y de la organización
   (`mkt/controllers/CourseSalesSummaryController.java:120-123`,
   `mkt/controllers/CourseSalesHistoryController.java:126-129`,
   `mkt/controllers/PlatformSalesSummaryController.java:106-109`) y el resumen del catálogo
   (`mkt/controllers/CourseCatalogSummaryController.java:116-120`).
2. `market-cofres`: cofres con premios por rareza y sorteo
   (`mkt/controllers/CourseChestManageController.java:208-596`,
   `mkt/controllers/CourseChestStudentController.java:181-318`). Los premios en XP necesitan
   `roadmap` (ola C).
3. `market-subastas` y `market-metas` (compras colectivas), juntas con `economy-reservas`: las dos
   reservan monedas durante días (`mkt/services/impl/AuctionBidServiceImpl.java:57`,
   `mkt/services/impl/GoalContributionServiceImpl.java:66`).
4. `market-aspectos`: aspectos del robot (apagados en producción, `services/market/src/main/resources/application-prod.properties:65`),
   que leen `practical` y `roadmap` (`reg:1808`, `:2378`).

Van a otros módulos: los créditos de IA (`ai`, ola C; apagados por defecto, `mkt-props:410-412`).

Desaparecen:

- **La saga**: reservas, confirmaciones, reintentos, plazos, reconciliación de reservas y
  compensaciones (`mkt/job/HoldRequestTimeoutJob.java`, `mkt/job/ConfirmationDeadlineJob.java`,
  `mkt/job/BankHoldReconciliationJob.java`). Con eso se van los estados intermedios de la orden,
  **cancelar una orden en curso** (`mkt/services/impl/OrderCancellationServiceImpl.java:126-163`) y
  **seguirla por SSE** (`mkt/controllers/PurchaseOrderController.java:296-300`): no hay orden en curso.
- Los mocks, el controller de banco simulado y la guarda de perfiles
  (`mkt/controllers/DevMockBankController.java:58-61`, `mkt/configs/ProfileEnvironmentGuard.java:63-68`).
- Kafka, outbox, eventos procesados, el diagnóstico del gateway y de JWKS
  (`mkt/controllers/GatewayDiagnosticsController.java:55-93`, `mkt/controllers/JwksStatusController.java:56-57`).
- Las ofertas de demostración y `/api/market/dev/**`.
- El casino (solo tablas archivadas).
- El permiso `market.offer-status.write` y `market.assigned-market.read`: están en el registro
  (`reg:2778`, `:2873`) pero no en el código (`mkt/configs/MarketPermissions.java:127-131`).

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Plantilla**

- Las plantillas son de la plataforma, no de una organización (`mkt-mig/V1__baseline.sql:48-77`, sin
  organización y con `template_id` único). Vienen sembradas, sin endpoint para crearlas. Las cuatro
  del núcleo son las del viejo (`mkt-mig/V1__baseline.sql:156-182`): `tpl-shield-base` (escudo, 350,
  2 cargas, solo prácticos), `tpl-boost-xp` (multiplicador de XP, 400, ×1,50 por 120 minutos),
  `tpl-boost-coins` (multiplicador de monedas, 300, ×2,00 por 3 evaluaciones, se consume solo si
  aprueba) y `tpl-life-potion` (vida, 500, 1 vida).

**Oferta**

- Es de una cohorte y sale de una plantilla: copia su tipo y sus valores, que el docente puede
  cambiar (`mkt/entities/CourseCatalogOfferEntity.java:113-327`). El tipo y la plantilla no cambian
  después.
- Nombre obligatorio de hasta 50 caracteres (`mkt/dtos/manage/CatalogOfferPublishDto.java:77`,
  `mkt/models/CatalogOfferLimits.java:12`); descripción de hasta 500 (`CatalogOfferPublishDto.java:86`);
  precio entero de 1 a 999.999 monedas (`CatalogOfferPublishDto.java:95-97`).
- Stock: sin límite, o de 1 a 500 unidades (`CatalogOfferPublishDto.java:107`). Al editarlo, el
  total no puede quedar por debajo de lo vendido, y lo disponible es el total menos lo vendido
  (`mkt/services/impl/CatalogOfferRules.java:104-111`).
- Mecánica, según el tipo (`mkt/models/CatalogOfferLimits.java:17-37`,
  `mkt/dtos/manage/OfferConfigurationRequestDto.java:58-60`):
  - **escudo**: cargas de 1 a 99, en qué desafíos vale (todos, solo teóricos o solo prácticos) y si
    vale en exámenes;
  - **multiplicador de XP o de monedas**: multiplicador de 1,10 a 10,00 con dos decimales, y o bien
    una duración de 1 a 20.160 minutos o bien una cantidad de evaluaciones de 1 a 99; en qué
    desafíos vale, si vale en exámenes y si se consume siempre o solo al aprobar;
  - **vida**: de 1 a 10 vidas por compra.
  - *Cambia:* un campo que no es del tipo (vidas en un escudo) se rechaza (400) en vez de ignorarse.
- Vencimiento opcional: una fecha futura; pasada esa fecha la oferta no se compra.
- Se activa y se desactiva. No se borra.
- *Cambia:* sale la duración de publicación con sus contadores (`mkt-mig/V7__offer_publication_duration.sql:4-14`)
  y el ícono (`mkt-mig/V29__offer_icon.sql:4-8`): queda el vencimiento por fecha, y el dibujo lo
  elige el front por tipo.
- Los precios los pone la oferta, como en el viejo. `PAR-06` (precio de una vida) y `PAR-07`
  (precio de equipamiento) no los lee el mercado nuevo, como tampoco el viejo: `services/market` y
  `services/accounting` no los nombran, y en `services/backoffice` solo se siembran y se validan
  (`services/backoffice/src/main/resources/db/migration/V24__global_parameter_skillhub_alignment.sql:28`,
  `services/backoffice/src/main/java/ar/edu/utn/frc/tup/p4/administration/services/impl/CatalogAmountRules.java:7`).
  El mercado viejo declaraba que no leía ningún parámetro (`mkt/configs/ParameterCatalog.java:16-17`)
  y solo pedía `PAR-12` para el tope de vidas (`mkt/services/impl/PurchaseOrderServiceImpl.java:275-295`).

**Compra directa**

- La pide el alumno con la oferta y una **clave de idempotencia** obligatoria de hasta 100
  caracteres (`mkt/dtos/order/PurchaseOrderRequestDto.java:28-47`). La misma clave del mismo alumno
  devuelve la misma compra; con otra oferta, 409 (`mkt/services/impl/PurchaseIdempotencyServiceImpl.java:47-65`;
  único por organización, alumno y clave, `mkt-mig/V31__organization_isolation.sql:35-37`).
- Se compra una unidad por pedido; una oferta de vidas suma las vidas que dice
  (`mkt/services/impl/PurchaseOrderServiceImpl.java:397`).
- Se controla, en este orden: que la cohorte esté activa
  (`mkt/services/impl/CourseMarketAvailabilityServiceImpl.java:36-44`), que quien compra sea alumno
  validado de la cohorte (`mkt/services/impl/PurchaseValidationServiceImpl.java:94-97`), que la oferta
  sea de la cohorte, esté activa, no esté vencida y tenga stock
  (`PurchaseOrderServiceImpl.java:362-384`), que las vidas compradas entren hasta el máximo
  (`PurchaseValidationServiceImpl.java:137-142`) y que alcance el saldo.
- El precio queda guardado en la compra, aunque la oferta cambie después
  (`mkt-mig/V1__baseline.sql:91`).
- El stock baja en uno y las unidades vendidas suben en uno
  (`mkt/repositories/CourseCatalogOfferRepository.java:180-183` y `:236-239`).
- *Cambia:* la compra es **una transacción**: se bloquea la oferta, se cobra por
  `economy.spi.EconomyLedger`, se entrega (ítem al inventario o vidas a la cuenta) y se guarda la
  compra confirmada. Si algo falla, no queda nada: ni cobro, ni stock tomado, ni compra. La
  respuesta es 201 con la compra confirmada (el viejo respondía 202 con la orden en curso).
- *Cambia:* una compra que no pasa no deja fila. El viejo guardaba la orden rechazada con su motivo
  (`mkt-mig/V1__baseline.sql:116-120`); ahora el motivo va en la respuesta.

**Quién puede qué** (del catálogo viejo, `reg:2778-2952`; papel = asignación en la cohorte, de
`courses.spi.CohortMemberships`)

En el viejo, el administrador manejaba la tienda de cualquier cohorte de su organización sin
asignación (`mkt/services/impl/CourseCatalogManageServiceImpl.java:89` y `:601-604`); el docente y
el gestor necesitaban papel en la cohorte, con escritura para cambiar (`mkt/services/impl/CourseMembershipServiceImpl.java:107-119`,
`mkt/services/impl/ProfessorCohortRule.java:32-38`). La tienda del alumno la veían el administrador
sin inscripción y los demás solo inscriptos (`mkt/services/impl/StorefrontCatalogServiceImpl.java:65-72`).
Comprar pedía la inscripción aunque el permiso lo tuvieran también el administrador y el gestor
(`reg:2902-2908`, `PurchaseValidationServiceImpl.java:94-97`).

| Acción | Quién |
|---|---|
| Ver las plantillas | administrador, gestor, docente (`reg:2939-2945`) |
| Ver las ofertas de una cohorte (con las inactivas) | cualquier papel en la cohorte, también solo lectura; o administrador, en cualquiera (`reg:2823-2829`) |
| Publicar y editar ofertas | papel de gestor o docente en la cohorte; o administrador, en cualquiera (`reg:2887-2893`) |
| Ver la tienda de una cohorte | alumno validado de la cohorte; o administrador, en cualquiera (`reg:2932-2938`, `StorefrontCatalogServiceImpl.java:71-72`) |
| Comprar | alumno validado de la cohorte (`reg:2902-2908`, `PurchaseValidationServiceImpl.java:94-97`) |
| Ver las compras propias | alumno (`reg:2910-2916`) |

## Criterios de aceptación

Desde T6 solo se venden los ítems que tienen efecto, hoy las vidas (criterios 16 a 19). Los criterios 1 y 6
usan un escudo como ejemplo: valen para cuando el escudo entre en esa lista, y sus tests la registran completa.

**Ofertas**

1. Dado un docente con papel en una cohorte activa, cuando publica una oferta desde
   `tpl-shield-base` con nombre y precio, entonces recibe 201 con el tipo escudo y las 2 cargas de la
   plantilla, y la oferta aparece en la tienda del alumno de esa cohorte.
2. Dado un nombre de 51 caracteres, un precio de 0 o de 1.000.000, un stock de 501, un multiplicador
   de 1,09 o de 10,01, un multiplicador con duración y evaluaciones a la vez, vidas en un escudo, una
   plantilla que no existe o un vencimiento en el pasado, entonces recibe 400. Con un nombre de 50
   caracteres (también en hangul), un precio de 999.999 y un stock de 500, pasa.
3. Dado un docente de solo lectura, un docente sin papel, un gestor sin papel o un alumno, cuando
   intentan publicar o editar una oferta, entonces reciben 403; el de solo lectura ve la lista. El
   administrador sin papel publica.
4. Dada una oferta con 10 de stock y 3 vendidas, cuando el docente pone el stock en 2, entonces
   recibe 400; con 5, queda con 2 disponibles.
5. Dado un alumno, cuando pide las plantillas, entonces recibe 403.

**Compra**

6. Dado un alumno validado con 500 monedas y una oferta de escudo de 350 con 10 de stock, cuando la
   compra, entonces recibe 201 con la compra confirmada al precio de 350; su saldo es 150 con un
   asiento `PURCHASE_DEBIT` de -350; el escudo está en su inventario con 2 cargas; la oferta queda con
   9 disponibles y 1 vendida; y se publica `PurchaseConfirmed`.
7. Dada la misma compra repetida con la misma clave, entonces recibe 200 con la misma compra y no hay
   un segundo cobro ni cambia el stock. La misma clave con otra oferta, 409.
8. Dado un alumno con 100 monedas, cuando compra la oferta de 350, entonces recibe 409
   `insufficient-funds`, y no cambian su saldo, el stock ni sus compras.
9. Dada una oferta con 1 de stock y dos alumnos con saldo que la compran a la vez, entonces uno recibe
   201 y el otro 409 `offer-unavailable` con `SOLD_OUT`; queda 0 disponible y hay un solo cobro.
10. Dado un alumno con 400 monedas que compra a la vez dos ofertas de 350 con claves distintas,
    entonces una pasa y la otra recibe 409 `insufficient-funds`; su saldo queda en 50 y nunca fue
    negativo.
11. Dada una oferta desactivada, vencida o agotada, o una cohorte que ya no está activa, entonces el
    alumno recibe 409 `offer-unavailable` con `INACTIVE`, `EXPIRED`, `SOLD_OUT` o
    `COHORT_NOT_ACTIVE`; con una oferta de otra cohorte, 404.
12. Dada una organización con `PAR-12` en `{initial_lives: 2, max_lives: 3}` y un alumno con 2 de 3
    vidas, cuando compra una poción de 1 vida, entonces recibe 201 y tiene 3 vidas; cuando compra
    otra, recibe 409 `life-cap-reached` y no se le cobra ni baja el stock (el cobro va antes que la
    entrega: el rechazo deshace el cobro).
13. Dado alguien que no es alumno validado de la cohorte (pendiente, retirado, docente, gestor),
    cuando intenta comprar, entonces recibe 403; el docente y el gestor reciben 403 también en la
    tienda, y el administrador la ve.
14. Dado un alumno, cuando pide sus compras, entonces ve solo las suyas, de la más nueva a la más
    vieja; la compra de otro alumno por id responde 404.

**Aislamiento**

15. Dadas dos organizaciones, cuando una pide, edita o compra una oferta de la otra, o pide una compra
    de la otra, entonces recibe 404.

**Tipos sin efecto** (`T6`; `PLAN.md` §11 n.º 588, 589 y 676 a 679)

Nada consume todavía un escudo ni un multiplicador, así que la lista de lo que se vende es solo `LIFE`.

16. Sin otra lista, solo se vende `LIFE`: publicar un escudo o un multiplicador, activo o no, es 409
    `conflict` con `reason: NO_EFFECT_YET`. Plantillas y ofertas dicen `sellable`.
17. Una oferta ya publicada de un tipo que no se vende solo admite quedar desactivada: editarla
    activa o reactivarla es 409 `conflict`.
18. Esa oferta no sale en la tienda (su detalle es 404) y comprarla es 409 `offer-unavailable` con
    `NO_EFFECT_YET`, sin cobro, sin venta y sin ítem.
19. Lo ya comprado queda: el ítem sigue en el inventario, la compra en la lista y repetir el pedido con
    su clave devuelve la misma compra.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
