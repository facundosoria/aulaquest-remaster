# Plan: panel del docente, riesgo y alertas

Tamaño de partida (`services/backoffice`, contexto `reporting`, contado el 2026-12-19): 502
archivos y 45.321 líneas de código de producción; 293 archivos de test con 80.967 líneas y unos
3.208 tests. El servicio entero tiene 803 archivos (71.066 líneas), 539 archivos de test (143.265
líneas) y 74 migraciones. De `reporting`, esta spec se queda con riesgo, panel por cohorte,
umbrales y alertas: unas 60 clases del sistema viejo. El resto es ingesta, exportación, reportes
dinámicos y encuestas.

## Enfoque

- **Tres reglas puras**, sin Spring ni base, con la hora como dato:
  - `RiskClassifier`: actividad de un alumno + hora → nivel y factores.
  - `CohortIndicators`: lista de alumnos con su actividad + hora → valor de cada indicador.
  - `ThresholdEvaluation`: umbral + valor + alerta abierta + ventana de duración + hora → qué
    hacer (abrir, actualizar, cerrar, esperar, nada).
  Son el corazón del módulo y se prueban caso por caso.
- **El padrón viene de `courses.spi`**, en el momento. `reporting` no copia cohortes ni alumnos.
- **La actividad es una tabla de `reporting`** que se actualiza con un servicio de aplicación
  (`ActivityRecorder`). En la ola B lo llaman los oyentes de los eventos de `challenges` y
  `economy`; acá lo llaman los tests.
- **Aislamiento por `@TenantId`**, como el resto. Desaparecen la seguridad por fila de PostgreSQL y
  el contexto `app.current_course`.
- **La evaluación programada recorre las organizaciones activas** (`identity.spi`) y evalúa cada
  una dentro de su `TenantScope`.

## Contratos

### API (`/api/v1/reporting`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /cohorts/{cohortId}/panel` | `reporting.reports.read` + regla de asignación | — | 200 `CohortPanelResponse` |
| `GET /alerts?status=&cohortId=&page=&size=` | `reporting.alerts.read` | filtros opcionales | 200 `PageResponse<AlertResponse>`, la más nueva primero |
| `POST /alerts/evaluate` | `reporting.alerts.manage` | — | 200 `[AlertResponse]` las abiertas, actualizadas o cerradas |
| `POST /alerts/{id}/resolve` | `reporting.alerts.manage` | — | 200 `AlertResponse` |
| `GET /alert-thresholds` | `reporting.alerts.manage` | — | 200 `[ThresholdResponse]` |
| `POST /alert-thresholds` | `reporting.alerts.manage` | `ThresholdRequest` | 201 `ThresholdResponse` |
| `GET /alert-thresholds/{id}` | `reporting.alerts.manage` | — | 200 `ThresholdResponse` |
| `PUT /alert-thresholds/{id}` | `reporting.alerts.manage` | `ThresholdRequest` sin indicador ni cohorte | 200 `ThresholdResponse` |
| `DELETE /alert-thresholds/{id}` | `reporting.alerts.manage` | — | 204 |

- `CohortPanelResponse`: `{cohortId, cohortName, students: [StudentRow], riskDistribution:
  {GREEN, YELLOW, RED}, approvalRate}`. `approvalRate` es `null` sin desafíos resueltos.
- `StudentRow`: `{accountId, firstNames, lastNames, studentNumber, enrolledAt, lastActivityAt,
  attempts, challengesPassed, challengesFailed, livesExhausted, riskLevel, riskFactors}`.
- `ThresholdRequest`: `{indicator, cohortId?, minValue?, maxValue?, enabled, durationMinutes?}`.
  `durationMinutes` llega como número y tiene que ser entero (n.º 84). En el `PUT`, la duración,
  `enabled` y `cohortId` que no vienen quedan como estaban (n.º 70 y 81).
  `indicator`: `FAILURE_RATE`, `INACTIVITY_DAYS`, `HIGH_RISK_STUDENTS_RATE`, `DROPOUT_RATE`.
- `AlertResponse`: `{id, thresholdId, indicator, cohortId, currentValue, status, triggeredAt,
  resolvedAt, details}`. `status`: `ACTIVE` o `RESOLVED`.
- *Cambia:* rutas nuevas (antes `/api/backoffice/reports/...` y `/api/reports/...` a la vez) y una
  sola forma de listar alertas (antes lista y dos páginas distintas).

### Errores

Sin tipos nuevos: `VALIDATION_ERROR` (400), `FORBIDDEN` (403, cohorte no asignada), `NOT_FOUND`
(404, cohorte de otra organización o inexistente, umbral o alerta ajenos), `CONFLICT` (409, umbral
duplicado).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `reporting.reports.read` | administrador, gestor, docente | `backoffice.reports.read` |
| `reporting.reports.read-all` | administrador | `backoffice.org-reports.read` |
| `reporting.alerts.read` | administrador, docente | `backoffice.alerts.read` |
| `reporting.alerts.manage` | administrador | `backoffice.alert-management.write` |

Se declaran con `PermissionGrants` (tarea T1 de `administration`). Con `read-all` no hace falta
estar asignado; sin él, se pide a `courses.spi` el papel en la cohorte.

### Entre módulos

Usa de `courses.spi` (lo publica la spec `courses`, tarea T6):

- `CohortDirectory.find(cohortId)` → `Optional<CohortSummary(id, name, status)>` de la
  organización del hilo; `CohortDirectory.active()` → las cohortes activas.
