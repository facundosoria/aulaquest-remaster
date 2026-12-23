# Plan: cuánto vale la nota automática de un práctico

Rutas abreviadas como en `spec.md`. Se apoya en `docs/specs/grading/plan.md` y `docs/specs/practical/plan.md`:
acá está solo lo que cambia. Reemplaza en parte a `practical-prueba-docente`, que `practical/plan.md` (huecos
n.º 4) dejaba para después.

## Enfoque

- **La comparación vive en `practical`.** El worker ya devuelve `totalTests` por suite
  (`grading.spi.SuiteResult`), y `practical` es quien conoce las versiones y pone la nota. `grading` sigue
  sin saber qué es una solución. **La cantidad esperada nunca viaja al worker ni al contenedor**: el código
  del alumno no la puede leer.
- **La nota no cambia de fórmula.** `CountCheck` saca de los resultados las suites con otra cantidad y
  `Score.of` hace lo de siempre: la suite que no vino vale 0.
- **La solución se corre como una entrega más**, por la misma cola y el mismo corredor. Lo único distinto es
  de dónde salen los archivos: el plan lo dice (`schema` 2) y lo arma el worker, que ya recibe
  `tests/reference/` y hoy lo descarta (n.º 314).
- **La validez se deduce, no se borra.** Cada prueba guarda para qué versión corrió; vale si coincide con la
  vigente. No hay una marca "probado" que alguien se olvide de apagar.
- **El 0 necesita confirmación, el puntaje no.** Una cantidad igual alcanza. Una distinta espera a una prueba
  reciente de la solución: así la fecha, la imagen o una biblioteca no le cuestan puntos a nadie.
- **Las notas del código salen del compilador**, dentro del contenedor, en un proceso aparte y antes de
  escribir `grader1 compiled`, o sea antes de que corra algo del alumno. No cambian ni la nota ni el resultado.

Se descartó:

| Alternativa | Por qué no |
|---|---|
| Comparar en el worker o en el corredor | La cantidad esperada quedaría al alcance del código del alumno, y `grading` tendría que conocer versiones |
| Que el backend arme el `tar` con la solución encima | Suma un armador de archivos al monolito; el worker ya tiene uno con sus límites |
| Poner 0 sin confirmar | La fecha o un cambio de imagen reprobarían a una cohorte entera |
| Aceptar "hasta N pruebas menos" | N es justo lo que un alumno puede sacar |
| Rechazar pruebas que usen `@MethodSource`, la hora o el azar | No se puede decidir leyendo el código, y prohíbe prácticos buenos |
| Un interruptor por suite para no comparar | Volvería a abrir la n.º 487 sin que nadie lo note |
| Rechazar los `import` que no salgan de la imagen (n.º 402) | La prueba de la solución ya lo detecta, y también lo que no son `import` |
| Calcular el aviso en el backend | Haría falta el compilador y las clases de la imagen en el monolito, y leer código del alumno ahí |
| Buscar el aviso por texto | `AGENTS.md` n.º 7: un comentario lo dispara y un espacio lo esquiva |
| Prioridad para el docente en la cola | Cambia la cola de `grading`; con dos corridas por prueba, los topes alcanzan |

## Contratos

### Worker y monolito (`/api/v1/grading/worker`, `docs/specs/grading/plan.md`)

Compatible en los dos sentidos. **Primero se despliega el monolito.**

| Mensaje | Campo nuevo | Regla |
|---|---|---|
| `ClaimResponse` | `contract: 2` | Un worker anterior lo ignora. Uno nuevo que no lo ve manda el resultado viejo: el monolito anterior rechaza campos desconocidos |
| `ResultRequest` | `image` | Optativo. `sha256:` y 64 hexadecimales en minúscula: el identificador de la imagen que corrió, sin nombre ni registro |
| `ResultRequest` | `notes: [{code, file, line}]` | Optativo, hasta 24. `code` con forma `[A-Z_]{1,40}`; `file` de 1 a 255 bytes, sin caracteres de control; `line` de 1 a 1.000.000 |
| `ResultRequest.suites[]` | `reason` | Optativo, `[A-Z_]{1,100}` |

