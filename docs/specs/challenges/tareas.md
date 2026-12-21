# Tareas: desafíos, intentos y resultados

Identificador para el gate: `challenges/T<n>`. T1 y T2 no dependen entre sí y pueden ir en
paralelo. De T3 en adelante van de a una: comparten `challenges/application` y `challenges/api`.
T4 espera además a `economy/T8` (vidas en juego y premio). `theoretical/T5` espera a T3 de esta spec
(el `spi`), `theoretical/T6` a T4 y `theoretical/T7` (la prueba de punta a punta) a T5. Después de T5,
`practical/T1`, `roadmap/T4` y `roadmap/T7` cambian `challenges`, de a una.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/challenges/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `challenges` (T2 trabaja en paralelo en `domain` e
  `infrastructure`)
- **Qué hacer:** `ChallengeSettings` (los límites de `spec.md`, título y descripción recortados y
  contados en caracteres, `retries` contra un techo dado, vencimiento futuro contra una hora dada);
  `AttemptBudget` (si el intento N pone vida en juego, con `retries` y "ya aprobó"; intentos gratis
  que quedan); `AttemptExpiry` (vencimiento con tiempo, fecha del desafío o ninguno); `Verdict`
  (aprobado con nota mayor o igual al umbral); `Rewards` (monedas: las del desafío o `PAR-03` por
  obligatoriedad; XP: `round(máx × nota / 100)` `HALF_UP`, tope `máx − 1` si la nota no es 100; nada
  si desaprobó o si ya había aprobado); `CountedAttempt` (`BEST`, `LAST`, `FIRST_PASSED` sobre una
  lista de intentos corregidos); `ResultStatus` (en curso, aprobado, desaprobado).
- **Listo cuando:** `ChallengeSettingsTest`, `AttemptBudgetTest`, `AttemptExpiryTest`,
  `RewardsTest` y `CountedAttemptTest` en verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: título de 100 sí (también en hangul) y 101 no;
  `retries` igual al techo sí y uno más no; tiempo 1 y 10.080 sí, 0 y 10.081 no; con `retries` 1, el
  intento 2 gratis y el 3 con vida, y el 3 sin vida si ya aprobó; nota 60 con umbral 60 aprueba y
  59,99 no; XP con máx 250: nota 80 da 200, 99,9 da 249, 100 da 250; vencimiento: el antes de los
  dos.

- **Entregado:** `ChallengeSettings`, `AttemptBudget`, `AttemptExpiry`, `Verdict`, `Rewards`,
  `CountedAttempt`, `ResultStatus` y `Difficulty` en `domain/rules`. Tests: `ChallengeSettingsTest`
  (título de 100 sí, también en hangul, y 101 no; `retries` igual al techo sí y uno más no; tiempo 1 y
  10.080 sí, 0 y 10.081 no; vencimiento futuro contra una hora dada), `AttemptBudgetTest` (con
  `retries` 1, el 2 gratis y el 3 con vida; el 3 sin vida si ya aprobó), `AttemptExpiryTest` (el
  antes de los dos), `RewardsTest` (umbral 60: 60 aprueba y 59,99 no; XP con máx. 250: 80 → 200,
  99,9 → 249, 100 → 250; nada si desaprobó o ya había aprobado) y `CountedAttemptTest`.
