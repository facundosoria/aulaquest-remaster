# Plan: cuentas, monedas, vidas e inventario

Tamaño de partida (`services/accounting`, contado el 2026-12-19): 891 archivos y 64.917 líneas de
producción, 642 archivos y 122.512 líneas de test, 76 migraciones. De todo eso, esta spec toma la
cuenta, los dos libros, el ajuste manual con su anulación y el alta de ítems. Rutas abreviadas como
en `spec.md` (`acc/`, `acc-mig/`, `acc-props`, `reg`).

## Enfoque

- **Un solo punto que mueve plata y vidas** (`AGENTS.md`, "Cómo se trabaja" n.º 7). Todo
  movimiento, venga de un endpoint o del `spi`, pasa por `application/Ledger`: bloquea la cuenta,
  revisa que esté abierta, que el tipo de asiento sea uno de la lista de lo permitido para quien lo
  pide, que el monto sea válido (`Coins`), que el saldo quede entre 0 y el máximo, y que la
  referencia no se haya usado; después escribe el asiento y cambia la cuenta. Nadie más escribe en
  las tablas del libro ni en el saldo.
- **Carreras: bloqueo de fila.** Cada movimiento lee la cuenta con `SELECT … FOR UPDATE`
  (`@Lock(PESSIMISTIC_WRITE)`), como el viejo (`acc/repositories/accounts/JpaStudentAccountRepository.java:61-71`
  y `:244-251`) y como `courses` y `administration`. Mientras una transacción tiene la cuenta, la
  otra espera y después ve el saldo nuevo. Un ajuste a varios alumnos bloquea las cuentas en orden
  de id, para que dos ajustes cruzados no se traben entre sí. La cuenta de `economy` es siempre lo
  último que se bloquea en una transacción (ver "Riesgos").
- **Saldo nunca negativo, tres veces:** la regla del `Ledger` (409 antes de escribir), la entity
  (`Account.debit` lanza si quedaría negativo) y la base (`CHECK (balance >= 0)` en la cuenta y
  `CHECK (balance_after >= 0)` en el asiento). Lo mismo para las vidas.
- **El libro no se edita:** entities `@Immutable` y un trigger que rechaza `UPDATE` y `DELETE` en
  las dos tablas de asientos, como el viejo (`acc-mig/V20261117184244__ledgers_db_immutability.sql:80-94`).
- **Idempotencia por la base:** único `(account_id, type, reference_id)` en cada libro. Antes de
  escribir, el `Ledger` busca el asiento con la cuenta ya bloqueada: si existe, lo devuelve.
- **El `spi` corre en la transacción de quien llama** (`Propagation.MANDATORY`): el mercado cobra y
  entrega dentro de su compra, y si algo falla se deshace todo junto. Sin reservas en dos fases.
- **Cuentas por eventos de `courses`**, con `@TransactionalEventListener(phase = AFTER_COMMIT)` y
  una transacción nueva (`REQUIRES_NEW`) cada uno. Son idempotentes: el mismo evento dos veces no
  cambia nada.
- **Y aseguradas al primer uso** (T7). Un oyente que falla pierde el evento: no hay reintento ni
  outbox entre módulos (`PLAN.md` §5). Un solo punto, `application/AccountOpener.ensure(cohortId,
  studentId)`, abre o reabre la cuenta; lo llaman el oyente, cada método del `spi` que mueve algo
  (antes de bloquear la cuenta) y `GET /accounts/me`. Si la cuenta existe y está abierta, no hace
  nada. Si no existe, o está cerrada por retiro, pregunta a `courses.spi` (alumno validado, cohorte
  no archivada) y, si sí, la abre o la reabre en una transacción propia (`REQUIRES_NEW`): si otra la
  creó a la vez, pierde contra el único `(cohort_id, student_id)` y vuelve a leer, sin error. Como
  la transacción de quien llama sigue abierta, la nueva confirma antes de que el `Ledger` bloquee la
  cuenta, y en `READ COMMITTED` el `Ledger` la ve. Si quien llama se deshace, la cuenta queda: el
  alumno cursa igual.
- **Vidas en juego** (T8): una reserva por intento en `economy_life_hold` y un contador
  `reserved_lives` en la cuenta, que el `Ledger` cambia en la misma transacción. Las disponibles
  son `lives - reserved_lives`. Reservar, liquidar y liberar pasan por el `Ledger`, como todo lo
  demás.
