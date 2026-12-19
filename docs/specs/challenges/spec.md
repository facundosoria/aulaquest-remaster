# Challenges: desafíos, intentos y resultados

Primera spec de `challenges` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: el
docente arma un desafío teórico en su cohorte y lo publica; el alumno lo intenta, lo entrega y
recibe su nota, su veredicto, sus monedas y, si se le acabaron los intentos gratis, se juega una
vida. Sale de `services/engine-challenge`, que es demasiado grande para una sola spec: las
siguientes están al final de "Fuera de alcance". El contenido teórico (banco, composición,
respuestas y corrección) es de `theoretical` (`docs/specs/theoretical/`); `challenges` lo usa por
un puerto invertido.

Rutas del sistema viejo: `ec/` es `services/engine-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`,
`ec-mig/` es `services/engine-challenge/src/main/resources/db/migration/`, `acc/` es
`services/accounting/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/engine-challenge` (723 archivos y 69.701 líneas de producción, 477
archivos y 135.445 líneas de test, 123 migraciones) decide el desafío, sus versiones, el intento, la
nota y las recompensas, pero casi nada lo decide solo:

- la ventana del desafío, si es obligatorio y si un intento es de recuperación los dice el nodo de
  `roadmap` en cada apertura (`ec/attempts/service/AttemptOpeningService.java:108-112`,
  `ec/attempts/service/AttemptOpeningTransactions.java:997`);
- la vida en juego es una reserva HTTP en `accounting` que se liquida por Kafka
  (`ec/attempts/service/AttemptResumption.java:89-97`, `acc/services/impl/challenges/ChallengeAttemptSettler.java:86-203`),
  con un trabajo que libera reservas viejas por si el cierre no llegó
  (`acc/services/impl/challenges/StaleReservationRule.java:41-54`);
- la entrega y la nota llegan por eventos de `theoretical-challenge`
  (`ec/attempts/service/AttemptFactTransitions.java:68-70`), y el intento pasa por siete estados
  para seguir esa conversación (`ec/shared/domain/enums/AttemptStatus.java:8-21`).

Para sostener eso tiene outbox, recibos de eventos, siete trabajos programados
(`ec/bootstrap/EngineBackground.java:17-20`) y stubs de los demás servicios
(`ec/platform/stubs/`).

El backend nuevo no tiene desafíos. Sin ellos las monedas de `economy` no se ganan y el panel de
`reporting` no tiene actividad.

## Qué se quiere lograr

- El docente de una cohorte crea un desafío teórico en borrador, lo configura, compone sus
  preguntas en `theoretical` y lo publica. Al publicarlo, la configuración queda congelada.
- El alumno validado de la cohorte ve los desafíos publicados, abre un intento (o retoma el que
  tiene abierto), responde en `theoretical` y lo entrega. Recibe su nota y si aprobó.
- Los primeros intentos son gratis; desde ahí, cada intento pone una vida en juego: si lo
  desaprueba, la pierde. Sin vidas, no puede abrir un intento que las pida.
- La primera vez que aprueba un desafío recibe sus monedas (en `economy`) y su XP (que acreditará
  `roadmap` en la ola C).
- Si el intento tiene tiempo, al vencer se entrega solo con lo que el alumno guardó.
- El docente ve cómo le fue a cada alumno en cada desafío; el alumno, cómo le fue a él.
- Una cohorte no se archiva con intentos abiertos.

## Fuera de alcance

Specs siguientes de `challenges`, en este orden sugerido:

1. `challenges-versiones`: editar un desafío publicado (versión N+1,
   `ec/challenges/service/ChallengeEditing.java:151-153`) y copiar un desafío
   (`ec/challenges/controller/ChallengeCopyController.java:72`, `:117`).
2. `challenges-notas`: nota de la cohorte (`ec/progress/model/CourseGrade.java:66-85`), corrección
   manual (`ec/attempts/controller/ManualGradingController.java:47`), revisión de notas
   (`GradeRevisionController.java:56`), anular y revertir un intento
   (`AttemptAnnulmentController.java:49`, `AttemptReversalController.java:57`), rectificar un
   resultado y ocultar el resultado hasta el cierre (`ec/shared/domain/enums/ResultsVisibility.java:23-25`).
3. `challenges-items`, junto con `economy-items`: escudos y multiplicadores de XP y de monedas
   (`ec/attempts/model/ItemEffect.java:10-14`, `ec/attempts/service/AttemptRewardRules.java:175-190`).
