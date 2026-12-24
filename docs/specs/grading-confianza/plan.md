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
- **Dos entregas** (`spec.md`). La segunda no cambia nada de lo que decide la primera.
- **El 0 necesita confirmación, el puntaje no.** Una cantidad igual alcanza. Una distinta espera a una prueba
  reciente de la solución: así la fecha, la imagen o una biblioteca no le cuestan puntos a nadie.
- **Toda espera termina, y provocar un `FAILED` no conviene.** Cada vuelta de una entrega gasta uno de sus 3 trabajos o
  termina. El alumno solo puede provocar `KILLED_AFTER_START`, y con eso no edita, no abre otro intento ni salva la vida.
- **(2.ª) Las notas del código salen del compilador**, dentro del contenedor, en un proceso aparte y antes de
  escribir `grader1 compiled`, o sea antes de que corra algo del alumno. No cambian ni la nota ni el resultado.

Se descartó:

| Alternativa | Por qué no |
|---|---|
| Comparar en el worker o en el corredor | La cantidad esperada quedaría al alcance del código del alumno, y `grading` tendría que conocer versiones |
| Que el backend arme el `tar` con la solución encima | Suma un armador de archivos al monolito; el worker ya tiene uno con sus límites |
| Poner 0 sin confirmar | La fecha o un cambio de imagen reprobarían a una cohorte entera |
| Creerle a un solo control desaprobado | Una carga pasajera dejaría sin nota a todos los que esperan |
| Poner 0 cuando muere el corredor | Lo puede causar la máquina, y ninguna confirmación lo descarta (n.º 617) |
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
| `ClaimResponse` | `contract: 2` | Va **solo si el pedido declaró 2 o más**, y es la versión del monolito, no el eco (§11 n.º 680). A un worker anterior la respuesta le llega como siempre. Uno nuevo que no lo ve manda el resultado viejo: el monolito anterior rechaza campos desconocidos |
| `ResultRequest` | `image` | Optativo. `sha256:` y 64 hexadecimales en minúscula: el identificador de la imagen que corrió, sin nombre ni registro |
| `ClaimRequest` | `contract: 2` | Optativo; sin él, 1. De 1 a 100: fuera de eso, 400 (§11 n.º 681). Un monolito anterior lo ignora |
| `ResultRequest.suites[]` | `reason` | Optativo, `[A-Z_]{1,100}` |

- `grading.min-worker-contract` (1 si no se configura): con 2, un worker que no lo manda recibe 204, y el monolito lo
  **avisa en el registro** (`WARN` con el `workerId` y las dos versiones): si no, el worker parece sano y la cola
  crece callada. **Desde T10 no se puede volver atrás el worker solo**: sin imagen no hay con qué comparar. Con esa
  propiedad en 2 (T12: 2 en `application.yml` y 1 en `application-test.yml`, porque los workers de los tests de `grading`
  no mandan `contract`), los trabajos esperan en la cola en vez de gastarse y terminar todos en `FAILED`.
- Volver atrás el **monolito** no es inocuo del todo: el resultado de un trabajo ya dado con `contract: 2` recibe 400 y
  el trabajo se repite cuando vence su lease. Conviene apagar antes el worker y esperar a que termine.
- **`REJECTED` con `KILLED_AFTER_START`**: con `contract: 2`, si el corredor salió después de `compiled` con una de las
  salidas que se midió que el alumno puede provocar y no se cobran (133, 137, 142, 143 y 152 a 192, n.º 484), el worker
  lo informa en vez de callar. **Es solo un motivo: sigue sin cobrarse.** Con cualquier otra salida, antes de `compiled`,
  o con un monolito anterior, no manda nada, como hoy.
- `image` sale del campo `Image` de la inspección **del contenedor**. Según el almacén de Docker ese valor puede ser otro
  para la misma imagen: el worker exige el de containerd, como la construcción de `java21-junit`, y no arranca con otro.
  Todos los workers usan la misma imagen. No está comprobado: lo mide T5.
