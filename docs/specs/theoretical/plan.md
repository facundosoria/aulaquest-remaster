# Plan: banco de preguntas, composición y corrección

Tamaño de partida (`services/theoretical-challenge`, contado el 2026-12-19): 724 archivos y 74.073
líneas de producción, 482 archivos y 106.192 líneas de test, 90 migraciones. De todo eso, esta spec
toma el banco por cohorte con versiones, seis tipos con sus validadores y correctores, la
composición con grupos, el sorteo por intento, las respuestas y la revisión. Rutas abreviadas como en
`spec.md` (`th/`, `th-mig/`, `th-props`, `reg`).

## Enfoque

- **Un enchufe de `challenges`.** `theoretical` implementa `challenges.spi.ChallengeContent`
  (`docs/specs/challenges/plan.md`): `challenges` lo llama al publicar (`notReadyReason`, `freeze`),
  al abrir un intento (`prepare`) y al cerrarlo (`grade`), dentro de su transacción. `theoretical`
  usa `challenges.spi.ChallengeDirectory` (cohorte, tipo y estado del desafío),
  `challenges.spi.AttemptLocks` (bloquear el intento abierto al guardar una respuesta) y
  `challenges.spi.AttemptDirectory` (dueño, estado y si se ve la corrección). No publica eventos ni
  escucha ninguno: todo lo pregunta en el momento, así que no depende de un evento que se pueda
  perder.
- **Un solo punto por cada regla de seguridad** (`AGENTS.md` n.º 7):
  - `domain/rules/QuestionShapes`: por tipo, la lista de campos permitidos del `payload`, de la
    clave y de la respuesta, con sus límites. Todo lo que entra pasa por ahí (preguntas nuevas,
    ediciones y respuestas); lo que no está en la lista se rechaza.
  - `domain/rules/PublicView`: arma lo que ve el alumno copiando, campo por campo, solo los de la
    lista pública del tipo, como el viejo (`th/services/impl/PublicPayload.java:10-16`). Es el único
    camino del `payload` hacia un alumno; la clave no entra nunca (la firma no la recibe).
  - `TheoreticalAccess`: permiso más papel, una sola clase.
- **Correctores puros** en `domain/grading`, uno por tipo, con el contrato del viejo: fracción de -1
  a 1, nunca lanzan, sin respuesta da 0 (`th/grading/Corrector.java:29-43`). Si falta uno, no arranca
  (`th/services/GradingService.java:130-134`).
- **Carreras:** guardar una respuesta abre su transacción, pide `AttemptLocks.lockOpen` (bloquea la
  fila del intento en `challenges`) y recién después escribe; entregar y vencer bloquean el mismo
  intento antes de llamar a `grade`. Las dos cosas se ordenan en esa fila: una respuesta entra antes
  de la corrección o recibe 409. Dos respuestas a la misma pregunta: único `(attempt_id, position)`,
  y la segunda reemplaza a la primera (las dos ya pasaron por el mismo bloqueo).
- **Versiones inmutables:** la composición y el intento apuntan a una versión de pregunta, que nunca
  cambia. Se corrige con la que vio el alumno.
- **El azar viene de un bean** (`RandomGenerator`), para que los tests de sorteo fijen la semilla.
- Aislamiento por `@TenantId` en todas las tablas.

## Contratos

### API (`/api/v1/theoretical`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/questions?type=&page=&size=` | `theoretical.questions.read` + papel | — | 200 `PageResponse<QuestionResponse>` |
| `POST /cohorts/{cohortId}/questions` | `theoretical.questions.write` + papel de escritura | `QuestionRequest` | 201 `QuestionResponse` |
| `GET /questions/{id}` | `theoretical.questions.read` + papel | — | 200 `QuestionResponse` (versión vigente, con clave) |
| `PUT /questions/{id}` | `theoretical.questions.write` + papel de escritura | `QuestionRequest` (mismo tipo) | 200 `QuestionResponse` (versión nueva) |
| `DELETE /questions/{id}` | ídem | — | 204 |
| `GET /challenges/{challengeId}/composition` | `theoretical.compositions.read` + papel, o `theoretical.compositions.read-all` | — | 200 `CompositionResponse` (con claves) |
| `PUT /challenges/{challengeId}/composition` | `theoretical.compositions.write` + papel de escritura | `CompositionRequest` | 200 `CompositionResponse`; 409 si el desafío no es borrador |
| `GET /attempts/{attemptId}/questions` | `theoretical.attempts.self`, dueño, intento abierto | — | 200 `[AttemptQuestionResponse]`, `Cache-Control: no-store` |
| `PUT /attempts/{attemptId}/answers/{position}` | `theoretical.attempts.self`, dueño, intento abierto | `{answer}` | 200 `{position, savedAt}` |
| `GET /attempts/{attemptId}/review` | `theoretical.attempts.self`, dueño, intento cerrado; o `theoretical.attempts.read` + papel, o `theoretical.compositions.read-all` | — | 200 `ReviewResponse`, `Cache-Control: no-store` |