4. Con `roadmap` (ola C): ventana y obligatoriedad por nodo, desafíos de recuperación de vidas
   (`ec/shared/domain/enums/AttemptType.java:11-13`, `AttemptRewardRules.java:126-128`), exámenes
   (`AttemptType.java:20-26`), rachas (`ec/attempts/service/StreakService.java:42`), la penalidad de
   XP por reintentos y la acreditación de la XP (`services/roadmap/src/main/java/com/utn/tpi/roadmap/services/ProgressService.java:200`).
5. Entrega tardía con penalidad (`PAR-19`, `PAR-20`), espera entre intentos
   (`ec/shared/api/challenges/ChallengeSettingsBody.java:70`) y escala distinta de 100
   (`ChallengeSettingsBody.java:79`).

Van a otros módulos: los desafíos prácticos (`practical`, ola C), los de IA (tipo `LLM`) y el ajuste
por uso de IA `PAR-05` (`ai`, ola C).

Desaparecen:

- Outbox, Kafka, recibos de eventos y cartas muertas (`ec/outbox/OutboxPublisher.java:37`,
  `ec-mig/V20:3`).
- Los trabajos programados del viejo, salvo el vencimiento de intentos: apertura por barrido,
  recuperación de copias, de intentos prácticos y teóricos, provisión y tiempo de autoevaluación
  (`ec/bootstrap/EngineBackground.java:17-20`), y el refresco de JWKS. El vencimiento queda como
  una tarea propia.
- La provisión asíncrona y los estados intermedios del intento (`PROVISIONING`, `SUBMITTED`,
  `EVALUATING`, `PENDING_MANUAL`, `AttemptStatus.java:8-21`): la apertura y la entrega son una
  transacción cada una.
- El callback HMAC de corrección (`ec/attempts/controller/CorrectionCallbackController.java:39-57`),
  el endpoint de entrega que siempre rechaza (`AttemptDeliveryRejectionController.java:26`, `:47`),
  los stubs, el diagnóstico del gateway, el `ping` y la siembra de desarrollo.
- La autopublicación por fecha (`ec/challenges/service/ChallengePublicationTransactions.java:110-127`):
  publicar es una acción del docente.
- `PAR-04`: se captura pero no entra en ningún cálculo del viejo
  (`ec/shared/domain/model/AttemptRewardParametersSnapshot.java:32`, `:70`).
- Los permisos `marketplace.*` y `outbox.*` (`reg:2215`, `:2222`, `:2325`, `:2332`).

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Desafío**

- *Cambia:* es siempre de una cohorte. El viejo admitía desafíos sin cohorte, solo del autor
  (`ec-mig/V86:3`). Se crea sobre una cohorte en borrador o activa, no archivada.
- Tipo: `THEORETICAL` en esta spec (`ec/shared/domain/enums/ChallengeType.java:8-10`); `PRACTICAL`
  llega con `practical`. El tipo no cambia.
- Título obligatorio de hasta 100 caracteres ya recortado; descripción opcional de hasta 20.000
  (`ec/shared/api/challenges/ChallengeTextLimits.java:10`, `:13`).
- *Cambia:* la descripción es **texto plano**. El viejo guardaba el HTML tal como llegaba y le pedía
  al cliente que lo limpiara (`ec/shared/api/challenges/ChallengeIntroResponse.java:14-15`). El texto
  enriquecido llega con un sanitizador por lista de lo permitido (`AGENTS.md`, n.º 7).
- Dificultad `BASIC`, `MEDIUM` o `ADVANCED` (`ec/shared/domain/enums/ChallengeDifficulty.java:8-12`),
  que elige la XP de `PAR-01`: `easy`, `medium` y `hard` (`AttemptRewardRules.java:169-171`).
- *Cambia:* **obligatorio** es un dato del desafío (falso por defecto). En el viejo lo decidía el
  nodo de `roadmap` y se congelaba en el intento (`AttemptOpeningTransactions.java:997`); el campo de
  la versión había quedado sin uso (`ec/shared/persistence/entity/ChallengeVersionEntity.java:91`).
  Elige las monedas de `PAR-03`: `mandatory` u `optional`.
- Intentos gratis extra (`retries`): de 0 a `PAR-13`, 0 por defecto (`ec-mig/V4:7`,
  `ec/challenges/model/DefinitionValidation.java:28-29`).
- Umbral de aprobación: de 0 a 100, 60 por defecto (`ec-mig/V4:8`, `:13`;
  `ec/attempts/service/AttemptGradingPolicy.java:12`).
