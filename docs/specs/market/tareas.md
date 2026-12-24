# Tareas: ofertas y compra directa

Identificador para el gate: `market/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo.
T3 no espera a `economy`; T4 espera además a `economy/T4` (el `spi` de cobro y entrega).

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/market/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `market` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `OfferRules`: los límites de la spec y, por tipo, la lista de los campos de
  mecánica permitidos y obligatorios (lo que no está en la lista de ese tipo es inválido); completar
  con los valores de la plantilla lo que no viene; el nombre y la descripción recortados y contados
  en caracteres. `StockRules`: tomar una unidad, editar el total contra lo vendido.
- **Listo cuando:** `OfferRulesTest` y `StockRulesTest` en verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: nombre de 50 sí (también 50 en hangul) y 51 no;
  precio 1 y 999.999 sí, 0 y 1.000.000 no; stock 500 sí y 501 no; multiplicador 1,10 y 10,00 sí,
  1,09 y 10,01 no; vidas en un escudo no; duración y evaluaciones juntas no; stock 2 con 3 vendidas
  no y 5 sí (quedan 2).

- **Entregado** (opus-5.5-alto, 2026-12-21): `OfferRules`, `StockRules`, `PurchaseRules`, `Mechanics`,
  `MechanicsField`, `ItemType`, `UnavailableReason` en `market/domain/rules`.
  - Tests: `OfferRulesTest` (13) y `StockRulesTest` (3), más `PurchaseRulesTest` (2, la clave de
    idempotencia, que usa T4). Bordes: `el_nombre_se_recorta_y_cuenta_caracteres_hasta_50_tambien_en_hangul`
    (50 sí, también en hangul; 51 no), `el_precio_va_de_1_a_999999` (1 y 999.999 sí; 0 y 1.000.000 no),
    `el_stock_va_de_1_a_500_o_sin_limite` (500 sí, 501 no),
    `el_multiplicador_va_de_1_10_a_10_00_con_dos_decimales` (1,10 y 10,00 sí; 1,09 y 10,01 no),
    `un_campo_que_no_es_del_tipo_se_rechaza` (vidas en un escudo),
    `un_multiplicador_con_duracion_y_evaluaciones_a_la_vez_se_rechaza`,
    `con_3_vendidas_el_total_en_2_no_y_en_5_quedan_2`.
  - Roturas: vaciar la lista de campos permitidos por tipo → falla
    `OfferRulesTest.un_campo_que_no_es_del_tipo_se_rechaza`; dejar el total por debajo de lo vendido →
    falla `StockRulesTest.con_3_vendidas_el_total_en_2_no_y_en_5_quedan_2`.
  - Gate: verde, 124 s.

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/market/domain` (menos `domain/rules`), `market/infrastructure`,
  `db/migration/market`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, otros módulos
- **Qué hacer:** la migración con las tres tablas del plan, sus `CHECK` y únicos (el de la clave de
  idempotencia con nombre fijo) y las cuatro plantillas sembradas con los valores del viejo;
  entities `Template` (`@GlobalEntity`), `Offer` y `Order` (`@TenantId`); `Offer` sabe tomar una
  unidad y vender; los puertos, con la oferta por id y cohorte bloqueada (`PESSIMISTIC_WRITE`) y la
  compra por alumno y clave.
- **Listo cuando:** `OfferTest` en verde; la aplicación arranca sobre la base vacía; las reglas de
  arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; las tablas y las cuatro plantillas en la base local; rotura a
  propósito: dejar que `Offer` venda sin stock (falla `OfferTest`).

