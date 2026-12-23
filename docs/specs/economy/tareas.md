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

- **Entregado:** `domain/rules`: `Coins` (monto positivo, hasta dos decimales sin contar los ceros
  finales, hasta un tope; saldo de 0 a 9.999.999.999,99; lo que entra hasta el máximo), `GrantConcept`
  (los 16 conceptos del viejo con su texto y para qué operación vale cada uno), `GrantConcepts`
  (motivo solo con `OTHER`, obligatorio con él, hasta 100 caracteres contados en code points ya
  recortado), `GrantLimits` (de 1 a 200 alumnos sin repetir, en el orden del pedido; monto hasta
  1.000.000), `LivesCap` (cuántas entran; en compra, todas o ninguna). `CoinsTest` (12),
  `GrantConceptsTest` (7), `GrantLimitsTest` (5) y `LivesCapTest` (3) pasan. Bordes:
  `un_centavo_pasa_y_queda_con_dos_decimales` y `cero_negativo_o_con_tres_decimales_no_pasa_y_nunca_se_redondea`
  (0,01 sí, 0 no, tres decimales no); `el_monto_va_de_un_centavo_a_un_millon` (1.000.000 sí,
  1.000.000,01 no); `el_tope_justo_pasa_y_un_centavo_mas_no` (9.999.999.999,99 sí y un centavo más
  no); `el_motivo_tiene_hasta_cien_caracteres_tambien_en_hangul` (100 sí, 101 no, 100 en hangul sí);
  `doscientos_alumnos_pasan_y_doscientos_uno_no`; `un_alumno_repetido_o_vacio_no_pasa`;
  `en_una_compra_entran_todas_o_ninguna` (2 con 1 de 3 sí, con 2 de 3 no) y
  `fuera_de_una_compra_se_corta_en_el_maximo` (2 con 2 de 3 entra 1). Gate: ver T9.
- **Roturas a propósito:** `MAX_STUDENTS` en 201: falla `doscientos_alumnos_pasan_y_doscientos_uno_no`.
  El motivo contado en bytes UTF-8: falla `el_motivo_tiene_hasta_cien_caracteres_tambien_en_hangul`.
  Contado en `char` de Java en vez de letras: el hangul no lo ve (una letra es un `char`), así que se
  sumó al mismo test un motivo de 100 letras fuera del plano básico (dos `char` cada una), y con eso
  falla. Restaurado y comparado con la copia (`cmp`).
- **Cambió respecto del plan:** un monto con ceros de más (`1.500`) vale como `1.50` (`PLAN.md` §11
  n.º 114).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `V202612192300__economy_nucleo.sql` con las cinco tablas (`economy_account`,
  `economy_coin_entry`, `economy_life_entry`, `economy_coin_grant`, `economy_item`), sus `CHECK` y
  únicos, la función `economy_reject_ledger_change()` y los triggers `economy_coin_entry_immutable` y
  `economy_life_entry_immutable`. Las entities con `@TenantId` (`Account`, `CoinEntry` y `LifeEntry`
  con `@Immutable`, `CoinGrant`, `Item`), los puertos en `domain/port` (la cuenta por id y por
  cohorte y alumno con `PESSIMISTIC_WRITE`) y sus repositorios en `infrastructure`; `ItemKind`,
  `ChallengeScope` y `ConsumptionRule` en `economy/spi`. `AccountTest` (7) e `ItemTest` (5) pasan; la
  aplicación arranca sobre la base vacía y Hibernate valida el esquema
  (`AulaQuestApplicationIT.flyway_aplica_las_migraciones_sobre_una_base_vacia`); las reglas de
  arquitectura pasan. En la base local, `\d economy_coin_entry` muestra sus `CHECK`
  (`economy_coin_entry_amount_check`, `_balance_check`, `_type_check`, `_sign_check`,
  `_reversal_check`) y `Triggers: economy_coin_entry_immutable BEFORE DELETE OR UPDATE ON
  economy_coin_entry FOR EACH ROW EXECUTE FUNCTION economy_reject_ledger_change()`.
- **Roturas a propósito:** sin `@TenantId` en `CoinEntry`: falla
  `DataOwnershipTest.toda_entity_es_de_una_organizacion_o_se_declara_global`. Restaurado (`cmp`).