- **Cambió respecto del plan:** la vida en juego empieza en el intento `2 + retries` (decisión 138).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/challenges/domain` (menos `domain/rules`),
  `challenges/infrastructure`, `db/migration/challenges`, tests unitarios de las entities; en
  `challenges/spi`, solo los enums que nombra el contrato (`ChallengeKind`, `ChallengeStatus`,
  `CorrectionRelease`, `AttemptStatus`, `ClosedBy`, `ChallengeResultStatus`), como hizo `courses/T3`
  con `CohortStatus`
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, el resto de `spi`
- **Qué hacer:** la migración con las cuatro tablas del plan, sus `CHECK`, sus únicos (también el
  parcial de un intento abierto) y el índice de la tarea; las entities `Challenge`,
  `ChallengeVersion`, `Attempt` y `Result`, todas con `@TenantId`; `Challenge` sabe sus transiciones
  y no se edita fuera de borrador; `Attempt` sabe corregirse y cancelarse una sola vez; los puertos
  en `domain/port`, con el resultado por desafío y alumno y el intento por id bloqueados
  (`PESSIMISTIC_WRITE`), los abiertos de una cohorte y los vencidos.
- **Listo cuando:** `ChallengeTest` y `AttemptTest` en verde; la aplicación arranca sobre la base
  vacía; las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d challenges_attempt` en la base local con el único parcial;
  rotura a propósito: dejar que `Attempt` se corrija dos veces (falla `AttemptTest`).

- **Entregado:** `V202612192400__challenges_nucleo.sql` (cuatro tablas; los únicos llevan
  `organization_id`, también el parcial de un intento abierto `(organization_id, challenge_id,
  student_id) WHERE status = 'OPEN'`); `Challenge`, `ChallengeVersion`, `Attempt`, `Result` con
  `@TenantId`; puertos en `domain/port`; el puerto `RowLocks` con `infrastructure/ChallengeRowLocking` (bloqueo + `refresh`, como
  `economy`). Tests: `ChallengeTest`, `AttemptTest`.
- **Roturas a propósito:** dejar que `Attempt` se corrija dos veces (sin `requireOpen` en `grade`):
  fallan `AttemptTest.se_corrige_una_sola_vez` y `se_cancela_una_sola_vez_y_sin_nota`. Restaurado
  (comparado byte a byte con la copia).

## T3 — Autoría, acceso y `spi`

- **Depende de:** T1, T2
- **Puede tocar:** `backend/**/challenges/**`, `platform/spi/error/ProblemType.java` (solo una
  sección challenges nueva), `testsupport/PostgresTestConfiguration.java` (solo para registrar el
  `ChallengeContent` de prueba y oyentes de prueba de `challenges`), tests de `challenges`
- **No puede tocar:** otros módulos (`courses`, `administration` e `identity` se usan por su `spi`)
- **Qué hacer:** `ChallengesAccess` (permiso más papel, una sola clase); `ChallengesPermissions` y
  su `PermissionGrants`; los tres tipos de error; los endpoints de autoría del plan (listar, crear,
  ver, editar, publicar, archivar); todo `challenges.spi` del plan (`ChallengeDirectory`,
  `AttemptLocks`, `AttemptDirectory`, `ChallengeContent`), con su `package-info` (qué lanza cada uno
  y el orden de los bloqueos); publicar llama a `notReadyReason` y `freeze` y congela la versión 1;
  `ChallengePublished` y `ChallengeArchived`. Al arrancar, falla si hay dos `ChallengeContent` del
  mismo tipo; si no hay ninguno para un tipo, publicar un desafío de ese tipo responde 409
  `content-not-ready` con el motivo `NO_CONTENT_MODULE` (así la app arranca en `local` antes de
  `theoretical`). El contenido de prueba del plan (programable por desafío, `@Primary`, delega en el
  real para lo que no se programó).
- **Listo cuando:** criterios 1 a 6 + la parte de autoría del 24 + gate en verde.
- **Evidencia:** resultado de `DesafiosIT` y `ChallengesAccessTest` (la tabla "Quién puede qué"
  con los permisos reales de cada rol); con `curl` contra la app levantada en `local`: el docente de
  `demo` crea un desafío (201), el alumno recibe 403 al crearlo, el gestor sin papel 403 al
  publicarlo. Rotura a propósito: dejar editar un publicado (falla el criterio 3).
