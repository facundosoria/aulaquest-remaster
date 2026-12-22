# Tareas: desafíos prácticos con repositorio Git y corrección automática

Identificador para el gate: `practical/T<n>`. T2, T3 y T4 no dependen entre sí y pueden ir en
paralelo. T1 toca `challenges` y no va en paralelo con `roadmap/T4` ni `roadmap/T7` (que también
cambian `challenges`); **no empieza sin que quien lleva `challenges` acepte el cambio** (`plan.md`, huecos
n.º 1). T5 a T9 van de a una: comparten `practical/application` y `practical/api`. T8 espera además a
`grading/T4` (cola y `spi`) y a `grading/T5` (API del worker, para que el test haga de worker).

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`). Si una tarea necesita tocar algo fuera de "Puede tocar", avisa antes de hacerlo
(`fuera-de-alcance`). Ningún test llama a GitHub de verdad: todos van contra `FakeGitHub` o el
`HttpServer` de su test.

## T1 — Corrección asíncrona en `challenges`

- **Depende de:** `challenges` cerrado; la aceptación del cambio por quien lleva `challenges`; no en
  paralelo con `roadmap/T4` ni `roadmap/T7`
- **Puede tocar:** `backend/**/challenges/spi` (`ChallengeKind`, `GradingStart`,
  `ChallengeContent`, `AttemptCompletion`, `AttemptView`, `package-info`),
  `backend/**/challenges/application` (`AttemptCloser`, `AttemptLocks`, la tarea de vencimiento, la
  implementación de `AttemptCompletion`), `challenges/api` (solo `gradingPending` en
  `AttemptResponse`), `db/migration/challenges` (una migración nueva), el contenido de prueba de
  `ChallengesTestBeans` (tests de `challenges`), tests de `challenges`
- **No puede tocar:** `practical`, `theoretical`, `grading`, el resto de `challenges`
- **Qué hacer:** "Cambios en `challenges`" del plan, con su `package-info` (en qué transacción corre
  `startGrading`, que `complete` abre la suya, el orden de bloqueos). `PRACTICAL` se acepta al crear un
  desafío con la misma configuración que `THEORETICAL`. El contenido de prueba suma uno de tipo
  `PRACTICAL`, programable como el teórico (lo usa `ai/T6`).
- **Listo cuando:** criterio 33 + todos los tests de `challenges` y `theoretical` siguen verdes + gate
  en verde con el backend completo.
- **Evidencia:** nombres de los tests nuevos (`IntentosIT`: entregar con el contenido de prueba en
  `PENDING` deja el intento abierto con `gradingPending`; `complete` lo cierra con la nota y las
  recompensas; `complete` dos veces deja un asiento; `lockOpen` en corrección da `attempt-closed`;
  `VencimientoIT`: la tarea no toma un intento en corrección). Roturas a propósito: que la tarea de
  vencimiento tome intentos en corrección (falla `VencimientoIT`) y que `complete` no mire si ya cerró
  (dos asientos en `EconomyInvariants`).
- **Aceptación del cambio (2026-12-21):** el dueño aceptó el cambio en `challenges` de `plan.md`, "Cambios en
  `challenges`": la condición "no empieza sin que quien lleva `challenges` acepte" está cumplida.
- **`fuera-de-alcance` autorizado antes de tocar (2026-12-21, por la coordinación, a pedido de la tarea):**
  `challenges/domain/Attempt.java` (las dos columnas de la corrección y sus métodos) y
  `challenges/application/AttemptDetails.java` (el componente `gradingPending`). Por qué: el plan exige anotar
  `grading_requested_at` y `grading_requested_by` en el intento, la única entity de `challenges_attempt` vive en
  `challenges/domain`, y T1 decía "No puede tocar: el resto de `challenges`". La tarea frenó sin escribir código,
  pidió los dos archivos y empezó con la autorización. Nada más fuera de "Puede tocar".
- **Confirmado por la coordinación (2026-12-22):** también estaban autorizadas la consulta en
  `challenges/domain/port/Attempts.java` y la clase anidada `DesafiosIT.Contenido`.
- **Ampliación para corregir la revisión (2026-12-22, coordinación):** `challenges/application/AttemptService.java`
  (solo que abrir no falle con el intento vencido en corrección), `docs/mapa-funcionalidades/intentos.md` y
  `desafios.md`, `docs/specs/challenges/plan.md` (solo para que digan lo que el código hace), y las filas de
  `docs/remaster/PLAN.md` §11 y `docs/fallos.md`.

### T1: lo que se hizo (2026-12-21)

- **`challenges.spi`:** `ChallengeKind.PRACTICAL`; `GradingStart` (`READY`, `PENDING`);
  `ChallengeContent.startGrading(attemptId, by)` con `default READY`; `AttemptCompletion.complete(attemptId)`;
  `AttemptView.gradingPending`; el javadoc de `AttemptLocks.lockOpen` (también `attempt-closed` en corrección) y el
  `package-info` ("Corrección asíncrona": en qué transacción corre `startGrading`, que `complete` abre la suya y el
  orden de bloqueos).
- **`challenges/application`:** `AttemptCloser.close` pregunta `startGrading` después de ver que el alumno cursa;
  `PENDING` anota el pedido y deja el intento `OPEN`; `AttemptCloser.complete` cierra uno en corrección sin volver a
  preguntar. `AttemptCompletionService` (nuevo) implementa `AttemptCompletion` con `REQUIRES_NEW`.
  `AttemptsSpiService.lockOpen` responde `attempt-closed` en corrección. `AttemptExpirySweep` no cuenta como
  cerrado al que quedó en corrección.
- **Los dos archivos autorizados:** `Attempt` (las columnas `grading_requested_at` y `grading_requested_by`,
  `requestGrading`, `isGradingPending`, `gradingRequestedBy`; `grade` y `cancel` las vacían y exigen el `closedBy`
  anotado; `isExpiredAt` da falso en corrección) y `AttemptDetails.gradingPending`.
- **`domain/port/Attempts`** (`AGENTS.md` n.º 2 y la autorización): la consulta de solo lectura de la tarea,
  `findExpiredIds`, suma la condición "sin corrección pedida". Es la misma consulta con una condición más, no una
  nueva: así no queda una sin uso.
- **`challenges/api`:** `AttemptResponse.gradingPending`.
- **Migración `V202612212331__challenges_correccion_asincrona.sql`:** las dos columnas y el `CHECK` (las dos juntas,
  solo con `OPEN`, y `STUDENT` o `EXPIRY`); además amplía `challenges_challenge_kind_check` a `PRACTICAL` (ver
  "Diferencias").
- **Tests:** `ContenidoPractico` (nuevo, `@Primary`, en `ChallengesTestBeans`) y `DesafiosIT.Contenido` con
  `startGrading` programable (`notaPendiente`, `notaLista`, `arranques`); ningún método de test de `DesafiosIT`
  cambió. `Correccion` (ayudante), `EnCorreccionIT` y `EnCorreccionConcurrenteIT` nuevos; casos nuevos en
  `IntentosIT`, `VencimientoIT` y `AttemptTest` (sus constructores suman lo que inyectan; los tests que ya
  existían no cambiaron).

**Qué fila bloquea cada método que escribe**

| Método | Bloquea, en orden | Hora y decisión |
|---|---|---|
| `AttemptService.submit` → `AttemptCloser.close` | resultado, intento (releídos), lo del contenido en `startGrading` y `grade`, cuenta de `economy` | Después de los dos bloqueos; en corrección o no, y con qué `closedBy`, se decide con el intento releído |
| `AttemptService.open` (vencido en la apertura) → `AttemptCloser.close` | desafío para compartir, resultado, intento (releído), lo del contenido, cuenta | Después de los bloqueos; si queda en corrección devuelve ese mismo y no crea otro |
| `AttemptCompletionService.complete` → `AttemptCloser.complete` | resultado, intento (releídos), lo del contenido en `grade`, cuenta de `economy`; transacción propia | Después de los dos bloqueos; un intento ya cerrado no se toca |
| `AttemptExpirySweep.closeOne` → `AttemptCloser.close` | resultado, intento (releídos), contenido, cuenta | La más tardía entre la pasada y la de después de los bloqueos; en corrección no lo toma |
| `AttemptsSpiService.lockOpen` | intento (releído) | Con el intento releído: cerrado, en corrección o vencido es `attempt-closed` |

**Criterios y decisiones, con su test y su rotura** (todas las roturas se hicieron, se vio fallar el test y se
deshicieron; salidas en `rotura-A.log` a `rotura-D.log` de la carpeta temporal de la tarea)

| Qué | Test | Rotura a propósito | Estado |
|---|---|---|---|
| Criterio 33: un teórico se corrige en el momento (`startGrading` por defecto) | Los tests de `challenges` y `theoretical` que ya existían, sin cambios (147 de integración y 281 unitarios y de arquitectura en verde con `-Dmodulo=challenges`) | El `default` contesta `PENDING`: fallan `theoretical.CorreccionIT.las_seis_preguntas_dan_45` y `.todo_mal_con_penalidad_da_0` | comprobado |
| Criterio 33: `lockOpen` de un intento en corrección es `attempt-closed`, antes y después de su hora | `IntentosIT.lockOpen_de_un_intento_en_correccion_da_attempt_closed_antes_y_despues_de_su_hora` | `lockOpen` sin mirar `isGradingPending`: falla | comprobado |
| Criterio 33: la tarea de vencimiento no toma un intento en corrección (ni el primer acceso, ni abrir) | `VencimientoIT.la_tarea_y_el_primer_acceso_no_toman_un_intento_en_correccion`; `AttemptTest.en_correccion_sigue_abierto_no_vence_y_lo_cierra_quien_quedo_anotado` | `isExpiredAt` sin la condición: fallan los dos y `EnCorreccionConcurrenteIT.la_tarea_que_esperaba_…` | comprobado |
| La página de 100 de la tarea no se llena con intentos en corrección | `VencimientoIT.cien_intentos_en_correccion_no_le_sacan_el_lugar_en_la_pasada_a_un_vencido` | La consulta sin "sin corrección pedida": falla | comprobado |
| `PENDING` deja el intento `OPEN` con `gradingPending` y no liquida nada; `PRACTICAL` se crea y publica como `THEORETICAL` | `IntentosIT.entregar_con_la_nota_pendiente_deja_el_intento_abierto_en_correccion` | `AttemptResponse` con `gradingPending` fijo en falso; `AttemptView` con falso; la migración sin ampliar el `CHECK` del tipo (crear da 409): falla con cada una | comprobado |
| `complete` cierra con la nota, las recompensas y el `closedBy` anotado, aunque haya pasado su hora, y no vuelve a llamar a `startGrading` | `IntentosIT.complete_cierra_el_intento_en_correccion_con_la_nota_y_las_recompensas` | `complete` pasando por `close` (pregunta de nuevo y el contenido sigue `PENDING`): fallan `IntentosIT.complete_dos_veces_…`, `VencimientoIT.un_vencido_sin_la_nota_…` y tres más | comprobado |
| `complete` dos veces liquida una vez | `IntentosIT.complete_dos_veces_deja_un_solo_asiento` | `complete` sin mirar si ya cerró: el segundo lanza `IllegalStateException` y fallan este y otros cuatro. No llega a haber dos asientos: `Attempt.grade` y `ChallengeStakes.settle` también lo frenan | comprobado |
| Dos `complete` a la vez: una nota pedida, un asiento de vida, un evento, y la hora de después del bloqueo | `EnCorreccionConcurrenteIT.dos_avisos_a_la_vez_liquidan_una_sola_vez` (hilos y transacciones reales) | La hora tomada antes de los bloqueos: falla | comprobado |
| `complete` y otra entrega a la vez: un asiento de monedas | `EnCorreccionConcurrenteIT.el_aviso_y_otra_entrega_a_la_vez_pagan_una_sola_vez` | La de "sin mirar si ya cerró" | comprobado |
| La tarea que ya había elegido un intento y esperaba el resultado no lo toma si entró en corrección | `EnCorreccionConcurrenteIT.la_tarea_que_esperaba_un_intento_que_entro_en_correccion_no_lo_toma` | La de `isExpiredAt` | comprobado |
| Otra entrega con la nota todavía pendiente: pregunta de nuevo, con el `closedBy` anotado, y no cambia nada | `EnCorreccionIT.otra_entrega_con_la_nota_pendiente_pregunta_de_nuevo_y_no_cambia_nada` | — (la del `closedBy` la atrapa el test de abajo) | comprobado |
| Otra entrega con la nota lista: se cierra ahí con el `closedBy` anotado (`EXPIRY` aunque entregue el alumno); el aviso posterior no liquida | `EnCorreccionIT.otra_entrega_con_la_nota_lista_lo_cierra_con_el_closedBy_anotado` | `close` usando el `closedBy` de esta entrega: 500 y falla | comprobado |
| Un vencido sin la nota queda en corrección por `EXPIRY`, la pasada siguiente no lo retoma y se cierra por `EXPIRY` | `VencimientoIT.un_vencido_sin_la_nota_queda_en_correccion_y_se_cierra_por_EXPIRY_cuando_llega` | La de `complete` pasando por `close` | comprobado |
| Alumno retirado en corrección: `complete` cancela y libera la vida; otro `complete` sobre el cancelado no hace nada y no lanza | `EnCorreccionIT.el_aviso_de_un_retirado_lo_cancela_y_libera_la_vida_y_otro_aviso_no_hace_nada` | `complete` sin mirar si cursa: `account-closed` y falla | comprobado |
| Un intento `RECOVERY` en corrección devuelve la vida al llegar la nota, una vez | `EnCorreccionIT.un_intento_de_recuperacion_en_correccion_devuelve_la_vida_al_llegar_la_nota` | La de `complete` pasando por `close` | comprobado |
| Un intento en corrección frena el archivo del desafío y de la cohorte | `EnCorreccionIT.un_intento_en_correccion_frena_el_archivo_del_desafio_y_de_la_cohorte` | — (no hay código nuevo: sigue `OPEN`) | comprobado |
| Un aviso sin corrección pedida, de un intento que no existe o de otra organización es `IllegalStateException` y no toca nada | `EnCorreccionIT.un_aviso_sin_correccion_pedida_o_de_otra_organizacion_es_un_error_y_no_toca_nada` | — | comprobado |
| Abrir con el intento vencido mientras esperaba el bloqueo y la nota pendiente: 200 con el mismo, en corrección (corrección de la revisión) | `EnCorreccionConcurrenteIT.abrir_mientras_vence_con_la_nota_pendiente_devuelve_el_mismo_en_correccion` | `AttemptService` como estaba en `a3291760`: 409 `conflict` y falla | comprobado |
| `complete` abre su propia transacción | `IntentosIT.complete_dos_veces_deja_un_solo_asiento` (el primer aviso va en una transacción que se deshace) | `REQUIRED` en vez de `REQUIRES_NEW`: falla | comprobado |
| El `CHECK` de las dos columnas | `EnCorreccionIT.la_base_rechaza_una_correccion_a_medias_desconocida_o_en_un_cerrado` | El `CHECK` anulado (`CHECK (true)`): falla | comprobado |
| La tarea no cuenta como cerrado al que quedó en corrección | `VencimientoIT.un_vencido_sin_la_nota_…` (pasada puesta en el año 2000, para que el conteo sea solo suyo) | `closeOne` devolviendo verdadero: falla | comprobado |
| Retiro en medio de `complete`: `account-closed`, sigue en corrección y el reintento lo cancela | `EnCorreccionIT.el_retiro_en_medio_del_aviso_lo_deshace_y_el_reintento_cancela` | `complete` sin mirar si cursa: el reintento vuelve a dar `account-closed` y falla | comprobado |
| La app arranca sobre la base vacía y lo que ya existía sigue igual por HTTP | Con `curl` contra la app en `local` (puerto 8084, PostgreSQL propio en 5444): abrir 201 y otra vez 200, responder, entregar (`GRADED`, 50, `gradingPending: false`), entregar otra vez igual, responder cerrado 409 `attempt-closed`, saldo 50.00; crear `PRACTICAL` 201 y publicarlo 409 `content-not-ready` (`NO_CONTENT_MODULE`: todavía no hay módulo) | — | comprobado |
| Gate en verde con el backend completo | `git gate --agente=fable-5.2-alto --tarea=practical/T1`, y `./mvnw clean verify` del backend entero | — | no pude comprobar al commitear: en cuatro corridas todos los pasos dieron `ok` (los tests de `challenges`, `theoretical`, `roadmap`, `notifications` y los de arquitectura, en verde) y el gate quedó rojo solo por el límite de tiempo: el paso `backend challenges` tardó 129, 145, 164 y 113 s (el gate entero, 138, 154, 171 y 121 s) y el límite es 120 s, con otros Maven corriendo en la máquina. En `develop` (`bb24b469`) el mismo `clean verify -Dmodulo=challenges` tardó 112 s solo de Maven, medido igual; los 16 tests de integración nuevos suman unos 6 s. El backend entero, a mano: 1150 unitarios y de arquitectura y 669 de integración (uno salteado, el de medición de `grading`), `BUILD SUCCESS`. El resultado del gate sobre el commit final, y el recibo si lo hay, van en el informe y en el pull request. |

**Decisiones (para `PLAN.md` §11; las pasa la coordinación)**

1. `complete` no llama a `startGrading`: va directo a `grade`, y nunca arranca una corrección.
2. Otra entrega de un intento en corrección vuelve a llamar a `startGrading`, con el `closedBy` anotado; si contesta
   `READY`, se cierra ahí. Es la salida de una entrega fallida de `practical` sin esperar a `practical-recorreccion`.
3. `closed_at` es la hora de después de los bloqueos del cierre, no la de la entrega; las dos columnas se vacían al
   cerrar (el `CHECK` del plan) y la hora de la entrega queda en el contenido.
4. `complete` bloquea como la entrega (resultado, intento, contenido, cuenta) en transacción propia y relee: el
   segundo encuentra el intento cerrado. Quien llama no puede tener bloqueada ninguna de esas filas.
5. Un alumno retirado en corrección queda cancelado con la vida liberada, con el `closedBy` anotado.
6. La tarea de vencimiento excluye los intentos en corrección en la consulta y otra vez con el intento bloqueado.
7. Un intento en corrección no está vencido (`Attempt.isExpiredAt` da falso): abrir devuelve ese mismo intento
   (200) y el primer acceso no lo cierra. También cuando vence mientras la apertura espera sus bloqueos:
   `AttemptService.openLocked` no sigue a crear otro si el que cerró quedó en corrección.
8. `complete` de un intento que no existe en la organización del hilo, o abierto sin corrección pedida, es
   `IllegalStateException`. Si `economy` responde `account-closed` (retiro justo en el medio), `complete` se
   deshace y el intento sigue en corrección: quien llama reintenta y la vez siguiente lo cancela. Es el riesgo que
   `challenges/plan.md` ya aceptaba para la entrega; lo prueba
   `EnCorreccionIT.el_retiro_en_medio_del_aviso_…`, retirando desde `grade` del contenido de prueba.
9. Uno en corrección se cierra solo con el `closedBy` anotado: `Attempt.grade` y `cancel` rechazan otro.

**Diferencias con el plan y con `develop`**

- El plan decía "dos columnas nulas y un `CHECK`". La migración además amplía `challenges_challenge_kind_check`,
  que solo admitía `THEORETICAL` (`V202612192400__challenges_nucleo.sql`): sin eso crear un práctico era 409.
- `AttemptCloser.close` ya devolvía la vida de un `RECOVERY` aprobado y `AttemptGraded` ya llevaba `attemptKind` y
  `lifeRecovered` (`roadmap/T7`): `complete` pasa por ese mismo código (`AttemptCloser.grade`), no por una copia.
- `AttemptOpeningCondition` (`roadmap/T4`) solo se pregunta al abrir un intento nuevo: con uno en corrección, abrir
  devuelve ese mismo y no pregunta.
- El contenido de prueba está en `ChallengesTestBeans` (`PLAN.md` §11 n.º 186), no en `PostgresTestConfiguration`. El
  de tipo `PRACTICAL` es otra clase (`ContenidoPractico`): dos beans `@Primary` de `DesafiosIT.Contenido` romperían
  la inyección por tipo de los tests que ya existen.
- La rotura de la evidencia "`complete` no mira si ya cerró (dos asientos en `EconomyInvariants`)" no da dos
  asientos: da `IllegalStateException` (ver la tabla).
- En la corrección de la revisión se actualizaron `docs/specs/challenges/plan.md` y el mapa (`intentos.md`,
  `desafios.md`), con autorización.

**Las tareas que quedan** siguen valiendo. Para T6 a T8: `startGrading` se vuelve a llamar en cada entrega de un
intento en corrección y tiene que contestar lo mismo sin encolar de nuevo mientras haya una entrega en cola; `complete`
se llama sin la entrega bloqueada (ya lo decía el plan) y puede lanzar; un intento en corrección ya no se cierra por
el primer acceso. Para `ai/T6`: `ContenidoPractico` y `Correccion.practicoPublicado` (tests de `challenges`).

## T2 — Reglas puras

- **Depende de:** `grading/T2` (`GradingProfile`, para los máximos del perfil)
- **Puede tocar:** `backend/**/practical/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `practical` (T3 y T4 trabajan en paralelo)
- **Qué hacer:** `WorkspacePath` (parser por segmentos con la lista de lo permitido, `.git` y `.github`
  como primer segmento rechazados, 255 bytes, 32 niveles); `SaveLimits` (1 a 100 rutas sin repetir,
  1 MiB por archivo y 4 MiB en total en bytes UTF-8); `ContentRules` (repositorio, perfil, tiempo y
  memoria contra el máximo del perfil, suites, selectores, puntos, 256 KiB); `RunPlan` (arma el JSON
  del plan); `Score` (la fórmula de `spec.md`, con suites que faltan, que sobran, repetidas y
  obtenidos de más); `SourceRef` (parser de `src:<uuid>`, `tests:<uuid>` y de la clave
  `att:<uuid>:s<n>:j<k>`); `RepoName` (`aq-<intento>`); `SaveWindow` (60 por hora).