- `CohortRoster.validatedStudents(cohortId)` → `[RosterStudent(accountId, firstNames, lastNames,
  studentNumber, enrolledAt)]`.
- `CohortMemberships.staffRole(cohortId, accountId)` → `Optional<StaffRole>` (`GESTOR`,
  `PROFESSOR`, `PROFESSOR_READ_ONLY`); `CohortMemberships.cohortsWhereStaff(accountId)` →
  `Set<UUID>`.

Usa de `identity.spi` (nuevo, lo suma la tarea T4 de esta spec):

- `OrganizationDirectory.activeIds()` → `List<UUID>`. Solo para la evaluación programada.

Usa además, desde T7: `challenges.spi.ChallengeResults.ofStudent` y los eventos
`challenges.spi.event.AttemptGraded`, `ChallengeResultChanged` y
`economy.spi.event.LivesExhausted` (oyentes en `reporting.infrastructure.ActivityEvents`).

Expone en `reporting.application` (no en `spi`: lo llama su propio oyente):

- `ActivityRecorder.attempted(cohortId, accountId, at)`, `.settled(cohortId, accountId, passed,
  at)`, `.livesExhausted(cohortId, accountId, at)`. Crea la fila si no existe; `last_activity_at`
  nunca retrocede.

  Desde T7, los oyentes llaman a `attempted(cohortId, accountId, attemptId, at)`,
  `.livesExhausted(cohortId, accountId, entryId, at)` (cuentan una vez por referencia) y
  `.resultsChanged(cohortId, accountId, at)` (reemplaza aprobados y fallados). Mueven la última
  actividad `attempted` y `.challengeOpened(cohortId, accountId, at)`; `.expired(cohortId,
  accountId, attemptId, at)`, `resultsChanged` y `livesExhausted` por referencia no.

`reporting.spi` no expone nada todavía.

### Datos (prefijo `reporting_`, todas por organización)

- `reporting_student_activity`: id, organization_id, cohort_id, account_id, attempts,
  challenges_passed, challenges_failed, lives_exhausted, last_activity_at, updated_at. Único
  `(organization_id, cohort_id, account_id)`. Contadores no negativos.
- `reporting_counted_fact` (T7): id, organization_id, kind (`ATTEMPT_GRADED`, `LIVES_EXHAUSTED`),
  reference_id, cohort_id, account_id, counted_at. Único `(organization_id, kind, reference_id)`.
- `reporting_alert_threshold`: id, organization_id, indicator, cohort_id (nulo = todas),
  min_value, max_value, enabled, duration_minutes, created_at, updated_at, deleted_at. Único
  `(organization_id, indicator, coalesce(cohort_id))` entre los no borrados.
- `reporting_alert`: id, organization_id, threshold_id, indicator, cohort_id, current_value,
  status, triggered_at, resolved_at, details. Único `(threshold_id, cohort_id)` entre las
  abiertas.
- `reporting_alert_breach`: id, organization_id, threshold_id, cohort_id, breach_since,
  threshold_updated_at. Único `(threshold_id, cohort_id)`.

### Constantes (en `reporting.domain`, no configuración)

Rojo: más de 10 días sin actividad, más de 60% de fallos. Amarillo: de 5 a 10 días, de 40% a
60%. Verde: 70% de aprobación. Muestra mínima: 3 resueltos. Vidas agotadas: apagado. Evaluación:
cada 15 minutos. Duración mínima de un umbral: 15 minutos; tolerancia: 1 minuto.

## Qué se toca

| Parte | Cambio |
|---|---|
| `reporting` (las cinco capas) | Todo lo de esta spec |
| `identity.spi` e `identity.application` | `OrganizationDirectory` y su implementación |
| `db/migration/reporting` | Una migración con las cuatro tablas |
| `docs/mapa-funcionalidades` | Panel del docente y alertas |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 4 | `RiskClassifierTest` (cada factor y cada borde: 3 resueltos, 40%, 60%, 70%, 5 y 10 días) |
| 5, 9, 19 | `PanelIT`: cohorte creada por la API de `courses`, actividad cargada con `ActivityRecorder`, fechas corridas con `JdbcTemplate` |
| 6 a 8 | `PanelIT` con cada rol y una segunda organización |
| 10 | `ThresholdTest` (validaciones) y un caso de 409 en `AlertasIT` |
| 11 a 16 | `ThresholdEvaluationTest` y `CohortIndicatorsTest` (reglas puras); `AlertasIT` para el flujo con base |
| 13 | además, `AlertasIT` corriendo `breach_since` 30 minutos atrás |
| 17, 18 | `AlertasIT` con dos organizaciones y la evaluación programada llamada a mano |

## Riesgos

- **Depende de `courses`.** Sin su `spi` no hay panel ni alertas con base. T1 a T3 no lo esperan;
  T5 y T6 sí. Si `courses` se atrasa, `reporting` queda con las reglas listas y probadas.
- **Leer el padrón en cada panel y en cada evaluación.** Son consultas por cohorte; la evaluación
  programada hace una por cohorte activa cada 15 minutos. Se mide con una organización de prueba
  grande antes de cerrar el módulo.
- **La actividad está vacía hasta la ola B.** Mientras tanto, el panel muestra a todos por
  inactividad desde la inscripción. Es correcto, pero en una demo se ve todo amarillo o rojo.
- **Evaluación programada y pedido a mano a la vez.** Los dos escriben la misma alerta; el índice
  único de alertas abiertas impide dos abiertas, y el que pierde reintenta una vez.