- **Entregado** (opus-5.5-alto, 2026-12-21): la migración `V202612192500__market_nucleo.sql` (tres tablas,
  `CHECK` por tipo, `market_offer_available_check` con disponible = total − vendido, único
  `market_order_idempotency_key`, las cuatro plantillas del viejo); `Template` (`@GlobalEntity`,
  `@Immutable`), `Offer`, `Order`; los puertos `Templates`, `Offers`, `Orders`, `RowLocks` y sus
  repositorios; `MarketRowLocking` bloquea con `PESSIMISTIC_WRITE` y relee con `refresh`.
  - Tests: `OfferTest` (9); la aplicación arranca sobre la base vacía (`AulaQuestApplicationIT` y la base
    local: 3 tablas, 4 plantillas, Flyway `202612192500` aplicada); las reglas de arquitectura, en verde.
  - Rotura: dejar que `Offer` venda sin stock → falla `OfferTest.agotada_no_vende`.
  - Cambios contra el plan: la columna es `template_key` (no `key`, palabra reservada en JPQL);
    `coin_entry_id` e `item_id` aceptan nulo porque la compra se guarda antes del cobro (la clave choca
    antes de cobrar) y se completan en la misma transacción.
  - Gate: verde, 122 s.

## T3 — Plantillas y ofertas

- **Depende de:** T1, T2
- **Puede tocar:** `backend/**/market/**` (menos `spi`), `platform/spi/error/ProblemType.java` (solo
  una sección market nueva), tests de `market`
- **No puede tocar:** otros módulos (`courses` se usa por su `spi`)
- **Qué hacer:** `MarketAccess` (permiso más papel, una sola clase), `MarketPermissions` y su
  `PermissionGrants`; el tipo `offer-unavailable`; `GET /templates` y los cuatro endpoints de
  `/offers` del plan.
- **Listo cuando:** criterios 1 a 5 (el 1 sin la tienda: llega en T4) y la parte de ofertas del 15 +
  gate en verde.
- **Evidencia:** resultado de `OfertasIT` y `MarketAccessTest` (la tabla "Quién puede qué" con los
  permisos reales de cada rol); con `curl` contra la app levantada en `local`: el docente de `demo`
  publica un escudo en su cohorte activa (201), lo edita, el alumno recibe 403 en `/templates`.

- **Entregado** (opus-5.5-alto, 2026-12-21): `MarketPermissions`, `MarketAccess`, `MarketPermissionGrants`,
  `MarketGuard`, `OfferService`, `OfferController`; `OFFER_UNAVAILABLE` en `ProblemType`.
  - Tests: criterio 1 sin la tienda →
    `OfertasIT.el_docente_publica_un_escudo_con_los_valores_de_la_plantilla`; 2 →
    `OfertasIT.los_limites_de_la_oferta_en_el_borde`; 3 →
    `OfertasIT.publican_y_editan_solo_el_papel_de_escritura_y_el_administrador` y `MarketAccessTest`; 4 →
    `OfertasIT.el_stock_no_queda_por_debajo_de_lo_vendido` y, con la carrera,
    `HoraDespuesDelBloqueoIT.una_edicion_del_stock_que_espera_una_venta_la_cuenta`; 5 →
    `OfertasIT.el_alumno_no_ve_las_plantillas_y_el_docente_ve_las_cuatro`; 15, la parte de ofertas →
    `AislamientoMercadoIT.las_ofertas_de_otra_organizacion_no_se_ven_ni_se_editan_ni_se_publican`. La hora
    después del bloqueo:
    `HoraDespuesDelBloqueoIT.una_edicion_que_espera_la_oferta_mientras_pasa_su_vencimiento_no_lo_acepta` y
    `el_bloqueo_relee_la_oferta_aunque_ya_este_cargada`.
  - Roturas: bloquear sin releer → falla `el_bloqueo_relee_la_oferta_aunque_ya_este_cargada`; tomar la
    hora antes del bloqueo → falla
    `una_edicion_que_espera_la_oferta_mientras_pasa_su_vencimiento_no_lo_acepta`; editar sin pedir la
    cohorte activa → falla
    `OfertasIT.en_una_cohorte_archivada_no_se_publica_ni_se_edita_pero_se_ven_las_ofertas`; dar escritura
    al papel de solo lectura → falla
    `OfertasIT.publican_y_editan_solo_el_papel_de_escritura_y_el_administrador`.
  - Con `curl` contra `demo`: el alumno recibe 403 en `/templates`; el docente ve las 4, publica un escudo
    (201, `uses: 2`, `PRACTICAL_ONLY`) y lo edita (200); vidas en un escudo, 400; el gestor sin papel, 403.
  - Cambios contra el plan: publicar y editar en una cohorte que no está activa es 409
    `conflict` con `reason: COHORT_NOT_ACTIVE` (el viejo respondía 403 `course-market-disabled`; esta línea
    decía `offer-unavailable`, corregido después de la revisión); ver las
    ofertas se puede en cualquier estado. El tope de vidas por curso del viejo
    (`requireLivesWithinCourseCap`) no está: la spec no lo pide (queda anotado en el informe de cierre).
  - Gate: verde, 128 s.

