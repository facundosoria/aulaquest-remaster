# Tareas: cuánto vale la nota automática de un práctico

Identificador para el gate: `grading-confianza/T<n>`. Cada tarea es un pull request de unas 400 líneas, tests
incluidos; si se pasa, se parte y se avisa. Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12 y en este
archivo. Todas son de **riesgo alto**: deciden la nota o cambian un contrato que otros usan.

En todas: cada criterio se entrega con el nombre del test que lo cubre y la rotura a propósito que ese test atrapa
(`criterio-sin-test`, `docs/fallos.md`); los tests que ya existen no se cambian; ningún test llama a GitHub.
**Evidencia**, salvo que diga otra cosa: estado por criterio, test, rotura y el recibo del gate.

## Orden

**Primera entrega: cerrar el circuito**

| Cuándo | Tareas |
|---|---|
| Ya | T1 → T2 → T3 → T7; T13 aparte |
| Con `grading/T7g` mergeada (toca los mismos archivos de `grader/`) | T4 → T5 (también espera a T1) → T8 |
| Con `practical/T6` mergeada (espera a T5b, la prueba con GitHub real) | T9 (y T7) |
| Con `practical/T8` mergeada | T10 (y T9) → T11 → T14 → T12 (también T8 y T13) |

**Segunda entrega: ayudas para el docente**, después de T12

| Orden | Tareas |
|---|---|
| Notas del código | T6 → T15 |
| Lista "para mirar" | T16, después de T15 |
| Controles de más | T17, suelta |

Las filas de la primera entrega van en paralelo entre sí, salvo lo que dicen. **El worker no se habilita en producción
hasta cerrar T12**, y lo habilita el dueño. Hasta T9, `practical/T6` deja publicar sin probar la solución: con el worker
apagado nadie corrige, así que no hay notas en juego.

**Antes de usar un práctico que decida una aprobación** hace falta, además, la primera entrega de
`docs/specs/challenges-notas/` (rama `tarea/spec-challenges-notas`, sus T1, T2, T3 y T9; falta la
aprobación del dueño): es como el docente cambia la nota, o la pone si la corrección falló.
T13 y esas tareas tocan `challenges`: no van en paralelo.

# Primera entrega

