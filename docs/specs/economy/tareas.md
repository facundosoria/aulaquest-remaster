# Tareas: cuentas, monedas, vidas e inventario

Identificador para el gate: `economy/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo.
De T3 en adelante van de a una: comparten `economy/application` y `economy/api`. `market/T4` espera
a T4 de esta spec (el `spi`) y `challenges/T4` espera a T8 (vidas en juego y premio). T7 a T9 se
sumaron con la spec de `challenges` y dependen de T4, no de T5 ni de T6: si `challenges` está
esperando, el orden sugerido después de T4 es T7, T8, T9, T5, T6 (siempre de a una).

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/economy/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `economy` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `Coins` (lee y valida un monto: positivo, hasta dos decimales, hasta un tope; el
  saldo entre 0 y 9.999.999.999,99), `GrantConcepts` (la lista del viejo con su texto y para qué
  operación vale cada uno; el motivo solo con `OTHER`, obligatorio con él y de hasta 100 caracteres
  ya recortado), `GrantLimits` (de 1 a 200 alumnos sin repetir, monto hasta 1.000.000) y `LivesCap`
  (cuántas vidas entran hasta el máximo; en modo compra, si entran todas o ninguna).
- **Listo cuando:** `CoinsTest`, `GrantConceptsTest`, `GrantLimitsTest` y `LivesCapTest` en verde
  + gate en verde.
- **Evidencia:** nombres de los tests y los casos de borde: 0,01 sí y 0 no; 1.000.000 sí y
  1.000.000,01 no; tres decimales no; saldo 9.999.999.999,99 sí y un centavo más no; motivo de 100
  sí y 101 no (también 100 en hangul); 200 alumnos sí y 201 no; un id repetido no; 2 vidas con 1 de
  3 sí y con 2 de 3 no en modo compra; fuera de compra, 2 con 2 de 3 entra 1.

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/economy/domain` (menos `domain/rules`), `economy/infrastructure`,
  `db/migration/economy`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, `spi`
- **Qué hacer:** la migración con las cinco tablas del plan, sus `CHECK`, sus únicos, la función
  `economy_reject_ledger_change()` y los dos triggers; las entities (`Account`, `CoinEntry` y
  `LifeEntry` con `@Immutable`, `CoinGrant`, `Item`), todas con `@TenantId`; `Account` sabe
  acreditar y debitar sin quedar negativa ni pasar el máximo, cerrarse y reabrirse; los puertos en
  `domain/port`, con la cuenta por id y por cohorte y alumno, bloqueada (`PESSIMISTIC_WRITE`).
- **Listo cuando:** `AccountTest` e `ItemTest` en verde; la aplicación arranca sobre la base vacía
  (Hibernate valida el esquema); las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; las tablas, sus columnas y los dos triggers en la base local
  (`\d economy_coin_entry`); rotura a propósito: sacar `@TenantId` de una entity (falla
  `DataOwnershipTest`).
- **Ojo:** los enums que va a nombrar el `spi` (`ItemKind`, `ChallengeScope`, `ConsumptionRule`) se
  definen en `economy/spi` y no en `domain`, como hizo `courses/T3` con `CohortStatus`. Esta tarea
  puede crear esos tres archivos en `economy/spi`, y nada más ahí.

## T3 — Cuentas

- **Depende de:** T1, T2
- **Puede tocar:** `backend/**/economy/**` (menos `spi`, salvo lo que dice T2),
  `platform/spi/error/ProblemType.java` (solo una sección economy nueva),
  `testsupport/PostgresTestConfiguration.java` (solo para registrar oyentes o sondas de prueba de
  `economy`), tests de `economy`
- **No puede tocar:** otros módulos (`courses`, `administration` e `identity` se usan por su `spi`
  sin cambiarlos)
- **Qué hacer:** los oyentes de `StudentEnrolled`, `StudentUnenrolled` y `CohortArchived` (después
  del commit, transacción nueva, idempotentes) que abren con `PAR-12`, cierran, reabren y archivan;
  `EconomyAccess` (permiso más papel, una sola clase); `EconomyPermissions` y su `PermissionGrants`;
  los cuatro tipos de error; `GET /accounts/me`, `GET /accounts` y `GET /accounts/{studentId}`.
  Comprobar qué pasa si un oyente lanza (Riesgos del plan) y anotarlo.
