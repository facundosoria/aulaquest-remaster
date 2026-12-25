# Challenges-notas: corregir y anular una nota, y la planilla de la cohorte

**Estado: el dueño decidió las cuatro preguntas el 2026-12-24** (la 3, después de aprobar hasta T3; con ella quedan
aprobadas T6 y T7). Función n.º 5 de las que faltan. Sigue a
`docs/specs/challenges/` y a `docs/specs/theoretical-correccion/`, que dejó afuera corregir una nota ya
publicada.

Rutas del sistema viejo: `ec/`, `acc/` y `th/` son `src/main/java/ar/edu/utn/frc/tup/p4/` de
`services/engine-challenge`, `services/accounting` y `services/theoretical-challenge`; `ec-props` es
`services/engine-challenge/src/main/resources/application.properties`; `rm/` es
`services/roadmap/src/main/java/com/utn/tpi/roadmap/`; `course/` es el mismo camino en `services/course`;
`reg` es `platform/registry/services.yml`.

## Problema

El docente ve los resultados de a un desafío. No tiene una pantalla con todos los alumnos y todas las
notas, ni la nota final que usa para decidir la condición de cada uno. Y si una nota ya publicada está
mal, no hay forma de cambiarla: lo único que puede hacer es ajustar monedas a mano.