- Tiempo por intento opcional, de 1 a 10.080 minutos (`ChallengeSettingsBody.java:60`).
- *Cambia:* **vencimiento** opcional del desafío (fecha y hora, en el futuro al guardarlo). En el
  viejo la ventana era del nodo (`AttemptOpeningService.java:108-112`).
- Monedas opcionales de 0 a 100.000 (si no, `PAR-03`) y XP opcional de 0 a 100.000 (si no, `PAR-01`)
  (`ChallengeSettingsBody.java:98`, `:101`; `ec/attempts/service/AttemptCompletionService.java:325`;
  `AttemptRewardRules.java:151-152`).
- Qué intento cuenta: `BEST` (por defecto), `LAST` o `FIRST_PASSED`
  (`ec/shared/domain/enums/CountedAttempt.java:8-12`, `ec/progress/model/CountedAttemptRule.java:24-27`).
- Cuándo ve el alumno la corrección completa: `ON_PASS` (por defecto), `AFTER_DUE_DATE` o `NEVER`
  (`ec/shared/domain/enums/CorrectionRelease.java:6-10`; nulo se leía como `ON_PASS`,
  `ChallengeVersionEntity.java:178`). *Cambia:* `AFTER_DUE_DATE` reemplaza a `AFTER_NODE_CLOSE`,
  porque el vencimiento ahora es del desafío.
- **Estados:** borrador → publicado → archivado, o borrador → archivado
  (`ec/shared/domain/enums/ChallengeStatus.java:28-30`). Nunca se vuelve a borrador.
- *Cambia:* se edita **solo en borrador** (409 si no). El viejo creaba una versión nueva al editar
  uno publicado (`ChallengeEditing.java:151-153`); eso llega con `challenges-versiones`.
- **Publicar** pide que el contenido esté listo (lo dice `theoretical` por el puerto) y una cohorte
  no archivada. Congela la configuración en la **versión 1** y le pide al contenido que congele la
  suya, en la misma transacción. *Cambia:* en el viejo publicar no creaba versión; el intento se
  fijaba a la versión vigente al abrir (`AttemptOpeningTransactions.java:989`).
- *Cambia:* **archivar** un desafío con intentos abiertos responde 409. El viejo no lo revisaba
  (`ChallengePublicationTransactions.java:69-99`).

**Intento**

- Lo abre el alumno validado de la cohorte (`courses.spi.CohortMemberships.isValidatedStudent`),
  sobre un desafío publicado, con la cohorte activa y antes del vencimiento.
- Si ya tiene uno abierto en ese desafío, abrir devuelve ese (`AttemptOpeningService.java:82-86`).
  Nunca hay dos abiertos del mismo alumno en el mismo desafío (`ec-mig/V7:2-5`).
- Se numeran desde 1. Los primeros `1 + retries` son gratis; desde el siguiente, cada intento **pone
  una vida en juego**, salvo que el alumno ya haya aprobado el desafío
  (`AttemptOpeningTransactions.java:743-757`). Sin una vida disponible, no se abre (409) y no queda
  nada (en el viejo la reserva rechazaba, `acc/services/impl/lifeholds/LifeHoldTransactionServiceImpl.java:86-88`).
- Vence a los minutos del tiempo por intento o al vencimiento del desafío, lo que llegue antes
  (`AttemptOpeningTransactions.java:966-981`). Sin ninguno de los dos, no vence.
- Al abrirlo se congelan las monedas y la XP máxima que puede ganar, con `PAR-01` y `PAR-03` de ese
  momento (`AttemptOpeningTransactions.java:1009`).
- **Entrega:** el alumno lo entrega una vez. Entregarlo de nuevo devuelve el mismo resultado, sin
  corregir otra vez ni mover monedas ni vidas.
- **Vencimiento:** al pasar la hora, el intento se entrega solo con lo que el alumno había guardado,
  como la acción por defecto de los teóricos (`ec/attempts/service/AttemptExpirationPolicy.java:25-33`).
  Lo hace una tarea cada minuto y, si alguien lo toca antes, el primer acceso.
- **Retiro:** si al entregar o vencer el alumno ya no está validado en la cohorte, el intento queda
  **cancelado**: no se corrige, no da nada y su vida en juego se libera.
- Estados: abierto, corregido o cancelado. *Cambia:* el viejo tenía siete (`AttemptStatus.java:8-21`).

**Nota y recompensas**

