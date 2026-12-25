# Tareas: corregir, anular y planilla

**T1, T10, T2 y T3 aprobadas por el dueño el 2026-12-24;** las demás, todavía no. Identificador para el gate: `challenges-notas/T<n>`. Cada tarea es un pull
request de unas 400 líneas con sus tests.

| Entrega | Tareas | Para qué |
|---|---|---|
| **1. Corregir** | T1 → T10 → T2 → T3 → T9 | Lo que hace falta **antes de usar prácticos que deciden una aprobación**. Hasta T3 ya sirve para los teóricos |
| 2. Anular y avisar | T4 → T5 (después de T3) | |
| 3. Planilla | T6 → T7 → T8 (después de T3) | |

**Con `grading-confianza`:** su T13 (el aviso en `challenges`) ya está en `develop`. T9 espera a su T14 y a `practical/T8`.

La fecha de cada migración tiene que ser posterior a la última de `develop` al juntar (hoy `V202612240100`).

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo.
Cada criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que
ya existen.

## T1 — `economy` ajusta las monedas de una liquidación

- **Depende de:** ninguna
- **Puede tocar:** `economy`, su migración, sus tests
- **No puede tocar:** `challenges`, `Settlement`, la regla de saldo no negativo
- **Riesgo:** alto, monedas; lectura completa
- **Qué hacer:** `ChallengeStakes.adjust` como en `plan.md`, con `lifeOutcome` solo `UNTOUCHED`, y su constancia.
- **Listo cuando:** lo económico de los criterios 8, 9 y 13 y las filas de la tabla de monedas que llegan a `economy`
  (sube, baja, vuelve a aprobar, saldo gastado, saldo máximo), la cuenta cerrada de quien cursa que se reabre, la misma revisión repetida, y un gasto a la vez con hilos
  reales + `EconomyInvariants` + gate en verde.
- **Evidencia:** `AjusteDeLiquidacionIT`; roturas: no cortar en el saldo, no dejar constancia sin movimiento, no restar lo
  ya pagado, no asegurar la cuenta antes de ajustar.
- **Tamaño estimado:** 320 líneas.
- **Estado (2026-12-24):** hecha. Evidencia en `AjusteDeLiquidacionIT` (22 pruebas). Los criterios 8, 9 y 13 solo en lo de `economy`; el pedido, la vista previa y el permiso son de T3.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| Sube: cobra lo que no había cobrado | `sube_lo_que_no_habia_cobrado` | ninguna rotura propia probada (no hay nada pagado ni tope en juego) | comprobado |
| Baja sin gastar | `baja_sin_haber_gastado_y_saca_todo` | no restar lo ya pagado | comprobado |
| Baja con el saldo gastado; el saldo nunca negativo | `baja_con_el_saldo_gastado_y_saca_solo_lo_que_hay` | no cortar en el saldo | comprobado |
| Vuelve a aprobar: cobra solo lo que le sacaron | `vuelve_a_aprobar_y_cobra_solo_lo_que_le_habian_sacado` | no restar lo ya pagado | comprobado |
| 40→45 con 50 ganados en otro lado: 0; después 30 | `lo_ganado_en_otro_desafio_no_se_toca_y_al_volver_cobra_treinta` | no cortar en el saldo | comprobado |
| Otro intento aprueba: cobra lo que falta | `otro_intento_del_desafio_cobra_solo_lo_que_falta` | no restar lo ya pagado | comprobado |
| Saldo en el máximo: no entra nada | `con_el_saldo_en_el_maximo_no_entra_nada_y_queda_la_constancia` | no cortar en el máximo; sin constancia | comprobado |
| El que el máximo había cortado pierde solo lo que cobró (90→40) | `baja_el_que_el_maximo_habia_cortado_y_saca_lo_que_de_verdad_pago` | no restar lo ya pagado | comprobado |
| Aprobado nunca saca | `aprobado_nunca_saca_aunque_corresponda_menos_de_lo_pagado` | dejar que aprobado saque | comprobado |
| Misma revisión: no mueve; otro contenido, 409 | `la_misma_revision_no_mueve_de_nuevo_y_con_otro_contenido_es_409` | no comparar el contenido | comprobado |
| Constancia aunque no mueva | `una_revision_que_no_movio_nada_queda_hecha` | dejar constancia solo con movimiento | comprobado |
| Reabre la cuenta cerrada de quien cursa | `reabre_la_cuenta_cerrada_de_quien_cursa` | no asegurar la cuenta | comprobado |
| Retirado o cohorte archivada: 409 y nada cambia | `con_el_alumno_retirado_o_la_cohorte_archivada_es_409_y_no_cambia_nada` | aceptar la cerrada si no mueve | comprobado |
| Gastar antes o después | `un_gasto_antes_del_ajuste_le_deja_menos_para_sacar`, `un_gasto_despues_del_ajuste_ya_no_alcanza` | leer el saldo antes del bloqueo | comprobado |
| Liquidar a la vez | `liquidar_otro_intento_a_la_vez_no_pisa_el_saldo` | no restar lo ya pagado (ninguna rotura propia del orden la hace fallar sola) | comprobado |
| Dos revisiones y la misma dos veces a la vez | `dos_revisiones_a_la_vez_no_sacan_dos_veces`, `la_misma_revision_dos_veces_a_la_vez_deja_un_solo_asiento` | leer lo pagado o la constancia antes del bloqueo | comprobado |
| Cierre diario antes o después | `si_el_cierre_diario_llega_antes_el_ajuste_es_409`, `si_el_ajuste_llega_antes_que_el_cierre_diario_entran_los_dos` | ninguna rotura propia probada | comprobado |
| La hora es la de después del bloqueo | `la_hora_es_la_de_despues_del_bloqueo` | tomar la hora antes | comprobado |
| Un pedido mal armado no entra | `un_pedido_mal_armado_no_entra` | sacar la regla de desaprobado con monedas; sacar la de negativo y decimales | comprobado |
| Un intento es de una sola cuenta: liquidado, recuperado o ajustado en otra, no se toca | `el_liquidado_en_otra_cuenta_no_se_ajusta`, `el_recuperado_en_otra_cuenta_no_se_ajusta`, `el_ajustado_en_una_cuenta_no_se_mueve_en_otra` | una por caso: no mirar las liquidaciones, las recuperaciones o los ajustes; no mirar al liquidar ni al recuperar | comprobado |