- `code` y `reason` se validan **por su forma, no por una lista**: un código nuevo en el worker no puede hacer
  que el monolito rechace un resultado y se pierda una corrección. Quien los muestra traduce los que
  conoce; los otros, como "otro".
- Los campos entran al hash del resultado solo si vienen. Un resultado viejo repetido después de desplegar
  sigue dando 200.
- `grading.spi`: `SuiteResult` suma `reason`; `GradingJobView`, `image` y
  `notes: List<CodeNote>` (la hora de comienzo ya está: `startedAt`). Se conservan los constructores de hoy: los tests que ya
  existen no se tocan.
- Migración `grading`: `grading_job.image varchar(71)` y `grading_job.notes jsonb`, sin valor inicial.
  Expandir solamente: volver atrás el monolito no rompe nada.

### Plan de corrida `java21-junit`

| `schema` | Forma | Quién lo arma |
|---|---|---|
| 1 | La de hoy, byte por byte | Las entregas |
| 2 | `{"schema":2,"stripComponents":1,"solution":"REFERENCE","suites":[…]}` | La prueba de la solución |

Con `schema` 2, `ProjectAssembler` copia `main`, le pone encima lo de `tests/reference/` (sin el prefijo; el mismo
nombre se reemplaza) y suma las pruebas. Mismos límites y las mismas reglas de rutas que hoy, contados después de
juntar. `REFERENCE_EMPTY` si no hay ningún `.java`. Un worker anterior responde `REJECTED` `PLAN_SCHEMA`: la prueba
queda `NOT_PASSED` con ese motivo, y no toca entregas.

### Protocolo del corredor (`grader.plan` y líneas `grader1`)

- `grader.plan` suma la línea `notes`. Un corredor que no la conoce ya sale con error antes de `compiled`: el worker
  no manda resultado y lo trata como falla de la máquina. Un worker anterior no la escribe.
- Entre la última suite y `grader1 end <n>` salen de 0 a 24 líneas `grader1 note <CÓDIGO> <línea> <ruta>`. El lector
  sigue leyendo solo el bloque final, exacto y en orden: una línea de más, repetida o mal formada es
  `INCOMPLETE_OUTPUT`, como hoy.
- **Los motivos por suite** los deduce `JavaResults`, con lo que ya distingue para escribir en `stderr`:

| `reason` | Cuándo |
|---|---|
| `COMPILE` | No compiló (el trabajo entero; va en todas las suites) |
| `TIMEOUT` / `OUT_OF_MEMORY` | Esa suite se pasó |
| `NO_TESTS` | La consola no encontró ninguna |
| `NOT_WHOLE` | Falta `grader1 whole`: contenedor salteado, abortado o fallido (n.º 486) |
| `REPORT_TOO_LARGE` / `BAD_REPORT` | El informe no entra en 3 MiB / no se pudo leer |
| `NOT_RUN` | No llegó a correr |

Lo que el corredor sabe y no puede distinguir (una suite que murió por una señal) va como `BAD_REPORT`.

### Notas del código (`runner.CodeNotes`)

- Un proceso aparte, con su heap (`-Xmx128m`) y 15 s de tope, que carga los `.java` **del alumno** con `JavacTask`,
  los analiza contra la consola y las clases ya compiladas, y recorre los árboles con `Trees`. Mira el elemento al
  que resuelve cada nombre (`Element`, con su clase dueña) y los literales. No corre procesadores de anotaciones
  (`-proc:none`) ni carga clases del alumno.
- Si muere, se pasa del tiempo o escribe algo fuera de forma: una nota `NOT_ANALYZED` sin archivo útil (`-`, línea 1)
  y sigue. El tiempo se suma al margen del contenedor, no al del alumno.