- La nota la calcula el contenido (`theoretical`), de 0 a 100 con dos decimales. Aprueba si es
  mayor o igual al umbral (`AttemptGradingPolicy.java:47-51`).
- **Solo la primera aprobación** del alumno en el desafío da monedas y XP; las siguientes no dan
  nada (`ec/attempts/service/AttemptRewardEligibility.java:23-31`). Un intento desaprobado no da
  monedas (`AttemptRewardRules.java:46-58`) ni XP.
- Monedas: las del desafío o, si no tiene, las de `PAR-03` según sea obligatorio u optativo.
- XP: la máxima (la del desafío o la de `PAR-01` por dificultad) por la nota sobre 100, redondeada
  a entero hacia arriba desde ,5; con nota menor que 100 no pasa de la máxima menos 1
  (`ec/attempts/service/experience/ExperienceEngine.java:41-82`). *Cambia:* sin ajuste por IA,
  ítems, penalidad ni rachas (ver "Fuera de alcance"). La XP se publica en el evento; la acredita
  `roadmap`.
- **Vida:** si el intento tenía una vida en juego, aprobarlo la libera y desaprobarlo la descuenta
  (`AttemptRewardRules.java:137-147`, `acc/services/impl/challenges/ChallengeAttemptSettler.java:82-83`
  y `:166-198`). Cancelarlo la libera. Todo eso lo hace `economy` por su `spi`, dentro de la
  transacción del intento.

**Resultado de un alumno en un desafío**

- En curso (tiene intentos y no aprobó, y le quedan gratis), aprobado o desaprobado (usó los
  gratis sin aprobar; puede seguir con vidas y pasar a aprobado). *Cambia:* el viejo tenía
  `NOT_STARTED`, `IN_PROGRESS`, `COMPLETED` y `FAILED` (`ec/shared/domain/enums/ChallengeProgressStatus.java:8-14`);
  "sin empezar" acá es no tener fila.
- La nota que cuenta sale de la regla del desafío entre los intentos corregidos
  (`ec/progress/service/ChallengeScoreResolver.java:40-58`).

**Quién puede qué** (catálogo viejo `reg:2192-2346`; papel = asignación en la cohorte, de
`courses.spi.CohortMemberships`)

En el viejo, el administrador escribía cualquier desafío; con cohorte, el papel de docente o gestor
escribía y el de solo lectura leía (`ec/challenges/service/ChallengeAccess.java:37-39`, `:276-288`).
Crear pedía ser editor de la cohorte (`ec/challenges/service/ChallengeLifecycle.java:87-89`). Los
permisos `challenge.read` y `challenge.write` eran de administrador, gestor y docente
(`reg:2193-2206`); abrir y entregar, del alumno (`reg:2237-2243`); ver el progreso de un curso,
docente o gestor con asignación (`ec/progress/service/ProgressAccessPolicy.java:86-90`).

| Acción | Quién |
|---|---|
| Ver los desafíos de una cohorte (todos los estados) y uno por id | cualquier papel en la cohorte, también solo lectura; o administrador, en cualquiera |
| Crear, editar, publicar y archivar | papel de gestor o docente en la cohorte; o administrador, en cualquiera |
| Ver los resultados de un desafío (todos los alumnos) y un intento de un alumno | cualquier papel en la cohorte; o administrador, en cualquiera |
| Ver los desafíos publicados de su cohorte, abrir, entregar, ver sus intentos y sus resultados | el alumno validado de la cohorte (`reg:2237`, `:2268`) |

## Criterios de aceptación

**Autoría**

1. Dado un docente con papel en una cohorte activa, cuando crea un desafío teórico con título,
   dificultad `MEDIUM` y sin monedas ni XP, entonces recibe 201 en borrador, con `retries` 0, umbral
   60, `BEST` y `ON_PASS`.
2. Dado un título de 101 caracteres (también en hangul), una descripción de 20.001, `retries` mayor
   que `PAR-13`, un umbral de 101, un tiempo de 0 o de 10.081, monedas o XP de 100.001, o un
   vencimiento en el pasado, entonces recibe 400. Con 100, 20.000, `PAR-13`, 100, 10.080 y 100.000,
   pasa.
3. Dado un desafío publicado, cuando el docente lo edita, entonces recibe 409 y nada cambia.
4. Dado un desafío sin contenido listo, cuando se publica, entonces recibe 409 `content-not-ready`
   con el motivo de `theoretical` y sigue en borrador. Con contenido listo pasa a publicado y queda
   la versión 1 con su configuración; editarlo después no cambia la versión.