- `QuestionRequest`: `{type, statement, payload, answerKey}`. `QuestionResponse`: `{id, cohortId,
  type, versionNumber, statement, payload, answerKey, authorId, updatedAt}`.
- `CompositionRequest`: `{shuffleQuestions, entries: [{questionId, points, pool?}], pools:
  [{key, drawCount}]}`. `key`: de 1 a 40 caracteres de `a-z`, `0-9`, `-`, `_`. La respuesta trae,
  además, la versión de cada pregunta, su enunciado y su clave, y si está congelada.
- `AttemptQuestionResponse`: `{position, type, statement, points, payload (proyección pública, con el
  orden del intento), answer (la guardada o nula)}`.
- `ReviewResponse`: `{attemptId, correctionVisible, questions: [{position, type, statement, points,
  payload, answer, earned?, answerKey?}]}`. `earned` y `answerKey` solo con `correctionVisible` (o
  para el personal).

Forma de cada tipo (lista de lo permitido; todo identificador es `[a-z0-9_-]{1,40}`):

| Tipo | `payload` (lo ve el alumno) | `answerKey` | Respuesta |
|---|---|---|---|
| `MULTIPLE_CHOICE` | `{options: [{id, text}], multiple}` | `{mode: SINGLE, correct: id, floor?}` o `{mode: WEIGHTED, weights: {id: n}, floor?}` | `{selected: [id]}` |
| `TRUE_FALSE` | `{}` | `{value: bool, floor?}` | `{value: bool}` |
| `SHORT_ANSWER` | `{}` | `{accepted: [texto], typoTolerance: bool}` | `{text}` (hasta 500) |
| `NUMERIC` | `{unit?}` (hasta 20) | `{value, tolerance}` | `{value}` |
| `MATCHING` | `{left: [{id, text}], right: [{id, text}]}` | `{pairs: {leftId: rightId}}` | `{pairs: {leftId: rightId}}` |
| `ORDERING` | `{items: [{id, text}]}` | `{order: [id]}` | `{order: [id]}` |

- `multiple` en opción múltiple es `false` con `SINGLE` y `true` con `WEIGHTED`.
- La proyección pública de cada tipo es exactamente la columna `payload`; en emparejar y ordenar, con
  la lista en el orden guardado para el intento.
- `floor`: 0 o -100. `value` y `tolerance` numéricos: decimales de hasta 15 dígitos y 6 decimales.

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `theoretical.questions.read` | gestor, docente (filtrado por papel) | `theoretical-challenge.item.read` (`reg:1488-1494`) |
| `theoretical.questions.write` | gestor, docente (filtrado por papel de escritura) | `theoretical-challenge.item.write` (`reg:1495-1501`) |
| `theoretical.compositions.read` | gestor, docente (filtrado por papel) | `theoretical-challenge.content.read` (`reg:1414-1420`) |
| `theoretical.compositions.read-all` | administrador | `content.read` del administrador, que lee todo (`th/services/ContentAccessGuard.java:155-158`) |
| `theoretical.compositions.write` | gestor, docente (filtrado por papel de escritura) | `theoretical-challenge.content.write` (`reg:1421-1427`) |
| `theoretical.attempts.read` | gestor, docente (filtrado por papel) | `theoretical-challenge.correction.read` (`reg:1436-1442`) |
| `theoretical.attempts.self` | alumno | `theoretical-challenge.attempt.read` y `.write` (`reg:1400-1413`) |

### Entre módulos

Implementa `challenges.spi.ChallengeContent` con `kind() = THEORETICAL`:

| Método | Qué hace |
|---|---|
| `notReadyReason(challengeId)` | `NO_COMPOSITION` si no hay composición; vacío si está |
| `freeze(challengeId)` | Marca la composición congelada (`frozen_at`) |
| `prepare(attempt)` | Sortea los grupos, ordena (mezcla si corresponde), guarda las preguntas del intento con su versión, sus puntos y el orden mostrado de emparejar y ordenar |
| `grade(attemptId)` | Corrige cada pregunta con su versión, guarda lo obtenido en cada una y devuelve la nota |

Usa: `challenges.spi` (arriba), `courses.spi.CohortMemberships` (papel), `courses.spi.CohortDirectory`
(cohorte archivada). No expone `spi` propio en esta spec.

### Errores

Ninguno nuevo. `attempt-closed` es de `challenges` (lo lanza `AttemptLocks`); lo demás usa
`VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND` y `CONFLICT` (componer un desafío publicado, tocar el
banco de una cohorte archivada, revisión con el intento abierto).