- Orden y topes fijos: por código, archivo y línea; 3 por código. Una ruta que no entra en 255 bytes o con
  caracteres fuera de los de `WorkspacePath` sale como `-`.
- Para la solución se calculan igual: `practical` resta las que coinciden en código y archivo.

### `practical`: prueba de la solución

```sql
practical_reference_run (@TenantId)
  id, challenge_id, purpose      -- PUBLISH | CONTROL
  status                         -- QUEUED | PASSED | NOT_PASSED | FAILED | SUPERSEDED
  main_sha, tests_sha, plan_hash -- la versión
  round, job_count, request_key  -- vuelta 1..2, trabajo 1..3 de esa vuelta, clave del trabajo vigente
  image, suite_counts jsonb      -- [{suiteId, totalTests}]
  suites jsonb, notes jsonb, outcome, reason
  requested_by                   -- null si la pidió el sistema
  created_at, run_started_at, finished_at
  -- único parcial: una sola QUEUED por (organization_id, challenge_id)
```

- `plan_hash`: SHA-256 de plantilla, perfil, tiempo, memoria y bytes del plan **de la entrega** (`schema` 1), que
  incluye suites, selectores y tiempos, más los puntos por suite. Al congelar no cambia: es la misma versión.
- Clave `ref:<uuid>:r<n>:j<k>`, propia: el oyente y el barrido de las entregas (`att:`) no la reconocen, y al revés.
- Referencias `refsrc:<uuid>` (la plantilla en `main_sha`) y `reftests:<uuid>` (en `tests_sha`), leídas por
  `SourceRef`. `tests:<uuid>` de una entrega sigue siendo la rama entera: `reference/` llega a la máquina del worker,
  como hoy, y no entra al contenedor.
- `PUBLISH`: dos vueltas, una detrás de otra. `PASSED` si las dos aprueban con la misma imagen y cantidades. Si la
  imagen cambió entre las dos, se repite la primera una vez; si vuelve a cambiar, `FAILED`.
- `CONTROL`: una vuelta. Es también la que corre si quien edita pide probar un práctico ya publicado.
- Cambiar el contenido o verificar otra versión pasa la `QUEUED` a `SUPERSEDED`. Su trabajo termina y no se mira.
- Cupos, dentro de la transacción del pedido y con el candado de la cola ya tomado por `GradingQueue.submit`: 10
  `requested_by` no nulos por hora y desafío; 5 `QUEUED` pedidas por personas en la organización. El `CONTROL` del
  sistema no los gasta y, si la cola está llena, lo reintenta el barrido.

### `practical`: comparar

Columnas en `practical_submission`: `reference_run_id`, `waiting_run_id`, `suite_checks jsonb`
(`[{suiteId, totalTests, expectedTests, reason}]`, hasta 20) y `review_notes jsonb` (hasta 24). Con
`waiting_run_id`, la entrega sigue `QUEUED`.

`CountCheck` es una función pura. Entran el resultado de la entrega, el plan y las pruebas **de la misma versión e
imagen** ya terminadas; sale una decisión. Se evalúa en este orden:

| # | Situación | Decisión |
|---|---|---|
| 1 | No terminó `COMPLETED`, o no suma nada | Nota de siempre |
| 2 | El resultado no trae imagen | Como `INFRA_FAILED`: se encola de nuevo, hasta 3 trabajos |
| 3 | Coincide con la `PASSED` más cercana en el tiempo en todas las suites que sumarían | Nota de siempre |
| 4 | No hay una prueba reciente terminada | Esperar un `CONTROL` |
| 5 | La reciente es `NOT_PASSED` / `FAILED` | `FAILED` con `REFERENCE_NOT_PASSING` / `REFERENCE_NOT_AVAILABLE` |
| 6 | Difiere una suite cuya cantidad también varía entre las `PASSED` | `FAILED` con `UNSTABLE_TEST_COUNT` |
| 7 | Difiere | 0 en esas suites; nota con el resto |

