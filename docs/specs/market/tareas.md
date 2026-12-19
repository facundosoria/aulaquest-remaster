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
