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

## T6 — La regla de la nota final

- **Depende de:** la respuesta del dueño a la pregunta 3
- **Puede tocar:** `challenges/domain/rules` y sus tests
- **No puede tocar:** el resto
- **Riesgo:** medio
- **Qué hacer:** `CourseGrade`: celdas → nota y estado, con las citas del viejo en el comentario.
- **Listo cuando:** criterios 1, 2 y 3 + gate en verde.
- **Evidencia:** `CourseGradeTest`; rotura: contar 0 lo no rendido.
- **Tamaño estimado:** 200 líneas.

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

## T8 — La condición final a la vista

- **Depende de:** T3, T7
- **Puede tocar:** `courses/spi` y su implementación de lectura, `challenges`, sus tests, `e2e`, mapa
- **No puede tocar:** cómo se carga la condición
- **Riesgo:** medio
- **Qué hacer:** `FinalStatuses`, la columna en la planilla y `finalStatusLoaded`.
- **Listo cuando:** criterio 22 + recorrido de punta a punta por API + gate en verde.
- **Evidencia:** `CondicionFinalEnPlanillaIT`, `e2e/tests/planilla-y-correccion.spec.ts`.
- **Tamaño estimado:** 280 líneas.