- **Ojo:** el contenido de prueba vive en `testsupport` y no en `main`: en `local`, hasta
  `theoretical/T5`, ningún desafío se publica (409 `NO_CONTENT_MODULE`). La prueba con `curl` de
  publicar espera a esa tarea; esta entrega el 409.

- **Entregado:** `ChallengesAccess`, `ChallengesPermissions` y su `PermissionGrants`; los tres tipos
  de error (`challenge-not-open`, `content-not-ready`, `attempt-closed`); `ChallengeController` y
  `ChallengeService`; el `spi` completo (`ChallengeDirectory`, `AttemptLocks`, `AttemptDirectory`,
  `ChallengeContent`) con su `package-info`; `ChallengeContents` (falla al arrancar con dos del
  mismo tipo; sin ninguno, 409 `NO_CONTENT_MODULE`); `ChallengePublished` y `ChallengeArchived`. El
  contenido de prueba es `DesafiosIT.Contenido` (`@Primary`, programable por desafío, delega en el
  real lo que no se programó) y el oyente `DesafiosIT.Oyente`, registrados en
  `PostgresTestConfiguration`. `DesafiosIT` (6) cubre los criterios 1 a 6 y la autoría del 24;
  `ChallengesAccessTest` la tabla "Quién puede qué"; `ChallengeContentsTest` los dos contenidos.
  Con `curl` contra `demo`: crear 201, el alumno 403 al crear, el gestor sin papel 403 al publicar,
  publicar sin composición 409 `NO_COMPOSITION` (ya con `theoretical`).
- **Roturas a propósito:** editar un publicado (sin `requireDraft` en `Challenge.edit`): fallan
  `ChallengeTest.publicado_no_se_edita_y_nada_cambia` y, solo con la de integración,
  `DesafiosIT.publicar_pide_el_contenido_listo_congela_la_version_1_y_despues_no_se_edita` (200 en
  vez de 409). Restaurado.
- **Cambió respecto del plan:** `ChallengesSpiService` se partió en dos (`ChallengesSpiService` y
  `AttemptsSpiService`): `ChallengeDirectory.find` y `AttemptDirectory.find` chocan en una clase
  (n.º 171). `CohortArchiveCondition` se implementó acá y no en T5 (n.º 172).
- **Se amplió lo que puede tocar (fuera-de-alcance):** `testsupport/.../economy/EconomyInvariants.java`
  pasó a `public` (clase y `assertHold`) para que los tests de `challenges` la llamen al final, como
  pide T4; es un cambio de visibilidad, sin otra línea.

## T4 — Intentos, entrega, vencimiento y liquidación

- **Depende de:** T3, `economy/T8`
- **Puede tocar:** `backend/**/challenges/**` (menos `spi`, salvo agregar `AttemptGraded` y
  `ChallengeResultChanged` en `spi/event`), `testsupport/PostgresTestConfiguration.java` (como T3),
  tests de `challenges`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `AttemptCloser` (el único que cierra un intento: plan, "Enfoque"); abrir y retomar,
  entregar, la tarea `AttemptExpirySweep` y el cierre en el primer acceso a un intento vencido; la
  liquidación con `economy.spi.ChallengeStakes` (tabla del plan); el resultado del alumno y sus
  transiciones; `AttemptGraded` y `ChallengeResultChanged`. El orden de los bloqueos del plan.
- **Listo cuando:** criterios 7 a 20 + gate en verde.
- **Evidencia:** resultado de `IntentosIT`, `IntentosConcurrentesIT`, `VencimientoIT` y
  `RecompensasIT`, con `EconomyInvariants` al final de cada uno; la salida de las dos carreras (un
  intento abierto con el mismo id para los dos; una sola corrección y un solo asiento por intento).
  Con `curl` contra `demo`, si `theoretical/T5` ya está (si no, lo cubre `theoretical/T7`, criterio
  21 de su spec): el alumno abre (201), reabre (200), entrega (200 con nota), y ve sus monedas en
  `economy`. Roturas a propósito: abrir sin bloquear el resultado (la carrera deja dos
  intentos o dos vidas reservadas) y pagar monedas en la segunda aprobación (falla el criterio 18).