Roturas que probó además la revisión: pagar solo si el intento ya tenía algo pagado (cae `sube_lo_que_no_habia_cobrado`)
y reabrir la cuenta sin preguntar (cae `si_el_cierre_diario_llega_antes_el_ajuste_es_409`).

## T10 — `economy` ajusta las vidas

Va después de T1; lleva el 10 para no cambiar los números que ya cita `grading-confianza`.

- **Depende de:** T1
- **Puede tocar:** `economy`, su migración, sus tests
- **No puede tocar:** `challenges`, `Settlement`
- **Riesgo:** alto, vidas; lectura completa
- **Qué hacer:** `lifeOutcome` en `adjust`, y `keepLife` con el motivo `ALREADY_PASSED` en `settle`.
- **Listo cuando:** lo de vidas de los criterios 10, 15, 30 y 32 + los tests actuales sin tocarlos + `EconomyInvariants` +
  gate en verde.
- **Evidencia:** `AjusteDeVidasIT`; roturas: sacar la vida que liberó un retiro, pasar el máximo, sacar una reservada.
- **Tamaño estimado:** 280 líneas.
- **Estado (2026-12-24):** hecha. Evidencia en `AjusteDeVidasIT` (22 pruebas). Los criterios 10, 15, 30 y 32 solo en lo de
  `economy`; decidir cuándo pedir cada cosa es de T2 a T4.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 10: la perdida se recupera; en el máximo no, y no es error | `el_que_la_habia_perdido_la_recupera_al_aprobar`, `con_las_vidas_en_el_maximo_no_la_recupera_y_no_es_error` | pasar el máximo | comprobado |
