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

- **Entregado** (sonnet-5.6-medio, 2026-12-21): en `practical/domain/rules`, `WorkspacePath`, `SaveLimits`,
  `ContentRules` (con `PlanSuite`), `RunPlan`, `Score`, `SourceRef` (con `RequestKey`), `RepoName`, `SaveWindow`,
  `GitNames` (la forma de cuenta, repositorio y commit, para quien arme una URL) y `Texts`.
  - Tests y bordes: `WorkspacePathTest` → `con_255_bytes_entra_y_con_256_no`, `con_32_niveles_entra_y_con_33_no`,
    `lo_que_no_esta_en_la_lista_no_entra` (`/a`, `a\b`, `a/./b`, `a/../b`, control, no ASCII),
    `las_carpetas_de_git_y_de_github_no_se_tocan_con_cualquier_mayuscula`; `SaveLimitsTest` →
    `un_archivo_de_1_MiB_justo_en_caracteres_de_mas_de_un_byte_entra_y_con_un_byte_mas_no`,
    `entre_todos_4_MiB_justos_entran_y_con_un_byte_mas_no`, `con_100_rutas_entre_archivos_y_borrados_entra_y_con_101_no`;
    `ContentRulesTest` → `con_50_suites_entra_y_con_0_o_51_no`, `el_id_de_una_suite_llega_a_64_caracteres_no_termina_en_punto_y_no_se_repite`,
    `una_suite_lleva_de_1_a_100_selectores_sin_repetir`, `un_selector_llega_a_300_caracteres_contados_como_puntos_de_codigo`,
    `los_puntos_de_una_suite_van_de_1_a_1000`, `el_tiempo_y_la_memoria_van_entre_el_minimo_y_el_maximo_del_perfil`,
    `las_suites_llegan_a_256_KiB_como_las_mide_la_base_y_no_a_un_byte_mas`; `ScoreTest` →
    `con_1_de_2_en_30_puntos_y_7_de_7_en_70_la_nota_es_85`, `una_suite_repetida_invalida_el_resultado_aunque_no_sea_del_plan`,
    `una_corrida_cortada_o_rechazada_da_0_aunque_traiga_puntos`, `se_redondea_una_sola_vez_al_final`; `SourceRefTest`;
    `SaveWindowTest` → `el_guardado_60_entra_y_el_61_no`; `RunPlanTest`, `GitNamesTest`.
  - Roturas (cada una hizo fallar su test y se deshizo): `.github` comparado distinguiendo mayúsculas (2 casos de
    `WorkspacePathTest`); `>=` en el tope por archivo (3 de `SaveLimitsTest`); no medir las suites como `jsonb`
    (`las_suites_llegan_a_256_KiB…`); ignorar la suite repetida (`ScoreTest`); no revisar los hexadecimales del UUID
    (`SourceRefTest`); 61 guardados por ventana (4 de `SaveWindowTest`).
  - Contra `grading.spi`: `GradingRequest`, `SuiteResult`, `Outcome` y `GradingProfile` coinciden con el plan. Dos
    diferencias: `grading` rechaza con `IllegalArgumentException` un tiempo o una memoria **por debajo del mínimo**
    del perfil (la spec solo nombra el máximo), así que `ContentRules` también es 400 ahí; y `GradingQueue.submit`
    puede tirar `grading-busy` o `grading-queue-full` también al reencolar desde el oyente (para T8, que no lanza).
  - Decisiones: (1) las 256 KiB se miden también como el texto de `jsonb`, que es más largo que el JSON compacto
    (un espacio tras cada `:` y `,`): medido el compacto, un contenido en el borde chocaba con el `CHECK` de la
    columna. Comprobado contra PostgreSQL 18 (202 = 202 bytes). (2) `.git` se rechaza en cualquier nivel, no solo
    al principio: Git no acepta esa parte en un árbol. (3) Un selector no se repite en su suite (como el viejo,
    `services/sandbox/runner/.../suites/SuiteSpec.java:105-107`) y no lleva caracteres de control ni invisibles.
    (4) El cupo de guardados es una ventana fija de una hora (las dos columnas del plan, como
    `identity.domain.AttemptCounter`): entre dos ventanas pueden entrar hasta 120 en una hora corrida; el criterio
    15 leído como ventana corrida pediría guardar la hora de cada guardado.
  - **No se puede cumplir:** la evidencia pide "ruta de 255 bytes con caracteres de más de un byte sí". La spec solo
    admite `[A-Za-z0-9._-]`, que es ASCII: una ruta con caracteres de más de un byte nunca entra
    (`una_ruta_de_255_bytes_en_caracteres_de_mas_de_un_byte_no_entra_por_sus_caracteres`).

