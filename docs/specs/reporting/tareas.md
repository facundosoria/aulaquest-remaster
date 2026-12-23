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

## Después de la revisión

Revisó otro agente siguiendo `docs/revision.md` (commit `38c7214e`) y encontró cuatro cosas, más
la decisión 70. Están en `docs/fallos.md` y corregidas (gate verde en 68 s, `reporting/T7`). Cada regla nueva se
comprobó rompiendo el código a propósito, de a una (trece roturas, trece atrapadas), y probando
contra la app levantada en `local`.

1. **Seis reglas que ningún test vigilaba** (T6, `criterio-sin-test`). Un test por regla en
   `AlertasIT`, cada uno con su rotura:
   - Cambiar un umbral reinicia la ventana (`AlertThreshold.update` mueve `updatedAt`):
     `cambiar_un_umbral_con_la_ventana_abierta_reinicia_la_cuenta_de_la_duracion` (umbral de 30
     minutos con la ventana corrida 30 minutos; después del `PUT`, la evaluación espera; 30 minutos
     más, abre). Rotura: `update` sin mover `updatedAt`: abre en la primera evaluación.
   - La evaluación mira `evaluable` con la fila bloqueada:
     `un_umbral_que_se_apaga_mientras_la_evaluacion_espera_su_fila_no_abre_alerta`. Otra
     transacción toma la fila del umbral; la evaluación (que ya leyó el umbral prendido) espera; la
     otra lo apaga y confirma. Rotura: sin el filtro, abre la alerta.
   - El cierre a mano bloquea el umbral:
     `el_cierre_a_mano_espera_a_la_evaluacion_que_tiene_el_umbral`. Con el mismo patrón, la otra
     transacción cierra la alerta como una evaluación ("Volvió al rango."); el cierre a mano espera
     y responde la alerta como la dejó la evaluación. Rotura: sin el bloqueo, el cierre a mano no
     espera y la "evaluación" encuentra la alerta ya cerrada (el test da error).
   - El cierre a mano borra la ventana:
     `cerrar_a_mano_borra_la_ventana_y_la_evaluacion_siguiente_vuelve_a_esperar`. Rotura: sin
     borrarla, la evaluación siguiente abre otra en el acto.
   - Borrar un umbral cierra sus alertas abiertas: `borrar_un_umbral_cierra_sus_alertas_abiertas`
     (queda `RESOLVED` con "Cerrada porque se borró el umbral."). Rotura: sin `resolveAll`, sigue
     `ACTIVE`.
   - El umbral de una cohorte archivada se evalúa (n.º 71):
     `el_umbral_de_una_cohorte_archivada_se_sigue_evaluando_y_el_de_todas_no_la_mira` (se archiva por
     la API de `courses`, con la condición final cargada; un umbral para todas no la mira). Rotura:
     buscar la cohorte del umbral entre las activas: no abre nada.
2. **La evaluación usaba la hora y el valor de antes del bloqueo** (T6, `carrera-sin-bloqueo`).
   `AlertEvaluator.apply` toma la hora y mide el indicador después de bloquear la fila del umbral;
   el padrón y la actividad se leen en cada par, ya no una vez por cohorte (n.º 83). Tests, con el
   mismo patrón de la otra transacción, que se puede ordenar porque la evaluación no puede pasar el
   bloqueo hasta que la otra confirma:
   `la_evaluacion_que_espera_el_umbral_mide_despues_de_esperar` (mientras espera, el único alumno
   hace un intento: la alerta se cierra con 0) y
   `la_evaluacion_que_espera_el_umbral_toma_la_hora_despues_de_esperar` (la ventana empieza después
   de que la otra soltó la fila). Roturas: medir antes del bloqueo (la alerta sigue `ACTIVE` con 100)
   y tomar la hora al empezar la organización (la ventana empieza antes de soltar la fila).
3. **Una duración con decimales se truncaba** (T2, `valor-cambiado-sin-avisar`). `ThresholdRequest`
   recibe `durationMinutes` como `BigDecimal` y `ThresholdSettings.durationMinutes` responde 400 si
   tiene decimales o está fuera de rango (`15.0` vale 15). La configuración global de Jackson no se
   tocó (n.º 84). Tests: en `AlertasIT`, `POST` con `15.5` y `PUT` con `30.5`, 400; en
   `ThresholdTest`, `la_duracion_que_llega_de_afuera_tiene_que_ser_entera_y_no_se_trunca`. Rotura:
   volver a `Integer` en el DTO (fallan los dos de `AlertasIT`: 201 y 200).
4. **Fuera de alcance de T4** (`docs/fallos.md`): T4 tocó `identity/domain/port/Organizations.java`
   (sumó `findIdsByStatus`) con "No puede tocar: el resto de `identity`". Lo anotó en "Se amplió lo
   que puede tocar" (n.º 80), pero no avisó antes. Es el mismo caso que `courses/T1`. Queda dicho:
   T4 tocó también ese archivo.