- **Listo cuando:** `WorkspacePathTest`, `SaveLimitsTest`, `ContentRulesTest`, `ScoreTest`,
  `SourceRefTest` y `SaveWindowTest` en verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: ruta de 255 bytes con caracteres de más de un
  byte sí y 256 no; `.github/workflows/x.yml`, `a/../b`, `/a`, `a\b`, `a/./b` y un carácter de control
  no; 1 MiB justo sí y un byte más no; 50 suites sí y 51 no; 85,00 con 30 y 70 puntos (1 de 2, 7 de 7);
  una suite repetida invalida. Rotura a propósito: aceptar `.github` en mayúsculas mezcladas
  (`.GitHub/…`) y ver que falla `WorkspacePathTest` (la comparación es sin distinguir mayúsculas).

## T3 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/practical/domain` (menos `domain/rules`), `practical/infrastructure`
  (menos `infrastructure/github`), `db/migration/practical`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T2), `infrastructure/github` (T4), `api`, `application`
- **Qué hacer:** la migración con las cinco tablas del plan, sus `CHECK`, únicos e índices; las
  entities (`GitConnection`, `GitInstallFlow` global, `PracticalContent`, `Workspace`, `Submission`)
  con sus transiciones (el contenido no se edita congelado y pierde la verificación al cambiar; el
  espacio pasa `PENDING` → `PROVISIONING` → `READY`; la entrega se cierra una sola vez); los puertos en
  `domain/port`, con el espacio y la entrega bloqueados (`PESSIMISTIC_WRITE`), la entrega por clave,
  las entregas en cola viejas y las que tienen nota; y el puerto `GitHost` (solo la interfaz).