- **Corregido tras la revisión** (sonnet-5.6-medio, 2026-12-22):
  - `WorkspacePath` no acepta un segmento que termina en punto (`.git./config`, `a/.GIT./x`, `.github./x`) ni un
    nombre de dispositivo de Windows, solo o con extensión (`WorkspacePathTest.lo_que_git_o_windows_no_aceptan_no_entra`).
    `...` estaba en la lista de rutas aceptadas de ese test y pasó a las rechazadas: termina en punto.
  - `SaveLimits` rechaza un pedido donde una ruta es la carpeta de otra, entre escritas y borradas
    (`SaveLimitsTest.una_ruta_no_es_carpeta_de_otra_ni_entre_archivos_ni_con_los_borrados`).
  - Roturas (cada una hizo fallar su test y se deshizo): no mirar el punto final; no mirar los dispositivos; no mirar
    las carpetas.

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

- **Entregado** (sonnet-5.6-medio, 2026-12-21): migración `V202612212342__practical_nucleo.sql`; en `practical/domain`,
  `GitConnection`, `GitInstallFlow` (global), `PracticalContent`, `Workspace`, `Submission`; en `domain/port`,
  `GitConnections`, `GitInstallFlows`, `Contents`, `Workspaces`, `Submissions`, `RowLocks`, `GitHost`, `GitRepository`,
  `GitHostException`; en `infrastructure`, los repositorios y `PracticalRowLocking`.
  - Tests: `PracticalContentTest` (`cambiarlo_borra_la_verificacion_y_guardar_lo_mismo_no`,
    `congelado_guarda_los_commits_verificados_y_no_se_edita_ni_se_vuelve_a_verificar`), `WorkspaceTest`
    (`no_se_saltea_ni_se_repite_un_estado`, `anota_los_guardados_del_cupo_y_el_rechazado_no_cuenta`), `SubmissionTest`
    (`con_nota_queda_cerrada_y_no_se_cierra_otra_vez`, `tiene_hasta_3_trabajos`), `GitConnectionTest` (flujo de un solo
    uso y 15 minutos).
  - Roturas (cada una hizo fallar su test y se deshizo): cerrar dos veces una entrega (2 casos de `SubmissionTest`);
    no borrar el commit de `main` verificado al cambiar el contenido (`PracticalContentTest`); empezar a crear desde
    cualquier estado (`WorkspaceTest`).
  - Evidencia: la app en `local` arranca sobre una base vacía (puerto 8085, `ddl-auto: validate`, salud `UP`);
    `\d practical_submission` en `D:\dev-cache\tmp\practical-t2-t4\d-practical_submission.txt`. Una prueba descartable,
    no commiteada, persistió y releyó las cinco entities, tomó cada bloqueo, comprobó que otra organización no ve nada y
    guardó un contenido de 262.144 bytes justos. Las escrituras las cubren con tests de integración T5 a T8.
  - Qué se bloquea: T3 no tiene métodos que escriban datos compartidos; `RowLocks` da `lockConnection`,
    `lockInstallFlow`, `lockContent`, `lockWorkspace`, `lockSubmission` y `lockSubmissionByKey`, que releen la fila.
  - `GitHost` (para T4): recibe `GitRepository` (instalación, cuenta, nombre ya validados) y nunca tokens; las fallas
    son `GitHostException` con un motivo (`NOT_CONFIGURED`, `UNAVAILABLE`, `NOT_FOUND`, `CONFLICT`) y el status, sin
    causa ni cuerpo (T4 no puede tocar `spi`: T5 lo pasa a `PracticalProblem`). El autor y committer neutros los pone
    el adaptador. `tarball` devuelve el tar.gz como lo manda GitHub. `initialCommit` deja `main` en un commit sin
    padres y se puede repetir.
  - Decisiones: (1) índice único parcial de un flujo de conexión pendiente por organización (no está en el plan): "pedir
    otro anula el pendiente" también con dos pedidos a la vez; el que pierde la carrera lo resuelve T5. (2)
    `requested_by` usa `challenges.spi.ClosedBy`. (3) Guardar un contenido igual al anterior no borra la verificación.
    (4) `CHECK` de más sobre los estados (verificado y congelado completos, `head_sha` solo en `READY`, entrega sin
    commit solo si es `NOTHING_DELIVERED`).
  - Para las tareas que siguen (no resuelto acá): ni el plan ni la spec dicen cómo sale de `PROVISIONING` un espacio
    cuyo repositorio no se pudo crear (T7); y "con nota cuyo intento sigue abierto" no se puede filtrar en la base,
    porque no hay columna que lo diga y `AttemptDirectory` busca de a uno: T8 recorre por páginas o suma una marca.

