# Tareas: corrección manual de las preguntas abiertas

Spec aprobada por el dueño el 2026-12-23. Identificador para el gate:
`theoretical-correccion/T<n>`. Cada tarea es un pull request de unas 400 líneas con sus tests, verde
por sí sola. Orden: T1 (independiente, puede ir en paralelo) y T2 → T3 → T4 → T5 → T6 → T7. T7
espera además a T1.

Todas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md` y en este
archivo. Cada criterio de "Listo cuando" se entrega con el test que lo cubre y una rotura a propósito
que ese test atrapa. Los tests de integración usan la configuración canónica
(`SpringContextBudgetTest`). No se cambian tests que ya existen.

## T1 — La última actividad es la hora de la entrega

- **Depende de:** ninguna
- **Puede tocar:** `challenges/spi/event/AttemptGraded`, `challenges/application/AttemptCloser`,
  `challenges/domain/Attempt` (un lector), `reporting/infrastructure/ActivityEvents`, sus tests
- **No puede tocar:** `theoretical`, el resto de `challenges` y de `reporting`
- **Riesgo:** alto, cambia un evento que otros módulos ya escuchan
- **Qué hacer:** `studentActedAt` como en `plan.md`, con el constructor de la forma anterior.
- **Listo cuando:** criterio 17 (con el contenido de prueba que contesta `PENDING`) + gate en verde.
- **Evidencia:** test nuevo en `ActividadPorEventosIT` y la rotura (volver a `occurredAt`).
- **Tamaño estimado:** 150 líneas.

### Evidencia de T1

| Criterio | Estado | Test (`ActividadPorEventosIT`) | Rotura que lo hace fallar |
|---|---|---|---|
| 17: entregó el día 1 y se corrige el día 5, queda la del día 1 | comprobado | `la_ultima_actividad_es_la_hora_de_la_entrega_y_no_la_de_la_correccion` | el oyente vuelve a `occurredAt`; `AttemptCloser` publica `now` como `studentActedAt` |
| 17: algo del día 3 queda, la última actividad no retrocede (aviso fuera de orden) | comprobado | `la_correccion_no_hace_retroceder_lo_que_hizo_despues_de_entregar` | `StudentActivity.touched` asigna sin comparar |
| 17: el cerrado por vencimiento no la mueve, tampoco si esperó | comprobado | `un_intento_vencido_que_esperaba_correccion_no_mueve_la_ultima_actividad` | el oyente sin la rama `EXPIRY` |
| El constructor anterior deja `studentActedAt = occurredAt` | comprobado | `un_intento_de_recuperacion_tambien_cuenta_como_intento` (ya existía) | el constructor pasa `null` |
| Gate en verde | comprobado con el recibo de `git gate --recibo` | — | — |

- Productor único de `AttemptGraded`: `AttemptCloser.grade`. Oyentes: `reporting` (`ActivityEvents`) y
  `notifications` (`ChallengeEvents`, no usa las horas y no cambia).
- El aviso repetido ya no cambiaba nada (constancia del intento, `quedarse_sin_vidas_se_cuenta_una_vez_y_los_eventos_repetidos_no_suman`).
- Contra la app levantada: **no pude comprobar**; hasta T3 ningún contenido real contesta `PENDING`.
- Las tareas que quedan (T2 a T7) siguen valiendo.

## T2 — La pregunta abierta en el banco

- **Depende de:** ninguna
- **Puede tocar:** `theoretical` (`domain/rules`, `domain/grading`, `application/TheoreticalContent`,
  `application/AttemptContentService`), su migración del `CHECK`, sus tests
- **No puede tocar:** otros módulos
- **Riesgo:** alto, migración y lo que ve el alumno
- **Qué hacer:** `OPEN_ANSWER` en `QuestionType`, `QuestionShapes` (topes; el de la respuesta se
  mide en el texto), `PublicView` (solo `instructions`) y un corrector que da 0 (lo exige
  `Correctors`). En la revisión, el alumno nunca recibe el `answerKey` de una abierta.
  `notReadyReason` contesta `OPEN_ANSWER_NOT_AVAILABLE` si la composición tiene una abierta, para que
  no se publique antes de T4.
- **Listo cuando:** criterios 1 y 2 (lo del banco y los topes; lo del intento se prueba en las reglas)
  + un test de que publicar con una abierta es 409 + gate en verde.
- **Evidencia:** `QuestionShapesTest`, `PublicViewTest`, `AbiertasIT`.
- **Tamaño estimado:** 350 líneas.

### Evidencia de T2

`./mvnw verify -Drapido=theoretical`: 51 unitarios y 27 de integración, sin fallos. Cada rotura se hizo
de a una, falló el test anotado y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| 1: cargar con y sin consigna y rúbrica (201) | comprobado | `AbiertasIT.el_docente_carga_una_abierta_con_y_sin_consigna_y_rubrica` | el `CHECK` sin `OPEN_ANSWER` |
| 1: 5.000 pasa (hangul), 5.001 o un campo de más, 400 | comprobado | `QuestionShapesTest.la_abierta_admite_solo_consigna_y_rubrica_de_hasta_5000_cada_una` | tope de la rúbrica en 100.000; tope de la consigna en 100.000 |
| 2: el alumno ve la consigna y nunca la rúbrica | comprobado | `PublicViewTest.de_la_abierta_sale_solo_la_consigna` | `PublicView` copia `rubric` |
| 2: 5.000 con saltos y comillas pasa; 5.001, 400 | comprobado | `QuestionShapesTest.la_respuesta_abierta_llega_a_5000_caracteres_de_texto_y_no_a_5001` | el tope serializado también para la abierta; tope del texto en 100.000 |
| La revisión no le da la clave al alumno | comprobado | `AbiertasIT.el_alumno_ve_la_consigna_guarda_hasta_5000_y_nunca_recibe_la_rubrica` | `withoutRubric` no saca la clave |
| De una abierta el alumno sigue viendo lo obtenido (§11 n.º 412) | comprobado | `AbiertasIT.el_alumno_ve_la_consigna_guarda_hasta_5000_y_nunca_recibe_la_rubrica` | la revisión pasa `null` en vez de `view.earned()` |
| La abierta sin corregir vale 0 | comprobado | el mismo (nota 50 con la automática bien) | el corrector da 1 |
| Publicar con una abierta, 409 | comprobado | `AbiertasIT.no_se_publica_un_desafio_con_una_abierta_tampoco_dentro_de_un_grupo` | `notReadyReason` no la mira |
| Publicar mientras otro la compone, 409 | comprobado | `AbiertasIT.una_abierta_que_entra_mientras_se_publica_tambien_frena_la_publicacion` | `notReadyReason` lee sin bloquear |

Con la app levantada y `curl`: no hecho (los endpoints se probaron con `AbiertasIT`).

## T3 — El intento queda en corrección

- **Depende de:** T2
- **Puede tocar:** `theoretical` (`domain`, `infrastructure`, `application/TheoreticalContent`),
  migración de `theoretical_grading` y `feedback`, sus tests
- **No puede tocar:** `theoretical/api`, otros módulos
- **Riesgo:** alto, datos, vidas y monedas
- **Qué hacer:** la entidad y su bloqueo; `startGrading` y `grade` según `plan.md`. Publicar
  con una abierta sigue bloqueado: el test publica con otra pregunta y la cambia por una abierta en la
  base. Para probar el cierre, escribe los puntos en la base y llama a `AttemptCompletion`.
- **Listo cuando:** criterios 2 (por la API), 3, 4 y 5 (la lista se comprueba en T5) + gate en verde.
- **Evidencia:** `EnCorreccionTeoricaIT`: estado guardado, cuenta de `economy` antes y después.
- **Tamaño estimado:** 400 líneas.

### Evidencia de T3

`./mvnw verify -Drapido=theoretical`: 51 unitarios y 32 de integración, sin fallos. `EnCorreccionTeoricaIT`
mira el estado guardado (`challenges_attempt`, `theoretical_grading`) y la cuenta de `economy` antes y
después. Cada rotura se hizo de a una, falló el test y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| 2, por la API | comprobado | `AbiertasIT.el_alumno_ve_la_consigna_guarda_hasta_5000_y_nunca_recibe_la_rubrica` | las de T2 |
| 3: en corrección, sin nota ni premio, vida reservada, mismo intento, sin escribir ni archivar | comprobado | `con_una_abierta_respondida_queda_en_correccion_…` | `startGrading` siempre `READY`; no buscar la fila antes de crearla |
| 3: se cierra con los puntos del docente y liquida una vez | comprobado | el mismo | `grade` ignora los puntos del docente |
| 4: sin responder o en blanco, se cierra y vale 0 | comprobado | `sin_abiertas_respondidas_se_cierra_en_el_momento_y_la_abierta_vale_0` | el blanco cuenta como texto; siempre `PENDING` |
| 5: vencido queda en corrección y cierra con `EXPIRY` | comprobado (la lista, en T5) | `un_vencido_con_abierta_respondida_queda_en_correccion_…` | el vencimiento contesta `READY` |
| Sin puntos no se publica; con ellos guardados, otra entrega cierra y anota `done_at` | comprobado | `sin_los_puntos_no_se_cierra_y_con_ellos_guardados_otra_entrega_lo_cierra` | sin puntos vale 0; corregida sigue `PENDING`; no anotar `done_at` |
| `open_questions` cuenta solo las respondidas | comprobado | `con_dos_abiertas_y_una_en_blanco_solo_cuenta_la_respondida` | contar todas si hay alguna escrita |
| Dos entregas a la vez, una sola corrección | comprobado | `dos_entregas_a_la_vez_dejan_una_sola_correccion` | `challenges` sin bloqueo de resultado ni de intento (rotura temporal) |
| El bloqueo de la corrección espera y relee | comprobado | `el_bloqueo_de_la_correccion_espera_y_relee_la_fila` | sin releer; sin `FOR UPDATE` |

Con la app levantada: no hecho (todavía no se puede publicar un desafío con una abierta).

## T4 — El docente corrige

- **Depende de:** T3
- **Puede tocar:** `theoretical`, sus tests
- **No puede tocar:** otros módulos
- **Riesgo:** alto, permisos, carreras, saldo y vidas
- **Qué hacer:** `GradingRules` (qué posiciones, topes, comparación de repetidos), el permiso
  `theoretical.attempts.grade` para gestor y docente, `canGrade` en `TheoreticalAccess`, el servicio
  de dos transacciones y `PUT /attempts/{attemptId}/grading`. Recién acá se saca el
  `OPEN_ANSWER_NOT_AVAILABLE` y sus dos tests (de T2: `no_se_publica…` y `una_abierta_que_entra…`): nunca hay en `develop` un intento que nadie pueda corregir.
- **Listo cuando:** criterios 7 a 10, 11 (salvo la lista), 12, 13, 14 y 15 (lo de corregir) + gate en
  verde.
- **Evidencia:** `GradingRulesTest`, `CorregirIT`, `CorregirConcurrenteIT` (rotura: quitar el
  bloqueo), y la llamada por `curl` con su respuesta.
- **Tamaño estimado:** 450 líneas. Si pasa de 500, los criterios 11 a 13 van en un PR aparte.

### Evidencia de T4 (primer PR: criterios 7 a 10, 14 y 15)

Publicar con una abierta sigue bloqueado hasta el segundo PR: los tests publican con otra pregunta y la
cambian en la base (`Corregibles`). Cada rotura se hizo de a una, falló el test y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| 7: nota 87,50, monedas, XP, un `AttemptGraded` | comprobado | `CorregirIT.guardar_publica_la_nota_una_vez_…` | no llamar a `complete`; no anotar `done_at` |
| 7: según el umbral, la vida | comprobado en T3 | `EnCorreccionTeoricaIT.con_una_abierta_respondida_…` | las de T3 |
| 8: lo que no entra es 400 y no cambia nada | comprobado | `GradingRulesTest`, `CorregirIT.lo_que_no_cumple_…` | sin máximo; tres decimales; devolución sin tope; repetida; falta una |
| 9: repetir es 200 sin mover nada; otra cosa, 409 | comprobado | `CorregirIT.guardar_publica_…` | repetir da 409; otro contenido da 200; no comparar la devolución |
| 10: dos a la vez, 200 y 409 | comprobado | `CorregirConcurrenteIT.dos_guardados_distintos_…` | sin bloquear la corrección |
| Guardado contra entrega, en los dos órdenes | comprobado | `CorregirConcurrenteIT.el_guardado_y_la_entrega_…` | corregida sigue `PENDING`; `challenges` sin bloqueos (rotura temporal) |
| 14 (guardar): 403 | comprobado | `CorregirIT.sin_papel_de_escritura_…` | solo lectura corrige; sin control de acceso |
| 15 (guardar): otra organización, 404 | comprobado | el mismo | sin control de acceso |
| Fuera de corrección, 409 | comprobado | `CorregirIT.un_intento_que_no_esta_en_correccion_es_409` | sin el 409 (queda 500) |
| Revisión: medio emoji es 400 y uno entero pasa | comprobado | `GradingRulesTest.medio_emoji_es_400_…` | sin el control en la devolución, la consigna, la rúbrica o la respuesta; rechazar todo par |

### Evidencia de T4 (segundo PR: criterios 11 a 13)

Ya se publica con una abierta: se sacó `OPEN_ANSWER_NOT_AVAILABLE` y sus dos tests de T2, reemplazados por
`AbiertasIT.se_publica_un_desafio_con_abiertas_tambien_dentro_de_un_grupo`. `Corregibles` publica directo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| Se publica con abiertas, también en un grupo | comprobado | `AbiertasIT.se_publica_un_desafio_con_abiertas_…` | volver a bloquear la publicación |
| 11: falla al publicar y repetir lo cierra | comprobado (la lista, en T5) | `PublicarNotaIT.si_publicar_falla_…` | anotar `done_at` al guardar; repetir no publica |
| 11: otra entrega con la nota guardada cierra | comprobado en T3 (la lista, en T5) | `EnCorreccionTeoricaIT.sin_los_puntos_…` | las de T3 |
| 12: vencido, corregir publica igual | comprobado | `PublicarNotaIT.corregir_despues_del_vencimiento_…` | `challenges` no publica un vencido (rotura temporal) |
| 13: retirado, `CANCELLED`, vida liberada | comprobado (la lista, en T5) | `PublicarNotaIT.con_el_alumno_retirado_…` | cancelado sin `done_at` |
| Cancelado antes de guardar: 409 sin escribir | comprobado | `PublicarNotaIT.sobre_un_intento_que_ya_se_cancelo_…` | escribir en un cancelado |

En ese caso (cancelado antes de guardar) `done_at` queda sin anotar: T5 tiene que dejarlo afuera de la lista
por el estado del intento. Con la app levantada y `curl`: no hecho.

## T5 — La lista de pendientes

- **Depende de:** T4
- **Puede tocar:** `theoretical`, sus tests
- **No puede tocar:** otros módulos
- **Riesgo:** alto, aislamiento y permisos
- **Qué hacer:** `GET /cohorts/{cohortId}/gradings`.
- **Listo cuando:** orden, filtro, paginado y estados; lo de la lista de los criterios 5, 11, 13, 14
  y 15 + gate en verde.
- **Evidencia:** `ColaCorreccionIT` y la respuesta por `curl`.
- **Precisión (revisión de T3, suma a lo de arriba):** una fila con `done_at` vacío cuyo intento quedó
  cancelado (entregar, retirar al alumno y volver a entregar) no se muestra ni achica las páginas ni los
  totales, con su test. Nadie la puede corregir, así que no sale sola de la tabla.
- **Tamaño estimado:** 300 líneas.

### Evidencia de T5

Cada rotura se hizo de a una, falló el test (`ColaCorreccionIT`) y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| Orden, también a igual hora; filtro; paginado y tope | comprobado | `cada_fila_sale_del_mas_viejo_…` | desempate al revés; sin filtro por desafío; sin tope |
| 5: el vencido aparece y al corregirlo cierra con `EXPIRY` | comprobado | `el_vencido_aparece_…` | un vencido no deja fila |
| 11: `UNPUBLISHED`, y sale al repetir o al reentregar | comprobado | `la_guardada_sin_publicar_…` | siempre `PENDING`; no preguntar por las guardadas |
| 13 y precisión de T3: la cancelada no se muestra ni achica | comprobado | `el_cancelado_no_se_muestra_…` | mostrarlas; filtrar después de paginar; no mirar la reinscripción |
| 14 (lista) | comprobado | `la_ven_el_personal_…` | solo quien escribe; sin control de acceso |
| 15 (lista): otra organización, 404 | comprobado | el mismo | sin control de acceso |
| Sin una consulta por fila | comprobado | `mas_filas_no_son_mas_consultas` | preguntar el estado de todas |

Sacar el desempate del orden deja el test en verde: la consulta usa el índice `(…, submitted_at, id)` y sale
igual. Con la app levantada y `curl`: no hecho.

## T6 — La revisión con abiertas

- **Depende de:** T5
- **Puede tocar:** `theoretical` (`application`, `api`), sus tests
- **No puede tocar:** otros módulos, `domain/rules`
- **Riesgo:** alto, qué ve el alumno
- **Qué hacer:** el dueño puede revisar un intento en corrección (sin corrección ni devolución);
  `gradingPending` y `feedback` en la respuesta. La
  devolución sale con el intento `GRADED` aunque la corrección no sea visible.
- **Listo cuando:** criterios 6 y 16 + gate en verde.
- **Precisión (revisión de T4):** si una nota quedó guardada sin publicar, otro docente con papel tiene que
  poder ver lo guardado, puntos y devoluciones, para repetirlo tal cual (hoy solo lo destraba una nueva
  entrega del alumno). Con su test.
- **Evidencia:** `RevisionAbiertasIT`; rotura: mandar la clave al alumno.
- **Tamaño estimado:** 250 líneas.

### Evidencia de T6

Cada rotura se hizo de a una, falló el test (`RevisionAbiertasIT`) y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| 6: en corrección, sin clave, puntos ni devolución; otro alumno, 404 | comprobado | `en_correccion_el_dueno_ve_…` | seguir con 409; mostrar puntos o devolución; que otro alumno la vea |
| 16: devolución siempre, puntos según el desafío, rúbrica nunca | comprobado | `corregido_la_devolucion_…` | mandar la clave al alumno; la devolución sigue la regla; nunca sale |
| Precisión de T4: otro docente ve lo guardado y lo publica | comprobado | `lo_guardado_sin_publicar_…` | el personal sin devolución |
| Cancelado con nota guardada: el alumno no ve nada del docente | comprobado | `el_cancelado_con_la_nota_…` | devolución antes de `GRADED` |
| El carácter cortado dice qué hacer | comprobado | `el_caracter_cortado_…` | nombrar el campo del JSON |

El mensaje del carácter cortado vive en `domain/rules`, que T6 no toca: lo pidió la coordinación al revisar T4.

### Con la app levantada (T4, T5 y T6; cubre el "no hecho" de arriba)

Desde la rama de T6, perfil `local`, base nueva (`docker compose -p verificacion`), con `curl` y las cuentas de
`LocalDemoData`, el 2026-12-23. Desafíos con un verdadero o falso (50) y una abierta (50), umbral 70.

| Paso | Respuesta |
|---|---|
| El docente crea la cohorte, carga las dos preguntas, compone y publica | 200 y 201 |
| El alumno entrega | `OPEN`, `gradingPending: true`, sin nota ni monedas |
| Revisión del alumno en corrección; la de otro alumno | 200 sin clave, puntos ni devolución; 404 |
| Lista: docente y administrador; alumno y docente sin papel; otra organización; sin sesión | 200 con la fila `PENDING`; 403; 404; 401 |
| Corrige: alumno, administrador y docente sin papel; otra organización | 403; 404 |
| El docente revisa | 200 con la rúbrica |
| Guarda 40 de 50; repite; guarda otra cosa | 200 `GRADED`; 200 `GRADED`; 409 |
| La lista después | vacía |
| El alumno (`ON_PASS`, aprobado) | nota 90, 50 monedas (saldo 50, un solo asiento), 225 XP; puntos, clave de la automática y devolución; sin rúbrica |
| Otro alumno desaprobado (`ON_PASS`) | nota 10, sin monedas; devolución, sin puntos ni clave ni rúbrica |
| Aprobado con `NEVER` | nota 90, saldo 100; devolución, sin puntos ni clave ni rúbrica |
| Respuesta con medio emoji | 400 "La respuesta tiene un carácter cortado (…)" |

No se probó con `curl` la nota guardada sin publicar (pide romper la publicación): la cubren los tests.

## T7 — Aislamiento, mapa y punta a punta

- **Depende de:** T1, T6
- **Puede tocar:** tests de `theoretical`, `docs/mapa-funcionalidades`,
  `e2e/tests/desafio-abierto.spec.ts`
- **No puede tocar:** código de producción, otros archivos de `e2e`
- **Riesgo:** bajo
- **Qué hacer:** lo que falte del criterio 15; `correccion-manual.md` en el mapa y su fila; el
  recorrido del criterio 18.
- **Listo cuando:** criterios 15 y 18 + `npx playwright test` en verde con la app levantada + gate en
  verde.
- **Evidencia:** salida de Playwright y del gate.
- **Tamaño estimado:** 200 líneas.

### Evidencia de T7

| Criterio | Estado | Test | Rotura que lo puso en rojo |
|---|---|---|---|
| 15: otra organización, 404 en la lista y al corregir, y la otra no cambia | comprobado | `AislamientoTeoricoIT.la_lista_y_la_correccion_de_otra_…` (con `CorregirIT`, `ColaCorreccionIT`) | la lista sin control de acceso |
| 18: punta a punta por la API | comprobado | `e2e/tests/desafio-abierto.spec.ts` | el guardado no publica: fallan las dos pruebas |
| El gestor corrige y el alumno recibe un solo aviso | comprobado | la segunda prueba del mismo archivo | la misma |

Playwright, con la app en `local`, base nueva y la credencial del worker: 65 pasan y 1 se saltea
(`tutor.spec.ts`: no se levantó el proveedor de IA de mentira). El recorrido nuevo se corrió dos veces seguidas
sobre la misma base antes de la suite.

## T8 — La lista de pendientes sin una consulta por cancelada

- **Depende de:** T5
- **Puede tocar:** `challenges` (`spi.AttemptDirectory`, su implementación y una consulta de solo lectura),
  `theoretical` (`application`), sus tests
- **No puede tocar:** otros módulos, `theoretical/domain/rules`, los tests existentes, el contrato HTTP
- **Riesgo:** medio: cambia un `spi` y lo que se lee tiene que seguir siendo solo de la organización
- **Qué pasa hoy:** `PendingGradingService` pregunta con `AttemptDirectory.find`, de a uno, por cada fila que puede
  no estar abierta (§11 n.º 450). Las canceladas quedan sin `done_at` para siempre y suman una consulta cada una.
  Medido en la revisión de T5 (PostgreSQL de Testcontainers, 5 pedidos, mediana):

  | Cohorte | Consultas | Tiempo |
  |---|---|---|
  | 1 pendiente | 12 | 21 ms |
  | 5.000 pendientes (páginas 0 y 249) | 12 | 33 a 49 ms |
  | 5.000 pendientes y 5.000 canceladas | 5.013 | 2,6 s (también con `size=1`) |
  | solo 5.000 canceladas (lista vacía) | 5.013 | 2,7 s |

- **Qué hacer:** un método por lote en `challenges.spi.AttemptDirectory` (los intentos de una colección de ids, de
  la organización del hilo) y que la lista lo use una vez por pedido.
- **Listo cuando:**
  - con 1 o con varias filas canceladas, la lista hace la misma cantidad de consultas, con su test (rotura: volver a
    preguntar de a una);
  - `ColaCorreccionIT` sigue en verde sin cambiarse: mismas filas, orden, totales y estados;
  - el método no devuelve intentos de otra organización, con su test (rotura: una consulta sin ese filtro);
  - con la colección vacía no consulta la base;
  - gate en verde.
- **Evidencia:** el conteo de consultas antes y después.
- **Tamaño estimado:** 100 líneas.

### Evidencia de T8

Cada rotura se hizo, falló el test anotado y se deshizo.

| Criterio | Estado | Test | Rotura que atrapa |
|---|---|---|---|
| Mismas consultas con 1 o con varias canceladas | comprobado | `ColaCanceladasIT.una_o_varias_canceladas_…` | volver a preguntar de a una (13 contra 16) |
| `ColaCorreccionIT` en verde sin cambiarse | comprobado | `ColaCorreccionIT` (6 pruebas) | — |
| No devuelve intentos de otra organización | comprobado | `IntentosPorLoteIT.trae_los_pedidos_de_la_organizacion_…` | una consulta nativa, sin el filtro |
| Con la colección vacía no consulta | comprobado | `IntentosPorLoteIT.sin_ids_no_consulta_la_base` | llamar al repositorio sin mirar si hay ids |
| Más de 65.535 ids (§11 n.º 540) | comprobado | `IntentosPorLoteIT.admite_mas_ids_…` | no partir la lista |
| Gate en verde | comprobado con el recibo de `git gate --recibo` | — | — |

Consultas por pedido de la lista (PostgreSQL de Testcontainers, mínimo de tres pedidos). El tiempo es el del
primer pedido, con la JVM de los tests, y no se compara con el de la tabla de arriba.

| Cohorte | Antes | Después |
|---|---|---|
| 1 pendiente | 12 | 12 |
| 1 pendiente y 1 cancelada | 13 | 13 |
| 1 pendiente y 5.000 canceladas | 5.012 (21,0 s) | 13 (0,5 s) |
| solo 5.000 canceladas | 5.012 (18,3 s) | 13 (0,4 s) |

Con la app levantada y `curl`: no hecho (el contrato HTTP no cambia).