- **Listo cuando:** `PracticalContentTest`, `WorkspaceTest` y `SubmissionTest` en verde; la aplicación
  arranca sobre la base vacía; `DataOwnershipTest` acepta la tabla global + gate en verde.
- **Evidencia:** nombres de los tests; `\d practical_submission` en la base local. Rotura a propósito:
  dejar que una entrega se cierre dos veces (falla `SubmissionTest`).

## T4 — Adaptador de GitHub y secretos

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/practical/infrastructure/github`, `backend/src/main/resources/application*.yml`
  (solo las propiedades `aulaquest.practical.github.*`: sin valores en `application.yml`; en `local`,
  de variables), `testsupport/FakeGitHub.java` (nuevo), `PracticalTestBeans` (nuevo, en los tests de
  `practical`) con el arranque de `FakeGitHub` y la configuración de la App de los tests (clave RSA generada al
  arrancar), tests unitarios del adaptador
- **No puede tocar:** el resto de `practical`, otros módulos
- **Qué hacer:** `GitHubGitHost` (implementa `GitHost`; si T3 no terminó, la interfaz se acuerda con
  el plan, "GitHub"); `GitToken` (sin getters serializables, `toString()` fijo); el JWT de la App; la
  caché de tokens en memoria por instalación, repositorio y permiso, hasta 60 s antes del vencimiento,
  con el `Clock`; el canje del `code` y `GET /user/installations`; el cliente HTTP con tiempo límite,
  sin redirecciones automáticas y con la lista de hosts; errores armados solo con el status
  (`git-unavailable`); la validación de la configuración (vacía: apagado; a medias o sin `https`: no
  arranca). `FakeGitHub`: los endpoints de la tabla "GitHub" del plan, tokens reconocibles por prueba,
  registro de cada pedido de token con su repositorio y su permiso, y modos de falla (401 y 500 con el
  token en el cuerpo, lentitud, redirección a un host fuera de la lista).
- **Listo cuando:** criterios 27 a 30 + `GitHubAppPropertiesTest` y `GitTokenTest` + gate en verde.
- **Evidencia:** resultado de `GitHubGitHostTest` (permiso y repositorio de cada token pedido; un
  token para dos operaciones; uno nuevo a 60 s del vencimiento; redirección sin `Authorization`;
  redirección fuera de la lista rechazada; 502 sin detalle). Roturas a propósito: seguir redirecciones
  con el cliente HTTP (falla el 29) y pedir el token de lectura sin `repositories` (falla el 27).

## T5 — Conexión de la organización

- **Depende de:** T3, T4
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github` salvo arreglos que T4
  apruebe en este archivo), `practical/spi/PracticalProblem.java` (nuevo, implementa `ProblemKind`),
  tests de `practical`