- `reason` se valida **por su forma, no por una lista**: un código nuevo en el worker no puede hacer
  que el monolito rechace un resultado y se pierda una corrección. Quien los muestra traduce los que
  conoce; los otros, como "otro".
- Los campos entran al hash del resultado solo si vienen. Un resultado viejo repetido después de desplegar
  sigue dando 200.
- `grading.spi`: `SuiteResult` suma `reason`; `GradingJobView`, `image` (la hora de comienzo ya está:
  `startedAt`). Se conservan los constructores de hoy: los tests que ya existen no se tocan.
- Migración `grading`: `grading_job.image varchar(71)`, sin valor inicial.
  Expandir solamente.
- (2.ª) `ResultRequest.notes: [{code, file, line}]`, optativo, hasta 24, con `contract: 3` y
  `grading_job.notes jsonb`. `code` con forma `[A-Z_]{1,40}`; `file` de 1 a 255 bytes, sin caracteres de control;
  `line` de 1 a 1.000.000.

### Plan de corrida `java21-junit`

| `schema` | Forma | Quién lo arma |
|---|---|---|
| 1 | La de hoy, byte por byte | Las entregas |
| 2 | `{"schema":2,"stripComponents":1,"solution":"REFERENCE","suites":[…]}` | La prueba de la solución |

Con `schema` 2, `ProjectAssembler` copia `main`, le pone encima lo de `tests/reference/` (sin el prefijo; el mismo
nombre se reemplaza) y suma las pruebas. Mismos límites y las mismas reglas de rutas que hoy, contados después de
juntar. `REFERENCE_EMPTY` si no hay ningún `.java`. Un worker anterior responde `REJECTED` `PLAN_SCHEMA`: la prueba
queda `NOT_PASSED` con ese motivo, y no toca entregas.

### Motivos por suite, y protocolo del corredor

Los motivos no cambian el protocolo. (2.ª) Las notas sí:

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

Si se cortó el contenedor entero no hay suites en el resultado, ni motivos: vale el del trabajo.

Lo que el corredor sabe y no puede distinguir (una suite que murió por una señal) va como `BAD_REPORT`.

### Notas del código (`runner.CodeNotes`), segunda entrega

- **El tiempo sale de los 30 s de margen que ya existen** (20 de arranque y 10 de cierre, `docs/specs/grading/spec.md`,
  "Tiempo"); `ContainerRunner` y sus tests no se tocan. El análisis usa lo que quede del **arranque**: tiene que haber
  terminado 20 s después de empezar el corredor, con un tope propio que **sale de medir** (T6) y no pasa de 8 s. Si al
  llegar quedan menos de 2 s, no empieza. Los 10 de cierre no se usan nunca.
- Un proceso aparte, con su heap (se parte de `-Xmx128m`), que carga los `.java` **del alumno** con `JavacTask`,
  los analiza contra la consola y las clases ya compiladas, y recorre los árboles con `Trees`. Mira el elemento al
  que resuelve cada nombre (`Element`, con su clase dueña) y los literales. No corre procesadores de anotaciones
  (`-proc:none`) ni plugins (`--processor-path` vacío: si no, `javac` los busca en el classpath), ni carga clases
  del alumno.
- Con 256 MB, el mínimo del perfil, conviven el corredor (`-Xmx96m`), este proceso y `/work`. T6 mide que, si falta
  memoria, muera el análisis y no el corredor; si no se puede asegurar, con ese perfil no se analiza.
- Si muere, se pasa del tiempo o escribe algo fuera de forma: una nota `NOT_ANALYZED` sin archivo útil (`-`, línea 1)
  y sigue.
- Orden y topes fijos: por código, archivo y línea; 3 por código. Una ruta que no entra en 255 bytes o con
  caracteres fuera de los de `WorkspacePath` sale como `-`.
- Para la solución se calculan igual: `practical` resta las que coinciden en código y archivo.

### `practical`: prueba de la solución