**La decisión 70 vuelve a lo que hacía el viejo.** En el `PUT`, la duración que no viene (o viene en
`null`) queda como estaba, como `AlertThresholdServiceImpl.java:145-153` y como la n.º 57. Antes la
borraba: un `PUT` que solo apagaba el umbral le sacaba la duración. Se reescribió la n.º 70 (con la
alternativa descartada) y se ajustaron `spec.md`, `plan.md` y el mapa. Test: en
`un_umbral_cambia_su_rango_se_apaga_y_se_borra_…`, el `PUT` que apaga sin duración responde
`durationMinutes: 45`. Rotura: reemplazar la duración siempre (falla ese test).

De las dudas del revisor, se cerraron las cuatro por la opción conservadora:

- **Un solo punto para "quién ve qué"** (n.º 85). Sin `cohortId`, `AlertService.list` filtra
  `cohortsWhereStaff` con `CohortReportAccess.canSee` y el papel de cada cohorte, la misma regla que
  con `cohortId`. Test:
  `sin_cohorte_un_gestor_con_permiso_de_alertas_ve_lo_mismo_que_cohorte_por_cohorte`: un gestor
  asignado como gestor en una cohorte y como docente en otra, con `reporting.alerts.read` armado en
  el test (`AuthenticatedUser` construido a mano y `AlertService` llamado dentro de su
  `TenantScope`; el rol `GESTOR` no tiene ese permiso y no se tocaron los permisos), ve sin
  `cohortId` solo la primera, y pidiendo la segunda recibe 403. Rotura: dejar pasar cualquier papel
  (ve las dos).