| 10: con vida en juego y desaprobado, la pierde; sin libres, nada | `el_aprobado_con_vida_en_juego_la_pierde_al_desaprobar_y_en_el_mismo_ajuste_las_monedas`, `sin_una_vida_libre_no_saca_la_que_esta_en_juego` | sacar una reservada | comprobado |
| 10: ir y volver nunca mueve más de una | `ir_y_volver_nunca_suma_ni_resta_mas_de_una` | no sumar los ajustes anteriores | comprobado |
| 10: la que liberó un retiro no se saca | `la_que_libero_un_retiro_no_se_saca`, `sin_una_vida_jugada_no_se_mueve_nada` | tratar cualquier reserva liberada como aprobada | comprobado |
| 15: anular devuelve la perdida | `anular_el_que_la_habia_perdido_la_devuelve` | rechazar `NOT_LOST` desaprobado (la probó la revisión) | comprobado |
| 30: recuperación, se saca y se devuelve, sin monedas | `el_de_recuperacion_pierde_la_que_dio_y_la_vuelve_a_dar`, `el_de_recuperacion_que_no_habia_dado_la_da_al_aprobar_hasta_el_maximo`, `el_de_recuperacion_que_no_sumo_en_el_maximo_no_pierde_ninguna`, `el_de_recuperacion_no_saca_una_vida_en_juego` | no mirar la constancia de recuperación; pasar el máximo; sacar una reservada | comprobado |
| 32: `keepLife` libera sin perder y corregir no la mueve | `con_keep_life_la_reserva_se_libera_sin_perderla`, `con_keep_life_el_aprobado_cobra_y_queda_como_aprobado` | que `keepLife` cobre | comprobado |
| Misma revisión; otra vida, 409 | `la_misma_revision_no_mueve_de_nuevo_y_con_otra_vida_es_409` | repetida sin la vida | comprobado |
| Pedido contradictorio | `un_pedido_que_no_puede_ser_no_entra` | no validar la combinación | comprobado |
| Aviso de vidas agotadas | `sacar_la_ultima_vida_avisa_que_se_agotaron` | avisar solo con `CHALLENGE_DEBIT` (la probó la revisión) | comprobado |
| Un intento de recuperación es de una sola cuenta | `el_de_recuperacion_de_otra_cuenta_no_mueve_vidas` | no mirar la cuenta al ajustar | comprobado |
| Ajuste solo de vida después del cierre diario: 409 | `solo_la_vida_despues_del_cierre_diario_es_409` | sacar el control de cuenta abierta de `adjust` | comprobado |
| Carreras con hilos reales | `dos_revisiones_a_la_vez_no_sacan_dos_vidas`, `reservar_la_ultima_antes_del_ajuste_la_deja`, `reservar_despues_del_ajuste_ya_no_encuentra_vida` | no sumar los ajustes; sacar una reservada | comprobado |

## T2 — El premio y la vida se deciden al cerrar

- **Depende de:** T10
- **Puede tocar:** `challenges` (`domain`, `application`, migración), sus tests
- **No puede tocar:** `api`, otros módulos
- **Riesgo:** alto, migración y lo que paga un cierre
- **Qué hacer:** `revision`, `unrecovered_coins` y la tabla de revisiones; *lo que corresponde* como regla pura, y al
  cerrar, el premio y la vida según si otro intento normal está aprobado en ese momento. Sin endpoints.
- **Listo cuando:** criterios 31 y 32 en lo que es de cerrar + los tests actuales en verde sin tocarlos + gate en verde.
- **Evidencia:** `PremioAlCerrarIT`; roturas: mirar solo si había aprobado al abrir, contar uno de recuperación como
  aprobado.
- **Tamaño estimado:** 340 líneas.
- **Estado (2026-12-24):** hecha. Evidencia en `PremioAlCerrarIT` (9 pruebas) y `PrizeDueTest` (4). Todavía no hay
  corrección: las pruebas escriben en la base el cambio de la nota del otro intento. Los criterios 31 y 32 con una
  corrección de verdad son de T3.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 31: se bajó el aprobado y el abierto aprueba: paga | `si_el_que_estaba_aprobado_se_bajo_el_abierto_que_aprueba_paga` | mirar solo lo de al abrir; no reescribir `rewards_suppressed` | comprobado |
