# Tareas: secciones, nodos, desbloqueo, XP y recuperación de vidas

Identificador para el gate: `roadmap/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo.
De T3 en adelante van de a una, salvo T6, que solo toca `economy` y puede ir en paralelo con T3 a
T5. T4 y T7 tocan `challenges` y T6 toca `economy`: esperan a que esos módulos cierren su spec
(`challenges/T5`, `economy/T9`) y nadie más puede estar trabajando en ellos a la vez.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`). Si una tarea necesita tocar algo fuera de "Puede tocar", avisa antes de hacerlo
(`fuera-de-alcance`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/roadmap/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `roadmap` (T2 trabaja en paralelo en `domain` e
  `infrastructure`)
- **Qué hacer:** `RuleParser` (JSON → grupo u hoja, con la lista de lo permitido del plan: un campo
  de más, un tipo equivocado, `node` y `section` juntos, `op` desconocido, todo 400); `RuleLimits`
  (profundidad 5, 20 operandos, 50 hojas, XP mínima de 1 a 10.000.000, grupo vacío sin XP mínima,
  hoja repetida en un grupo); `RuleEvaluator` (`AND`, `OR`, XP mínima, lo que falta, hojas de un
  desafío archivado dadas por cumplidas); `DependencyGraph` (los tres vértices y las aristas del
  plan, DFS, devuelve el ciclo); `LevelCurve` (`PAR-09` → nivel, XP pedida, siguiente y si es el
  último); `RoadmapLimits` (nombre de sección 3 a 80 y título 2 a 80, recortados y contados en
  caracteres; descripción hasta 2.000; enlace hasta 2.000 leído con `java.net.URI`, solo `http` y
  `https` con host; 50 secciones y 500 nodos); `NodeState` (estado de un nodo y de una sección con la
  precedencia del plan).
- **Listo cuando:** `RuleParserTest`, `RuleLimitsTest`, `RuleEvaluatorTest`, `DependencyGraphTest`,
  `LevelCurveTest`, `RoadmapLimitsTest` y `NodeStateTest` en verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: profundidad 5 sí y 6 no; 20 operandos sí y 21
  no; XP 10.000.000 sí y 10.000.001 no; nombre de sección de 80 en hangul sí y 81 no; `javascript:`,
  `data:`, `//host` y `https:` sin host no; cada ciclo del criterio 5 encontrado y un camino sin
  ciclo aceptado; curva del criterio 19 con 99, 100 y 300. Roturas a propósito: aceptar un campo
  desconocido en `RuleParser` (falla `RuleParserTest`) y olvidar la arista "completar nodo → entrar
  a su sección" (falla `DependencyGraphTest`).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/roadmap/domain` (menos `domain/rules`), `roadmap/infrastructure`,
  `db/migration/roadmap`, tests unitarios de las entities; en `roadmap/spi`, solo `XpSource`
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, el resto de `spi`
- **Qué hacer:** la migración con las cuatro tablas del plan, sus `CHECK`, sus únicos (también el
  parcial del desafío) y sus índices; las entities `Roadmap`, `Section`, `Node` y `XpCredit`
  (`@Immutable`), todas con `@TenantId`; los puertos en `domain/port`, con el camino por cohorte
  bloqueado (`PESSIMISTIC_WRITE`), las secciones y los nodos de un camino en una consulta cada uno, y
  la suma de créditos de un alumno; la regla como `jsonb`.
- **Listo cuando:** `NodeTest` en verde (los `CHECK` del tipo y la política reflejados en la entity);
  la aplicación arranca sobre la base vacía; las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d roadmap_node` en la base local con el único parcial; un
  `INSERT` a mano de un `CONTENT` con `challenge_id` que la base rechaza. Rotura a propósito: sacar
  el `CHECK` de la política y ver que `NodeTest` o la migración lo atrapan.

## T3 — Estructura del camino

- **Depende de:** T1, T2, `challenges/T3` (`ChallengeDirectory`)
- **Puede tocar:** `backend/**/roadmap/**` (menos `spi`, salvo lo que ya hizo T2),
  `platform/spi/error/ProblemType.java` (solo una sección roadmap nueva), tests de `roadmap`
- **No puede tocar:** otros módulos (`courses`, `challenges` y `administration` se usan por su `spi`)
- **Qué hacer:** `RoadmapAccess` (permiso más papel, una sola clase) y los seis permisos con su
  `PermissionGrants`; los tipos de error del plan; `RoadmapOpener.ensure` (transacción propia,
  vuelve a leer si pierde el único); los endpoints de estructura (ver el camino; crear, reemplazar y
  borrar secciones y nodos). Toda escritura: cohorte no archivada (`courses.spi.CohortDirectory`),
  camino bloqueado, topes, desafío de la cohorte y no archivado, desafío en un solo nodo, hojas que
  existen en el mismo camino y no son contenido ni recuperación, ciclo, referencias al borrar.
- **Listo cuando:** criterios 1 a 8 + la parte de estructura del 27 + gate en verde.
- **Evidencia:** resultado de `EstructuraRoadmapIT`, `CiclosConcurrentesIT` y `RoadmapAccessTest`
  (la tabla "Quién puede qué" con los permisos reales de cada rol); la salida de la carrera del
  criterio 6 (uno 200, otro 409, el camino releído sin ciclo). Con `curl` contra la app levantada en
  `local`: el docente de `demo` crea dos secciones y un nodo de desafío (201), el alumno recibe 403
  al crear, una regla que cierra un ciclo recibe 409. Roturas a propósito: escribir sin bloquear el
  camino (la carrera deja un ciclo) y dejar borrar un nodo nombrado por una regla (falla el 7).

## T4 — En `challenges`: condición de apertura y resultados por alumno

- **Depende de:** T3, `challenges/T5`
- **Puede tocar:** `backend/**/challenges/spi` (los tipos y métodos del plan, "Cambios en
  `challenges.spi`"), `challenges/application` (la apertura y las consultas nuevas),
  `challenges/infrastructure` (las consultas), `platform/spi/error/ProblemType.java` (solo
  `challenge-locked` en la sección challenges), tests de `challenges`
- **No puede tocar:** `roadmap`, el resto de `challenges` (`api`, `domain`, migraciones), otros
  módulos
- **Qué hacer:** `AttemptKind`, `OpeningRequest`, `OpeningDecision`, `AttemptOpeningCondition`,
  `StudentChallengeResult`, `ChallengeResults.ofStudent` y `ChallengeDirectory.inCohort`, con su
  `package-info` (en qué transacción corre la condición, que no escribe ni bloquea, qué lanza). La
  apertura llama a todas las condiciones después de bloquear el resultado y antes de reservar la
  vida; la primera que niega corta con 409 `challenge-locked` y su motivo; retomar el abierto no
  pregunta. El `kind` todavía no se guarda (llega en T7): un `RECOVERY` en esta tarea se trata como
  `NORMAL`.
- **Listo cuando:** los tests de `challenges` siguen verdes; `CondicionAperturaIT` (en los tests de
  `challenges`, con una condición de prueba que niega): niega → 409 sin intento ni vida reservada;
  retomar no pregunta; sin condición, abre. `ChallengeResultsIT`: la XP y el estado de un alumno con
  dos desafíos + gate en verde.
- **Evidencia:** nombres de los tests y la salida del 409 con su motivo. Rotura a propósito: llamar
  a la condición después de reservar la vida (el test ve una vida reservada con el 409).

## T5 — Progreso, apertura según el camino y XP

- **Depende de:** T4
- **Puede tocar:** `backend/**/roadmap/**`, `testsupport/PostgresTestConfiguration.java` (solo una
  sonda que llama a `roadmap.spi.XpCredits` dentro de una transacción de prueba), tests de `roadmap`
- **No puede tocar:** otros módulos (se usan por su `spi`)
- **Qué hacer:** `ProgressEvaluator` (el único punto que evalúa: plan, "Enfoque"); la
  implementación de `AttemptOpeningCondition` (aperturas, regla de la sección y del nodo; el motivo
  `RULE_NOT_MET` o `NOT_YET_OPEN`; un desafío fuera del camino, `allow`); `GET …/roadmap/me` y
  `GET …/roadmap/students/{studentId}`; `StudentProgress`; `XpCredits` (`MANDATORY`, topes,
  repetido, `xp-credit-mismatch`, alumno que no cursa). Medir la vista del alumno con un camino de
  500 nodos.
- **Listo cuando:** criterios 9 a 20 y 26 + la parte de progreso del 27 + gate en verde.
- **Evidencia:** resultado de `ProgresoRoadmapIT`, `AperturaRoadmapIT` y `XpCreditsIT`; el tiempo de
  la vista del alumno con 500 nodos (anotado en `PLAN.md` §12). Con `curl` contra `demo`: el alumno
  abre B sin aprobar A (409 `challenge-locked`), aprueba A, abre B (201) y ve su XP y su nivel.
  Roturas a propósito: contar la XP acreditada en las reglas (falla el 12), preguntar al camino al
  retomar un intento abierto (falla el 18) y mostrar el enlace de un contenido cerrado (falla el 9).

## T6 — En `economy`: recuperar una vida

- **Depende de:** `economy/T9`
- **Puede tocar:** `backend/**/economy/spi` (solo `ChallengeStakes.recoverLife`, `LifeRecovery` y
  `RecoveryReceipt`), `economy/application` (el `Ledger` y su lista de lo permitido),
  `economy/domain`, `db/migration/economy` (una migración nueva: el `CHECK` de signo del libro de
  vidas con `RECOVERY_CREDIT`), tests de `economy` (`backend/src/test/java/com/aulaquest/economy/**`)
- **No puede tocar:** `testsupport` (si la sonda de `economy` vive ahí, esperar a que termine T5 y
  avisar), `challenges`, `roadmap`, otros módulos
- **Qué hacer:** `recoverLife` como dice el plan: asegura y bloquea la cuenta, exige abierta, suma +1
  con `RECOVERY_CREDIT` y referencia al intento si está bajo el máximo de `PAR-12`, publica
  `LivesMoved`; en el máximo no escribe; repetido devuelve lo mismo. Ningún otro método de
  `ChallengeStakes` puede escribir `RECOVERY_CREDIT`.
- **Listo cuando:** `RecuperarVidaIT` (en los tests de `economy`, con la sonda que llama a
  `ChallengeStakes`): suma una vida; en el máximo no suma; dos veces el mismo intento, un asiento;
  cuenta cerrada, `account-closed`; `EconomyInvariants` al final. Los tests de `economy` siguen
  verdes + gate en verde.
- **Evidencia:** nombres de los tests; las filas de `economy_life_entry` del test. Rotura a
  propósito: cortar en `maxLives + 1` (falla "en el máximo no suma").

## T7 — Recuperación de punta a punta

- **Depende de:** T5, T6
- **Puede tocar:** `backend/**/challenges/**` (el `kind` del intento: migración nueva en
  `db/migration/challenges`, entity, reglas de presupuesto y recompensas, `AttemptCloser`,
  `AttemptResponse`, `AttemptGraded`), `backend/**/roadmap/**` (la política `RECOVERY` en la
  condición y en la vista), tests de `challenges` y de `roadmap`
- **No puede tocar:** `economy` (se usa por su `spi`), otros módulos
- **Qué hacer:** en `challenges`, el intento de recuperación del plan ("Recuperación en
  `challenges`"): se abre con el `kind` que dicen las condiciones, nunca pone vida en juego, no
  cuenta para los intentos gratis, no da monedas ni XP, no cuenta como "ya aprobó", y al aprobarse
  llama a `recoverLife`. En `roadmap`, un nodo `RECOVERY` responde `allowRecovery` con cero vidas
  (`EconomyAccounts.find`, contando las que están en juego) y `deny("LIVES_AVAILABLE")` si no; la
  vista lo muestra `LOCKED` con ese motivo.
- **Listo cuando:** criterios 21 a 25 + los tests de `challenges` siguen verdes (en especial
  `RecompensasIT` e `IntentosIT`) + gate en verde.
- **Evidencia:** resultado de `RecuperacionIT` con `EconomyInvariants` al final, y la salida de la
  carrera del 25 (un solo asiento). Con `curl` contra `demo`: un alumno sin vidas abre la
  recuperación (201), la aprueba y ve una vida en `economy`. Roturas a propósito: dar XP a un intento
  de recuperación (falla el 22) y abrir la recuperación con una vida en juego (falla el 21).

## T8 — Mapa, aislamiento y cierre

- **Depende de:** T7
- **Puede tocar:** tests de `roadmap`, `docs/mapa-funcionalidades`, `backend/**/roadmap/**` (solo
  para corregir lo que encuentre el test de aislamiento)
- **Ampliación sin aviso, declarada después de la revisión** (hallazgo 6, `fuera-de-alcance`): T8 escribió
  `docs/specs/roadmap/plan.md` ("Lo que se encontró al implementar"), que no estaba en su "Puede tocar". El texto se
  queda porque es útil; la fila está en `docs/fallos.md`.
- **No puede tocar:** otros módulos
- **Qué hacer:** `AislamientoRoadmapIT` completo (criterio 27, con cada endpoint y el `spi`); las
  entradas del mapa (`camino.md`, `progreso-roadmap.md`, `recuperacion-vidas.md`) y sus filas en el
  `README`; medir `./mvnw verify -Dmodulo=roadmap` y el gate.
- **Listo cuando:** criterio 27 + todos los anteriores siguen verdes + gate en verde con el backend
  completo.
- **Evidencia:** resultado de `AislamientoRoadmapIT`; tiempo del gate y de
  `./mvnw verify -Dmodulo=roadmap` (anotado en `PLAN.md` §12); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=roadmap/T8`.

## Evidencia

### T1 — Reglas puras

Todo en `backend/src/main/java/com/aulaquest/roadmap/domain/rules` y sus tests en
`backend/src/test/java/com/aulaquest/roadmap/domain/rules` (52 tests, 1,6 s).

| Criterio de "Listo cuando" | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| `RuleParser`: campo de más, tipo equivocado, `node` y `section` juntos, `op` desconocido → 400 | `RuleParserTest` (`un_campo_de_mas_en_un_grupo_o_en_una_hoja_es_400`, `node_y_section_juntos_es_400`, `un_op_desconocido_o_mal_escrito_es_400`, `un_tipo_equivocado_es_400`, `una_hoja_nombra_un_id_en_su_forma_canonica`, `corta_antes_de_recorrer_algo_demasiado_hondo_o_ancho`) | aceptar un campo desconocido (`if (false && !GROUP_FIELDS.contains(field))`): falla `un_campo_de_mas_en_un_grupo_o_en_una_hoja_es_400` | comprobado |
| `RuleLimits`: profundidad 5 sí y 6 no; 20 operandos sí y 21 no; 50 hojas sí y 51 no; XP 1 y 10.000.000 sí, 0 y 10.000.001 no; grupo vacío sin XP; hoja repetida en un grupo | `RuleLimitsTest` | — (cada borde tiene su par sí/no en el mismo test) | comprobado |
| `RuleEvaluator`: `AND`, `OR`, XP mínima, lo que falta, hoja de un desafío archivado dada por cumplida | `RuleEvaluatorTest` | — | comprobado |
| `DependencyGraph`: los tres vértices, DFS, devuelve el ciclo; cada ciclo del criterio 5 y un camino sin ciclo | `DependencyGraphTest` (`a_pide_b_y_b_pide_a_es_un_ciclo`, `un_nodo_de_desafio_que_pide_completar_su_propia_seccion_es_un_ciclo`, `s2_pide_s1_y_un_nodo_de_s1_pide_s2_es_un_ciclo`, `un_camino_en_cadena_no_tiene_ciclo`, `un_camino_de_500_nodos_en_cadena_se_recorre_sin_desbordar_la_pila`) | olvidar la arista "completar nodo → entrar a su sección": fallan `completar_un_nodo_pide_entrar_a_su_seccion` y `una_seccion_que_pide_uno_de_sus_propios_nodos_es_un_ciclo_por_la_arista_del_nodo_a_su_seccion` | comprobado |
| `LevelCurve`: curva del criterio 19 con 99, 100 y 300 | `LevelCurveTest` (`con_99_es_nivel_1`, `con_100_es_nivel_2_con_300_para_el_siguiente`, `con_300_es_nivel_3_y_sin_siguiente`) | — | comprobado |
| `RoadmapLimits`: sección de 80 en hangul sí y 81 no; `javascript:`, `data:`, `//host` y `https:` sin host no; 50 secciones y 500 nodos | `RoadmapLimitsTest` | — | comprobado |
| `NodeState`: precedencia del nodo y de la sección | `NodeStateTest` | — | comprobado |

Diferencias con el viejo que entran acá (todas ya en `spec.md` o `plan.md`, "Decisiones"): la XP mínima va de 1 a
10.000.000 (el viejo aceptaba 0, `rm/rules/RuleTreeValidator.java:55`); hasta 20 operandos y 50 hojas (el viejo sin
tope); la hoja a un desafío archivado se da por cumplida (el viejo podaba al leer); completar una sección pide todos sus
desafíos que no son de recuperación para los ciclos (el viejo, los obligatorios: `rm/services/CompletionCountability.java:18-20`);
el enlace solo `http` o `https` con host (el viejo no lo revisaba, `rm/dtos/GraphValidation.java:29-30` solo pone el
largo). La regla se lee también al cargarla de la base (`RuleParser.read`): una fila tocada a mano no entra sin pasar
por la lista de lo permitido.

### T2 — Datos y entities

Migración `db/migration/roadmap/V202612211900__roadmap_nucleo.sql` (cuatro tablas), entities `Roadmap`, `Section`,
`Node`, `XpCredit` (`@Immutable`), todas con `@TenantId`; `spi.XpSource`; puertos `Roadmaps`, `Sections`, `Nodes`,
`XpCreditLedger` y `RowLocks` (`lockRoadmapOf`: `PESSIMISTIC_WRITE` y releída con `refresh`, como
`community.CommunityRowLocking`).

Diferencias con el plan, todas para cerrar huecos ya anotados en `docs/fallos.md`:

- Los únicos llevan la organización (`unico-sin-organizacion`): `(organization_id, cohort_id)` en el camino y
  `(organization_id, roadmap_id, challenge_id) WHERE challenge_id IS NOT NULL` en el nodo.
- El nodo cuelga de su sección con una clave foránea compuesta `(section_id, roadmap_id)`: un nodo no puede quedar en
  una sección de otro camino.
- `Sections.findCohortIdById` y `Nodes.findCohortIdById` dan la cohorte **sin cargar la entity**: quien escribe la pide
  para saber qué camino bloquear, y una sección cargada antes del bloqueo quedaría en la transacción con lo de antes
  de esperar (`carrera-sin-bloqueo`).

| Criterio de "Listo cuando" | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| `NodeTest` en verde: los `CHECK` del tipo y de la política reflejados en la entity | `NodeTest` (`un_nodo_de_desafio_lleva_su_desafio_y_uno_de_contenido_no`, `la_recuperacion_es_solo_de_un_nodo_de_desafio_tambien_al_reemplazar`, `el_credito_de_xp_va_de_1_a_un_millon`) | sacar la regla de la política de `Node.replace` (`if (false)`): falla `la_recuperacion_es_solo_de_un_nodo_de_desafio_tambien_al_reemplazar` | comprobado |
| La aplicación arranca sobre la base vacía | `AulaQuestApplicationIT` (en `-Dmodulo=roadmap`); y a mano contra un PostgreSQL propio vacío (puerto 5444): "Successfully applied 15 migrations … now at version v202612211900", "Started AulaQuestApplication in 9.491 seconds" | — | comprobado |
| Las reglas de arquitectura pasan | `ModuleArchitectureTest`, `CodingConventionsTest`, `DataOwnershipTest`, `ModuleStructureTest` | — | comprobado |

Evidencia en la base local: `\d roadmap_node` muestra el único parcial `roadmap_node_challenge_key UNIQUE, btree
(organization_id, roadmap_id, challenge_id) WHERE challenge_id IS NOT NULL` y los ocho `CHECK`; un `INSERT` a mano de
un `CONTENT` con `challenge_id` responde `ERROR: new row for relation "roadmap_node" violates check constraint
"roadmap_node_challenge_check"`. Sacar el `CHECK` de la política solo de la migración no lo atrapa `NodeTest` (es
unitario, no toca la base): lo atrapa `EstructuraRoadmapIT.la_base_rechaza_lo_que_la_entity_no_deja` desde T3.

### T3 — Estructura del camino

`RoadmapAccess` (el único punto que le pregunta a `courses` por el acceso) con la decisión pura en
`domain.RoadmapStanding`; los seis permisos en `domain.RoadmapPermissions.forRole` (lo que declara
`RoadmapPermissionGrants`); `RoadmapOpener.ensure` (transacción propia, pierde contra el único sin error);
`RoadmapStructureService` y `RoadmapController` con los siete endpoints; seis tipos nuevos en `ProblemType`, sección
roadmap (`rule-cycle`, `referenced-by-rule`, `section-not-empty`, `challenge-already-in-roadmap`, `xp-credit-mismatch`,
`student-not-enrolled`).

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| 1 | `EstructuraRoadmapIT.el_docente_crea_la_primera_seccion_y_el_camino_la_muestra`, `dos_primeras_secciones_a_la_vez_dejan_un_solo_camino` | — | comprobado |
| 2 | `EstructuraRoadmapIT.los_topes_se_cumplen_en_el_borde`, `la_seccion_51_y_el_nodo_501_son_400`; `RoadmapLimitsTest` | — | comprobado |
| 3 | `EstructuraRoadmapIT.el_desafio_es_de_la_cohorte_no_archivado_y_en_un_solo_nodo`, `el_tipo_y_el_desafio_no_cambian_y_el_nodo_se_puede_mover` | — | comprobado |
| 4 | `EstructuraRoadmapIT.las_reglas_fuera_de_los_topes_o_mal_armadas_son_400`; `RuleParserTest`, `RuleLimitsTest` | aceptar un campo desconocido (T1) | comprobado |
| 5 | `EstructuraRoadmapIT.una_regla_que_cierra_un_ciclo_es_409`; `DependencyGraphTest` | olvidar la arista "completar nodo → entrar a su sección" (T1) | comprobado |
| 6 | `CiclosConcurrentesIT.dos_reglas_que_juntas_cierran_un_ciclo_una_pasa_y_la_otra_es_409` | escribir sin bloquear el camino (`roadmaps.findByCohortId` en vez de `locks.lockRoadmapOf`): los dos pedidos responden 200 y queda el ciclo guardado; el test falla | comprobado |
| 7 | `EstructuraRoadmapIT.no_se_borra_lo_que_nombra_una_regla_ni_una_seccion_con_nodos` | dejar borrar un nodo nombrado por una regla (sacar `assertNotReferenced` de `deleteNode`): "expected 409 but was 204" | comprobado |
| 8 | `EstructuraRoadmapIT.solo_arma_el_camino_quien_tiene_papel_de_escritura_o_es_administrador_o_gestor`; `RoadmapAccessTest` | — | comprobado |
| 27 (estructura) | `AislamientoRoadmapIT.la_estructura_de_otra_organizacion_es_404_en_la_ruta_y_400_en_el_cuerpo` | — | comprobado |
| `CHECK` de la migración (pendiente de T2) | `EstructuraRoadmapIT.la_base_rechaza_lo_que_la_entity_no_deja` | — | comprobado |

Salida de la carrera del criterio 6 (`CiclosConcurrentesIT`): un hilo toma `roadmap_roadmap` con `FOR UPDATE` y suelta
cuando `pg_stat_activity` muestra los dos pedidos esperando ese bloqueo (sin esperas fijas):

```
[criterio 6] estados de los dos pedidos: [200, 409]
[criterio 6] reglas releídas: [42424e23-… pide Group[op=AND, minXp=null, operands=[NodeLeaf[nodeId=66eb3e54-…]]], 66eb3e54-… pide null]
```

Contra la app (`local`, organización `demo`, puerto 8084; `D:\dev-cache\tmp\roadmap\t3-curl.txt`): el docente crea dos
secciones (201, 201) y dos nodos de desafío (201, 201); el alumno recibe 403 al crear una sección; `PUT` de A pidiendo B
cuando B pide A responde 409 `rule-cycle` con el ciclo `[COMPLETE_NODE B, COMPLETE_NODE A, COMPLETE_NODE B]`.

**Escrituras y qué fila bloquean** (`carrera-sin-bloqueo`). Todas usan `TransactionTemplate`, no `@Transactional`:

| Método | Qué bloquea, en orden | Qué lee después del bloqueo | Hora |
|---|---|---|---|
| `RoadmapStructureService.createSection` | (antes, en su propia transacción, `RoadmapOpener.ensure` crea el camino si falta) `roadmap_roadmap` `FOR UPDATE` y releída; la cohorte `FOR SHARE` (`CohortMemberships.confirmOpen`) | la cohorte y el papel (`courses`), las secciones y los nodos del camino | después de todo |
| `replaceSection`, `deleteSection` | ídem (la cohorte de la sección se busca sin cargar la sección: `Sections.findCohortIdById`) | ídem; la sección sale de la lista leída después del bloqueo | ídem |
| `createNode` | ídem | ídem, y el desafío (`ChallengeDirectory.find`, primera lectura en la transacción) | ídem |
| `replaceNode`, `deleteNode` | ídem (`Nodes.findCohortIdById`) | ídem | ídem |
| `RoadmapOpener.ensure` | nada: inserta y, si pierde contra `roadmap_roadmap_cohort_key`, sigue | — | antes de insertar |

Diferencias con la spec o el plan:

- Una cohorte en borrador admite armar el camino (como `challenges`, que deja crear desafíos en borrador); la spec solo
  habla de "cohorte activa" (criterio 1) y "archivada ni dada de baja" (Camino). Dada de baja u otra organización es 404.
- Pasar a `RECOVERY` un nodo que nombra una regla es 409 `referenced-by-rule`: si no, quedaba guardada una regla con una
  hoja a un nodo de recuperación, que la spec no deja guardar.
- `POST /sections/{id}/nodes` toma la sección de la ruta; `sectionId` en el cuerpo es opcional y, si viene, tiene que
  ser la misma (400).
- Si la primera sección falla después de pasar la revisión previa (una hoja que no existe), el camino queda creado y vacío:
  se ve igual que sin camino (`sections: []`).
- El `ProblemType` lleva los seis tipos de roadmap juntos (también `xp-credit-mismatch` y `student-not-enrolled`, que usa T5):
  tocar `ProblemType` una sola vez deja el merge más limpio.

### T4 — En `challenges`: condición de apertura y resultados por alumno

En `challenges.spi`: `AttemptKind`, `OpeningRequest`, `OpeningDecision` (`allow`, `allowRecovery`, `deny`),
`AttemptOpeningCondition`, `StudentChallengeResult`, `ChallengeResults.ofStudent` y `ChallengeDirectory.inCohort`, con
el `package-info` y el javadoc de `AttemptOpeningCondition` (corre en la transacción de `challenges`, no escribe ni
bloquea, niega con `deny`; una excepción deshace la apertura). `AttemptService.openLocked` pregunta a todas las
condiciones (`ObjectProvider.orderedStream`, la primera que niega corta) después de `requireBeforeDue(openedAt)` y antes
de `attempts.saveAndFlush` y `stakes.stakeLife`; retomar el abierto vuelve antes y no pregunta. El `kind` no se guarda
todavía: `allowRecovery` abre un intento normal (T7). `ChallengesSpiService` implementa `ChallengeResults`, con dos
consultas de solo lectura nuevas en los puertos (`Attempts.xpByChallenge`, `Challenges.findByCohortIdOrderByCreatedAtAscIdAsc`).
`ProblemType.CHALLENGE_LOCKED` (`challenge-locked`, 409, con `reason`) va al final de la sección challenges.

**Ampliación de lo que T4 puede tocar, autorizada por el orquestador** (mensaje `msg_18f4ae122139`): un solo `@Bean` al
final de `testsupport/PostgresTestConfiguration.java`, `condicionDeApertura` (`CondicionAperturaIT.Condicion`), porque
`@IntegrationTest` no admite `@Import` ni `@MockitoBean`. Por defecto deja abrir sin anotar nada; `CondicionAperturaIT`
olvida en `@AfterEach` los desafíos que programó.

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| Los tests de `challenges` siguen verdes | los 78 IT y los unitarios de `./mvnw verify -Dmodulo=challenges` | — | comprobado |
| Niega → 409 sin intento ni vida reservada | `CondicionAperturaIT.si_la_condicion_niega_es_409_sin_intento_ni_vida_reservada` | llamar a la condición después de `stakes.stakeLife`: la condición ve la vida reservada al negar ("expected: 0 but was: 1"); con el orden de las aserciones al revés ve el intento 2 ("expected: 1 but was: 2") | comprobado |
| Retomar no pregunta | `CondicionAperturaIT.retomar_el_intento_abierto_no_pregunta` | — | comprobado |
| Sin condición, abre | `CondicionAperturaIT.si_ninguna_condicion_niega_abre_como_siempre` (el contexto siempre tiene la condición de prueba: "sin condición" se prueba con un desafío que no programó nadie, y los 78 IT de `challenges` abren con ella presente) | — | comprobado |
| Los otros rechazos van antes que la condición | `CondicionAperturaIT.la_condicion_no_cambia_los_otros_rechazos` | — | comprobado |
| `ChallengeResultsIT`: XP y estado de un alumno con dos desafíos | `ChallengeResultsIT.da_el_estado_y_la_xp_de_cada_desafio_del_alumno` (también `inCohort` y que otro alumno u otra organización no ven nada) | — | comprobado |

Salida del 409 (el cuerpo que recibe el alumno en `CondicionAperturaIT`, `D:\dev-cache\tmp\roadmap\t4-409-cuerpo.txt`):

```
{"detail":"El desafío todavía no se puede intentar: RULE_NOT_MET.","status":409,"title":"El desafío todavía no se puede intentar","type":"urn:aulaquest:problem:challenge-locked","reason":"RULE_NOT_MET"}
```

Contra la app: no hay en T4 ninguna condición que niegue (la del camino llega en T5); el 409 se ve contra la app en T5.

**Escrituras y qué fila bloquean.** T4 no suma escrituras: `ofStudent` e `inCohort` son de solo lectura y la condición
no bloquea. `AttemptService.openLocked` sigue bloqueando lo mismo y en el mismo orden (el desafío para compartir, el
resultado, el intento abierto, la cohorte para compartir con `confirmStudying`, lo que bloquee el contenido, la cuenta de
`economy`); la condición se pregunta con la hora `openedAt`, tomada después de `confirmStudying`, y lee lo confirmado.

### T5 — Progreso, apertura según el camino y XP

`application.ProgressEvaluator` es el único punto que evalúa (puro: recibe el camino, lo que dice `challenges` de los
desafíos y de los resultados, la XP de desafíos y la hora); `ProgressReader` lee lo que necesita sin bloquear
(secciones, nodos, `ChallengeDirectory.inCohort`, `ChallengeResults.ofStudent`). Lo usan `ProgressService` (las dos
vistas), `RoadmapOpeningCondition` (implementa `challenges.spi.AttemptOpeningCondition`: un desafío fuera del camino,
`allow`; si no, `NOT_YET_OPEN` o `RULE_NOT_MET` con la hora de la apertura) y `RoadmapSpiService` (`StudentProgress` y
`XpCredits`). `ChallengeCatalog` pasa a `inCohort` (una consulta). Endpoints `GET /cohorts/{cohortId}/roadmap/me` y
`GET /cohorts/{cohortId}/roadmap/students/{studentId}`.

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| 9 | `ProgresoRoadmapIT.el_alumno_ve_cada_nodo_con_su_estado_su_xp_y_su_nivel`, `solo_el_alumno_validado_ve_su_camino`; `ProgressEvaluatorTest.los_estados_siguen_su_precedencia` | mostrar el enlace de un contenido cerrado (`hidden = false` en `ProgressService.nodeView`): `Expecting map … "description"="Secreto" … to contain entries ["description"=null]` | comprobado |
| 10 | `AperturaRoadmapIT.sin_aprobar_a_no_se_abre_b_y_despues_si` (B ya tiene un intento desaprobado: el 409 no deja intento ni vida reservada, y después de aprobar A el intento 2 pone la vida en juego) | — (la de T4: preguntar después de reservar la vida) | comprobado |
| 11 | `AperturaRoadmapIT.un_or_de_dos_nodos_se_cumple_con_uno`; `ProgressEvaluatorTest.un_or_de_dos_nodos_se_cumple_con_uno_aprobado` | — | comprobado |
| 12 | `AperturaRoadmapIT.la_xp_minima_cuenta_solo_la_de_desafios`; `ProgressEvaluatorTest.con_199_de_xp_falta_1_y_con_200_se_abre` | contar la XP acreditada en las reglas (sumar `XpCreditLedger.sumXp` a los resultados en `ProgressReader`): `Expecting map … "state"="AVAILABLE" … to contain entries ["state"="LOCKED"]` | comprobado |
| 13 | `AperturaRoadmapIT.la_seccion_se_completa_con_los_obligatorios`; `ProgressEvaluatorTest.la_seccion_se_completa_con_los_obligatorios_y_abre_la_que_la_pide` | — | comprobado |
| 14 | `AperturaRoadmapIT.antes_de_la_apertura_no_se_abre` (en el nodo y en la sección; ya pasada, abre); el instante exacto, `ProgressEvaluatorTest.en_el_instante_de_la_apertura_se_abre` | — | comprobado |
| 15 | `AperturaRoadmapIT.un_desafio_vencido_queda_cerrado` | — | comprobado |
| 16 | `AperturaRoadmapIT.un_desafio_fuera_del_camino_se_abre_como_siempre` | — | comprobado |
| 17 | `AperturaRoadmapIT.un_obligatorio_archivado_sin_aprobar_no_traba`; `ProgressEvaluatorTest.un_desafio_archivado_sin_aprobar_no_traba` | — | comprobado |
| 18 | `AperturaRoadmapIT.retomar_el_intento_abierto_no_mira_la_regla_nueva` | preguntar al camino al retomar (llamar a las condiciones en `AttemptService.openLocked` antes de mirar el intento abierto): `Status expected:<200 OK> but was:<409 CONFLICT>` | comprobado |
| 19 | `ProgresoRoadmapIT.el_alumno_ve_cada_nodo_con_su_estado_su_xp_y_su_nivel` (100 → nivel 2 con 300 de siguiente; 300 con lo acreditado → nivel 3 sin siguiente), `sin_camino_el_alumno_ve_su_xp_y_su_nivel` (99 → nivel 1); `LevelCurveTest` | — | comprobado |
| 20 | `XpCreditsIT.la_misma_referencia_acredita_una_vez_y_con_otros_datos_es_409`, `la_xp_va_de_1_a_1000000_y_el_alumno_tiene_que_cursar`, `sin_transaccion_sin_organizacion_o_con_otra_organizacion_no_acredita`, `dos_creditos_de_la_misma_referencia_a_la_vez_dejan_uno`; suma al nivel (`ProgresoRoadmapIT`, criterio 19) y no a las reglas (`AperturaRoadmapIT`, criterio 12) | — | comprobado |
| 26 | `ProgresoRoadmapIT.el_docente_con_papel_y_el_administrador_ven_el_camino_de_un_alumno` | — | comprobado |
| 27 (progreso) | `AislamientoRoadmapIT.el_progreso_de_otra_organizacion_es_404`; `XpCreditsIT.sin_transaccion_sin_organizacion_o_con_otra_organizacion_no_acredita` (`NOT_FOUND`) | — | comprobado |

Resultado: `ProgresoRoadmapIT` 4 tests, `AperturaRoadmapIT` 9, `XpCreditsIT` 4, `AislamientoRoadmapIT` 2 y
`ProgressEvaluatorTest` 6, todos verdes (`./mvnw verify -Dmodulo=roadmap`).

La vista del alumno con 500 nodos (`D:\dev-cache\tmp\roadmap\t5-medicion.txt`, anotado en `PLAN.md` §12): de a uno,
mediana 34 ms; 50 a la vez, todos 200 en 573 ms.

Contra la app (`local`, organización `demo`, puerto 8084; `D:\dev-cache\tmp\roadmap\t5-curl.txt`), con contenido teórico
real (una pregunta de verdadero o falso): el alumno abre B sin aprobar A → 409 `challenge-locked` con `reason`
`RULE_NOT_MET`, y su camino muestra B `LOCKED` con `missing.nodes` = [A]; aprueba A (201, entrega 200 con `xpAwarded`
40); abre B → 201; su camino: `xp` `{challenges: 40, credited: 0, total: 40}`, nivel 1 con 250 para el siguiente; el
docente ve lo mismo en `/students/{studentId}`.

**Escrituras y qué fila bloquean.**

| Método | Qué bloquea | Hora |
|---|---|---|
| `RoadmapSpiService.credit` (`MANDATORY`) | nada propio: quien llama tiene bloqueada su referencia (plan, "Entre módulos"); el único `(organization_id, source, reference_id)` es el respaldo. Dos a la vez sin ese bloqueo: el segundo espera al primero en el único y su transacción se deshace (`XpCreditsIT.dos_creditos_de_la_misma_referencia_a_la_vez_dejan_uno`, con el primero sin confirmar hasta que `pg_stat_activity` muestra al segundo esperando) | después de leer la referencia |
| `RoadmapOpeningCondition.check` (`MANDATORY`, en la transacción de `challenges`) | nada: lee el camino y los resultados confirmados; el resultado del desafío que se abre ya lo bloqueó `challenges` | la de `challenges` (`OpeningRequest.at`, después de sus bloqueos) |
| `ProgressService.mine`, `ofStudent`, `RoadmapSpiService.of` | nada (solo lectura) | después de leer |

Diferencias con la spec o el plan:

- `GET …/students/{studentId}` lleva `@Authenticated` y no `@RequirePermission`: lo pueden pedir dos permisos que no se
  incluyen (`roadmap.progress.read` con papel y `roadmap.progress.read-all`), y lo decide `RoadmapAccess`. Un alumno que
  no cursa la cohorte es 404 (decisión de T3).
- El instante de la apertura del criterio 14 se prueba en `ProgressEvaluatorTest` con la hora fija: el contexto de los
  tests usa el `Clock` del sistema y no hay uno de prueba. El IT prueba una apertura futura (409) y una recién pasada (201).
- No hizo falta la sonda en `PostgresTestConfiguration`: los tests llaman a `XpCredits` dentro de un `TransactionTemplate`,
  como `EconomiaSpiIT` con `EconomyLedger`.
- `StudentProgress.of` con una cohorte de otra organización es `not-found`, como `XpCredits` (el plan solo lo decía de
  `credit`).
- La XP de desafíos es la de todos los intentos del alumno en la cohorte, estén sus desafíos en el camino o no (spec,
  "XP y nivel").
- Un desafío obligatorio en borrador cuenta como pendiente para completar su sección (la spec solo exceptúa el archivado);
  uno que `challenges` ya no devuelve cuenta como archivado.
- Lo que falta en un nodo `LOCKED` junta lo de la regla de su sección y lo de la suya (los nodos y secciones de las dos y
  la XP más alta).
- El mapa de funcionalidades se actualiza en T8, como dice esa tarea.

### T6 — En `economy`: recuperar una vida

`ChallengeStakes.recoverLife(LifeRecovery)` → `RecoveryReceipt(lifeEntryId, livesAfter, recovered, repeated)`, en
`EconomySpiService` con `Ledger.creditLives` (la cuenta asegurada y bloqueada, la referencia revisada después del
bloqueo, cuenta abierta, cortado en el máximo de `PAR-12`, `LivesMoved`). `LifeEntryType.RECOVERY_CREDIT` (siempre +1) y
un `LedgerSource.RECOVERY` propio, que solo usa `recoverLife`: ningún otro método de `ChallengeStakes` puede escribir
`RECOVERY_CREDIT`. Migración `V202612212000__economy_recuperar_vida.sql`: el tipo en el `CHECK` de tipos y +1 exacto en
el de cantidades.

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| Suma una vida | `RecuperarVidaIT.suma_una_vida_con_el_intento_de_referencia_y_otra_vez_es_repetido` | — | comprobado |
| En el máximo no suma | `RecuperarVidaIT.en_el_maximo_no_suma_y_no_es_un_error` | cortar en `maxLives + 1` (`EconomySpiService.recoverLife`): "expected: RecoveryReceipt[lifeEntryId=null, livesAfter=3, recovered=false, …] but was: RecoveryReceipt[lifeEntryId=…, livesAfter=4, recovered=true, …]" | comprobado |
| Dos veces el mismo intento, un asiento | `RecuperarVidaIT.suma_una_vida_…` (seguidas) y `dos_veces_el_mismo_intento_a_la_vez_dejan_un_asiento` (a la vez: el primero no confirma hasta que `pg_stat_activity` muestra al segundo esperando la cuenta) | — | comprobado |
| Cuenta cerrada, `account-closed` | `RecuperarVidaIT.con_la_cuenta_cerrada_es_account_closed_y_sin_transaccion_no_corre` (y sin transacción, `IllegalTransactionStateException`) | — | comprobado |
| `EconomyInvariants` al final | los cuatro tests de `RecuperarVidaIT` | — | comprobado |
| Los tests de `economy` siguen verdes | `./mvnw verify -Dmodulo=economy`: 183 de integración y los unitarios, verdes | — | comprobado |

Las filas de `economy_life_entry` del primer test (`D:\dev-cache\tmp\roadmap\t6-filas.txt`; la referencia de
`INITIAL_CREDIT` es la cuenta, la de `RECOVERY_CREDIT` el intento):

```
{type=INITIAL_CREDIT, quantity=1, lives_after=1, reference_id=4ebcfee2-…}
{type=RECOVERY_CREDIT, quantity=1, lives_after=2, reference_id=d03b07f4-…}
{type=RECOVERY_CREDIT, quantity=1, lives_after=3, reference_id=ad34673e-…}
```

**Escrituras y qué fila bloquean.** `EconomySpiService.recoverLife` (`MANDATORY`): asegura la cuenta
(`AccountOpener.ensure`) y la bloquea con `Ledger.lock` (`economy_account` `FOR UPDATE`, releída); después toma la
hora, busca el asiento de esa referencia, exige la cuenta abierta y lee las vidas para cortar en el máximo.

Diferencias con la spec o el plan:

- El plan decía "`RECOVERY_CREDIT` entra en la lista de lo permitido de `ChallengeStakes` en el `Ledger`". Entra en una
  lista propia (`LedgerSource.RECOVERY`) y no en la de `CHALLENGES`, que usan los otros métodos: así lo que pide la
  tarea ("ningún otro método de `ChallengeStakes` puede escribir `RECOVERY_CREDIT`") lo hace cumplir el `Ledger`.
- El `CHECK` pide +1 exacto para `RECOVERY_CREDIT` (el plan dice "de +1"), como el -1 exacto del débito.
- No hizo falta una sonda en `testsupport`: el test llama a `ChallengeStakes` dentro de un `TransactionTemplate`, como
  `VidasEnJuegoIT`.
- El `package-info` de `economy.spi` no se tocó (no está en la lista de la tarea): el javadoc de `ChallengeStakes` dice
  que escribe `RECOVERY_CREDIT` desde `recoverLife`.

### T7 — Recuperación de punta a punta

En `challenges`, el intento suma `kind` (`NORMAL` o `RECOVERY`) y `life_recovered`. Migración
`V202612212100__challenges_intento_de_recuperacion.sql`:
- un `CHECK` dice que uno de recuperación no pone vida en juego y que no tiene ni paga monedas ni XP (`reward_*` en
  cero, y `coins_awarded` y `xp_awarded` en cero o nulos);
- otro dice que `life_recovered` está solo en los corregidos y que es verdadero solo en uno de recuperación aprobado.

Al abrir un intento nuevo, `AttemptService.requireConditions` devuelve el tipo: si alguna condición dice `RECOVERY`, el
intento es de recuperación. Uno de recuperación no pone vida en juego, tiene monedas y XP en cero y no cuenta como
"ya aprobó". Los intentos gratis cuentan solo los `NORMAL`, también en la vista del alumno (`ChallengeService.forStudent`).
`Attempt` rechaza un intento de recuperación con vida en juego o con premio, al crearlo y al corregirlo.

`AttemptCloser`, después de liquidar, llama a `ChallengeStakes.recoverLife` solo si el intento es de recuperación y
está aprobado. `AttemptResponse`, `AttemptDetails` y `AttemptGraded` suman `attemptKind` y `lifeRecovered`.

En `roadmap`, `ProgressEvaluator` suma las vidas a lo que evalúa. Un nodo `RECOVERY` se abre solo si:
- se cumplen sus reglas, y
- el alumno tiene cero vidas, contando las que están en juego.

Si no, el motivo es `LIVES_AVAILABLE` (la vista lo muestra `LOCKED` con
`missing = {nodes: [], sections: [], xp: 0, reason: LIVES_AVAILABLE}`). El orden de los motivos es `NOT_YET_OPEN`,
`RULE_NOT_MET`, `LIVES_AVAILABLE`.

`ProgressReader` lee las vidas con `EconomyAccounts.find(...).lives()`, solo si el camino tiene nodos de recuperación.
`RoadmapOpeningCondition` responde `allowRecovery()` en un nodo de recuperación abierto.

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| 21. Con una vida (también en juego) 409 `LIVES_AVAILABLE`; con cero, 201 sin vida en juego | `RecuperacionIT.solo_se_abre_con_cero_vidas_contando_la_que_esta_en_juego`; el orden de los motivos y "sin cuenta, tiene", en `ProgressEvaluatorTest.la_recuperacion_se_abre_solo_con_cero_vidas` | leer las vidas disponibles en vez de las vidas (`lives - reservedLives`, `ProgressReader`): "Status expected:<409 CONFLICT> but was:<201 CREATED>" (`problemaDeVidas`, con la vida en juego) | comprobado |
| 22. Aprobada suma una vida (`RECOVERY_CREDIT` con el intento), sin monedas ni XP; desaprobada, nada | `RecuperacionIT.aprobarla_suma_una_vida_sin_monedas_ni_xp_y_desaprobarla_nada` | dar 25 de XP al corregir uno de recuperación aprobado (`AttemptCloser`): "[\"xpAwarded\"=25 (expected: 0)]". Con la guarda de `Attempt.grade` que sumé después, la misma rotura da 500 al entregar (falla el 22 y también el 23, el 24 y el 25) | comprobado |
| 23. Aprobada de nuevo después de perder la vida, vuelve a sumar | `RecuperacionIT.aprobarla_de_nuevo_despues_de_perder_la_vida_vuelve_a_sumar` | — | comprobado |
| 24. En el máximo al aprobar: no suma, no hay asiento, el intento queda corregido | `RecuperacionIT.en_el_maximo_al_aprobar_no_suma_y_el_intento_queda_corregido` (las vidas compradas con `EconomyLedger.creditPurchasedLives` entre abrir y entregar) | — | comprobado |
| 25. Dos entregas a la vez, un asiento | `RecuperacionIT.dos_entregas_a_la_vez_dejan_un_solo_asiento` (el test toma la fila del resultado y suelta cuando `pg_stat_activity` muestra las dos entregas esperándola) | — | comprobado |
| `EconomyInvariants` al final | los cinco tests de `RecuperacionIT` | — | comprobado |
| Los tests de `challenges` siguen verdes | `./mvnw verify -Dmodulo=challenges`: 101 de integración verdes, entre ellos `RecompensasIT` (4), `IntentosIT` (6) y `CondicionAperturaIT` (4); `./mvnw verify -Dmodulo=roadmap`: 39 de integración verdes, en 51 s | — | comprobado |

**Un test de T4 cambiado.** `CondicionAperturaIT.si_ninguna_condicion_niega_abre_como_siempre` (es de T4, de esta misma
rama) esperaba que un `allowRecovery` abriera un intento normal, con `lifeAtStake = true`. Su javadoc ya decía que era
provisorio ("el tipo llega en T7"). Ahora espera lo que pide T7: `lifeAtStake = false` y `attemptKind = RECOVERY`. Es el
único test existente que cambió, y cambió porque el criterio de T7 cambia ese comportamiento a propósito.

Contra la app (`demo.py t7`, `D:\dev-cache\tmp\roadmap\t7-curl.txt` y `t7-asiento.txt`):

```
vidas 3 -> POST /challenges/{recuperación}/attempts -> 409 challenge-locked, reason LIVES_AVAILABLE
nodo en /roadmap/me: state LOCKED, missing {nodes: [], sections: [], xp: 0, reason: LIVES_AVAILABLE}
desaprueba otro desafío: intento 1 gratis; 2, 3 y 4 con la vida en juego -> vidas 0
POST /challenges/{recuperación}/attempts -> 201 {number 1, lifeAtStake false, attemptKind RECOVERY}
submit aprobado -> 200 {passed true, coinsAwarded 0, xpAwarded 0, lifeRecovered true}
GET /economy/cohorts/{c}/accounts/me -> lives 1, balance 0.0
economy_life_entry: RECOVERY_CREDIT, quantity 1, lives_after 1, reference_id = el intento
challenges_attempt: kind RECOVERY, life_at_stake f, reward_coins 0, reward_xp_max 0, xp_awarded 0, life_recovered t
```

**Escrituras y qué fila bloquean.**
- `AttemptService.open`: el orden de bloqueo no cambió (el resultado `FOR UPDATE`, releído). Las condiciones se
  preguntan con ese bloqueo puesto. `RoadmapOpeningCondition` no bloquea: lee las vidas confirmadas sin bloquear la
  cuenta (plan, "Riesgos").
- `AttemptCloser.close`: el orden no cambió (el resultado, el intento y, al final, la cuenta en `economy`).
  `recoverLife` asegura y bloquea la cuenta, como `settle`, en la misma transacción y después de `settle`.

Diferencias con la spec o el plan:

- **El nodo de recuperación nunca está `PASSED` en la vista.** Aprobarlo no lo cierra: se vuelve a hacer cada vez que el
  alumno se queda sin vidas (criterio 23). La spec no dice qué estado muestra después de aprobarlo. Queda en `LOCKED`
  con `LIVES_AVAILABLE` mientras tenga vidas, y en `AVAILABLE` con cero.
- **Sin cuenta en `economy`, el alumno cuenta como que tiene vidas** (`LIVES_AVAILABLE`), porque la cuenta se crea con
  las vidas iniciales de `PAR-12`. Lo cubre `ProgressEvaluatorTest`.
- **Una guarda más que el plan.** Además del `CHECK` de `kind` que pide el plan, la base y la entity rechazan un intento
  de recuperación con vida en juego o con premio. Lo encontró la rotura del 22: sin esa guarda, nada debajo del
  servicio lo frenaba.
- **El `number` del intento sigue siendo correlativo para todos los intentos del alumno en el desafío.** Los gratis,
  en cambio, cuentan solo los `NORMAL`.

### T8 — Mapa, aislamiento y cierre

`AislamientoRoadmapIT` suma `el_spi_y_la_apertura_no_cruzan_organizaciones`. Con la organización de B en el hilo:
- el progreso de un alumno de A, pedido por el alumno o el gestor de B, es 404;
- abrir un desafío de A que está en su camino es 404;
- `XpCredits.credit` con la cohorte de A es `NOT_FOUND` y no guarda nada;
- la condición de apertura de `roadmap` no ve el nodo de A: no opina y no revela su regla. Para A, el mismo desafío
  sigue siendo `RULE_NOT_MET`.

Con los dos tests que ya estaban, el criterio 27 cubre las diez rutas de `RoadmapController` (las de estructura con el
docente, el administrador y el gestor de B; las de progreso con el alumno, el docente, el administrador y el gestor de
B), los ids de A en el cuerpo (400) y el `spi` (`StudentProgress`, `XpCredits` y `AttemptOpeningCondition`).

| Criterio | Test | Rotura a propósito que lo atrapa | Estado |
|---|---|---|---|
| 27. Lo de otra organización es 404; `XpCredits.credit` con una cohorte de otra, `NOT_FOUND` | `AislamientoRoadmapIT` (3 tests) y `XpCreditsIT.sin_transaccion_sin_organizacion_o_con_otra_organizacion_no_acredita` | sacar `requireCohort` de `RoadmapSpiService.credit` y de `.of`: fallan `el_progreso_de_otra_organizacion_es_404` ("Expecting code to raise a throwable") y `el_spi_y_la_apertura_no_cruzan_organizaciones` ("expected: NOT_FOUND but was: STUDENT_NOT_ENROLLED") | comprobado |
| Todos los anteriores siguen verdes | `./mvnw verify -Dmodulo=roadmap`: 40 de integración y 130 unitarios, verdes | — | comprobado |
| Gate en verde con el backend completo | `git gate --agente=opus-5.5-alto --tarea=roadmap/T8` (`D:\dev-cache\tmp\roadmap\gate-T8.txt`): verde en 188 s, 182 s de "backend completo" | — | comprobado |

Mapa: `camino.md`, `progreso-roadmap.md` y `recuperacion-vidas.md`, con sus tres filas al final de la tabla del
`README`.

Mediciones (`PLAN.md` §12):
- `./mvnw verify -Dmodulo=roadmap` tarda 65 s de pared. Los tests de `roadmap` suman 17,9 s los de integración y
  2,9 s los unitarios.
- El gate con el backend completo tarda 219 s (el de T7).

Lo que encontró el cierre y no se cambió está en `plan.md`, "Lo que se encontró al implementar":
- la regla del viejo que la spec perdió (un nodo de recuperación sin reglas propias y al menos uno por camino);
- la auditoría de Kafka y de los flags. `XpCredits` todavía no tiene quién la llame: `market` no tiene cofres.

### Corrección de la revisión de T1 a T8

La revisión independiente (`D:\dev-cache\tmp\rev-roadmap\informe.md`) no tuvo bloqueantes. Cada hallazgo tiene su
fila en `docs/fallos.md`. Las salidas están en `D:\dev-cache\tmp\corr-roadmap\`.

| Hallazgo | Qué se hizo | Test | ¿Fallaba antes? | Estado |
|---|---|---|---|---|
| 1. Tres reglas del viejo sobre la recuperación (`regla-perdida-del-viejo`) | No se implementó: lo decide el dueño. Declarado con la cita y el caso del alumno trabado en `spec.md` ("Pendientes del dueño") y `plan.md` | — | — | pendiente del dueño |
| 2. Hoja a un nodo optativo (`regla-perdida-del-viejo`) | Igual que el 1 | — | — | pendiente del dueño |
| 3. Recuperación y gratis / "ya aprobó" sin test (`criterio-sin-test`) | Test nuevo por la API: dos de recuperación, el nodo pasa a `STANDARD` y el intento normal n.º 3 es gratis y paga | `RecuperacionIT.los_de_recuperacion_no_cuentan_para_los_gratis_ni_como_ya_aprobo` | El código ya era correcto. Falla con cada rotura de la revisión: `normalNumber = number` da `"lifeAtStake"=true (expected: false)` (`h3-mut3.log`); `alreadyPassed = result.hasPassed()` da monedas 0 (`h3-mut4.log`) | comprobado |
| 4. `recoverLife` sin constancia en el máximo y sin 409 con otra cuenta (`idempotencia-con-huecos`) | Tabla `economy_life_recovery` en la migración nueva de `economy` (una fila por intento, con el asiento si lo hubo y las vidas), leída y escrita en `EconomySpiService.recoverLife` con la cuenta bloqueada y releída (`Ledger.lock`). Repetido devuelve lo de la primera y no suma; otra cuenta es 409 `conflict`. `Ledger.creditLives` sin cambios | `RecuperarVidaIT.en_el_maximo_deja_constancia_y_el_mismo_intento_despues_de_perder_una_vida_no_suma`, `.el_mismo_intento_en_otra_cuenta_es_409_y_no_escribe` y `.en_el_maximo_dos_veces_el_mismo_intento_a_la_vez_dejan_una_constancia` (hilos y `pg_stat_activity`), con `EconomyInvariants.assertHold` | Sí, los tres (`h4-antes.log`: "expected: RecoveryReceipt[…, repeated=true]" dos veces y "Expecting code to raise a throwable") | comprobado |
| 5. El mapa nombraba `RuleGraph` (`comentario-que-miente`) | `DependencyGraph` en `camino.md` y en el `README` | — | — | comprobado |
| 6. T8 escribió `plan.md` (`fuera-de-alcance`) | Declarado en T8, arriba; el texto se queda | — | — | comprobado |
| 7. Clave JSON repetida en la regla (`regla-con-huecos`) | `RuleParser.readTree` arma el árbol con detección de claves repetidas (400). Lo usan el pedido, por `@JsonDeserialize(using = RuleJson.class)` en el `rule` de `SectionRequest` y `NodeRequest`, y `RuleParser.read` para la regla guardada. El `ObjectMapper` global no cambió | `RuleParserTest.una_clave_repetida_es_400`, `.sin_claves_repetidas_el_lector_estricto_lee_lo_mismo`, `.el_lector_estricto_corta_lo_demasiado_hondo` y `EstructuraRoadmapIT.una_clave_repetida_en_la_regla_es_400` | Sí: con el lector de antes, "Expecting code to raise a throwable" (`h7-antes-unit.log`) y "Status expected:<400> but was:<200 OK>" (`h7-antes-it.log`) | comprobado |
| Duda: `plan.md` anunciaba una sonda en `testsupport` (`comentario-que-miente`) | "Qué se toca" dice lo que se hizo | — | — | comprobado |

Contra la app (puerto 8087, Postgres propio en 5447; `cr.py` y `cr.out`, 13 controles bien):
- tres reglas con una clave repetida (`op` dos veces y `node` dos veces) dan 400 `validation-error` y la sección
  sigue sin regla; la misma sin repetir da 200 y `"rule": null` deja la sección sin regla;
- dos intentos de recuperación (desaprobado y aprobado, vuelve a 1 vida), el nodo pasa a `STANDARD` y el intento
  normal sale `{attemptKind: NORMAL, number: 3, lifeAtStake: false}`, y aprobado paga monedas y XP;
- `economy_life_recovery` tiene una fila, la del intento aprobado, con su asiento y 1 vida; un solo `RECOVERY_CREDIT`.

**Escrituras y qué fila bloquean.** `recoverLife` asegura la cuenta, la bloquea (`economy_account` `FOR UPDATE`,
releída), lee la constancia del intento, y recién ahí llama a `creditLives` (que vuelve a pedir el mismo bloqueo, sin
espera) y guarda la constancia con la hora de después del bloqueo. Dos cuentas distintas con el mismo intento a la vez
no se esperan entre sí: el único `(organization_id, attempt_id)` hace de respaldo (`plan.md`, "Riesgos").