## T4 — Tienda y compra

- **Depende de:** T3, `economy/T4`
- **Puede tocar:** `backend/**/market/**`, `testsupport/PostgresTestConfiguration.java` (solo para
  registrar el oyente de prueba de `PurchaseConfirmed`), tests de `market`
- **No puede tocar:** otros módulos (`economy` y `courses` se usan por su `spi`), `ProblemType`
- **Qué hacer:** `/store`, `/orders` y `/orders/me` del plan; `PurchaseService` con el orden fijo del
  plan (clave, cohorte y papel, oferta bloqueada, cobro, entrega, stock y compra) en una
  transacción; la clave repetida a la vez se resuelve atrapando solo su restricción; el evento
  `PurchaseConfirmed` y el `package-info` de `market.spi.event`.
- **Listo cuando:** criterios 1 (la tienda), 6 a 14 y 15 completo + gate en verde.
- **Evidencia:** resultado de `CompraIT`, `CompraConcurrenteIT` y `AislamientoMercadoIT`;
  `EconomyInvariants` pasa al final de cada uno; la salida de las dos carreras (el último del stock y
  el mismo alumno con dos claves). Roturas a propósito: comprar sin bloquear la oferta (la carrera
  del último vende dos), y entregar antes de cobrar sin transacción común (el criterio 12 deja el
  cobro hecho).