- **No puede tocar:** otros módulos
- **Qué hacer:** `PracticalAccess` (una sola clase) y los seis permisos con su `PermissionGrants`; el
  flujo de conexión (pedir, callback público, ver, desconectar) del plan; el callback redirige con el
  `result` y nunca muestra un error de GitHub; `git-not-configured`, `git-account-mismatch`; todos los
  tipos de error del plan.
- **Listo cuando:** criterios 1 a 6 + gate en verde.
- **Evidencia:** resultado de `ConexionGitIT`; con `curl` contra la app en `local` sin la App
  configurada, 503 `git-not-configured`. Roturas a propósito: no mirar `GET /user/installations` (falla
  el 3) y no marcar el `state` como usado (falla el 2 al reusarlo).

## T6 — Contenido de un desafío práctico

- **Depende de:** T1, T5, `grading/T2`
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github`), tests de `practical`
- **No puede tocar:** otros módulos
- **Qué hacer:** `GET`, `PUT` y la verificación del contenido (GitHub fuera de transacción: leer y
  anotar en dos transacciones cortas, con el contenido bloqueado y sin cambios entre las dos); la
  implementación de `ChallengeContent` para `PRACTICAL` con `notReadyReason` y `freeze` (y `prepare`,
  `startGrading` y `grade` vacíos hasta T7 y T8: lanzan `IllegalStateException`).
- **Listo cuando:** criterios 7 a 10 + gate en verde.
- **Evidencia:** resultado de `ContenidoIT` y `ContentRequestTest`; la tabla "Quién puede qué" con los
  permisos reales de cada rol (`PracticalAccessTest`). Roturas a propósito: no borrar la verificación al
  cambiar el contenido (falla el 9) y aceptar un repositorio público (falla el 8).

## T7 — Espacio de trabajo

- **Depende de:** T6
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github`), tests de `practical`
- **No puede tocar:** otros módulos
- **Qué hacer:** `prepare`; crear el repositorio en el primer pedido (estado `PROVISIONING` con su hora,
  GitHub fuera de transacción, nombre `aq-<intento>`, privado, sin colaboradores, commit inicial con los
  archivos de `main` del commit congelado y la identidad neutra; si el nombre ya existe y es de ese
  intento, se reusa); leer; guardar (`lockOpen` y espacio bloqueado, commit en GitHub sobre `baseSha`
  sin forzar, segunda transacción que comprueba que sigue abierto, sin entrega y con el mismo
  `head_sha`); el cupo de 60 por hora. Medir los pedidos a GitHub por guardado con 50 alumnos de prueba.
