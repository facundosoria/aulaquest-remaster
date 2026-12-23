# Tareas: cuánto vale la nota automática de un práctico

Identificador para el gate: `grading-confianza/T<n>`. Cada tarea es un pull request de unas 400 líneas, tests
incluidos; si se pasa, se parte y se avisa. Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12 y en este
archivo. Todas son de **riesgo alto**: deciden la nota o cambian un contrato que otros usan.

En todas: cada criterio se entrega con el nombre del test que lo cubre y la rotura a propósito que ese test atrapa
(`criterio-sin-test`, `docs/fallos.md`); los tests que ya existen no se cambian; ningún test llama a GitHub.
**Evidencia**, salvo que diga otra cosa: estado por criterio, test, rotura y el recibo del gate.

## Orden

| Cuándo | Tareas |
|---|---|
| Ya | T1 → T2 → T3 → T7 (backend) |
| Con `grading/T7g` mergeada (toca los mismos archivos de `grader/`) | T4 → T5 → T6 → T8 |
| Con `practical/T6` mergeada (espera a T5b, la prueba con GitHub real) | T9 |
| Con `practical/T8` mergeada | T10 → T11 → T12 |

Las dos primeras filas van en paralelo; T5 espera además a T1. **El worker no se habilita en producción hasta
cerrar T12**, y lo habilita el dueño. Hasta T9, `practical/T6` deja publicar sin probar la solución: con el worker
apagado nadie corrige, así que no hay notas en juego.