- **Listo cuando:** criterios 1 a 4 + la parte de cuentas del 20 + gate en verde.
- **Evidencia:** resultado de `CuentasEconomiaIT` y `EconomyAccessTest` (la tabla "Quién puede qué"
  con los permisos reales de cada rol); con `curl` contra la app levantada en `local`: el docente
  de `demo` aprueba la inscripción del alumno, el alumno pide su cuenta (0 monedas, las vidas de
  `PAR-12`), el docente lista las cuentas de la cohorte, otro alumno recibe 403; y qué respondió el
  pedido del docente con un oyente que lanza.

## T4 — El libro y el `spi`

- **Depende de:** T3
- **Puede tocar:** `backend/**/economy/**`, `testsupport/PostgresTestConfiguration.java` (como T3),
  tests de `economy`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `application/Ledger`, el único que escribe asientos y cambia saldo o vidas (plan,
  "Enfoque"); `EconomyAccounts` y `EconomyLedger` del plan, con `Propagation.MANDATORY`; los
  eventos `CoinsMoved` y `LivesMoved`; el `package-info` del `spi` con qué devuelve cada cosa, qué
  lanza y la regla de que la cuenta es lo último que se bloquea; `EconomyInvariants` en los tests de
  `economy`.
- **Listo cuando:** criterios 5 a 10, 17 a 19 y la parte del `spi` del 20 + gate en verde.
- **Evidencia:** resultado de `LibroIT` y `EconomiaSpiIT`; la salida de la carrera de dos cobros
  (uno 409, saldo 40, un asiento); el error de la base al `UPDATE` de un asiento y al saldo
  negativo. Roturas a propósito: cobrar sin bloquear la cuenta (la carrera deja dos débitos o un
  saldo que no es la suma del libro) y sacar el `CHECK` del saldo (el criterio 8 falla).

## T5 — Ajuste manual y anulación

- **Depende de:** T4
- **Puede tocar:** `backend/**/economy/**` (menos `spi`), tests de `economy`
- **No puede tocar:** otros módulos, `ProblemType`, `economy/spi`
- **Qué hacer:** `GET /coin-grants/concepts`, `POST /coin-grants` y `POST
  /coin-grants/entries/{entryId}/void` del plan, todo por el `Ledger`; las cuentas se bloquean en
  orden de id; el pedido repetido por `grantId` o `voidId` devuelve lo mismo.
- **Listo cuando:** criterios 11 a 16 + gate en verde.
- **Evidencia:** resultado de `AjustesIT`; con `curl` contra `demo`: el docente da 50 con
  `CLASS_PARTICIPATION` (201), repite el pedido (200, sin asiento nuevo), quita 1.000 a un alumno con
  menos (saltado `INSUFFICIENT_FUNDS`), anula el crédito (201, asiento `REVERSAL`), el gestor recibe
  403.

## T6 — Movimientos, inventario, mapa y cierre

- **Depende de:** T5
- **Puede tocar:** `backend/**/economy/**` (menos `spi`), tests de `economy`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos
- **Qué hacer:** los listados de movimientos de monedas y de vidas y del inventario, propios y de un
  alumno para el administrador; las entradas del mapa (`cuenta-economia.md`, `ajuste-manual.md`,
  `inventario.md`) y sus filas en el `README`; `AislamientoEconomiaIT` completo. Si T7 a T9 ya
  están, el mapa cuenta también la cuenta asegurada, las vidas en juego y `LivesExhausted`; si no, lo
  suma la última de ellas.
- **Listo cuando:** criterio 20 completo, los listados de los criterios 1, 12, 16 y 17 se ven por la
  API + gate en verde con el backend completo.
- **Evidencia:** resultado de `AislamientoEconomiaIT`; con `curl` contra `demo`: el alumno ve sus
  movimientos (el `INITIAL_CREDIT`, el ajuste y su anulación) y su inventario; el docente recibe 403
  en los movimientos de un alumno y el administrador los ve; tiempo del gate.

## T7 — Cuenta asegurada al primer uso

- **Depende de:** T4
- **Puede tocar:** `backend/**/economy/**` (menos `spi`), tests de `economy`
- **No puede tocar:** otros módulos, `ProblemType`, `economy/spi`
- **Qué hacer:** `application/AccountOpener.ensure` (plan, "Enfoque"): el único que abre o reabre
  una cuenta. Lo usan el oyente de `StudentEnrolled` (en vez de abrir por su cuenta), cada método de
  `EconomyLedger` antes de pasar por el `Ledger`, y `GET /accounts/me`. Pregunta a
  `courses.spi.CohortMemberships.isValidatedStudent` y a `CohortDirectory` (no archivada); abre en
  `REQUIRES_NEW` y, si pierde contra el único, vuelve a leer.
