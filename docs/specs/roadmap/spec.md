# Roadmap: secciones, nodos, desbloqueo, XP y recuperación de vidas

Primera spec de `roadmap` (ola C, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: el docente
arma el camino de una cohorte en secciones y nodos, con reglas de desbloqueo; el alumno ve qué tiene
abierto, qué le falta, su XP y su nivel; un desafío dentro del camino solo se abre si el camino lo
deja; y un nodo de recuperación le devuelve una vida al alumno que se quedó sin ninguna. Sale de
`services/roadmap`, que es demasiado grande para una sola spec: las siguientes están en "Fuera de
alcance".

Esta spec cierra lo que la ola B dejó para `roadmap`:

| Pendiente | Dónde lo dejaron | Qué hace esta spec |
|---|---|---|
| Ventana y obligatoriedad de los desafíos: quién manda | `docs/specs/challenges/plan.md`, huecos n.º 3; `docs/specs/community/plan.md`, huecos n.º 1 | El cierre y la obligatoriedad siguen siendo del desafío; el camino suma la apertura y las reglas, por un puerto invertido de `challenges` (criterios 10 a 18) |
| Recuperación de vidas | `docs/specs/challenges/plan.md`, huecos n.º 4; `docs/specs/economy/spec.md`, "Fuera de alcance" n.º 1; `PLAN.md` §11, huecos n.º 7 | Entra: nodos de recuperación (criterios 21 a 25) |
| XP acreditada desde `challenges` | `docs/specs/challenges/plan.md`, decisión "La XP se calcula y se publica en `AttemptGraded`, pero no se acredita" | Entra: la XP de desafíos se suma de `challenges.spi` al leer, sin copia ni oyente (criterio 19) |
| Premios en XP (cofres de `market`) | `docs/specs/market/plan.md`, huecos n.º 3 | Entra la puerta: `roadmap.spi.XpCredits` (criterio 20). Los cofres siguen en `market-cofres` |
| Premio en monedas del minijuego de cofres | `PLAN.md` §11, huecos n.º 9 | No entra: va en `roadmap-cofre`, con el tipo de crédito nuevo en `economy` (ver "Fuera de alcance") |
| Aspectos del robot que lee `roadmap` | `docs/specs/market/plan.md`, huecos n.º 4 | No entra: `roadmap-avatar`, cuando exista `market-aspectos` |

Rutas del sistema viejo: `rm/` es `services/roadmap/src/main/java/com/utn/tpi/roadmap/`, `rm-mig/` es
`services/roadmap/src/main/resources/db/migration/`, `rm-props` es
`services/roadmap/src/main/resources/application.properties`, `ec/` es
`services/engine-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`, `acc/` es
`services/accounting/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es `platform/registry/services.yml`.

## Problema

En el sistema viejo `services/roadmap` (701 archivos y 70.786 líneas de producción, 659 archivos y
128.529 líneas de test, 98 migraciones; contado el 2026-12-19) decide qué puede intentar el alumno,
pero casi nada lo decide solo:

- el motor le pregunta por HTTP en cada apertura si el alumno puede abrir el desafío del nodo, y de
  ahí saca la ventana, si es obligatorio y el tipo de intento (`ec/attempts/service/AttemptOpeningService.java:88`,
  `:108-126`);
- la XP llega por Kafka desde el motor y se copia en un libro propio (`rm/services/ProgressService.java:154-221`),
  con revisiones, rectificaciones y reversiones que siguen a otros servicios (`:275-359`,
  `rm/services/AttemptReversalService.java`);
- la estructura se copia a Neo4j para leerla, con una marca de pendiente por edición, una copia cada
  5 s y una reconciliación cada hora (`rm-props:289-303`), y se lee de Postgres cuando Neo4j falla
  o la copia está atrasada (`rm/graph/read/GraphReadSwitch.java`);
- tiene outbox, trece trabajos programados y doce clientes HTTP (`rm/clients/`).

El backend nuevo no tiene camino. `challenges` abre cualquier desafío publicado (su apertura no
pregunta nada más), la XP se calcula en cada intento y nadie la suma, y las vidas solo bajan o se
compran.

## Qué se quiere lograr

- El docente de una cohorte arma su camino: secciones en orden y, en cada una, nodos de contenido
  (un texto y un enlace) y nodos de desafío (un desafío de `challenges` de esa cohorte).
- Cada sección y cada nodo pueden tener una **regla de desbloqueo**: grupos `AND` u `OR`
  anidados de "aprobó tal nodo", "completó tal sección" y "tiene al menos tanta XP". Y una **fecha
  de apertura**. El sistema no deja guardar una regla que cierre un ciclo.
- El alumno ve su camino: qué nodos tiene abiertos, cuáles cerrados y qué le falta, cuáles aprobó y
  cuáles vencieron; su XP y su nivel.
- Abrir un intento de un desafío que está en el camino respeta el camino: sin las reglas cumplidas o
  antes de la apertura, `challenges` no lo abre.
- Un **nodo de recuperación** solo se abre con cero vidas; aprobarlo devuelve una vida, sin monedas
  ni XP.
- Otro módulo (los cofres de `market`) puede acreditar XP, que suma al nivel pero no abre reglas.

## Fuera de alcance

Specs siguientes de `roadmap`, en este orden sugerido:

1. `roadmap-lecturas`: marcar un nodo de contenido como leído y usarlo como requisito
   (`rm/services/SectionReadingProgressService.java`, `rm/services/SectionPrerequisiteService.java:158-162`,
   permiso `roadmap.student-progress.write`, `reg:2560-2566`).
2. `roadmap-excepciones`: fin y reintentos propios de un alumno en un nodo (`rm-mig/V108__student_node_exception.sql`,
   `rm/services/StudentNodeExceptionService.java`). Como el cierre es del desafío, necesita un cambio
   en `challenges`.
3. `roadmap-paneles`: calendario y próximos desafíos (`rm/services/ChallengeCalendarService.java`,
   `rm/services/StudentChallengeWindows.java`), tableros del alumno y de la cohorte
   (`rm/services/dashboard/`), la disponibilidad obligatoria por alumno (`rm-mig/V52`,
   `rm/services/MandatoryAvailabilityService.java`).
4. `roadmap-insignias`, `roadmap-rachas` y `roadmap-ranking` (`rm/services/BadgeEvaluator.java`,
   `rm/services/StreakService.java`, `rm/services/RankingService.java`).
5. `roadmap-cofre`: el memotest con premio en monedas (`rm/services/chest/ChestGameService.java`,
   `acc/controllers/coins/ChestRewardController.java:46-49`), con un tipo de crédito nuevo en el `spi`
   de `economy` (`PLAN.md` §11, huecos n.º 9).
6. `roadmap-recuperacion-pool`: rotar el desafío de recuperación entre varios
   (`rm/services/RecoveryChallengeResolver.java:43-89`, `rm-mig/V101`, `rm-mig/V111`) y generarlo
   con IA (`rm/services/recovery/RecoveryProvisioningService.java:107-179`, con `ai`).
7. `roadmap-estructura`: varios caminos por cohorte y copiar uno (`rm-mig/V27`, `rm/services/RoadmapCloner.java:101`),
   subsecciones (`rm/entities/SectionEntity.java:94`, `rm/services/SubsectionGuard.java:32`),
   caminos por grupo de la cohorte (`rm/entities/RoadmapEntity.java:92-99`), exámenes (`NodeType.EXAM`),
   posiciones en pantalla, relaciones con tipo, nodos de inicio y fin, registro de ediciones y el
   nodo apagado a mano (`rm/entities/NodeEntity.java:93-98`).
8. `roadmap-avatar`: avatares, personaje del profesor, mentor del curso y aspectos del robot
   (`rm/services/StudentAvatarService.java`, `ProfessorCharacterService.java`,
   `CourseMentorService.java`, `RobotSkinService.java`), este último con `market-aspectos`.

Van a otros módulos: los nodos con IA (`rm-mig/V104__node_ai_mode_and_level.sql`,
`rm/services/NodeAiLock.java`) con `ai`; las secciones de la materia con `courses-contenidos` (el
viejo las sincronizaba, `rm/services/CourseSectionSyncService.java`); avisar "subiste de nivel" o
"completaste un nodo" con `notifications` (ver huecos en `plan.md`).

Desaparecen:

- **Neo4j**, su copia, la marca de pendiente, la reconciliación y el circuito de lectura
  (`rm/graph/`, `rm-mig/V50`, `rm-mig/V102`, `rm-props:289-303`, `:362-409`). Se reemplaza por
  PostgreSQL y el camino entero en memoria (ver `plan.md`, "Enfoque").
- El libro de XP copiado (`rm/entities/XpMovementEntity.java`), sus revisiones, rectificaciones y
  reversiones: la XP de desafíos se lee de `challenges`.
- Outbox, Kafka, los eventos `NODE_COMPLETED`, `NODE_UNLOCKED` y
  `ROADMAP_MANDATORY_AVAILABILITY_CHANGED` (`rm/events/outbox/OutboxService.java:29-38`), y los
  barridos que cubrían eventos perdidos (`rm/services/ChallengePublicationSweep.java:50-54`).
- La ventana del nodo como fuente de fechas del motor (`ec/attempts/service/AttemptOpeningService.java:108-111`):
  el cierre es del desafío (`docs/specs/challenges/spec.md`, "Desafío").
- Las aristas planas `node_prerequisite` y `section_prerequisite`: todo requisito es una regla.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Camino**

- *Cambia:* una cohorte tiene **un** camino. El viejo admitía varios con uno principal
  (`rm-mig/V27__roadmap_many_per_course.sql`, índice `uq_roadmap_primary_course`). Nace con la
  primera sección.
- No se edita el camino de una cohorte archivada ni dada de baja.

**Sección**

- Nombre de 3 a 80 caracteres ya recortado (`rm/dtos/GraphValidation.java:11-17`), posición, fecha
  de apertura opcional y regla opcional.
- Está **completa** cuando el alumno aprobó todos sus nodos de desafío obligatorio que no son de
  recuperación; sin ninguno, está completa (`rm/services/SectionPrerequisiteService.java:150-156`,
  `rm/services/CompletionCountability.java:18-20`). *Cambia:* obligatorio lo dice el desafío
  (`challenges`), no el nodo (`rm/entities/NodeEntity.java:80-81`).
- *Cambia:* un desafío archivado que el alumno no aprobó no cuenta para completar la sección.

**Nodo**

- De **contenido** (título, descripción y enlace) o de **desafío** (además, el desafío). El tipo y el
  desafío no cambian después de crearlo.
- Título de 2 a 80 caracteres ya recortado; descripción de hasta 2.000 en texto plano; enlace de
  hasta 2.000, solo `http` o `https` (`rm/dtos/GraphValidation.java:11-17`; el esquema es nuevo).
- El desafío es de la misma cohorte, no está archivado al agregarlo y está **en un solo nodo** del
  camino.
- Política de vidas: `STANDARD` o `RECOVERY` (`rm/entities/NodeEntity.java:83-86`). *Cambia:* sale
  `LLM` (con `ai`).
- Fecha de apertura opcional (`rm/entities/NodeEntity.java:100-102`). *Cambia:* sin fecha de fin: el
  cierre es el vencimiento del desafío.
- **Aprobado**: el resultado del alumno en el desafío está aprobado (lo dice `challenges`).

**Reglas de desbloqueo** (`rm/rules/RuleEvaluator.java:59-81`, `rm/entities/UnlockRuleGroupEntity.java:41-55`)

- Un grupo `AND` u `OR`, con XP mínima opcional y operandos: otro grupo, "aprobó el nodo X" o
  "completó la sección Y". `AND` pide todos, `OR` al menos uno; la XP mínima se suma a eso.
- Profundidad hasta 5 (`rm-props:334`). *Cambia:* hasta 20 operandos por grupo, 50 hojas por regla y
  XP mínima de 1 a 10.000.000; el viejo no tenía tope. Grupo vacío sin XP mínima, hoja repetida en
  un grupo, hoja a un nodo de contenido o de recuperación, o a algo de otro camino: no se guarda
  (`rm/rules/RuleTreeValidator.java:43-68`).
- La XP de una regla es la de desafíos, **sin** la acreditada por otros módulos
  (`rm/services/RuleXpService.java:42-61`).
- **Sin ciclos**: completar un nodo pide entrar a su sección; completar una sección pide completar
  sus nodos de desafío que no son de recuperación (todos: si un desafío pasa a obligatorio después,
  no puede aparecer un ciclo); una regla pide lo que nombra. Una regla que cierra un ciclo no se guarda
  (`rm/services/DependencyGraphService.java:31-42`, `:91-99`).

**Abrir un desafío que está en el camino**

- Se pregunta solo al abrir un intento **nuevo**; retomar el abierto no pregunta
  (`ec/attempts/service/AttemptOpeningService.java:84-86`, antes del gate en `:88`).
- Se abre si: pasó la apertura de su sección y la suya, se cumple la regla de su sección y la suya,
  y, si es de recuperación, el alumno tiene **cero vidas**, contando las que están en juego
  (`rm/services/GateEvaluator.java:276-279`). El vencimiento, el estado del desafío y la cohorte
  los sigue mirando `challenges`.
- Un desafío que no está en el camino se abre como hasta ahora.

**Recuperación** (`ec/attempts/service/AttemptRewardRules.java:52`, `:126-127`, `:141-142`;
`ec/attempts/service/experience/ExperienceEngine.java:44-46`; `acc/services/impl/challenges/ChallengeAttemptSettler.java:269-285`)

- Todo intento de un desafío de recuperación es **de recuperación**: nunca pone una vida en juego, no
  da monedas ni XP, y aprobarlo no cuenta como "ya aprobó" para los demás intentos.
- Aprobarlo suma **una vida**, cortada en el máximo de `PAR-12` (en el máximo, no suma y no es un
  error). Desaprobarlo no hace nada.
- Cada intento aprobado suma su vida, también si el alumno ya lo había aprobado antes (el nodo solo
  se abre con cero vidas). *Cambia:* el viejo rotaba el desafío en cada uso; eso es
  `roadmap-recuperacion-pool`.

**XP y nivel**

- XP de desafíos: la suma de la XP de los intentos del alumno en la cohorte (la calcula `challenges`,
  `docs/specs/challenges/spec.md`, "Nota y recompensas"). *Cambia:* el viejo la copiaba de un evento
  (`rm/services/ProgressService.java:154-221`) y sumaba también la de intentos desaprobados (`:207`).
- XP acreditada: la que acredita otro módulo por `roadmap.spi.XpCredits`, de 1 a 1.000.000 por vez
  (`rm/events/XpEventLimits.java:15`), una vez por referencia (`rm-mig/V110__xp_movement_market_chest_source.sql:34`).
- Nivel: el último de la curva `PAR-09` cuya XP pedida es menor o igual al total
  (`rm/services/LevelService.java:67-91`). *Cambia:* la curva sale de la organización
  (`administration.spi.Parameters`) y no de la cohorte, como `economy` con `PAR-12` (`PLAN.md` §11
  n.º 89).

**Quién puede qué** (catálogo viejo `reg:2459-2473`, `:2502-2515`, `:2552-2573`; papel = asignación
en la cohorte, de `courses.spi.CohortMemberships`)

En el viejo, el administrador y el gestor leían y editaban cualquier cohorte sin ser su docente
(`roadmap.cohort.read` y `roadmap.cohort.write`, `reg:2459-2473`); ver y editar el camino eran de
administrador, gestor y docente (`reg:2502-2515`, el alumno también veía); el progreso propio, del
alumno (`reg:2552-2558`), y el de otros, del administrador y el docente (`reg:2567-2573`).

| Acción | Quién |
|---|---|
| Ver el camino de una cohorte con sus reglas | cualquier papel en la cohorte; o administrador o gestor, en cualquiera |
| Crear, editar y borrar secciones y nodos | papel de gestor o docente en la cohorte; o administrador o gestor, en cualquiera |
| Ver su camino con su estado, su XP y su nivel | el alumno validado de la cohorte |
| Ver el camino, la XP y el nivel de un alumno | una cuenta docente con cualquier papel en la cohorte, también de solo lectura; o administrador, en cualquiera |

Para el último renglón el viejo daba el permiso al **docente** y al administrador, no al gestor
(`reg:2567-2573`, `default_packs: [ADMIN, PROFESSOR]`). Se conserva: una cuenta gestor no ve el
progreso de un alumno, aunque edite el camino.

## Criterios de aceptación

**Estructura**

1. Dado un docente con papel en una cohorte activa sin camino, cuando crea la sección "Unidad 1",
   entonces recibe 201 y el camino de la cohorte la muestra; dos primeras secciones a la vez dejan
   un solo camino con las dos.
2. Dado un nombre de sección de 2 o de 81 caracteres (también en hangul), un título de nodo de 1 o de
   81, una descripción de 2.001, un enlace de 2.001 o con esquema `javascript:`, `data:` o sin
   esquema, o una sección número 51 o un nodo número 501 en el camino, entonces recibe 400 y nada
   cambia. Con 3 y 80, 2 y 80, 2.000 y un `https://` de 2.000, pasa.
3. Dado un desafío de otra cohorte, inexistente o archivado, cuando se agrega como nodo, entonces
   recibe 400; dado un desafío que ya está en otro nodo, recibe 409 `challenge-already-in-roadmap`.
4. Dada una regla de profundidad 6, con 21 operandos en un grupo, con 51 hojas, con un grupo vacío
   sin XP mínima, con XP mínima 0 o 10.000.001, con una hoja repetida, con una hoja a un nodo de
   contenido, a uno de recuperación o a una sección de otra cohorte, o con un campo de más, entonces
   recibe 400. Con profundidad 5, 20 operandos, 50 hojas y XP 10.000.000, pasa.
5. Dado un nodo A que pide el nodo B, cuando B pide A, entonces recibe 409 `rule-cycle`; también si
   el nodo de desafío A pide completar su propia sección, y si la sección S2 pide completar la S1 y
   un nodo de desafío de S1 pide completar S2.
6. Dados dos pedidos que llegan a la vez, uno que hace que A pida B y otro que hace que B pida A,
   entonces uno recibe 200 y el otro 409 `rule-cycle`, y el camino guardado no tiene ciclo.
7. Dado un nodo o una sección que nombra una regla, cuando se lo borra, entonces recibe 409
   `referenced-by-rule` con quién lo nombra; dada una sección con nodos, 409 `section-not-empty`;
   sin nada de eso, 204.
8. Dado un docente de solo lectura, un docente sin papel o un alumno, cuando crean, editan o borran,
   entonces reciben 403; el administrador y el gestor sin papel lo hacen. En una cohorte archivada,
   editar recibe 409.

**Progreso y apertura**

9. Dado un alumno validado, cuando pide su camino, entonces ve cada sección (completa o no) y cada
   nodo de desafío con su estado (`PASSED`, `AVAILABLE`, `LOCKED` con lo que falta, `NOT_YET_OPEN`,
   `CLOSED`, `UNAVAILABLE`), su XP y su nivel; un nodo de contenido que no está abierto no muestra
   su descripción ni su enlace; un alumno pendiente, retirado o de otra cohorte recibe 403.
10. Dado un desafío B cuyo nodo pide aprobar el nodo de A, cuando el alumno abre un intento de B sin
    haber aprobado A, entonces recibe 409 `challenge-locked` con motivo `RULE_NOT_MET` y no queda
    intento ni vida reservada; después de aprobar A, lo abre (201).
11. Dado un grupo `OR` de dos nodos, cuando el alumno aprobó uno solo, entonces la regla se cumple.
12. Dada una regla con XP mínima 200 y un alumno con 199 de desafíos, entonces el nodo está `LOCKED`
    con 1 de XP que falta; con 200, `AVAILABLE`. Con 199 de desafíos y 1.000 acreditados por
    `XpCredits`, sigue `LOCKED`.
13. Dada la sección S2 que pide completar S1, y S1 con un desafío obligatorio, uno optativo y uno de
    recuperación, cuando el alumno aprueba solo el obligatorio, entonces S1 está completa y S2 se
    abre; una sección sin desafíos obligatorios está completa.
14. Dada una apertura en el futuro en el nodo o en su sección, cuando el alumno abre un intento,
    entonces recibe 409 `challenge-locked` con motivo `NOT_YET_OPEN`; en el instante de la apertura
    (con la hora fija del test), lo abre.
15. Dado un desafío vencido que el alumno no aprobó, entonces su nodo está `CLOSED`; abrir lo rechaza
    `challenges` (409 `challenge-not-open`, como antes).
16. Dado un desafío publicado que no está en el camino, cuando el alumno abre un intento, entonces lo
    abre aunque el camino tenga reglas sin cumplir.
17. Dado un nodo obligatorio cuyo desafío se archivó sin que el alumno lo aprobara, entonces no
    impide completar su sección, y una regla que lo nombra lo da por cumplido.
18. Dado un intento abierto de B, cuando el docente cambia la regla de B y el alumno vuelve a abrir,
    entonces recibe 200 con el mismo intento.

**XP y nivel**

19. Dada la curva `{level_1: 0, level_2: 100, level_3: 300}` y un alumno que aprobó dos desafíos con
    40 y 60 de XP, entonces su XP de desafíos es 100 y su nivel es 2, con 300 para el siguiente; con
    99 de XP, nivel 1; con 300, nivel 3 y sin siguiente.
20. Dado `XpCredits.credit` con 50 de XP y la referencia R, cuando se llama dos veces, entonces hay un
    solo crédito y la segunda dice `repeated`; con la misma referencia y otra XP, 409
    `xp-credit-mismatch`; con XP 0 o 1.000.001, `IllegalArgumentException`; fuera de una transacción,
    `IllegalTransactionStateException`; para un alumno que no cursa, 409 `student-not-enrolled`. El
    crédito suma al nivel (criterio 19) y no a las reglas (criterio 12).

**Recuperación**

21. Dado un nodo de recuperación y un alumno con una vida (también si está en juego), cuando abre un
    intento, entonces recibe 409 `challenge-locked` con motivo `LIVES_AVAILABLE`; con cero vidas, lo
    abre (201) y el intento no pone vida en juego.
22. Dado ese intento, cuando lo aprueba, entonces el alumno tiene una vida (un asiento
    `RECOVERY_CREDIT` con referencia al intento), sin monedas ni XP; cuando lo desaprueba, nada
    cambia.
23. Dado un alumno que aprobó la recuperación, perdió esa vida y volvió a cero, cuando la aprueba de
    nuevo, entonces vuelve a tener una vida.
24. Dado un alumno que llega al máximo de vidas entre que abre la recuperación y la aprueba, cuando la
    aprueba, entonces no suma vida, no hay asiento y el intento queda corregido sin error.
25. Dados dos pedidos de entrega de la misma recuperación a la vez, entonces hay un solo asiento
    `RECOVERY_CREDIT`.

**Personal y aislamiento**

26. Dada una cuenta docente con cualquier papel en la cohorte o un administrador, cuando pide el camino
    de un alumno, entonces ve su estado, su XP y su nivel; una cuenta gestor (con o sin papel), un
    docente sin papel u otro alumno reciben 403.
27. Dadas dos organizaciones, cuando una pide el camino, una sección o un nodo de la otra, entonces
    recibe 404; `XpCredits.credit` con una cohorte de la otra, `NOT_FOUND`.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".

## Pendientes del dueño (de la revisión de T1 a T8)

Reglas del viejo que esta spec no trajo (`regla-perdida-del-viejo`). No están implementadas: cambian el
contrato de la estructura y las decide el dueño (traerlas en una tarea de `roadmap` o anotar en §11 que se
dejan). Lo que hace hoy el backend nuevo está en el mapa (`camino.md` y `recuperacion-vidas.md`, "Cuidados").

1. **El nodo de recuperación no tiene regla propia y todo camino conserva uno** (hallazgo 1). En el viejo:
   - darle una regla a un nodo de recuperación es 400 `node.recovery-has-prerequisites`: "se ofrece apenas el
     alumno se queda sin vidas" (`rm/services/RuleLeafEligibility.java:139-156`, llamada desde `:65-67`);
   - pasar a recuperación un nodo que tiene regla es 409 `node.recovery-node-has-prerequisites` (`:157-180`);
   - sacar de `RECOVERY`, apagar o borrar (también con su sección) el último nodo de recuperación del camino es
     409 `roadmap.recovery-node-required` (`rm/services/GraphValidator.java:395-438`, el error en `:446-448`).

   En el nuevo, un nodo de recuperación acepta una regla propia, que se exige además de las cero vidas, y un
   camino puede quedarse sin ninguno. **Caso del alumno trabado:** con cero vidas y los intentos gratis usados, el
   único nodo de recuperación pide aprobar el nodo B; B pone una vida en juego que el alumno no tiene
   (`no-lives-left`), y la recuperación da 409 `challenge-locked` `RULE_NOT_MET`
   (`D:\dev-cache\tmp\rev-roadmap\s7.out`). No puede avanzar hasta que compre una vida o el docente cambie el
   camino. Lo mismo, sin regla de por medio, en un camino sin nodos de recuperación.
2. **Una hoja no apunta a un nodo optativo** (hallazgo 2). En el viejo, una hoja de una regla (de nodo o de
   sección) que nombra un nodo no obligatorio es 400 `rule.optional-prerequisite`
   (`rm/services/RuleLeafEligibility.java:125-128`, llamada desde `:77` y `:98`). En el nuevo se guarda (201,
   `s7.out`). Ojo al decidir: en el viejo la obligatoriedad era del nodo; acá es del desafío y `challenges` la
   cambia en borrador sin avisar a `roadmap` (`plan.md`, "Decisiones", la de los ciclos), así que un control al
   guardar no alcanza: haría falta repetirlo al leer o al publicar.
