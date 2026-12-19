# Theoretical: banco de preguntas, composición y corrección

Primera spec de `theoretical` (ola B, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: el
docente carga preguntas en el banco de su cohorte, compone con ellas el contenido de un desafío
teórico, y el alumno, durante su intento, ve las preguntas sin la respuesta, responde y recibe la
corrección automática. El desafío, el intento, la nota final y las recompensas son de `challenges`
(`docs/specs/challenges/`): `theoretical` se enchufa a `challenges` por su puerto invertido
`challenges.spi.ChallengeContent`. Sale de `services/theoretical-challenge`, que es demasiado grande
para una sola spec: las siguientes están al final de "Fuera de alcance".

Rutas del sistema viejo: `th/` es `services/theoretical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`,
`th-mig/` es `services/theoretical-challenge/src/main/resources/db/migration/`, `th-props` es
`services/theoretical-challenge/src/main/resources/application.properties` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/theoretical-challenge` (724 archivos y 74.073 líneas de producción, 482
archivos y 106.192 líneas de test, 90 migraciones) es el banco, la composición y los correctores,
pero también el borrador del alumno, la entrega, la corrección manual, apelaciones, integridad,
recálculo, importación en cinco formatos, un mercado de preguntas y sugerencias de IA. Habla con el
motor por Kafka con outbox (`th/services/EvaluationService.java:179-181`) y con un respaldo HTTP que
el motor consulta (`th/controllers/AttemptController.java:431`, `:464`); para mostrar o no la
corrección le pregunta al motor en cada lectura (`th/services/StudentCorrectionPolicy.java:16-27`).
H2 viaja en el jar de producción y la mayoría de los tests de Spring corren sobre él (`PLAN.md` §8).

El backend nuevo no tiene preguntas. Sin ellas, un desafío de `challenges` no se puede publicar.

## Qué se quiere lograr

- El docente de una cohorte carga preguntas en el banco de la cohorte, de seis tipos: opción
  múltiple, verdadero o falso, respuesta corta, numérica, emparejar y ordenar. Las edita (cada
  edición es una versión nueva) y las borra.
- Compone el contenido de un desafío teórico en borrador: qué preguntas, cuánto vale cada una, qué
  grupos se sortean y si se mezclan. Al publicarse el desafío, el contenido queda congelado.
- El alumno, con su intento abierto, ve sus preguntas **sin la respuesta correcta**, guarda sus
  respuestas de a una y las corrige `challenges` al entregar o vencer el intento.
- Después de cerrado el intento, el alumno ve lo que respondió y, si el desafío lo permite, la
  corrección completa. El docente ve las respuestas de sus alumnos con la clave.

## Fuera de alcance

Specs siguientes de `theoretical`, en este orden sugerido:

1. `theoretical-tipos`: los otros nueve tipos (`MISSING_WORD`, `RANDOM_MATCHING`, los dos de
   arrastrar y soltar, `CLOZE`, las tres calculadas y `OPEN_ANSWER`, `th/models/ItemType.java:28-102`)
   y los otros dos modos de opción múltiple (`ALL_OR_NOTHING`, `PARTIAL_WRONG_CANCELS`,
   `th/models/ScoringMode.java:27-33`).
2. `theoretical-correccion`: corrección manual de las abiertas (`th/models/ItemType.java:121-123`),
   apelaciones, integridad, recálculo y rectificación de una nota (HU53, `th/services/GradingService.java:66-71`).
   Necesita `challenges-notas`.
3. `theoretical-banco`: banco personal del docente sin cohorte (`th/services/impl/BankContentComposer.java:379`),
   categorías y subcategorías (`th-mig/V20261020161357__hu110_categorias_del_banco.sql:11`, `:26`),
   importación y exportación (`th/services/impl/ItemFileTypes.java:25-56`), copiar entre cohortes y
   compartir (`th/models/SharingScope.java:12`, `:18`).
4. `theoretical-presentacion`: modo de a una pregunta (`WIZARD`), navegación solo hacia adelante
   (`th/entities/ContentEntity.java:163-179`) y el borrador del docente
   (`th-props:208`).

Van a otros módulos: la sugerencia de corrección de abiertas por IA, los términos clave y las
preguntas generadas (`ai`, ola C; `th/services/LlmCorrectionPort.java:11`,
`th/entities/ItemEntity.java:98-119`).

Desaparecen:

- Outbox, Kafka, eventos procesados y sus oyentes (`th-mig/V13__hu32_grading_and_outbox.sql:29`,
  `th-mig/V20260926120000__hu66_processed_event.sql:7`), y el respaldo HTTP para el motor.
- **El reclamo del desafío** (`challenge_owner`, `th-mig/V20260926130000__challenge_owner.sql:8`):
  de qué cohorte es un desafío lo dice `challenges.spi`.
- **El borrador completo del intento** (`th/controllers/DraftController.java:46-48`): las respuestas
  se guardan de a una, y entregar es de `challenges`.
- La clave de idempotencia de crear pregunta y componer (`th/models/IdempotentOperation.java:8-10`):
  componer es un `PUT`.
- H2, los stubs, `monitoring/`, `tools/engine-interop` y los clientes HTTP a Cursos, Usuarios y Motor.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Pregunta**

- Es del banco de una cohorte, con su autor (`th/entities/ItemEntity.java:72-77`, `:125-126`). Una
  pregunta del banco de una cohorte la usan todos los docentes de la cohorte
  (`th/services/impl/BankContentComposer.java:375-381`). *Cambia:* no hay banco personal sin cohorte
  hasta `theoretical-banco`.
- Tipos de esta spec: `MULTIPLE_CHOICE`, `TRUE_FALSE`, `SHORT_ANSWER`, `NUMERIC`, `MATCHING` y
  `ORDERING` (`th/models/ItemType.java:28-43`). El tipo no cambia entre versiones.
- Enunciado obligatorio de hasta 10.000 caracteres (`th-props:502`), texto plano.
- Lo que ve el alumno (`payload`) y la clave (`answerKey`) son dos JSON separados, y cada uno tiene,
  por tipo, la **lista de campos permitidos**: un campo que no está en la lista se rechaza (400).
  Juntos no pasan de 262.144 caracteres (`th-props:503`).
- Límites por tipo (*cambia* lo que el viejo no tenía: no había tope de opciones ni largo de opción,
  `th/validation/impl/MultipleChoicePayloadValidator.java:34`):
  - opciones, elementos y pares: de 2 a 20; texto de cada uno de 1 a 1.000 caracteres;
  - identificador de opción, elemento o par: de 1 a 40 caracteres de `a-z`, `0-9`, `-` y `_`
    (largo como `th/validation/impl/OptionIdsValidator.java:27`), sin repetir;
  - opción múltiple: modo `SINGLE` (una correcta) o `WEIGHTED` (pesos de -100 a 100 con hasta cinco
    decimales; los positivos suman 100 con un desvío de 0,05, `MultipleChoicePayloadValidator.java:37-49`);
  - respuesta corta: de 1 a 20 respuestas aceptadas de hasta 200 caracteres; tolerancia a errores
    de tipeo opcional;
  - numérica: valor y tolerancia (0 o más) con hasta seis decimales.
- Penalidad opcional (`floor`) en opción múltiple y verdadero o falso: 0 o -100
  (`th/grading/ScoringRule.java:22-25`, `:41-44`).
- **Versiones:** editar crea una versión nueva con el número siguiente
  (`th/entities/ItemEntity.java:339-348`); las anteriores no cambian. Borrar es lógico
  (`th-mig/V4__logical_delete_of_items.sql:8`): la pregunta deja de verse en el banco, y las
  composiciones que ya la usan siguen con su versión.
- En una cohorte archivada, el banco no se toca (409), como el viejo
  (`th-mig/V20261020193119__hu51_curso_del_contenido_y_archivado.sql:18`).

**Composición** (el contenido de un desafío)

- Es de un desafío teórico de `challenges`, en la cohorte del desafío, y se arma entera de una vez
  (`PUT`). Usa la versión vigente de cada pregunta del banco de esa cohorte. *Cambia:* el viejo
  copiaba la pregunta al componer (`BankContentComposer.java:236`); acá se apunta a la versión, que
  no cambia nunca.
- Cada entrada vale más de 0 y hasta 100 puntos, con dos decimales; una pregunta no se repite. Hasta
  100 preguntas y 20 grupos.
- **Grupos (sorteo):** un grupo sortea N preguntas distintas de las suyas en cada intento; todas las
  del grupo valen lo mismo y el grupo tiene más preguntas que N
  (`th/services/impl/QuestionPoolRules.java:92-101`). *Cambia:* sin el modo "equilibrado"
  (`th/models/DistributionMode.java:9`, `:15`).
- Lo que recibe cada intento suma 100,00, con un desvío de 0,005 por pregunta hasta 0,05
  (`th/services/impl/FullScoreRule.java:33`, `:48`, `:51`).
- Mezclar el orden de las preguntas es opcional (`th/entities/ContentEntity.java:185-186`).
- *Cambia:* se compone solo con el desafío en borrador, y **publicar lo congela**: después, 409. El
  viejo no congelaba; cada edición componía una foto nueva (`th/services/ContentEditability.java:9-11`).
- Está lista para publicar si existe y cumple estas reglas.

**Intento** (lo abre, lo entrega y lo cierra `challenges`)

- Al abrirlo, se sortean los grupos y se arma el orden de las preguntas, y queda guardado para ese
  intento (como `th-mig/V20261031200000__bolsa_de_preguntas.sql:28`). En emparejar se mezcla la
  columna derecha y en ordenar los elementos (`th/services/impl/VisiblePayload.java:90-93`).
  *Cambia:* en ordenar, si la mezcla sale igual al orden correcto, se vuelve a mezclar; y el orden
  mostrado se guarda (el viejo lo derivaba de una semilla por alumno, `th/services/impl/ShuffleSeed.java:28-47`).
- El alumno dueño del intento abierto ve sus preguntas: posición, enunciado, tipo, puntos y la
  **proyección pública** del `payload`, armada campo por campo desde la lista de lo permitido del
  tipo (`th/services/impl/PublicPayload.java:10-16`, `:39-56`), con `Cache-Control: no-store`
  (`th/controllers/AttemptController.java:203-218`). Nunca la clave.
- Guarda la respuesta de una pregunta por vez; guardarla otra vez la reemplaza. La respuesta tiene la
  forma de su tipo (lista de lo permitido) y hasta 5.000 caracteres (`th-props:205`). Solo con el
  intento abierto y antes de su hora; si no, 409 `attempt-closed`.
- **Corrección** (cuando `challenges` la pide): cada pregunta da una fracción de 0 a 1, o hasta -1
  con penalidad (`th/grading/Corrector.java:29-43`); sin respuesta o mal formada, 0. Lo obtenido es
  puntos × fracción, redondeado a dos decimales (`th/services/GradingService.java:183`). La nota es
  lo obtenido sobre lo posible por 100, de 0 a 100 con dos decimales
  (`th/services/GradeConsolidator.java:67-71`).
- *Cambia:* se corrige con la **versión que vio el alumno**. El viejo corregía con la vigente y
  traducía la respuesta (`th/services/GradingService.java:66-71`); con la composición congelada no
  hay otra.

**Correctores** (reglas puras, del viejo)

| Tipo | Regla |
|---|---|
| Opción múltiple `SINGLE` | 1 si marcó solo la correcta; si no, la penalidad (`th/grading/impl/MultipleChoiceCorrector.java:82-88`) |
| Opción múltiple `WEIGHTED` | Suma de los pesos marcados sobre 100, entre la penalidad y 1 (`MultipleChoiceCorrector.java:98-109`) |
| Verdadero o falso | 1 o la penalidad; un `"true"` de texto no cuenta (`th/grading/impl/TrueFalseCorrector.java:45-53`) |
| Respuesta corta | Sin tildes, sin mayúsculas, sin espacios en los extremos (`th/grading/impl/ShortAnswerCorrector.java:165-171`); con tolerancia, una distancia de edición de 0 hasta 4 letras, 1 de 5 a 8 y 2 desde 9 (`:120-131`). Todo o nada, sin penalidad |
| Numérica | `|respuesta − valor| ≤ tolerancia`, todo o nada (`th/grading/impl/NumericCorrector.java:53-54`) |
| Emparejar | Pares acertados sobre el total (`th/grading/impl/MatchingCorrector.java:66-70`) |
| Ordenar | Todo o nada, por identificador (`th/grading/impl/OrderingCorrector.java:12-18`) |

**Revisión**

- Con el intento cerrado, el alumno ve sus preguntas y lo que respondió. La clave, lo que obtuvo en
  cada pregunta y la corrección completa, solo si `challenges.spi.AttemptDirectory.correctionVisible`
  lo dice (`ON_PASS`, `AFTER_DUE_DATE` o `NEVER`, como `th/services/StudentCorrectionPolicy.java:16-27`).
  La nota total la da `challenges`.
- Con el intento abierto, la revisión responde 409: mientras responde, el alumno no ve nada más que
  sus preguntas y sus respuestas.

**Quién puede qué** (catálogo viejo `reg:1400-1501`; papel = asignación en la cohorte, de
`courses.spi.CohortMemberships`)

En el viejo el banco lo veía cualquier docente de la cohorte y lo cargaba el que tenía escritura
(`th/services/CourseBankGuard.java:25-31`, `:125-145`); `item.read` e `item.write` no eran del
administrador (`reg:1488-1501`). El contenido lo leía también el administrador, pero no lo editaba
(`reg:1414-1427`; `th/services/ContentAccessGuard.java:104`, `:155-158`). Ver y responder un intento
era del alumno (`reg:1400-1413`).

| Acción | Quién |
|---|---|
| Ver el banco de una cohorte y una pregunta con su clave | cualquier papel en la cohorte, también solo lectura |
| Cargar, editar y borrar preguntas | papel de gestor o docente en la cohorte |
| Ver la composición de un desafío, con las claves | cualquier papel en la cohorte del desafío; o administrador, en cualquiera |
| Componer | papel de gestor o docente en la cohorte del desafío |
| Ver las preguntas de su intento y guardar respuestas | el alumno dueño del intento, abierto |
| Ver la revisión de su intento | el alumno dueño del intento, cerrado |
| Ver las respuestas de un alumno con la clave | cualquier papel en la cohorte; o administrador, en cualquiera |

## Criterios de aceptación

**Banco**

1. Dado un docente con papel en una cohorte, cuando carga una pregunta de cada uno de los seis
   tipos, entonces recibe 201 con la versión 1; cuando edita una, recibe 200 con la versión 2, y la
   versión 1 sigue igual.
2. Dado un enunciado de 10.001 caracteres, 1 o 21 opciones, un texto de opción de 1.001, un
   identificador con `ñ` o de 41, un identificador repetido, pesos positivos que suman 99,9, un peso de
   -100,5, una penalidad de -50, 21 respuestas aceptadas, una tolerancia negativa, o un campo que no
   está en la lista del tipo (por ejemplo `correct` dentro del `payload`), entonces recibe 400. Con
   10.000, 2 y 20 opciones, 1.000, 40 y pesos que suman 99,95, pasa (también los largos en hangul).
3. Dado un docente de solo lectura, cuando carga una pregunta, recibe 403, pero ve el banco; un
   docente sin papel, el administrador o un alumno reciben 403 en los dos.
4. Dada una pregunta borrada, entonces no aparece en el banco y una composición que ya la usaba
   sigue igual; dada una cohorte archivada, cargar o editar responde 409.

**Composición**

5. Dado un desafío teórico en borrador, cuando el docente compone 4 preguntas de 25 puntos, entonces
   recibe 200 y el desafío se puede publicar. Sin composición, publicar responde 409 con
   `NO_COMPOSITION`.
6. Dadas entradas que suman 99, una pregunta repetida, una de otra cohorte o borrada, un grupo con N
   igual a sus preguntas, o un grupo con puntos distintos, entonces recibe 400. Con 33,33 + 33,33 +
   33,34, pasa.
7. Dado un desafío publicado, cuando el docente compone, entonces recibe 409; editar una pregunta del
   banco después no cambia lo que ven los intentos.
8. Dado un docente de solo lectura o el administrador, cuando compone, recibe 403; los dos ven la
   composición con las claves; un alumno recibe 403 al verla.

**Intento: preguntas sin respuesta**

9. Dado un intento abierto, cuando el alumno pide sus preguntas, entonces cada `payload` tiene
   exactamente los campos públicos de su tipo, la respuesta trae `Cache-Control: no-store`, y ningún valor de ninguna clave (por ejemplo una respuesta aceptada inventada para el
   test, `respuesta-secreta-7f3`) aparece en ningún lugar del cuerpo.
10. Dada una pregunta de ordenar, entonces el orden que ve el alumno no es el correcto; en emparejar,
    la columna derecha viene en el orden guardado para ese intento, el mismo en cada pedido.
11. Dada una composición con un grupo que sortea 2 de 4 y 2 preguntas fijas de 25, entonces cada
    intento tiene 4 preguntas distintas que suman 100, las sorteadas son del grupo, y pedirlas dos
    veces da las mismas en el mismo orden.
12. Dado un intento de otro alumno, cuando un alumno pide sus preguntas, guarda una respuesta o pide
    la revisión, entonces recibe 404.

**Respuestas y carreras**

13. Dado un intento abierto, cuando el alumno guarda la respuesta de la pregunta 1 dos veces,
    entonces queda la segunda; con una respuesta de otra forma (`{"value": "true"}` en verdadero o
    falso, una opción que no existe) o de 5.001 caracteres, recibe 400; con 5.000, pasa.
14. Dado un intento cerrado, o abierto con la hora ya pasada aunque la tarea no lo haya cerrado,
    cuando el alumno guarda una respuesta, entonces recibe 409 `attempt-closed` y nada cambia.
15. Dada una respuesta que se guarda mientras otro pedido entrega el mismo intento, entonces, si la
    respuesta llegó antes, la corrección la cuenta; si llegó después, recibe 409. Nunca queda una
    respuesta guardada después de la hora de cierre del intento (el test fuerza el cruce tomando el
    bloqueo del intento).

**Corrección y revisión**

16. Dado un intento con las seis preguntas respondidas así: opción múltiple correcta (20 puntos),
    verdadero o falso mal con penalidad -100 (20), respuesta corta `Zanahória ` contra `zanahoria`
    (20), numérica 3,15 contra 3,14 con tolerancia 0,01 (20), emparejar con 2 de 4 pares (10) y
    ordenar sin responder (10), cuando se entrega, entonces la nota es 20 − 20 + 20 + 20 + 5 + 0 = 45.
17. Dado un intento con todas mal y penalidad, entonces la nota es 0, no negativa.
18. Dado un desafío `ON_PASS`, cuando el alumno pide la revisión de un intento desaprobado, entonces
    ve sus respuestas sin clave ni puntos por pregunta; de uno aprobado, con todo. Con `NEVER`, nunca
    la clave; con el intento abierto, 409.
19. Dado un docente con papel, cuando pide las respuestas de un intento de su cohorte, entonces las
    ve con la clave y los puntos; un docente sin papel recibe 403.

**Aislamiento**

20. Dadas dos organizaciones, cuando una pide una pregunta, la composición de un desafío o un
    intento de la otra, entonces recibe 404; componer con una pregunta de la otra, 400.

**Punta a punta**

21. Con la app levantada en `local`, por la API: el docente de `demo` arma una cohorte con el alumno
    de `demo` validado, carga dos preguntas, crea un desafío, compone y publica; el alumno abre un
    intento, ve sus preguntas sin la clave, responde una bien y otra mal, entrega y recibe 50; ve sus
    monedas en `economy` y la revisión con la clave (`ON_PASS`, umbral 50).

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; están en `plan.md`, "Decisiones para
`PLAN.md` §11".