- **Cambió respecto del plan:** `economy_coin_grant.skipped` es texto y no `jsonb`, y
  `request_hash` es `varchar(64)` (n.º 110); `economy_account.enrollment_id` admite nulo (n.º 109);
  la entity se llama `EconomyAccount` y el repositorio `EconomyAccountRepository`, porque `identity`
  ya tiene los dos nombres (n.º 119).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `infrastructure/CoursesEvents` (oyentes de `StudentEnrolled`, `StudentUnenrolled` y
  `CohortArchived`, después del commit, en la organización del evento), `AccountLifecycle` (cada uno en
  `REQUIRES_NEW`, idempotentes), `LivesParameters` (`PAR-12`), `EconomyAccess`, `EconomyPermissions`,
  `EconomyPermissionGrants`, `EconomyGuard`, los cinco tipos de error en `ProblemType` y `GET
  /accounts/me`, `GET /accounts` y `GET /accounts/{studentId}` (`EconomyAccountController`,
  `EconomyAccountService`). `CuentasEconomiaIT` (5) y `EconomyAccessTest` (5) pasan: criterio 1
  (`al_aprobar_la_inscripcion_la_cuenta_abre_con_las_vidas_de_par_12`, con `PAR-12` en 2/5), 2
  (`retirar_cierra_la_cuenta_y_volver_la_reabre_igual`), 3
  (`archivar_la_cohorte_cierra_todas_las_cuentas_para_siempre`), 4 y la parte de cuentas del 20
  (`cada_uno_ve_solo_lo_suyo`). `EconomyAccessTest` recorre la tabla "Quién puede qué" con los
  permisos reales de cada rol y cada papel.

  **Un oyente que lanza** (`un_oyente_que_lanza_no_rompe_la_aprobacion`): otro oyente de
  `StudentEnrolled` que lanza después del commit no cambia la respuesta (200) ni impide que `economy`
  abra la cuenta: Spring lo registra (`TransactionSynchronization.afterCompletion threw exception`) y
  sigue con los demás. Anotado en "Riesgos" del plan y en `PLAN.md` §11 n.º 120.

  Con `curl` contra la app en `local` (`demo`): el docente crea una materia y una cohorte, la activa y
  el alumno se inscribe. Antes de aprobar, `GET /accounts/me` del alumno: 404. El docente aprueba
  (200). `GET /accounts/me`: 200 con `balance` 0.00, `lives` 3, `maxLives` 3, `status` `OPEN`. El
  docente lista las cuentas: 200, una, con nombre y legajo 5001. El alumno lista las cuentas: 403.
- **Roturas a propósito:** el retiro no cierra la cuenta: fallan
  `CuentasEconomiaIT.retirar_cierra_la_cuenta_y_volver_la_reabre_igual` y
  `VidasEnJuegoIT.cancelar_o_retirar_libera_la_reserva_sin_asiento`. El alumno retirado ve su cuenta:
  falla `retirar_cierra_la_cuenta_y_volver_la_reabre_igual` (n.º 118). Restaurado (`cmp`).
- **Cambió respecto del plan:** el alumno retirado recibe 404 al pedir su cuenta, como el viejo; la de
  una cohorte archivada la sigue viendo (n.º 118). `EconomyAccountController` y
  `EconomyAccountService` llevan el prefijo por el choque con `identity` (n.º 119).
- **Se amplió lo que puede tocar:** nada (`ProblemType` y `PostgresTestConfiguration` están en la
  lista; los tipos `no-lives-left` de T8 entraron en la misma sección).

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

- **Entregado:** `application/Ledger` (el único que escribe asientos, saldo, vidas, reservas, estado e
  inventario: bloquea la cuenta y recién después toma la hora y lee el saldo), `EconomySpiService`
  (`EconomyAccounts`, `EconomyLedger` con `Propagation.MANDATORY`), los eventos `CoinsMoved` y
  `LivesMoved`, el `package-info` del `spi` (qué devuelve y qué lanza cada método; la cuenta es lo
  último que se bloquea) y `EconomyInvariants` (saldo = suma del libro, el último asiento dejó el
  saldo, vidas = suma del libro de vidas, reservadas = reservas pendientes ≤ vidas), que corre al
  final de cada flujo de los IT. `LibroIT` (4) y `EconomiaSpiIT` (4) pasan: criterio 6
  (`quitar_mas_de_lo_que_tiene_no_mueve_nada`, por el ajuste y por el `spi`), 7
  (`dos_cobros_de_60_a_la_vez_sobre_100_pasa_uno`), 8 y 9
  (`la_base_rechaza_un_saldo_negativo_y_cambiar_o_borrar_un_asiento`), 10
  (`la_misma_referencia_se_cobra_una_sola_vez`), 17, 18 y 19 (`EconomiaSpiIT`), la parte del `spi` del
  20 (`AislamientoEconomiaIT.desde_otra_organizacion_el_spi_no_encuentra_la_cuenta`) y
  `sin_transaccion_ni_organizacion_no_escribe`.

  La carrera: el primer cobro de 60 espera medio segundo con su transacción abierta después de cobrar
  y el segundo arranca en ese momento. Resultado: uno `CoinReceipt` con saldo 40, el otro
  `ProblemException` `INSUFFICIENT_FUNDS`; saldo 40 y un solo `PURCHASE_DEBIT`. El error de la base,
  en `psql` local: `UPDATE` de un asiento, `ERROR: Los asientos de economy_coin_entry no se cambian
  ni se borran`; saldo en -1, `ERROR: new row for relation "economy_account" violates check
  constraint "economy_account_balance_check"`.
- **Roturas a propósito:** cobrar sin bloquear la cuenta (sin `@Lock` en
  `Accounts.findForUpdateById`): falla la carrera, pasan los dos cobros y cada uno deja saldo 40
  (actualización perdida). Sin `economy_account_balance_check`: falla
  `la_base_rechaza_un_saldo_negativo_y_cambiar_o_borrar_un_asiento`. Sin buscar la referencia usada:
  falla `la_misma_referencia_se_cobra_una_sola_vez` (choca contra el único). Sin el 409 por otro monto
  (n.º 112): falla el mismo. La compra de vidas sin todo-o-nada: falla
  `las_vidas_compradas_no_pasan_el_maximo_de_par_12`. Restaurado (`cmp`).
