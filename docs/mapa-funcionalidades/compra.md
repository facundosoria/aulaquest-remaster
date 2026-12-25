# Tienda y compra directa

El alumno ve la tienda de su cohorte y compra una unidad de una oferta con sus monedas: en un solo
paso se le cobra, se le entrega el ítem (o se le suman las vidas) y baja el stock, o no pasa nada.

## Partes

- Tienda: `GET /api/v1/market/cohorts/{cohortId}/store` (página) → ofertas activas y sin vencer de un
  tipo que se vende (hoy solo `LIFE`; comprar otra es 409 `offer-unavailable` / `NO_EFFECT_YET`),
  `{id, itemType, name, description, price, availableStock, expiresAt, ...mecánica, purchasable,
  unavailableReason}`. Una agotada se lista con `purchasable: false` y `SOLD_OUT`; en una cohorte
  que no está activa, todas salen con `COHORT_NOT_ACTIVE`. `GET .../store/{offerId}` da una.
- Comprar: `POST /api/v1/market/cohorts/{cohortId}/orders` con `{offerId, idempotencyKey}` (la clave
  la genera quien llama, hasta 100 caracteres). 201 con la compra `{id, cohortId, offerId,
  offerName, itemType, quantity: 1, price, status: CONFIRMED, idempotencyKey, itemId, createdAt}`.
  La misma clave con la misma oferta devuelve la misma compra con 200, sin cobrar de nuevo; con otra
  oferta, 409 `conflict`.
- Rechazos: 409 `offer-unavailable` con `reason` `INACTIVE`, `EXPIRED`, `SOLD_OUT` o
  `COHORT_NOT_ACTIVE`; 409 `insufficient-funds` (de `economy`); 409 `life-cap-reached` si las vidas
  de la poción no entran hasta el máximo de `PAR-12`. Una oferta de otra cohorte es 404.
- Mis compras: `GET /api/v1/market/orders/me?cohortId=` (página, de la más nueva a la más vieja) y
  `GET /api/v1/market/orders/me/{orderId}`; la de otro alumno es 404.
- Cada compra confirmada sale en `PurchaseConfirmed` (`market.spi.event`) después del commit.

## Cómo se llega

Pantalla: el front en modo monolito tiene la tienda en `/market` (alumno) y en `/courses/<id>/market` (docente).

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permisos | Qué puede |
|---|---|---|
| Alumno validado en la cohorte | `market.store.read`, `market.orders.purchase`, `market.orders.self` | Ver la tienda, comprar, ver sus compras |
| Alumno pendiente o retirado | los mismos | 403 en la tienda y al comprar |
| Administrador | `market.store.read` | Ver la tienda de cualquier cohorte de su organización |
| Docente, gestor | el gestor tiene los del alumno, pero no es alumno validado | 403 en la tienda y al comprar |

Código: `backend/.../market` (`StoreController`, `StoreService`, `PurchaseService`; el cobro y la
entrega van por el `spi` de `economy`, `EconomyLedger`; la cohorte y la inscripción se preguntan al
`spi` de `courses`).

## Cómo se prueba

Como `alumno@demo.test` aprobado en una cohorte de `docente@demo.test` (ver
[`inscripcion.md`](inscripcion.md)), con monedas dadas por el docente (ver
[`ajuste-manual.md`](ajuste-manual.md)) y una oferta publicada (ver [`ofertas.md`](ofertas.md)):

```
curl -b alumno.jar http://localhost:8080/api/v1/market/cohorts/<cohorte>/store
curl -b alumno.jar -H 'Content-Type: application/json' \
  -d '{"offerId":"<oferta>","idempotencyKey":"compra-1"}' \
  http://localhost:8080/api/v1/market/cohorts/<cohorte>/orders
curl -b alumno.jar "http://localhost:8080/api/v1/market/orders/me?cohortId=<cohorte>"
```

Los tests que lo recorren son `CompraIT`, `CompraConcurrenteIT` (el último del stock, el mismo
alumno con dos claves, el doble clic), `HoraDespuesDelBloqueoIT` (de `market`) y
`AislamientoMercadoIT`: desde `backend/`, `./mvnw verify -Dmodulo=market`.

## Qué prueba que funciona

- Con 500 monedas y una vida perdida, comprar una poción de 350 responde 201;
  `GET /api/v1/economy/cohorts/<cohorte>/accounts/me` da `balance: 150` y una vida más; la oferta
  queda con un disponible menos y una vendida.
- En la base: una fila en `market_order` con `coin_entry_id` (la vida no deja `item_id`), y un `PURCHASE_DEBIT` de
  -350 en `economy_coin_entry`.
- Repetir el pedido con la misma clave da 200 con el mismo `id` y el saldo sigue en 150.

## Cuidados

- Las vidas iniciales de `PAR-12` son también el máximo (3 y 3): un alumno recién aprobado no puede
  comprar una poción hasta perder una vida.
- El cobro va antes que la entrega: con poco saldo y las vidas al máximo, el rechazo es
  `insufficient-funds`, no `life-cap-reached`.
- La compra no depende de eventos de `courses`: si la cohorte se archivó o el alumno se retiró y la
  cuenta de `economy` siguió abierta, igual es 409 `COHORT_NOT_ACTIVE` o 403.
