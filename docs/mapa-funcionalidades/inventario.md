# Inventario del alumno

Los ítems que el alumno tiene en una cohorte (escudos e impulsos), con sus cargas o su duración.

## Partes

- Inventario propio: `GET /api/v1/economy/cohorts/{cohortId}/accounts/me/items` → `{items: [{id,
  orderId, itemType, effect, name, uses, remainingUses, durationMinutes, multiplier,
  challengeScope, usableInExams, consumptionRule, status, acquiredAt}]}`, del más nuevo al más
  viejo.
- Inventario de un alumno: `GET .../accounts/{studentId}/items`.
- Entrega (solo por el `spi`, para `market`): `EconomyLedger.deliverItem(ItemDelivery)`, una vez
  por orden; la misma orden otra vez devuelve el mismo ítem. Tipos: `SHIELD` (efecto
  `ABSORB_FAILURE`, sin multiplicador), `BOOST_XP` y `BOOST_COINS` (con multiplicador de 1,10 a
  10,00). Lleva cargas (1 a 99) o duración (1 a 20.160 minutos), nunca las dos.
- En este núcleo los ítems solo se entregan y se ven: usarlos en un desafío es de `economy-items`.

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)). El propio, el alumno
(`economy.accounts.self`); el de un alumno, el administrador (`economy.accounts.read-all`). Un
docente recibe 403.

Código: `backend/.../economy` (`EconomyAccountController`, `EconomyAccountService`, `Ledger`,
`EconomySpiService`; la entity `domain/Item`; los tipos en `spi/ItemKind`, `ChallengeScope`,
`ConsumptionRule`).

## Cómo se prueba

Un ítem llega al inventario por la compra de un escudo o un impulso, que hoy no se venden (ver
[`compra.md`](compra.md)): contra la app solo se ven los ya comprados. Los tests son
`EconomiaSpiIT.un_item_entregado_se_ve_en_el_inventario_y_la_misma_orden_no_lo_repite` e
`ItemTest`, desde `backend/`: `./mvnw verify -Dmodulo=economy`, y `CompraIT` con
`./mvnw verify -Dmodulo=market`. Contra la app levantada, después de una compra:

```
curl -b alumno.jar http://localhost:8080/api/v1/economy/cohorts/<cohorte>/accounts/me/items
```

## Qué prueba que funciona

- Después de una entrega, el alumno ve el ítem `AVAILABLE` con `remainingUses` igual a `uses` (o
  con su `durationMinutes`), y `economy_item` tiene una fila por orden.

## Cuidados

- Un ítem que no cumple sus reglas (sin cargas ni duración, escudo con multiplicador) no se entrega:
  el `spi` lanza `IllegalArgumentException`.