| 31: y si desaprueba, no pierde vida | `si_el_que_estaba_aprobado_se_bajo_el_abierto_que_desaprueba_no_pierde_una_vida` | ninguna rotura propia (no la puso al abrir) | comprobado |
| 32: se subió otro y el abierto desaprueba: la vida vuelve | `si_otro_se_subio_a_aprobado_el_abierto_que_desaprueba_no_pierde_la_vida` | liquidar sin `keepLife`; mirar solo lo de al abrir | comprobado |
| 32: y si aprueba, no paga | `si_otro_se_subio_a_aprobado_el_abierto_que_aprueba_no_paga` | mirar solo lo de al abrir | comprobado |
| Uno de recuperación no cuenta como aprobado | `uno_de_recuperacion_aprobado_no_le_quita_el_premio_a_uno_normal` | contarlo | comprobado |
| Uno de recuperación cierra con un normal ya aprobado | `uno_de_recuperacion_cierra_con_el_desafio_ya_aprobado_por_uno_normal` | sacar `!attempt.isRecovery()` del cierre | comprobado |
| El premio resta lo no recuperado de los otros, sin centavos | `el_premio_descuenta_lo_no_recuperado_de_los_otros`, `PrizeDueTest` | no restarlo | comprobado |
| Decide después del bloqueo del resultado (hilos) | `decide_con_lo_que_dejo_quien_tenia_el_resultado` | mirar solo lo de al abrir | comprobado |
| El historial solo se inserta | `el_historial_de_revisiones_no_se_cambia_ni_se_borra` | ninguna rotura probada (es el trigger de la migración) | comprobado |

## T3 — Corregir una nota

- **Depende de:** T1, T10, T2
- **Puede tocar:** `challenges`, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto; lectura completa
- **Qué hacer:** `GradeCorrector`, `POST corrections` con `preview`, permiso, `AttemptCorrected`, `GET revisions`.
  `gradeNotice` en lo nuevo, y en `GradeNotice` que la nota del docente no lo lleva.
- **Listo cuando:** criterios 7 a 13, 18, 19, 20, 23, 24, 25 y 29 a 33, toda la tabla de monedas, y el 28 sin la planilla + un test del nodo que se abre y se cierra + probado con
  la app levantada + gate en verde.
- **Evidencia:** `CorregirNotaIT`, `CorregirPracticoIT`, `CorregirConcurrenteIT`; roturas: mover monedas sin cambio de
  veredicto, restar lo no recuperado del mismo intento, no releer tras el bloqueo, no
  comparar la revisión esperada, dejar que `complete` escriba sobre un cerrado, mandarle `gradeNotice` al alumno dueño en
  las revisiones.
- **Tamaño estimado:** 620 líneas: van en dos pull requests, primero el servicio con sus tests y después los
  endpoints con `preview` y `revisions`.
- **Estado (2026-12-24), primera mitad:** hecho el servicio (`GradeCorrector`), sin endpoints. Faltan `POST
  corrections` con `preview`, `GET revisions`, probar con la app levantada y la rotura del `gradeNotice` en las
  revisiones.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 7 | `de_desaprobado_a_aprobado_paga_el_premio_da_la_experiencia_y_aprueba_el_resultado` | ninguna propia | comprobado |