- **Entregado** (opus-5.5-alto, 2026-12-21): `StoreService`, `PurchaseService`, `StoreController`,
  `PurchaseConfirmed` y el `package-info` de `market.spi.event`; el oyente de prueba en
  `PostgresTestConfiguration` (`CompraIT` pasó a `public` para eso, como `EconomiaSpiIT`).
  - Tests: 1, la tienda → `CompraIT.la_oferta_publicada_aparece_en_la_tienda_del_alumno`; 6 →
    `CompraIT.el_alumno_compra_un_escudo_y_queda_todo_en_su_lugar` (con `PurchaseConfirmed`); 7 →
    `CompraIT.la_misma_clave_devuelve_la_misma_compra_sin_cobrar_otra_vez_y_con_otra_oferta_es_409`,
    `CompraIT.la_clave_de_100_caracteres_entra_y_la_de_101_no` y, a la vez,
    `CompraConcurrenteIT.la_misma_clave_a_la_vez_compra_una_sola_vez`,
    `la_misma_clave_a_la_vez_sobre_la_ultima_unidad_devuelve_la_compra` y
    `la_misma_clave_a_la_vez_con_otra_oferta_es_409_y_cobra_una_sola_vez`; 8 →
    `CompraIT.sin_saldo_no_compra_y_no_cambia_nada`; 9 →
    `CompraConcurrenteIT.dos_alumnos_compran_la_ultima_unidad_a_la_vez_y_solo_uno_se_la_lleva`; 10 →
    `CompraConcurrenteIT.el_mismo_alumno_compra_dos_ofertas_a_la_vez_sin_saldo_para_las_dos_y_el_saldo_nunca_es_negativo`;
    11 → `CompraIT.desactivada_vencida_agotada_o_de_otra_cohorte_no_se_compra`,
    `CompraIT.en_una_cohorte_archivada_no_se_compra_aunque_la_cuenta_siga_abierta` y, con la carrera,
    `HoraDespuesDelBloqueoIT.una_compra_que_espera_la_oferta_mientras_vence_no_la_vende`,
    `una_compra_que_espera_la_cohorte_mientras_vence_la_oferta_no_la_vende`,
    `una_compra_que_espera_la_cuenta_mientras_vence_la_oferta_no_cobra` y
    `una_compra_que_espera_la_cohorte_mientras_se_archiva_no_vende`; 12 →
    `CompraIT.con_las_vidas_al_maximo_no_compra_una_vida_y_no_se_le_cobra`; 13 →
    `CompraIT.solo_compra_el_alumno_validado_y_la_tienda_no_la_ven_docente_ni_gestor` (también el
    retirado con la cuenta reabierta a mano: un evento perdido no deja comprar); 14 →
    `CompraIT.el_alumno_ve_solo_sus_compras_de_la_mas_nueva_a_la_mas_vieja`; 15 → los dos tests de
    `AislamientoMercadoIT`. `EconomyInvariants.assertHold` al final de cada test que compra.
  - Las dos carreras: el último del stock → `[201, 409 SOLD_OUT]`, 0 disponibles, un cobro; el mismo
    alumno con dos claves y 400 monedas → `[201, 409 insufficient-funds]`, saldo 50 y ningún
    `balance_after` negativo. Las dos con los pedidos trabados de verdad en la fila (`pg_stat_activity`).
  - Roturas: comprar sin bloquear la oferta → falla `dos_alumnos_compran_la_ultima_unidad...` (los
    pedidos ya no esperan la oferta; esperando donde sí se traban, responde `[201, 201]`: vende dos); el
    cobro en su propia transacción → falla `con_las_vidas_al_maximo_no_compra_una_vida_y_no_se_le_cobra`
    (el saldo queda en 0: el cobro hecho); no volver a tomar la hora después del cobro → falla
    `una_compra_que_espera_la_cuenta_mientras_vence_la_oferta_no_cobra`; no atrapar la restricción de la
    clave → fallan `la_misma_clave_a_la_vez_compra_una_sola_vez` y `..._sobre_la_ultima_unidad_...`;
    mirar el stock antes de guardar la compra → falla `..._sobre_la_ultima_unidad_...`; sin el evento →
    falla el criterio 6; sin comprobar que la oferta es de la cohorte → falla el 11 (otra cohorte, 201);
    sin comprobar el alumno validado, ni antes ni después del bloqueo → falla el 13; las compras al revés →
    falla el 14. El criterio 10 no tiene rotura en `market`: lo cuida el bloqueo de la cuenta en
    `economy`.
  - Lo que encontró un test nuevo: con la cohorte archivada mientras la compra esperaba su fila, la
    respuesta era 403 y no 409 `COHORT_NOT_ACTIVE`. El motivo se leía con `CohortDirectory.find`, que
    devuelve la cohorte que el guardia ya había cargado en la transacción, con el estado de antes de
    esperar. Ahora se decide con `isValidatedStudent`, que consulta la base.
  - Cambios contra el plan: la compra se guarda antes de mirar el stock y el vencimiento (dentro del
    mismo bloqueo). Así un doble clic sobre la última unidad choca contra la clave y devuelve 200, en vez
    de ver la oferta agotada por su propio primer pedido.
  - Gate: verde, 140 s.

## T5 — Mapa, prueba en local y cierre

- **Depende de:** T4
- **Puede tocar:** `docs/mapa-funcionalidades`; `backend/**/market/**` y tests de `market`, solo para
  corregir lo que encuentre la prueba en local, con el test que lo atrapa