- **Listo cuando:** criterios 11 a 16 + gate en verde.
- **Evidencia:** resultado de `EspacioIT` y `EspacioConcurrenteIT`; el registro de `FakeGitHub` del
  criterio 11 (repositorio privado, sin colaboradores, sin rama `tests`, autor neutro); la medición
  (anotada en `PLAN.md` §12). Roturas a propósito: crear el repositorio sin el estado `PROVISIONING`
  (falla el 12) y no comparar `head_sha` en la segunda transacción (falla el 13).

## T8 — Entrega, corrección y nota

- **Depende de:** T7, `grading/T4` y `grading/T5`
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github`), tests de `practical`
- **No puede tocar:** otros módulos (si `grading` necesita un cambio, se avisa a su tarea)
- **Qué hacer:** `startGrading` y `grade` (tabla de "Entre módulos"); encolar con el plan de corrida;
  `GradingSources` (referencias, token de lectura, `tarball` descomprimido); el oyente de
  `GradingFinished` y `PracticalGradingSweep`; la nota con `Score`; el reencolado por
  `INFRA_FAILED`; `GET` de entregas, archivos y salida con la visibilidad de `spec.md`. Mirar que un `GET`
  de los intentos no devuelva el error de una cola llena (`grading-queue-full`) si `startGrading` falla al
  vencer (hoy el primer acceso deja pasar lo que lance), y contar con que `AttemptCompletion.complete` puede
  lanzar y se reintenta.
- **Listo cuando:** criterios 17 a 25 + gate en verde.
- **Evidencia:** resultado de `EntregaIT`, `ReconstruccionIT`, `VencimientoPracticoIT` y
  `GradingSourcesIT`; la salida de la carrera del criterio 18; el asiento de monedas único del 22 en
  `EconomyInvariants`. Roturas a propósito: usar los puntos que informa el worker (falla el 19 con un
  resultado inflado), que el oyente no mire si la entrega sigue en cola (dos notas en el 22) y mostrar
  la salida al alumno (falla el 25).

## T9 — Secretos de punta a punta, aislamiento, mapa y cierre

- **Depende de:** T8
- **Puede tocar:** tests de `practical`, `backend/src/test/java/com/aulaquest/architecture/CodingConventionsTest.java`
  (una regla nueva) y `architecture/probes` (sus clases de prueba), `docs/mapa-funcionalidades`
- **No puede tocar:** `backend/src/main` (salvo arreglos de `practical` que encuentre esta tarea,
  anotados acá), otros módulos
- **Qué hacer:** `SecretosGitIT` (criterio 26); la regla de ArchUnit (el tipo del token y de la clave
  solo en `practical.infrastructure.github`; nada de `practical` depende de `org.eclipse.jgit..`) con
  una clase de prueba por forma; `AislamientoPracticoIT` (cada endpoint, `ChallengeContent` y
  `GradingSources`); la entrada del mapa (`desafios-practicos.md`) y su fila en el `README`; medir
  `./mvnw verify -Dmodulo=practical`. Si el dueño ya creó la App y una organización de GitHub de
  prueba (huecos n.º 3), una corrida manual contra GitHub de verdad (nunca la organización de
  producción) con la app en `local`: conectar, verificar, abrir, guardar y entregar.
- **Listo cuando:** criterios 26, 31 y 32 + todos los de T1 a T8 siguen verdes + gate en verde con el
  backend completo.
- **Evidencia:** resultado de `SecretosGitIT` con la lista de tokens buscados y en cuántas tablas,
  respuestas y líneas de log se buscó; la regla fallando contra cada clase de prueba; tiempo del módulo
  y del gate (anotados en `PLAN.md` §12); si hubo corrida contra GitHub, qué se hizo y qué se vio (sin
  nombres de cuentas ni tokens); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=practical/T9`. Roturas a propósito: loguear el cuerpo
  de una respuesta de GitHub en el adaptador (falla el 26) y usar `GitToken` desde `application`
  (falla el 31).