### Datos (prefijo `theoretical_`, todas por organización)

- `theoretical_question`: id, organization_id, cohort_id, author_id, type, current_version
  `int`, deleted_at, created_at, updated_at.
- `theoretical_question_version`: id, organization_id, question_id, number, type, statement `text`
  `CHECK (char_length(statement) BETWEEN 1 AND 10000)`, payload `jsonb`, answer_key `jsonb`,
  created_by, created_at. Único `(question_id, number)`.
- `theoretical_composition`: id, organization_id, challenge_id (único), cohort_id,
  shuffle_questions, frozen_at, updated_by, updated_at.
- `theoretical_composition_pool`: id, organization_id, composition_id, key `varchar(40)`,
  draw_count `int CHECK (draw_count >= 1)`. Único `(composition_id, key)`.
- `theoretical_composition_entry`: id, organization_id, composition_id, position, question_version_id,
  points `numeric(5,2) CHECK (points > 0 AND points <= 100)`, pool_id nulo. Únicos
  `(composition_id, position)` y `(composition_id, question_version_id)`.
- `theoretical_attempt_question`: id, organization_id, attempt_id, position, question_version_id,
  points `numeric(5,2)`, display_order `jsonb` nulo, earned `numeric(6,2)` nulo. Único
  `(attempt_id, position)`.
- `theoretical_answer`: id, organization_id, attempt_id, position, answer `jsonb`, saved_at. Único
  `(attempt_id, position)`.

Componer reemplaza las entradas y los grupos (borra y vuelve a crear) mientras no esté congelada.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): el enunciado se cuenta en caracteres
antes de guardar y la columna es `text` con el mismo `CHECK`; `payload` y `answer_key` se miden como
JSON serializado (262.144 entre los dos) y la respuesta (5.000) igual; `jsonb` no tiene tope propio,
así que el tope es el del código y cada uno lleva su test en el largo máximo con caracteres de más de
un byte. La `key` del grupo y los identificadores son ASCII por la lista de lo permitido.

## Qué se toca

| Parte | Cambio |
|---|---|
| `theoretical` (las cinco capas) | Todo lo de esta spec |
| `db/migration/theoretical` | Una migración con las siete tablas |
| `docs/mapa-funcionalidades` | Banco, composición, responder y revisar |
| `e2e/tests` | Un flujo de punta a punta (criterio 21) |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 4 | `BancoIT`; `QuestionShapesTest` (cada límite en el borde, cada campo fuera de la lista) |
| 5 a 8 | `ComposicionIT` (publica por la API de `challenges`); `CompositionRulesTest` |
| 9 a 12 | `PreguntasDelIntentoIT` (busca los valores de la clave en el cuerpo crudo); `PublicViewTest`; `DrawTest` con semilla fija |
| 13 a 15 | `RespuestasIT`; `RespuestasConcurrentesIT`: el test toma el bloqueo del intento con `AttemptLocks` en una transacción, otro hilo entrega y espera, el test guarda y confirma |
| 16, 17 | `CorreccionIT` (entrega por la API de `challenges`); un test por corrector (`MultipleChoiceCorrectorTest`, …) con los casos del viejo |
| 18, 19 | `RevisionIT` |
| 20 | `AislamientoTeoricoIT` con dos organizaciones |
| 21 | `e2e/tests/desafio-teorico.spec.ts`, con la app levantada |

## Riesgos

- **Depende de `challenges`.** `theoretical/T5` necesita `challenges/T3` (el `spi` y el puerto) y
  `theoretical/T6` necesita `challenges/T4` (abrir y entregar). Hasta entonces, sus tests no pueden
  abrir un intento.
- **Una clave que se escapa por otro camino.** La proyección pública es una lista de lo permitido,
  pero un endpoint nuevo que devuelva la versión entera la filtraría. Regla: solo `PublicView` arma
  lo que ve un alumno, y `PreguntasDelIntentoIT` busca los valores de la clave en el cuerpo crudo.
- **El orden de los bloqueos.** Guardar una respuesta pide el intento antes de tocar sus tablas; si
  alguien escribe primero en `theoretical_answer` y después pide el intento, se traba con la
  entrega. Queda en el `package-info` de `application`.
- **Un `jsonb` sin tope.** El tope lo pone el código antes de guardar; un camino que guarde sin pasar
  por `QuestionShapes` lo saltea. Solo la capa de aplicación escribe esas columnas, y siempre por ahí.
- **Corregir dentro de la transacción de `challenges`.** Cien preguntas con seis correctores puros
  son milisegundos; los tipos de `theoretical-tipos` (calculadas, fórmulas) hay que medirlos.
- **El front cambia de contrato**: respuestas de a una, sin borrador completo, sin `/submit` en este
  módulo. Se adapta en la etapa 6.