**Con los prácticos es más urgente.** Su nota automática es orientativa: un alumno decidido puede falsearla, y si
de ella depende una aprobación el docente tiene que mirar el código (`docs/specs/grading-confianza/spec.md`, "Lo que
esto no garantiza"; `PLAN.md` §11 n.º 401). Pero hoy, si lo mira
y no está de acuerdo, no puede hacer nada, y esa aprobación ya pagó monedas y abrió el camino (misma spec,
"Preguntas para el dueño" n.º 1). Lo que falta para eso es la primera entrega de esta spec.

## Qué hacía el viejo

**La planilla**

- Una matriz de alumnos por desafíos (`ec/progress/controller/CourseGradeController.java:183-185`) para
  el docente, el gestor y el administrador (`reg:2303-2309`); el alumno leía la suya (`:284-286`,
  `reg:2310-2316`).
- La nota final es el **promedio de las notas que cuentan de los desafíos obligatorios**, con
  aprobación en 60 (`ec-props:136-137`, `ec/progress/model/CourseGrade.java:74-77`). Un desafío sin nota
  **no entra** al promedio; no vale 0 (`:117-130`). Dos decimales, redondeo al más cercano (`:129`).
- Estado (`ec/progress/model/CourseGrade.java:87-115`): sin empezar; en curso mientras quede un desafío
  de los que cuentan sin resolver, haya **cualquier** corrección pendiente o no haya obligatorios;
  después, aprobado o desaprobado según la nota.
- Se calculaba en cada lectura, sin guardarla (`ec/progress/service/CourseGradeQueries.java:65-77`). Los
  intentos de recuperación no contaban (`ec/progress/service/ProgressRules.java:263-267`).
- Un desafío archivado seguía en la planilla del personal si tenía historia
  (`ec/progress/service/CourseGradeQueries.java:561`).
- **La nota final no definía la condición del alumno.** El docente la elegía a mano
  (`course/services/enrollment/FinalAcademicStatusService.java:92-129`); la pantalla solo ponía las dos cosas juntas
  (`frontend/app/src/app/features/courses/ui/cohort-final-status-card/cohort-final-status-card.component.ts:55-61`).

**Corregir una nota ya puesta**

- Nota total de un teórico: de 0 a 100, sube o baja, sin tocar los puntos por pregunta; la misma nota no
  cambiaba nada (`th/services/TotalGradeAdjustmentService.java:81-135`). Motivo **opcional** de hasta
  2.000 caracteres (`th/models/CorrectionReasonLimits.java:7`). Solo el docente.
- El motor recalculaba nota, aprobado, monedas y experiencia con los parámetros congelados del intento, y
  numeraba las revisiones: repetida igual, lo mismo; con otro contenido, conflicto
  (`ec/attempts/service/AttemptGradeRectification.java:149-184`, `:294-367`).
- **Monedas:** se movían solo si cambiaba aprobado o desaprobado, por la diferencia entre lo que
  correspondía y lo acreditado (`acc/services/impl/challenges/ChallengeResultRectifier.java:125-133`). El
  débito **podía dejar el saldo negativo** (`acc/services/impl/coins/ChallengeAdjustmentServiceImpl.java:39-55`).
- **Vidas:** solo si el intento tuvo una vida en juego o era de recuperación. Al desaprobar se perdía
  una; al aprobar se devolvía la perdida, sin pasar el máximo
  (`acc/services/impl/challenges/ChallengeLifeShieldAdjuster.java:86-151`).
- **Camino:** de aprobado a desaprobado, sin otro intento aprobado, el nodo se reabría y lo que dependía
  de él se volvía a cerrar (`rm/services/ProgressService.java:302-325`, `:360-372`). Un nodo de examen no se
  reabría (`cannotReopen`, mismo lugar).
- **Intentos de recuperación:** sin monedas. Al desaprobar se sacaba la vida que habían devuelto; al aprobar se
  daba, hasta el máximo (`acc/services/impl/challenges/ChallengeLifeShieldAdjuster.java`, `adjustRecovery`).

**Anular**

- "Anular" cerraba un intento **abierto**, con motivo, y ese intento no gastaba presupuesto
  (`ec/attempts/service/AttemptAnnulment.java:47-71`, `ec/attempts/service/AttemptExceptionalClosure.java:183-196`).
  Uno ya corregido daba 409.
- Para uno ya corregido había una "reversión": una sola vez, con motivo, devolvía lo económico pero
  **dejaba la nota y el nodo como estaban** (`ec/attempts/service/AttemptReversal.java:94-136`,
  `rm/services/AttemptReversalService.java:52-75`). Las dos eran del docente y del administrador
  (`reg:2244-2267`); cambiar la nota total de un teórico, solo del docente.

**Poner a mano la nota de un práctico**

- El motor la aceptaba solo si el desafío estaba configurado como manual, o mixto y ya con resultado. Uno automático,
  nunca; un teórico, tampoco (`ec/attempts/service/ManualGradingService.java:99-153`, la condición en `:135`).

## Qué se quiere lograr

**Primera entrega: corregir la nota de un intento, teórico o práctico.** Es lo que hace falta **antes de usar un
práctico que decida una aprobación**. No necesita la planilla: el docente llega desde los resultados del desafío.
**Segunda:** anular, y que el alumno reciba el aviso. **Tercera:** la planilla.

- **La planilla:** una fila por alumno que cursa, una columna por desafío, y al final la nota y el
  estado. El alumno ve su propia nota final.
- **Corregir:** el docente cambia la nota de un intento ya corregido, de cualquier tipo, y escribe el motivo. Todo lo
  que dependía de esa nota se acomoda en el mismo momento.
- En un práctico, lo que puso el corrector (puntos por suite) queda como estaba, a modo de antecedente. **La nota que
  vale es la del docente, y ninguna corrección automática posterior la pisa.**
- **Poner la nota de un práctico que quedó sin corregir.** Si la última entrega falló y no hay ninguna en la cola, el
  docente mira el código y pone la nota, con motivo. El intento se cierra como si la hubiera puesto el corrector. Sin
  esto queda abierto y no deja archivar el desafío ni la cohorte (`docs/specs/grading-confianza/spec.md`, "Comparar una
  entrega"). Es una función nueva: el viejo no lo permitía en un práctico automático.
- **El aviso de que la nota es orientativa** (`gradeNotice`) acompaña toda nota automática de un práctico que ve el
  personal, también en la planilla, al corregir y en el historial. La que puso el docente no lo lleva, y al alumno no le
  llega.
- **Anular:** el intento deja de contar, como si no se hubiera rendido, y queda a la vista con su motivo.
- Cada cambio queda en un historial que no se edita: quién, cuándo, por qué, y qué había antes y después.

### Qué pasa con lo que esa nota ya dio

| | La nota deja de aprobar, o se anula | La nota pasa a aprobar |
|---|---|---|
| **Monedas** | Se sacan las que dio. Si ya las gastó, se sacan las que tenga: el saldo nunca queda en negativo. Lo que faltó queda anotado y el docente lo ve | Se acredita el premio fijado al abrir el intento, menos lo que el alumno ya conserva de ese desafío |
| **Experiencia** | Se descuenta entera: no se gasta | Se suma según la nota |
| **Vida** | Si el intento puso una en juego y aprobó, la pierde ahora, si tiene alguna libre. Uno de recuperación pierde la que había devuelto. Si se anula uno que la había perdido, la recupera | Recupera la que perdió, sin pasar el máximo. Uno de recuperación devuelve una, igual |
| **Camino** | Los nodos que dependían se vuelven a cerrar. Lo que ya resolvió adelante conserva su nota y su premio, y un intento ya abierto sigue. La excepción del viejo para los nodos de examen no aplica: acá no hay (`docs/specs/roadmap/spec.md`, "Fuera de alcance") | Se abren |

- **Si no cambia aprobado o desaprobado, monedas y vidas no se tocan**, como en el viejo. De 70 a 90 cambia la
  experiencia; de 40 a 45, solo la nota.
- **No se cobra dos veces.** Un desafío paga un premio por alumno. Lo que quedó sin poder descontar se
  resta del próximo premio **de ese mismo desafío**; no es una deuda para otras cosas.
- Una vida que se liberó porque el alumno fue retirado no vuelve a jugarse si lo reinscriben
  (`docs/specs/courses/spec.md`, "Reinscripción"): corregir ese intento no la saca.
- El premio va con su intento: si se anula **o se baja** el que pagó y hay otro aprobado, el desafío sigue aprobado
  pero el premio no pasa al otro. El docente lo ve antes de confirmar y puede compensar a mano. *Confirmado por el dueño,
  2026-12-24:* deshacer una baja hecha por error tampoco devuelve las monedas si hay otro intento aprobado.

**La cuenta de las monedas.** Una sola regla, para cerrar, corregir y anular:

> Solo si cambia el veredicto: **movimiento = lo que corresponde − lo que el intento ya tiene pagado.**

- *Lo que corresponde*, si queda desaprobado o anulado: 0. Si queda aprobado: el premio fijado al abrir, menos lo no
  recuperado de los **otros** intentos del alumno en ese desafío; nunca menos de 0, sin centavos, y 0 si otro intento
  normal válido ya lo tiene aprobado.
- *Lo que ya tiene pagado:* la suma de los asientos de ese intento.
- Al sacar, el movimiento se corta en las monedas disponibles. Al aprobar nunca se saca, y se corta en el saldo máximo.
- *Lo no recuperado* de un intento: si queda desaprobado o anulado, lo que siga teniendo pagado; si aprueba, 0.

Casos, con un premio de 100. "Pagado" y "no recuperado" son del intento A, después del paso:

| Caso | Saldo antes | Corresponde | Movimiento | Pagado | No recuperado |
|---|---|---|---|---|---|
| Sube: A de 50 a 70 | 0 | 100 | +100 | 100 | 0 |
| Baja: A de 70 a 40, sin gastar | 100 | 0 | −100 | 0 | 0 |
| Baja con saldo gastado: A de 70 a 40 | 30 | 0 | −30 | 70 | 70 |
| … y vuelve a aprobar: A de 40 a 70 | 0 | 100 | +30 | 100 | 0 |
| … o dos cambios seguidos: A de 40 a 45, y ganó 50 en otro desafío | 50 | — | 0 | 70 | 70 |
| … y después A de 45 a 70 | 50 | 100 | +30 | 100 | 0 |
| … o aprueba otro intento, B | 0 | 100 − 70 = 30 | +30, a B | 70 | 70 |
| Sigue aprobado: A de 70 a 90, y el saldo máximo solo dejó pagar 60 | máximo | — | 0 | 60 | 0 |
| Baja ese mismo: A de 90 a 40 | 60 o más | 0 | −60 | 0 | 0 |

### Lo que muestra el intento después

| Dato | Qué queda |
|---|---|
| Nota y aprobado | Los nuevos |
| Monedas (`coins_awarded`) | Lo que ese intento tiene pagado hoy, sin centavos. Si no se pudo recuperar todo, no es 0 |
| Experiencia (`xp_awarded`) | La que da hoy; 0 si desaprueba |
| Vida perdida (`life_lost`) | Sí, si ese intento tiene hoy una vida perdida sin devolver |
| Vida devuelta (`life_recovered`) | Sí, si es de recuperación y hoy tiene una vida dada |

Lo de antes queda en el historial.

**Bajar una nota con otro intento aprobado sí saca la vida que ese intento puso en juego**, a propósito: es la regla del
viejo, por intento, y el docente lo ve antes de confirmar. *Confirmado por el dueño, 2026-12-24:* anular un aprobado con
una vida en juego también la hace perder. No perderla vale solo para el que estaba abierto y se cierra
con el desafío ya aprobado.

### Si el alumno tiene otro intento abierto de ese desafío

Hoy, al abrir queda fijado si ese intento paga y si arriesga una vida. Una corrección puede cambiar lo que valía en ese
momento, así que las dos cosas se miran de nuevo **al cerrarlo**:

- **Se bajó el que estaba aprobado:** si el abierto aprueba, paga según la cuenta de arriba. Si desaprueba, no pierde una
  vida: al abrirlo no arriesgó ninguna.
- **Se subió otro a aprobado:** si el abierto aprueba, no paga. Si desaprueba, **no pierde la vida que arriesgó**: se la
  devuelve. *Decidido por el dueño, 2026-12-24 (pregunta 4).*

### La nota final y la condición

La condición (promocionado, regular, no regular, abandonó) la sigue cargando el docente. La planilla la
muestra al lado de la nota final. Si se corrige una nota de un alumno que ya la tiene cargada, no cambia
sola: la respuesta lo avisa.

### Límite conocido

Si el saldo máximo cortó el premio al cerrar, el intento muestra el premio entero en `coins_awarded` aunque se haya
acreditado menos. Se acomoda cuando una corrección cambia el veredicto, con lo que dicen los asientos; sin cambio de
veredicto queda como estaba, porque `challenges` no tiene cómo preguntarle a `economy` cuánto pagó sin cambiar su `spi`
o el cierre. La cuenta y los saldos no se ven afectados.

## Fuera de alcance

1. Reclamos del alumno (función n.º 20): puede usar "corregir" cuando exista.
2. Corregir en lote y recalcular por cambiar una pregunta: un error de clave afecta a muchos y pide otra
   pantalla y otra tanda de avisos.
3. Volver a repartir los puntos por pregunta: la corrección es de la nota total, y la revisión sigue
   mostrando los puntos originales.
4. Anular un intento **abierto**: el docente espera a que se cierre. Desandar una anulación.
   Volver a correr un práctico: sin nota, es de `grading-confianza` (T14); con nota, `practical-recorreccion`.
5. Escala de 0 a 10, pesos por desafío, otra regla u otro umbral elegidos en el momento. El viejo dejaba
   al personal probar otra regla (`ec/progress/model/CourseGradePolicy.java:36-48`).
6. Exportar a CSV: en el viejo lo armaba la pantalla
   (`frontend/app/src/app/features/courses/data-access/cohort-grades.view.ts:250-254`). Quien lo haga
   tiene que neutralizar fórmulas, como ahí.
7. Escudos y multiplicadores: no existen en el sistema nuevo.
8. Las pantallas.

## Criterios de aceptación

**Planilla** (tercera entrega)

1. Dada una cohorte con dos desafíos obligatorios (80 y 50) y uno optativo (100), entonces la nota final
   es 65.00 y el estado `APPROVED`.
2. Dado un obligatorio con 80 y otro sin empezar, entonces la nota es 80.00 y el estado `IN_PROGRESS`; sin
   ningún intento, nota nula y `NOT_STARTED`; sin desafíos obligatorios, `IN_PROGRESS`.
3. Dado un desafío no aprobado con intentos gratis, o cualquier intento en corrección, entonces el estado
   es `IN_PROGRESS`; con todo resuelto y promedio 59.99, `FAILED`; con 60.00, `APPROVED`.
4. Un alumno sin intentos tiene fila; uno retirado o pendiente, no. Un desafío archivado aparece solo si
   alguien lo rindió. Los intentos de recuperación no cuentan.
5. Docente o gestor con papel en la cohorte, y el administrador, la ven; sin papel, 403; de otra
   organización, 404. El alumno ve solo la suya.
6. La página trae hasta 100 alumnos y la cantidad de consultas no crece con los alumnos ni los desafíos.

**Corregir** (primera entrega)

7. Dado un 50 desaprobado sin vida en juego, cuando el docente lo corrige a 70 con motivo, entonces el
   resultado queda aprobado, se acreditan las monedas congeladas y la experiencia de 70, y se abre el nodo
   siguiente.
8. Dado un 70 que pagó 100 monedas y el alumno tiene 30, cuando se corrige a 40, entonces el saldo queda en
   0, quedan anotadas 70 sin recuperar, la experiencia baja entera y el nodo siguiente se cierra. Cada fila de la tabla
   de monedas tiene su test.
9. Dado el caso anterior, cuando se corrige otra vez a 70, o aprueba otro intento del desafío, entonces
   cobra 30: en total nunca más de 100 por ese desafío. Si en cambio pasa de 40 a 45 y mientras tanto ganó 50 en otro
   desafío, esas 50 no se tocan, y al volver a 70 cobra 30.
10. Con una vida perdida y corregido a aprobado, la recupera; con el máximo, no, y no es un error. Con una
    vida en juego y corregido a desaprobado, la pierde; si no tiene libres, no pasa nada más. Ir y volver
    varias veces nunca suma ni resta más de una. Si la vida se liberó por un retiro, corregir no la saca.
11. De 70 a 90, los dos aprobados: cambia la experiencia y no hay asiento en `economy`, tampoco si el premio se había
    cortado por el saldo máximo.
12. Motivo vacío o de más de 500 caracteres, nota fuera de 0 a 100 o con tres decimales: 400. La misma nota
    que ya tiene, un intento abierto, en corrección (salvo el 26), cancelado o anulado: 409.
13. Con la cohorte archivada o el alumno retirado: 409 y no cambia nada, tampoco la nota. Si el alumno cursa pero su
    cuenta de `economy` quedó cerrada (se perdió el aviso de una reinscripción), corregir la reabre, como un cierre
    común, y sigue.
33. Dados dos intentos aprobados, cuando se baja el que pagó, entonces el desafío sigue aprobado, el premio se saca y no
    pasa al otro, y si ese intento tenía una vida en juego, la pierde. El intento muestra lo que dice "Lo que muestra el
    intento después".
30. Dado un intento de recuperación aprobado que devolvió una vida, cuando se corrige a desaprobado, entonces se saca esa
    vida si hay una libre; al revés, la devuelve, hasta el máximo. Nunca mueve monedas ni experiencia, y tenerlo aprobado
    no le quita el premio a uno normal.
31. Dado un intento abierto mientras otro estaba aprobado, cuando ese otro se baja y el abierto aprueba, entonces paga
    según la tabla; si desaprueba, no pierde vida.
32. Dado un intento abierto con una vida en juego, cuando otro del desafío se sube a aprobado y el abierto desaprueba,
    entonces la vida se libera sin perderse, y corregir después ese intento no la mueve; si aprueba, no paga
    (decidido, pregunta 4).

**Prácticos** (primera entrega, junto con 7 a 13, 18 a 20 y 30 a 33; del 28, la planilla va en la tercera)

23. Dado un práctico que el corrector aprobó con 100, cuando el docente lo corrige a 0 con motivo, entonces queda
    desaprobado y pasa lo mismo que en el 8: monedas, experiencia, vida y camino.
24. Dado ese práctico ya corregido, cuando llega tarde o repetido el resultado del corrector, entonces la nota sigue
    siendo la del docente y no hay asientos ni avisos nuevos.
25. En corrección no se pone la nota a mano, 409, si es un práctico con una entrega en la cola o con nota todavía sin
    asentar, o si es un teórico (se corrige por pregunta).
26. Dado un práctico en corrección cuya entrega más nueva por hora de creación es `FAILED` y sin ninguna en la cola ni
    con nota, cuando el docente pone 80 con motivo, entonces el intento queda corregido con 80, con el premio, la vida y
    el resultado de cualquier cierre, un solo aviso de "corregido" y una revisión que dice quién la puso; y la cohorte
    ya se puede archivar. Con 20, queda desaprobado y pierde la vida que tenía en juego. Después se corrige como
    cualquiera.
27. Dados el docente que pone la nota y, **a la vez**, el alumno que entrega de nuevo o un docente que repite la
    corrección, entonces gana uno solo: o el intento queda corregido y no hay entrega nueva, o hay una en la cola y poner
    la nota es 409. Nunca un intento cerrado con una entrega en la cola. Lo mismo si llegan uno después del otro.
28. Dado un práctico, entonces la nota automática lleva `gradeNotice: "ORIENTATIVE"` para el personal en la celda de la
    planilla, en `before` al corregir (también con `preview`) y en las revisiones. No lo llevan la nota que puso el
    docente, un teórico, una celda sin nota ni ninguna respuesta del alumno.
29. Dado un práctico corregido por el docente, entonces los resultados del desafío y el intento dejan de llevar
    `gradeNotice` si la nota que muestran es la suya.

**Anular** (segunda entrega)

14. Dado el único intento, aprobado, cuando se anula, entonces deja de contar para la nota, el resultado,
    los intentos usados y la planilla; el premio se deshace como en el 8; el alumno puede abrir otro gratis.
15. Dado un intento que perdió una vida, cuando se anula, entonces la recupera hasta el máximo.
16. Dados dos intentos aprobados, cuando se anula el que pagó, entonces sigue aprobado, con la nota y la
    fecha del otro, y el premio se descuenta.
17. Un intento anulado se sigue viendo, marcado y con su motivo; no se corrige ni se anula de nuevo (409).

**Repetir y a la vez**

18. El mismo pedido dos veces, también a la vez, deja un cambio y da la misma respuesta; el mismo
    identificador con otro contenido es 409. La excepción es `finalStatusLoaded`: es un aviso calculado al responder y
    puede cambiar en el reintento si la condición se cargó entre medio (`PLAN.md` §11 n.º 797).
19. Dos docentes que parten de la misma revisión: uno gana y el otro recibe 409 con la revisión actual.
20. Mientras el alumno gasta monedas o se le cierra otro intento, una corrección no deja saldo negativo ni
    un resultado que no coincida con sus intentos.

**Quién se entera**

21. El alumno recibe un solo aviso por cambio y ve la nota anterior, la nueva, el motivo y la fecha; no
    quién lo hizo. El panel del docente refleja aprobados, desaprobados e intentos después del cambio.
22. Si el alumno ya tiene condición final, la respuesta trae `finalStatusLoaded: true` y la condición no
    cambia.

## Preguntas al dueño

1. **Monedas ya gastadas.** *Decidido, 2026-12-24: sí a lo recomendado.* Sacar solo lo que tenga y anotar el resto, sin deuda. Las otras
   opciones: no dejar corregir, o dejar el saldo negativo como el viejo, que hoy la base prohíbe.
2. **Quién corrige y anula**, también los prácticos. *Decidido, 2026-12-24: sí a lo recomendado.* El docente y el gestor con papel en la cohorte, igual que la
   corrección de abiertas, y no el administrador. En el viejo, la nota total de un teórico la cambiaba solo el docente;
   anular y revertir, el docente y el administrador.
3. **La nota final.** *Decidido, 2026-12-24.* La nota final es el promedio de los desafíos obligatorios, se aprueba con
   60, y lo no rendido no baja la nota pero deja el curso "en curso".
4. **La vida de un intento a medio hacer**, si mientras tanto le aprueban otro del mismo desafío. *Decidido,
   2026-12-24: sí a lo recomendado.* No la pierde aunque desapruebe: ya tiene el desafío aprobado.
