# Cuenta del alumno (monedas y vidas)

Cada alumno tiene una cuenta por cohorte con su saldo de monedas, sus vidas y sus movimientos. El
alumno ve la suya; el personal de la cohorte ve las de todos.

## Partes

- **Se abre sola** cuando el docente aprueba la inscripción (evento `StudentEnrolled` de
  `courses`): 0 monedas y las vidas iniciales de `PAR-12` de la organización, con un asiento
  `INITIAL_CREDIT` en el libro de vidas.
- **Se cierra** al retirar al alumno (`UNENROLLED`) o al archivar la cohorte (`ARCHIVED`). Cerrar
  libera las vidas en juego. Si el alumno vuelve y lo aprueban, la misma cuenta se reabre con lo
  que tenía, sin asiento. La archivada no se reabre nunca. Si el alumno ya estaba retirado cuando se
  archivó, la cuenta queda archivada pero él ya no la ve (como el viejo); el personal sí.
- **Se asegura al primer uso**: si el evento se perdió, la abre (o la reabre) quien la necesita —
  `GET /accounts/me` o el `spi` de otro módulo— solo si `courses` dice que el alumno cursa
  (`AccountOpener.ensure`). Pregunta con la cohorte bloqueada para compartir
  (`CohortMemberships.confirmStudying`): un retiro o un archivo en curso termina antes, y uno que
  empieza después espera.
- **Se repasa todos los días** (4:30, `AccountSweep`): cierra, como lo haría el evento perdido, las
  cuentas abiertas de quien ya no cursa y las de una cohorte archivada. Si `courses` falla, o la
  cohorte está dada de baja, no toca nada. No tiene endpoint para correrlo a mano.
- Cuenta propia: `GET /api/v1/economy/cohorts/{cohortId}/accounts/me` →
  `{cohortId, studentId, balance, lives, reservedLives, maxLives, status, closedAt}`.
- Movimientos propios: `GET .../accounts/me/coin-movements` (tipo, monto con signo, saldo que dejó,
  texto, `reversalOf`, `voided`) y `GET .../accounts/me/life-movements` (tipo, cantidad, vidas que
  dejó). Paginados (`page`, `size` hasta 100), del más nuevo al más viejo.
- Cuentas de la cohorte: `GET .../accounts` y `GET .../accounts/{studentId}`, con nombre, apellido
  y legajo del padrón de `courses`.
- Movimientos de un alumno: `GET .../accounts/{studentId}/coin-movements` y `.../life-movements`.
- **Vidas en juego** (solo por el `spi`, para `challenges`): `ChallengeStakes.stakeLife` reserva una
  vida para un intento (`reservedLives` sube, las vidas no); `settle` la pierde si desaprueba
  (asiento `CHALLENGE_DEBIT` de -1) o la libera y paga el premio si aprueba (`CHALLENGE_CREDIT`,
  cortado en el saldo máximo); `releaseLife` la libera sin asiento si se cancela. Cada intento se
  liquida una sola vez (`economy_settlement`), aunque no haya movido nada: la segunda devuelve lo
  mismo. Archivar o retirar libera las vidas en juego.
- **Ajuste por nota corregida** (solo por el `spi`, todavía sin quién lo llame ni endpoint):
  `ChallengeStakes.adjust` acomoda las monedas y la vida de un intento cuando su veredicto cambia: lo que
  corresponde menos lo que el intento ya tiene pagado (`CHALLENGE_ADJUST_CREDIT` cortado en el saldo
  máximo, o `CHALLENGE_ADJUST_DEBIT` cortado en el saldo disponible). Deja constancia por revisión
  (`economy_settlement_adjustment`) aunque no mueva nada; la misma revisión con otro contenido es
  409, y la cuenta cerrada, también. De vidas mueve como mucho una (`CHALLENGE_ADJUST_CREDIT` o
  `CHALLENGE_ADJUST_DEBIT` de ±1) para dejar el intento como pide `lifeOutcome`: no saca una
  reservada, no pasa el máximo y no toca la que liberó un retiro, una cancelación o `keepLife`
  (`settle` de un desaprobado cuyo desafío ya estaba aprobado: la reserva queda `ALREADY_PASSED`).
- Desde otros módulos (`economy.spi`): `EconomyAccounts.find` (lectura), `EconomyLedger.charge`
  (cobro), `creditPurchasedLives` (vidas compradas, todas o ninguna hasta `max_lives`),
  `deliverItem` (ver [`inventario.md`](inventario.md)). Todos piden la transacción de quien llama,
  que tiene que poder escribir. La misma referencia de vidas compradas con otra cantidad es 409.