- **Corregido tras la revisión** (sonnet-5.6-medio, 2026-12-22): los únicos de `practical_content`
  (`organization_id, challenge_id`), `practical_workspace` (`organization_id, attempt_id`) y `practical_submission`
  (`organization_id, attempt_id, number`, y el parcial de una en cola) son por organización. Se editó la migración de
  esta rama, que no está aplicada fuera de bases de prueba.
  `UnicosPorOrganizacionIT.el_mismo_id_en_otra_organizacion_vale_como_nuevo_y_en_la_misma_no_se_repite`; rotura: cada
  uno de los cuatro únicos sin `organization_id`, por separado.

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

- **Entregado** (opus-5.6-alto, 2026-12-22): en `practical/infrastructure/github`, `GitHubGitHost`, `GitHubHttp` (el
  único que habla por la red), `InstallationTokens` (la caché), `GitHubApp` (el JWT), `GitSecret` y `GitToken`,
  `GitHubAppProperties` y `GitHubSettings` (la configuración y su revisión), `AppPrivateKey`, `DownloadHosts` y
  `PracticalGitHubConfig`; `testsupport/FakeGitHub.java`; `PracticalTestBeans`. El puerto `GitHost` no se cambió.
  - **27** (`comprobado`): `GitHubGitHostTest.cada_lectura_pide_un_token_de_lectura_de_ese_repositorio`,
    `crear_pide_administrar_sin_repositorios_y_guardar_pide_escribir_en_ese`. Roturas: token de lectura sin
    `repositories`; leer con permiso de escritura.
  - **28** (`comprobado`): `dos_operaciones_usan_un_solo_token_hasta_60_segundos_antes_de_vencer`,
    `un_token_no_sirve_para_otro_repositorio_ni_otro_permiso_ni_otra_instalacion`,
    `muchos_hilos_a_la_vez_piden_un_solo_token` (200 vueltas de 8 hilos), `si_el_pedido_falla_les_falla_a_todos_...`,
    `el_que_espera_un_token_no_frena_al_que_usa_otro_repositorio`, `un_token_que_github_deja_de_aceptar_...`. Roturas:
    margen de 59 s; leer y guardar en la caché en dos pasos (con una sola vuelta de hilos no se veía); no olvidar el
    token rechazado.
  - **29** (`comprobado`): `la_descarga_se_sigue_a_un_host_de_la_lista_sin_authorization`,
    `a_un_host_fuera_de_la_lista_no_se_sigue`, `la_segunda_redireccion_no_se_sigue_ni_dentro_de_la_lista`,
    `ningun_otro_pedido_sigue_una_redireccion`, `DownloadHostsTest` (30 direcciones que no pasan). Roturas: el cliente
    HTTP sigue redirecciones; `Authorization` en la descarga; no mirar la lista.
  - **30** (`comprobado` en el adaptador; el 502 `git-unavailable` de la API es de T5 y T7): caído, 403, 429, 5xx, sin
    respuesta, cuerpo que no termina y respuesta sin fin dan `GitHostException` `UNAVAILABLE`, sin causa ni detalle.
    Roturas: que el tiempo cuente solo hasta los encabezados; un tope de cuerpo mayor.
  - **Configuración** (`comprobado`): `GitHubAppPropertiesTest`. Roturas: dejar arrancar a medias; aceptar `http`.
    También con la app en `local`: vacía y completa arrancan; a medias, con un `timeout` que no se entiende o con la
    clave pegada en `…_KEY_FILE` no arranca, y ni la clave ni el client secret salen en el log.
  - **Ningún secreto afuera** (`comprobado`): `GitTokenTest` (texto, record, mapa, JSON que lee campos privados,
    serialización) y `GitHubGitHostTest.ningun_secreto_sale_en_el_error_ni_en_el_log`, con 17 formas: token en el cuerpo
    de un 401 y un 500, en un JSON roto o cortado, en otro campo, con un salto de línea, en el vencimiento, en la
    dirección de una redirección, y más. Roturas: `toString()` con el valor; sin `@JsonValue`; token sin revisar; la
    causa en el error; el cuerpo o la redirección en el log.
  - `GitHubRepositoriosTest`: lo que lee y escribe. Roturas: forzar `main` al guardar; contar `internal` como privado;
    todo 422 como conflicto; commit sin el autor neutro.
  - Qué se bloquea: nada en la base. Al guardar, quien decide es GitHub: `main` se mueve sin forzar.
  - Decisiones: (1) la configuración se revisa fuera de la clase que lee Spring, porque su error muestra el valor de
    la última propiedad leída (`la_aplicacion_no_arranca_a_medias_y_el_error_no_muestra_nada`). (2) Propiedades que el
    plan no nombra: `private-key-file`, `client-secret-file` (valor y archivo a la vez no arranca) y
    `allow-insecure-localhost`, prendida solo en `local` y en los tests. (3) Un repositorio `internal` no es privado: lo
    ve toda la empresa (`solo_private_es_privado`). (4) La descarga se baja entera a memoria, con su tiempo, hasta 10 MiB
    y 64 KiB; si es más grande, el flujo falla después de eso, y antes `grading` ya contó más de 10 MiB y la rechaza
    (`una_descarga_que_pasa_del_tope_da_lo_que_entro_y_despues_falla`). (5) Un token que GitHub rechaza con 401 sale de
    la caché. (6) Autor y committer: `AulaQuest <commits@aulaquest.invalid>`. (7) Una sola redirección por descarga.
  - Para las tareas que siguen: un guardado son 5 pedidos y uno más por archivo (y otro si borra), no "unos cinco":
    T7 lo mide. Si se corta justo al mover `main`, el commit pudo quedar en GitHub: T7 tiene que releer `main` antes de
    contestar conflicto. La App no tiene el permiso `workflows`: es probable que GitHub rechace copiar una plantilla con
    `.github/workflows` en `main`, así que conviene que T6 la rechace al verificar. Vaciar un repositorio (borrar
    todos sus archivos) no está probado contra GitHub: va en la corrida manual de T9.

