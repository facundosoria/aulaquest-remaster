# Tareas: planilla, corregir y anular

**Propuesta, sin aprobar.** Identificador para el gate: `challenges-notas/T<n>`. Cada tarea es un pull
request de unas 400 líneas con sus tests.

Orden: T1 → T2 sirven solas (planilla). T3 y T4 no dependen de ellas ni entre sí. T5 espera a T3 y T4; T6 a
T5; T7 a T6; T8 a T2 y T5.

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo.
Cada criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que
ya existen.

## T1 — La regla de la nota final

- **Depende de:** ninguna
- **Puede tocar:** `challenges/domain/rules` y sus tests
- **No puede tocar:** el resto
- **Riesgo:** medio
- **Qué hacer:** `CourseGrade`: celdas → nota y estado, con las citas del viejo en el comentario.
- **Listo cuando:** criterios 1, 2 y 3 + gate en verde.
- **Evidencia:** `CourseGradeTest`; rotura: contar 0 lo no rendido.
- **Tamaño estimado:** 200 líneas.

## T2 — La planilla

- **Depende de:** T1
- **Puede tocar:** `challenges` (`api`, `application`, consultas de lectura en `domain/port` e
  `infrastructure`), sus tests, mapa
- **No puede tocar:** `AttemptCloser`, `Result`, otros módulos
- **Riesgo:** alto, muestra notas de otras personas
- **Qué hacer:** los dos `GET` de `grades`.
- **Listo cuando:** criterios 4, 5 y 6 + probado con la app levantada + gate en verde.
- **Evidencia:** `PlanillaIT`; rotura: sacar el control de papel.
- **Tamaño estimado:** 420 líneas.

## T3 — `economy` ajusta una liquidación

- **Depende de:** ninguna
- **Puede tocar:** `economy`, su migración, sus tests
- **No puede tocar:** `challenges`, `Settlement`, la regla de saldo no negativo
- **Riesgo:** alto, monedas y vidas; lectura completa
- **Qué hacer:** `ChallengeStakes.adjust` como en `plan.md`.
- **Listo cuando:** lo económico de los criterios 8, 10, 11 y 15, la misma revisión repetida, y un gasto a la
  vez con hilos reales + `EconomyInvariants` + gate en verde.
- **Evidencia:** `AjusteDeLiquidacionIT`; roturas: no cortar en el saldo, no dejar constancia sin movimiento.
- **Tamaño estimado:** 480 líneas.

## T4 — Qué intento cuenta

- **Depende de:** ninguna
- **Puede tocar:** `challenges` (`domain`, `application`, migración), sus tests
- **No puede tocar:** `api`, otros módulos
- **Riesgo:** alto, migración y lo que paga un cierre
- **Qué hacer:** columnas nuevas, tabla de revisiones, "intento válido" en un solo lugar, y el premio al
  cerrar (0 si otro válido aprobó; menos lo no recuperado). Sin endpoints: nada anula todavía.
- **Listo cuando:** los tests actuales en verde sin tocarlos + tests de las reglas nuevas + gate en verde.
- **Evidencia:** `ValidAttemptsTest`, `PremioAlCerrarIT`; rotura: contar un anulado en el presupuesto.
- **Tamaño estimado:** 380 líneas.

## T5 — Corregir una nota

- **Depende de:** T3, T4
- **Puede tocar:** `challenges`, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto; lectura completa
- **Qué hacer:** `GradeCorrector`, `POST corrections` con `preview`, permiso, `AttemptCorrected`, `GET revisions`.
- **Listo cuando:** criterios 7 a 13, 18, 19 y 20 + un test del nodo que se abre y se cierra + gate en verde.
- **Evidencia:** `CorregirNotaIT`, `CorregirConcurrenteIT`; roturas: no releer tras el bloqueo, no comparar la
  revisión esperada.
- **Tamaño estimado:** 550 líneas. Si pasa, `GET revisions` va en otro pull request.

## T6 — Anular

- **Depende de:** T5
- **Puede tocar:** `challenges`, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto; lectura completa
- **Qué hacer:** `POST annulment` por el mismo servicio.
- **Listo cuando:** criterios 14 a 17, y 18 y 19 para anular + gate en verde.
- **Evidencia:** `AnularIntentoIT`; rotura: dejar la fecha de aprobado del anulado.
- **Tamaño estimado:** 320 líneas.

## T7 — Avisar

- **Depende de:** T6
- **Puede tocar:** `notifications`, `reporting`, sus tests
- **No puede tocar:** `challenges`
- **Riesgo:** medio
- **Qué hacer:** los dos oyentes de `AttemptCorrected`, idempotentes y sin lanzar.
- **Listo cuando:** criterio 21, con el evento repetido + gate en verde.
- **Evidencia:** `AvisoDeCorreccionIT`, `ActividadPorEventosIT`; rotura: aviso único por intento en vez de por
  revisión.
- **Tamaño estimado:** 250 líneas.

## T8 — La condición final a la vista

- **Depende de:** T2, T5
- **Puede tocar:** `courses/spi` y su implementación de lectura, `challenges`, sus tests, `e2e`, mapa
- **No puede tocar:** cómo se carga la condición
- **Riesgo:** medio
- **Qué hacer:** `FinalStatuses`, la columna en la planilla y `finalStatusLoaded`.
- **Listo cuando:** criterio 22 + recorrido de punta a punta por API + gate en verde.
- **Evidencia:** `CondicionFinalEnPlanillaIT`, `e2e/tests/planilla-y-correccion.spec.ts`.
- **Tamaño estimado:** 280 líneas.