- "Reciente": la que esperó esta entrega, siempre; si no, una del mismo día y empezada hasta 60 minutos antes, o
  después. El día, en la hora del contenedor (UTC: el worker no le pasa zona; lo comprueba T10).
- En la fila 6 el historial mira las últimas 20 `PASSED`. Alcanza a quien hizo trampa sobre pruebas inestables: queda
  sin nota, no con nota. Es a propósito.
- La nota se pone una sola vez, con la entrega bloqueada; `Submission.grade` ya no admite una segunda.

**Orden de bloqueos:** contenido, prueba de la solución, entrega, cola. El oyente de una entrega bloquea ahora el
contenido antes que la entrega. Entregar (resultado, intento, espacio, entrega, cola) y publicar (desafío, contenido)
no lo invierten: ninguno pide el contenido después de una entrega. `AttemptCompletion` sigue en otra transacción,
sin nada bloqueado.

**Los barridos**, cada minuto. `ReferenceRunSweep` (nuevo): pruebas `QUEUED` cuyo trabajo terminó.
`PracticalGradingSweep` (el de `practical/T8`) suma las entregas cuyo `waiting_run_id` terminó y las que necesitan un
`CONTROL` que no se pudo encolar. La consulta de entregas en cola saltea las que esperan
una prueba sin terminar: si no, 100 esperando taparían a las demás.

### `practical`: publicar y verificar

- `PracticalContent.notReadyReason`, con el contenido bloqueado, mira la última `PUBLISH` de la versión vigente:
  `REFERENCE_NOT_RUN`, `REFERENCE_RUNNING`, `REFERENCE_NOT_PASSED`, `REFERENCE_FAILED`. **`challenges` no cambia**: ya
  responde `content-not-ready` con el motivo.
- La verificación suma `NO_REFERENCE_SOLUTION`, `TESTS_IN_MAIN` y `REFERENCE_SAME_AS_MAIN` (todos los archivos de la
  solución existen en `main` con el mismo identificador de Git; no baja contenido).

### API (`/api/v1/practical`)

| Endpoint | Acceso | Sale |
|---|---|---|
| `POST /challenges/{id}/content/reference-runs` | como el `PUT` del contenido | 202 `ReferenceRunResponse`; 200 con la que está en curso; 409 sin verificar; 429 `reference-busy` |
| `GET /challenges/{id}/content/reference-runs` | como el `GET` del contenido | 200, las últimas 20 |
| `GET /reference-runs/{id}/output` | igual | 200 `{stdout, stderr}`, de `GradingJobs.find` |
| `GET /challenges/{id}/submissions?view=TO_REVIEW\|ALL&page=` | `practical.submissions.read` + papel, o `manage-all` | 200, páginas de 50, de la más nueva a la más vieja |

- `ReferenceRunResponse`: `{id, purpose, status, current, reason, suites: [{suiteId, passedTests, totalTests, reason}],
  requestedBy, createdAt, finishedAt}`. `current`: si es de la versión vigente.
- `ContentResponse` suma `reference` (la última, o null). `SubmissionResponse` suma, **para el personal**,
  `gradeNotice: "ORIENTATIVE"`, `suiteChecks` y `reviewNotes`; **para el alumno**, solo `counted` en cada
  `suitePoints`. Son dos tipos distintos, no uno con campos vaciados: un campo nuevo no se le escapa al alumno.
- `counted` es falso si la suite trae `reason` o si no coincidió la cantidad.
- Al alumno, `reason` de una entrega `FAILED` por la solución le llega como `GRADING_UNAVAILABLE`.
- Sin permisos nuevos. `reference-busy` (429) se suma a `PracticalProblem`.

## Qué se toca