- **No puede tocar:** otros módulos
- **Qué hacer:** las entradas del mapa (`ofertas.md`, `compra.md`) y sus filas en el `README`; el
  recorrido completo contra la app levantada en `local`.
- **Listo cuando:** el recorrido sale como dice la evidencia + gate en verde con el backend completo.
- **Evidencia:** con `curl` contra `demo`: el docente da 500 monedas al alumno (`economy`), publica un
  escudo de 350 con stock 1 y una poción de vida; el alumno ve la tienda, compra el escudo (201), lo
  repite con la misma clave (200, el saldo sigue en 150), otro intento da 409 `SOLD_OUT`; compra la
  poción con las vidas al máximo (409 `life-cap-reached`, el saldo sigue en 150); ve el escudo en su
  inventario y sus compras en `/orders/me`; el docente recibe 403 en la tienda. Tiempo del gate.

- **Entregado** (opus-5.5-alto, 2026-12-21): `ofertas.md`, `compra.md` y sus filas en el `README` del
  mapa; `inventario.md` ya no dice que falta `market`.
  - Con `curl` contra `demo` (cohorte activa del docente; el alumno, inscripto con el código y aprobado):
    el docente da 500 (201); publica un escudo de 350 con stock 1 y una poción de 100 (201 y 201); el
    alumno ve las dos en la tienda; compra el escudo (201); la misma clave, 200 con la misma compra y el
    saldo en 150; otra clave, 409 `offer-unavailable` `SOLD_OUT`; la poción con 3 de 3 vidas, 409
    `life-cap-reached` y el saldo en 150; el escudo `AVAILABLE` con 2 cargas en su inventario y la compra
    en `/orders/me`; docente y gestor, 403 en la tienda; el administrador, 200. En la base: la oferta con
    0 disponibles y 1 vendida, una sola compra `CONFIRMED` con cobro e ítem, y los asientos
    `MANUAL_GRANT_CREDIT` 500 y `PURCHASE_DEBIT` −350.
  - La poción vale 100 para que el saldo que queda (150) la cubra: el cobro va antes que la entrega, y
    con una poción más cara el rechazo sería `insufficient-funds`.
  - Ningún arreglo de código salió de la prueba en local.
  - Gate: verde con el backend completo, 137 s (el paso "backend completo", 128 s).

## Después de la revisión de `market` (2026-12-21)

- **H1, precio y enteros con decimales** (`valor-cambiado-sin-avisar`, segunda vez: va como regla).
  `platform/infrastructure/json/JsonConfig`: un campo entero de un cuerpo JSON solo acepta un entero, en
  toda la app; `349.99`, `350.0`, `1e2` o `"350"` donde va un entero es 400 `validation-error` y no se
  trunca (n.º 181 de `PLAN.md` §11). Tests: `platform.infrastructure.json.EnterosEstrictosIT` (el
  `JsonMapper` de la app con un DTO de prueba: `Integer`, `int` y `Long`; los decimales siguen entrando
  en `BigDecimal`) y `OfertasIT.un_entero_con_decimales_es_400_y_no_se_trunca` (precio, stock, cargas y
  vidas al publicar; precio y stock al editar, y la oferta queda como estaba). Los dos fallaban antes
  del arreglo (201 con 349; los ocho casos de `platform` se leían). Con el arreglo corrieron todos los
  tests del backend: ninguno dependía de la coerción.
- **H2, `conflict` y no `offer-unavailable`** (`comentario-que-miente`): la spec no le da a publicar en
  una cohorte no activa el tipo `offer-unavailable` (es de la compra, criterio 11, y `ProblemType` lo
  documenta así); el código responde `conflict` con `reason: COHORT_NOT_ACTIVE`. Se corrigieron el mapa
  (`ofertas.md`) y la evidencia de T3. El test que lo fija ya existía:
  `OfertasIT.en_una_cohorte_archivada_no_se_publica_ni_se_edita_pero_se_ven_las_ofertas`.