- **Entregado:** `AttemptCloser` (único que cierra), `AttemptService` (abrir con un reintento si dos
  crean el resultado a la vez, retomar, entregar, cerrar al primer acceso uno vencido),
  `AttemptExpirySweep` y `infrastructure/AttemptExpiryJob` (`cron 0 * * * * *`), la liquidación con
  `ChallengeStakes`, el resultado y sus transiciones, `AttemptGraded` y `ChallengeResultChanged`.
  Orden de bloqueos: desafío (`FOR SHARE`) → resultado → intento → cohorte → contenido → cuenta.
  Tests: `IntentosIT` (6: criterios 7, 8, 10, 11, 12, 14), `IntentosConcurrentesIT` (4: 9 y 13),
  `VencimientoIT` (5: 15, 16 y la tarea programada), `RecompensasIT` (4: 17 a 20), con
  `EconomyInvariants` al final de los que tocan `economy`.
  Las carreras: dos primeras aperturas a la vez (el test inserta un resultado sin confirmar y los dos
  esperan el único) → `{201, 200}` con el mismo id y un solo resultado; dos aperturas con vida en
  juego → un intento, el mismo id, `reserved_lives` 1; dos entregas desaprobadas con vida → una
  corrección, un asiento de vida, vidas 2; dos entregas aprobadas → un `CHALLENGE_CREDIT`, saldo 50.
  El test espera en `pg_stat_activity` a que los dos pedidos estén trabados en `challenges_result`
  antes de soltar. Con `curl` contra `demo`: abrir 201, reabrir 200, entregar 200 con nota 50 y
  50 monedas, saldo de 0 a 50; un desafío con 0 reintentos pone la vida en juego en el intento 2
  (`reservedLives` 1) y desaprobarlo la pierde (vidas 2).
- **Roturas a propósito:** abrir sin bloquear el resultado (leerlo con `findByChallengeIdAndStudentId`):
  falla `IntentosConcurrentesIT.dos_aperturas_a_la_vez_reservan_como_mucho_una_vida` (los pedidos no
  esperan la fila; el único parcial y el reintento siguen frenando el segundo intento, así que lo que
  ve el test es el bloqueo que falta, no dos intentos). Pagar en la segunda aprobación (intento sin
  `rewardsSuppressed`): falla `RecompensasIT.quien_ya_aprobo_no_cobra_otra_vez_ni_pone_una_vida`.
  Restaurados.
- **Cambió respecto del plan:** las horas se guardan truncadas a microsegundos (lo que guarda
  PostgreSQL): la primera entrega devolvía `closedAt` con nanosegundos y la segunda, leída de la base,
  otro valor; lo vio `IntentosConcurrentesIT` (n.º 166). Si `economy` no acredita (saldo en el
  máximo), `coinsAwarded` es 0 (n.º 167).
