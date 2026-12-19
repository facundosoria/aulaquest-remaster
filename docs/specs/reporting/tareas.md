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

- **Entregado:** en `reporting/domain/risk`: `RiskLevel`, `RiskFactor`, `RiskAssessment`,
  `StudentProgress`, `RiskClassifier` (la hora como dato, comparaciones en enteros) y
  `CohortIndicators` (tasa de aprobación, distribución y los cuatro indicadores de `Indicator`, con
  dos decimales). `RiskClassifierTest` (14) y `CohortIndicatorsTest` (9) pasan: criterios 1 a 4
  (`criterio_1_…` a `criterio_4_…`); cohorte vacía (`una_cohorte_sin_alumnos_no_se_mide`), nadie con
  actividad (`si_nadie_tuvo_actividad_los_dias_sin_actividad_son_cero`) y todos sin intentos
  (`si_todos_estan_sin_intentos_el_abandono_es_cien_y_no_hay_tasa_de_aprobacion`). No tuvo una
  corrida del gate propia: la cubre la de T3 (verde, 53 s), que ya incluía este código.

  | Borde | Nivel |
  |---|---|
  | 2 resueltos, todos fallados | verde, `INSUFFICIENT_SAMPLE` |
  | 3 resueltos, todos fallados | rojo, `FAILURE_RATE_GT_60` |
  | 40 % de fallos justo | amarillo, `FAILURE_RATE_40_TO_60`; 39,9 %: no por fallos (`MODERATE_PERFORMANCE_GAP`) |
  | 60 % de fallos justo | amarillo; 60,1 % y 61 %: rojo |
  | 70 % de aprobados justo | verde, `APPROVAL_RATE_GE_70`; 69,9 %: amarillo, `MODERATE_PERFORMANCE_GAP` |
  | 5 días justos sin actividad | amarillo, `INACTIVITY_5_TO_10_DAYS`; un segundo menos: no |
  | 10 días justos sin actividad | amarillo; un segundo más: rojo, `INACTIVITY_GT_10_DAYS` |

- **Roturas a propósito:** rojo con 10 días o más (en vez de más de 10) y amarillo con más del
  40 % (en vez de 40 % o más): fallan 3 de `RiskClassifierTest`. Contar en los días sin actividad
  a quienes nunca hicieron nada: fallan 2 de `CohortIndicatorsTest`. Restaurado y comparado con la
  copia.
- **Cambió respecto del plan:** `Indicator` vive en `domain/risk` (lo usan los indicadores y los
  umbrales). Los días sin actividad son días enteros (`Duration.toDays()`).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** en `reporting/domain/alert`: `ThresholdSettings` (valida y normaliza el umbral:
  indicador, al menos un límite, sin negativos, hasta 2 decimales, porcentajes hasta 100, mínimo no
  mayor que el máximo, duración de 15 en 15 hasta un año), `ThresholdTarget` (el indicador y la
  cohorte no se cambian), `AlertStatus` y `ThresholdEvaluation` (abrir, actualizar, cerrar,
  esperar o nada, más qué hacer con la ventana). `ThresholdTest` (9) y `ThresholdEvaluationTest` (8)
  pasan. El caso de 30 minutos es
  `criterio_13_con_duracion_de_30_minutos_a_los_28_espera_y_a_los_29_abre`; la vuelta al rango,
  `si_vuelve_al_rango_la_cuenta_empieza_de_nuevo`; el cambio del umbral,
  `si_el_umbral_cambio_la_cuenta_empieza_de_nuevo`. Gate: lo cubre la corrida de T3.
- **Roturas a propósito:** tolerancia en cero y sin reinicio cuando cambia el umbral: fallan 3 de
  `ThresholdEvaluationTest`. Sin el tope de 100 en los porcentajes: fallan 2 de `ThresholdTest`.
  Restaurado y comparado con la copia.