| 8, 9 y la tabla de monedas | `baja_con_el_saldo_gastado_...`, `lo_ganado_en_otro_desafio_...`, `baja_sin_haber_gastado_...`, `otro_intento_cobra_solo_lo_no_recuperado_...` | restar lo no recuperado del mismo intento; mover sin cambio de veredicto | comprobado |
| 10 y el acumulado de la vida | `la_vida_perdida_se_recupera_al_aprobar_y_lo_anotado_es_el_acumulado` | anotar lo de la última revisión | comprobado |
| 11 | `sin_cambio_de_veredicto_solo_cambia_la_experiencia_...` | mover monedas sin cambio de veredicto | comprobado |
| 12 | `motivo_y_nota_fuera_de_rango_son_400`, `la_misma_nota_un_abierto_en_correccion_o_cancelado_son_409` | ninguna propia | comprobado (anulado es de T4) |
| 13 | `con_el_alumno_retirado_o_la_cohorte_archivada_...`, `con_la_cuenta_cerrada_de_quien_cursa_la_reabre_y_sigue` | no confirmar que cursa | comprobado |
| Lo ya pagado sale de los asientos de `economy`, no de `coins_awarded` | `si_el_maximo_habia_cortado_el_premio_se_saca_lo_pagado_y_no_lo_que_dice_el_intento` | calcular lo que queda desde `coins_awarded` | comprobado |
| Decisiones 708 y 709; `otherPassedAttempt` en falso | `sin_cambio_de_veredicto_el_que_cobro_conserva_...`, `la_fecha_de_aprobado_es_la_de_la_correccion_...`, `al_bajar_el_unico_aprobado_...` | recalcular siempre `rewards_suppressed`; tomar siempre el cierre del primer aprobado; fechar con el cierre del intento; contar el propio intento | comprobado |
| 18 y 19 | `repetir_contesta_lo_mismo_...`, `el_mismo_pedido_dos_veces_a_la_vez_...`, `de_dos_docentes_...` | no releer tras el bloqueo; no comparar la revisión esperada | comprobado |
| 20 | `gastar_mientras_se_corrige_...`, `si_se_corrige_antes_de_que_cierre_otro_intento_...`, `si_el_otro_intento_cierra_antes_...` | ninguna propia | comprobado |
| 23 y 24 | `el_docente_baja_la_nota_automatica_...` | que `complete` escriba sobre un cerrado | comprobado |
| 25 | `en_correccion_no_se_pone_la_nota_a_mano` | ninguna propia | comprobado |
| 28 y 29, sin planilla ni revisiones | `CorregirPracticoIT` | que el aviso no mire quién puso la nota | comprobado en lo del servicio y los `GET` de hoy |
| 30 | `el_de_recuperacion_...` (dos) | anotar lo de la última revisión | comprobado |
| 31 y 32 | `con_un_intento_abierto_lo_que_se_decide_al_cerrarlo_sale_de_la_correccion` | las de T2 | comprobado |
| 33 | `al_bajar_el_que_pago_sigue_aprobado_con_la_fecha_del_otro_...` | ninguna propia | comprobado |
| Quién corrige | `corrige_el_personal_con_papel_de_escritura_y_nadie_mas`, `ChallengesCorrectPermissionTest` | dejar corregir al administrador | comprobado |
| El nodo que se cierra y se abre | `el_nodo_siguiente_se_cierra_y_se_abre_con_la_correccion` | ninguna propia | comprobado |
| Probado con la app levantada | `e2e/tests/correccion-notas.spec.ts` | — | comprobado (2026-12-24, segunda mitad) |

**Segunda mitad (2026-12-24):** `POST corrections` con `preview` y `GET revisions`. Evidencia en `CorreccionEndpointsIT`.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| La vista previa calcula lo mismo y no cambia nada | `la_vista_previa_contesta_lo_mismo_que_corregir_y_no_cambia_nada` | no deshacer la transacción | comprobado |
| La vista previa no publica eventos | `la_vista_previa_no_publica_eventos` | publicar también en la vista previa | comprobado |
| La vista previa rechaza lo mismo | `la_vista_previa_rechaza_lo_mismo_que_corregir` | ninguna propia | comprobado |
| Un `preview` que no es `true` ni `false` es 400 y no escribe | `un_preview_mal_escrito_es_400_y_no_corrige` | tomarlo como `false`; tomar el vacío como ausente | comprobado |
| Quién corrige, por HTTP | `corrige_el_docente_de_la_cohorte_y_nadie_mas` | ninguna propia (la del permiso, en la primera mitad) | comprobado |
| Historial: la más nueva primero; el alumno sin `gradeNotice` ni lo del personal | `el_historial_va_del_mas_nuevo_al_mas_viejo_y_el_alumno_no_ve_lo_del_personal` | mandarle el aviso al dueño; invertir el orden; mandarle quién corrigió | comprobado |
| Quién ve el historial | `el_historial_lo_ve_el_dueno_y_quien_ve_los_resultados` | sacar el control de acceso | comprobado |

Mientras no esté T5, el alumno ve el cambio y su motivo en el intento, pero no le llega aviso.

## T9 — Ponerle la nota a un práctico que quedó sin corregir

Es de la primera entrega y va después de T3; lleva el 9 para no cambiar los números que ya cita `grading-confianza`.

- **Depende de:** T3, `practical/T8`, `grading-confianza/T14`
- **Puede tocar:** `challenges` (`ChallengeContent`, `GradeCorrector`, `AttemptCloser`, la migración del tipo de revisión),
  `practical` (su `ChallengeContent` y el servicio de repetir), sus tests, mapa
