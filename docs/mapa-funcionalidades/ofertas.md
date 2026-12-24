# Ofertas de la tienda

El docente publica en la tienda de su cohorte ofertas de pociones de vida (los escudos e impulsos
todavía no tienen efecto y no se venden), armadas desde una plantilla, con precio, stock y vencimiento, y las edita o las desactiva.

## Partes

- Plantillas: `GET /api/v1/market/templates` → `[{key, itemType, name, description, defaultPrice,
  defaults}]`. Son cuatro, de toda la plataforma: `tpl-shield-base` (escudo, 2 cargas, solo
  prácticos), `tpl-boost-xp` (impulso de XP, 120 minutos, ×1,50), `tpl-boost-coins` (impulso de
  monedas, 3 cargas, ×2,00, se gasta solo al aprobar) y `tpl-life-potion` (1 vida).
- Ofertas de una cohorte: `GET /api/v1/market/cohorts/{cohortId}/offers?active=true|false` (página,
  de la más nueva a la más vieja) y `GET .../offers/{offerId}`.
- Publicar: `POST .../offers` con `{templateKey, name, description, price, totalStock, expiresAt}` y
  la mecánica que cambie (`uses`, `durationMinutes`, `multiplier`, `challengeScope`,
  `usableInExams`, `consumptionRule`, `livesGranted`); lo que no viene sale de la plantilla. 201 con
  la oferta: `{id, cohortId, templateKey, itemType, name, description, price, totalStock,
  availableStock, unitsSold, active, expiresAt, ...mecánica}`.
- Editar: `PATCH .../offers/{offerId}` con lo que cambia, también `active: false` para sacarla de la
  tienda. El total de stock no baja de lo vendido (400); al cambiarlo, lo disponible es el total
  menos lo vendido. La plantilla no se cambia (400).

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permisos | Qué puede |
|---|---|---|
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte | `market.templates.read`, `market.offers.read`, `market.offers.write` | Ver plantillas; ver, publicar y editar ofertas |
| Docente con papel `PROFESSOR_READ_ONLY` | los mismos | Ver plantillas y ofertas; publicar o editar es 403 |
| Administrador | además `market.offers.manage-all` | Todo, en cualquier cohorte de su organización, sin papel |
| Gestor o docente sin papel en la cohorte, alumno | — | 403 (el alumno, también en las plantillas) |

Topes (400 si se pasan): nombre hasta 50 caracteres (recortado, contado en caracteres, también
hangul), descripción hasta 500, precio de 1 a 999.999, stock de 1 a 500 (sin stock: sin límite),
cargas de 1 a 99, duración de 1 a 20.160 minutos, multiplicador de 1,10 a 10,00 con dos decimales,
vidas de 1 a 10, vencimiento en el futuro. Cada tipo acepta solo sus campos: vidas en un escudo, o
cargas y duración juntas en un impulso, es 400. Precio, stock, cargas, duración y vidas son enteros:
`349.99` o `"350"` es 400 y no se trunca (como el viejo, `StrictCoinPriceDeserializer.java:33-44`; la
regla es de toda la app, `platform/infrastructure/json/JsonConfig`).

Publicar y editar piden la cohorte activa: si no, 409 `conflict` con `reason: COHORT_NOT_ACTIVE`
(`offer-unavailable` es solo de la compra). Ver la lista se puede en cualquier estado.

Código: `backend/.../market` (`OfferController`, `OfferService`, `MarketGuard`; las reglas en
`domain/rules`: `OfferRules`, `StockRules`, `Mechanics`; los permisos en `domain/MarketAccess` y
`infrastructure/MarketPermissionGrants`; la migración `db/migration/market`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`), en una cohorte activa suya:

```
curl -b docente.jar http://localhost:8080/api/v1/market/templates
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"templateKey":"tpl-life-potion","name":"Vida","price":350,"totalStock":10}' \
  http://localhost:8080/api/v1/market/cohorts/<cohorte>/offers
curl -b docente.jar -X PATCH -H 'Content-Type: application/json' -d '{"price":300}' \
  http://localhost:8080/api/v1/market/cohorts/<cohorte>/offers/<oferta>
```

En Windows, un cuerpo con acentos va por archivo (`--data-binary @cuerpo.json`): por la línea de
comandos llega en la página de códigos local y es 400.

Los tests que lo recorren son `OfertasIT`, `HoraDespuesDelBloqueoIT` (de `market`) y
`AislamientoMercadoIT`, más `OfferRulesTest`, `StockRulesTest`, `OfferTest` y `MarketAccessTest`:
desde `backend/`, `./mvnw verify -Dmodulo=market`.

## Qué prueba que funciona

- Publicar una poción desde `tpl-life-potion` responde 201 con `itemType: LIFE`, `livesGranted: 1`,
  `sellable: true`, `availableStock` igual al total y `unitsSold: 0`, y la oferta
  aparece en la tienda del alumno (ver [`compra.md`](compra.md)).
- Con 3 vendidas de 10, poner el total en 2 es 400 y en 5 deja `availableStock: 2`.
- La tabla `market_offer` tiene la fila, con `available_stock = total_stock - units_sold`.

## Cuidados

- Hoy solo se vende `LIFE` (`application/SellableItems`, `SinEfectoIT`): publicar o dejar activa una
  oferta de escudo o multiplicador es 409 `NO_EFFECT_YET`; plantillas y ofertas dicen `sellable`.

- La oferta es de una cohorte: con el id de otra cohorte, o de otra organización, es 404.
- Editar toma la oferta con bloqueo de fila: una edición que espera una venta ve lo vendido de
  después, y la hora para el vencimiento se toma después de esperar.
- Cofres, subastas, compras colectivas y aspectos no están: son trabajos aparte (`docs/specs/market/spec.md`).
