# Economy: cuentas, monedas, vidas e inventario

Primera spec de `economy` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la cuenta
de cada alumno en cada cohorte, su libro de monedas y de vidas, los ajustes a mano del docente, el
inventario de lo que compró y lo que los demás módulos necesitan para cobrar y acreditar. Sale de
`services/accounting`, que es demasiado grande para una sola spec: las siguientes están al final de
"Fuera de alcance".

Rutas del sistema viejo: `acc/` es `services/accounting/src/main/java/ar/edu/utn/frc/tup/p4/`,
`acc-mig/` es `services/accounting/src/main/resources/db/migration/`, `acc-props` es
`services/accounting/src/main/resources/application.properties` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/accounting` responde "cuánto tiene el alumno y por qué". El núcleo
del libro está bien (`PLAN.md` §8), pero casi todo lo que escribe llega por Kafka: la cuenta se abre
con un evento de Cursos (`acc/listeners/accounts/CoursesEventsListener.java:55`), la compra del
Mercado es una saga de reservas en dos fases (`acc/controllers/coinholds/CoinHoldCommandController.java:54-81`,
`acc/listeners/coinholds/HoldCommandsInboundHandler.java:36-44`), el ítem comprado llega con otro
evento (`acc/listeners/inventory/ItemConfirmedInboundHandler.java:27-55`) y cada asiento publica su
evento por outbox. Para sostener eso tiene eventos procesados, reintentos, cartas muertas, trabajos
que vencen reservas y conciliaciones nocturnas. Son 891 archivos y 64.917 líneas de producción, y 76 migraciones.

El backend nuevo no tiene monedas ni vidas. Sin ellas no hay mercado (`market`), ni premio por
desafío (`challenges`), ni vidas en juego.

## Qué se quiere lograr

- Cuando un alumno queda validado en una cohorte, tiene una cuenta en esa cohorte con 0 monedas y
  las vidas iniciales de la organización. Si lo retiran, la cuenta se cierra; si vuelve, se reabre
  con lo que tenía. Cuando la cohorte se archiva, la cuenta queda cerrada para siempre.
- El alumno ve su saldo, sus vidas, sus movimientos y su inventario en cada cohorte.
- El docente ve las cuentas de las cohortes que da, y les da o les quita monedas a uno o varios
  alumnos con un concepto; puede anular un ajuste suyo. El administrador, en cualquier cohorte de su
  organización.
- Cada moneda y cada vida que se mueve queda en un libro que no se edita ni se borra. El saldo
  guardado en la cuenta siempre es la suma del libro y **nunca es negativo**.
- Los demás módulos cobran, acreditan y entregan ítems por el `spi` de `economy`, dentro de su
  propia transacción: si su operación se deshace, el movimiento también.
- Un intento de `challenges` puede poner una vida en juego: queda reservada mientras dura y, al
  cerrarlo, se descuenta si lo desaprobó o se libera. Aprobar un desafío por primera vez acredita
  sus monedas. Cuando un alumno pierde su última vida, `economy` lo avisa con un evento.
- Si el aviso de `courses` que abre la cuenta se perdió, la cuenta igual aparece la primera vez que
  se la usa, siempre que `courses` confirme que el alumno cursa.

## Fuera de alcance

Specs siguientes de `economy`, en este orden sugerido:

1. `economy-items` (con `challenges-items`): equipar ítems
   (`acc/controllers/inventory/InventoryEquipmentController.java:44-60`), el escudo, los
   multiplicadores, los ítems que vencen por tiempo y la rectificación de un resultado
   (`acc/services/impl/challenges/ChallengeResultRectifier.java`). La recuperación de vidas por
   desafío llega con `roadmap` (`acc/services/impl/challenges/ChallengeAttemptSettler.java:269-284`).
   *Ya no está afuera:* la vida en juego, el premio en monedas de un desafío y el aviso de "vidas
   agotadas" entran en esta spec (tareas T7 a T9), escritos junto con `docs/specs/challenges/`.
2. `economy-reservas` (con las subastas y las compras colectivas de `market`): reservas de monedas
   que duran días (`acc-mig/V5__create_coin_holds.sql:7-39`), el saldo reservado y el cobro en lote
   de una compra colectiva (`acc/services/coinholds/CollectiveChargeService.java:8-29`).
3. `economy-reportes`: resumen y serie de una cohorte y de la organización
   (`acc/controllers/accounts/CourseEconomyController.java:68-176`,
   `acc/controllers/accounts/PlatformEconomyController.java:53-56`), el ranking
   (`acc/controllers/accounts/AccountController.java:55-60`), la auditoría de una cuenta
   (`acc/controllers/audit/AuditTrailController.java:53-61`) y el historial de ítems.

Van a otros módulos: el premio en monedas del minijuego de cofres lo pide `roadmap` (ola C;
`acc/controllers/coins/ChestRewardController.java:46-49`); el premio de un cofre comprado, con los
cofres de `market`.

Desaparecen:

- **La saga de compra.** En un solo proceso, cobrar y entregar es una transacción: no hacen falta
  reservas de compra directa, su vencimiento a los 300 s (`acc-props:130`), su confirmación ni la
  devolución de un ítem que no se pudo acreditar.
- Kafka, outbox, eventos procesados, reintentos y cartas muertas
  (`acc/services/messaging/ConsumerRetryPolicy.java:27-36`).
- **Las conciliaciones** nocturnas de monedas, vidas y reservas, que solo diagnosticaban
  (`acc/services/coins/BalanceReconciliationService.java:10-13`, `acc-props:115-117`): pasan a ser una
  invariante que comprueban los tests (`PLAN.md` §6).
- Las tablas espejo de auditoría con triggers (`acc-mig/V9__create_audit_tables.sql:1-6`).
- **El casino**: ya rechazaba sus reservas (`acc/services/impl/coinholds/HoldTransactionServiceImpl.java:81-84`)
  y su evento iba a cartas muertas (`acc/services/messaging/OwnedInboundTypes.java:35-36`).
- La reversión administrativa por evento: estaba apagada (`acc-props:69-73`) y el permiso
  `accounting.coins.reverse` (`reg:1563-1570`) no lo usa ningún controller. La anulación de un
  ajuste manual sí queda.
- El destino "toda la cohorte" de un ajuste manual: estaba apagado (`acc-props:102`).
- Los endpoints para servicios (`public-detail`, `lives-availability`, `holds`, `life-holds`,
  `equip-summary` por scope) y el `ping`.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Cuenta**

- Una por alumno y cohorte (`acc-mig/V1__create_student_accounts.sql:24`). Se abre cuando la
  inscripción queda validada (`StudentEnrolled` de `courses`), como el viejo con `STUDENT_ENROLLED`
  (`acc/listeners/accounts/CoursesEventsListener.java:55`).
- Nace con 0 monedas (`acc/entity/accounts/StudentAccountEntity.java:144-145`) y con las vidas
  iniciales de `PAR-12` (`initial_lives`), que quedan como primer asiento del libro de vidas
  (`acc/services/impl/lives/InitialLivesAdapter.java:45-51`).
- *Cambia:* `PAR-12` se lee de `administration.spi.Parameters`, el valor de la organización. El
  viejo lo pedía por cohorte a Cursos (`acc/services/impl/accounts/CourseLifeParametersClient.java:24-26`);
  el valor por cohorte llega con `courses-configuracion`.
- **Retiro** (`StudentUnenrolled`): la cuenta se cierra, si `courses` confirma que ya no cursa, y no admite movimientos
  (`acc/services/impl/accounts/AccountLifecycleServiceImpl.java:143`). Si el alumno vuelve a quedar
  validado, la misma cuenta se reabre con su saldo y sus vidas (`:117`).
- **Archivo** (`CohortArchived`): todas las cuentas de la cohorte quedan cerradas para siempre; no se
  reabren (`AccountLifecycleServiceImpl.java:105-106`).
- Una cuenta cerrada se sigue viendo.
- **Se asegura al primer uso.** El evento de `courses` llega después del commit y, si el oyente
  falla, no hay reintento (no hay outbox entre módulos, `PLAN.md` §5). Por eso, antes de mover
  monedas o vidas por el `spi` y cuando el alumno pide su cuenta: si la cuenta no existe, o está
  cerrada por retiro, y `courses.spi.CohortMemberships.isValidatedStudent` dice que el alumno cursa
  (y la cohorte no está archivada), se abre o se reabre en ese momento, igual que con el evento y sin
  duplicarla. Si `courses` dice que no cursa, no se crea nada (404). Una cuenta archivada nunca se
  reabre. *Cambia:* el viejo dependía de Kafka con reintentos
  (`acc/services/messaging/ConsumerRetryPolicy.java:27-36`).

**Monedas**

- Montos con dos decimales (`acc-mig/V1__create_student_accounts.sql:10-11`). El saldo va de 0 a
  9.999.999.999,99 (`acc/services/impl/coins/CoinBalances.java:9`).
- Cada movimiento es un asiento del libro con su tipo, su monto con signo, el saldo que deja, la
  referencia que lo causó y, si es una anulación, el asiento que anula
  (`acc-mig/V2__create_coins_ledgers.sql:4-34`). Ningún asiento se edita ni se borra
  (`acc-mig/V20261117184244__ledgers_db_immutability.sql:80-94`).
- El saldo de la cuenta se guarda y se cambia en la misma transacción que el asiento
  (`acc-mig/V1__create_student_accounts.sql:33-35`).
- La misma referencia no se cobra ni se acredita dos veces: hay un único por cuenta, tipo y
  referencia, como los del viejo (`acc-mig/V20261104200000__coins_ledgers_manual_grant.sql:36-38`,
  `acc-mig/V5__create_coin_holds.sql:27`). Un asiento se anula una sola vez
  (`acc-mig/V2__create_coins_ledgers.sql:21`).
- *Cambia:* **el saldo nunca es negativo**, tampoco por una anulación. El viejo lo permitía a
  propósito por reversiones (`acc-mig/V1__create_student_accounts.sql:31`). Un débito o una
  anulación que lo dejaría negativo se rechaza (409) y no cambia nada.
- *Cambia:* no hay saldo reservado hasta `economy-reservas`: lo disponible es el saldo.

**Vidas**

- Las vidas de la cuenta son la suma del libro de vidas y nunca son negativas
  (`acc-mig/V1__create_student_accounts.sql:28`, `acc-mig/V3__create_lives_ledgers.sql:31`).
- El máximo es `max_lives` de `PAR-12`. Al acreditar se corta en el máximo
  (`acc/entity/accounts/StudentAccountEntity.java:272-276`), salvo en una compra: ahí, si las vidas
  compradas pasan el máximo, la compra se rechaza entera, como el control previo del mercado viejo
  (`services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/PurchaseValidationServiceImpl.java:137-142`).
- Las vidas se mueven al abrir la cuenta, al comprar y en un desafío (abajo). Recuperarlas por
  desafío llega con `roadmap`.

**Vidas en juego y premio de un desafío** (para `challenges`, por `economy.spi.ChallengeStakes`)

- **Reservar:** al abrir un intento que pone una vida en juego, `challenges` reserva una. Las vidas
  disponibles son las vidas menos las reservadas (`acc/services/impl/lifeholds/LifeHoldTransactionServiceImpl.java:86`);
  sin una disponible, 409 `no-lives-left` (`:87-88`). Una reserva por intento; pedirla otra vez para
  el mismo intento devuelve la misma. La reserva no escribe asiento: las vidas no cambian.
- **Liquidar desaprobado:** la reserva se cumple y se escribe un asiento `CHALLENGE_DEBIT` de -1: las
  vidas y las reservadas bajan en 1 (`acc/services/impl/challenges/ChallengeAttemptSettler.java:186-198`).
  Sin reserva, no pasa nada con las vidas.
- **Liquidar aprobado:** la reserva se libera sin asiento (`ChallengeAttemptSettler.java:82-83`,
  `:123-131`) y, si las monedas son más de 0, se acreditan con un asiento `CHALLENGE_CREDIT` con
  referencia al intento (`:149-163`). Si el crédito pasaría el máximo de saldo, se acredita hasta el
  máximo. Con 0 monedas no hay asiento (`:102-106`).
- **Liberar:** un intento cancelado libera su reserva sin asiento, aunque la cuenta ya esté cerrada.
  Cerrar una cuenta (retiro o archivo) libera sus reservas pendientes, como el viejo
  (`ACCOUNT_DEACTIVATED`, `acc-mig/V6__create_life_holds.sql:14`).
- Cada intento se liquida una sola vez: liquidarlo otra vez devuelve lo mismo sin mover nada.
- **Vidas agotadas:** cuando un asiento deja las vidas en 0, `economy` publica `LivesExhausted`
  después del commit. Reservar la última vida no es agotarla. *Cambia:* el viejo no tenía ese aviso;
  solo rechazaba la reserva sin vidas (`LifeHoldTransactionServiceImpl.java:86-88`).
- *Cambia:* la reserva no vence ni la libera un trabajo programado
  (`acc/services/impl/challenges/StaleReservationRule.java:41-54`): abrir, cerrar y liquidar el
  intento son transacciones de un mismo proceso.

**Ajuste manual de monedas**

- Un docente o el administrador da o quita monedas a uno o varios alumnos de una cohorte
  (`acc/controllers/coins/CoinGrantController.java:59-104`), con un **concepto** de la lista del
  viejo (`acc/dtos/coins/CoinGrantConcept.java:9-39`): cada concepto vale para dar, para quitar o,
  `OTHER`, para las dos cosas. El motivo escrito va solo con `OTHER`, es obligatorio con él y tiene
  hasta 100 caracteres (`acc/services/impl/coins/CoinGrantServiceImpl.java:108-123`,
  `acc/dtos/coins/CoinGrantRequest.java:32`).
- Monto positivo, con hasta dos decimales y como mucho 1.000.000 por alumno
  (`acc/services/impl/coins/CoinGrantWriter.java:149-150`, valor de fábrica de
  `acc/services/catalog/ParameterCatalog.java:35-37`). Hasta 200 alumnos por operación
  (`acc-props:109`, `CoinGrantWriter.java:152-155`).
- Lleva un id que pone quien lo pide: repetir el pedido con el mismo id devuelve lo mismo; con el
  mismo id y otros datos, 409 (`acc/dtos/coins/CoinGrantRejection.java:8`).
- Se aplica a cada alumno por separado: quien hace el ajuste no se lo da a sí mismo, una cuenta
  cerrada o inexistente se saltea, y quitar más de lo que tiene se saltea; la respuesta dice a quién
  y por qué (`CoinGrantWriter.java:163-183`, `:208`). Si nadie lo recibe, 409
  (`CoinGrantWriter.java:104`). Si un saldo pasaría el máximo, se rechaza todo (`:251`).
- No se hace sobre una cohorte archivada (`CoinGrantWriter.java:99-101`).
- **Anular** un asiento de ajuste escribe un asiento opuesto que lo anula, con un motivo de hasta
  100 caracteres (`acc/dtos/coins/CoinGrantVoidRequest.java:18`). Anular un crédito no toma monedas
  ya gastadas (`acc/services/impl/coins/CoinGrantVoider.java:111-115`). El docente anula solo los
  suyos; el administrador, cualquiera (`CoinGrantVoider.java:94-96`). Tampoco se anula sobre una
  cohorte archivada; el mismo id de anulación ya usado devuelve lo mismo (`CoinGrantVoider.java:82-87`).

**Inventario**

- Un ítem es de una cuenta y lo crea una compra del mercado, una vez por orden
  (`acc-mig/V20261011010000__inventory_items_account_order_unique.sql:2`). Tipos: escudo, multiplicador
  de XP y multiplicador de monedas (`services/market/src/main/resources/db/migration/V1__baseline.sql:35-36`;
  la vida no es ítem: suma vidas).
- Copia del ofrecimiento lo que necesita para usarse después: efecto, nombre, cargas o duración,
  multiplicador, en qué desafíos vale, si vale en exámenes y cuándo se consume
  (`acc/entity/inventory/InventoryItemEntity.java:87-191`).
- En esta spec un ítem nace disponible y solo se lista. Equiparlo, reservarlo, consumirlo y
  vencerlo llega con `economy-items`.

**Quién puede qué** (del catálogo viejo, `reg:1549-1662`; papel = asignación en la cohorte, de
`courses.spi.CohortMemberships`)

En el viejo, el personal veía una cuenta si era administrador o si, siendo docente o gestor, daba la
cohorte (`acc/services/impl/accounts/AccountAuthorizationServiceImpl.java:117-125`); el alumno veía
solo la suya, con su rol de alumno (`:106-111`). El ajuste manual lo hacían el administrador en
cualquier cohorte de su organización y el docente con escritura en la cohorte (`:94-101`); el gestor
no (`acc-props:100`).

| Acción | Quién |
|---|---|
| Ver la cuenta propia, sus movimientos de monedas y vidas, y su inventario | el alumno, en una cohorte donde tiene cuenta (`reg:1628`, `:1635`, `:1642`, `:1656`) |
| Ver las cuentas de una cohorte y la de un alumno (saldo y vidas) | cualquier papel en la cohorte, también solo lectura; o administrador, en cualquiera (`reg:1549`, `AccountAuthorizationServiceImpl.java:117-125`) |
| Ver los movimientos y el inventario de un alumno | administrador (`reg:1556`, `:1579`, `:1586`) |
| Dar o quitar monedas, ver los conceptos | docente con papel de gestor o docente en la cohorte; o administrador, en cualquiera (`reg:1571`, `AccountAuthorizationServiceImpl.java:94-101`) |
| Anular un ajuste | quien lo hizo, con el mismo permiso; el administrador, cualquiera (`CoinGrantVoider.java:94-96`) |

## Criterios de aceptación

**Cuenta**

1. Dado un alumno cuya inscripción se aprueba, cuando pide su cuenta en esa cohorte, entonces tiene
   0 monedas y las vidas iniciales de `PAR-12` de la organización, con un asiento `INITIAL_CREDIT`
   en su libro de vidas.
2. Dada una cuenta con saldo, cuando el docente retira al alumno, entonces la cuenta queda cerrada y
   un ajuste sobre ella se saltea con `ACCOUNT_CLOSED`; cuando el alumno se vuelve a inscribir y lo
   aprueban, la misma cuenta se reabre con el mismo saldo y las mismas vidas, sin asiento nuevo.
3. Dada una cohorte que se archiva, entonces sus cuentas quedan cerradas; ninguna se reabre y un
   ajuste sobre la cohorte responde 409.
4. Dado un alumno, cuando pide la cuenta de una cohorte que no cursa, recibe 404; cuando
   pide la cuenta de otro alumno, 403. Retirado, recibe 404 también después de que la cohorte se
   archive; quien cursaba al archivar sigue viendo la suya (criterio 36).

**Libro de monedas y saldo**

5. Dado cualquier flujo de los tests de integración de esta spec, al terminar, para cada cuenta
   tocada: el saldo es la suma de sus asientos, el saldo que dejó el último asiento es el saldo de
   la cuenta, las vidas son la suma del libro de vidas, y las reservadas son las reservas pendientes
   y nunca más que las vidas.
6. Dada una cuenta con 100 monedas, cuando se le quitan 150 (ajuste o cobro por el `spi`), entonces
   el ajuste se saltea con `INSUFFICIENT_FUNDS` (o el cobro responde 409 `insufficient-funds`), el
   saldo sigue en 100 y no hay asiento nuevo.
7. Dada una cuenta con 100 monedas, cuando dos cobros de 60 llegan a la vez, entonces uno pasa y el
   otro recibe 409 `insufficient-funds`; el saldo queda en 40 y hay un solo asiento de débito.
8. Dada una cuenta, cuando se intenta dejar su saldo en negativo sin pasar por las reglas (un
   `UPDATE` desde el test), entonces la base lo rechaza.
9. Dado un asiento, cuando se intenta cambiarlo o borrarlo desde el test, entonces la base lo
   rechaza.
10. Dada la misma referencia cobrada dos veces por el `spi`, entonces hay un solo asiento y la
    segunda llamada devuelve el mismo.
11. Dada una cuenta con 9.999.999.999,00 monedas, cuando se le dan 1, entonces se rechaza todo el
    ajuste con 409 `balance-limit` y no cambia nada.

**Ajuste manual**

12. Dado un docente con papel en la cohorte, cuando da 50 monedas con el concepto
    `CLASS_PARTICIPATION` a dos alumnos, entonces recibe 201 con los dos aplicados, cada uno tiene un
    asiento `MANUAL_GRANT_CREDIT` de 50 con el texto del concepto, y repetir el pedido con el mismo
    id devuelve lo mismo sin asientos nuevos. El mismo id con otro monto, 409.
13. Dado un concepto que no vale para la operación, el motivo sin `OTHER`, `OTHER` sin motivo, un
    motivo de 101 caracteres, un monto de 0, de 1.000.000,01 o con tres decimales, una lista vacía o
    de 201 alumnos, entonces recibe 400. Con 100 caracteres, 1.000.000 y 200 alumnos, pasa.
14. Dado un ajuste donde el docente se incluye a sí mismo, un alumno sin cuenta y otro con saldo
    menor a lo que se le quita, entonces esos se saltean con su motivo y los demás se aplican; si
    ninguno se aplica, 409.
15. Dado un docente de solo lectura, un docente sin papel, un gestor o un alumno, cuando intentan un
    ajuste, entonces reciben 403. El administrador sin papel, 201.
16. Dado un crédito de 50 que el alumno ya gastó en parte, cuando el docente lo anula, entonces
    recibe 409 y nada cambia; sin gastar, la anulación deja un asiento `REVERSAL` de -50 que apunta
    al original, y anularlo otra vez da 409. Otro docente recibe 403 al anularlo; el administrador
    puede.

**Inventario y uso desde otros módulos**

17. Dado un módulo que entrega un ítem por el `spi` con una orden, entonces el alumno lo ve en su
    inventario como disponible, con sus cargas o su duración; entregarlo otra vez con la misma orden
    devuelve el mismo ítem.
18. Dada una organización con `PAR-12` en `{initial_lives: 1, max_lives: 3}` (cambiado por la API
    de `administration` antes de inscribir), cuando un módulo acredita 2 vidas en modo compra a una
    cuenta nueva (1 de 3), entonces pasa y deja un asiento `PURCHASE_CREDIT` de 2; cuando acredita 1
    más (3 de 3), recibe 409 `life-cap-reached` y nada cambia. En esta spec las vidas no bajan: el
    borde se arma con el parámetro.
19. Dado un cobro por el `spi` dentro de una transacción que después se deshace, entonces no queda
    asiento ni cambia el saldo, y no se publica `CoinsMoved`.

**Aislamiento**

20. Dadas dos organizaciones, cuando una pide una cuenta, los movimientos o el inventario de una
    cohorte de la otra, entonces recibe 404; el `spi` desde la otra organización no encuentra la
    cuenta.

**Cuenta asegurada al primer uso**

21. Dado un alumno validado sin cuenta (con `PAR-12` en 0 vidas iniciales, el test borra la cuenta
    que abrió el oyente, que no tiene asientos), cuando pide su cuenta, entonces recibe 200 con 0
    monedas y una cuenta nueva; cuando, en cambio, un módulo le acredita vidas compradas por el `spi`,
    la cuenta se abre y el crédito pasa.
22. Dados dos primeros usos a la vez sobre la misma cuenta que no existe, entonces queda una sola
    cuenta y los dos movimientos pasan.
23. Dado un alumno con la inscripción pendiente, retirada o de otra cohorte, sin cuenta, cuando pide
    su cuenta o un módulo le cobra, entonces recibe 404 (`NOT_FOUND` por el `spi`) y no se crea nada.
24. Dada una cuenta cerrada por retiro de un alumno que `courses` dice validado (el test la cierra con
    un `UPDATE` desde el test), cuando se la usa, entonces se reabre con su saldo y sus vidas; una
    cuenta archivada no se reabre (409 `account-closed`).

**Vidas en juego y premio de un desafío**

25. Dada una cuenta con 1 vida, cuando `challenges` reserva una para el intento A, entonces las vidas
    siguen en 1 y las disponibles en 0; reservar otra para el intento B responde 409 `no-lives-left`;
    reservar de nuevo para A devuelve la misma reserva.
26. Dada la reserva de A, cuando se liquida desaprobado, entonces hay un asiento `CHALLENGE_DEBIT` de
    -1, las vidas quedan en 0, se publican `LivesMoved` y `LivesExhausted` (una vez), y liquidar A otra
    vez no cambia nada.
27. Dada una cuenta con 3 vidas y la reserva de A, cuando se liquida aprobado con 50 monedas,
    entonces hay un asiento `CHALLENGE_CREDIT` de 50 con referencia a A, las vidas siguen en 3 sin
    asiento y la reserva queda liberada; aprobado con 0 monedas, no hay asiento de monedas.
28. Dada una cuenta con 9.999.999.999,00 monedas, cuando se liquida aprobado con 50, entonces el
    asiento es de 0,99 y el saldo queda en el máximo.
29. Dada la reserva de A, cuando se libera (intento cancelado) o cuando el alumno es retirado,
    entonces la reserva queda liberada sin asiento y las vidas no cambian; liberarla otra vez no hace
    nada.
30. Dada una liquidación dentro de una transacción que después se deshace, entonces no queda asiento
    ni cambia la reserva, y no se publica `LivesExhausted`.
31. Dada una cuenta con 1 vida, cuando se la reserva (quedan 0 disponibles), entonces no se publica
    `LivesExhausted`: las vidas siguen en 1.

**Después de la revisión** (`tareas.md`, "Después de la revisión"; `PLAN.md` §11 n.º 121 a 129)

32. Dada una cuenta con 100 monedas que quien cobra ya leyó en su transacción (por
    `EconomyAccounts.find` o porque la cuenta quedó cargada), cuando otro cobro de 60 se confirma
    entre medio y después quien leyó cobra 60, entonces recibe 409 `insufficient-funds`, el saldo
    queda en 40 y es la suma del libro.
33. Dado un intento sin vida en juego liquidado desaprobado, o aprobado con 0 monedas, o aprobado con
    el saldo ya en el máximo, cuando se liquida otra vez (con otro resultado o después de gastar),
    entonces devuelve lo mismo, marcado como repetido, y no mueve nada.
34. Dada una cuenta cerrada por retiro de un alumno que `courses` dice validado, cuando en una misma
    transacción se libera una reserva y después se compran vidas, entonces la cuenta se reabre, la
    compra pasa y nada se traba.
35. Dado un alumno validado sin cuenta, cuando su primer uso llega mientras un retiro suyo está a
    medio confirmar, entonces el primer uso espera, responde 404 y no queda ninguna cuenta.
36. Dado un alumno retirado de una cohorte que después se archiva, cuando pide su cuenta, sus
    movimientos o su inventario, entonces recibe 404; el personal la ve archivada.
37. Dados dos ajustes a la vez sobre los mismos dos alumnos, pedidos en orden contrario, entonces
    los dos pasan.
38. Los movimientos, el inventario y las cuentas de la cohorte salen del más nuevo al más viejo.
39. Dada una reserva pendiente, cuando la cohorte se archiva, entonces la reserva queda liberada
    (`ACCOUNT_CLOSED`) sin asiento.
40. Dadas vidas compradas con una referencia, cuando la misma referencia llega con otra cantidad,
    entonces 409 `conflict` y no se acredita nada; con la misma cantidad, devuelve el asiento.
41. Dadas dos organizaciones, cuando la segunda usa el `grantId` o el intento que ya usó la primera,
    entonces le va como con uno nuevo (201; la reserva y la liquidación pasan).
42. `CoinsMoved` dice quién hizo el movimiento (`actorId`): el docente o el administrador en un ajuste
    o una anulación, `null` en una compra o un premio.
43. Dado un evento de `courses` que hace fallar al oyente de `economy`, entonces el oyente no lanza:
    registra el evento con sus ids y sigue.
44. Dada una cohorte archivada, cuando se anula un ajuste con un `voidId` nuevo, entonces 409
    `conflict` aunque la cuenta siga abierta; el `voidId` ya usado devuelve su anulación.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