- **No puede tocar:** `grading`, `theoretical`, los topes de entregas y repeticiones
- **Riesgo:** alto, nota, premio y carrera entre dos módulos; lectura completa
- **Qué hacer:** "Poner la nota a un práctico sin corregir" del plan.
- **Listo cuando:** criterios 25, 26 y 27 + los tests de `practical` y `challenges` sin cambios + gate en verde.
- **Evidencia:** `NotaSinCorreccionIT`, `NotaSinCorreccionConcurrenteIT` (contra la entrega y contra la repetición, en los
  dos órdenes); roturas: no bloquear el espacio, que repetir no mire el intento después del bloqueo, elegir la última
  entrega por número, dejar pasar con una en cola o con nota.
- **Tamaño estimado:** 400 líneas.

## T4 — Anular

- **Depende de:** T3
- **Puede tocar:** `challenges`, su migración, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto; lectura completa
- **Qué hacer:** la marca, "intento válido" en un solo lugar, y `POST annulment` por el mismo servicio.
- **Listo cuando:** criterios 14 a 17, y 18 y 19 para anular, con un teórico y un práctico + gate en verde.
- **Evidencia:** `AnularIntentoIT`, `ValidAttemptsTest`; roturas: contar un anulado en el presupuesto, dejar su fecha de
  aprobado.
- **Tamaño estimado:** 420 líneas.

- **Estado (2026-12-24):** hecha. Evidencia en `AnularIntentoIT` (11 pruebas), `ValidAttemptsTest` (3) y
  `e2e/tests/correccion-notas.spec.ts` con la app levantada.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 14 | `anular_el_unico_aprobado_...` | contar el anulado en el presupuesto, en el resultado, en los calificados o como aprobado para otros módulos; dejar la experiencia o lo no recuperado en 0; no recalcular los usados | comprobado (la planilla es de T7) |
| 15 | `anular_uno_que_habia_perdido_una_vida_...`, `anular_un_aprobado_que_seguia_con_la_vida_perdida_...` | decidir la vida solo por el veredicto | comprobado |
| El anulado no es "ya aprobó" ni cuenta al cerrar ni en los gratis | `despues_de_anular_el_aprobado_corregir_otro_...`, `despues_de_anular_el_unico_aprobado_un_desaprobado_...`, `el_alumno_recupera_el_intento_gratis_...` | volver a contar el anulado en cada uno de los tres | comprobado |
| 16 | `anular_el_que_pago_...` | que el anulado siga en el resultado | comprobado |
| 17 | `se_sigue_viendo_con_su_motivo_...` | dejar anular otra vez | comprobado |
| 18 y 19 | `el_mismo_pedido_dos_veces_a_la_vez_...` | ninguna propia (los bloqueos son los de corregir) | comprobado |
| Vida al anular un aprobado o una recuperación | `anular_un_aprobado_que_habia_puesto_...`, `anular_uno_de_recuperacion_...` | no sacarla al aprobado | comprobado |
| Un desaprobado no paga de nuevo | `anular_un_desaprobado_no_cobra_...` | mandarlo como desaprobado a `economy` | comprobado |
| El abierto que cierra después | `el_abierto_que_cierra_despues_...` | que el cierre cuente el anulado | comprobado |
| Práctico: el aviso y el corrector tardío | `anular_un_practico_...` | contar la anulación como nota del docente | comprobado |
| Un `preview` mal escrito es 400 y no anula | `un_preview_mal_escrito_es_400_y_no_anula` | tomarlo como `false` | comprobado |
| Quién anula y cuándo | `anula_el_docente_de_la_cohorte_...` | ninguna propia | comprobado |

## T5 — Avisar

- **Depende de:** T4
- **Puede tocar:** `notifications`, `reporting`, sus tests
- **No puede tocar:** `challenges`
- **Riesgo:** medio
- **Qué hacer:** los dos oyentes de `AttemptCorrected`, idempotentes y sin lanzar.
- **Listo cuando:** criterio 21, con el evento repetido + gate en verde.
- **Evidencia:** `AvisoDeCorreccionIT`, `ActividadPorEventosIT`; rotura: aviso único por intento en vez de por
  revisión.
- **Tamaño estimado:** 250 líneas.

- **Estado (2026-12-24):** hechas las dos partes. La de `notifications` (`tarea/notas-t5b`) espera que el dueño apruebe
  sumar `ATTEMPT_CORRECTED` a la lista cerrada de `NotificationKindTest`: sin eso su gate queda rojo.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 21, el panel, con el evento repetido y sin lanzar | `ActividadPorEventosIT.anular_y_corregir_llegan_al_panel_y_el_evento_repetido_no_cambia_nada` | sacar el oyente; que mueva la última actividad | comprobado |