- **Corregido tras la revisión** (sonnet-5.6-medio, 2026-12-22). Cada rotura hizo fallar su test y se deshizo:
  - Un vencimiento de token absurdo dejaba la caché trabada
    (`GitHubGitHostTest.un_vencimiento_absurdo_no_traba_la_cache`; rotura: restarle el margen al vencimiento).
  - Un repositorio que ya existe y no es privado es `UNAVAILABLE` y no se escribe
    (`GitHubRepositoriosTest.un_repositorio_que_ya_existe_y_no_es_privado_es_una_falla_y_no_se_escribe`; rotura: no
    mirar la visibilidad).
  - `FakeGitHub` rechaza un árbol con una ruta que es carpeta de otra
    (`un_arbol_con_una_ruta_que_es_carpeta_de_otra_no_se_guarda`; rotura: que lo acepte). Que GitHub haga lo mismo
    cuando el archivo viene del árbol base no está comprobado.
  - Borrar con el árbol incompleto (`borrar_con_el_arbol_incompleto_falla_y_no_mueve_main`; rotura: no mirar
    `truncated`).
  - El log no lleva el mensaje de la causa (`GitHubGitHostTest.el_log_no_muestra_el_mensaje_de_la_causa`; rotura:
    sumarlo).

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
- **Además, de la revisión de T2 a T4** (2026-12-22):
  - Tests con dos transacciones reales de la conexión y del flujo: cada uno falla sin el bloqueo o sin releer la fila.
  - Al pedir otro flujo, guardar el anulado (`saveAndFlush`) antes de crear el nuevo: Hibernate inserta antes de
    actualizar y choca con `practical_git_install_flow_pending_key`.
  - Quien pierde esa carrera recibe 409 `conflict`.
  - Quien conecta, además de ver la instalación, tiene que administrar la cuenta de GitHub. Con qué pedido del token
    de usuario se comprueba y qué permiso de la App necesita no está comprobado: si con los permisos del plan
    ("GitHub") no se puede, se avisa antes de seguir. El cambio que haga falta en `GitHost`, su adaptador y
    `FakeGitHub` queda autorizado acá.