```sql
practical_reference_run (@TenantId)
  id, challenge_id, purpose      -- PUBLISH | CONTROL
  status                         -- QUEUED | PASSED | NOT_PASSED | FAILED | SUPERSEDED
  main_sha, tests_sha, plan_hash -- la versión
  round, job_count, request_key  -- vuelta 1..3 (la 3 repite la primera), trabajo 1..3 de esa vuelta, clave del trabajo vigente
  next_job_at                    -- si falta encolar el trabajo vigente: desde cuándo
  run_key                        -- clave del trabajo cuya corrida está anotada: sin ella no hay veredicto (n.º 693)
  image, suite_counts jsonb      -- [{suiteId, totalTests}]
  suites jsonb, outcome, reason   -- (2.ª) notes jsonb
  requested_by                   -- null si la pidió el sistema
  created_at, run_started_at, run_finished_at, finished_at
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
- `CONTROL`: una vuelta si aprueba. Si no aprueba, la segunda a los 10 minutos, y vale esa. Es también la que corre si
  quien edita pide probar un práctico ya publicado.
- Una corrida que muere con `KILLED_AFTER_START` cuenta como falla de la máquina: otro trabajo, hasta 3 por vuelta.
- **Encolar puede esperar.** Si la cola está llena al empezar una vuelta o un reintento, la prueba sigue `QUEUED` con
  `next_job_at` y la encola `ReferenceRunSweep`. Vale igual para `PUBLISH` y `CONTROL`. Solo el pedido del docente
  responde 429.
- Cambiar el contenido o verificar otra versión pasa la `QUEUED` a `SUPERSEDED`. Su trabajo termina y no se mira.
- Cupos, dentro de la transacción del pedido y con el candado de la cola ya tomado por `GradingQueue.submit`: 10
  `requested_by` no nulos por hora y desafío; 5 pruebas sin terminar pedidas por personas en la organización, que son
  las `QUEUED` y las `SUPERSEDED` cuyo trabajo sigue en la cola o corriendo (la cola es una sola para toda la
  instalación). Deja de contar cuando el trabajo termina, falla o vence. El `CONTROL` del sistema no los gasta.

### `practical`: comparar

Columnas en `practical_submission`: `reference_run_id`, `waiting_run_id` y `suite_checks jsonb`
(`[{suiteId, totalTests, expectedTests, reason}]`, hasta 50, como las suites de un contenido, con un tope de 65.536
bytes en la base). Con `waiting_run_id`, la entrega sigue `QUEUED`. El
motivo de un `FAILED` va en la columna `reason`, que ya existe: hoy `Submission.fail(now)` la deja vacía, y T10 le suma
`fail(reason, now)`.

`CountCheck` es una función pura. Entran el resultado de la entrega (con su comienzo y su fin: `startedAt` y
`finishedAt` de `GradingJobView`, que pone el servidor), de cada prueba su comienzo y su fin (`run_started_at` y
`run_finished_at`), cuántos trabajos le quedan, el plan, las pruebas
`PASSED` de la misma versión e imagen, y **la que esperó**, si esperó una, con la imagen que sea; sale una decisión.
Se evalúa en este orden:

| # | Situación | Decisión |
|---|---|---|
| 0 | `REJECTED` con `KILLED_AFTER_START` | Como `INFRA_FAILED`: otro trabajo, hasta 3. Si el último es este, `FAILED` con ese motivo; si es de la máquina, `FAILED` con `GRADER_FAILED`. Nunca 0 |
| 1 | No terminó `COMPLETED`, o no suma nada | Nota de siempre |
| 2 | El resultado no trae imagen | Como `INFRA_FAILED`: otro trabajo, hasta 3 |
| 3 | Coincide, en todas las suites que sumarían, con la `PASSED` más cercana en el tiempo **o** con la **reciente** más cercana (una de las dos entera; §11 n.º 685) | Nota de siempre |
| 3b | La entrega empezó un día (UTC) y terminó otro | Correr de nuevo **la entrega**, como en la fila 8, sin pedir control; sin trabajos, `FAILED` con `DAY_CHANGED_WHILE_RUNNING` |
| 4 | Hay una `PASSED` reciente y una suite que difiere también varía entre las `PASSED` **del mismo día** | `FAILED` con `UNSTABLE_TEST_COUNT` |
| 5 | La que esperó terminó `NOT_PASSED` (dos vueltas) / `FAILED` | `FAILED` con `REFERENCE_NOT_PASSING` / `REFERENCE_NOT_AVAILABLE` |
| 6 | Hay una `PASSED` reciente y difiere de la reciente más cercana, que da la cantidad esperada que se guarda y se muestra | 0 en esas suites; nota con el resto |
| 7 | No esperó ninguna, o la que esperó es `PASSED`, de la misma imagen, y es del mismo día pero no es reciente (§11 n.º 686) o cruzó las 00:00 (n.º 690) | Esperar (otro) `CONTROL` |
| 8 | La que esperó es `PASSED` con otra imagen u otro día | Correr de nuevo **la entrega**, con el trabajo siguiente, **y vaciar `waiting_run_id`**; sin trabajos, `FAILED` con `REFERENCE_NOT_COMPARABLE` |

- **Una corrida tiene día solo si empezó y terminó en el mismo** (§11 n.º 690). Una `PASSED` que lo cruza se saca antes de
  las filas 3 a 6. Una entrega que lo cruza no tiene `PASSED` de su día ni reciente: solo puede coincidir (fila 3) o
  correrse de nuevo (3b), así que no llega al 0, ni a `UNSTABLE_TEST_COUNT`, ni a esperar.
- La 3b termina: cada repetición gasta un trabajo, con la clave siguiente `att:…:j<k>` (otro prefijo que la vuelta 3 de
  una prueba, `ref:…:r3`: no chocan). Un control que cruza hace esperar otro, que empieza el día siguiente y ya no
  cruza salvo que dure un día (si el que cruzó venía del día de la entrega, ese siguiente ya es de otro día y lleva a la
  fila 8: la entrega se repite igual y el control de más es solo demora); no hay un tope numérico de controles: hay uno solo a la vez por desafío.
- Supone los relojes en hora: el día lo da la hora del servidor, no la del contenedor. El fin incluye lo que tarda en
  llegar el resultado; eso solo puede costar una corrida de más.
- Vaciar `waiting_run_id` en la fila 8 hace que la nueva corrida se evalúe desde el principio: si empezó a más de 60
  minutos de ese control, cae en la 7 y pide otro. Termina igual: cada vuelta gasta un trabajo.
- En la fila 7 con una esperada vieja no se gasta un trabajo: el resultado de la entrega sirve y falta un control. Termina:
  la esperada terminó después de que terminó el trabajo de la entrega, así que el control siguiente empieza después de la
  entrega y es reciente, o cae en la 8 (otro día u otra imagen).
- La fila 0 toma también `INFRA_FAILED`; la fila 2 sin trabajos es `FAILED` con `GRADER_FAILED`; si dos `PASSED` están a la
  misma distancia, alcanza con que coincida una entera (§11 n.º 687).
- La hora de una `PASSED` es la del comienzo del trabajo que dio las cantidades (§11 n.º 688), y su fin, el de ese mismo
  trabajo (no el `finished_at` de la prueba, que el barrido puede poner más tarde).
- "Reciente": misma imagen, mismo día y empezada hasta 60 minutos antes que la entrega, o después. Haberla esperado no
  alcanza. El día, en la hora del contenedor (UTC: el worker no le pasa zona; lo comprueba T10).
- La fila 4 es la versión más chica que evita un 0 injusto por azar: solo el mismo día y la misma imagen. Un cambio por
  la fecha no la dispara. El alumno no puede provocar esa variación.
- Un control `NOT_PASSED` o `FAILED` vale **solo para las que lo esperaban**. Una que llega después pide otro; entre
  el fin de uno y el siguiente automático pasan 10 minutos (`next_job_at`), así una solución rota no llena la cola.
- Un cambio de imagen hace correr la entrega a lo sumo dos veces más. Con workers de imágenes distintas puede terminar
  en `FAILED`: por eso la regla de una sola imagen.
- Repetir un trabajo de la entrega usa el mismo camino que `INFRA_FAILED` en `practical/T8`, con sus 3 trabajos.
- La nota se pone una sola vez, con la entrega bloqueada; `Submission.grade` ya no admite una segunda.

**Orden de bloqueos:** contenido, prueba de la solución, entrega, cola. El oyente de una entrega bloquea ahora el
contenido antes que la entrega. Entregar (resultado, intento, espacio, entrega, cola) y publicar (desafío, contenido)
no lo invierten: ninguno pide el contenido después de una entrega. `AttemptCompletion` sigue en otra transacción,
sin nada bloqueado.

**Los barridos**, cada minuto. `ReferenceRunSweep` (nuevo) toma las pruebas `QUEUED` cuyo trabajo terminó y encola las
que tienen `next_job_at` vencido. `PracticalGradingSweep` (el de `practical/T8`) suma las entregas cuyo `waiting_run_id`
terminó. La consulta de entregas en cola saltea las que esperan una prueba sin terminar: si no, 100 esperando taparían
a las demás.

### `practical`: publicar y verificar

- `PracticalContent.notReadyReason`, con el contenido bloqueado, mira la última `PUBLISH` de la versión vigente:
  `REFERENCE_NOT_RUN`, `REFERENCE_RUNNING`, `REFERENCE_NOT_PASSED`, `REFERENCE_FAILED`. **`challenges` no cambia**: ya
  responde `content-not-ready` con el motivo.
- La verificación suma `NO_REFERENCE_SOLUTION` y `TESTS_IN_MAIN`. (2.ª) `REFERENCE_SAME_AS_MAIN` (todos los archivos de la
  solución existen en `main` con el mismo identificador de Git; no baja contenido).

### `practical`: destrabar un intento

- **Repetir**, y nada más: crea otra entrega del mismo commit y guarda quién la pidió.
- Bloquea **el espacio** (`practical_workspace`), el mismo que bloquea `startGrading`, y bajo ese bloqueo lee todas las
  entregas del intento: la más nueva **por `created_at`** tiene que ser `FAILED`, y ninguna estar en cola o con nota.
  `startGrading` pasa a mirar también la más nueva por hora. Orden: espacio, entrega, cola, como entregar.
- **Lo primero, con el espacio ya bloqueado, es mirar el intento** en `challenges.spi.AttemptDirectory`: si no está en
  corrección, 409. En esa transacción no se lo lee antes: la segunda lectura podría traer lo viejo. Ordena la repetición
  con quien cierra el intento con el espacio bloqueado, como la nota del docente (`challenges-notas`, T9).
- **Dos muertes seguidas:** si las dos más nuevas por `created_at` son `FAILED` con `KILLED_AFTER_START`, sin importar
  quién las pidió, `startGrading` contesta `PENDING` sin crear otra. No cambia `challenges`: es lo que ya hace cuando la
  corrección no terminó. No frena al docente.
- El alumno usa los números 1 a 5 y el personal, 6 a 9: `RequestKey` lee un solo dígito, así no cambia su forma, solo
  su tope y el `CHECK`. `startGrading` sigue frenando al alumno en 5.
- **Alumno retirado:** no crea entrega ni mira el tope. Confirma lo suyo y, sin bloqueos, llama a
  `AttemptCompletion.complete`, que antes de pedir la nota cancela el intento de quien no cursa y libera la vida
  (`AttemptCloser.complete`). No cambia `challenges`. Si falla y el alumno volvió a cursar en el medio, es 409: `complete`
  pidió una nota que no existe y su transacción se deshizo entera.
- Poner una nota a mano queda para `challenges-notas`.

### `challenges`: el aviso (T13)

- `ResultResponse` y `AttemptResponse` suman `gradeNotice`: `"ORIENTATIVE"` o ausente. Lo decide **un solo punto**,
  `GradeNotice.of(kind, score, staff)`: personal, `PRACTICAL` y con nota. Al alumno no le llega el campo, ni nulo.
- Nada más cambia en `challenges`: ni la nota, ni el cierre, ni su `spi`, ni la base.
- `challenges-notas` lo usa en la planilla, en la respuesta de corregir y en las revisiones, y le suma "la nota vigente
  no la puso el docente". Se le avisa a esa spec; la que se mergee segunda lo resuelve.

### API (`/api/v1/practical`)

| Endpoint | Acceso | Sale |
|---|---|---|
| `POST /challenges/{id}/content/reference-runs` | como el `PUT` del contenido | 202 `ReferenceRunResponse`; 200 con la que está en curso; 409 sin verificar; 429 `reference-busy` |
| `GET /challenges/{id}/content/reference-runs` | como el `GET` del contenido | 200, las últimas 20 |
| `GET /reference-runs/{id}/output` | igual | 200 `{stdout, stderr}`, de `GradingJobs.find` |
| `POST /attempts/{attemptId}/retry` | como el `PUT` del contenido | 202 `SubmissionResponse` de la nueva; 204 si el alumno no cursa y se canceló; 409 |
| (2.ª) `GET /challenges/{id}/submissions?view=TO_REVIEW\|ALL&page=` | `practical.submissions.read` + papel, o `manage-all` | 200, páginas de 50, de la más nueva a la más vieja |

- `ReferenceRunResponse`: `{id, purpose, status, current, reason, suites: [{suiteId, passedTests, totalTests, reason}],
  requestedBy, createdAt, finishedAt}`. `current`: si es de la versión vigente.
- `ContentResponse` suma `reference` (la última, o null). `SubmissionResponse` suma, **para el personal**,
  `gradeNotice: "ORIENTATIVE"`, `suiteChecks` y, en la segunda entrega, `reviewNotes`; **para el alumno**, solo
  `counted` en cada `suitePoints`. Son dos tipos distintos, no uno con campos vaciados: un campo nuevo no se le escapa
  al alumno.
- `counted` es falso si la suite trae `reason` o si no coincidió la cantidad.
- Al alumno, el `reason` de cualquier entrega `FAILED` le llega como `GRADING_UNAVAILABLE`.
- Sin permisos nuevos. `reference-busy` (429) se suma a `PracticalProblem`.

## Qué se toca

| Parte | Cambio | Tareas |
|---|---|---|
| `backend/**/grading` | `spi`, API del worker, `grading_job` | T1 |
| `backend/**/practical` | reglas, tabla, corrida, API, comparación, avisos, destrabar | T2, T3, T7, T9 a T11, T14 |
| `backend/**/challenges` | solo `gradeNotice` en dos respuestas | T13 |
| `grader/` | armado, resultado, enchufe | T4, T5, T8 |
| Segunda entrega | notas del código, lista "para mirar", `REFERENCE_SAME_AS_MAIN` | T6, T15 a T17 |
| `docs` | mapa, listas de `grading` y `practical` | T12 |

`economy`, `reporting` y los permisos no se tocan. Orden de entrega: con T1 a T3 y T7 la solución se prueba desde un
test, sin pantalla ni GitHub real. **El worker no se habilita en producción hasta T12.**

## Cómo se verifica

| Criterio | Verificación | Tarea |
|---|---|---|
| 1 a 3 | `ResultLimitsTest`, `WorkerApiIT` | T1 |
| 4 | `WorkerApiIT` (contrato mínimo); `MonolithClientTest` contra un `HttpServer` | T1, T5 |
| 5, 6 | `ProjectAssemblerTest`, `JavaCorridorTest`; en contenedor, `CorredorIT` | T4 |
| 7 | `JavaResultsTest` | T5 |
| 8 a 11 (2.ª) | `CodeNotesTest`, `RunnerTest`, `JavaResultsTest`; en contenedor, `CorredorIT` | T6 |
| 12, 13, 16 a 18 | `PruebaDeSolucionIT` (12 y 17, con hilos) | T7 |
| 14 | `ReferenceVerdictTest`, `PruebaDeSolucionIT` | T2, T7 |
| 15 | `ReferenceVerdictTest`; en contenedor, `CorredorIT` | T2, T5 |
| 19 a 23 | `PruebaDeSolucionApiIT`, `ContenidoIT` (22, con hilos) | T9 |
| 24 a 29, 32, 39 a 41, 46 a 49 | `CountCheckTest` (la tabla, fila por fila), `CompararEntregasIT`; el 41, también `JavaResultsTest` | T2, T5, T10 |
| 30, 31 | `CompararEntregasIT` | T10 |
| 33, 34 | `AvisosIT` | T11 |
| 35 (2.ª) | `ParaMirarIT` | T16 |
| 36 | `AvisosIT` y, en `challenges`, `AvisoOrientativoIT` | T11, T13 |
| 42 a 45 | `DestrabarIntentoIT` (con hilos: 42, dos docentes y docente contra alumno; 45, repetir contra quien cierra) | T14 |
| 37 | `CircuitoIT` y a mano con el worker real | T12 |
| 38 | `PruebaDeSolucionIT` | T7 |

## Riesgos

- **La trampa sigue siendo posible** (spec, "Lo que esto no garantiza"). Lo que se nota: nada. Por eso el aviso va
  siempre junto a la nota.
- **Si se compara mal, reprueba gente honesta.** La fila 6 es la única que quita puntos y exige una prueba reciente.
  Muchas entregas distintas en un desafío son un problema de las pruebas.
- **Un 0 injusto que sigue siendo posible: los casos salen del código del alumno.** Si la prueba le pide la lista de
  casos a una clase que el alumno escribe, una solución honesta puede dar otra cantidad. Publicar no lo ve y el control
  lo confirma. Solo lo frena el texto de ayuda; el docente lo ve por el motivo de la suite.
- **Azar que las corridas no ven.** Si las pruebas aprobadas de ese día dieron todas lo mismo, una entrega honesta que
  salió distinta puede llevarse un 0. El texto de la pantalla del contenido pide no usar azar, fecha ni código del
  alumno para armar los casos.
- **Cola más larga.** Una prueba para publicar son dos corridas. Las vueltas van una detrás de
  otra: con 5 docentes a la vez hay a lo sumo 5 corridas suyas en la cola.
- **La imagen cambia de identificador en cada construcción** (rama `tarea/grader-t7g`, su n.º 520). Dos workers con
  imágenes construidas por separado harían correr un control por cada una. Antes de sumar un segundo worker, la imagen
  se publica y se usa por su identificador.
- **Más entregas `FAILED`.** El alumno puede volver a entregar, hasta 5 por intento (menos si
  muere el corredor dos veces seguidas), y el docente repetir, hasta 4. Si la
  solución está rota para siempre, queda la salida de "Si se agotan las repeticiones" (`spec.md`).
- **Un 0 por la máquina que ya existía.** Un `TIMEOUT` por carga da 0 en el primer trabajo, sin confirmar, y lo mismo
  puede pasar si se agota la memoria de la máquina y Docker lo cuenta como del contenedor (no comprobado). Este diseño
  no lo empeora. Al habilitar el worker, los límites de los trabajos simultáneos, sumados, tienen que entrar en la
  memoria real.

## Huecos

1. El docente no puede cambiar la nota hasta que exista `challenges-notas` (spec, pregunta 1).
2. Un alumno cuyo código no compila ve 0 y "no se contó", sin el motivo: `stderr` cita las pruebas y no se le muestra
   (n.º 485). Queda para la spec de la pantalla del práctico.
3. Que `main` sin tocar no apruebe solo: se podría correr con esta misma maquinaria. No se hace acá.
4. Dónde corre el worker en producción sigue sin decidir (`docs/specs/grading/plan.md`).
