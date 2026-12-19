# Tareas: panel del docente, riesgo y alertas

Identificador para el gate: `reporting/T<n>`. T1 a T4 no dependen entre sí ni de otros módulos y
pueden ir en paralelo. T5 y T6 esperan a `administration/T1` (permisos de los módulos) y a
`courses/T6` (el `spi` de `courses`).

## T1 — Regla de riesgo e indicadores

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/reporting/domain/risk`, sus tests unitarios
- **No puede tocar:** el resto de `reporting`
- **Qué hacer:** `RiskClassifier` y `CohortIndicators` según las reglas de la spec, con la hora
  como dato y las constantes del plan. Tasa de aprobación de la cohorte con dos decimales.
- **Listo cuando:** criterios 1 a 4 cubiertos por `RiskClassifierTest`; los cuatro indicadores
  por `CohortIndicatorsTest` (cohorte vacía, nadie con actividad, todos sin intentos) + gate en
  verde.
- **Evidencia:** nombres de los tests y su resultado; la tabla de bordes probados (3 resueltos,
  40%, 60%, 70%, 5 y 10 días) con el nivel que da cada uno.

## T2 — Umbrales y evaluación

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/reporting/domain/alert`, sus tests unitarios
- **No puede tocar:** el resto de `reporting`
- **Qué hacer:** validación de un umbral (mínimo, máximo, porcentajes, duración, qué no se cambia)
  y `ThresholdEvaluation`: dada la situación, devuelve abrir, actualizar, cerrar, esperar o nada.
  Incluye la ventana de duración con su tolerancia y el reinicio cuando cambia el umbral.
- **Listo cuando:** `ThresholdTest` y `ThresholdEvaluationTest` cubren las reglas de umbrales y
  alertas de la spec + gate en verde.
- **Evidencia:** nombres de los tests; el caso de un umbral de 30 minutos: a los 28 no abre, a
  los 29 sí (un minuto de tolerancia), y si el indicador vuelve al rango la cuenta empieza de
  nuevo.

## T3 — Datos y registro de actividad

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/reporting/domain` (menos `risk` y `alert`), `reporting/domain/port`,
  `reporting/infrastructure`, `reporting/application/ActivityRecorder.java`,
  `db/migration/reporting`, tests de `reporting`
- **No puede tocar:** `risk` y `alert` (T1 y T2), `api`
- **Qué hacer:** la migración con las cuatro tablas, entities, repositorios y `ActivityRecorder`
  del contrato (crea la fila, suma, `last_activity_at` no retrocede).
- **Listo cuando:** `ActivityRecorderIT` (dos organizaciones, misma cohorte inventada: cada una ve
  lo suyo) y las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** resultado de `ActivityRecorderIT`; las tablas creadas en la base local.

## T4 — Organizaciones activas desde `identity`

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/identity/spi/OrganizationDirectory.java`, una clase nueva en
  `identity/application` que lo implemente, tests de `identity`
- **No puede tocar:** el resto de `identity` (en paralelo, `courses` suma `AccountDirectory` en
  otros archivos)
- **Qué hacer:** `OrganizationDirectory.activeIds()`: ids de las organizaciones activas. Es global
  (no depende de la organización del hilo).
- **Listo cuando:** un caso en un IT de `identity` (una suspendida no aparece) + gate en verde.
- **Evidencia:** resultado del test.

## T5 — Panel de la cohorte

- **Depende de:** T1, T3, `administration/T1`, `courses/T6`
- **Puede tocar:** `backend/**/reporting/**` (menos `domain/risk` y `domain/alert`), tests de
  `reporting`
- **No puede tocar:** otros módulos
- **Qué hacer:** servicio y endpoint del panel; regla de quién ve qué con `courses.spi`;
  `PermissionGrants` de `reporting` con los cuatro permisos.
- **Listo cuando:** criterios 5 a 9 y 19 + gate en verde.
- **Evidencia:** resultado de `PanelIT`; con `curl` contra el backend local: el docente de `demo`
  pide el panel de una cohorte suya (200) y de una que no es suya (403); el alumno recibe 403.

## T6 — Alertas

- **Depende de:** T2, T4, T5
- **Puede tocar:** `backend/**/reporting/**` (menos `domain/risk`), tests de `reporting`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos
- **Qué hacer:** endpoints de umbrales y alertas, evaluación a pedido y programada (cada 15
  minutos, por organización activa, dentro de su `TenantScope`), cierre a mano, filtro de alertas
  del docente por sus cohortes. Entrada del mapa de funcionalidades para panel y alertas.
- **Listo cuando:** criterios 10 a 18 + gate en verde.
- **Evidencia:** resultado de `AlertasIT`; con `curl`: el administrador crea un umbral de alumnos
  en riesgo alto con máximo 0 sobre una cohorte con un alumno inactivo, pide evaluar, ve la
  alerta abierta y la cierra.