- **Listo cuando:** criterios 1 a 6 + gate en verde.
- **Evidencia:** resultado de `ConexionGitIT`; con `curl` contra la app en `local` sin la App
  configurada, 503 `git-not-configured`. Roturas a propósito: no mirar `GET /user/installations` (falla
  el 3) y no marcar el `state` como usado (falla el 2 al reusarlo).

- **Entregado** (sonnet-5.6-medio, 2026-12-22): en `practical`, `PracticalProblem` (los ocho tipos), `PracticalAccess`
  (la única regla: permisos por rol y qué se puede con cada papel) con `PracticalPermissionGrants`,
  `GitConnectionService`, `GitConnectionController` y sus DTO; en `GitHost`, `userAdministersInstallation`, con su
  implementación y `FakeGitHub`. Tests: `ConexionGitIT`, `PracticalAccessTest`, `SinGitHubAppTest`.
  - **Falta un permiso de la App** (decisión del dueño): para comprobar que quien conecta administra la organización se
    pide `GET /user/memberships/orgs/{org}` con su token, que necesita el permiso de **organización `members: read`**
    (no está en los de `plan.md`, "GitHub"). Sin él GitHub contesta 403 y **no conecta nadie** (falla cerrado).
    `https://docs.github.com/en/rest/authentication/permissions-required-for-github-apps` lo lista bajo "Members",
    `read`, token de usuario. Nada probado contra GitHub de verdad.
  - **1** (`comprobado`): `pedir_la_conexion_deja_solo_el_hash_del_state_y_el_segundo_pedido_anula_el_primero`.
    Roturas: no anular el pendiente; anular sin guardar antes de insertar.
  - **2** (`comprobado`): `conecta_gasta_el_state_…`. Rotura: no marcar el `state` como usado.
  - **3** (`comprobado`): `un_state_desconocido_vencido_o_que_no_vino_no_conecta`,
    `quien_no_administra_la_cuenta_de_github_no_conecta`, `sin_el_permiso_members_…`,
    `una_instalacion_que_no_existe_…`, `la_cuenta_de_un_usuario_…`, `una_instalacion_es_de_una_sola_organizacion`,
    `quien_pidio_el_flujo_y_ya_no_administra_no_conecta`. Roturas: no mirar `GET /user/installations`; aceptar
    `member`; aceptar una invitación pendiente; tomar el 403 como sí; no comprobar la administración; no mirar a quien
    pidió; decir `not_organization` a quien no ve la instalación; no traducir el choque de instalación.
  - **4** (`comprobado`): `conecta_gasta_el_state_…`, `solo_el_administrador_pide_ve_y_desconecta`,
    `PracticalAccessTest`. Roturas: dar `git.manage` al docente; que el de solo lectura edite.
  - **5** (`comprobado` la mitad de conexión; `no hecho` el 409 `git-not-connected` al abrir o guardar, que es de T7):
    `desconectar_la_apaga_y_con_contenido_solo_vuelve_la_misma_cuenta`. La otra cuenta no es un 409 sino
    `result=account_mismatch`: el callback es público y siempre redirige. Roturas: no mirar el contenido; desconectar
    sin anular el flujo pendiente.
  - **6** (`comprobado`): `SinGitHubAppTest` (rotura: no mirar `isConfigured`); a medias no arranca,
    `GitHubAppPropertiesTest` (T4); con `curl` y la app en `local` sin la App, 503 `git-not-configured`.
  - **32**, la conexión: `otra_organizacion_no_ve_ni_apaga_ni_anula_lo_de_esta`.
  - Nada de GitHub afuera: `si_github_falla_…` (roturas: no atrapar la falla; loguear `state` y `code`). Ninguna llamada
    a GitHub con transacción o conexión tomada: `ninguna_llamada_a_github_…` (rotura: envolver en una transacción).
  - Qué se bloquea: pedir, ninguna fila (decide el índice de un pendiente; el que pierde recibe 409 `conflict`); el
    callback, el flujo por el hash (ahí se gasta) y después la conexión; desconectar, la conexión. Ninguna transacción
    abre otra. Carreras: `dos_pedidos_a_la_vez_…`, `el_mismo_state_dos_veces_…`, `un_state_que_vence_mientras_…`,
    `una_desconexion_que_entra_…`, `desconectar_espera_…`, `una_conexion_hecha_mientras_…`, `los_bloqueos_releen_…`.
    Roturas: sin el `@Lock` del flujo; sin el de la conexión; sin releer; la hora antes del bloqueo; pisar una conexión
    posterior.
  - Decisiones (`PLAN.md` §11 n.º 230 a 239): (1) el `state` se gasta al llegar, antes de hablar con GitHub, también si después falla. (2) Quien lo
    pidió tiene que seguir activo y con `practical.git.manage`, y su organización activa. (3) Una desconexión u otra
    conexión posteriores a gastar el `state` le ganan (`invalid_state`); desconectar anula además el pendiente.
    (4) `userCanSeeInstallation` se conserva: decide si a una cuenta de usuario se le dice `not_organization`.
    (5) La dirección del front es `aulaquest.identity.front-url`.
  - **No se cumple del plan:** la redirección es `{front}/admin/git?result=…` y no `{front}/o/{slug}/admin/git`:
    `identity.spi.OrganizationDirectory` solo da `activeIds()`, no el `slug`, y esta tarea no puede tocar `identity`.
    Sin `state` válido, `{front}/git-error?result=invalid_state`.
  - Conocido: al chocar una instalación ya conectada, Hibernate loguea su id (`Key (installation_id)=(…)`). No es un
    secreto, y apagar ese logger en toda la aplicación perdería errores útiles de la base: se deja.
  - Para las tareas que siguen: T6 tiene que bloquear la conexión al crear contenido (si no, se puede crear mientras se
    conecta otra cuenta); T9 suma `members: read` a lo que se le pide a la App y la entrada del mapa.