## Decisiones para `PLAN.md` §11

Pasadas a `docs/remaster/PLAN.md` §11 como las n.º 149 a 163; los huecos n.º 1 a 4, como los huecos n.º 18 a 21 de §11.

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| `theoretical` implementa el puerto invertido de `challenges` y no publica eventos | Sin ciclos y sin Kafka; el viejo hablaba con el motor por eventos y un respaldo HTTP (`th/services/EvaluationService.java:179-181`, `th/controllers/AttemptController.java:431`) | Que `challenges` use un `theoretical.spi`; eventos entre los dos |
| El banco es de la cohorte; sin banco personal | Es el que comparten los docentes de la cohorte (`BankContentComposer.java:375-381`); el personal llega con `theoretical-banco` | Las dos formas del viejo ya |
| Seis tipos en el núcleo | Son los de corrección automática simple; los otros nueve piden imágenes, fórmulas o corrección manual (`th/models/ItemType.java:28-102`) | Los quince del viejo |
| Opción múltiple solo con `SINGLE` y `WEIGHTED` | Cubren la correcta única y el puntaje parcial; los otros dos modos van con `theoretical-tipos` (`ScoringMode.java:27-33`) | Los cuatro modos |
| `payload` y clave separados, cada uno con lista de lo permitido por tipo, también al escribir | Un campo de más no se guarda (como la n.º 49), y la clave no puede viajar dentro de lo público; el viejo filtraba solo al leer (`PublicPayload.java:10-16`) | Filtrar solo al mostrar |
| Topes nuevos: 20 opciones, 1.000 caracteres por opción, 20 respuestas aceptadas, 100 preguntas y 20 grupos por composición | El viejo no tenía tope (`MultipleChoicePayloadValidator.java:34`), y una lista sin tope es una entrada sin límite (fallo `entrada-sin-limite`) | Sin tope |
| La composición apunta a la versión de la pregunta, y publicar la congela | Una versión no cambia, así que no hace falta copiar la pregunta (`BankContentComposer.java:236`) ni recalcular notas (`GradingService.java:66-71`) | Copiar la pregunta; corregir con la vigente |
| Se corrige con la versión que vio el alumno | Va con la anterior; el recálculo es `theoretical-correccion` | Corregir con la vigente, como el viejo |
| Las respuestas se guardan de a una y la entrega es de `challenges` | El borrador entero (hasta 200.000 caracteres, `th-props:206`) pisaba respuestas en carrera; con una por pregunta, el bloqueo del intento ordena todo | Borrador completo con `PUT` |
| El orden mostrado se guarda por intento; en ordenar, nunca sale igual al correcto | Mostrar el orden correcto regala la respuesta; el viejo derivaba el orden de una semilla HMAC y podía coincidir (`ShuffleSeed.java:28-47`) | La semilla del viejo |
| Sin modo "equilibrado" de sorteo | El aleatorio alcanza para el núcleo (`DistributionMode.java:9`, `:15`) | Los dos modos |
| En la revisión, los puntos por pregunta se ven solo con la corrección visible | Los puntos por pregunta dicen qué estuvo bien; con `NEVER` solo queda la nota total | Mostrarlos siempre |
| El administrador ve composiciones y respuestas, pero no el banco ni compone | Como el viejo (`reg:1414-1427`, `:1488-1501`; `ContentAccessGuard.java:104`) | Darle todo |
| Sin `Idempotency-Key` al crear una pregunta | Un doble clic deja dos preguntas iguales, que se borran; la tabla no vale lo que cuesta (como la n.º 30) | Conservarla (`th/models/IdempotentOperation.java:8-10`) |
| Permisos nuevos `theoretical.*` (siete) | El módulo nuevo es `theoretical` (como la n.º 4) | Conservar `theoretical-challenge.*` |

## Huecos del plan

1. **El README viejo dice que el servicio "no modela intentos"** y el código sí los tiene (borrador,
   entrega, corrección manual, apelaciones). `PLAN.md` §5 le da a `theoretical` "banco, composición,
   correctores"; esta spec le suma las preguntas del intento y las respuestas, porque sin ellas no
   hay qué corregir, y le deja a `challenges` la entrega y la nota.
2. **La corrección manual cruza los dos módulos.** Una abierta deja el intento "pendiente" hasta que
   el docente corrige: `challenges` no tiene ese estado en el núcleo. `theoretical-correccion` y
   `challenges-notas` se tienen que escribir juntas.
3. **Compartir preguntas entre cohortes y organizaciones** (el mercado de preguntas del viejo, con
   alcance de plataforma) choca con el aislamiento por organización: necesita una decisión del plan.
4. **`ai` va a necesitar leer preguntas** (generación, sugerencias de corrección): cuando llegue, a
   `theoretical` le hace falta un `spi`.