- **Reglas puras en `domain/rules`**, probadas sin base: montos, conceptos, topes del ajuste,
  máximo de vidas.
- Aislamiento por `@TenantId` en todas las tablas; eventos de `economy` después del commit.

## Contratos

### API (`/api/v1/economy`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/accounts/me` | `economy.accounts.self` | — | 200 `AccountResponse` |
| `GET /cohorts/{cohortId}/accounts/me/coin-movements?page=&size=` | `economy.accounts.self` | — | 200 `PageResponse<CoinMovementResponse>` |
| `GET /cohorts/{cohortId}/accounts/me/life-movements?page=&size=` | `economy.accounts.self` | — | 200 `PageResponse<LifeMovementResponse>` |
| `GET /cohorts/{cohortId}/accounts/me/items?page=&size=` | `economy.accounts.self` | — | 200 `PageResponse<ItemResponse>` |
| `GET /cohorts/{cohortId}/accounts?page=&size=` | `economy.accounts.read` + papel, o `economy.accounts.read-all` | — | 200 `PageResponse<AccountResponse>` (con nombre y legajo) |
| `GET /cohorts/{cohortId}/accounts/{studentId}` | `economy.accounts.read` + papel, o `economy.accounts.read-all` | — | 200 `AccountResponse` |
| `GET /cohorts/{cohortId}/accounts/{studentId}/coin-movements` · `/life-movements` · `/items` | `economy.accounts.read-all` | — | 200 páginas como las de `me` |
| `GET /cohorts/{cohortId}/coin-grants/concepts` | `economy.grants.write` + papel de escritura, o `economy.grants.write-all` | — | 200 `[{concept, label, operations}]` |
| `POST /cohorts/{cohortId}/coin-grants` | `economy.grants.write` + papel de escritura, o `economy.grants.write-all` | `CoinGrantRequest` | 201 `CoinGrantResponse`; 200 si es repetido |
| `POST /cohorts/{cohortId}/coin-grants/entries/{entryId}/void` | ídem, y además autor o `economy.grants.write-all` | `{voidId, reason?}` | 201 `CoinMovementResponse`; 200 si es repetido |

- `AccountResponse`: `{cohortId, studentId, firstNames?, lastNames?, studentNumber?, balance,
  lives, reservedLives, maxLives, status, closedAt}`. `status`: `OPEN`, `UNENROLLED`, `ARCHIVED`. `maxLives` es el
  `PAR-12` vigente. Nombre y legajo solo en las vistas del personal (de `courses.spi.CohortRoster`).
- `CoinMovementResponse`: `{id, type, amount, balanceAfter, description, reversalOf, voided,
  createdAt}`. `LifeMovementResponse`: `{id, type, quantity, livesAfter, createdAt}`.
- `ItemResponse`: `{id, orderId, itemType, effect, name, uses, remainingUses, durationMinutes,
  multiplier, challengeScope, usableInExams, consumptionRule, status, acquiredAt}`.
- `CoinGrantRequest`: `{grantId, operation, amount, concept, reason?, studentIds}`. `operation`:
  `CREDIT` o `DEBIT`. `amount`: decimal positivo con hasta dos decimales, hasta 1.000.000.
  `studentIds`: de 1 a 200, sin repetir. `reason`: hasta 100 caracteres, solo con `OTHER`.
- `CoinGrantResponse`: `{grantId, operation, amount, concept, applied: [{studentId, entryId,
  balanceAfter}], skipped: [{studentId, reason}]}`. `reason`: `SELF_GRANT`, `ACCOUNT_NOT_FOUND`,
  `ACCOUNT_CLOSED`, `INSUFFICIENT_FUNDS`.
- Páginas: hasta 100 por página, ordenadas de la más nueva a la más vieja (`Pages` de `platform`).
- *Cambia:* rutas en inglés plural y sin prefijo de gateway; la cohorte va en la ruta como
  `cohortId` (el viejo la llamaba `courseId`).

### Errores (`ProblemType`, sección economy)

| Tipo | Status | Cuándo |
|---|---|---|
| `insufficient-funds` | 409 | Un cobro o una anulación dejaría el saldo negativo |
| `balance-limit` | 409 | Un crédito dejaría el saldo por encima de 9.999.999.999,99 |
| `account-closed` | 409 | Un movimiento sobre una cuenta cerrada |
| `life-cap-reached` | 409 | Vidas compradas que pasan el máximo |
| `no-lives-left` | 409 | Reservar una vida para un intento sin vidas disponibles (T8) |