- **Corregido tras la revisión** (sonnet-5.6-medio, 2026-12-22). Migración nueva
  `V202612220510__practical_conexion_cuenta_y_navegador.sql`. Cada rotura hizo fallar su test y se deshizo:
  - **Enlace pasado a otra persona:** pedir la conexión deja la cookie `aq_git_flow` y el callback la exige; sin ella no
    gasta el flujo ni habla con GitHub. `el_pedido_deja_una_cookie_propia_…`, `el_enlace_pasado_a_otra_persona_…`;
    roturas: no exigirla; gastar antes de mirarla; `SameSite=Strict`; sin `HttpOnly`; borrarla siempre.
  - **Desconectar gana siempre:** `desconectar_mientras_se_habla_con_github_gana_…`, `el_callback_espera_el_flujo_…`,
    `pedir_otro_flujo_mientras_se_desconecta_…`; roturas: anular sin marcar la desconexión; no mirarla al escribir;
    anular un pendiente sin releerlo.
  - **La cuenta se compara por id:** `con_contenido_la_cuenta_renombrada_…`; rotura: comparar por nombre.
  - **Permiso y organización activa, otra vez al escribir:** `si_deja_de_administrar_mientras_…`,
    `quien_pidio_el_flujo_…`; roturas: no volver a mirar; no mirar la organización.
  - **Suspendida y organización de la membresía:** `una_instalacion_suspendida_no_conecta`,
    `administrar_otra_organizacion_con_el_mismo_nombre_…`; roturas: conectar suspendida; no comparar el id.
  - Qué se bloquea ahora: pedir, los flujos pendientes que anula; el callback, el flujo (se gasta) y, al escribir, el
    flujo y la conexión; desconectar, los flujos de la última hora y la conexión, en ese mismo orden.
  - `GitHost`: `administeredOrganization` reemplaza a `userAdministersInstallation`; `installation` es vacío si está
    suspendida. `GitConnection` y `GitInstallFlow` conservan los constructores sin el id y sin la cookie, que usan
    los unitarios de T3: con ellos la fila no se puede guardar.
  - **Conocidos, sin cambiar:** una conexión apagada retiene la instalación (otra organización recibe
    `already_connected` hasta que la primera conecte otra o se reinstale la App); dos organizaciones cruzando dos
    instalaciones a la vez pueden dar un interbloqueo en el índice único, que PostgreSQL corta (`failed`, sin nada a
    medias; visto una vez por la revisión, bajo carga artificial).