| Un intento corregido repone aprobados y fallados que un aviso perdido dejó atrasados | `ActividadPorEventosIT.un_intento_corregido_tambien_vuelve_a_preguntar_aprobados_y_fallados` | copiar solo los intentos, al entregar y al vencer | comprobado |
| 21, un aviso por cambio, sin la nota ni quién, con el evento repetido | `AvisoDeCorreccionIT` | referencia por intento en vez de por revisión; sacar el oyente | comprobado |
| Un aviso que falla no le lanza a quien publicó | `AttemptCorrectedListenerIT` | correr el oyente sin atajar (`TenantScope.run`) | comprobado |
| El aviso entra en su columna | `CorrectionNoticeTextsTest` | ninguna propia | comprobado |

## T6 — La regla de la nota final

- **Depende de:** la respuesta del dueño a la pregunta 3
- **Puede tocar:** `challenges/domain/rules` y sus tests
- **No puede tocar:** el resto
- **Riesgo:** medio
- **Qué hacer:** `CourseGrade`: celdas → nota y estado, con las citas del viejo en el comentario.
- **Listo cuando:** criterios 1, 2 y 3 + gate en verde.
- **Evidencia:** `CourseGradeTest`; rotura: contar 0 lo no rendido.
- **Tamaño estimado:** 200 líneas.

- **Estado (2026-12-24):** hecha; el dueño respondió la pregunta 3.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 1 | `CourseGradeTest.promedia_solo_los_obligatorios` | promediar todos | comprobado |
| 2 | `.lo_no_rendido_no_baja_la_nota_...` | contar 0 lo no rendido | comprobado |
| 3 | `.con_algo_abierto_o_en_correccion_...` | mirar en corrección solo los obligatorios; aprobar con más de 60 | comprobado |

## T7 — La planilla

- **Depende de:** T6. No va en paralelo con T4: las dos cambian qué intentos se leen
- **Puede tocar:** `challenges` (`api`, `application`, consultas de lectura en `domain/port` e
  `infrastructure`), sus tests, mapa
- **No puede tocar:** `AttemptCloser`, `Result`, otros módulos
- **Riesgo:** alto, muestra notas de otras personas
- **Qué hacer:** los dos `GET` de `grades`, con `gradeNotice` en cada celda del personal. Si T3 ya está, la nota que puso el
  docente no lo lleva; si no está, lo resuelve T3.
- **Listo cuando:** criterios 4, 5 y 6, y la celda del 28 + probado con la app levantada + gate en verde.
- **Evidencia:** `PlanillaIT`; roturas: sacar el control de papel, mandar `gradeNotice` en `grades/me`.
- **Tamaño estimado:** 420 líneas.

- **Estado (2026-12-24):** hecha. Evidencia en `PlanillaIT` y `e2e/tests/planilla.spec.ts` con la app levantada.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 4 | `una_fila_por_alumno_...`, `un_archivado_va_solo_si_...` | mostrar borradores; mostrar todo archivado; contar recuperación; contar anulados | comprobado |
| 5 | `la_ven_el_personal_...`, `lo_de_otra_cohorte_...`, `el_alumno_ve_solo_su_fila_...` | sacar el control de papel; dar a `me` las filas de otro; mostrarle al alumno lo archivado que no rindió | comprobado |
| 6 | `la_pagina_tiene_tope_...` | una consulta por alumno; sin tope de página | comprobado |
| 28, la celda | `la_nota_automatica_de_un_practico_...` | mandar `gradeNotice` en `grades/me`; no sacarlo a la nota del docente | comprobado |
| Algo en corrección | `algo_en_correccion_...` | no marcar lo pendiente | comprobado |
| Recuperación en corrección (revisión) | `una_recuperacion_en_correccion_...` | mirar lo pendiente solo en los intentos normales | comprobado |
| Abierto sin gratis (revisión) | `con_un_intento_abierto_...` | sacar la rama del abierto | comprobado |
| Qué es "rendido" (revisión) | `un_archivado_sin_un_intento_que_cuente_...` | contar anulados, cancelados o recuperación en cada consulta | comprobado |
| Título en la fila propia (revisión) | `la_fila_propia_dice_el_titulo_...` | no mandarlo; mandarlo al personal | comprobado |
| Sin leer el padrón (revisión) | `FilaPropiaIT` | volver a `validatedStudents` | comprobado |