- **Cambió respecto del plan:** la misma referencia con otro monto es 409 (n.º 112); un dato mal
  armado por el módulo que llama es `IllegalArgumentException` (n.º 113); el efecto del ítem sale de
  su tipo (n.º 115).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `GET /coin-grants/concepts`, `POST /coin-grants` y `POST
  /coin-grants/entries/{entryId}/void` (`GrantController`, `GrantService`), todo por el `Ledger`; las
  cuentas se bloquean en orden de id (`Ledger.lockAll`); el `grantId` repetido responde lo mismo (200)
  y el `voidId` repetido, la misma anulación. `AjustesIT` (6) pasa: criterio 11
  (`un_saldo_que_pasaria_el_maximo_frena_todo_el_ajuste`), 12
  (`el_docente_da_monedas_a_dos_alumnos_y_repetir_el_pedido_no_las_duplica`), 13
  (`cada_dato_del_ajuste_tiene_su_tope`: motivo de 100 sí y 101 no, 1.000.000 sí y 1.000.000,01 no,
  tres decimales no, 200 alumnos sí y 201 no, lista vacía y repetidos no), 14
  (`se_saltea_a_quien_no_puede_recibirlo_y_se_aplica_al_resto`), 15
  (`ajusta_solo_el_docente_con_escritura_en_la_cohorte_o_el_administrador`) y 16
  (`anular_un_ajuste_no_toma_lo_gastado_y_se_hace_una_vez`).

  Con `curl` contra `demo`: el docente da 50 con `CLASS_PARTICIPATION` (201, `balanceAfter` 50.00);
  repite el pedido (200, el mismo `entryId`); el mismo id con 60 (409); quita 1.000 al alumno que
  tiene 50 (409 "Ningún alumno recibió el ajuste." con `skipped` `INSUFFICIENT_FUNDS`, porque era el
  único); anula el crédito (201, `REVERSAL` de -50.00 con `reversalOf`, saldo 0.00); anularlo otra vez
  con otro id (409); el gestor intenta dar (403).
- **Roturas a propósito:** sin `SELF_GRANT`: falla
  `se_saltea_a_quien_no_puede_recibirlo_y_se_aplica_al_resto`. Anular sin mirar el autor: falla
  `EconomyAccessTest.anula_quien_hizo_el_ajuste_o_el_administrador`. La huella sin ordenar los
  alumnos (n.º 111): falla `el_docente_da_monedas_a_dos_alumnos_y_repetir_el_pedido_no_las_duplica`.
  Restaurado (`cmp`).
- **Cambió respecto del plan:** huella del pedido con los alumnos en cualquier orden (n.º 111); los
  salteados guardados como texto (n.º 110); motivo de la anulación optativo con el texto del viejo
  (n.º 116).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `GET .../accounts/me/coin-movements`, `/me/life-movements`, `/me/items` y los mismos
  de un alumno para el administrador (`/{studentId}/...`), del más nuevo al más viejo (n.º 117); un
  movimiento anulado sale con `voided: true`. Mapa: `cuenta-economia.md` (con la cuenta asegurada,
  las vidas en juego y `LivesExhausted`), `ajuste-manual.md`, `inventario.md` y sus tres filas en el
  `README`. `AislamientoEconomiaIT` (2) pasa: criterio 20 completo por la API (cuentas, movimientos,
  inventario, conceptos, ajuste y anulación de una cohorte de otra organización: 404) y por el `spi`.
  Los listados de los criterios 1, 12, 16 y 17 se leen por la API en `CuentasEconomiaIT`, `AjustesIT`
  y `EconomiaSpiIT`.

  Con `curl` contra `demo`: el alumno ve sus movimientos de monedas (el `MANUAL_GRANT_CREDIT` de 50
  con "Participación en clase" y `voided: true`, y el `REVERSAL` de -50), de vidas (el
  `INITIAL_CREDIT` de 3) y su inventario (vacío: sin `market` no hay entregas por HTTP). El docente
  pide los movimientos del alumno: 403; el administrador: 200 con los dos. Gate: ver T9.