## T5b — Comprobación contra GitHub real (antes de T6)

- **Depende de:** T5; que el dueño cree una App de prueba con los permisos de `plan.md` ("GitHub", con
  `members: read`) y una organización de GitHub de prueba (nunca la de producción)
- **Puede tocar:** este archivo y `plan.md`; si algo no anda, se avisa antes de tocar código
- **Qué hacer:** con la app en `local` y el front en el host del callback, anotar lo que se ve, sin nombres de cuentas
  ni tokens. **Nada de esto está comprobado** (la documentación leída el 2026-12-22 no lo dice):
  - si, con "pedir autorización durante la instalación", el callback recibe `state`, `installation_id` y `code` juntos.
    De `state` solo está documentado que se agrega a la URL de instalación y sirve para volver al mismo estado
    (`https://docs.github.com/en/apps/sharing-github-apps/sharing-your-github-app`);
  - qué pasa al reconectar con la App ya instalada (desconectar y volver a pedir): si GitHub vuelve al callback y con
    qué parámetros;
  - `GET /user/memberships/orgs/{org}` con el token de usuario de la App y `members: read`: que dé `role`, `state` y
    `organization.id`, y el 403 sin el permiso;
  - `suspended_at` en `GET /app/installations/{id}` de una instalación suspendida.
- **Listo cuando:** cada punto anotado como visto o no visto. Si no llegan los tres parámetros o no se puede
  reconectar, el flujo de conexión se rediseña antes de T6.

## T6 — Contenido de un desafío práctico