| Parte | Cambio | Tareas |
|---|---|---|
| `backend/**/grading` | `spi`, API del worker, `grading_job` | T1 |
| `backend/**/practical` | reglas, tabla, corrida, API, comparación, avisos | T2, T3, T7, T9 a T11 |
| `grader/` | armado, resultado, notas, enchufe | T4 a T6, T8 |
| `docs` | mapa, listas de `grading` y `practical` | T12 |

`challenges`, `economy` y los permisos no se tocan. Orden de entrega: con T1 a T3 y T7 la solución se prueba desde un
test, sin pantalla ni GitHub real. **El worker no se habilita en producción hasta T12.**

## Cómo se verifica

| Criterio | Verificación | Tarea |
|---|---|---|
| 1 a 3 | `ResultLimitsTest`, `WorkerApiIT` | T1 |
| 4 | `MonolithClientTest` contra un `HttpServer` | T5 |
| 5, 6 | `ProjectAssemblerTest`, `JavaCorridorTest`; en contenedor, `CorredorIT` | T4 |
| 7 | `JavaResultsTest` | T5 |
| 8 a 11 | `CodeNotesTest`, `RunnerTest`, `JavaResultsTest`; en contenedor, `CorredorIT` | T6 |
| 12, 13, 16 a 18 | `PruebaDeSolucionIT` (12 y 17, con hilos) | T7 |
| 14 | `ReferenceVerdictTest`, `PruebaDeSolucionIT` | T2, T7 |
| 15 | `ReferenceVerdictTest`; en contenedor, `CorredorIT` | T2, T5 |
| 19 a 23 | `PruebaDeSolucionApiIT`, `ContenidoIT` (22, con hilos) | T9 |
| 24 a 29, 32 | `CountCheckTest` (la tabla, fila por fila), `CompararEntregasIT` | T2, T10 |
| 30, 31 | `CompararEntregasIT` | T10 |
| 33 a 36 | `AvisosIT` | T11 |
| 37 | `CircuitoIT` y a mano con el worker real | T12 |
| 38 | `PruebaDeSolucionIT` | T7 |

## Riesgos

- **La trampa sigue siendo posible** (spec, "Lo que esto no garantiza"). Lo que se nota: nada. Por eso el aviso va
  siempre junto a la nota.
- **Si se compara mal, reprueba gente honesta.** La fila 7 es la única que quita puntos y exige una prueba reciente.
  Se nota en la lista "para mirar": muchas entregas distintas en un desafío son un problema de las pruebas.
- **Azar que dos corridas no ven.** Si varía poco seguido, las primeras entregas distintas pueden llevarse un 0 hasta
  que un control muestre la variación. El texto de la pantalla del contenido pide no usar azar, fecha ni código del
  alumno para armar los casos.
- **Cola más larga.** Una prueba para publicar son dos corridas. Con un solo worker, 5 docentes a la vez son 10
  corridas delante de los alumnos: hasta unos 10 minutos si cada una tarda uno.
- **La imagen cambia de identificador en cada construcción** (rama `tarea/grader-t7g`, su n.º 520). Dos workers con
  imágenes construidas por separado harían correr un control por cada una. Antes de sumar un segundo worker, la imagen
  se publica y se usa por su identificador.
- **Más entregas `FAILED`.** El alumno puede volver a entregar, hasta 5 por intento; si la solución está rota, no hay
  salida hasta que el docente arme otro desafío.

## Huecos

1. El docente no puede cambiar la nota (spec, pregunta 1).
2. Un alumno cuyo código no compila ve 0 y "no se contó", sin el motivo: `stderr` cita las pruebas y no se le muestra
   (n.º 485). Queda para la spec de la pantalla del práctico.
3. Que `main` sin tocar no apruebe solo: se podría correr con esta misma maquinaria. No se hace acá.
4. Dónde corre el worker en producción sigue sin decidir (`docs/specs/grading/plan.md`).