## T1 — `grading` recibe imagen, notas y motivos

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/grading` (`spi`, `WorkerController`, `WorkerService`, `JobViews`, `GradingJob`,
  `SuitesJson`, `ResultLimits`), una migración en `db/migration/grading`, tests de `grading`, "API del worker" de
  `docs/specs/grading/plan.md`
- **No puede tocar:** `practical`, `grader/`, la cola y los cupos
- **Qué hacer:** "Worker y monolito" del plan. Los constructores de `SuiteResult` y `SuiteInput` y la firma de
  `ResultLimits.check` que usan los tests quedan, con los campos nuevos vacíos.
- **Listo cuando:** criterios 1 a 3 + los tests de `grading` sin cambios + gate en verde.
- **Roturas mínimas:** validar el código contra una lista (falla el código desconocido); meter los campos vacíos en
  el hash (falla el hash fijo de un resultado viejo); no meter la imagen (falla el 409).

## T2 — Reglas de la comparación

- **Depende de:** T1
- **Puede tocar:** `practical/domain/rules` (`CountCheck`, `ReferenceVerdict`, `SourceRef`, `RunPlan`,
  `ContentVersion`) y sus tests unitarios
- **No puede tocar:** `Score`, entities, `application`
- **Qué hacer:** la tabla de decisión del plan, fila por fila; cuándo aprueba una prueba (una vuelta y dos); el plan
  `schema` 2; las formas `refsrc:`, `reftests:` y `ref:…`; el hash de versión. Todo puro, con la hora por parámetro.
- **Listo cuando:** 14, 15 y 24 a 29, en lo que es regla + un test que fija los bytes del plan `schema` 1 + gate.
- **Roturas mínimas:** comparar con "menos" en vez de "distinta" (falla 11 de 11); sacar "del mismo día" (falla
  23:50 y 00:05); dar 0 sin prueba reciente; contar una salteada como aprobada; usar pruebas de otra imagen.

## T3 — La tabla de pruebas de la solución

- **Depende de:** T2
- **Puede tocar:** `practical/domain` (`ReferenceRun` y sus estados, el puerto `ReferenceRuns`, `RowLocks`),
  `practical/infrastructure`, una migración en `db/migration/practical`, tests de `practical`
- **No puede tocar:** `Submission` (sus columnas van en T10), `application`
- **Qué hacer:** la tabla del plan con sus `CHECK`, el único parcial, la clave foránea al contenido por organización y
  `lockReferenceRun`. Las transiciones viven en la entity y no se sale de un estado final.
- **Listo cuando:** dos `QUEUED` del mismo desafío chocan y de dos organizaciones no; los valores más largos entran
  en sus columnas; cada transición inválida lanza + gate.
- **Roturas mínimas:** único sin `organization_id`; dejar pasar de `SUPERSEDED` a `PASSED`.

## T4 — El worker arma la solución

- **Depende de:** `grading/T7g` mergeada
- **Puede tocar:** `grader/` (`archive/ProjectAssembler`, `worker/JavaCorridor`, `worker/Corridor` y `JobCycle` solo si
  hace falta pasar el dato) y sus tests
- **No puede tocar:** `runner`, el protocolo, `backend/`
- **Qué hacer:** "Plan de corrida" del plan. La regla de qué se toma del archivo de pruebas sigue en un solo punto, con
  el modo como parámetro. Los límites se cuentan después de juntar.
- **Listo cuando:** 5 y 6 + en contenedor, una solución que aprueba y un `main` sin tocar que no + gate.
- **Roturas mínimas:** copiar `reference/` con `schema` 1 (falla 6); dejar el prefijo; contar los límites antes.

## T5 — El worker dice la imagen y los motivos

- **Depende de:** T1, T4
- **Puede tocar:** `grader/` (`client/MonolithClient`, `job/Job`, `job/Result`, `worker/JavaResults`, `worker/JobCycle`,
  `container/DockerApi` y `ContainerRunner` para leer el identificador de la imagen que corrió) y sus tests
- **No puede tocar:** `runner`, `backend/`
- **Qué hacer:** `contract`, `image` y `reason` del plan. La imagen sale de la inspección **del contenedor**, no de la
  configuración: una etiqueta puede haber cambiado. Las líneas de `stderr` que ya explican el motivo quedan.
- **Listo cuando:** 4 y 7 + el 15 en contenedor (biblioteca que falta, `@Disabled` de clase, informe grande) + gate.
- **Roturas mínimas:** mandar siempre los campos (falla 4 contra un monolito viejo); tomar la imagen de la
  configuración; perder un motivo de la tabla.

## T6 — Notas del código

- **Depende de:** T5
- **Puede tocar:** `grader/` (`runner/CodeNotes`, `runner/Runner`, `worker/JavaCorridor`, `worker/JavaResults`), la
  imagen si hay que sumar un módulo del JDK, sus tests
- **No puede tocar:** `backend/`, la forma en que se calculan los puntos
- **Qué hacer:** "Protocolo del corredor" y "Notas del código" del plan. Si pasa de 400 líneas: primero `CodeNotes` con
  sus tests, después el protocolo.
- **Listo cuando:** 8 a 11 + los tests de puntos sin cambios + en contenedor, el alumno que escribe notas falsas y el
  análisis que se queda sin memoria + gate.
- **Roturas mínimas:** decidir por el nombre sin resolverlo (falla el `halt()` propio); no mirar los imports
  estáticos; analizar después de `compiled`; que una falla del análisis corte la corrida.

## T7 — Correr la solución, sin pantalla

- **Depende de:** T3
- **Puede tocar:** `practical/application` (`ReferenceRunService`, el oyente de `GradingFinished` para `ref:`,
  `ReferenceRunSweep`), `practical/infrastructure` (la implementación de `GradingSources` para `practical`),
  `PracticalProblem` (`reference-busy`), tests de `practical`
- **No puede tocar:** `grading`, `challenges`, `practical/api`
- **Qué hacer:** pedir, dos vueltas, reintentos, cupos, `SUPERSEDED` y las dos referencias, contra `FakeGitHub` y con el
  contenido sembrado por el test, que hace de worker por HTTP. Bajar archivos, sin transacción. El oyente nunca lanza.
- **Aviso a `practical/T8`:** hay un solo `GradingSources` con `requester` `practical`; esa tarea le suma `att:` y
  `tests:` al que deja esta, no crea otro.
- **Listo cuando:** 12, 13, 14, 16 a 18 y 38 + gate.
- **Roturas mínimas:** no bloquear el contenido al pedir (dos pruebas con dos hilos); poner al docente como alumno del
  trabajo; dar `reftests:` como código; que un `SUPERSEDED` se cierre como `PASSED`; oyente apagado (tiene que
  alcanzar el barrido).

## T8 — Enchufar el corredor y repetir en Linux nativo

- **Depende de:** T4 a T6
- **Puede tocar:** `grader/` (`GraderMain.corridor()`, tests), `docs/specs/grading/tareas.md`
- **No puede tocar:** `backend/`, nada de producción
- **Qué hacer:** enchufar `JavaCorridor` y repetir en Linux nativo lo que hoy se midió en Docker Desktop (el punto 4
  de "Antes de habilitar el worker" y los criterios 20 a 28 de `docs/specs/grading/spec.md`).
- **Listo cuando:** los tests en contenedor pasan en Linux nativo con la imagen real + gate.
- **Evidencia:** la salida de esa corrida, con la versión de Docker y del núcleo. Sin una máquina, `no pude comprobar` y
  la tarea no se cierra.

## T9 — Probar la solución y publicar

- **Depende de:** T7, `practical/T6`
- **Puede tocar:** `practical/api` y `application` (contenido), `PracticalContent`, el puerto `GitHost` si la
  verificación necesita un dato más del árbol, `PracticalAccess`, tests de `practical`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** `challenges`, `grading`, entregas
- **Qué hacer:** los tres endpoints de la prueba, `reference` en el contenido, los motivos nuevos de `notReadyReason` y
  de la verificación. Los tests de `practical/T6` que publican necesitan sembrar una prueba aprobada: se cambia su
  preparación, no lo que afirman, y se avisa.
- **Listo cuando:** 15 (lo que ve el docente) y 19 a 23 + gate con el backend completo.
- **Roturas mínimas:** mirar la última prueba sin comparar la versión (falla 21); no bloquear el contenido en
  `notReadyReason` (falla 22 con hilos); dejar leer al alumno.

## T10 — Comparar las entregas

- **Depende de:** T9, `practical/T8`
- **Puede tocar:** `practical` (`Submission` y sus columnas con su migración, el oyente y `PracticalGradingSweep`, la
  consulta de entregas en cola), tests
- **No puede tocar:** `challenges`, `grading`, `Score`, `practical/api`
- **Qué hacer:** "Comparar" del plan. Las dependencias de `CountCheck` se leen con el contenido y la entrega bloqueados.
  Comprobar que el contenedor corre en UTC.
- **Listo cuando:** 24 a 32 + los tests de `practical/T8` sin cambiar lo que afirman + gate.
- **Roturas mínimas:** poner la nota sin confirmar; pedir un control por entrega (20 a la vez con hilos); no saltear
  las que esperan en el barrido (150); corregir dos veces la misma; recalcular una nota ya puesta.

## T11 — Lo que ve cada uno

- **Depende de:** T6, T10
- **Puede tocar:** `practical/api`, `practical/application` (lectura de entregas), tests, `docs/mapa-funcionalidades`
- **No puede tocar:** cómo se pone la nota, `campus`, `grading`
- **Qué hacer:** respuestas distintas para el alumno y el personal, la lista "para mirar", restar las notas de la
  solución y `gradeNotice`.
- **Listo cuando:** 33 a 36 + un test que fija **todos** los campos de la respuesta del alumno, así uno nuevo lo hace
  fallar + gate.
- **Roturas mínimas:** motivo o cantidad en la respuesta del alumno; `counted` distinto según el motivo; no restar
  las de la solución; ordenar por cantidad de notas.

## T12 — Circuito completo y cierre

- **Depende de:** T8, T11
- **Puede tocar:** tests de `practical`, `docs/mapa-funcionalidades`, `docs/specs/grading/{plan,tareas}.md` ("Riesgos" y
  "Antes de habilitar el worker"), `docs/specs/practical/plan.md` (huecos n.º 4)
- **No puede tocar:** código de producción; si algo falla, avisa
- **Qué hacer:** con la app en `local` y el worker real: verificar, probar la solución, publicar, una entrega buena, una
  mala, una con menos pruebas y una con notas. Pasar los puntos 3, 5, 6 y 7 de "Antes de habilitar el worker" a
  hechos, cada uno con su test, y escribir en "Riesgos" de `grading` lo que la spec dice que no garantiza.
- **Listo cuando:** 18 y 37 de punta a punta + la lista sin puntos abiertos + gate.
- **Evidencia:** lo que respondió la API en cada paso, como alumno y como docente.
