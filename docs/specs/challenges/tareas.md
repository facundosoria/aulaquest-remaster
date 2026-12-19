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