- **Listo cuando:** criterios 21 a 24 + los criterios 1, 2 y 17 a 19 siguen en verde + gate en
  verde.
- **Evidencia:** resultado de `CuentaAseguradaIT`; la salida de la carrera del criterio 22 (una
  cuenta, dos movimientos); con `curl` contra `demo`: con la cuenta del alumno borrada a mano en la
  base local (`DELETE` en `psql`, con `PAR-12` en 0 vidas iniciales), `GET /accounts/me` responde
  200 y la cuenta vuelve. Roturas a propósito: no preguntar a `courses` (el criterio 23 falla: se
  crea la cuenta de un alumno pendiente) y crear sin `REQUIRES_NEW` ni releer (el criterio 22 falla).
  Medir cuántas conexiones toma un primer uso y anotarlo en "Riesgos" del plan.

## T8 — Vidas en juego y premio de un desafío

- **Depende de:** T7
- **Puede tocar:** `backend/**/economy/**`, `platform/spi/error/ProblemType.java` (solo sumar
  `no-lives-left` en la sección economy), `db/migration/economy` (una migración nueva; la primera no
  se edita), `testsupport/PostgresTestConfiguration.java` (solo para registrar sondas u oyentes de
  prueba de `economy`), tests de `economy`
- **No puede tocar:** otros módulos
- **Qué hacer:** la segunda migración del plan (`reserved_lives`, `economy_life_hold`, los tipos
  `CHALLENGE_CREDIT` y `CHALLENGE_DEBIT` en los `CHECK` de signo); `ChallengeStakes` y sus records en
  `economy.spi` con `Propagation.MANDATORY`, todo por el `Ledger` y por `AccountOpener`; `AccountView`
  y `AccountResponse` con `reservedLives`; el oyente de `StudentUnenrolled` y el de `CohortArchived`
  liberan las reservas pendientes (`ACCOUNT_CLOSED`); `EconomyInvariants` suma "reservadas = reservas
  pendientes ≤ vidas"; el `package-info` del `spi` con qué devuelve y qué lanza cada método.
- **Listo cuando:** criterios 25 a 30 (salvo `LivesExhausted` en el 26 y el 30, que es T9) +
  criterio 5 con las reservas + gate en verde.
- **Evidencia:** resultado de `VidasEnJuegoIT` con `EconomyInvariants`; la salida de dos reservas a
  la vez para intentos distintos sobre una cuenta con 1 vida (una pasa, otra `no-lives-left`).
  Roturas a propósito: liquidar dos veces el mismo intento sin mirar la reserva (el criterio 26 deja
  dos asientos) y reservar sin bloquear la cuenta (la carrera deja `reserved_lives` en 2 con 1 vida,
  y el `CHECK` de la base lo frena: anotar qué error queda).

## T9 — Aviso de vidas agotadas

- **Depende de:** T8
- **Puede tocar:** `backend/**/economy/**`, `testsupport/PostgresTestConfiguration.java` (como T8),
  tests de `economy`; si T6 ya está, `docs/mapa-funcionalidades/cuenta-economia.md` (para sumar lo de
  T7 a T9)
- **No puede tocar:** otros módulos, `ProblemType`, `docs/specs/reporting/`
- **Qué hacer:** `economy.spi.event.LivesExhausted(organizationId, cohortId, studentId, entryId,
  occurredAt)`, publicado por el `Ledger` cuando un asiento deja las vidas en 0, una vez por asiento,
  después del commit; su línea en el `package-info` del `spi`. El oyente de `reporting` es una tarea
  de `reporting` (huecos del plan, n.º 2): no se escribe acá.
- **Listo cuando:** criterios 26 (la parte del evento), 30 y 31 + gate en verde (con el backend
  completo si es la última tarea de la spec).
- **Evidencia:** resultado de `VidasEnJuegoIT` con el oyente de prueba (un evento con el desafío
  desaprobado que deja 0; ninguno al reservar la última vida ni con la transacción deshecha). Rotura a
  propósito: publicar al reservar (falla el criterio 31).