- **Depende de:** T1, T5, T5b, `grading/T2`
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github`), tests de `practical`
- **No puede tocar:** otros módulos
- **Qué hacer:** `GET`, `PUT` y la verificación del contenido (GitHub fuera de transacción: leer y
  anotar en dos transacciones cortas, con el contenido bloqueado y sin cambios entre las dos); la
  implementación de `ChallengeContent` para `PRACTICAL` con `notReadyReason` y `freeze` (y `prepare`,
  `startGrading` y `grade` vacíos hasta T7 y T8: lanzan `IllegalStateException`).
- **Además, de la revisión de T2 a T4** (2026-12-22):
  - Un test con dos transacciones reales: el contenido cambia entre las dos de la verificación y no queda verificado;
    falla sin el bloqueo o sin releer la fila.
  - Plantillas con `.github/workflows` en `main`: a comprobar si GitHub deja copiarlas sin el permiso `workflows`;
    si no, se rechazan al verificar.
- **Además, pedido por el dueño** (2026-12-22): al verificar, avisar al docente, diciendo cuál es el problema, si
  - la rama `tests` no tiene ningún `.java` bajo `tests/` fuera de `tests/reference/` (sin distinguir mayúsculas): el worker no
    tendría qué correr;
  - `main` o `tests` tienen algo que el worker no acepta, porque hace rechazar la entrega de todos: un enlace, un nombre
    fuera de lo permitido, dos rutas que solo difieren en mayúsculas, o más niveles, largo, tamaño o cantidad que sus
    topes. La regla es la de `grader/` (`archive/PathTree`, `archive/TarReader`).
- **Para el front:** `frontend/app/.../practical-challenges/data-access/language-registry.ts` ofrece Node y .NET. Al
  conectarlo al monolito, los lenguajes salen de `GET /api/v1/grading/profiles`.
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
- **Además, de la revisión de T2 a T4** (2026-12-22):
  - Un tope total de tiempo por guardado: hoy el límite es por pedido y 100 archivos son 105 pedidos.
  - Si se corta al mover `main`, releer `main` antes de contestar conflicto.
  - `initialCommit` nunca sobre un espacio en uso (mueve `main` forzando): solo en `PROVISIONING`.
  - Definir y probar cómo sale de `PROVISIONING` un espacio cuyo repositorio no se pudo crear.
  - Los 60 guardados valen para la última hora corrida, como dice el criterio 15, y no para una ventana fija:
    cambian `SaveWindow`, lo que guarda `practical_workspace` (otra migración si esta ya se mergeó) y los casos de
    `SaveWindowTest` y `WorkspaceTest` que suponen la ventana fija (decidido por la coordinación; avisarlo en el
    informe).
  - El bloqueo del espacio, con un test de dos transacciones que falle sin el bloqueo o sin releer la fila.
- **Listo cuando:** criterios 11 a 16 + gate en verde.
- **Evidencia:** resultado de `EspacioIT` y `EspacioConcurrenteIT`; el registro de `FakeGitHub` del
  criterio 11 (repositorio privado, sin colaboradores, sin rama `tests`, autor neutro); la medición
  (anotada en `PLAN.md` §12). Roturas a propósito: crear el repositorio sin el estado `PROVISIONING`
  (falla el 12) y no comparar `head_sha` en la segunda transacción (falla el 13).

## T8 — Entrega, corrección y nota

- **Depende de:** T7, `grading/T4` y `grading/T5`. Con la condición de abajo mientras no esté `grading-confianza/T10`
- **Puede tocar:** `backend/**/practical/**` (menos `infrastructure/github`), tests de `practical`
- **No puede tocar:** otros módulos (si `grading` necesita un cambio, se avisa a su tarea)
- **Qué hacer:** `startGrading` y `grade` (tabla de "Entre módulos"); encolar con el plan de corrida;
  `GradingSources` (referencias, token de lectura, `tarball` descomprimido); el oyente de
  `GradingFinished` y `PracticalGradingSweep`; la nota con `Score`; el reencolado por
  `INFRA_FAILED`; `GET` de entregas, archivos y salida con la visibilidad de `spec.md`. Mirar que un `GET`
  de los intentos no devuelva el error de una cola llena (`grading-queue-full`) si `startGrading` falla al
  vencer (hoy el primer acceso deja pasar lo que lance), y contar con que `AttemptCompletion.complete` puede
  lanzar y se reintenta.
- **Además, de la revisión de T2 a T4** (2026-12-22):
  - Cómo encontrar las entregas con nota cuyo intento sigue abierto, sin releer todas en cada vuelta.
  - Al fallar una entrega y encolar otra en la misma transacción, guardar la fallada (`saveAndFlush`) antes: si no,
    choca con el índice de una en cola.
  - Tests con transacciones reales de la entrega por id y por clave y del único en cola.
- **Condición (revisión de `grading-confianza/T5`):** el worker informa `REJECTED` `KILLED_AFTER_START` en las muertes
  que no se cobran (`PLAN.md` §11 n.º 484), y `Score.of` le pone 0 a todo lo que no es `COMPLETED`. A ese resultado no
  se le pide nota: se trata como una falla de la máquina. `Score` no se cambia.
- **Listo cuando:** criterios 17 a 25 + un test de que una muerte que no se cobra nunca deja la entrega en 0 + gate en
  verde.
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
- **Además, de la revisión de T2 a T4** (2026-12-22):
  - Las variables `AULAQUEST_GITHUB_APP_*` en `backend/README.md` (queda autorizado tocarlo).
  - `SecretosGitIT` excluye el logger de `com.sun.net.httpserver`: el servidor de prueba anota la URL con su token.
- **Listo cuando:** criterios 26, 31 y 32 + todos los de T1 a T8 siguen verdes + gate en verde con el
  backend completo.
- **Evidencia:** resultado de `SecretosGitIT` con la lista de tokens buscados y en cuántas tablas,
  respuestas y líneas de log se buscó; la regla fallando contra cada clase de prueba; tiempo del módulo
  y del gate (anotados en `PLAN.md` §12); si hubo corrida contra GitHub, qué se hizo y qué se vio (sin
  nombres de cuentas ni tokens); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=practical/T9`. Roturas a propósito: loguear el cuerpo
  de una respuesta de GitHub en el adaptador (falla el 26) y usar `GitToken` desde `application`
  (falla el 31).