- **Roturas a propósito:** `EconomyGuard` sin exigir que la cohorte exista en la organización: falla
  `AislamientoEconomiaIT.la_cohorte_de_otra_organizacion_no_existe_por_la_api` (lista vacía en vez de
  404). Restaurado (`cmp`).
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `application/AccountOpener.ensure`, el único que abre o reabre: lee el estado sin
  bloquear; si no hay cuenta (o está cerrada por retiro), pregunta a `courses.spi`
  (`isValidatedStudent` y que la cohorte no esté archivada) y abre o reabre en `REQUIRES_NEW`; si
  pierde contra el único, sigue (quien llama la lee al bloquearla). Lo usan el oyente de
  `StudentEnrolled`, cada método de `EconomyLedger` y `ChallengeStakes` (menos `releaseLife`) y `GET
  /accounts/me`. `CuentaAseguradaIT` (4) pasa: criterio 21
  (`un_alumno_validado_sin_cuenta_la_tiene_al_pedirla_o_al_usarla`), 22
  (`varios_primeros_usos_a_la_vez_abren_una_sola_cuenta`: cuatro compras de una vida a la vez sobre
  la cuenta borrada; resultado: cuatro `LivesReceipt`, una cuenta, 4 vidas), 23
  (`sin_cursar_no_se_abre_ninguna_cuenta`) y 24
  (`una_cuenta_cerrada_de_quien_cursa_se_reabre_y_una_archivada_no`). Los criterios 1, 2 y 17 a 19
  siguen en verde.

  Con `curl` contra `demo`, con `PAR-12` en 0 vidas iniciales: una cohorte nueva, el alumno aprobado,
  la cuenta que abrió el oyente borrada en `psql` (`DELETE 1`, quedan 0); `GET /accounts/me`: 200 con
  `balance` 0.00 y `lives` 0, y la fila vuelve (otro id, `OPEN`).

  **Conexiones de un primer uso**, medidas con la app en `local` y el pool en 2: por `GET
  /accounts/me` (o por el `spi`), 2, y pasa; por el oyente de la aprobación, 3: con 2 espera el
  `connection-timeout` y no abre (la aprobación responde 200 igual y la cuenta la abre el primer uso).
  Anotado en "Riesgos" del plan.