La revisión pidió además sumar en `courses` la lectura de un solo alumno del padrón, fuera de lo que esta tarea podía
tocar.

## T8 — La condición final a la vista

- **Depende de:** T3, T7
- **Puede tocar:** `courses/spi` y su implementación de lectura, `challenges`, sus tests, `e2e`, mapa
- **No puede tocar:** cómo se carga la condición
- **Riesgo:** medio
- **Qué hacer:** `FinalStatuses`, la columna en la planilla y `finalStatusLoaded`.
- **Listo cuando:** criterio 22 + recorrido de punta a punta por API + gate en verde.
- **Evidencia:** `CondicionFinalEnPlanillaIT`, `e2e/tests/planilla-y-correccion.spec.ts`.
- **Tamaño estimado:** 280 líneas.

- **Estado (2026-12-24):** hecha. Evidencia en `CondicionFinalEnPlanillaIT` y, con la app levantada,
  `e2e/tests/planilla-y-correccion.spec.ts`.

| Qué | Test | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| 22, el aviso | `corregir_y_anular_avisan_...` | avisar siempre; no avisar nunca | comprobado |
| 22, la condición no cambia | `corregir_y_anular_avisan_...` | sin rotura: ningún código de `challenges` puede escribirla, `FinalStatuses` solo lee | comprobado |
| 18 y n.º 797, el reintento | `el_reintento_da_la_misma_nota_...` | guardar el aviso como en la primera respuesta; repetir el movimiento | comprobado |
| La columna | `la_planilla_y_la_fila_propia_...` | no leer la condición; no mandarla en la respuesta | comprobado |
| Quién está en `FinalStatuses` | `solo_responde_por_los_que_cursan_...` | responder por otro estado de inscripción; un nombre que `courses` no tiene | comprobado |

`FilaPropiaIT` suma `FinalStatuses` al constructor de `GradesheetService`.

## T11 — `results` sin la recuperación

- **Depende de:** nada
- **Puede tocar:** `challenges` (cómo se calcula `Result`), sus tests, mapa
- **Riesgo:** alto, cambia un resultado que abre camino
- **Qué hacer:** un intento de recuperación no cuenta para `Result`, como en la planilla y en el viejo
  (`ec/progress/service/ProgressRules.java:263-267`); hoy `AttemptCloser` los mira todos (`PLAN.md` §11 n.º 792).
- **Listo cuando:** quien solo aprobó en recuperación no figura aprobado en `results` + gate en verde.

- **Estado (2026-12-24):** hecha, con la opción conservadora de `PLAN.md` §11 n.º 835 (el dueño puede cambiarla).

| Qué | Test (`RecuperacionNoCuentaIT`) | Rotura que lo hace fallar | Estado |
|---|---|---|---|
| Alumno nuevo: `results`, camino y reporting | `aprobar_solo_la_recuperacion_...` | contar la recuperación; fecharle un aprobado | comprobado |
| Corregir la de un alumno nuevo | `corregir_la_recuperacion_de_un_alumno_nuevo_...` | contarla al corregir | comprobado |
| El ya aprobado vuelve a rendir | `el_ya_aprobado_vuelve_a_rendir_...` | no conservar al cerrar | comprobado |
| Se corrige y se anula | `..._lo_conserva_al_corregir_...`, `..._al_anular` | no conservar al corregir; fallar sin fecha de otro aprobado | comprobado |
| Con un normal después | `con_un_normal_aprobado_despues_...` | reconocerlo solo por no tener un normal aprobado | comprobado |
| Aprobado por una corrección vieja | `el_aprobado_por_una_correccion_vieja_...` | reconocerlo solo por la fecha | comprobado |
| La fecha conservada no se mueve (revisión) | `la_fecha_conservada_no_se_mueve_...` | usar siempre la fecha del primer aprobado | comprobado |
| Monedas, vidas y XP | los anteriores | no devolver la vida; tomar lo conservado como "ya aprobó" al pagar | comprobado |