## T1 — `grading` recibe imagen y motivos

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/grading` (`spi`, `WorkerController`, `WorkerService`, `JobViews`, `GradingJob`,
  `SuitesJson`, `ResultLimits`, la propiedad `grading.min-worker-contract`), una migración en `db/migration/grading`,
  tests de `grading`, "API del worker" de `docs/specs/grading/plan.md`
- **No puede tocar:** `practical`, `grader/`, la cola y los cupos
- **Qué hacer:** "Worker y monolito" del plan, sin las notas. Los constructores de `SuiteResult` y `SuiteInput` y la
  firma de `ResultLimits.check` que usan los tests quedan, con los campos nuevos vacíos.
- **Listo cuando:** criterios 1 a 3 y la parte del monolito del 4 + los tests de `grading` sin cambios + gate en verde.
- **Roturas mínimas:** validar el motivo contra una lista (falla el desconocido); meter los campos vacíos en
  el hash (falla el hash fijo de un resultado viejo); no meter la imagen (falla el 409); no mirar el
  contrato mínimo al dar un trabajo; no avisar en el registro cuando responde 204 por eso.
- **Evidencia (2026-12-23), todo comprobado**; cada rotura se probó a mano y dio rojo ese test:

| Criterio | Test | Rotura que atrapa |
|---|---|---|
| 1 | `WorkerApiIT.la_imagen_y_los_motivos_se_guardan_y_sin_ellos_quedan_vacios` | No guardar la imagen |
| 2 | `ResultLimitsTest.la_imagen_es_sha256_y_64_hexadecimales_en_minuscula`, `.el_motivo_de_una_suite_llega_a_100_y_uno_desconocido_pasa`, `WorkerApiIT.una_imagen_o_un_motivo_mal_formados_son_400_y_el_trabajo_sigue` | Validar el motivo contra una lista |
| 3 | `ResultLimitsTest.el_hash_de_un_resultado_sin_los_campos_nuevos_es_el_de_antes` | Meter los campos vacíos en el hash |
| 3 | `ResultLimitsTest.la_imagen_y_el_motivo_cambian_el_hash`, `WorkerApiIT.repetido_es_repeated_y_con_otra_imagen_u_otro_motivo_es_409` | No meter la imagen en el hash |
| 4 | `VersionMinimaDelWorkerIT.un_worker_anterior_recibe_204_no_gasta_la_entrega_y_queda_avisado` | No mirar el mínimo; no avisar en el registro |
| 4, n.º 680 | `WorkerApiIT.el_worker_recibe_el_mas_viejo_de_sus_perfiles_sin_alumno_ni_organizacion` (ya existía) | Mandar `contract` siempre |
| n.º 680 | `WorkerApiIT.el_worker_que_declara_la_version_2_o_una_mayor_recibe_la_del_monolito` | No mandarlo nunca; mandarlo al que declara 1 |
| n.º 681 | `WorkerApiIT.una_version_del_contrato_fuera_de_rango_es_400_y_no_entrega_trabajo` | No revisar el rango |
| n.º 680 con la 3 | `WorkerContractTest.desde_la_2_se_contesta_la_version_del_monolito_aunque_sea_mayor` | Comparar con la versión del monolito |
| n.º 683 | `WarningThrottleTest`, `VersionMinimaDelWorkerIT` | Avisar en cada pedido; no recordar un tope de workers |
| n.º 682 | `WorkerCredentialTest.la_version_minima_del_worker_sale_de_la_configuracion_y_va_de_1_a_2` | No revisar el rango de la propiedad |

## T2 — Reglas de la comparación

- **Depende de:** T1
- **Puede tocar:** `practical/domain/rules` (`CountCheck`, `ReferenceVerdict`, `SourceRef`, `RunPlan`,
  `ContentVersion`) y sus tests unitarios
- **No puede tocar:** `Score`, entities, `application`
- **Qué hacer:** la tabla de decisión del plan, fila por fila; cuándo aprueba una prueba (una vuelta y dos); el plan
  `schema` 2; las formas `refsrc:`, `reftests:` y `ref:…`; el hash de versión. Todo puro, con la hora por parámetro.
- **Listo cuando:** 14, 15, 24 a 29, 32 y 39 a 41, en lo que es regla + un test que fija los bytes del plan `schema` 1
  + gate.
- **Roturas mínimas:** comparar con "menos" en vez de "distinta" (falla 11 de 11); sacar "del mismo día" (falla
  23:50 y 00:05); dar 0 sin prueba reciente; contar una salteada como aprobada; usar pruebas de otra imagen; dar por
  buena la que esperó sin mirar imagen ni día (falla 39); mirar variaciones de otro día (falla 27); cobrar una
  muerte del corredor (falla 41); no vaciar la prueba que esperó al correr de nuevo (39, a 61 minutos).
- **Evidencia (2026-12-23).** Todo comprobado, en tests unitarios; cada rotura se probó a mano y dio rojo ese test. La
  tabla tenía dos huecos (criterios 46 y 47, §11 n.º 685 y 686). La revisión encontró que una corrida que cruzaba las
00:00 UTC podía dejar un 0 injusto (criterios 48 y 49, n.º 690).

| Criterio | Test | Roturas que atrapa |
|---|---|---|
| 24, 25 | `CountCheckTest.con_las_cantidades_esperadas…`, `.otra_cantidad_confirmada…` | "menos" en vez de "distinta" |
| 26 | `.sin_prueba_reciente_se_espera_un_control` | Sacar "del mismo día"; dar 0 sin prueba reciente |
| 27 | `.el_cambio_de_un_dia_a_otro…` | Mirar variaciones de otro día |
| 28, 29 | `.una_imagen_sin_prueba_espera…` | Usar pruebas de otra imagen |
| 32 | `.lo_que_no_suma_no_se_compara` | Comparar una corrida cortada |
| 39 | `.si_el_control_salio_con_otra_imagen_u_otro_dia…` | Dar por buena la esperada sin mirar imagen ni día |
| 40 | `ReferenceVerdictTest.un_solo_control_desaprobado_no_decide` | Que decida la primera vuelta |
| 41 | `.la_falla_de_la_maquina…` | Cobrar la muerte del corredor |
| 46 | `.coincidir_con_la_reciente_alcanza…` | Mirar solo la más cercana; aceptar una suite de cada una |
| 47 | `.si_el_control_esperado_quedo_viejo…` | Correr de nuevo la entrega |
| 14, 15 | `ReferenceVerdictTest` | Contar una salteada; no comparar las cantidades de las dos vueltas |
| 48 | `.una_entrega_que_cruza_la_medianoche…`, `.si_cruza_todas_las_veces…` | Tratarla como a cualquiera; pedir un control |
| 49 | `.un_control_que_cruza_la_medianoche…` | Compararla igual; correr de nuevo la entrega en vez de esperar otro |
| 26, "o después" | `.un_control_que_empieza_90_minutos_despues…` | Reciente hacia los dos lados |
| 48, fila 3 | `.una_entrega_que_cruza_no_coincide_con_una_reciente…` | Comparar la que cruza con las recientes del día en que empezó |
| Cantidad esperada | `.con_dos_a_la_misma_distancia…` | Que dependa del orden de la lista |
| Suite repetida, máximo 0 | `.una_suite_repetida_o_sin_maximo…`, `ReferenceVerdictTest.una_suite_repetida…` | Quedarse con la última; contar la de máximo 0 |
| Todas las filas | `.todas_las_combinaciones_tienen_una_sola_fila…` (con corridas que cruzan) | Las de arriba que cambian una fila |
| Plan `schema` 1 y 2 | `RunPlanTest` | — |
| Versión | `ContentVersionTest` | Juntar campos sin su largo; dejar el nombre de la plantilla fuera del hash |

  "No vaciar la prueba que esperó" es de T10: acá la decisión es `RunAgain`.

## T3 — La tabla de pruebas de la solución

- **Depende de:** T2
- **Puede tocar:** `practical/domain` (`ReferenceRun` y sus estados, el puerto `ReferenceRuns`, `RowLocks`),
  `practical/infrastructure`, una migración en `db/migration/practical`, tests de `practical`
- **No puede tocar:** `Submission` (sus columnas van en T10), `application`
- **Qué hacer:** la tabla del plan con sus `CHECK`, el único parcial, la clave foránea al contenido por organización y
  `lockReferenceRun`. Las transiciones viven en la entity y no se sale de un estado final.
- **De T2:** `round` va de 1 a 3 (la 3 repite la primera cuando cambió la imagen; `SourceRef.ReferenceKey`, §11 n.º 689) y
  `run_started_at` se reescribe con cada trabajo: es la del que dio las cantidades (n.º 688).
- **De T2 (n.º 690):** suma `run_finished_at`, el fin del trabajo que dio las cantidades, junto a `run_started_at` y
  reescrito con cada uno.
- **Listo cuando:** dos `QUEUED` del mismo desafío chocan y de dos organizaciones no; los valores más largos entran
  en sus columnas; cada transición inválida lanza + gate.
- **Roturas mínimas:** único sin `organization_id`; dejar pasar de `SUPERSEDED` a `PASSED`.
- **Evidencia (2026-12-23), todo comprobado**; cada rotura se probó a mano y dio rojo ese test:

| Criterio | Test | Roturas que atrapa |
|---|---|---|
| Una sola en cola, por organización; con contenido | `PruebasDeSolucionTablaIT.una_sola_en_cola…` | Único sin `organization_id`; sin clave foránea |
| Los valores más largos entran | `.los_valores_mas_largos_entran…` | `reason` de 99 |
| La base rechaza lo que la prueba no puede ser | `.la_tabla_rechaza…`, `.dos_pruebas_no_comparten…` | Sacar cada `CHECK` y el único de la clave |
| Las consultas de T7, T9 y T10 | `.las_consultas_separan…`, `.las_que_esperan_su_hora…` | Barrido sin mirar la hora |
| El bloqueo relee y bloquea | `.el_bloqueo_relee…`, `.con_seis_hilos…` | Bloquear sin releer; sacar el `@Lock` |
| Cada transición inválida lanza | `ReferenceRunTest` | Salir de un final; sin topes; avanzar sin encolar |
| Publicar pide dos vueltas | `.para_publicar_no_aprueba_con_una_sola_vuelta` | Sacar la vuelta mínima |
| Decide la corrida de la vuelta en curso | `.una_vuelta_encolada_y_sin_correr…`, `.sin_haber_corrido…` | No mirar que haya corrido |
| Solo aprueba lo que terminó | `.una_corrida_que_no_termino…` | No mirar `COMPLETED` |
| Ídem, con una falla de la máquina | `.un_aviso_repetido_de_una_falla_de_la_maquina…` | `nextJob` sin mirar la clave |
| Horas en microsegundos; fallar sin encolar | `.las_horas_se_recortan…`, `.dar_por_fallida_vale…` | No recortar; exigir el trabajo encolado |
| Listas de `purpose` y `status` en la base | `.la_tabla_rechaza…` | Sacar cada lista |
| Un aviso viejo o repetido no cambia nada | `.un_aviso_repetido…`, `.el_mismo_trabajo_repetido…` | No mirar la clave; pisar con otro contenido |
| Cantidades, imagen y horas del mismo trabajo | `.lo_anotado_es_de_la_ultima_corrida` | Conservar la imagen anterior |

## T4 — El worker arma la solución

- **Depende de:** `grading/T7g` mergeada
- **Puede tocar:** `grader/` (`archive/ProjectAssembler`, `worker/JavaCorridor`, `worker/Corridor` y `JobCycle` solo si
  hace falta pasar el dato) y sus tests
- **No puede tocar:** `runner`, el protocolo, `backend/`
- **Qué hacer:** "Plan de corrida" del plan. La regla de qué se toma del archivo de pruebas sigue en un solo punto, con
  el modo como parámetro. Los límites se cuentan después de juntar.
- **Listo cuando:** 5 y 6 + en contenedor, una solución que aprueba y un `main` sin tocar que no + gate.
- **Roturas mínimas:** copiar `reference/` con `schema` 1 (falla 6); dejar el prefijo; contar los límites antes.

- **Evidencia (2026-12-24), todo comprobado**; cada rotura se probó a mano y dio rojo ese test. §11 n.º 740 a 744.

| Criterio | Test | Rotura que atrapa |
|---|---|---|
| 5 | `ProjectAssemblerTest.la_solucion_va_encima_de_main…`, `.la_solucion_gana…`; en contenedor, `SolucionDeReferenciaIT` | Dejar el prefijo; que `main` le gane a la solución |
| 5, mayúsculas de `reference/` | `.la_carpeta_de_la_solucion_se_reconoce_con_cualquier_mayuscula` | Sacar el `toLowerCase` de `isReference` |
| 5, archivo sobre carpeta | `.un_archivo_de_la_solucion_donde_main_tiene_una_carpeta_se_rechaza` | Juntar sin mirar las carpetas de `main` |
| 5, carpeta con otras mayúsculas | `.una_carpeta_de_la_solucion_con_otras_mayusculas…`, `.las_mayusculas_de_main_tampoco_importan` | Rechazar solo el archivo sobre carpeta; comparar lo reemplazado con mayúsculas |
| 5, solo cuenta lo que iba a viajar | `.lo_de_main_que_no_viaja_no_cuenta_como_perdido` | Sacar `isStudentSource` de `overlay` |
| 5, sin `.java` | `.sin_un_java_de_la_solucion…`, `JavaCorridorTest.el_ciclo_le_pide_la_solucion…` | Sin `REFERENCE_EMPTY`; el ciclo sin pasar el modo |
| 6 | `.en_una_entrega_ningun_archivo_de_la_solucion…` | Copiar `reference/` con `schema` 1 |
| 6, el plan | `JavaCorridorTest.ningun_schema_vale_sin_lo_suyo…`, `.el_plan_de_la_solucion_pide…` | No mirar `solution` en el 2; permitirla en el 1 |
| Topes juntos | `.los_topes_se_cuentan_con_main_y_la_solucion_juntos`, `.los_archivos_de_main_y_de_la_solucion…` | Contar antes de juntar |

  El test de contenedor suma 2 contenedores y unos 14 s de un hilo al paso `grader` (unos 4 s de reloj con 4 hilos).

## T5 — El worker dice la imagen y los motivos

- **Depende de:** T1, T4
- **Puede tocar:** `grader/` (`client/MonolithClient`, `job/Job`, `job/Result`, `worker/JavaResults`, `worker/JobCycle`,
  `container/DockerApi` y `ContainerRunner` para leer el identificador de la imagen que corrió) y sus tests
- **No puede tocar:** `runner`, `backend/`
- **Qué hacer:** `contract`, `image`, `reason` y `KILLED_AFTER_START` del plan. **Primero** comprobar qué trae el campo
  `Image` del contenedor en los dos almacenes de Docker, y anotarlo en §12; frenar el arranque con el que no es
  containerd. La imagen sale de la inspección **del contenedor**, no de la
  configuración: una etiqueta puede haber cambiado. Las líneas de `stderr` que ya explican el motivo quedan.
- **Listo cuando:** 4, 7 y la parte del worker del 41 + el 15 en contenedor (biblioteca que falta, `@Disabled` de
  clase, informe grande) + gate.
- **Roturas mínimas:** mandar siempre los campos (falla 4 contra un monolito viejo); tomar la imagen de la
  configuración; perder un motivo de la tabla; informar `KILLED_AFTER_START`
  sin `compiled`, con un 70 o un 255, o contra un monolito viejo.
- **Aviso:** la n.º 484 no cambia: esas salidas siguen sin cobrarse, solo se dice el motivo. Los tests que afirman "no
  deja resultado" siguen valiendo sin `contract: 2`; si alguno no se puede dejar como está, frenar y avisar.

- **Evidencia (2026-12-24), todo comprobado**; cada rotura se probó a mano y dio rojo. §11 n.º 745 a 749, medición en §12.

| Criterio | Test | Rotura que atrapa |
|---|---|---|
| 4 | `ContratoClientTest.habla_el_contrato_2_solo_si…`, `ContratoCicloTest` | Mandar siempre los campos; perder el `contract` leído |
| 4, el pedido | `MonolithClientTest.pide_trabajo_de_sus_perfiles…`, con `"contract":2` | No declararlo |
| 7 | `JavaResultsTest.una_suite_que_no_se_conto_dice_por_que` | Perder un motivo de la tabla |
| 15 | `MotivosIT` | Perder `NOT_WHOLE` |
| 41, el worker | `JavaResultsTest.morir_despues_de_compiled…`, `ContratoCicloTest` | Informarlo sin `compiled`, con 70 o 255, o a un monolito viejo |
| Imagen | `ContainerRunnerTest.la_imagen_de_la_corrida…`, `MotivosIT` | Tomarla de la configuración; mandarla sin validar |
| Almacén | `BarridoTest.con_otro_almacen_de_imagenes_no_sirve` | No exigir containerd |

  `MotivosIT` suma 2 contenedores y unos 18 s de un hilo al paso `grader` (unos 5 s de reloj con 4 hilos).

## T7 — Correr la solución, sin pantalla

- **Depende de:** T3
- **Puede tocar:** `practical/application` (`ReferenceRunService`, el oyente de `GradingFinished` para `ref:`,
  `ReferenceRunSweep`), `practical/infrastructure` (la implementación de `GradingSources` para `practical`),
  `PracticalProblem` (`reference-busy`), tests de `practical`
- **No puede tocar:** `grading`, `challenges`, `practical/api`
- **Qué hacer:** pedir, dos vueltas, la segunda del control a los 10 minutos, reintentos, `next_job_at` con la cola
  llena, cupos, `SUPERSEDED` y las dos referencias, contra `FakeGitHub` y con el
  contenido sembrado por el test, que hace de worker por HTTP. Bajar archivos, sin transacción. El oyente nunca lanza.
- **Aviso a `practical/T8`:** hay un solo `GradingSources` con `requester` `practical`; esa tarea le suma `att:` y
  `tests:` al que deja esta, no crea otro.
- **De T2:** `ReferenceVerdict.round` lee cada trabajo, y `publish` y `control` deciden. Con `REPEAT_FIRST` la corrida
  nueva usa la vuelta 3. `run_started_at` es la del trabajo que dio las cantidades.
- **De T2 (n.º 690):** `run_finished_at` sale del `finishedAt` de ese mismo trabajo (`GradingJobView`), no de la hora en que
  se cierra la prueba.
- **De T3:** se crea con `ReferenceRun.publish` o `.control` y por cada trabajo: `enqueued`; `ran` con la clave del
  trabajo (solo lo que dice algo de la solución, y las cantidades solo si aprobó) y después, en la misma transacción,
  `nextRound`, `pass`, `notPass` o `fail`; con una falla de la máquina, `nextJob` con la clave que falló. Antes de llamar
  a `ran` o a `nextJob`, con la prueba bloqueada, mirar que siga en cola y que la clave sea `requestKey()`: un aviso de
  un trabajo viejo se ignora (la entity lanza, y el oyente no puede). `ran` devuelve falso si el aviso está repetido.
  **Lo anotado de la vuelta anterior (imagen y cantidades, para `publish`) se lee ANTES de llamar a `ran`: lo pisa.**
  Las consultas ya están en `ReferenceRuns` (esta tarea no toca `domain`): para el barrido, una de las que tienen un
  trabajo por encolar y ya es su hora, y otra de las ya encoladas; el cupo de 5 es `countByStatusAndRequestedByIsNotNull`.
  Con dos pedidos a la vez la base deja uno (`practical_reference_run_queued_key`).
- **El reloj del servidor puede retroceder durante una corrida:** el fin queda antes que el comienzo y `ran` lanza. Se
  trata como falla de la máquina (`nextJob`; sin trabajos, `fail` con `GRADER_FAILED`), así la prueba no queda en cola
  para siempre con entregas esperándola.
- **Listo cuando:** 12, 13, 14, 16 a 18, 38 y la segunda vuelta del 40 + gate.
- **Roturas mínimas:** no bloquear el contenido al pedir (dos pruebas con dos hilos); poner al docente como alumno del
  trabajo; dar `reftests:` como código; que un `SUPERSEDED` se cierre como `PASSED`; oyente apagado (tiene que
  alcanzar el barrido); dar por fallida una prueba porque la cola estaba llena.
- **Evidencia (2026-12-23), todo comprobado** en tests de integración, contra `FakeGitHub` y con un worker por HTTP;
  cada rotura se probó a mano y dio rojo ese test. Va en dos pull requests (pedir; correr solo).

| Criterio | Test | Roturas que atrapa |
|---|---|---|
| 12 | `PedidoDePruebaDeSolucionIT.sin_verificar_es_409…`, `.dos_pedidos_a_la_vez…` | No bloquear el contenido; el docente como alumno del trabajo; no devolver la que está en curso |
| 13 | `.el_undecimo…`, `.el_sexto…` | Sin cupo por hora; sin cupo en curso |
| 13, cola llena | `.con_la_cola_llena_el_docente…` | — |
| 14 | `PruebaDeSolucionIT.aprueba_con_dos_corridas…`, `.con_cantidades_distintas…`, `.si_cambia_la_imagen…` | No comparar las cantidades; no repetir por cambio de imagen |
| 16 | `.una_falla_de_la_maquina…`, `.con_la_cola_llena_la_segunda_vuelta…` | Sin barrido; dar por fallida por cola llena |
| 17 | `.si_el_contenido_cambia…` | Cerrar como aprobada una reemplazada |
| 18 | `.aprueba_con_dos_corridas…` | — |
| 38 | `PedidoDePruebaDeSolucionIT.las_referencias_de_la_prueba…` | Dar la rama de pruebas como código |
| 40, segunda vuelta | `PruebaDeSolucionIT.un_control_que_no_aprueba…` | Sin los 10 minutos |
| Oyente: nunca lanza, repetirlo no cambia nada, se reconstruye | `.si_el_oyente_falla…`, `.el_mismo_aviso_repetido…` | Oyente apagado |
| 13, reemplazadas con trabajo en la cola | `PedidoDePruebaDeSolucionIT.cambiar_la_version_no_libera…`, `.el_cupo_se_libera…` | No contar las reemplazadas; contar las terminadas; no contar las tomadas |
| 13, con pedidos a la vez | `.con_pedidos_a_la_vez…` | Contar el cupo antes de encolar |
| Conexión activa y misma cuenta | `.con_la_conexion_desactivada…` | Sin cada filtro |
| La tarea se dispara | `PruebaDeSolucionIT.la_tarea_queda_programada…` | El job sin llamar al barrido; sin `@Scheduled` |
| Un error no frena al resto | `.una_prueba_que_falla_no_frena…` | Sin el `try` por prueba |
| Reloj que retrocede; corredor muerto | `.si_el_reloj_retrocede…`, `.un_corredor_que_muere…` | Sin mirar el reloj; perder el motivo |

- **Para las que siguen:** `ReferenceRunService.request` no revisa quién pide (lo hace T9). Los controles automáticos,
  con sus 10 minutos desde el anterior (`next_job_at`), los crea T10. `practical/T8` suma `src:` y `tests:` a
  `PracticalGradingSources`.

## T8 — Enchufar el corredor y repetir en Linux nativo

- **Depende de:** T4, T5; y, si `practical/T8` ya está, su condición sobre `KILLED_AFTER_START` o T10
- **Puede tocar:** `grader/` (`GraderMain.corridor()`, tests), `docs/specs/grading/tareas.md`
- **No puede tocar:** `backend/`, nada de producción
- **Qué hacer:** enchufar `JavaCorridor` y repetir en Linux nativo lo que hoy se midió en Docker Desktop (el punto 4
  de "Antes de habilitar el worker" y los criterios 20 a 28 de `docs/specs/grading/spec.md`).
- **Listo cuando:** los tests en contenedor pasan en Linux nativo con la imagen real + gate + una muerte que no se cobra
  nunca es 0: antes de enchufar el corredor está en verde el test de `practical/T8` o el de T10 que lo dice.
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
- **De la revisión de T2:** si las dos vueltas para publicar caen en días distintos y la cantidad depende de la fecha, la
  prueba queda `NOT_PASSED` con `UNSTABLE_TEST_COUNT` aunque solo cambió la fecha. No toca a ningún alumno y se arregla
  probando de nuevo: el mensaje al docente para ese motivo le dice que vuelva a probar.
- **De la revisión de T7:** el cupo de 5 pruebas en curso es por organización y la cola es de 100 para todas: revisarlo
  al llegar a 10 organizaciones con prácticos, que serían 50 lugares.
- **De la revisión de T4:** la prueba puede volver `REJECTED` con `REFERENCE_EMPTY` o con `REFERENCE_HIDES_FOLDER`
  (`PLAN.md` §11 n.º 744): el docente tiene que ver los dos, cada uno con qué corregir en `tests/reference/`.
- **Listo cuando:** 15 (lo que ve el docente) y 19 a 23 (sin `REFERENCE_SAME_AS_MAIN`) + gate con el backend completo.
- **Roturas mínimas:** mirar la última prueba sin comparar la versión (falla 21); no bloquear el contenido en
  `notReadyReason` (falla 22 con hilos); dejar leer al alumno.

## T10 — Comparar las entregas

- **Depende de:** T9, `practical/T8` (con su condición sobre `KILLED_AFTER_START`)
- **Puede tocar:** `practical` (`Submission` y sus columnas con su migración, el oyente y `PracticalGradingSweep`, la
  consulta de entregas en cola), tests
- **No puede tocar:** `challenges`, `grading`, `Score`, `practical/api`
- **Qué hacer:** "Comparar" del plan, con el motivo en `Submission.fail`. Las dependencias de `CountCheck` se leen con
  el contenido y la entrega bloqueados. Comprobar que el contenedor corre en UTC.
- **De T2:** `CountCheck.decide` toma también `INFRA_FAILED` (fila 0): el reintento de `practical/T8` pasa por ahí.
  `WaitControl` puede llegar **con** una prueba esperada ya terminada (fila 7, criterio 47): hay que reemplazar
  `waiting_run_id` por el control nuevo, sin encolar la entrega ni gastar un trabajo. `RunAgain` vacía `waiting_run_id`.
  `UsualGrade` y `Zero` traen la cantidad esperada para `suite_checks` (la de la fila 6 es la reciente más cercana).
  La prueba esperada entra solo terminada (`PASSED`, `NOT_PASSED` o `FAILED`): una `SUPERSEDED` no debería existir con
  el contenido congelado.
- **De T3:** `suite_checks` admite 50 suites (`ContentRules.MAX_SUITES`), con un `CHECK` de 65.536 bytes y su test en el
  límite (50 suites con ids de 64 y motivos de 100 ocupan unos 12.500).
- **De T2 (n.º 690):** `Run` y `Passed` llevan comienzo y fin: `startedAt` y `finishedAt` de `GradingJobView` (ya los expone
  `grading.spi`) y `run_started_at` y `run_finished_at`. `RunAgain` llega también por una entrega que cruzó las 00:00, sin
  control esperado; sin trabajos es `DAY_CHANGED_WHILE_RUNNING`. Suma a lo que hay que cumplir los criterios 48 y 49.
- **De la revisión de T2:** con una suite repetida en el resultado, `CountCheck` contesta `UsualGrade` pero `Score.of` no
  pone nota (devuelve vacío). Ese vacío es falla de la máquina: otro trabajo y, sin trabajos, `FAILED` con
  `GRADER_FAILED`. Con su test.
- **Listo cuando:** 24 a 32, 39 a 41 y 46 a 49 + un aviso en el registro (`WARN`) cuando una entrega pide su cuarto
  control seguido, con su test (con el reloj mal puede pedir muchos, uno detrás de otro) + un test de que una muerte que no se cobra (`REJECTED` `KILLED_AFTER_START`) nunca es 0, por ningún camino que ponga
  nota + los tests de `practical/T8` sin cambiar lo que afirman + gate.
- **Roturas mínimas:** poner la nota sin confirmar; pedir un control por entrega (20 a la vez con hilos); no saltear
  las que esperan en el barrido (150); corregir dos veces la misma; recalcular una nota ya puesta; pedir
  otro control en vez de correr la entrega (39 no termina); hacer heredar un control desaprobado (40); poner
  0 a la tercera muerte (41).
- Si pasa de 400 líneas: primero comparar y esperar, después 39 a 41.

- **De la revisión de T7:** una prueba vieja en cola ocupa el lugar único del desafío: antes de crear el control
  automático hay que reemplazarla (con su bloqueo), o el alta choca con el índice.
- **De la revisión de T7:** los controles automáticos no gastan el cupo de 5: una sola organización con muchos desafíos
  podría llenar la cola. Hace falta un tope de pruebas en cola para toda la instalación, con su test; la revisión
  propone 50 y el número lo decide el dueño.

## T11 — Lo que ve cada uno

- **Depende de:** T10
- **Puede tocar:** `practical/api`, `practical/application` (lectura de entregas), tests, `docs/mapa-funcionalidades`
- **No puede tocar:** cómo se pone la nota, `campus`, `grading`
- **Qué hacer:** respuestas distintas para el alumno y el personal, con cantidades, motivos y `gradeNotice`.
- **Listo cuando:** 33, 34 y 36 (en `practical`), sin las notas del código + un test que fija **todos** los campos de
  la respuesta del alumno, así uno nuevo lo hace fallar + gate.
- **Roturas mínimas:** motivo o cantidad en la respuesta del alumno; `counted` distinto según el motivo; sacar el
  aviso.

## T12 — Circuito completo y cierre

- **Depende de:** T8, T11, T13, T14
- **Puede tocar:** tests de `practical`, `grading.min-worker-contract` en `application.yml` y `application-test.yml`,
  `docs/mapa-funcionalidades`, `docs/specs/grading/{plan,tareas}.md` ("Riesgos" y "Antes de habilitar el worker"),
  `docs/specs/practical/plan.md` (huecos n.º 4)
- **No puede tocar:** clases de producción; si algo falla, avisa
- **Qué hacer:** con la app en `local` y el worker real: verificar, probar la solución, publicar, una entrega buena, una
  mala, una con menos pruebas y una que se mata sola. Fijar `grading.min-worker-contract` en 2 en
  `application.yml` y en 1 en `application-test.yml`. Pasar los puntos 3, 5, 6 y 7 de "Antes de habilitar el worker" a hechos, cada uno con su test, y escribir en "Riesgos" de `grading` lo que
  la spec dice que no garantiza.
- **Mapa atrasado desde T1:** `docs/mapa-funcionalidades/correccion-automatica.md:25` muestra `POST /claims` sin
  `contract` (ni en el pedido ni en la respuesta), y su resultado (línea 29) sin `image` ni el motivo por suite.
- **Listo cuando:** 18, 36 y 37 de punta a punta + la lista sin puntos abiertos + gate.
- **Evidencia:** lo que respondió la API en cada paso, como alumno y como docente.

## T13 — El aviso en `challenges`

- **Depende de:** ninguna; no en paralelo con las tareas de `challenges-notas`
- **Puede tocar:** `challenges/api` (`ResultResponse`, `AttemptResponse`, sus controllers), `challenges/application`
  (`ResultService`, `ResultDetails`, `AttemptService`, `AttemptDetails`) y `GradeNotice` en `domain/rules`, tests de
  `challenges`, el mapa (`resultados.md`, `intentos.md`). **Cambio mínimo autorizado por la coordinación el 2026-12-23.**
- **No puede tocar:** la nota, el cierre, `challenges/spi`, la base, otros módulos
- **Qué hacer:** "`challenges`: el aviso" del plan.
- **Listo cuando:** 36 en las dos respuestas, con `ContenidoPractico` + los tests de `challenges` sin cambios + gate.
- **Roturas mínimas:** no mirar el tipo (falla el teórico); mandárselo al alumno dueño; ponerlo sin nota.
- **Evidencia (2026-12-23), criterio 36 en `challenges` comprobado** (por la API, en `AvisoOrientativoIT`); cada rotura se
  probó a mano:

| Criterio 36 | Test (`AvisoOrientativoIT`) | Rotura que atrapa |
|---|---|---|
| El personal lo ve en las dos respuestas | `el_personal_ve_el_aviso_junto_a_la_nota_de_un_practico` | No ponerlo nunca |
| El alumno no recibe el campo | `el_alumno_no_recibe_el_campo_en_ninguna_respuesta` | Mandárselo al alumno dueño |
| Un teórico no | `un_teorico_y_un_practico_sin_nota_no_lo_traen` | No mirar el tipo |
| Un práctico sin nota no | `un_teorico_y_un_practico_sin_nota_no_lo_traen` | Ponerlo sin nota |

  Las entregas de `practical` (la tercera respuesta del criterio) son de T11: hoy `practical` no tiene ese endpoint.

## T14 — Destrabar un intento

- **Depende de:** T11
- **Puede tocar:** `practical` (`api`, `application`, `Submission`, `SourceRef`, `PracticalAccess`, una migración para el
  tope de 9 y quién la pidió), tests, `docs/mapa-funcionalidades`
- **No puede tocar:** `challenges`, `grading`, las 5 entregas del alumno
- **Qué hacer:** "Destrabar un intento" del plan.
- **Listo cuando:** 42 a 45 + gate. El 43 con el retiro deshecho espera a `courses/T8`; sin ella, se prueba hasta archivar y
  se anota.
- **Roturas mínimas:** no bloquear el espacio (docente contra alumno, con hilos); elegir la última por número; dejar
  repetir con otra en cola o con nota; que el alumno llegue a la sexta; llamar a `complete` con algo bloqueado; no
  mirar el intento después del bloqueo (45); dejar entregar al alumno tras dos muertes (44); dejar
  pasar a un docente de solo lectura.

# Segunda entrega

Después de T12. Se detallan al empezarlas; lo de abajo fija lo que no se puede perder.

## T6 — Notas del código, en el corredor

- **Depende de:** T12
- **Puede tocar:** `grader/` (`runner/CodeNotes`, `runner/Runner`, `worker/JavaCorridor`, `worker/JavaResults`), sus tests
- **No puede tocar:** `backend/`, `container/`, el margen de 30 s ni sus tests, la forma en que se calculan los puntos
- **Qué hacer:** **primero medir**, con el perfil de 256 MB y con el máximo, en Linux nativo: cuánto tardan el arranque y
  la compilación, cuánto el análisis de un proyecto chico y de uno en el límite de tamaño, y qué proceso muere sin
  memoria. Con eso se fija el tope (hasta 8 s, dentro de los 20 de arranque) y se anota en §12. Si no entra, se frena y
  se avisa: no se agranda el margen. Después, `CodeNotes` con sus tests, y por último el protocolo. Son dos o tres PR.
- **Listo cuando:** 8 a 11 + los tests de puntos y del margen sin cambios + en contenedor, el alumno que escribe notas
  falsas, el análisis que se cuelga y el que se queda sin memoria + gate.
- **Roturas mínimas:** decidir por el nombre sin resolverlo (falla el `halt()` propio); analizar después de `compiled`;
  no mirar cuánto arranque queda; sacar el `--processor-path` vacío (corre el plugin plantado); que una falla del
  análisis corte la corrida.

## T15 — Notas del código, hasta el docente

- **Depende de:** T6
- **Puede tocar:** `grading` (el campo `notes`, `contract: 3`, su migración), `grader/client` y `job`, `practical`
  (guardar, restar las de la solución, mostrar al personal), sus tests
- **Qué hacer:** `notes` del contrato, compatible como en T1, y `reviewNotes`. Dos PR: contrato y pantalla del docente.
- **Al pasar a la versión 3:** `WorkerContract` contesta la versión del monolito a quien declaró **2 o más**, no a quien
  declaró la del monolito: un worker de la 2 sigue recibiendo el campo. El worker nuevo compara "3 o más" para las notas.
  `min-worker-contract` hoy admite de 1 a `WorkerSettings.CONTRACT`: subir la constante también lo abre hasta 3.
- **Listo cuando:** el tope de 24 y la forma de cada campo, 34 completo, y el test de todos los campos del alumno sin
  cambios + gate.

## T16 — Lista "para mirar"

- **Depende de:** T15
- **Puede tocar:** `practical` (`api`, `application`, su consulta y su índice), tests, mapa
- **Listo cuando:** 35 y el aviso del 36 en esa respuesta + gate. **Rotura:** ordenar por cantidad de notas.

## T17 — Controles de más

- **Depende de:** T12
- **Puede tocar:** `practical` (la verificación y `CountCheck`), tests
- **Qué hacer:** `REFERENCE_SAME_AS_MAIN`. Mirar variaciones de más de un día **solo si** el uso muestra 0 injustos que la
  regla del mismo día no evita: un cambio por la fecha no puede contar como inestable.
- **Listo cuando:** la segunda parte del 23 + gate.