- **H3, poción con más vidas que el máximo:** no se tocó; lo decide el dueño.
- **H4, diferencias con el viejo sin anotar:** en `plan.md` ("Decisiones para `PLAN.md` §11") y en
  `PLAN.md` §11 n.º 178 a 180, con archivo y línea del viejo y el test de cada una.
- **Lo que encontró el autor solo en T4** (la cohorte archivada mientras la compra esperaba: 403 en vez de
  409) quedó anotado en `docs/fallos.md`.
- **Contra la app (`local`, `demo`):** publicar con `price: 349.99`, con `totalStock: 10.9` y con
  `price: "350"`: 400 `validation-error` las tres, y la cantidad de ofertas de la cohorte no cambió (25 y
  25). Publicar en una cohorte archivada: 409 `conflict` con `reason: COHORT_NOT_ACTIVE`.

## Después de la revisión de `community` (2026-12-21)

- **B1, un enum por su número** (`valor-cambiado-sin-avisar`, tercera vez; también `regla-con-huecos`): la
  regla de `JsonConfig` solo cerraba los enteros, y `0` o `"0"` donde va un enum se leía como la posición
  del valor (`"operation": 0` era un crédito en `economy`). En el mismo punto:
  `EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS`, y el número es 400 (`PLAN.md` §11 n.º 182). Test:
  `EnterosEstrictosIT.un_enum_se_lee_por_su_nombre_y_no_por_su_numero` (`0`, `1`, `"0"`, `"1"`; los cuatro
  fallaban antes del arreglo; `-1` y `0.0` ya eran ilegibles de fábrica y no se sumaron).
- **El caso positivo de `EnterosEstrictosIT`** no falla con el arreglo deshecho, y no puede: la regla solo
  saca entradas, y sin ella todo lo que el caso lee se sigue leyendo. Se cambió para que sí muerda lo que
  puede salir mal de ese lado, que la regla se pase de largo: ahora también lee un entero en un campo
  decimal (`un_entero_se_lee_igual_y_un_campo_decimal_sigue_aceptando_decimales_y_enteros`). Con la regla
  aplicada también a los decimales (`LogicalType.Float`, entero → falla) el caso falla
  (`InvalidFormatException`); se volvió `JsonConfig` a como estaba.

## T6 — No vender lo que no tiene efecto

- **Depende de:** T4. Aprobada por el dueño el 2026-12-24 (lista permitida; los tests venden los cuatro)
- **Puede tocar:** `backend/**/market/**`, tests nuevos, `e2e/tests/tienda.spec.ts`, `docs/specs/market`,
  mapa (`ofertas.md`, `compra.md`), `PLAN.md` §11
- **No puede tocar:** los demás módulos; los tests de Java que ya existían
- **Qué hacer:** `SellableItems` decide con `SellableTypes`, para publicar, editar, tienda y compra. Sin
  migración ni cambios de datos.
- **Listo cuando:** criterios 16 a 19 + gate en verde + Playwright.
- **Evidencia** (cada rotura probada y restaurada):

| Criterio | Test | Rotura | Estado |
|---|---|---|---|
| 16 | `SellableItemsTest`; `SinEfectoIT.solo_se_publica_la_pocion`; `tienda.spec.ts` | la lista de producción con los cuatro; publicar sin mirar | comprobado |
| 17 | `SinEfectoIT.una_oferta_vieja_...` | editar sin mirar | comprobado |
| 18 | `SinEfectoIT.una_oferta_vieja_...` | la lista de la tienda, el detalle y la compra sin filtrar | comprobado |
| 19 | `SinEfectoIT.lo_ya_comprado_queda_...` | ninguna propia: fija que la compra repetida no pasa por la lista | comprobado |