5. Dado un docente de solo lectura, un docente sin papel, un gestor sin papel o un alumno, cuando
   intentan crear, editar, publicar o archivar, entonces reciben 403. El de solo lectura sí lo ve;
   el administrador sin papel hace todo.
6. Dado un desafío con un intento abierto, cuando se lo archiva, entonces recibe 409; sin intentos
   abiertos, pasa a archivado y nadie abre un intento nuevo (409).

**Intentos**

7. Dado un alumno validado y un desafío publicado, cuando abre un intento, entonces recibe 201 con
   el intento 1 abierto; cuando lo abre otra vez, recibe 200 con el mismo intento.
8. Dado un alumno con la inscripción pendiente, de otra cohorte o retirado, cuando abre un intento,
   entonces recibe 403; dado un desafío en borrador, archivado, vencido o de una cohorte archivada,
   recibe 409 `challenge-not-open`.
9. Dados dos pedidos de abrir que llegan a la vez para el mismo alumno y desafío, entonces queda un
   solo intento abierto, los dos reciben el mismo id, y como mucho una vida reservada.
10. Dado un desafío con `retries` 1, cuando el alumno abre los intentos 1 y 2, entonces ninguno pone
    vida en juego; el 3 sí, y sus vidas disponibles bajan en 1 mientras está abierto.
11. Dado un alumno sin vidas disponibles, cuando abre un intento que pone una en juego, entonces
    recibe 409 `no-lives-left` y no queda intento.
12. Dado un intento abierto, cuando el alumno lo entrega, entonces recibe 200 con la nota (la del
    contenido) y si aprobó; con nota igual al umbral, aprobó.
13. Dados dos pedidos de entrega que llegan a la vez para el mismo intento, entonces se corrige una
    sola vez, los dos reciben el mismo resultado, y hay como mucho un asiento de monedas y uno de
    vidas para ese intento.
14. Dado un intento de otro alumno, cuando un alumno lo pide o lo entrega, entonces recibe 404.
15. Dado un intento con tiempo de 1 minuto, cuando pasa la hora sin entrega, entonces la tarea lo
    corrige con lo guardado (con la hora fija del test) y queda corregido; entregarlo después
    devuelve ese resultado.
16. Dado un alumno retirado de la cohorte con un intento abierto que tenía una vida en juego,
    cuando vence o se entrega, entonces queda cancelado, sin nota, y la vida reservada se libera
    sin asiento.

**Recompensas y vidas**

17. Dado un desafío optativo sin monedas propias y `PAR-03` `{mandatory: 100, optional: 50}`,
    cuando el alumno lo aprueba por primera vez con 80, entonces tiene 50 monedas más (un asiento
    `CHALLENGE_CREDIT` con referencia al intento) y el intento dice XP = `round(250 × 0,80)` = 200
    con `PAR-01.medium` 250; con nota 100, 250; con 99,9, 249.
18. Dado un alumno que ya aprobó el desafío, cuando lo vuelve a aprobar, entonces no recibe
    monedas ni XP, y ese intento no puso vida en juego.
19. Dado un intento con una vida en juego, cuando se desaprueba, entonces el alumno tiene una vida
    menos (un asiento `CHALLENGE_DEBIT`); cuando se aprueba, la vida vuelve a estar disponible sin
    asiento.
20. Dado un `PAR-03` cambiado después de abrir el intento, cuando se aprueba, entonces se pagan las
    monedas congeladas al abrir.

**Resultados**

21. Dado un desafío con `retries` 0 y `LAST`, cuando el alumno desaprueba (40) y después aprueba con
    una vida (70), entonces su resultado pasa de en curso a desaprobado y a aprobado, con nota 70; con
    `BEST` y notas 90 y 70 (la segunda sin recompensa), la nota es 90.
22. Dado un docente con papel, cuando pide los resultados del desafío, entonces ve una fila por
    alumno con intentos (nombre y legajo de `courses.spi.CohortRoster`); el alumno ve solo los suyos.

**Cohorte y aislamiento**

23. Dada una cohorte con un intento abierto, cuando se la archiva, entonces recibe 409 con motivo
    `OPEN_CHALLENGE_ATTEMPTS` y la cohorte sigue activa.
24. Dadas dos organizaciones, cuando una pide un desafío, un intento o los resultados de la otra,
    entonces recibe 404; abrir un intento en un desafío de otra organización, 404.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
