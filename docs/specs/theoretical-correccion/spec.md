# Theoretical-correccion: el docente corrige las preguntas abiertas

**Estado: aprobada por el dueño el 2026-12-23**, con las cuatro recomendaciones (PR 43). Segunda spec de `theoretical` (`docs/specs/theoretical/spec.md`,
"Fuera de alcance" n.º 2).

Rutas del sistema viejo: `th/` es
`services/theoretical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`, `th-mig/` es
`services/theoretical-challenge/src/main/resources/db/migration/`, `th-props` es
`services/theoretical-challenge/src/main/resources/application.properties`, `ec/` es
`services/engine-challenge/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es
`platform/registry/services.yml`.

## Problema

El sistema nuevo solo tiene preguntas que se corrigen solas. El docente no puede pedir que el alumno
escriba una explicación y corregirla él: el tipo de respuesta abierta no existe.

## Qué hacía el viejo

**La pregunta**

- `OPEN_ANSWER`: texto libre que corrige un profesor, nunca el servicio. La consigna va en el
  `payload` y la rúbrica en el `criterion` (`th/models/ItemType.java:98-102`); es el único tipo que
  necesita profesor (`:121-123`). La rúbrica es opcional (`th/validation/impl/OpenAnswerPayloadValidator.java:87-88`).
- La respuesta era un texto o un objeto con el texto (`th/services/impl/AnswerShapes.java:177-181`),
  de hasta 5.000 caracteres (`th-props:205`).
- Con al menos una abierta, todo el contenido era `DEFERRED` (`th/models/CorrectionMode.java:22-25`,
  `:31`).

**El cierre del intento**

- Un intento con respuestas y alguna abierta quedaba `PENDING` (`th/services/EvaluationService.java:765-778`);
  los estados de la evaluación eran `PENDING`, `FINAL`, `NO_ANSWERS` y `EXPIRED`
  (`th/models/EvaluationStatus.java:7-19`). Sin ninguna respuesta no pasaba por el docente
  (`th/services/EvaluationService.java:784-794`).
- Las automáticas se corregían en el momento; cada abierta que recibió el intento quedaba sin
  puntaje, **también la que el alumno dejó en blanco**, y la nota quedaba vacía
  (`th/services/GradingService.java:176-188`).
- Cada pregunta pendiente entraba a una cola (`th/services/ManualCorrectionService.java:178-187`).

**Quién corrige**

- Docente de la cohorte con escritura (`th/services/ContentAccessGuard.java:135-141`,
  `th/services/CourseBankGuard.java:187-189`). No el gestor ni el administrador
  (`th/services/ContentAccessGuard.java:136`; permiso `correction.write` solo para `PROFESSOR`,
  `reg:1443-1449`).
- La cola la leían el administrador, el gestor y el docente (`reg:1436-1442`), de la más vieja a la
  más nueva, **por respuesta** (`th/services/ManualCorrectionService.java:193`, `:218-226`), y desde
  la decisión D25 con el alumno a la vista (`th/dtos/corrections/PendingCorrectionResponse.java:13`).
- **No había tomar ni soltar un trabajo.** Busqué `claim`, `assign` y `tomar` en `th/controllers`,
  `th/services` y `th/entities`: el único reclamo es el del pedido de sugerencia a la IA
  (`th/services/CorrectionSuggestionService.java:220`). Dos docentes se ordenaban al guardar: la
  evaluación se bloqueaba (`th/services/ManualGradingService.java:126`), el mismo puntaje no cambiaba
  nada (`:138-140`) y otro puntaje sobre una pregunta ya corregida por primera vez daba 409
  (`:145-146`).

**Puntaje, devolución y publicación**

- Puntaje parcial: de 0 al valor de la pregunta, con hasta dos decimales
  (`th/dtos/corrections/SettleCorrectionRequest.java:32-33`,
  `th/services/ManualGradingService.java:148-153`).
- Devolución al alumno opcional, de hasta 2.000 caracteres
  (`th/dtos/corrections/SettleCorrectionRequest.java:47-50`,
  `th-mig/V20261024142623__devolucion_del_docente.sql:13`).
- Se corregía de a una pregunta; con la última, la nota se calculaba y se mandaba al motor
  (`th/services/ManualGradingService.java:154-160`).

**Recorregir**

- Una respuesta ya corregida se podía cambiar (`th/services/ManualCorrectionService.java:377-386`),
  con motivo opcional de hasta 2.000 caracteres (`th/models/CorrectionReasonLimits.java:7`). Si el
  motor ya tenía la nota, era una rectificación (`th/services/ManualGradingService.java:245-247`),
  salvo que el docente hubiera fijado la nota total a mano (`:240-243`). Fuera de plazo, no
  (`:226-230`).
- Además había rectificación en lote (`th/controllers/CorrectionController.java:234`), ajuste de la
  nota total (`th/services/TotalGradeAdjustmentService.java:35`), recálculo (HU53) y apelaciones del
  alumno, siete días desde la nota (`th/controllers/StudentAppealController.java:73`,
  `th/models/AppealLimits.java:20`).

**Plazos**

- El motor daba 72 horas por defecto (`ec/attempts/integration/GatewayAttemptOpeningOperations.java:73`,
  `ec/attempts/service/AttemptExpirationProperties.java:98`); se admitía de 1 a 720
  (`th/configs/ManualCorrectionDeadline.java:30-36`). El servicio cortaba una hora antes
  (`th-props:278`).
- 23 horas antes del vencimiento las respuestas con sugerencia usable pasaban a la IA
  (`th-props:301`), y si el docente no las cambiaba el sistema las asentaba
  (`th/services/ManualGradingService.java:286-290`).
- Vencido sin corregir, la evaluación quedaba `EXPIRED` (`th/services/CorrectionExpirationSweep.java:89-96`),
  no se aceptaban más puntajes (`th/services/ManualGradingService.java:142-143`) y el motor cerraba
  el intento como `FAILED`, sin nota (`ec/attempts/service/AttemptExceptionalClosure.java:85-97`,
  `:380`); por ese motivo de cierre se liberaba la vida retenida (`:104-105`).

**Mientras espera**

- El alumno veía el estado "en revisión" (`th/models/AttemptResultStatus.java:29-30`, `:102-103`). No
  veía puntajes ni clave hasta `GRADED` (`th/services/StudentCorrectionPolicy.java:83-84`); sí sus
  respuestas, salvo con `NEVER` (`:62-63`).
- No podía abrir otro intento del mismo desafío (`ec/attempts/service/AttemptOpeningTransactions.java:1096-1101`).
- La vida seguía sin liquidar (`ec/attempts/service/AttemptLifeOutcomeQuery.java:91-93`). El motor no
  dejaba poner la nota de un teórico a mano: la ponía `theoretical`
  (`ec/attempts/service/ManualGradingService.java:112-116`).

**Qué veía de la corrección**

- La devolución solo aparecía cuando la corrección estaba liberada: sin liberar no se leían los
  puntajes ni, por lo tanto, la devolución (`th/services/AttemptReviewService.java:289-294`).
- La rúbrica nunca llegaba al alumno (`th/services/AttemptReviewService.java:461-463`).

## Qué se quiere lograr

- El docente carga preguntas **abiertas** en el banco de la cohorte, con una consigna y una rúbrica
  opcionales, y las usa en un desafío como las demás.
- Al entregar (o vencer) un intento con alguna abierta respondida, el intento queda **en
  corrección**. El alumno lo ve y puede releer lo que escribió.
- El personal de la cohorte ve la lista de intentos que esperan, del más viejo al más nuevo. El
  docente abre uno, ve las respuestas y la rúbrica, pone puntos y una devolución a cada abierta y
  guarda **una sola vez**: la nota sale en ese momento, con las monedas, la XP y la vida como en
  cualquier intento.

## Fuera de alcance

- **La corrección con IA** (`ai-corrector-abiertas`). Se enchufa así: `theoretical` le pide a
  `ai.spi.AiGateway`, después de que el intento quedó en corrección, una **sugerencia** por
  respuesta, la guarda junto a la pregunta del intento y la muestra en la pantalla del docente. El
  docente confirma con el mismo guardado de esta spec. Nada de eso se prepara ahora (ni columnas ni
  interfaces). `docs/specs/ai/spec.md:70` pide para eso un `spi` de `theoretical`; lo decide esa spec.
- Corregir una nota ya publicada, rectificación en lote, ajuste de la nota total y recálculo.
  Piden que `challenges` reabra o cambie un intento cerrado (hoy `AttemptCompletion.complete` sobre
  un cerrado no hace nada) y deshacer monedas y vidas: es `challenges-notas`.
- Apelaciones del alumno, integridad (alertas, anulaciones, capturas).
- Plazo del docente, preavisos, avisos al docente y publicación automática.
- Tomar y soltar un trabajo (el viejo tampoco lo tenía).
- Corregir pregunta por pregunta entre todos los alumnos, y guardar un intento a medias.
- Rúbricas por criterios, bibliotecas de rúbricas y penalizaciones; mostrar la nota sobre 10.
- La pantalla en `frontend/` (etapa 6 del plan).

Las flags de `docs/remaster/flags-del-viejo.md` marcadas `theoretical-correccion` (plazo,
sugerencias, traspaso, recálculo, integridad) quedan **todas afuera** de esta spec.

## En qué se simplifica y qué se pierde

| Viejo | Acá | Se pierde |
|---|---|---|
| Cola por respuesta | Cola por intento | Corregir la misma pregunta de corrido en todos los alumnos |
| Puntaje de a una; nota al completar la última | Todas las abiertas del intento en un guardado | Dejar un intento a medio corregir |
| Recorrección, lote, apelación, recálculo | La nota publicada no cambia | Arreglar un error después de guardar |
| Plazo de 72 h con vencimiento y traspaso a IA | Sin plazo | Que un intento olvidado se cierre solo |
| La abierta en blanco la puntuaba el docente | Vale 0 sola | Dar puntos a una respuesta vacía |
| Sugerencias de IA | Ninguna | La ayuda para corregir |

## Reglas de negocio

**Pregunta** (tipo nuevo `OPEN_ANSWER`)

- Enunciado como las demás. `payload`: `{"instructions": "…"}` opcional. `answerKey`:
  `{"rubric": "…"}` opcional. Texto plano, hasta 5.000 caracteres cada uno. Cualquier otro campo, 400.
- El alumno ve el enunciado y `instructions`. **La rúbrica no le llega nunca**, ni en la revisión con
  la corrección visible.
- Respuesta: `{"text": "…"}` de hasta 5.000 caracteres (el tope del viejo, contado en el texto y no
  en el JSON). En blanco es lo mismo que sin responder.

**El intento en corrección**

- `theoretical` usa lo que `challenges` ya tiene: `ChallengeContent.startGrading` contesta `PENDING`
  y después avisa con `AttemptCompletion.complete`. Sería su primer uso real: `practical` lo tiene en
  su plan (`docs/specs/practical/plan.md`) pero hoy no lo implementa.
- Contesta `PENDING` si el intento tiene al menos una abierta con texto y todavía sin puntaje; si no,
  `READY`, y el intento se cierra como hoy. Vale igual si lo cierra el alumno o su hora.
- Mientras espera (es el comportamiento que `challenges` ya tiene, `challenges/spi/package-info.java`):
  no se escribe en él; no vence; abrir el desafío devuelve ese mismo intento, así que **no hay otro
  intento hasta que se corrija**; la vida en juego sigue reservada; no hay monedas ni XP; el
  resultado sigue en curso, sin progreso nuevo en el camino ni aviso de corregido; el desafío y la
  cohorte no se archivan.
- El alumno dueño puede pedir la revisión: ve sus preguntas y respuestas, sin clave, sin puntos y sin
  devolución. (Hoy la revisión de un intento abierto da 409; sigue así si no está en corrección.)

**Corregir**

- Lo hace el personal con papel de **gestor o docente** en la cohorte. No el de solo lectura, no el
  administrador, no el alumno.
- Un guardado trae, para **cada** abierta con texto del intento y para ninguna otra pregunta, los
  puntos (de 0 al valor de la pregunta, hasta dos decimales) y una devolución opcional de hasta 2.000
  caracteres. Si falta una, sobra una o un valor no entra, 400 y no se guarda nada.
- La nota es la de siempre: lo obtenido sobre lo posible, por 100 (`theoretical/domain/grading/Grade`),
  con la penalidad de las automáticas. Las abiertas no tienen penalidad.
- Guardar publica: se cierra el intento con el `closedBy` anotado, aunque haya pasado el vencimiento
  del desafío, y `challenges` decide aprobado, monedas, XP, vida y resultado. La hora de cierre es la
  de la corrección.
- **Dos docentes, o el mismo dos veces.** El primero que guarda gana. Repetir exactamente los mismos
  puntos y devoluciones es 200 sin cambios; con cualquier diferencia, 409.
- Si la nota quedó guardada y la publicación falló, el intento sigue en la lista como "sin publicar"
  y repetir el mismo guardado la publica.
- Si el alumno fue retirado, `challenges` cancela el intento y libera la vida; el guardado responde
  200 con el resultado "cancelado".

**La lista de pendientes**

- Por cohorte, filtrable por desafío, paginada, del que se entregó primero al último. Cada fila:
  intento, desafío y título, alumno y nombre (vacío si ya no cursa), hora de entrega, cuántas abiertas
  y si está `PENDING` o `UNPUBLISHED`.
- La ve el personal con cualquier papel en la cohorte, y el administrador.

**Lo que ve el alumno después**

- Los puntos de cada abierta siguen la regla de la corrección del desafío (`ON_PASS`,
  `AFTER_DUE_DATE`, `NEVER`), como el resto de los puntos por pregunta (`PLAN.md` §11 n.º 160).
- La devolución se ve siempre que el intento esté corregido, también desaprobado (*cambia*: el viejo
  la ocultaba con la corrección; pregunta 3).

## Efecto en los módulos vecinos

| Módulo | Efecto |
|---|---|
| `challenges` | El contrato ya admite la espera (`GradingStart`, `AttemptCompletion`, `AttemptView.gradingPending`; `AttemptLocks.lockOpen` rechaza al que está en corrección). **Un cambio:** `AttemptGraded` suma la hora en que actuó el alumno |
| `reporting` | Hoy usa la hora del evento, que es la de la corrección, como última actividad (`reporting/infrastructure/ActivityEvents.java:38-41`, `challenges/application/AttemptCloser.java:164-166`). Pasa a usar la hora de la entrega. La última actividad nunca retrocede. Sigue igual que el vencimiento no la mueve |
| `economy` | Nada nuevo: la vida reservada no vence (`PLAN.md` §11 n.º 103) y el premio se liquida al corregir |
| `roadmap` | Nada nuevo: lee los resultados; el nodo avanza cuando se corrige |
| `notifications` | Nada nuevo: el aviso de "ya está corregido" sale solo al publicar |
| `courses` | Nada nuevo: archivar la cohorte da 409 mientras haya intentos abiertos, en corrección o no |

Mientras un intento espera, `reporting` no sabe que se entregó: la última actividad queda en la
apertura del desafío (un reintento no la mueve). Con una corrección muy demorada el panel puede
mostrar como inactivo a quien entregó. Se corrige solo al publicar.

## Criterios de aceptación

**Pregunta abierta**

1. Dado un docente con papel, cuando carga una abierta con y sin consigna y rúbrica, recibe 201; con
   5.000 caracteres en cada una (también en hangul) pasa; con 5.001, o con un campo que no está en la
   lista, 400.
2. Dado un intento abierto, cuando el alumno pide sus preguntas, de la abierta ve el enunciado y la
   consigna y nunca la rúbrica (una rúbrica inventada para el test no aparece en el cuerpo). Guarda
   5.000 caracteres con saltos de línea y comillas (200); 5.001 es 400.

**En corrección**

3. Dado un intento con una automática y una abierta respondida, cuando lo entrega, queda `OPEN` con
   `gradingPending`, sin nota, sin monedas ni XP, con la vida reservada; abrir devuelve el mismo;
   guardar una respuesta es 409 `attempt-closed`; archivar el desafío o la cohorte, 409.
4. Dado un intento cuyas abiertas están todas sin responder o en blanco, cuando lo entrega, se cierra
   en el momento y las abiertas valen 0. Sin abiertas, todo sigue como antes.
5. Dado un intento vencido con una abierta respondida, cuando pasa la tarea de vencimiento, queda en
   corrección y aparece en la lista; al corregirlo se cierra con `closedBy` `EXPIRY`.
6. Dado un intento en corrección, cuando el dueño pide la revisión, ve sus respuestas sin clave,
   puntos ni devolución, también con `ON_PASS`; otro alumno, 404.

**Corregir**

7. Dado un intento con verdadero o falso bien (50) y dos abiertas (25 y 25), cuando el docente pone
   25 y 12,50, entonces el intento queda `GRADED` con 87,50, el alumno cobra, gana XP y, según el
   umbral, libera o pierde la vida; sale un solo `AttemptGraded` y un solo aviso.
8. Dados puntos -0,01, un centésimo más que el valor de la pregunta, tres decimales, una devolución
   de 2.001 caracteres, una pregunta automática, una en blanco, una repetida o una abierta que falta,
   entonces 400 y no cambia nada. Con 0, con el máximo, y con 2.000 caracteres en hangul, pasa.
9. Dado un intento corregido, cuando se repite el mismo guardado (también por otro docente), recibe
   200 y no hay segundo asiento, evento ni aviso; con otros puntos u otra devolución, 409.
10. Dados dos docentes que guardan a la vez puntos distintos, uno recibe 200 y el otro 409, y queda
    una sola nota y una sola liquidación.
11. Dada una publicación que falla después de guardar, el intento sigue en la lista como
    `UNPUBLISHED` y repetir el guardado lo cierra. Dada una segunda entrega del alumno con la nota ya
    guardada, el intento se cierra y sale de la lista.
12. Dado un desafío cuyo vencimiento ya pasó, corregir publica igual.
13. Dado un alumno retirado con el intento en corrección, cuando el docente guarda, recibe 200
    "cancelado", la vida queda liberada y el intento sale de la lista.

**Permisos y aislamiento**

14. Dado un docente de solo lectura, el administrador, un alumno o un docente sin papel en la
    cohorte, cuando guardan una corrección, reciben 403. La lista la ven el de solo lectura y el
    administrador (200); el docente sin papel y el alumno, 403.
15. Dadas dos organizaciones, cuando una pide la lista de una cohorte o corrige un intento de la
    otra, recibe 404 y la otra no cambia.

**Revisión y vecinos**

16. Dado un intento corregido, con `ON_PASS` aprobado el alumno ve puntos y devolución, nunca la
    rúbrica; desaprobado, o con `NEVER`, ve la devolución pero no los puntos. El personal ve todo, con la
    rúbrica.
17. Dado un intento que el alumno entregó el día 1 y se corrige el día 5, la última actividad en
    `reporting` es la del día 1; uno cerrado por vencimiento no la mueve. Si el alumno hizo algo el
    día 3, queda la del día 3.

**Punta a punta**

18. Con la app en `local`, por la API: el docente compone con una automática y una abierta, el alumno
    entrega y ve "en corrección", el docente lo encuentra en la lista y lo corrige, y el alumno ve su
    nota, sus monedas y la devolución.

## Lo que decidió el dueño (2026-12-23)

Aceptó las cuatro recomendaciones: sin plazo, la nota guardada no se cambia, la devolución se ve siempre
y corrigen docente y gestor. Las preguntas quedan como se hicieron.

1. **¿El docente tiene un plazo para corregir?**
   Recomiendo que **no** en esta primera versión; la lista muestra primero lo más viejo. El costo:
   mientras no corrija, el alumno no puede reintentar ese desafío, su vida sigue retenida y la
   cohorte no se puede archivar. El sistema viejo daba 72 horas y, vencidas, cerraba el intento sin
   nota.
   Si elegís plazo, hay que decidir qué pasa al vencer (recomendaría: el intento se anula y el alumno
   recupera la vida) y se agregan unas dos tareas.
2. **Después de guardar la nota, ¿el docente puede cambiarla?**
   Recomiendo que **no** por ahora: la nota ya movió monedas y vidas, y deshacerlo es un trabajo
   aparte. La pantalla debería pedir confirmación antes de guardar.
   Si elegís que sí, se hace como un trabajo nuevo, más grande que todo este.
3. **¿Un alumno desaprobado ve la devolución del docente?**
   Hay desafíos donde la corrección solo se muestra al aprobar. Recomiendo que **la devolución se vea
   siempre que el intento esté corregido**: el docente la escribe para que el alumno mejore, y es al
   desaprobar cuando más sirve. El riesgo es que el docente escriba ahí la respuesta correcta.
   Si preferís como antes (se oculta junto con la corrección), no cambia nada del resto.
   *(Este era el texto de la pregunta. El dueño aceptó la recomendación: las reglas, el criterio 16 y
   la tarea T6 ya dicen que la devolución se ve siempre que el intento esté corregido.)*
4. **¿Quién puede corregir?**
   Recomiendo **docente y gestor** de la cohorte, igual que para armar el desafío. El sistema viejo
   dejaba solo al docente.
   Si elegís solo docente, cambia una regla de permisos y su test.

## Dudas abiertas

Ninguna. Las demás decisiones están en `plan.md`.