- **Cambió respecto del plan:** el tope de la duración y los 2 decimales (`PLAN.md` §11 n.º 68 y
  69).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `V202612192200__reporting_nucleo.sql` con las cuatro tablas; entities
  `StudentActivity`, `AlertThreshold`, `Alert` y `AlertBreach`; los ports y sus repositorios;
  `ActivityRecorder` (cada llamada en su transacción: bloquea la fila o la crea, y si dos la crean a
  la vez reintenta una vez). `ActivityRecorderIT` (4) pasa: dos organizaciones con la misma cohorte
  inventada ven cada una lo suyo; la última actividad no retrocede con un evento que llega tarde;
  diez llamadas a la vez para un alumno nuevo suman diez; sin organización en el hilo lanza. En la
  base local quedaron `reporting_student_activity`, `reporting_alert_threshold`, `reporting_alert`
  y `reporting_alert_breach`, con la migración `202612192200` aplicada. Gate verde en 53 s
  (backend completo, 46 s).
- **Roturas a propósito:** sin el reintento, el test de los diez a la vez da error; sin el bloqueo
  da "expected 10 but was 2". Restaurado y comparado con la copia.
- **Cambió respecto del plan:**
  - El único de umbrales vivos usa `NULLS NOT DISTINCT` en vez de `coalesce(cohort_id)`.
  - `reporting_alert` lleva `NOT NULL` y clave foránea al umbral, y un check de que `RESOLVED` va
    con `resolved_at`.
  - `ActivityRecorder` bloquea la fila además de reintentar (el plan solo decía "crea la fila").
  - Las tres llamadas mueven la última actividad (`PLAN.md` §11 n.º 78).
- **Se amplió lo que puede tocar:** nada.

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

- **Entregado:** `identity.spi.OrganizationDirectory.activeIds()`, implementado por
  `identity.application.OrganizationDirectoryService` (sin organización en el hilo, ordenado por
  id). `DirectorioDeOrganizacionesIT` (1) pasa: una organización suspendida no aparece, la activa
  sí, sin `TenantScope` y también dentro de uno. Gate verde en 52 s.
- **Roturas a propósito:** sin filtrar por estado, el test falla ("not to contain"). Restaurado y
  comprobado con `git diff`.
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar (`fuera-de-alcance`):** `identity/domain/port/Organizations.java`,
  para sumar `findIdsByStatus(OrganizationStatus)`, una consulta de solo los ids. Sin eso había que
  cargar todas las organizaciones y filtrarlas en memoria, cada 15 minutos. Es una línea en el
  port, sin cambios en lo que ya existía (`PLAN.md` §11 n.º 80).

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

- **Entregado:** `ReportingPermissions` y `ReportingPermissionGrants` (administrador los cuatro;
  gestor `reports.read`; docente `reports.read` y `alerts.read`; alumno ninguno),
  `CohortReportAccess` (la regla de quién ve qué), `CohortReportGuard` (404 si la cohorte no existe
  para `courses.spi`, 403 sin acceso), `CohortStudents` (padrón más actividad), `CohortPanelService`
  y `GET /api/v1/reporting/cohorts/{cohortId}/panel`. `CohortReportAccessTest` (5) y `PanelIT` (7)
  pasan: criterios 5 (`el_docente_asignado_ve_a_los_validados_con_su_actividad_y_su_riesgo`), 6
  (`sin_asignacion_es_403_y_una_cohorte_ajena_o_inexistente_es_404`), 7, 8, 9 (pendiente y
  retirado no aparecen, en el primero) y 19 (`si_pasan_los_dias_sin_actividad_el_panel_muestra_el_riesgo_nuevo`),
  más el gestor y la cohorte vacía. Gate verde en 56 s.

  Con `curl` contra la app local (`demo`): el docente crea una materia y una cohorte, la activa,
  el alumno se inscribe y el docente lo aprueba. Panel de la cohorte del docente: 200, con el
  alumno en `GREEN` e `INSUFFICIENT_SAMPLE`. Panel de una cohorte creada por el administrador:
  403 ("No tiene acceso a los reportes de esta cohorte."). El alumno: 403.
- **Roturas a propósito:** el gestor tratado como docente: falla `CohortReportAccessTest`. Un guard
  que deja pasar siempre: fallan 2 de `PanelIT` (403 esperado, 200 recibido). El panel sin la
  actividad: fallan 2 de `PanelIT`. Restaurado y comparado con la copia.