Lo demás usa los transversales: `VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (id
repetido con otros datos, asiento ya anulado, nadie recibe el ajuste, cohorte archivada).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `economy.accounts.self` | alumno | `accounting.account-self.read`, `coins-self.read`, `lives-self.read`, `inventory-self.read` (`reg:1628-1662`) |
| `economy.accounts.read` | administrador, gestor, docente (filtrado por papel) | `accounting.accounts.read` (`reg:1549-1555`) |
| `economy.accounts.read-all` | administrador | `accounting.coins.read`, `lives.read`, `inventory.read` (`reg:1556`, `:1579`, `:1586`) y el administrador sin papel (`AccountAuthorizationServiceImpl.java:118-120`) |
| `economy.grants.write` | administrador, docente (filtrado por papel de escritura) | `accounting.coins.grant` (`reg:1571-1577`) |
| `economy.grants.write-all` | administrador | la rama del administrador de `authorizeCoinGrant` (`AccountAuthorizationServiceImpl.java:95-97`) |

Se declaran con `PermissionGrants` (`platform.spi.security`). Una sola clase, `EconomyAccess`,
decide con el permiso y el papel (`courses.spi.CohortMemberships.staffRole`).

### Entre módulos

`economy.spi` (lo usa `market` en esta ola; `challenges` usa además `ChallengeStakes`, más abajo):

```java
public interface EconomyAccounts {
    Optional<AccountView> find(UUID cohortId, UUID studentId);     // de la organización del hilo
}
public record AccountView(UUID cohortId, UUID studentId, BigDecimal balance, int lives,
                          int maxLives, boolean open) {}

public interface EconomyLedger {                                   // MANDATORY: en la transacción de quien llama
    CoinReceipt charge(Charge charge);
    LivesReceipt creditPurchasedLives(LivesPurchase purchase);
    ItemReceipt deliverItem(ItemDelivery delivery);
}
public enum ChargeKind { PURCHASE }                                // la lista de lo permitido para otros módulos
public record Charge(UUID cohortId, UUID studentId, BigDecimal amount, ChargeKind kind,
                     UUID referenceId, String description) {}
public record LivesPurchase(UUID cohortId, UUID studentId, int lives, UUID referenceId) {}
public record ItemDelivery(UUID cohortId, UUID studentId, UUID orderId, ItemKind kind, String name,
                           Integer uses, Integer durationMinutes, BigDecimal multiplier,
                           ChallengeScope scope, boolean usableInExams, ConsumptionRule consumptionRule) {}
public record CoinReceipt(UUID entryId, BigDecimal balanceAfter, boolean repeated) {}
public record LivesReceipt(UUID entryId, int livesAfter, boolean repeated) {}
public record ItemReceipt(UUID itemId, boolean repeated) {}
```

- `ItemKind`: `SHIELD`, `BOOST_XP`, `BOOST_COINS`. `ChallengeScope`: `ALL`, `THEORETICAL_ONLY`,
  `PRACTICAL_ONLY`. `ConsumptionRule`: `ALWAYS_CONSUME`, `CONSUME_ON_PASS_ONLY`. Viven en el `spi`
  porque `market` los nombra.
- Todo lanza `IllegalStateException` sin organización en el hilo y `ProblemException` con los tipos
  de arriba (`insufficient-funds`, `account-closed`, `life-cap-reached`, `NOT_FOUND` si no hay
  cuenta). Fuera de una transacción, `IllegalTransactionStateException`.
- El `Ledger` pasa los mismos controles para el `spi` y para los endpoints: `ChargeKind.PURCHASE`
  se vuelve un asiento `PURCHASE_DEBIT`, y ningún otro módulo puede pedir otro tipo.

**Vidas en juego y premio de un desafío** (T8; lo usa `challenges`, `docs/specs/challenges/plan.md`):

```java
public interface ChallengeStakes {                                 // MANDATORY, como EconomyLedger
    StakeReceipt stakeLife(LifeStake stake);
    SettlementReceipt settle(ChallengeSettlement settlement);
    ReleaseReceipt releaseLife(UUID cohortId, UUID studentId, UUID attemptId);
}
public record LifeStake(UUID cohortId, UUID studentId, UUID attemptId) {}
public record ChallengeSettlement(UUID cohortId, UUID studentId, UUID attemptId, boolean passed,
                                  BigDecimal coins, String description) {}