- **Roturas a propósito:** no preguntar a `courses`: falla `sin_cursar_no_se_abre_ninguna_cuenta` (se
  abre la cuenta del pendiente). Abrir en la transacción de quien llama, sin `REQUIRES_NEW` ni
  releer: falla `varios_primeros_usos_a_la_vez_abren_una_sola_cuenta` ("current transaction is
  aborted"), y también el 21 (500: la transacción de lectura de `GET /accounts/me` no inserta) y el
  24. Restaurado (`cmp`).
- **Cambió respecto del plan:** `enrollment_id` nulo cuando abre el primer uso (n.º 109).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `V202612192310__economy_vidas_en_juego.sql` (`reserved_lives` con su `CHECK` de 0 a
  `lives`, `economy_life_hold`, los tipos `CHALLENGE_CREDIT` y `CHALLENGE_DEBIT` en los `CHECK` de
  tipo y signo); `LifeHold`, `HoldStatus`, `HoldReleaseReason`; `ChallengeStakes` con `LifeStake`,
  `ChallengeSettlement`, `StakeReceipt`, `SettlementReceipt` y `ReleaseReceipt` en `economy.spi`
  (`MANDATORY`); `AccountView` y `AccountResponse` con `reservedLives`; cerrar una cuenta (retiro o
  archivo) libera sus reservas (`ACCOUNT_CLOSED`); `EconomyInvariants` con las reservas.
  `VidasEnJuegoIT` (7) pasa: criterio 25 (`con_una_vida_se_reserva_una_sola_vez_y_reservar_no_avisa_que_se_agotaron`),
  26 (`desaprobado_pierde_la_vida_una_vez_y_avisa_que_se_agotaron`), 27
  (`aprobado_cobra_el_premio_y_la_reserva_se_libera`), 28 (`el_premio_se_corta_en_el_saldo_maximo`:
  asiento de 0,99), 29 (`cancelar_o_retirar_libera_la_reserva_sin_asiento`) y 30
  (`una_liquidacion_deshecha_no_deja_nada`), con `EconomyInvariants` en cada uno.

  Dos reservas a la vez para intentos distintos con 1 vida
  (`dos_reservas_a_la_vez_con_una_vida_pasa_una`): una `StakeReceipt`, la otra `ProblemException`
  `NO_LIVES_LEFT`; `reservedLives` 1.
- **Roturas a propósito:** liquidar dos veces sin mirar la reserva: falla
  `desaprobado_pierde_la_vida_una_vez_y_avisa_que_se_agotaron`; no quedan dos asientos porque
  `Account.loseReservedLife` lanza antes ("No hay vidas en juego para perder"); también falla
  `aprobado_cobra_el_premio_y_la_reserva_se_libera`. Reservar sin bloquear la cuenta: falla la
  carrera, pasan las dos reservas y `reserved_lives` queda en **1** con dos reservas pendientes: el
  `CHECK` no salta, porque cada transacción escribe el valor que calculó (1) y no suma; lo ve
  `EconomyInvariants` y el test. El premio sin cortar en el máximo: falla
  `el_premio_se_corta_en_el_saldo_maximo`. Restaurado (`cmp`).
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar:** nada (`no-lives-left` está en la sección economy de
  `ProblemType`).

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

- **Entregado:** `economy.spi.event.LivesExhausted(organizationId, cohortId, studentId, entryId,
  occurredAt)`, publicado por el `Ledger` cuando un asiento deja las vidas en 0, una vez por asiento,
  y recibido después del commit; su línea en el `package-info` del `spi`. `VidasEnJuegoIT` con el
  oyente de prueba (`EconomiaSpiIT.Oyente`): un evento con el desafío desaprobado que deja 0 (criterio
  26), ninguno con la transacción deshecha (30) ni al reservar la última vida (31).
- **Roturas a propósito:** publicar al reservar la última vida: fallan
  `con_una_vida_se_reserva_una_sola_vez_y_reservar_no_avisa_que_se_agotaron` (31),
  `desaprobado_pierde_la_vida_una_vez_y_avisa_que_se_agotaron` (26, dos avisos) y
  `una_liquidacion_deshecha_no_deja_nada` (30). Restaurado (`cmp`).
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar:** nada.
- **Gate:** `git gate --agente=opus-alto --tarea=economy/T9`, con la app parada: verde en 75 s
  ("backend completo" 68 s; "nombres reales" se saltea porque falta la lista privada, como en las
  specs anteriores). Cubre T1 a T9. Se volvió a correr verde después de sumar el caso fuera del plano
  básico a `GrantConceptsTest` y estas anotaciones.

## Después de la revisión

Revisó otro agente siguiendo `docs/revision.md` (commit `e39c24c6`) y encontró ocho cosas, más dos
dudas (la decisión 120 y la anulación sobre una cohorte archivada) y un pendiente de la revisión
cruzada de specs (`CoinsMoved` sin actor). Están en `docs/fallos.md` y corregidas como `economy/T10`
(`git gate --agente=opus-alto --tarea=economy/T10`, con la app parada: verde en 77 s, "backend
completo" 69 s; "nombres reales" se saltea porque falta la lista privada).
Cada regla nueva se comprobó rompiendo el código a propósito, de a una (16 roturas, 16 atrapadas,
cada una con una sola clase de integración y restaurada desde la copia de
`D:\dev-cache\tmp\economy-t10\backup`). La sonda del revisor (`RevisionTmpIT`) sirvió para reproducir;
los tests que quedan son del módulo.

1. **El bloqueo devolvía una entity vieja** (T4, crítico, `carrera-sin-bloqueo`). `Ledger` bloquea por
   `domain/port/AccountLocks`, que implementa `infrastructure/AccountLocking`: la consulta `FOR UPDATE`
   del repositorio (filtra por organización) y después `EntityManager.refresh`. Los métodos con
   `@Lock` salieron del puerto `Accounts` y quedaron solo en `EconomyAccountRepository`, para que nadie
   bloquee sin releer. `EconomyAccounts.find` lee con una proyección (`AccountSnapshot`) y no deja la
   cuenta cargada (n.º 121). Test: `LibroIT.un_cobro_relee_la_cuenta_aunque_quien_cobra_ya_la_haya_leido`,
   el caso exacto (`find`, un cobro de 60 confirmado en una transacción nueva, otro de 60 en la de
   afuera: 409 `insufficient-funds`, saldo 40 igual al libro) y lo mismo con la entity cargada por
   `Accounts.findByCohortIdAndStudentId`; además comprueba que `find` no deja ninguna cuenta en la
   sesión. Roturas: sin `refresh`, falla el segundo caso; `find` cargando la entity, falla "find no
   deja la cuenta cargada".
2. **Un intento sin reserva se liquidaba dos veces** (T8, alto, `idempotencia-con-huecos`). Tabla
   nueva `economy_settlement` (una fila por intento y organización, con el asiento que dejó si dejó
   uno) y entity `Settlement`; `Ledger.settle` la busca primero y, si está, devuelve lo mismo marcado
   como repetido, traiga el resultado que traiga (n.º 122). Tests, uno por camino, en `VidasEnJuegoIT`:
   `desaprobado_sin_vida_en_juego_se_liquida_una_sola_vez` (después, aprobado con 50: no paga),
   `aprobado_sin_premio_se_liquida_una_sola_vez` (después, con 30: no paga) y
   `un_premio_cortado_en_el_maximo_se_liquida_una_sola_vez` (gasta 100 y se liquida otra vez: no
   paga). Rotura: no buscar ni guardar la constancia: fallan esos tres y dos de los anteriores
   (`desaprobado_pierde_la_vida_una_vez…`, `aprobado_cobra_el_premio…`).
3. **Liberar y después mover se trababa** (T7, alto, `transaccion-que-se-espera`). `AccountOpener`
   reabre en la transacción de quien llama (con la cuenta bloqueada y releída); la transacción propia
   queda solo para crear (n.º 123). `GET /accounts/me` deja de ser de solo lectura. Test:
   `CuentaAseguradaIT.liberar_y_despues_mover_en_la_misma_transaccion_reabre_sin_trabarse` (la sonda
   P7 con 10 s de tope). Rotura: reabrir en `REQUIRES_NEW`: el test falla por tiempo
   (`TimeoutException` a los 10 s) y la corrida sigue.
4. **Primer uso y retiro a la vez** (T7, medio, `carrera-sin-bloqueo`). Método nuevo
   `courses.spi.CohortMemberships.confirmStudying`: bloquea la cohorte `FOR SHARE` en la transacción
   de quien llama (`Cohorts.findForShareByIdAndActiveTrue`) y después lee el estado
   (`Cohorts.findStatusById`, una proyección) y la inscripción validada con consultas que van a la
   base. Retirar y archivar bloquean la cohorte `FOR UPDATE`, así que quedan ordenados (n.º 124).
   `AccountOpener` lo usa en vez de `isValidatedStudent` y `CohortDirectory.find`. Test:
   `CuentaAseguradaIT.el_primer_uso_espera_al_retiro_en_curso_y_no_abre_la_cuenta_del_retirado`: el
   retiro real (`EnrollmentService.withdraw`) corre en una transacción del test que no confirma
   hasta que el primer uso (`GET /accounts/me`, con la cuenta borrada) está esperando un bloqueo en
   la base; después confirma, el primer uso responde 404 y no queda cuenta. Rotura: preguntar con
   `isValidatedStudent`: el primer uso no espera (y abre la cuenta).
5. **El retirado veía su cuenta después del archivo** (T3, medio, `regla-perdida-del-viejo`).
   Migración nueva `V202612192320__economy_correcciones_de_la_revision.sql` con
   `economy_account.withdrawn_at_archive` (y su `CHECK`: solo una archivada); `Account.close` lo
   prende al archivar una cerrada por retiro y `EconomyAccountService.own` la filtra (n.º 125). Test:
   `CuentasEconomiaIT.el_retirado_no_ve_su_cuenta_despues_del_archivo` (404 en la cuenta, los
   movimientos y el inventario; quien cursaba al archivar la ve; el personal también). Rotura: sin el
   filtro, falla. Se corrigió la cita de la n.º 118 (`GatewayCourseAuthorizationAdapter.java:144-152`,
   `:151`) y el mapa `cuenta-economia.md`.
6. **Decisiones 98, 117 y 105 sin test** (`criterio-sin-test`).
   - 98: `AjustesIT.dos_ajustes_cruzados_a_la_vez_no_se_traban`. Una transacción del test toma las dos
     cuentas `FOR UPDATE` hasta que los dos ajustes (pedidos en orden contrario) están esperando
     (`pg_stat_activity`, con `CountDownLatch`); al soltar, los dos responden 201. Rotura: bloquear en
     el orden del pedido, como el viejo: PostgreSQL mata a uno (`deadlock detected`) y falla.
   - 117: `CuentasEconomiaIT.los_listados_van_del_mas_nuevo_al_mas_viejo` (movimientos de monedas y
     de vidas, inventario y cuentas de la cohorte). Roturas: el orden de los movimientos en ascendente
     y, aparte, el del inventario: falla en las dos.
   - 105: `VidasEnJuegoIT.archivar_la_cohorte_libera_las_vidas_en_juego`. Rotura: cerrar por archivo
     sin liberar: falla (el retiro sigue liberando).
7. **Vidas con la misma referencia y otra cantidad** (T4, bajo, `idempotencia-con-huecos`): 409
   `conflict` (n.º 127). Test: `EconomiaSpiIT.las_vidas_con_la_misma_referencia_y_otra_cantidad_no_se_acreditan`.
   Rotura: sin el control, falla.
8. **`grantId` y `attempt_id` únicos en toda la base** (T5 y T8, bajo, `unico-sin-organizacion`). La
   misma migración nueva: `economy_coin_grant` con `PRIMARY KEY (organization_id, id)` y
   `economy_life_hold` con `UNIQUE (organization_id, attempt_id)`; `economy_settlement` nace igual
   (n.º 126). Test: `AislamientoEconomiaIT.un_id_que_ya_uso_otra_organizacion_vale_como_nuevo` (A y B
   usan el mismo `grantId`, 201 las dos; el mismo intento, reserva y liquidación en las dos).
   Roturas: sin el cambio del ajuste, 409 en B; sin el de la reserva, choca contra
   `economy_life_hold_attempt_key`.

**Pendientes de la revisión cruzada** (`docs/specs/orden-de-implementacion.md` §5):

- `CoinsMoved` suma `actorId` (quien hizo el ajuste o la anulación; `null` cuando es el sistema),
  n.º 128. Tests: `AjustesIT.el_docente_da_monedas_a_dos_alumnos_y_repetir_el_pedido_no_las_duplica`
  (el del ajuste es el docente) y `EconomiaSpiIT.un_cobro_deshecho_con_la_transaccion_de_quien_llama_no_deja_nada`
  (el de la compra es `null`). Rotura: publicar siempre `null`: falla el primero. El n.º 9 de esa
  sección queda resuelto del lado de `economy`; ese archivo no se tocó.
- `recoverLife` y `RECOVERY_CREDIT` no se hicieron (los suma `roadmap/T6`). Nada de lo cambiado los
  complica: `recoverLife` pasará por `AccountOpener` y el `Ledger` como los demás, y la constancia de
  la liquidación es por intento, no por asiento.

**Dudas**

- **Decisión 120.** `CoursesEvents` atrapa lo que falle, lo registra con el evento entero (sus ids) y
  sigue; se reescribió la n.º 120 citando la red de asegurar al primer uso. Test:
  `CuentasEconomiaIT.si_el_oyente_de_economy_falla_lo_registra_y_no_lanza` (un `StudentUnenrolled`
  sin organización: el registro tiene la cohorte y la inscripción, y no aparece
  `afterCompletion threw exception`). Rotura: sin el `try`, falla.
- **La anulación no miraba el archivo.** Como el viejo (`CoinGrantVoider.java:82-87`): después de
  mirar si el `voidId` ya se usó, una cohorte archivada responde 409 (n.º 129). Test:
  `AjustesIT.con_la_cohorte_archivada_no_se_anula` (con la cuenta vuelta a abrir por SQL, como si el
  aviso del archivo se hubiera perdido; el `voidId` ya usado sigue respondiendo 200). Rotura: sin el
  control, la anulación pasa.

**`courses` y `reporting` con el patrón del hallazgo 1** (bloquear con `@Lock` algo que pudo
cargarse antes en la misma transacción): no se encontró. En `courses`, `Cohorts.findForUpdateByIdAndActiveTrue`
(por `CohortGuard.requireLocked`) es lo primero que carga la cohorte en `archive`, `withdraw` y
`recordFinalStatuses`, que solo llaman sus controladores (`Enrollment.cohortId` es un `UUID`, no una
relación), y `findForUpdateByInvitationCodeAndActiveTrueAndStatusIn` es la primera consulta de
`enroll`. En `reporting`, `AlertEvaluator` lee la lista de umbrales fuera de toda transacción y abre
una por umbral y cohorte (`AlertEvaluator.java:104-133`); `AlertService.resolve` lee antes solo una
proyección; `ThresholdService` bloquea primero; `ActivityRecorder` corre en `REQUIRES_NEW`. Al
margen: `EnrollmentService.withdraw` lee la inscripción antes de esperar la cohorte y no la bloquea;
si otra transacción la cambia entre medio, el `@Version` de `Enrollment` hace fallar el retiro (409)
en vez de perder un cambio. No se tocó.

**Contra la app en `local`** (`demo`): al arrancar, Flyway aplicó `V202612192320`. El docente
crea una cohorte y aprueba al alumno; `GET /accounts/me` del alumno: 200 (pasa por la transacción
que ahora escribe). Ajuste de 50 (201), retiro (200), `GET /accounts/me`: 404; archivo (200); `GET
/accounts/me` y `/me/coin-movements`: 404; el docente ve la cuenta `ARCHIVED` con 50 (200); anular el
ajuste: 409 "La cohorte está archivada". En la base, `status` `ARCHIVED` y `withdrawn_at_archive`
`t`. Después se borró lo creado (con `session_replication_role = replica`; ninguna tabla con
`cohort_id` quedó con filas de esa cohorte) y se apagó la app.

**Se amplió lo que puede tocar** (`fuera-de-alcance`, avisado acá): `courses.spi.CohortMemberships`
(el método `confirmStudying`), `courses.application.CoursesSpiService` (su implementación) y
`courses.domain.port.Cohorts` (`findForShareByIdAndActiveTrue` con `@Lock(PESSIMISTIC_READ)` y
`findStatusById`). Es lo mínimo para ordenar el primer uso contra el retiro, como pidió la
coordinación; no cambia nada de lo que ya hacía `courses`.

## Después del barrido de `challenges` (2026-12-21)

La revisión de `challenges` encontró que el ajuste manual se sellaba antes de bloquear las cuentas
(`carrera-sin-bloqueo`, `docs/fallos.md`). `GrantService` ahora guarda el ajuste después de
`Ledger.lockAll`, con la hora de después. (Lo que esta sección decía, que el mismo `grantId` a la vez
seguía chocando contra la clave del ajuste, era falso cuando los dos pedidos compartían una cuenta: ver
"Después de la revisión de la hora después del bloqueo".)

- **T5, criterio 12:** `economy.HoraDespuesDelBloqueoIT.un_ajuste_que_espera_la_cuenta_lleva_la_hora_de_despues_del_bloqueo`;
  falla con el código anterior.
- **`Ledger.open` no se cambió:** corre en su propia transacción (`AccountOpener.java:77`) y lo único
  que puede esperar es el `INSERT` contra el único de la cuenta; si el otro confirma, este falla y se
  descarta (`:79`), y si deshace no deja nada: ninguna fila guardada queda posterior a su hora.

## Después de la revisión de la hora después del bloqueo (2026-12-21)

La revisión encontró que, con el ajuste guardado después de `lockAll`, dos pedidos con el mismo
`grantId` y una cuenta en común ya no chocaban (`idempotencia-con-huecos`, `docs/fallos.md`):
`CoinGrant` tenía el id puesto por quien llama, sin `@Version` ni `Persistable`, así que
`saveAndFlush` hacía `merge`; el segundo esperaba la cuenta, encontraba la fila ya confirmada del
primero y movía saldo con el mismo id (201 y 201; con otros datos, a otros alumnos).

Arreglo: `CoinGrant` implementa `Persistable` y uno nuevo siempre se inserta. El segundo choca contra la
clave del ajuste aunque el primero haya confirmado mientras esperaba, se deshace entero y `grant()`
responde con lo que quedó: 200 con los mismos datos, 409 con otros. La hora sigue siendo la de después
del bloqueo.

- **T5, criterio "el mismo `grantId` con otros datos, 409" con la carrera:**
  `economy.MismoAjusteALaVezIT` (tres tests: otros datos → 201 y 409, un solo juego de asientos y el
  saldo del que ganó; el mismo crédito → 201 y 200, un solo asiento; el mismo débito con un alumno sin
  saldo → 201 y 200, un solo descuento y el salteado intacto). Los tres terminan con
  `EconomyInvariants.assertHold`. Con el código anterior fallaban los tres (`[201, 201]`, `[201, 201]` y
  `[201, 409]` con "Ningún alumno recibió el ajuste"); con el arreglo pasan. Logs en la evidencia de la
  corrección.
- **T5, criterio 12:** `economy.HoraDespuesDelBloqueoIT` sigue en verde con el arreglo.
- **Contra la app (`local`, `demo`, cohorte activa del docente):** el mismo `grantId` en orden: 201,
  200 y, con otro monto, 409 "Ese id de ajuste ya se usó con otros datos"; un solo asiento. A la vez:
  con la cuenta del alumno tomada 3 s en `psql` y los dos pedidos esperando en `pg_stat_activity`, 10 a
  `[alumno]` y 20 a `[alumno, alumno2]` con el mismo id: 201 y 409; un solo asiento (10), el ajuste
  guardado con 10, el saldo de `alumno2` sin cambio y ninguna cuenta con saldo distinto de su libro.

## Repaso diario de cuentas abiertas (`economy/cuentas`, 2026-12-23)

Aprobada por el dueño. **Riesgo alto** (monedas y vidas): se lee entera. Puede tocar `economy`, sus
tests, sus documentos y `docs/fallos.md`; `courses.spi` no se tocó. Decisiones: `PLAN.md` §11 n.º 500 a 503.

Todos los tests son de `economy.RepasoDeCuentasIT` (13, en verde). "Rotura" es el cambio a propósito
con el que ese test falló.

| Listo cuando | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| Cierra la cuenta de quien ya no cursa | comprobado | `cierra_la_cuenta_del_que_ya_no_cursa_y_libera_su_vida_una_sola_vez` | `closeIfNotStudying` no cierra |
| Cierra las de una cohorte archivada, como el oyente | comprobado | `cierra_las_cuentas_de_una_cohorte_archivada_y_recuerda_quien_ya_estaba_retirado` | no llamar a `archived` |
| Si `courses` falla, no cierra nada | comprobado | `si_courses_falla_no_se_cierra_nada` | tomar el fallo como "no cursa nadie" |
| Reinscripción entre la lista y el cierre | comprobado | `quien_se_reinscribe_despues_de_la_lista_queda_con_la_cuenta_abierta` | no volver a preguntar |
| Se decide con la cuenta bloqueada y releída | comprobado | `la_decision_se_toma_despues_de_bloquear_la_cuenta` | preguntar antes de bloquear |
| Reinscripción mientras se cierra: termina abierta | comprobado | `quien_se_reinscribe_mientras_se_cierra_termina_con_la_cuenta_abierta` | el oyente del alta no mira la cuenta abierta |
| Dos corridas dan lo mismo | comprobado | el primero (segunda corrida: 0 y la fila igual) | contar y releer las ya cerradas |
| Libera la vida en juego, como el oyente; no mueve vidas de más | comprobado | el primero | cerrar sin pasar por el `Ledger` |
| El suspendido no pierde la cuenta; el pendiente tras un retiro perdido, sí (n.º 501) | comprobado | el primero | la de "no cierra" y la del `Ledger`; para el suspendido no hay rotura propia |
| Sin una consulta por cuenta a quien cursa | comprobado | `la_cuenta_de_quien_cursa_no_se_toca` | ignorar la lista de la cohorte |
| Una que falla no frena a las demás | comprobado | `una_cuenta_que_falla_no_frena_a_las_demas` | sin el `try` por cuenta |
| Organización por organización; la dada de baja no se toca | comprobado | `repasa_cada_organizacion_y_no_toca_una_cohorte_dada_de_baja` | solo la primera organización; no saltear la que no aparece |
| Si un retiro falla, la cohorte archivada se archiva otro día | comprobado | `si_un_retiro_falla_la_cohorte_archivada_se_archiva_otro_dia` | sin `!failed &&` |
| Recorre todas las tandas | comprobado | `recorre_todas_las_tandas` | una sola tanda |
| Una organización que falla no frena a las demás | comprobado | `una_organizacion_que_falla_no_frena_a_las_demas` | sin el `try` por organización |
| Programada una vez por día | comprobado | `el_repaso_esta_programado_una_vez_por_dia` | sin `@Scheduled` |
| No repite avisos | comprobado | sin test: `Ledger.close` no publica ningún evento | — |
| En el log, solo ids | no pude comprobar | sin test: los mensajes llevan ids; la traza es la de la excepción, como en las otras tareas | — |
| Probado en la app levantada, a la hora programada | no hecho | la tarea no tiene endpoint; los tests usan la aplicación completa y PostgreSQL | — |

**Sin test propio:** el orden de bloqueos (el repaso no toma ninguno de `courses`, n.º 503) y el `try` por
cohorte con dos cohortes (solo lo cubre de costado `si_courses_falla_no_se_cierra_nada`, con una).

Las tareas T1 a T9 siguen valiendo.