- **Después de la revisión de 0e48a163 (`carrera-sin-bloqueo`):** abrir tomaba la hora antes de
  bloquear el resultado y con ella decidía el vencimiento del desafío y el del intento: una apertura
  que esperaba la fila mientras vencía el desafío respondía 201 con un intento ya vencido (y con una
  vida en juego, la perdía). Ahora la hora se toma después de los bloqueos (resultado e intento) y se
  vuelve a tomar después de `confirmStudying`, que bloquea la cohorte para compartir y también espera:
  con esa decide el vencimiento y abre el intento. El barrido de la misma variante corrigió dos más:
  el cierre en el primer acceso (`closeIfExpired`) y `AttemptExpirySweep` cerraban con la hora de
  antes de esperar el resultado; ahora con la de después (la tarea, con la más tardía entre esa y la
  de la pasada). Tests, en `HoraDespuesDelBloqueoIT` (el test toma la fila, espera en
  `pg_stat_activity` a que el pedido esté trabado, deja pasar el tiempo y suelta):
  - criterio 8 (desafío vencido) con la carrera:
    `una_apertura_que_espera_el_resultado_mientras_vence_el_desafio_no_abre` y
    `una_apertura_que_espera_la_cohorte_mientras_vence_el_desafio_no_abre` (409
    `challenge-not-open`, sin intento nuevo, vidas 3 y `reserved_lives` 0);
  - criterio 15 (cierre por vencimiento) con la carrera:
    `el_cierre_al_primer_acceso_que_espera_el_resultado_lleva_la_hora_de_despues_del_bloqueo` y
    `la_tarea_que_espera_el_resultado_cierra_con_la_hora_de_despues_del_bloqueo` (`closed_at` no
    es anterior a cuando se soltó la fila).

  Con el código de 0e48a163 fallan los cuatro (201 en vez de 409; `closed_at` un segundo antes de
  soltar); con la hora tomada solo después del resultado falla el de la cohorte.

## T5 — Resultados, archivo de la cohorte, mapa y cierre

- **Depende de:** T4
- **Puede tocar:** `backend/**/challenges/**` (menos `spi`), tests de `challenges`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos
- **Qué hacer:** los endpoints de resultados del plan (del desafío para el personal, con nombre y
  legajo de `courses.spi.CohortRoster`; los propios del alumno); la implementación de
  `CohortArchiveCondition`; `AislamientoDesafiosIT` completo; las entradas del mapa
  (`desafios.md`, `intentos.md`, `resultados.md`) y sus filas en el `README`.
- **Listo cuando:** criterios 21 a 24 + gate en verde con el backend completo.
- **Evidencia:** resultado de `ResultadosIT`, `ArchivoCohorteIT` y `AislamientoDesafiosIT`; con
  `curl` contra `demo` (con la misma salvedad de T4): el docente ve los resultados del desafío, el alumno los suyos, archivar la
  cohorte con un intento abierto da 409 `OPEN_CHALLENGE_ATTEMPTS`; tiempo del gate.

- **Entregado:** `ResultController` y `ResultService` (del desafío con nombre y legajo de
  `CohortRoster`; los propios del alumno); `CohortArchiveCondition` (`OPEN_CHALLENGE_ATTEMPTS`).
  Tests: `ResultadosIT` (3: criterios 21 y 22), `ArchivoCohorteIT` (23), `AislamientoDesafiosIT`
  (24). Mapa: `desafios.md`, `intentos.md`, `resultados.md` y sus filas en el `README`. Con `curl`
  contra `demo`: el docente ve una fila con nombre y legajo, el alumno la suya sin nombre; archivar
  con un intento abierto da 409 `cohort-archive-blocked` con `reason: OPEN_CHALLENGE_ATTEMPTS`.
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar (fuera-de-alcance):** `plan.md` de esta spec, una línea en
  "Decisiones para `PLAN.md` §11" que dice con qué números pasaron a `PLAN.md` §11 (n.º 130 a 148) y
  los huecos (n.º 12 a 17). Ninguna tarea tenía `plan.md` en "Puede tocar"; no se avisó antes. Lo
  señaló la revisión de 0e48a163 y la línea se queda.

## Después de la revisión de la hora después del bloqueo (2026-12-21)

- **T3, publicar** (`carrera-sin-bloqueo`, `docs/fallos.md`): `ChallengeService.publish` tomaba la hora
  antes de `content.freeze`, que espera la fila de la composición. Ahora congela primero y toma la hora
  después. Test: `theoretical.PublicarDespuesDelBloqueoIT` (con el contenido teórico de verdad, por eso
  vive en `theoretical`): falla con el código anterior (`published_at` antes de soltar) y pasa con el
  arreglo; también comprueba que la versión 1 lleva la misma hora y que `frozen_at` no es posterior.