public record StakeReceipt(UUID holdId, int lives, int reservedLives, boolean repeated) {}
public record SettlementReceipt(UUID coinEntryId, UUID lifeEntryId, BigDecimal balanceAfter,
                                int livesAfter, boolean lifeLost, boolean repeated) {}
public record ReleaseReceipt(boolean released) {}
```

- `stakeLife`: asegura la cuenta, la bloquea, exige abierta y una vida disponible (`no-lives-left`),
  crea la reserva `PENDING` con único por `attempt_id` y sube `reserved_lives`. La misma reserva otra
  vez devuelve la existente con `repeated`.
- `settle`: asegura y bloquea la cuenta, exige abierta. `passed`: libera la reserva si hay
  (`RELEASED`, motivo `PASSED`) y, con `coins > 0`, escribe `CHALLENGE_CREDIT` con
  `reference_id = attemptId`, cortado en el máximo de saldo. No `passed`: `coins` tiene que ser 0
  (si no, `IllegalArgumentException`: es un error de programación); con reserva, la cumple
  (`COMMITTED`) y escribe `CHALLENGE_DEBIT` de -1 con `reference_id = attemptId`. Repetido: devuelve
  lo mismo con `repeated`.
- `releaseLife`: bloquea la cuenta aunque esté cerrada; con una reserva `PENDING`, la libera
  (motivo `CANCELLED`) y baja `reserved_lives`; sin reserva o ya resuelta, `released = false`.
- `AccountView` suma `reservedLives`.
- Los tipos de asiento que estos métodos pueden escribir son `CHALLENGE_CREDIT` y `CHALLENGE_DEBIT`,
  y ningún otro: es la lista de lo permitido de `ChallengeStakes` en el `Ledger`.

Eventos (`economy.spi.event`, después del commit, todos con `organizationId`, `cohortId`,
`studentId` y `occurredAt`):

| Evento | Cuándo | Datos extra |
|---|---|---|
| `CoinsMoved` | Cada asiento de monedas | `entryId`, `type`, `amount`, `balanceAfter` |
| `LivesMoved` | Cada asiento de vidas | `entryId`, `type`, `quantity`, `livesAfter` |
| `LivesExhausted` | Un asiento deja las vidas en 0 (T9) | `entryId` |

Un evento por asiento, como el viejo (`services/accounting/src/test/java/ar/edu/utn/frc/tup/p4/support/AccountInvariants.java:122-135`,
`acc/dtos/coins/CoinLedgerEventType.java:14-18`).

Escucha de `courses.spi.event`: `StudentEnrolled` (abre o reabre), `StudentUnenrolled` (cierra y
libera las reservas pendientes),
`CohortArchived` (cierra todas para siempre).

Usa: `courses.spi.CohortMemberships` (papel y alumno validado), `courses.spi.CohortDirectory`
(estado de la cohorte), `courses.spi.CohortRoster` (nombre y legajo para el personal),
`administration.spi.Parameters` (`PAR-12`).

### Datos (prefijo `economy_`, todas por organización)

- `economy_account`: id, organization_id, cohort_id, student_id, enrollment_id, balance
  `numeric(12,2)` `CHECK (balance >= 0 AND balance <= 9999999999.99)`, lives `int`
  `CHECK (lives >= 0)`, status (`OPEN`, `UNENROLLED`, `ARCHIVED`), closed_at, created_at,
  updated_at. Único `(cohort_id, student_id)`.
- `economy_coin_entry`: id, organization_id, account_id, type, amount `numeric(12,2)`
  `CHECK (amount <> 0)`, balance_after `numeric(12,2)` `CHECK (balance_after >= 0)`, reference_id,
  reversal_of (nulo; único), actor_id (nulo), description `varchar(100)`, created_at. Único
  `(account_id, type, reference_id)`. `CHECK` de signo por tipo: `MANUAL_GRANT_CREDIT` positivo;
  `MANUAL_GRANT_DEBIT` y `PURCHASE_DEBIT` negativos; `REVERSAL` con `reversal_of` y los demás sin
  él (como `acc-mig/V20261117184244__ledgers_db_immutability.sql:41-54`).
- `economy_life_entry`: id, organization_id, account_id, type (`INITIAL_CREDIT`,
  `PURCHASE_CREDIT`), quantity `int` `CHECK (quantity > 0)`, lives_after `int`
  `CHECK (lives_after >= 0)`, reference_id, created_at. Único `(account_id, type, reference_id)`.
- `economy_coin_grant`: id (el `grantId` del pedido), organization_id, cohort_id, operation, amount
  `numeric(12,2)`, concept `varchar(30)`, reason `varchar(100)`, request_hash `char(64)` (SHA-256 de
  los datos, para el "mismo id con otros datos"), requested_by, created_at.
- `economy_item`: id, organization_id, account_id, order_id, item_type, effect, name `varchar(50)`,
  uses `int` (1 a 99), remaining_uses `int`, duration_minutes `int` (1 a 20.160), multiplier
  `numeric(4,2)` (1,10 a 10,00), challenge_scope, usable_in_exams, consumption_rule, status
  (`AVAILABLE`), acquired_at. Único `(account_id, order_id)`. `CHECK`: o usos o duración, nunca los
  dos ni ninguno (como `acc-mig/V20261122211500__inventory_time_based_activation_on_equip.sql`).
- Función `economy_reject_ledger_change()` y triggers `economy_coin_entry_immutable` y
  `economy_life_entry_immutable` (`BEFORE UPDATE OR DELETE`).

Segunda migración (T8), sobre las tablas de arriba:

- `economy_account`: suma `reserved_lives int NOT NULL DEFAULT 0`
  `CHECK (reserved_lives >= 0 AND reserved_lives <= lives)`.
- `economy_coin_entry`: suma el tipo `CHALLENGE_CREDIT` (positivo) al `CHECK` de signo por tipo.
- `economy_life_entry`: suma el tipo `CHALLENGE_DEBIT`, que es el único con `quantity = -1`; el
  `CHECK (quantity > 0)` pasa a un `CHECK` de signo por tipo.
- `economy_life_hold`: id, organization_id, account_id, attempt_id (único), status (`PENDING`,
  `COMMITTED`, `RELEASED`), release_reason (`PASSED`, `CANCELLED`, `ACCOUNT_CLOSED`) nulo, entry_id
  nulo (el `CHALLENGE_DEBIT`), created_at, resolved_at. `CHECK`: `RELEASED` con motivo y los demás
  sin él; `COMMITTED` con `entry_id`.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): `reason` y la descripción se guardan
recortadas y caben en `varchar(100)` (Postgres cuenta caracteres, no bytes); el nombre del ítem
llega ya recortado del mercado, con hasta 50. No se guarda ninguna clave normalizada más larga que
el valor.

## Qué se toca

| Parte | Cambio |
|---|---|
| `economy` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Cinco tipos en la sección economy (`no-lives-left` lo suma T8) |
| `db/migration/economy` | Una migración con las cinco tablas, la función y los triggers; una segunda (T8) con las reservas |
| `testsupport/PostgresTestConfiguration.java` | Registrar los oyentes y sondas de prueba de `economy`, como hizo `courses` |
| `docs/mapa-funcionalidades` | Cuenta y movimientos, ajuste manual, inventario |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 4 | `CuentasEconomiaIT` (aprueba, retira, reinscribe y archiva por `courses`); `AccountTest` |
| 5 | `EconomyInvariants.assertHold(cuenta)` (en los tests de `economy`), llamado al final de cada IT; port de `AccountInvariants.java:80-92` |
| 6, 7, 10, 11 | `LibroIT`: dos hilos que cobran a la vez sobre la misma cuenta con un `CountDownLatch`, como `InscripcionIT.retirar_espera_al_archivo…`; `CoinsTest` (escala, tope) |
| 8, 9 | `LibroIT`: un `UPDATE` y un `DELETE` nativos desde el test (no desde `main`) que la base rechaza |
| 12 a 16 | `AjustesIT`; `GrantRulesTest` (conceptos, motivo, topes en el borde) |
| 17 a 19 | `EconomiaSpiIT`: una sonda que llama al `spi` dentro de una transacción de prueba, una vez confirmada y otra deshecha; `LivesCapTest` |
| 20 | `AislamientoEconomiaIT` con dos organizaciones |
| 21 a 24 | `CuentaAseguradaIT`: el test borra (21) o cierra (24) la cuenta con SQL desde el test, nunca desde `main`; la carrera del 22 con dos hilos y un `CountDownLatch` |
| 25 a 31 | `VidasEnJuegoIT`, con una sonda que llama a `ChallengeStakes` dentro de una transacción de prueba y un oyente de prueba de `LivesExhausted`; `EconomyInvariants` al final |

## Riesgos

- **Orden de los bloqueos entre módulos.** El mercado bloquea la oferta y después la cuenta; el
  ajuste bloquea solo cuentas. Si un módulo bloquea una cuenta y después algo propio, y otro hace lo
  contrario, hay abrazo mortal. Regla: la cuenta de `economy` es siempre lo último que se bloquea;
  queda en el `package-info` del `spi`. `challenges` la respeta (resultado, intento, contenido,
  cuenta) y `economy-items` la tiene que respetar.
- **Un oyente `AFTER_COMMIT` que falla.** La inscripción ya se guardó; la cuenta no se abre y no hay
  reintento (en el viejo lo reintentaba Kafka, `acc/services/messaging/ConsumerRetryPolicy.java:27-36`).
  Hay que comprobar en T3 qué ve quien aprobó si el oyente lanza (no debería recibir un 500 por algo
  que ya quedó guardado) y que el oyente no lance con datos válidos. Desde T7 la cuenta se asegura
  al primer uso, así que un evento perdido de alta o de reinscripción se corrige solo. Un retiro o un
  archivo perdido deja la cuenta abierta: no se corrige solo, pero tampoco se usa, porque `market` y
  `challenges` preguntan a `courses.spi` si el alumno cursa antes de cobrar o pagar.
- **Asegurar abre una segunda conexión.** La transacción propia de `AccountOpener` toma otra
  conexión del pool mientras la de quien llama sigue tomada. Con un pool chico y muchos primeros usos
  a la vez, se agota. Pasa una vez por alumno y cohorte (después la cuenta existe); se mide en T7 con
  el pool de `local`.
- **Una liquidación sobre una cuenta que se cerró entre medio** responde `account-closed`, y
  `challenges` deshace la entrega. Ver los riesgos de `docs/specs/challenges/plan.md`.
- **`TenantScope` en el oyente.** El evento trae la organización; el oyente corre en el hilo del
  pedido, con la transacción anterior todavía enganchada. `TenantScope.call` lanza si cambia de
  organización con una transacción abierta: el oyente tiene que usar la misma organización del
  evento y abrir su transacción después.
- **El trigger y la regla de migraciones.** `ModuleStructureTest` mira tablas, vistas, secuencias e
  índices, no funciones ni triggers: el prefijo `economy_` de la función lo pone la tarea, no lo
  comprueba nadie.
- **Montos con decimales.** Los precios y `PAR-03` son enteros, pero el libro acepta dos decimales
  como el viejo. Un test en el borde (0,01; 1.000.000,00; 1.000.000,01; tres decimales) evita que
  se cuele un redondeo.
- **`challenges` depende de T8.** `challenges/T4` no puede empezar hasta que esté
  `ChallengeStakes`; si el contrato cambia, cambia la apertura y el cierre de un intento.

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| La compra directa no usa reservas: cobrar y entregar es una sola transacción, y el `spi` corre en la transacción de quien llama | En un proceso no hay saga que coordinar; el viejo necesitaba reserva, confirmación, vencimiento a los 300 s y devolución porque eran dos servicios (`acc-props:130`, `acc/controllers/coinholds/CoinHoldCommandController.java:54-81`) | Conservar las reservas en dos fases para la compra directa |
| El saldo **nunca** es negativo, tampoco por una anulación: lo que lo dejaría negativo es 409 | Lo pide la coordinación; el viejo lo permitía a propósito (`acc-mig/V1__create_student_accounts.sql:31`) aunque ya frenaba el débito manual y la anulación de un ajuste gastado (`CoinGrantWriter.java:239-245`, `CoinGrantVoider.java:111-115`) | Saldo negativo por reversión, como el viejo |
| Montos `numeric(12,2)` con tope 9.999.999.999,99 | Como el viejo (`acc-mig/V1__create_student_accounts.sql:10-11`, `CoinBalances.java:9`) | Monedas enteras (los precios y `PAR-03` son enteros) |
| `PAR-12` se lee de la organización por `administration.spi.Parameters` hasta `courses-configuracion` | El valor por cohorte todavía no existe en el backend nuevo; el viejo lo pedía por cohorte (`CourseLifeParametersClient.java:24-26`) | Esperar a la configuración por cohorte para abrir cuentas |
| El inventario queda en `economy` | Era de `accounting` (`acc/entity/inventory/InventoryItemEntity.java`) y lo usan los desafíos, no solo el mercado | Moverlo a `market` |
| El libro no se edita tampoco en la base: trigger que rechaza `UPDATE` y `DELETE` | Como el viejo (`acc-mig/V20261117184244__ledgers_db_immutability.sql:80-94`); `@Immutable` solo protege del código Java | Solo `@Immutable` |
| Se publican `CoinsMoved` y `LivesMoved`, uno por asiento, aunque en esta ola nadie los escuche | El viejo publicaba uno por asiento (`AccountInvariants.java:122-135`); `reporting` y `notifications` los van a necesitar con la forma fija (como la n.º 42) | No publicar sin oyentes (como la n.º 31) |
| Permisos nuevos `economy.*` (cinco en vez de dieciséis) | El módulo nuevo es `economy` (como la n.º 4); los permisos de lectura propia del viejo eran cuatro para lo mismo (`reg:1628-1662`) | Conservar `accounting.*` uno por uno |
| La lista de saldos de una cohorte la ve cualquier papel (también el gestor), con `economy.accounts.read` | El gestor con papel ya veía cada cuenta (`AccountAuthorizationServiceImpl.java:117-125`); la lista vieja pedía `accounting.coins.grant` (`acc/controllers/coins/CourseBalanceController.java:49-56`) solo porque era la pantalla del ajuste | Lista solo para docente y administrador, como el viejo |
| Los movimientos y el inventario de un alumno los ve solo el administrador | Como el viejo (`reg:1556`, `:1579`, `:1586`) | Que los vea también el docente de la cohorte |
| La cuenta propia la ve solo el rol alumno | Como el viejo (`AccountAuthorizationServiceImpl.java:106-108`): un administrador inscripto como alumno no la ve | Que la vea cualquiera con cuenta |
| Tope del ajuste: 1.000.000 por alumno y 200 alumnos, como constantes | Son los valores de fábrica del viejo (`ParameterCatalog.java:35-37`, `acc-props:109`) y el parámetro `t08.coin_grants.max_amount` no está en el catálogo de `administration` (como la n.º 14) | Un parámetro nuevo en `administration` |
| Un ajuste bloquea las cuentas en orden de id | Dos ajustes cruzados sobre los mismos alumnos no se traban. El viejo las bloqueaba en el orden del pedido (`CoinGrantWriter.java:163-164`) | El orden del pedido |
| Vidas compradas que pasan el máximo: se rechaza la compra entera (409) y no se cobra | Como el control previo del mercado viejo (`PurchaseValidationServiceImpl.java:137-142`); en una transacción el control y el crédito son lo mismo | Cortar en el máximo y cobrar igual, como el crédito del viejo (`StudentAccountEntity.java:272-276`) |
| Los oyentes de `courses` corren después del commit, en una transacción nueva, sin reintento, **y la cuenta se asegura además al primer uso** (`AccountOpener`, en su propia transacción, si `courses.spi` confirma que el alumno cursa) | Un oyente que falla pierde el evento y no hay outbox entre módulos (`PLAN.md` §5: queda uno, solo para lo que sale del proceso). Preguntar a `courses` en el momento no se pierde. Es la opción conservadora que pidió la coordinación, y la que siguen `challenges` y `theoretical`: no escuchan eventos | Solo el oyente (versión anterior de esta decisión); una cola interna en PostgreSQL; reintentos propios |
| Asegurar también reabre una cuenta cerrada por retiro si `courses` dice que el alumno cursa, pero nunca cierra | Es el mismo caso (una reinscripción cuyo evento se perdió). Cerrar al primer uso pediría preguntar a `courses` en cada lectura, y los que cobran ya lo preguntan | Solo crear; también cerrar |
| La vida en juego es una **reserva** por intento (`economy_life_hold`, `reserved_lives`), que se cumple con un asiento o se libera sin asiento | Así las vidas solo bajan cuando se pierden, y "vidas agotadas" es perderlas; como el viejo (`acc-mig/V6__create_life_holds.sql:5-34`, `LifeHoldTransactionServiceImpl.java:86-88`) | Descontar al abrir y devolver al aprobar |
| La reserva no vence ni la libera un trabajo programado | Abrir y cerrar el intento son del mismo proceso; el viejo necesitaba el trabajo porque el cierre podía no llegar (`StaleReservationRule.java:41-54`) | Conservar el trabajo de reservas viejas |
| El premio de un desafío se acredita cortado en el máximo de saldo | Rechazarlo desharía la entrega del alumno por un tope de 9.999.999.999,99; el ajuste manual sí rechaza (`balance-limit`) porque lo hace un docente que puede corregir | Rechazar con `balance-limit` |
| Cerrar una cuenta libera sus reservas pendientes | Como el viejo (`ACCOUNT_DEACTIVATED`, `acc-mig/V6__create_life_holds.sql:14`); un alumno retirado no pierde una vida por un intento que ya no va a entregar | Dejarlas hasta que `challenges` las libere |
| `economy` publica `LivesExhausted` cuando un asiento deja las vidas en 0 | `reporting` lo espera (`docs/specs/reporting/spec.md`, "Fuera de alcance"); un evento con nombre propio es más claro que mirar `livesAfter` en cada `LivesMoved`. El viejo no lo tenía | Que `reporting` filtre `LivesMoved` con `livesAfter = 0` (versión anterior de este plan) |
| Quedan fuera del núcleo: ítems en juego (escudo, multiplicadores), reservas largas de monedas, reportes, auditoría, cofres. La vida en juego y el premio de un desafío entran (T7 a T9) | Cada una depende de otro módulo o es lectura; ver "Fuera de alcance" de `spec.md`. Sin la vida en juego, `challenges` no tiene vidas en esta ola | Migrar `accounting` entero en una spec; dejar las vidas en juego para otra spec |
| Salen la reversión administrativa por evento y el casino | Estaban apagados o retirados (`acc-props:69-73`, `HoldTransactionServiceImpl.java:81-84`) | Conservarlos sin uso |

## Huecos del plan

1. **No hay reintento para un oyente que falla** (resuelto en esta spec para `economy`, T7). `PLAN.md`
   §5 deja un outbox "solo para lo que sale del proceso"; entre módulos los eventos son
   `AFTER_COMMIT` sin cola. `economy` asegura la cuenta al primer uso, y `challenges` y `theoretical`
   no escuchan eventos. Queda abierto para quien cuente eventos, como `reporting`: un evento perdido
   es una actividad que falta, y asegurar al primer uso no la recupera (haría falta recalcular desde
   el `spi` de quien publica). Conviene que el plan lo diga como regla general: "un oyente entre
   módulos es idempotente y lo que necesita se puede reconstruir preguntando al dueño".
2. **`reporting` espera "vidas agotadas"** (`docs/specs/reporting/spec.md`, "Fuera de alcance").
   `economy` lo publica desde T9 (`LivesExhausted`). **Tarea anotada para `reporting`**, cuando
   termine su núcleo (no se toca `docs/specs/reporting/` desde acá): un oyente
   `@TransactionalEventListener(AFTER_COMMIT)` de `economy.spi.event.LivesExhausted` que, en la
   organización del evento, llama a `ActivityRecorder.livesExhausted(cohortId, studentId,
   occurredAt)`. En la misma tarea, los oyentes de `challenges` (`AttemptGraded`,
   `ChallengeResultChanged`; ver los huecos de `docs/specs/challenges/plan.md`).
3. **`challenges` necesita vidas en juego** (resuelto: T8, escrito junto con
   `docs/specs/challenges/`). Quedan afuera el escudo y los multiplicadores (`economy-items`) y la
   recuperación de vidas por desafío (con `roadmap`): hasta entonces, las vidas solo bajan o se
   compran.
4. **`PAR-12` por cohorte** depende de `courses-configuracion`, que no tiene fecha.
5. **El premio del minijuego de cofres** lo pide `roadmap` (ola C;
   `acc/controllers/coins/ChestRewardController.java:46-49`): le va a sumar un `ChargeKind` de
   crédito al `spi`.
6. **Otros módulos leían cuentas por scope** (`accounting.account.read`: `notifications`, `ai`,
   `challenges`, `roadmap` y `reporting`, `reg:305`, `:911`, `:2163`, `:2362`, `:2587`). Este núcleo
   da `EconomyAccounts.find`; el ranking de una cohorte llega con `economy-reportes`.
7. **`ModuleStructureTest` no ve funciones ni triggers** en las migraciones: el prefijo del módulo no
   se comprueba ahí.