- Eventos después del commit (`economy.spi.event`): `CoinsMoved` (con `actorId`: quien hizo el
  ajuste o la anulación, `null` en una compra o un premio), `LivesMoved` y `LivesExhausted` (cuando
  un asiento deja las vidas en 0, una vez por asiento; reservar la última no avisa).

## Cómo se llega

Pantalla: la billetera del front en modo monolito muestra saldo, XP y movimientos con estas rutas.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permiso | Qué puede |
|---|---|---|
| Alumno | `economy.accounts.self` | Su cuenta y sus movimientos, en una cohorte que cursa o que se archivó mientras la cursaba |
| Docente o gestor con papel en la cohorte (también solo lectura) | `economy.accounts.read` | Las cuentas de la cohorte, sin movimientos |
| Administrador | `economy.accounts.read` y `economy.accounts.read-all` | Las cuentas y los movimientos de cualquier alumno de su organización |

Una cohorte que no existe o es de otra organización responde 404; una de la organización donde no
tiene papel, 403. El alumno que no cursa la cohorte (pendiente, retirado, de otra cohorte) recibe
404, también si fue retirado y después la cohorte se archivó (`PLAN.md` §11 n.º 118 y 125).

Código: `backend/.../economy` (`EconomyAccountController`, `EconomyAccountService`,
`AccountOpener`, `AccountLifecycle`, `AccountSweep`, `infrastructure/AccountSweepJob`, `Ledger`, `EconomySpiService`, `EconomyGuard`; el bloqueo que
relee la fila en `infrastructure/AccountLocking`; el oyente de `courses` en `infrastructure/CoursesEvents`,
que nunca lanza; los permisos en
`domain/EconomyAccess` y `infrastructure/EconomyPermissionGrants`; las tablas en
`db/migration/economy`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`) y `alumno@demo.test` (`alumno.jar`), con una
cohorte activa del docente (ver [`cohortes.md`](cohortes.md)):

```
curl -b alumno.jar -H 'Content-Type: application/json' \
  -d '{"invitationCode":"<código>","studentNumber":"5001"}' http://localhost:8080/api/v1/courses/enrollments
curl -b docente.jar -H 'Content-Type: application/json' -d '{"reason":"ok"}' \
  http://localhost:8080/api/v1/courses/enrollments/<inscripción>/approve
curl -b alumno.jar http://localhost:8080/api/v1/economy/cohorts/<cohorte>/accounts/me
curl -b docente.jar http://localhost:8080/api/v1/economy/cohorts/<cohorte>/accounts
```

Los tests que la recorren son `CuentasEconomiaIT`, `LibroIT`, `EconomiaSpiIT`, `CuentaAseguradaIT`,
`VidasEnJuegoIT`, `AjusteDeLiquidacionIT`, `AjusteDeVidasIT`, `RepasoDeCuentasIT` y `AislamientoEconomiaIT` (todos validan las invariantes con
`EconomyInvariants`), más `EconomyAccessTest`, `AccountTest` y los de `domain/rules`: desde
`backend/`, `./mvnw verify -Dmodulo=economy`.

## Qué prueba que funciona

- Antes de aprobar, `GET .../accounts/me` da 404; después, 200 con `balance` 0 y `lives` igual a
  `initial_lives` de `PAR-12`, y `life-movements` muestra un `INITIAL_CREDIT`.
- En la base: `economy_account` tiene una fila; el saldo es siempre la suma de `economy_coin_entry`
  de la cuenta, y las vidas, la de `economy_life_entry`. Un `UPDATE` o `DELETE` sobre un asiento lo
  rechaza el trigger (`Los asientos de economy_coin_entry no se cambian ni se borran`); un saldo
  negativo, `economy_account_balance_check`.
- Con la cuenta borrada a mano (`DELETE FROM economy_account ...`, posible solo si no tiene
  asientos: con `PAR-12` en 0 vidas iniciales), `GET .../accounts/me` responde 200 y la fila vuelve.
- El alumno que lista las cuentas de la cohorte recibe 403.

## Cuidados

- Las vidas iniciales salen de `PAR-12` de la organización (todavía no por cohorte). Para un
  borde, cambiarlo antes de aprobar: `PUT /api/v1/administration/parameters/PAR-12` con
  `{"value":{"initial_lives":1,"max_lives":3},"reason":"..."}`.
- Los asientos no se borran: para limpiar la base local después de una prueba hace falta
  `SET LOCAL session_replication_role = replica` en la misma transacción, o `docker compose down -v`.
- El alta por el oyente y el primer uso toman 2 conexiones del pool a la vez, y ningún otro pedido
  toma más; el pool y los hilos del servidor van atados en `application.yml` (`PLAN.md` §11 n.º 220).
- La cuenta de una cohorte archivada se ve pero no se mueve: el `spi` responde 409
  `account-closed`.