- **`ActivityRecorder` dentro de una transacción ajena** (n.º 82). Su `TransactionTemplate` usa
  `PROPAGATION_REQUIRES_NEW`. Tests en `ActivityRecorderIT`:
  `dentro_de_una_transaccion_abierta_el_reintento_funciona` (otra transacción crea la fila del
  alumno y no confirma hasta que la llamada choca contra el índice único; la llamada, hecha con una
  transacción abierta, reintenta, la de afuera sigue sana y quedan 2 intentos) y
  `llamado_despues_del_commit_de_otra_transaccion_guarda` (desde `afterCommit`, como un oyente
  posterior al commit). Rotura: sin `REQUIRES_NEW`, fallan los dos ("current transaction is
  aborted" y "No active transaction").
- **`PUT` con `cohortId: null`** (n.º 81): queda como estaba. `null` es "no vino" y la cohorte de un
  umbral no cambia. Anotado en `ThresholdRequest`, `ThresholdInput`, la spec y el mapa.
- **Dos `POST` iguales a la vez.** Test barato:
  `dos_umbrales_iguales_a_la_vez_el_segundo_es_409`. Otra transacción guarda el umbral y no
  confirma; el `POST` no lo ve, choca contra el índice único al confirmarse la otra y responde 409
  con el detalle de umbral repetido. Rotura: sin el `catch`, responde el 409 genérico del manejador
  ("La operación choca con un dato ya existente.").

Con `curl` contra la app local (`demo`): el docente crea una materia y una cohorte; el
administrador crea un umbral con `durationMinutes: 15.5` (400, "La duración va en minutos
enteros.") y con 30 (201); un `PUT` con `{"maxValue":60,"enabled":false}` responde 200 con el umbral
apagado, `durationMinutes: 30` y su cohorte; un `PUT` con `45.5`, 400; con otra cohorte, 400; con 45,
200; evaluar, 200 `[]`; borrar, 204. Después se apagó la app y se borraron las filas creadas
(`reporting_*` y `courses_*` quedaron en cero).

**Se amplió lo que puede tocar** para estas correcciones: `reporting` (código y tests),
`docs/specs/reporting/spec.md` y `plan.md`, `docs/mapa-funcionalidades/alertas.md`,
`docs/fallos.md` y `PLAN.md` §11 (n.º 70, 72 y 81 a 85) y §12.

## T7 — La actividad llega por eventos

- **Depende de:** T3, T5, `challenges` y `economy` (publican los eventos)
- **Puede tocar:** `backend/**/reporting/**` (código y tests), `docs/specs/reporting`,
  `docs/mapa-funcionalidades`, `docs/remaster/PLAN.md` §11 (n.º 270 a 279)
- **No puede tocar:** otros módulos, `e2e/`
- **Se amplió lo que puede tocar:** la coordinación sumó un solo archivo de `e2e/`,
  `e2e/tests/panel-alertas.spec.ts`; y `docs/fallos.md` para las filas de la revisión.
- **Qué hacer:** oyentes posteriores al commit de `AttemptGraded`, `ChallengeResultChanged` y
  `LivesExhausted` que carguen la actividad, idempotentes y sin lanzar.
- **Listo cuando:** criterios 20 a 25 + gate en verde.
- **Evidencia:** resultado de `ActividadPorEventosIT` y las roturas a propósito.
- **Entregado:** `ActivityEvents`; `ActivityRecorder` con las variantes por referencia y
  `resultsChanged`; `CountedFact` y la migración `V202612221000__reporting_hechos_contados.sql`
  (una tabla nueva, no cambia datos). `ActividadPorEventosIT` (9) pasa, junto con
  `ActivityRecorderIT`, `PanelIT` y `AlertasIT`:

  | Criterio | Test |
  |---|---|
  | 20 y 21 | `abrir_y_entregar_llegan_al_panel_y_un_desaprobado_que_aprueba_no_cuenta_dos_veces` |
  | 22 y 23 | `quedarse_sin_vidas_se_cuenta_una_vez_y_los_eventos_repetidos_no_suman` |
  | 23, a la vez | `el_mismo_intento_entregado_cinco_veces_a_la_vez_suma_uno` |
  | Abrir otro desafío mueve la última actividad | `abrir_un_segundo_desafio_mueve_la_ultima_actividad` |
  | La recuperación cuenta como intento | `un_intento_de_recuperacion_tambien_cuenta_como_intento` |
  | 25 | `un_intento_vencido_cuenta_pero_la_ultima_actividad_queda_en_la_apertura` y `quedarse_sin_vidas_por_vencimiento_no_mueve_la_ultima_actividad` |
  | 24 | `un_hecho_que_no_se_puede_guardar_no_le_lanza_a_quien_publico` |
  | Regla 10 (leer con el bloqueo) | `los_resultados_se_leen_despues_de_esperar_la_fila` |

- **Roturas a propósito** (de a una, todas atrapadas): sin el oyente de `AttemptGraded` (3 tests);
  sin el de `ChallengeResultChanged` (2); sin el de `LivesExhausted` (1); resultados que suman en vez
  de reemplazar (2); sin guardar la constancia (3); leer los resultados antes del bloqueo (1); el
  oyente sin atrapar la excepción (1). Restaurado.
- **Después de la revisión** (sin bloqueantes): los dos tests nuevos, comprobados rompiendo el código:
  sin `touched` en `StudentActivity.results` falla el de la última actividad; con un filtro que saltea
  los intentos de recuperación falla el de recuperación.
- **El vencimiento no es actividad** (decisión del dueño del 2026-12-22, n.º 272). Roturas, de a
  una: `AttemptGraded` vencido que mueve la fecha (fallan los 2 tests del criterio 25); el cambio de
  resultado al corregir que la mueve (1); las vidas agotadas que la mueven (1); un intento entregado
  que no la mueve (1). La app levantada no se volvió a probar después de este cambio.
- **Contra la app levantada** (2026-12-22, `local` con una base descartable; lo corrió la
  coordinación): 55 de 55 recorridos de `e2e` en verde, incluido "el panel muestra los intentos del
  alumno".

## Deuda: los intentos se preguntan a `challenges` (n.º 385)

- **Puede tocar:** `reporting`, el `spi` y la lectura nueva de `challenges`, sus tests, esta spec, el
  mapa, `docs/fallos.md` y `PLAN.md` §11 (n.º 385).
- **Tests** (`IntentosPorTotalIT`), cada uno con su rotura:

  | Regla | Test | Rotura que lo hace fallar |
  |---|---|---|
  | Un aviso perdido se recupera y repetirlo no suma | `un_aviso_perdido_se_recupera_…` | sumar de a uno |
  | Abrir otro desafío también lo recupera | el mismo | que la apertura no copie los intentos |
  | Cuenta la recuperación; no el abierto | el mismo | restar las recuperaciones; sumar los abiertos |
  | El total se lee con la fila bloqueada | `el_total_se_lee_despues_de_esperar_la_fila` | leerlo antes del bloqueo |
  | El cancelado no cuenta | `un_intento_cancelado_no_cuenta` | contar todo lo que no esté abierto |
  | El cambio de resultado también recupera | `un_cambio_de_resultado_tambien_recupera_los_intentos` | que `resultsChanged` no pregunte los intentos |
  | Otra cohorte no suma | `el_total_es_de_la_organizacion_la_cohorte_y_el_alumno` | contar sin filtrar la cohorte |

  Otra organización tampoco suma (mismo test): lo hace `@TenantId` en el intento, sin rotura propia.
- **Pendiente, lo decide el dueño:** dos tests de `ActividadPorEventosIT` fallan porque publican o
  registran un intento que `challenges` no tiene
  (`un_intento_de_recuperacion_tambien_cuenta_como_intento` y
  `el_mismo_intento_entregado_cinco_veces_a_la_vez_suma_uno`). No se tocaron. El cambio propuesto
  conserva nombres y aserciones y solo cambia la preparación (un intento real); con él la clase entera
  queda en verde. Hasta entonces el gate está en rojo.