- **Cambió respecto del plan:**
  - `PanelAccess` pasa a llamarse `CohortReportAccess`, porque también lo usan las alertas.
  - El gestor se reconoce por el rol de la cuenta (`PLAN.md` §11 n.º 77).
  - Manda el código actual de `courses` sobre la spec: para el `spi` una cohorte dada de baja no
    existe (n.º 60) y su panel es 404; `cohortsWhereStaff` incluye las archivadas (n.º 64).
- **Se amplió lo que puede tocar:** nada.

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
- **Entregado:** `ThresholdService`, `AlertService`, `AlertEvaluator`, `OpenAlerts`,
  `AlertEvaluationJob` (cada 15 minutos, una organización activa por vez, cada una en su
  `TenantScope`), `ThresholdController` (`/api/v1/reporting/alert-thresholds`) y `AlertController`
  (`/api/v1/reporting/alerts`: listar, `POST /evaluate`, `POST /{id}/resolve`). Mapa:
  `docs/mapa-funcionalidades/panel-docente.md` y `alertas.md`. `AlertasIT` (12) pasa: criterio 10
  (`un_umbral_invalido_es_400_y_uno_repetido_409`), 11 y 12
  (`con_dos_de_cinco_en_rojo_abre_una_alerta_una_sola_vez_y_se_cierra_sola_cuando_dejan_de_estarlo`),
  13 (`con_duracion_de_30_minutos_…`), 14 (`un_umbral_de_todas_las_cohortes_…`), 15
  (`un_umbral_apagado_no_abre_alertas`), 16 (`el_administrador_cierra_una_alerta_a_mano_…`), 17
  (`el_docente_ve_solo_las_alertas_de_sus_cohortes_…`) y 18
  (`la_evaluacion_programada_deja_cada_alerta_en_su_organizacion`); además cambiar, apagar y borrar
  un umbral, el reinicio de la duración, el cron y la paginación. `./mvnw verify -Dmodulo=reporting`
  en 31 s.

  Con `curl` contra la app local (`demo`), sobre la cohorte de T5 con la inscripción corrida 11
  días atrás en la base: el panel muestra al alumno en `RED` con `INACTIVITY_GT_10_DAYS`. El
  administrador crea un umbral `HIGH_RISK_STUDENTS_RATE` con máximo 0 (201) y pide evaluar (200):
  alerta `ACTIVE` con `currentValue: 100.00` y detalle "Alumnos en riesgo alto: 100.00, fuera del
  rango (máximo 0.00).". La ven el administrador y el docente en `GET /alerts?status=ACTIVE`. El
  docente no la puede cerrar (403); el administrador sí (200, `RESOLVED` con `resolvedAt`, "Cerrada
  a mano por un administrador."), y la lista de abiertas queda vacía. Un segundo umbral igual: 409.
  El gestor lista alertas: 403. Evaluar de nuevo abre otra, porque sigue fuera de rango. Después se
  apagó la app y se borraron las filas creadas (`reporting_*` y `courses_*` quedaron en cero).
- **Roturas a propósito:** que la alerta no se cierre sola y que un umbral apagado se evalúe:
  fallan 2 de `AlertasIT` (criterios 12 y 15). Que el docente vea todas las alertas y que la
  evaluación ignore la ventana guardada: fallan 3 (criterios 13 y 17 y el reinicio de la duración).
  Restaurado y comparado con la copia.
- **Cambió respecto del plan:**
  - La evaluación de un par bloquea la fila del umbral, además del reintento (`PLAN.md` §11
    n.º 75).
  - El docente sin `cohortId` ve las alertas de todas sus cohortes (n.º 72).
  - Un umbral de una cohorte se evalúa también si está archivada (n.º 71).
  - Un test de que la tarea queda programada cada 15 minutos, como `PurgaIT`.
  - El resto de las decisiones nuevas: n.º 68 a 79.
- **Se amplió lo que puede tocar:** nada.
