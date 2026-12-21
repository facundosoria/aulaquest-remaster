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
