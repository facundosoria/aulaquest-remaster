# Auditoría de tablas: sistema viejo y monolito

Relevamiento del 2026-12-21 sobre la rama `remaster`. Cubre las tablas que crean las migraciones de los 13
servicios con base de `services/` (`api-gateway` no tiene) y las que ya creó el monolito en
`backend/src/main/resources/db/migration/`. Es solo documentación: no cambia código, migraciones ni specs.

## Cómo se hizo

- **Tablas viejas.** Se leyeron todas las migraciones Flyway de cada servicio en el orden de versión y se
  siguió cada `CREATE TABLE`, `DROP TABLE` y `ALTER TABLE … RENAME TO` / `RENAME TABLE`. Cuenta el estado
  final: una tabla borrada no entra (hay 41 borradas); una renombrada entra con su nombre final y
  la migración que la crea, con la nota de dónde se renombró. No entran las tablas temporales
  (`CREATE TEMP TABLE … ON COMMIT DROP`), las 5 vistas, los scripts H2 de prueba
  (`accounting/src/main/resources/db/{accounts,coins,inventory}/h2/`, que repiten tablas ya contadas) ni
  los scripts a mano de `market/src/main/resources/db/manual/` (Flyway no los lee:
  `market/src/main/resources/application.properties:390`; repiten `goal*` de `V3__goals_schema.sql` y
  `V6__goal_notifications.sql`). Tampoco `llm-service/labs/`, que no es la aplicación.
- **Quién la usa.** Se buscó en `src/main` de cada servicio, sin tests: primero una entity
  (`@Table`, `@JoinTable`, `@CollectionTable`), después una cadena con SQL que nombre la tabla. Se cita el
  primer lugar encontrado; no es la lista completa de lectores. "Nadie" quiere decir que ninguna de las dos
  búsquedas la encontró. Las tablas espejo que escribe un trigger o un listener citan ese trigger o
  listener.
- **Clases.** `dominio` (dato propio del negocio), `copia` (dato de otro servicio traído por evento o
  HTTP), `outbox`, `saga` (reservas, confirmaciones, compensaciones, pasos remotos, conciliaciones),
  `idempotencia` (eventos procesados, claves de pedido), `estado de Kafka` (ingesta, cartas muertas,
  puntos de control), `auditoría o historial`, `configuración` (catálogos y ajustes), `sin uso` y una
  clase más, `técnica` (candados entre réplicas, colas internas, contadores de límite, latidos), que no
  entraba en ninguna de las otras.
- **Destino.** Sale de los `plan.md` de `docs/specs/` (sección "Datos"), de su "Fuera de alcance" y de
  `docs/remaster/PLAN.md` §2, §5, §10 y §11. "Spec siguiente `x`" es una spec nombrada en el
  "Fuera de alcance" de la spec del módulo que todavía no existe. "Sin spec" quiere decir que ningún
  documento de `docs/specs/` la nombra. El monolito arranca con base vacía (`PLAN.md` §2): el destino dice
  dónde vive ese dato, no que se migre.
- "Qué guarda" sale de las columnas y los comentarios de la migración citada.
- Las citas de migración son relativas a la carpeta de migraciones del servicio; las de código, a la
  carpeta de código que encabeza cada sección.

## Parte 1. Tablas del sistema viejo

### accounting (30 tablas)

Base: MySQL. Migraciones en `services/accounting/src/main/resources/db/migration/`; código en `services/accounting/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| audit_entries | V20261017153000__create_audit_entries.sql:27 | SQL en `repositories/audit/JdbcAuditEntryReader.java:64` | Registro de auditoría de operaciones sobre cuentas (actor, acción, resultado, motivo). | auditoría o historial | `economy`, spec siguiente `economy-reportes` ("la auditoría de una cuenta"). Ver dudas. |
| audit_entries_audit | V20261017153000__create_audit_entries.sql:50 | trigger (`V20261017153000__create_audit_entries.sql:77`); la purga la recorre (`services/audit/AuditRetentionTables.java:17`) | Espejo por trigger del registro de auditoría. | auditoría o historial | Desaparece: espejo por trigger. |
| challenge_life_outcomes | V20261107120000__create_challenge_life_outcomes.sql:14 | entity `ChallengeLifeOutcomeEntity` (`entity/challenges/ChallengeLifeOutcomeEntity.java:32`) | Efecto neto sobre las vidas del cierre de un desafío, con versión y reversión. | dominio | `economy`: se funde con `economy_settlement` y `economy_life_hold`. |
| challenge_life_outcomes_audit | V20261107120000__create_challenge_life_outcomes.sql:56 | trigger (`V20261107120000__create_challenge_life_outcomes.sql:87`); la purga la recorre (`services/audit/AuditRetentionTables.java:18`) | Espejo por trigger de los efectos sobre vidas. | auditoría o historial | Desaparece: espejo por trigger. |
| challenge_result_revisions | V20261022160000__challenge_result_revisions.sql:21 | entity `ChallengeResultRevisionEntity` (`entity/challenges/ChallengeResultRevisionEntity.java:28`) | Revisión de resultado de un desafío y las monedas que ajusta. | dominio | `economy`, spec siguiente `economy-items` (rectificación de un resultado). |
| challenge_result_revisions_audit | V20261022160000__challenge_result_revisions.sql:43 | trigger (`V20261022160000__challenge_result_revisions.sql:66`); la purga la recorre (`services/audit/AuditRetentionTables.java:19`) | Espejo por trigger de las revisiones. | auditoría o historial | Desaparece: espejo por trigger. |
| challenge_settlements | V20261014173057__create_challenge_settlements.sql:20 | entity `ChallengeSettlementEntity` (`entity/challenges/ChallengeSettlementEntity.java:27`) | Liquidación del cierre de un desafío por cuenta (veredicto, evento de origen). | dominio | `economy`: se funde con `economy_settlement`. |
| challenge_settlements_audit | V20261014173057__create_challenge_settlements.sql:45 | trigger (`V20261014173057__create_challenge_settlements.sql:67`); la purga la recorre (`services/audit/AuditRetentionTables.java:20`) | Espejo por trigger de las liquidaciones. | auditoría o historial | Desaparece: espejo por trigger. |
| cohort_archive_jobs | V20260925120001__create_cohort_archive_jobs.sql:1 | entity `CohortArchiveJobEntity` (`entity/accounts/CohortArchiveJobEntity.java:25`) | Trabajo asíncrono que archiva las cuentas de una cohorte al llegar el evento de `course`. | saga | Desaparece: archivar cierra las cuentas en la misma transacción (`economy_account.status`). |
| cohort_archive_jobs_audit | V20260925120002__audit_account_configuration.sql:17 | trigger (`V20260925120002__audit_account_configuration.sql:63`); la purga la recorre (`services/audit/AuditRetentionTables.java:21`) | Espejo por trigger de esos trabajos. | auditoría o historial | Desaparece: espejo por trigger. |
| coin_holds | V5__create_coin_holds.sql:7 | entity `CoinHoldEntity` (`entity/coinholds/CoinHoldEntity.java:37`) | Reserva de monedas por orden de `market`, con vencimiento y motivo de liberación. | saga | Desaparece para la compra directa (saga); vuelve con `economy-reservas` para subastas y metas. |
| coin_holds_audit | V9__create_audit_tables.sql:95 | trigger (`V10__create_audit_triggers.sql:100`); la purga la recorre (`services/audit/AuditRetentionTables.java:22`) | Espejo por trigger de las reservas de monedas. | auditoría o historial | Desaparece: espejo por trigger. |
| coins_ledgers | V2__create_coins_ledgers.sql:4 | entity `CoinsLedgerEntryEntity` (`entity/coins/CoinsLedgerEntryEntity.java:37`) | Libro de monedas: asiento con monto, saldo resultante, tipo, referencia y reversión. | dominio | `economy`: `economy_coin_entry`. |
| coins_ledgers_audit | V9__create_audit_tables.sql:28 | trigger (`V10__create_audit_triggers.sql:41`); la purga la recorre (`services/audit/AuditRetentionTables.java:23`) | Espejo por trigger del libro de monedas. | auditoría o historial | Desaparece: espejo por trigger; el libro ya es inmutable. |
| inventory_item_transitions | V20261020145753__create_inventory_item_transitions.sql:23 | entity `InventoryItemTransitionEntity` (`entity/inventory/InventoryItemTransitionEntity.java:23`) | Historial de transiciones de un ítem (reserva, consumo, cargas restantes). | auditoría o historial | `economy`, spec siguiente `economy-items` / `economy-reportes` ("historial de ítems"). |
| inventory_item_transitions_audit | V20261020145753__create_inventory_item_transitions.sql:65 | trigger (`V20261020145753__create_inventory_item_transitions.sql:89`); la purga la recorre (`services/audit/AuditRetentionTables.java:24`) | Espejo por trigger del historial de ítems. | auditoría o historial | Desaparece: espejo por trigger. |
| inventory_items | V4__create_inventory_items.sql:4 | entity `InventoryItemEntity` (`entity/inventory/InventoryItemEntity.java:35`) | Ítem comprado por el alumno: tipo, efecto, cargas, estado y desafío que lo reservó o consumió. | dominio | `economy`: `economy_item` (equipar y consumir: `economy-items`). |
| inventory_items_audit | V9__create_audit_tables.sql:70 | trigger (`V10__create_audit_triggers.sql:69`); la purga la recorre (`services/audit/AuditRetentionTables.java:25`) | Espejo por trigger del inventario. | auditoría o historial | Desaparece: espejo por trigger. |
| life_holds | V6__create_life_holds.sql:5 | entity `LifeHoldEntity` (`entity/lifeholds/LifeHoldEntity.java:31`) | Vida en juego por desafío, con vencimiento y motivo de liberación. | dominio | `economy`: `economy_life_hold` (una por intento, sin vencimiento). |
| life_holds_audit | V9__create_audit_tables.sql:116 | trigger (`V10__create_audit_triggers.sql:127`); la purga la recorre (`services/audit/AuditRetentionTables.java:26`) | Espejo por trigger de las vidas en juego. | auditoría o historial | Desaparece: espejo por trigger. |
| lives_ledgers | V3__create_lives_ledgers.sql:5 | entity `LivesLedgerEntryEntity` (`entity/lives/LivesLedgerEntryEntity.java:42`) | Libro de vidas: asiento con cantidad, vidas resultantes, tipo y referencia. | dominio | `economy`: `economy_life_entry`. |
| lives_ledgers_audit | V9__create_audit_tables.sql:49 | trigger (`V10__create_audit_triggers.sql:55`); la purga la recorre (`services/audit/AuditRetentionTables.java:27`) | Espejo por trigger del libro de vidas. | auditoría o historial | Desaparece: espejo por trigger. |
| outbox_events | V7__create_outbox_events.sql:7 | entity `OutboxEventEntity` (`entity/messaging/OutboxEventEntity.java:25`) | Eventos a publicar en Kafka. | outbox | Desaparece: outbox entre servicios. |
| outbox_events_audit | V9__create_audit_tables.sql:136 | trigger (`V10__create_audit_triggers.sql:150`); la purga la recorre (`services/audit/AuditRetentionTables.java:33`) | Espejo por trigger del outbox. | auditoría o historial | Desaparece. |
| processed_events | V8__create_processed_events.sql:4 | entity `ProcessedEventEntity` (`entity/messaging/ProcessedEventEntity.java:24`) | Eventos de Kafka ya consumidos, con el resultado guardado. | idempotencia | Desaparece: idempotencia de Kafka. |
| processed_events_audit | V9__create_audit_tables.sql:155 | trigger (`V10__create_audit_triggers.sql:173`); la purga la recorre (`services/audit/AuditRetentionTables.java:34`) | Espejo por trigger de los eventos consumidos. | auditoría o historial | Desaparece. |
| revoked_orders | V20261018170000__inventory_items_revoked.sql:27 | SQL en `repositories/inventory/JpaRevokedOrderRepository.java:33` | Órdenes de `market` revocadas (ítem devuelto) con su evento. | saga | Desaparece: compensación de la saga de compra. |
| revoked_orders_audit | V20261018170000__inventory_items_revoked.sql:45 | trigger (`V20261018170000__inventory_items_revoked.sql:65`); la purga la recorre (`services/audit/AuditRetentionTables.java:28`) | Espejo por trigger de las órdenes revocadas. | auditoría o historial | Desaparece: espejo por trigger. |
| student_accounts | V1__create_student_accounts.sql:5 | entity `StudentAccountEntity` (`entity/accounts/StudentAccountEntity.java:39`) | Cuenta del alumno en una cohorte: saldo, saldo reservado, vidas, vidas reservadas y perdidas. | dominio | `economy`: `economy_account`. |
| student_accounts_audit | V9__create_audit_tables.sql:6 | SQL en `repositories/accounts/JpaStudentAccountRepository.java:140` | Espejo por trigger de cada cambio de la cuenta. | auditoría o historial | Desaparece: espejo de auditoría por trigger (`docs/specs/economy/spec.md`, Desaparecen). |

### backoffice (45 tablas)

Base: PostgreSQL (esquemas `administration` y `reporting`). Migraciones en `services/backoffice/src/main/resources/db/migration/`; código en `services/backoffice/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| alert | V23__reporting_alerts.sql:41 | entity `Alert` (`reporting/entities/Alert.java:31`) | Alerta disparada por un umbral (valor, estado, fechas). | dominio | `reporting`: `reporting_alert`. |
| alert_breach | V168__reporting_alert_breach_window.sql:6 | entity `AlertBreach` (`reporting/entities/AlertBreach.java:16`) | Desde cuándo un curso está fuera de un umbral. | dominio | `reporting`: `reporting_alert_breach`. |
| alert_threshold | V23__reporting_alerts.sql:10 | entity `AlertThreshold` (`reporting/entities/AlertThreshold.java:27`) | Umbral de un indicador por curso. | dominio | `reporting`: `reporting_alert_threshold`. |
| audit_entry | V178__administration_audit_entry.sql:2 | entity `AuditEntry` (`administration/entities/AuditEntry.java:21`) | Registro de auditoría administrativa (quién cambió qué, valor anterior y nuevo). | auditoría o historial | `administration`, spec siguiente `administration-auditoria`. |
| cohort_academic_outcome | V172__reporting_cohort_academic_outcome.sql:16 | entity `CohortAcademicOutcome` (`reporting/entities/CohortAcademicOutcome.java:26`) | Conteo de estados académicos finales de la cohorte, copiado. | copia | Desaparece: `courses_enrollment.final_status` por `courses.spi`. |
| cohort_roster | V19__reporting_cohort_read_model.sql:9 | entity `CohortRoster` (`reporting/entities/CohortRoster.java:22`) | Padrón de la cohorte copiado de `course` por eventos. | copia | Desaparece: se pregunta a `courses.spi` (`PLAN.md` §11 n.º 34). |
| course_organization | V150__reporting_organization_scope.sql:30 | entity `CourseOrganization` (`reporting/entities/CourseOrganization.java:21`) | A qué organización pertenece cada cohorte, copiado por eventos. | copia | Desaparece: el dato está en `courses_cohort.organization_id`. |
| course_organization_repair | V181__course_organization_invalidation.sql:16 | nadie | Evidencia de reparación de asociaciones cohorte-organización, solo para operador. | sin uso | Desaparece: reparación de una copia que ya no existe. |
| export_job | V25__reporting_export_job.sql:8 | entity `ExportJob` (`reporting/entities/ExportJob.java:27`) | Exportación de un reporte en segundo plano, con el archivo generado. | dominio | `reporting`, spec siguiente `reporting-reportes`. |
| git_installation_flow | V157__organization_git_integration.sql:50 | entity `GitInstallationFlow` (`administration/entities/GitInstallationFlow.java:24`) | Flujo de instalación de GitHub en curso (hash del state). | dominio | `practical`: `practical_git_install_flow`. |
| git_installation_flow_legacy | V39__git_integration_global_repository.sql:30 (renombrada en `V157__organization_git_integration.sql:44`) | SQL en `administration/repositories/GitInstallationFlowRepository.java:38` | Flujos de instalación archivados anteriores a V157. | auditoría o historial | Desaparece: camino legacy. |
| git_integration | V157__organization_git_integration.sql:14 | entity `GitIntegration` (`administration/entities/GitIntegration.java:27`) | Instalación de la app de GitHub de la organización. | dominio | `practical`: `practical_git_connection`. |
| git_integration_idempotency | V157__organization_git_integration.sql:90 | entity `GitIntegrationIdempotency` (`administration/entities/GitIntegrationIdempotency.java:23`) | `Idempotency-Key` del `PUT` de la integración Git. | idempotencia | Desaparece: idempotencia por clave. |
| git_integration_idempotency_legacy | V39__git_integration_global_repository.sql:54 (renombrada en `V157__organization_git_integration.sql:84`) | nadie | Claves de idempotencia archivadas anteriores a V157. | sin uso | Desaparece: camino legacy sin lector. |
| git_integration_legacy | V39__git_integration_global_repository.sql:6 (renombrada en `V157__organization_git_integration.sql:8`) | nadie | Filas archivadas de la integración Git anteriores a V157. | sin uso | Desaparece: camino legacy sin lector. |
| global_parameter | V2__global_parameter.sql:7 | entity `GlobalParameter` (`administration/entities/GlobalParameter.java:27`) | Valor global (de plataforma) de cada parámetro `PAR-*`. | configuración | `administration`: se funde con `administration_parameter_definition.default_value`. |
| global_parameter_history | V7__global_parameter_history.sql:5 | entity `GlobalParameterHistory` (`administration/entities/GlobalParameterHistory.java:26`) | Historial de cambios del valor global. | auditoría o historial | Desaparece hasta que se edite el valor de fábrica (cuentas de plataforma); entonces, `administration_parameter_change`. |
| idempotency_key | V4__idempotency_key.sql:9 | entity `IdempotencyKey` (`administration/entities/IdempotencyKey.java:21`) | Respuesta guardada por `Idempotency-Key` de los `PUT`. | idempotencia | Desaparece (`PLAN.md` §11 n.º 30). |
| ingested_event | V15__reporting_ingestion.sql:15 | entity `IngestedEvent` (`reporting/entities/IngestedEvent.java:30`) | Cada evento de Kafka ingerido por reporting, con su payload. | estado de Kafka | Desaparece: ingesta de Kafka. |
| ingestion_counter | V15__reporting_ingestion.sql:60 | entity `IngestionCounter` (`reporting/entities/IngestionCounter.java:18`) | Contadores de ingesta por equipo productor. | estado de Kafka | Desaparece: monitor de ingesta. |
| ingestion_failure | V155__reporting_ingestion_failure.sql:28 | entity `IngestionFailure` (`reporting/entities/IngestionFailure.java:29`) | Registros que la ingesta no pudo procesar (DLT, reintentos agotados). | estado de Kafka | Desaparece: cartas muertas. |
| manual_alert | V46__reporting_manual_alert.sql:9 | entity `ManualAlert` (`reporting/entities/ManualAlert.java:22`) | Alerta escrita por un docente y enviada como aviso a una cohorte. | dominio | `reporting`, spec siguiente `reporting-avisos`. |
| notice_dispatch | V38__notice_dispatch_and_csat.sql:5 | entity `NoticeDispatch` (`reporting/entities/NoticeDispatch.java:20`) | Aviso pedagógico manual de un docente a un alumno. | dominio | `reporting`, spec siguiente `reporting-avisos`. |
| organization_parameter | V151__organization_configuration_overrides.sql:4 | entity `OrganizationParameter` (`administration/entities/OrganizationParameter.java:24`) | Valor de un parámetro propio de una organización. | configuración | `administration`: `administration_parameter_value`. |
| organization_parameter_definition | V166__organization_parameter_definitions.sql:22 | entity `OrganizationParameterDefinition` (`administration/entities/OrganizationParameterDefinition.java:22`) | Parámetros propios (`org.*`) creados por una organización. | configuración | `administration`, spec siguiente `administration-parametros-propios`. |
| organization_parameter_history | V151__organization_configuration_overrides.sql:20 | entity `OrganizationParameterHistory` (`administration/entities/OrganizationParameterHistory.java:24`) | Historial de cambios del valor de una organización. | auditoría o historial | `administration`: `administration_parameter_change`. |
| organization_status | V150__reporting_organization_scope.sql:38 | SQL en `reporting/repositories/OrganizationStatusRepository.java:33` | Estado (activa, suspendida) de cada organización, copiado por eventos. | copia | Desaparece: `identity.spi`. |
| organization_system_setting | V151__organization_configuration_overrides.sql:38 | entity `OrganizationSystemSetting` (`administration/entities/OrganizationSystemSetting.java:21`) | Valor de un ajuste de sistema por organización. | configuración | `administration`: `administration_setting_value`. |
| outbox_message | V1__create_outbox_message.sql:10 | entity `OutboxMessage` (`administration/entities/OutboxMessage.java:23`) | Eventos de configuración a publicar. | outbox | Desaparece: outbox. |
| parameter_capability | V47__parameter_catalog_capabilities.sql:18 | entity `ParameterCapability` (`administration/entities/ParameterCapability.java:19`) | Catálogo de parámetros que declara cada servicio por evento (readiness, drift). | copia | Desaparece: catálogo declarado por eventos (`docs/specs/administration/spec.md`). |
| parameter_catalog_producer | V47__parameter_catalog_capabilities.sql:1 | entity `ParameterCatalogProducer` (`administration/entities/ParameterCatalogProducer.java:14`) | Qué servicio produce cada catálogo declarado. | copia | Desaparece: catálogo declarado por eventos. |
| parameter_catalog_snapshot | V47__parameter_catalog_capabilities.sql:36 | entity `ParameterCatalogSnapshot` (`administration/entities/ParameterCatalogSnapshot.java:18`) | Versión del catálogo recibida de cada servicio. | copia | Desaparece: catálogo declarado por eventos. |
| parameter_definition | V35__parameter_definitions.sql:13 | entity `ParameterDefinition` (`administration/entities/ParameterDefinition.java:23`) | Catálogo de parámetros con tipo, reglas y valor por defecto. | configuración | `administration`: `administration_parameter_definition`. |
| practice_course_summary | V174__reporting_practice_course_summary.sql:17 | entity `PracticeCourseSummary` (`reporting/entities/PracticeCourseSummary.java:21`) | Conteo de intentos prácticos por curso copiado de eventos. | copia | Desaparece: se pregunta a `practical` cuando exista (spec `reporting`, fuera de alcance). |
| processed_event | V5__processed_event.sql:17 | entity `ProcessedEvent` (`reporting/entities/ProcessedEvent.java:25`) | Eventos ya procesados por cada consumidor. | idempotencia | Desaparece: idempotencia de Kafka. |
| projection_checkpoint | V26__reporting_projection_checkpoint.sql:11 | entity `ProjectionCheckpoint` (`reporting/entities/ProjectionCheckpoint.java:24`) | Último evento aplicado por cada proyector. | estado de Kafka | Desaparece: proyecciones por eventos. |
| report_template | V21__reporting_report_template.sql:26 | entity `ReportTemplate` (`reporting/entities/ReportTemplate.java:28`) | Plantilla de reporte dinámico guardada por un usuario. | dominio | `reporting`, spec siguiente `reporting-reportes`. |
| shedlock | V169__shedlock.sql:6 | solo nombrada en `configs/SchedulerLockConfig.java:25` | Candado de tareas programadas entre réplicas. | técnica | Desaparece: una sola instancia (`PLAN.md` §10, Redis). |
| source_contract | V14__reporting_source_contract.sql:13 | entity `SourceContract` (`reporting/entities/contracts/SourceContract.java:18`) | Contratos de datos de cada tópico de origen. | estado de Kafka | Desaparece: contratos de datos (`/contracts`). |
| student_activity_summary | V19__reporting_cohort_read_model.sql:24 | entity `StudentActivitySummary` (`reporting/entities/StudentActivitySummary.java:24`) | Resumen por alumno y curso armado desde eventos: intentos, aprobados, vidas agotadas, riesgo. | copia | `reporting`: `reporting_student_activity` (ver Parte 2). |
| student_challenge_outcome | V30__reporting_challenge_outcome.sql:12 | entity `StudentChallengeOutcome` (`reporting/entities/StudentChallengeOutcome.java:23`) | Resultado de cada alumno en cada desafío, copiado de eventos. | copia | Desaparece: `challenges_result` por `challenges.spi`. |
| student_lives_balance | V51__reporting_student_lives_balance.sql:27 | entity `StudentLivesBalance` (`reporting/entities/StudentLivesBalance.java:23`) | Vidas actuales del alumno copiadas de `accounting`. | copia | Desaparece: `economy.spi`. |
| survey_nps_summary | V162__reporting_survey_nps_and_participation.sql:21 | entity `SurveyNpsSummary` (`reporting/entities/SurveyNpsSummary.java:21`) | Distribución NPS de las encuestas por curso, copiada. | copia | Spec siguiente `reporting-encuestas`, sin copia. |
| survey_summary | V22__reporting_survey_summary.sql:25 | entity `SurveySummary` (`reporting/entities/SurveySummary.java:23`) | Resumen de encuestas por curso y dimensión, copiado. | copia | Spec siguiente `reporting-encuestas`, leyendo de `courses` sin copia. |
| system_setting | V36__system_parameters_catalog.sql:12 | entity `SystemSetting` (`administration/entities/SystemSetting.java:23`) | Ajustes de sistema SYS-01..08 con su valor. | configuración | `administration`: `administration_setting_definition`. |

### community (22 tablas)

Base: PostgreSQL. Migraciones en `services/community/src/main/resources/db/migration/`; código en `services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| answer_votes | V1__initial_schema.sql:174 | entity `AnswerVoteEntity` (`posts/entities/AnswerVoteEntity.java:19`) | Voto a una respuesta. | dominio | `community`: se funde con `post_votes` en `community_vote`. |
| challenge_closures | V1__initial_schema.sql:217 | entity `ChallengeClosureEntity` (`challenges/entities/ChallengeClosureEntity.java:19`) | Cierre de un desafío por alumno, copiado de eventos del motor. | copia | Desaparece: `community-resoluciones` pregunta a `challenges.spi`. |
| challenge_release_deliveries | V21__resolution_release_notifications.sql:5 | SQL en `challenges/services/ChallengeReleaseRecorder.java:81` | Aviso de liberación ya enviado a cada destinatario. | dominio | `notifications`: se funde con `notifications_notification` (único por referencia). |
| challenge_releases | V2__challenge_releases.sql:7 | entity `ChallengeReleaseEntity` (`challenges/entities/ChallengeReleaseEntity.java:19`) | Liberación de un desafío en la cohorte, calculada desde eventos. | copia | Desaparece: `community-resoluciones` la calcula con el `dueAt` del desafío. |
| cohort_communities | V1__initial_schema.sql:13 | entity `CohortCommunityEntity` (`cohorts/entities/CohortCommunityEntity.java:17`) | Comunidad de cada cohorte, creada por eventos de `course`. | copia | Desaparece: la comunidad es la cohorte (`docs/specs/community/spec.md`). |
| cohort_moderator_assignments | V1__initial_schema.sql:26 | entity `CohortModeratorAssignmentEntity` (`cohorts/entities/CohortModeratorAssignmentEntity.java:17`) | Alumno moderador designado, con vencimiento y revocación. | dominio | `community`, spec siguiente `community-moderadores`. |
| content_reports | V1__initial_schema.sql:181 | entity `ContentReportEntity` (`moderation/entities/ContentReportEntity.java:17`) | Reporte de contenido y su resolución. | dominio | `community`: `community_report`. |
| content_revisions | V5__content_revisions.sql:7 | entity `ContentRevisionEntity` (`moderation/entities/ContentRevisionEntity.java:18`) | Versión anterior de un contenido editado por un moderador. | auditoría o historial | `community`, spec siguiente `community-moderadores`. |
| forums | V1__initial_schema.sql:45 | SQL en `forums/repositories/ForumRepository.java:48` | Foro oficial de una cohorte. | dominio | `community`: `community_forum`. |
| moderation_audit_logs | V1__initial_schema.sql:201 | entity `ModerationAuditLogEntity` (`moderation/entities/ModerationAuditLogEntity.java:19`) | Acciones de moderación sobre contenido. | auditoría o historial | `community`: `community_moderation_action`. |
| moderator_expiration_changes | V6__moderator_expiration_changes.sql:6 | entity `ModeratorExpirationChangeEntity` (`cohorts/entities/ModeratorExpirationChangeEntity.java:18`) | Historial de cambios de vencimiento de un moderador. | auditoría o historial | `community`, spec siguiente `community-moderadores`. |
| outbox_events | V1__initial_schema.sql:229 | SQL en `integration/kafka/outbox/OutboxPurgeJob.java:81` | Eventos a publicar en Kafka. | outbox | Desaparece. |
| post_agent_notes | V4__post_agent_notes.sql:6 | entity `PostAgentNoteEntity` (`agentnotes/entities/PostAgentNoteEntity.java:19`) | Nota del agente de IA que contesta una mención. | dominio | `ai`, spec siguiente `ai-agente`. |
| post_answers | V1__initial_schema.sql:113 | entity `PostAnswerEntity` (`posts/entities/PostAnswerEntity.java:17`) | Respuesta a una publicación, con votos y validación docente. | dominio | `community`: `community_answer`. |
| post_attachments | V1__initial_schema.sql:156 | entity `AttachmentEntity` (`attachments/entities/AttachmentEntity.java:16`) | Archivo adjunto a una publicación (clave en S3). | dominio | `community`, spec siguiente `community-adjuntos`. |
| post_comments | V1__initial_schema.sql:135 | entity `PostCommentEntity` (`posts/entities/PostCommentEntity.java:17`) | Comentario a una publicación o a una respuesta. | dominio | `community`: `community_comment`. |
| post_tags | V1__initial_schema.sql:107 | SQL en `forums/repositories/TagRepository.java:74` | Etiquetas de cada publicación. | dominio | `community`: `community_post_tag`. |
| post_votes | V1__initial_schema.sql:166 | entity `PostVoteEntity` (`posts/entities/PostVoteEntity.java:19`) | Voto a una publicación. | dominio | `community`: se funde con `answer_votes` en `community_vote`. |
| posts | V1__initial_schema.sql:71 | entity `PostEntity` (`posts/entities/PostEntity.java:20`) | Publicación (pregunta o resolución) con contadores y estado. | dominio | `community`: `community_post`. |
| processed_events | V1__initial_schema.sql:242 | SQL en `integration/kafka/dedup/ProcessedEventRepository.java:40` | Eventos de Kafka ya consumidos. | idempotencia | Desaparece. |
| report_reminder_deliveries | V20__report_reminder_deliveries.sql:3 | SQL en `moderation/repositories/PendingReportReminderRepository.java:35` | Último recordatorio de reportes pendientes enviado a cada moderador. | dominio | `community`, spec siguiente `community-moderadores`. |
| tags | V1__initial_schema.sql:59 | entity `TagEntity` (`posts/entities/TagEntity.java:17`) | Etiqueta de la cohorte con su nombre normalizado. | dominio | `community`: `community_tag`. |

### course (75 tablas)

Base: PostgreSQL. Migraciones en `services/course/src/main/resources/db/migration/`; código en `services/course/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| attendance_absence_alert_state | V54__attendance_absence_alert_state.sql:2 | entity `AttendanceAbsenceAlertState` (`entities/AttendanceAbsenceAlertState.java:17`) | Si un alumno ya fue marcado y avisado por ausencias. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_alert | V36__attendance_qr_and_alerts.sql:6 | entity `AttendanceAlert` (`entities/AttendanceAlert.java:18`) | Alerta de asistencia (QR sospechoso, red) por alumno y clase. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_alert_rule | V38__attendance_qr_step_and_alert_rules.sql:7 | colección de entity (`entities/AttendanceSettings.java:99`) | Qué alertas de asistencia se ven, por tipo y nivel. | configuración | `courses`, spec siguiente `courses-asistencia`. |
| attendance_exit_pass | V90__attendance_qr_exit.sql:37 | entity `AttendanceExitPass` (`entities/AttendanceExitPass.java:20`) | Pase de salida con QR de un alumno. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_exit_scanner | V90__attendance_qr_exit.sql:15 | entity `AttendanceExitScanner` (`entities/AttendanceExitScanner.java:20`) | Escáner de salida vinculado a una clase. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_export_audit | V37__attendance_export_audit.sql:3 | entity `AttendanceExportAudit` (`entities/AttendanceExportAudit.java:14`) | Registro de exportaciones de asistencia. | auditoría o historial | `courses`, spec siguiente `courses-asistencia` (o desaparece; ver dudas). |
| attendance_record | V35__create_attendance_module.sql:64 | entity `AttendanceRecord` (`entities/AttendanceRecord.java:28`) | Asistencia de un alumno a una clase. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_record_tag | V43__attendance_present_absent_tags_observation.sql:5 | colección de entity (`entities/AttendanceRecord.java:70`) | Etiquetas extra de un registro de asistencia. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| attendance_settings | V35__create_attendance_module.sql:27 | entity `AttendanceSettings` (`entities/AttendanceSettings.java:25`) | Configuración de asistencia de la cohorte. | configuración | `courses`, spec siguiente `courses-asistencia`. |
| attendance_status | V35__create_attendance_module.sql:3 | entity `AttendanceStatus` (`entities/AttendanceStatus.java:17`) | Estados de asistencia configurables por cohorte. | configuración | `courses`, spec siguiente `courses-asistencia`. |
| attendance_student_note | V46__attendance_student_note.sql:2 | entity `AttendanceStudentNote` (`entities/AttendanceStudentNote.java:16`) | Observación del docente sobre la asistencia de un alumno. | dominio | `courses`, spec siguiente `courses-asistencia`. |
| class_session | V35__create_attendance_module.sql:48 | entity `ClassSession` (`entities/ClassSession.java:18`) | Clase (fecha, método de toma, estado). | dominio | `courses`, spec siguiente `courses-asistencia`. |
| cohort_git_installation_flow | V51__create_cohort_git_installation_flow.sql:8 | entity `CohortGitInstallationFlow` (`entities/CohortGitInstallationFlow.java:24`) | Flujo de instalación de GitHub por cohorte. | dominio | `practical`, spec siguiente `practical-git-cohorte`. |
| cohort_group | V1__create_lms_schema.sql:165 | entity `CohortGroup` (`entities/CohortGroup.java:22`) | Grupo dentro de una cohorte. | dominio | `courses`, spec siguiente `courses-participantes`. |
| cohort_group_audit | V2__create_audit_tables_and_triggers.sql:21 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:71`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_group_member | V1__create_lms_schema.sql:176 | entity `CohortGroupMember` (`entities/CohortGroupMember.java:26`) | Inscripción que pertenece a un grupo. | dominio | `courses`, spec siguiente `courses-participantes`. |
| cohort_group_member_audit | V2__create_audit_tables_and_triggers.sql:22 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:72`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_import | V76__create_cohort_import.sql:1 | entity `CohortImport` (`entities/CohortImport.java:24`) | Importación de un curso: payload, hash y estado. | dominio | `courses`, spec siguiente `courses-configuracion` (importación de cursos). |
| cohort_import_step | V76__create_cohort_import.sql:7 | entity `CohortImportStep` (`entities/CohortImportStep.java:18`) | Paso de la importación ejecutado en otro servicio, con su recurso remoto. | saga | Desaparece: la importación es una transacción en un proceso. |
| cohort_survey | V47__create_survey_tables.sql:60 | entity `CohortSurvey` (`entities/CohortSurvey.java:31`) | Encuesta abierta en una cohorte. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| cohort_survey_answer | V47__create_survey_tables.sql:144 | entity `CohortSurveyAnswer` (`entities/CohortSurveyAnswer.java:27`) | Respuesta a una pregunta dentro de un envío. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| cohort_survey_audit | V47__create_survey_tables.sql:179 | trigger, sin Java (`V47__create_survey_tables.sql:180`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_survey_participant | V47__create_survey_tables.sql:111 | entity `CohortSurveyParticipant` (`entities/CohortSurveyParticipant.java:26`) | Alumno que completó la encuesta (sin sus respuestas). | dominio | `courses`, spec siguiente `courses-encuestas`. |
| cohort_survey_participant_audit | V47__create_survey_tables.sql:194 | trigger, sin Java (`V47__create_survey_tables.sql:195`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_survey_question | V47__create_survey_tables.sql:94 | entity `CohortSurveyQuestion` (`entities/CohortSurveyQuestion.java:27`) | Pregunta de una encuesta de la cohorte. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| cohort_survey_question_audit | V47__create_survey_tables.sql:189 | trigger, sin Java (`V47__create_survey_tables.sql:190`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_survey_section | V47__create_survey_tables.sql:77 | entity `CohortSurveySection` (`entities/CohortSurveySection.java:32`) | Sección de una encuesta de la cohorte. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| cohort_survey_section_audit | V47__create_survey_tables.sql:184 | trigger, sin Java (`V47__create_survey_tables.sql:185`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| cohort_survey_submission | V47__create_survey_tables.sql:130 | entity `CohortSurveySubmission` (`entities/CohortSurveySubmission.java:31`) | Envío anónimo de una encuesta. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| content_restriction_condition | V12__add_content_restriction_configuration.sql:32 | entity `ContentRestrictionCondition` (`entities/ContentRestrictionCondition.java:24`) | Condición de una restricción (fechas, grupo). | dominio | `courses`, spec siguiente `courses-contenidos`. |
| content_restriction_condition_audit | V12__add_content_restriction_configuration.sql:69 | trigger, sin Java (`V12__add_content_restriction_configuration.sql:76`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| content_restriction_set | V12__add_content_restriction_configuration.sql:5 | entity `ContentRestrictionSet` (`entities/ContentRestrictionSet.java:34`) | Conjunto de restricciones de acceso a una sección o actividad. | dominio | `courses`, spec siguiente `courses-contenidos`. |
| content_restriction_set_audit | V12__add_content_restriction_configuration.sql:67 | trigger, sin Java (`V12__add_content_restriction_configuration.sql:72`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| course_activity | V1__create_lms_schema.sql:204 | entity `CourseActivity` (`entities/CourseActivity.java:34`) | Actividad o contenido de una sección (archivo, enlace, HTML). | dominio | `courses`, spec siguiente `courses-contenidos`. |
| course_activity_audit | V2__create_audit_tables_and_triggers.sql:24 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:74`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| course_base | V1__create_lms_schema.sql:37 | entity `CourseBase` (`entities/CourseBase.java:25`) | Materia. | dominio | `courses`: `courses_course_base`. |
| course_base_audit | V2__create_audit_tables_and_triggers.sql:13 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:63`) | Espejo por trigger de la materia. | auditoría o historial | Desaparece. |
| course_cohort | V1__create_lms_schema.sql:50 | entity `CourseCohort` (`entities/CourseCohort.java:39`) | Cohorte: código de invitación, estado, fechas y reglas en `settings`. | dominio | `courses`: `courses_cohort` (las reglas pasan a columnas). |
| course_cohort_audit | V2__create_audit_tables_and_triggers.sql:14 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:64`) | Espejo por trigger de la cohorte. | auditoría o historial | Desaparece. |
| course_cohort_parameter_override | V41__create_course_parameter_configuration.sql:15 | entity `CourseCohortParameterOverride` (`entities/CourseCohortParameterOverride.java:21`) | Valor de un parámetro para una cohorte, sobre el global. | configuración | `courses`, spec siguiente `courses-configuracion`. |
| course_cohort_professor | V1__create_lms_schema.sql:89 | entity `CourseCohortProfessor` (`entities/CourseCohortProfessor.java:28`) | Docente de una cohorte y su papel. | dominio | `courses`: `courses_cohort_professor`. |
| course_cohort_professor_audit | V2__create_audit_tables_and_triggers.sql:16 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:66`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| course_cohort_streak_settings | V72__create_course_cohort_streak_settings.sql:13 | entity `CourseCohortStreakSettings` (`entities/CourseCohortStreakSettings.java:23`) | Configuración de la racha y la meta diaria de la cohorte. | configuración | `courses`, spec siguiente `courses-configuracion`. |
| course_content | V17__create_section_file.sql:8 (renombrada en `V21__evolve_section_file_into_course_content.sql:14`) | entity `CourseContent` (`entities/CourseContent.java:32`) | Archivo o repositorio subido a una sección. | dominio | `courses`, spec siguiente `courses-contenidos`. |
| course_content_audit | V17__create_section_file.sql:32 (renombrada en `V21__evolve_section_file_into_course_content.sql:15`) | trigger, sin Java (`V21__evolve_section_file_into_course_content.sql:16`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| course_content_import_ref | V77__course_import_state_and_content_refs.sql:9 | entity `CourseContentImportRef` (`entities/CourseContentImportRef.java:20`) | Qué contenido creó cada material importado, con el hash del pedido. | idempotencia | Desaparece: idempotencia de pasos remotos. |
| course_content_repository_entry | V58__add_github_repository_content.sql:43 | entity `CourseContentRepositoryEntry` (`entities/CourseContentRepositoryEntry.java:26`) | Árbol de archivos de un contenido que es repositorio de GitHub. | dominio | `practical` (repositorios de contenidos, `docs/specs/courses/spec.md`). |
| course_content_repository_rule | V63__add_github_repository_selection_rules.sql:10 | entity `CourseContentRepositoryRule` (`entities/CourseContentRepositoryRule.java:27`) | Reglas de inclusión y exclusión de rutas del repositorio. | dominio | `practical` (repositorios de contenidos). |
| course_integration | V1__create_lms_schema.sql:72 | entity `CourseIntegration` (`entities/CourseIntegration.java:25`) | Integración Git de una cohorte (proveedor, instalación, credencial). | dominio | `practical`, spec siguiente `practical-git-cohorte`. |
| course_integration_audit | V2__create_audit_tables_and_triggers.sql:15 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:65`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| course_section | V1__create_lms_schema.sql:190 | entity `CourseSection` (`entities/CourseSection.java:31`) | Sección de contenidos de la cohorte. | dominio | `courses`, spec siguiente `courses-contenidos`. |
| course_section_audit | V2__create_audit_tables_and_triggers.sql:23 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:73`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| enrollment | V1__create_lms_schema.sql:120 | entity `Enrollment` (`entities/Enrollment.java:29`) | Inscripción de un alumno: tipo, estado y estado académico final. | dominio | `courses`: `courses_enrollment`. |
| enrollment_audit | V2__create_audit_tables_and_triggers.sql:18 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:68`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| enrollment_withdrawal | V19__create_enrollment_withdrawal.sql:7 | entity `EnrollmentWithdrawal` (`entities/EnrollmentWithdrawal.java:23`) | Retiro de una inscripción con su motivo. | dominio | `courses`: `courses_enrollment_withdrawal`. |
| enrollment_withdrawal_audit | V19__create_enrollment_withdrawal.sql:23 | trigger, sin Java (`V19__create_enrollment_withdrawal.sql:25`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| institution | V1__create_lms_schema.sql:19 | entity `Institution` (`entities/Institution.java:18`) | Institución (nombre, dirección, contacto) dueña de las materias. | dominio | Se funde con `identity_organization`. |
| institution_audit | V2__create_audit_tables_and_triggers.sql:12 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:62`) | Espejo por trigger de la institución. | auditoría o historial | Desaparece: espejo por trigger. |
| integration_outbox_event | V73__create_integration_outbox_event.sql:1 | entity `IntegrationOutboxEvent` (`entities/IntegrationOutboxEvent.java:18`) | Eventos a publicar en Kafka. | outbox | Desaparece. |
| processed_invitation_events | V23__roster_invitations.sql:78 | entity `ProcessedInvitationEvent` (`entities/ProcessedInvitationEvent.java:18`) | Eventos de invitación ya procesados por entrada del padrón. | idempotencia | Desaparece: idempotencia de Kafka. |
| processed_kafka_events | V74__add_processed_kafka_events.sql:4 | entity `ProcessedKafkaEvent` (`entities/ProcessedKafkaEvent.java:17`) | Eventos de Kafka ya consumidos por consumidor. | idempotencia | Desaparece. |
| processed_llm_event | V50__calibration_projection_and_ai_requests.sql:12 | entity `ProcessedLlmEvent` (`entities/ProcessedLlmEvent.java:20`) | Eventos de `llm-service` ya consumidos. | idempotencia | Desaparece. |
| student_activity_completion | V1__create_lms_schema.sql:241 | entity `StudentActivityCompletion` (`entities/StudentActivityCompletion.java:24`) | Avance del alumno en una actividad. | dominio | `courses`, spec siguiente `courses-contenidos`. |
| student_activity_completion_audit | V2__create_audit_tables_and_triggers.sql:26 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:76`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| student_roster | V1__create_lms_schema.sql:105 | entity `StudentRoster` (`entities/StudentRoster.java:30`) | Padrón: legajo y correo institucional esperados en la cohorte. | dominio | `courses`, spec siguiente `courses-padron-e-invitaciones`. |
| student_roster_audit | V2__create_audit_tables_and_triggers.sql:17 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:67`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| student_section_completion | V28__add_student_section_completion.sql:4 | entity `StudentSectionCompletion` (`entities/StudentSectionCompletion.java:19`) | Sección completada por el alumno. | dominio | `courses`, spec siguiente `courses-contenidos`. |
| survey_template | V47__create_survey_tables.sql:6 | entity `SurveyTemplate` (`entities/SurveyTemplate.java:27`) | Plantilla de encuesta. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| survey_template_audit | V47__create_survey_tables.sql:164 | trigger, sin Java (`V47__create_survey_tables.sql:165`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| survey_template_question | V47__create_survey_tables.sql:40 | entity `SurveyTemplateQuestion` (`entities/SurveyTemplateQuestion.java:27`) | Pregunta de una plantilla de encuesta. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| survey_template_question_audit | V47__create_survey_tables.sql:174 | trigger, sin Java (`V47__create_survey_tables.sql:175`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| survey_template_section | V47__create_survey_tables.sql:23 | entity `SurveyTemplateSection` (`entities/SurveyTemplateSection.java:32`) | Sección de una plantilla de encuesta. | dominio | `courses`, spec siguiente `courses-encuestas`. |
| survey_template_section_audit | V47__create_survey_tables.sql:169 | trigger, sin Java (`V47__create_survey_tables.sql:170`) | Espejo por trigger. | auditoría o historial | Desaparece. |
| system_parameter | V1__create_lms_schema.sql:4 | entity `SystemParameter` (`entities/SystemParameter.java:24`) | Lista genérica de valores por categoría y código. | configuración | Desaparece: los valores van al código o a `administration`. |
| system_parameter_audit | V2__create_audit_tables_and_triggers.sql:4 | trigger, sin Java (`V2__create_audit_tables_and_triggers.sql:61`) | Espejo por trigger (tabla modelo de todos los espejos). | auditoría o historial | Desaparece. |

### engine-challenge (30 tablas)

Base: PostgreSQL. Migraciones en `services/engine-challenge/src/main/resources/db/migration/`; código en `services/engine-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| attempt | V2__attempt_schema.sql:5 | entity `AttemptEntity` (`shared/persistence/entity/AttemptEntity.java:37`) | Intento de un alumno: número, estado, autorización y fechas. | dominio | `challenges`: `challenges_attempt`. |
| attempt_ai_evaluation | V39__attempt_ai_evaluation.sql:5 | entity `AttemptAiEvaluationEntity` (`shared/persistence/entity/AttemptAiEvaluationEntity.java:22`) | Evaluación de IA recibida por evento para un intento. | copia | Desaparece: la da `ai`, spec siguiente `ai-evaluacion-practicos`. |
| attempt_criterion_score | V77__attempt_criterion_score.sql:3 | entity `AttemptCriterionScoreEntity` (`shared/persistence/entity/AttemptCriterionScoreEntity.java:25`) | Desglose por criterio de la nota que manda el corrector. | copia | Desaparece: el desglose se lee del módulo que corrige (`theoretical`, `practical`). |
| attempt_experience_modifier | V81__attempt_experience_breakdown.sql:15 | entity `AttemptExperienceModifierEntity` (`shared/persistence/entity/AttemptExperienceModifierEntity.java:20`) | Modificadores de XP de un intento (uso de IA, multiplicador, bonus). | dominio | `challenges`, specs siguientes de ítems y rachas. |
| attempt_experience_row | V81__attempt_experience_breakdown.sql:4 | entity `AttemptExperienceRowEntity` (`shared/persistence/entity/AttemptExperienceRowEntity.java:20`) | Filas del desglose de XP otorgada en un intento. | dominio | `challenges`, specs siguientes de ítems y rachas (`docs/specs/challenges/spec.md`, n.º 3 y 4). |
| attempt_grade_revision | V50__attempt_grade_revisions.sql:1 | entity `AttemptGradeRevisionEntity` (`shared/persistence/entity/AttemptGradeRevisionEntity.java:28`) | Revisión de la nota de un intento con valores anteriores y propuestos. | dominio | `challenges`, spec siguiente `challenges-notas`. |
| attempt_grade_revision_conflict | V72__attempt_rectification_follow_up.sql:5 | entity `AttemptGradeRevisionConflictEntity` (`shared/persistence/entity/AttemptGradeRevisionConflictEntity.java:17`) | Revisión que llegó de otro servicio y chocó con la vigente. | saga | Desaparece: conciliación entre servicios. |
| attempt_grade_revision_criterion | V145__attempt_grade_revision_criteria.sql:3 | entity `AttemptGradeRevisionCriterionEntity` (`shared/persistence/entity/AttemptGradeRevisionCriterionEntity.java:24`) | Criterios de una revisión de nota. | dominio | `challenges`, spec siguiente `challenges-notas`. |
| attempt_life_depletion | V113__attempt_life_debit_facts.sql:7 | entity `AttemptLifeDepletionEntity` (`shared/persistence/entity/AttemptLifeDepletionEntity.java:16`) | Débito de vida informado por `accounting` para un intento. | copia | Desaparece: lo registra `economy_settlement` / `economy_life_entry`. |
| attempt_life_hold_release | V111__attempt_life_hold_release.sql:5 | entity `AttemptLifeHoldReleaseEntity` (`shared/persistence/entity/AttemptLifeHoldReleaseEntity.java:15`) | Liberación de la vida en juego informada por `accounting`. | copia | Desaparece: `economy_life_hold`. |
| attempt_life_outcome_reconciliation | V110__attempt_life_outcome_reconciliation.sql:4 | entity `AttemptLifeOutcomeReconciliationEntity` (`shared/persistence/entity/AttemptLifeOutcomeReconciliationEntity.java:17`) | Conciliación del efecto sobre vidas entre motor y `accounting`. | saga | Desaparece: saga. |
| attempt_liquidation_confirmation | V33__attempt_liquidation_confirmation.sql:6 | entity `AttemptLiquidationConfirmationEntity` (`shared/persistence/entity/AttemptLiquidationConfirmationEntity.java:17`) | Confirmación de `accounting` de la liquidación de un intento. | saga | Desaparece: la liquidación es una llamada al `spi` de `economy` en la misma transacción. |
| attempt_liquidation_rejection | V29__attempt_liquidation_rejection.sql:4 | entity `AttemptLiquidationRejectionEntity` (`shared/persistence/entity/AttemptLiquidationRejectionEntity.java:15`) | Rechazo de `accounting` de la liquidación de un intento. | saga | Desaparece: saga. |
| attempt_result | V2__attempt_schema.sql:27 | entity `AttemptResultEntity` (`shared/persistence/entity/AttemptResultEntity.java:28`) | Resultado de un intento: nota y referencia a la corrección. | dominio | `challenges`: se funde con `challenges_attempt` (`score`, `passed`). |
| attempt_result_propagation | V72__attempt_rectification_follow_up.sql:23 | entity `AttemptResultPropagationEntity` (`shared/persistence/entity/AttemptResultPropagationEntity.java:23`) | Resultado de un intento pendiente de propagar por evento. | outbox | Desaparece: outbox. |
| attempt_reversal | V49__attempt_reversal.sql:12 | entity `AttemptReversalEntity` (`shared/persistence/entity/AttemptReversalEntity.java:19`) | Pedido de reversión de un intento y su respuesta. | dominio | `challenges`, spec siguiente `challenges-notas` (anular y revertir). |
| attempt_streak_snapshot | V94__dual_streaks.sql:4 | entity `AttemptStreakSnapshotEntity` (`shared/persistence/entity/AttemptStreakSnapshotEntity.java:18`) | Rachas y bonus calculados al cerrar un intento. | dominio | `challenges`/`roadmap`, spec siguiente `roadmap-rachas`. |
| attempt_xp_penalty_source | V114__attempt_xp_penalty_source.sql:4 | entity `AttemptXpPenaltySourceEntity` (`shared/persistence/entity/AttemptXpPenaltySourceEntity.java:14`) | Intentos fallados que penalizan la XP de uno nuevo. | dominio | `challenges` con `roadmap` (penalidad de XP por reintentos, `docs/specs/challenges/spec.md`, n.º 4). |
| challenge | V1__challenge_schema.sql:6 | entity `ChallengeEntity` (`shared/persistence/entity/ChallengeEntity.java:26`) | Desafío: autor, tipo, estado y versión vigente. | dominio | `challenges`: `challenges_challenge`. |
| challenge_copy_operation | V153__challenge_copy_to_course_cohort.sql:20 | entity `ChallengeCopyOperationEntity` (`shared/persistence/entity/ChallengeCopyOperationEntity.java:23`) | Copia asíncrona de un desafío a otra cohorte, con reintentos. | saga | `challenges`, spec siguiente `challenges-versiones` (copiar), sin reintentos: una transacción. |
| challenge_creation_idempotency | V96__challenge_creation_idempotency.sql:1 | entity `ChallengeCreationIdempotencyEntity` (`shared/persistence/entity/ChallengeCreationIdempotencyEntity.java:18`) | Respuesta guardada al crear un desafío con `Idempotency-Key`. | idempotencia | Desaparece (`docs/specs/challenges/plan.md`, Decisiones). |
| challenge_progress | V3__progress_outbox_schema.sql:3 | entity `ChallengeProgressEntity` (`shared/persistence/entity/ChallengeProgressEntity.java:25`) | Progreso del alumno en un desafío: estado, intentos usados y restantes. | dominio | `challenges`: `challenges_result`. |
| challenge_publication_revision | V87__challenge_publication_revision.sql:6 | entity `ChallengePublicationRevisionEntity` (`shared/persistence/entity/ChallengePublicationRevisionEntity.java:21`) | Publicación coordinada con `practical-challenge` (revisión del borrador). | saga | Desaparece: publicar es una transacción. |
| challenge_version | V1__challenge_schema.sql:33 | entity `ChallengeVersionEntity` (`shared/persistence/entity/ChallengeVersionEntity.java:40`) | Versión de un desafío: título, descripción, dificultad, referencia al contenido. | dominio | `challenges`: `challenges_version`. |
| dynamic_parameter | V140__durable_dynamic_parameters.sql:1 | SQL en `shared/integration/administration/ParameterCache.java:80` | Caché de parámetros recibidos de `backoffice`. | copia | Desaparece: `administration.spi`. |
| outbox_event | V3__progress_outbox_schema.sql:22 | entity `OutboxEventEntity` (`shared/persistence/entity/OutboxEventEntity.java:26`) | Eventos a publicar en Kafka. | outbox | Desaparece. |
| practical_attempt_event_receipt | V20__practical_attempt_event_receipt.sql:2 | entity `PracticalAttemptEventReceiptEntity` (`shared/persistence/entity/PracticalAttemptEventReceiptEntity.java:16`) | Recibo de eventos de corrección práctica por intento. | idempotencia | Desaparece: idempotencia de Kafka. |
| practical_content_receipt | V17__practical_content_receipt.sql:3 | entity `PracticalContentReceiptEntity` (`shared/persistence/entity/PracticalContentReceiptEntity.java:15`) | Recibo del evento de contenido práctico de un desafío. | idempotencia | Desaparece: idempotencia de Kafka. |
| student_daily_streak_claim | V64__student_daily_streak_claim.sql:7 | entity `StudentDailyStreakClaimEntity` (`shared/persistence/entity/StudentDailyStreakClaimEntity.java:23`) | Bonus de racha diaria cobrado por el alumno. | dominio | `roadmap`, spec siguiente `roadmap-rachas`. |
| student_streak_claim | V94__dual_streaks.sql:20 | entity `StudentStreakClaimEntity` (`shared/persistence/entity/StudentStreakClaimEntity.java:20`) | Bonus de racha (diaria o de desafíos) cobrado. | dominio | `roadmap`, spec siguiente `roadmap-rachas`. |

### market (34 tablas)

Base: PostgreSQL. Migraciones en `services/market/src/main/resources/db/migration/`; código en `services/market/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| ai_credit_orders | V36__ai_credits.sql:90 | entity `AiCreditOrderEntity` (`entities/AiCreditOrderEntity.java:35`) | Compra de créditos de IA con su reserva y entrega en `llm-service`. | dominio | `ai`, créditos de IA del mercado (`docs/specs/ai/spec.md`, n.º 10). |
| archived_casino_bank_movements | V48__casino_schema.sql:148 (renombrada en `V57__archive_casino_tables.sql:11`) | nadie | Movimientos de la banca del casino, archivados. | sin uso | Desaparece: casino. |
| archived_casino_course_configs | V48__casino_schema.sql:35 (renombrada en `V57__archive_casino_tables.sql:15`) | nadie | Banca del casino por curso, archivada. | sin uso | Desaparece: casino. |
| archived_casino_rooms | V48__casino_schema.sql:4 (renombrada en `V57__archive_casino_tables.sql:16`) | nadie | Sala del casino, archivada. | sin uso | Desaparece: casino (`docs/specs/market/spec.md`). |
| archived_casino_round_actions | V48__casino_schema.sql:122 (renombrada en `V57__archive_casino_tables.sql:10`) | nadie | Jugadas de una ronda, archivadas. | sin uso | Desaparece: casino. |
| archived_casino_rounds | V48__casino_schema.sql:103 (renombrada en `V57__archive_casino_tables.sql:12`) | nadie | Ronda del casino, archivada. | sin uso | Desaparece: casino. |
| archived_casino_saved_plays | V54__casino_saved_plays.sql:3 (renombrada en `V57__archive_casino_tables.sql:8`) | nadie | Jugadas guardadas por alumno, archivadas. | sin uso | Desaparece: casino. |
| archived_casino_sessions | V48__casino_schema.sql:58 (renombrada en `V57__archive_casino_tables.sql:14`) | nadie | Sesión de juego del casino, archivada. | sin uso | Desaparece: casino. |
| archived_casino_table_seats | V49__casino_blackjack_tables.sql:31 (renombrada en `V57__archive_casino_tables.sql:9`) | nadie | Asiento de una mesa, archivado. | sin uso | Desaparece: casino. |
| archived_casino_tables | V49__casino_blackjack_tables.sql:4 (renombrada en `V57__archive_casino_tables.sql:13`) | nadie | Mesa de blackjack, archivada. | sin uso | Desaparece: casino. |
| auction_bid_attempts | V19__auction_bid_attempts_revisions_exclusions.sql:3 | entity `AuctionBidAttemptEntity` (`entities/AuctionBidAttemptEntity.java:30`) | Intento de ofertar con clave de idempotencia y estado. | dominio | `market`, spec siguiente `market-subastas`. |
| auction_bid_exclusions | V19__auction_bid_attempts_revisions_exclusions.sql:46 | entity `AuctionBidExclusionEntity` (`entities/AuctionBidExclusionEntity.java:22`) | Alumno excluido de una subasta y por qué. | dominio | `market`, spec siguiente `market-subastas`. |
| auction_bid_revisions | V19__auction_bid_attempts_revisions_exclusions.sql:28 | entity `AuctionBidRevisionEntity` (`entities/AuctionBidRevisionEntity.java:21`) | Revisiones confirmadas del monto de una oferta. | dominio | `market`, spec siguiente `market-subastas`. |
| auction_bids | V15__auction_bids.sql:4 | entity `AuctionBidEntity` (`entities/AuctionBidEntity.java:37`) | Oferta en una subasta, con su reserva de monedas. | dominio | `market`, spec siguiente `market-subastas`. |
| auction_hold_release_observations | V21__auction_hold_release_observations.sql:7 | entity `AuctionHoldReleaseObservationEntity` (`entities/AuctionHoldReleaseObservationEntity.java:33`) | Liberaciones de reservas observadas por evento. | saga | Desaparece: saga. |
| auction_notices | V27__auction_notices.sql:7 | entity `AuctionNoticeEntity` (`entities/AuctionNoticeEntity.java:41`) | Avisos de subasta pendientes de despachar. | outbox | Desaparece: aviso directo a `notifications`. |
| auction_settlement_admin_actions | V26__auction_settlement_admin_actions.sql:7 | entity `AuctionSettlementAdminActionEntity` (`entities/AuctionSettlementAdminActionEntity.java:29`) | Acciones de un administrador sobre una liquidación trabada. | auditoría o historial | Desaparece con la saga. |
| auction_settlement_steps | V18__auction_settlement_tracking.sql:51 | entity `AuctionSettlementStepEntity` (`entities/AuctionSettlementStepEntity.java:39`) | Pasos de la liquidación de una subasta contra `accounting`. | saga | Desaparece: saga. |
| auction_winner_candidates | V18__auction_settlement_tracking.sql:33 | colección de entity (`entities/AuctionWinnerResolutionEntity.java:81`) | Candidatos empatados en la resolución. | dominio | `market`, spec siguiente `market-subastas`. |
| auction_winner_resolutions | V18__auction_settlement_tracking.sql:5 | entity `AuctionWinnerResolutionEntity` (`entities/AuctionWinnerResolutionEntity.java:44`) | Resolución del ganador (regla, sorteo). | dominio | `market`, spec siguiente `market-subastas`. |
| auctions | V12__auctions_schema.sql:3 | entity `AuctionEntity` (`entities/AuctionEntity.java:35`) | Subasta: modo, estado, fechas y montos. | dominio | `market`, spec siguiente `market-subastas`. |
| chest_order_draws | V23__chest_order_draw.sql:25 | entity `ChestOrderDrawEntity` (`entities/ChestOrderDrawEntity.java:47`) | Premio sorteado en la compra de un cofre. | dominio | `market`, spec siguiente `market-cofres`. |
| chest_rewards | V16__chests_schema.sql:37 | entity `ChestRewardEntity` (`entities/ChestRewardEntity.java:46`) | Premios posibles de un cofre. | dominio | `market`, spec siguiente `market-cofres`. |
| chests | V16__chests_schema.sql:3 | entity `ChestEntity` (`entities/ChestEntity.java:39`) | Cofre con precio, pesos por rareza y límites. | dominio | `market`, spec siguiente `market-cofres`. |
| course_catalog_offers | V1__baseline.sql:11 | entity `CourseCatalogOfferEntity` (`entities/CourseCatalogOfferEntity.java:33`) | Oferta de la cohorte: precio, stock, efecto y vencimiento. | dominio | `market`: `market_offer`. |
| goal | V3__goals_schema.sql:5 | entity `GoalEntity` (`entities/GoalEntity.java:53`) | Meta colectiva: beneficio, monto y estado. | dominio | `market`, spec siguiente `market-metas`. |
| goal_contribution | V4__goal_contributions_schema.sql:5 | entity `GoalContributionEntity` (`entities/GoalContributionEntity.java:45`) | Aporte de un alumno a una meta, con su reserva. | dominio | `market`, spec siguiente `market-metas`. |
| goal_contribution_request | V4__goal_contributions_schema.sql:76 | entity `GoalContributionRequestEntity` (`entities/GoalContributionRequestEntity.java:39`) | Pedido de aporte con clave de idempotencia. | idempotencia | `market-metas` decide; idempotencia por clave. |
| goal_notification | V6__goal_notifications.sql:3 | entity `GoalNotificationEntity` (`entities/GoalNotificationEntity.java:40`) | Avisos de meta pendientes de despachar. | outbox | Desaparece: aviso directo a `notifications`. |
| item_base_templates | V1__baseline.sql:48 | entity `BaseTemplateEntity` (`entities/BaseTemplateEntity.java:33`) | Plantillas base de ítems con precio y efecto por defecto. | configuración | `market`: `market_template`. |
| order_credit_retries | V56__order_credit_retries.sql:3 | entity `OrderCreditRetryEntity` (`entities/OrderCreditRetryEntity.java:32`) | Reintentos de acreditar una orden en `accounting`. | saga | Desaparece: saga. |
| orders | V1__baseline.sql:82 | entity `OrderEntity` (`entities/OrderEntity.java:51`) | Orden de compra con su estado, reserva y clave de idempotencia. | dominio | `market`: `market_order` (solo `CONFIRMED`). |
| outbox_events | V1__baseline.sql:133 | entity `OutboxEventEntity` (`entities/OutboxEventEntity.java:29`) | Eventos a publicar. | outbox | Desaparece. |
| processed_events | V1__baseline.sql:148 | entity `ProcessedEventEntity` (`entities/ProcessedEventEntity.java:28`) | Eventos ya consumidos. | idempotencia | Desaparece. |

### notifications (85 tablas)

Base: PostgreSQL. Migraciones en `services/notifications/notificaciones/src/main/resources/db/migration/`; código en `services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| calibration_outcome_processed_event | V140__calibration_outcome_teacher_notifications.sql:8 | entity `CalibrationOutcomeProcessedEvent` (`notifications/calibration/model/CalibrationOutcomeProcessedEvent.java:17`) | Eventos de calibración ya consumidos. | idempotencia | Desaparece. |
| chat_admin_audit | V36__create_admin_support.sql:15 | entity `ChatAdminAudit` (`chat/admin/ChatAdminAudit.java:17`) | Accesos del administrador a salas de soporte. | auditoría o historial | `chat`, spec siguiente `chat-grupos` (salas de soporte). |
| chat_audio_attachment | V112__create_chat_audio_attachment.sql:2 | entity `ChatAudioAttachment` (`chat/audio/ChatAudioAttachment.java:17`) | Audio adjunto a un mensaje. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_broadcast | V109__create_chat_broadcast.sql:2 | entity `ChatBroadcast` (`chat/broadcast/ChatBroadcast.java:18`) | Difusión del docente a varios alumnos. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_broadcast_message | V113__add_chat_broadcast_messages.sql:2 | entity `ChatBroadcastMessage` (`chat/broadcast/ChatBroadcastMessage.java:18`) | Mensajes de una difusión. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_broadcast_recipient | V109__create_chat_broadcast.sql:17 | entity `ChatBroadcastRecipient` (`chat/broadcast/ChatBroadcastRecipient.java:15`) | Destinatario de una difusión y su resultado. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_channel | V20__create_chat_core_schema.sql:13 | entity `ChatChannel` (`chat/model/ChatChannel.java:23`) | Sala de chat (curso, directo, grupo, soporte). | dominio | `chat`: `chat_room`. |
| chat_channel_member | V20__create_chat_core_schema.sql:54 | entity `ChatChannelMember` (`chat/model/ChatChannelMember.java:21`) | Miembro de una sala. | dominio | `chat`: desaparece para cohorte y directo (`courses.spi`, `chat_room`); grupos en `chat-grupos`. |
| chat_channel_mute | V46__create_chat_channel_mute.sql:8 | entity `ChatChannelMute` (`chat/mute/model/ChatChannelMute.java:22`) | Sala silenciada por usuario. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_channel_pin | V110__create_chat_channel_pin.sql:2 | entity `ChatChannelPin` (`chat/pin/ChatChannelPin.java:14`) | Mensajes fijados. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_channel_retention | V49__create_chat_channel_retention.sql:4 | entity `ChannelRetention` (`chat/retention/model/ChannelRetention.java:25`) | Retención de una sala tras archivar el curso. | dominio | `chat`, spec siguiente `chat-retencion`. |
| chat_channel_retention_access_audit | V53__create_chat_channel_retention_access_audit.sql:4 | entity `ChatChannelRetentionAccessAudit` (`chat/retention/model/ChatChannelRetentionAccessAudit.java:15`) | Accesos a salas retenidas. | auditoría o historial | `chat`, spec siguiente `chat-retencion`. |
| chat_channel_retention_decision_audit | V54__create_chat_channel_retention_decision_audit.sql:8 | entity `ChatChannelRetentionDecisionAudit` (`chat/retention/model/ChatChannelRetentionDecisionAudit.java:22`) | Decisiones sobre la retención. | auditoría o historial | `chat`, spec siguiente `chat-retencion`. |
| chat_course_processed_event | V33__create_course_projections.sql:47 | entity `CourseProcessedEvent` (`chat/course/model/CourseProcessedEvent.java:18`) | Eventos de curso ya consumidos. | idempotencia | Desaparece. |
| chat_course_purge_processed_event | V48__create_course_purge_processed_event.sql:4 | nadie | Eventos de purga de curso ya consumidos; sin lector. | sin uso | Desaparece. |
| chat_course_retention_processed_event | V50__create_course_retention_processed_event.sql:4 | entity `CourseRetentionProcessedEvent` (`chat/retention/model/CourseRetentionProcessedEvent.java:14`) | Eventos de retención ya consumidos. | idempotencia | Desaparece. |
| chat_course_roster | V35__chat_course_roster.sql:4 | entity `CourseRosterEntry` (`chat/roster/CourseRosterEntry.java:16`) | Padrón de la cohorte copiado. | copia | Desaparece: copia (`docs/specs/chat/spec.md`). |
| chat_directory_person | V77__create_chat_directory_person.sql:10 | entity `DirectoryPerson` (`chat/directory/global/DirectoryPerson.java:19`) | Directorio global de personas copiado cada noche. | copia | Desaparece: copia. |
| chat_incident | V57__create_chat_incident_schema.sql:5 | entity `ChatIncident` (`chat/incident/model/ChatIncident.java:31`) | Reporte de un mensaje y su resolución. | dominio | `chat`: `chat_report`. |
| chat_incident_access_audit | V65__create_chat_incident_access_audit.sql:4 | nadie | Accesos al detalle de un reporte. | sin uso | Desaparece: no la escribe nadie. |
| chat_incident_message | V57__create_chat_incident_schema.sql:27 | entity `ChatIncidentMessage` (`chat/incident/model/ChatIncidentMessage.java:20`) | Mensajes que forman parte de un reporte. | dominio | `chat`: se funde con `chat_report.message_id`. |
| chat_message | V20__create_chat_core_schema.sql:81 | entity `ChatMessage` (`chat/model/ChatMessage.java:30`) | Mensaje con hilo, moderación y retención. | dominio | `chat`: `chat_message`. |
| chat_message_citation | V91__create_chat_message_citation.sql:4 | entity `ChatMessageCitation` (`chat/model/ChatMessageCitation.java:12`) | Citas de documentos en respuestas del agente. | dominio | `ai`, spec siguiente `ai-agente`. |
| chat_message_mention | V60__create_chat_message_mention.sql:6 | entity `ChatMessageMention` (`chat/model/ChatMessageMention.java:17`) | Menciones en un mensaje. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_message_receipt | V20__create_chat_core_schema.sql:139 | entity `ChatMessageReceipt` (`chat/model/ChatMessageReceipt.java:18`) | Entrega y lectura de cada mensaje por usuario. | dominio | `chat`: se funde con `chat_read_state` (por sala). |
| chat_message_request | V79__create_chat_message_request.sql:33 | entity `MessageRequest` (`chat/request/MessageRequest.java:20`) | Solicitud de mensaje a quien no comparte cohorte. | dominio | `chat`, spec siguiente `chat-grupos`. |
| chat_moderation_dictionary | V23__create_moderation_dictionary.sql:3 | entity `ModerationDictionaryTerm` (`chat/moderation/model/ModerationDictionaryTerm.java:23`) | Diccionario de términos prohibidos. | configuración | `chat`, spec siguiente `chat-moderacion-automatica`. |
| chat_moderation_expiry | V25__create_chat_moderation_expiry.sql:1 | entity `ChatModerationExpiry` (`chat/moderation/model/ChatModerationExpiry.java:14`) | Vencimiento de la retención de un mensaje moderado. | dominio | `chat`, spec siguiente `chat-moderacion-automatica`. |
| chat_moderation_incident | V22__create_chat_moderation_incident.sql:25 | entity `ChatModerationIncident` (`chat/moderation/model/ChatModerationIncident.java:18`) | Incidente de moderación automática de un mensaje. | dominio | `chat`, spec siguiente `chat-moderacion-automatica`. |
| chat_moderation_outbox | V31__create_moderation_outbox.sql:1 | entity `ModerationOutboxEvent` (`chat/moderation/model/ModerationOutboxEvent.java:24`) | Pedidos de moderación a publicar. | outbox | Desaparece. |
| chat_moderation_processed_event | V124__create_chat_moderation_processed_event.sql:5 | entity `ChatModerationProcessedEvent` (`chat/moderation/model/ChatModerationProcessedEvent.java:15`) | Respuestas de moderación ya consumidas. | idempotencia | Desaparece. |
| chat_outbox_event | V20__create_chat_core_schema.sql:170 | entity `ChatOutboxEvent` (`chat/model/ChatOutboxEvent.java:15`) | Eventos del chat a publicar. | outbox | Desaparece. |
| chat_poll | V111__create_chat_poll.sql:2 | entity `ChatPoll` (`chat/poll/ChatPoll.java:16`) | Encuesta en el chat. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_poll_option | V111__create_chat_poll.sql:23 | entity `ChatPollOption` (`chat/poll/ChatPollOption.java:13`) | Opción de una encuesta. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_poll_vote | V111__create_chat_poll.sql:33 | entity `ChatPollVote` (`chat/poll/ChatPollVote.java:14`) | Voto en una encuesta. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_retention_batch | V68__create_chat_retention_batch.sql:4 | entity `RetentionBatch` (`chat/retention/model/RetentionBatch.java:23`) | Lote de salas a purgar o retener. | dominio | `chat`, spec siguiente `chat-retencion`. |
| chat_room_clear_mark | V83__create_chat_room_clear_mark.sql:5 | entity `ChatRoomClearMark` (`chat/message/clear/ChatRoomClearMark.java:19`) | Desde cuándo el usuario vació su vista de la sala. | dominio | `chat`, spec siguiente `chat-sala-extras`. |
| chat_room_invitation | V94__create_chat_room_invitation.sql:8 | entity `GroupInvitation` (`chat/group/GroupInvitation.java:17`) | Invitación a un grupo de amistad. | dominio | `chat`, spec siguiente `chat-grupos`. |
| chat_roster_processed_event | V123__create_chat_roster_processed_event.sql:5 | entity `CourseRosterProcessedEvent` (`chat/roster/model/CourseRosterProcessedEvent.java:15`) | Eventos de padrón ya consumidos. | idempotencia | Desaparece. |
| chat_unread_window | V28__create_chat_unread_window.sql:1 | entity `ChatUnreadWindow` (`chat/model/ChatUnreadWindow.java:18`) | Ventana que agrupa avisos de mensajes no leídos por remitente. | técnica | No determinado: ningún plan la nombra. Ver dudas. |
| chat_user_block | V84__create_chat_user_block.sql:6 | entity `ChatUserBlock` (`chat/block/ChatUserBlock.java:18`) | Bloqueo entre usuarios. | dominio | `chat`: `chat_block`. |
| course_discord_bot_invite | V96__discord_bot_guild_channel.sql:5 | entity `CourseDiscordBotInvite` (`notifications/externalgroup/CourseDiscordBotInvite.java:14`) | Invitación del bot de Discord a un curso. | dominio | Desaparece. |
| course_external_bind_code | V29__course_external_groups.sql:11 | entity `CourseExternalBindCode` (`notifications/externalgroup/CourseExternalBindCode.java:14`) | Código para vincular el grupo externo de un curso. | dominio | Desaparece. |
| course_external_broadcast | V29__course_external_groups.sql:22 | entity `CourseExternalBroadcast` (`notifications/externalgroup/CourseExternalBroadcast.java:15`) | Eventos ya difundidos a grupos externos. | idempotencia | Desaparece. |
| course_external_group | V29__course_external_groups.sql:1 | entity `CourseExternalGroup` (`notifications/externalgroup/CourseExternalGroup.java:14`) | Grupo de Telegram o Discord de un curso. | dominio | Desaparece. |
| course_external_invitation_decision | V95__create_course_external_invitation_decision.sql:7 | entity `ExternalInvitationDecision` (`notifications/externalgroup/ExternalInvitationDecision.java:17`) | Decisión del alumno sobre la invitación al grupo externo. | dominio | Desaparece. |
| course_ia_calibration | V17__ia_governance_alerts.sql:63 | entity `CourseIaCalibration` (`notifications/iagovernance/model/CourseIaCalibration.java:29`) | Estado de calibración de IA del curso copiado de `llm-service`. | copia | Desaparece: lo tiene `ai` (spec siguiente `ai-calibracion`). |
| course_membership_projection | V33__create_course_projections.sql:21 | entity `CourseMembershipProjection` (`chat/course/model/CourseMembershipProjection.java:22`) | Membresías de cada curso copiadas. | copia | Desaparece: copia. |
| course_projection | V33__create_course_projections.sql:11 | entity `CourseProjection` (`chat/course/model/CourseProjection.java:19`) | Estado de cada curso copiado. | copia | Desaparece: copia. |
| evaluation_review_pending | V141__evaluation_review_notifications.sql:13 | entity `EvaluationReviewPending` (`notifications/evaluationreview/model/EvaluationReviewPending.java:19`) | Revisiones de evaluación pendientes para avisar al docente. | copia | `notifications`, spec siguiente `notifications-cursos-y-mercado`. |
| evaluation_review_processed_event | V141__evaluation_review_notifications.sql:26 | entity `EvaluationReviewProcessedEvent` (`notifications/evaluationreview/model/EvaluationReviewProcessedEvent.java:17`) | Eventos de revisión de evaluación ya consumidos. | idempotencia | Desaparece. |
| ia_governance_alerts | V17__ia_governance_alerts.sql:10 | entity `IaGovernanceAlert` (`notifications/iagovernance/model/IaGovernanceAlert.java:31`) | Avisos de gobernanza de IA (desvío de calibración). | dominio | `ai`, spec siguiente `ai-calibracion`. |
| ia_governance_processed_event | V122__create_ia_governance_processed_event.sql:6 | entity `IaGovernanceProcessedEvent` (`notifications/iagovernance/model/IaGovernanceProcessedEvent.java:19`) | Eventos de gobernanza de IA ya consumidos. | idempotencia | Desaparece. |
| mail_log | V2__mailing.sql:1 | entity `MailLog` (`notifications/channels/mail/entities/MailLog.java:14`) | Correo a enviar o enviado, con intentos y error. | outbox | `platform`: se funde con `platform_mail_outbox`. |
| notification_category | V43__create_notification_categories.sql:7 | entity `NotificationCategory` (`notifications/category/model/NotificationCategory.java:20`) | Categorías de avisos. | configuración | `notifications`, spec siguiente `notifications-preferencias`. |
| notification_category_audit | V43__create_notification_categories.sql:34 | entity `NotificationCategoryAudit` (`notifications/category/model/NotificationCategoryAudit.java:19`) | Cambios a las categorías. | auditoría o historial | `notifications-preferencias` decide; si no hay edición, desaparece. |
| notification_channel_preferences | V89__friend_groups_broadcast_and_channel_prefs.sql:37 | entity `NotificationChannelPreference` (`notifications/preference/model/NotificationChannelPreference.java:15`) | Preferencia por categoría y canal. | dominio | `notifications`, spec siguiente `notifications-preferencias` (se funde con la anterior). |
| notification_preferences | V78__create_notification_preferences.sql:5 | entity `NotificationPreference` (`notifications/preference/model/NotificationPreference.java:15`) | Aviso apagado o prendido por usuario y categoría. | dominio | `notifications`, spec siguiente `notifications-preferencias`. |
| notification_templates | V7__create_notification_templates.sql:3 | entity `NotificationTemplateEntity` (`notifications/templates/repository/NotificationTemplateEntity.java:19`) | Plantillas administrables de cada aviso. | configuración | Desaparece: el texto está en el código (`docs/specs/notifications/spec.md`). |
| notification_trigger_catalog | V6__notification_trigger_catalog.sql:8 | entity `TriggerCatalog` (`notifications/triggercatalog/model/TriggerCatalog.java:22`) | Catálogo administrable de disparadores. | configuración | Desaparece. |
| notification_type_category | V43__create_notification_categories.sql:21 | entity `NotificationTypeCategory` (`notifications/category/model/NotificationTypeCategory.java:17`) | Categoría de cada tipo de aviso. | configuración | `notifications`, spec siguiente `notifications-preferencias`. |
| notifications | V1__create_notifications.sql:7 | entity `Notification` (`notifications/model/Notification.java:18`) | Aviso viejo, escrito junto con `user_notifications`. | dominio | Desaparece (`docs/specs/notifications/spec.md`). |
| outbox_event | V4__create_outbox_event.sql:1 | entity `OutboxEvent` (`notifications/model/OutboxEvent.java:17`) | Eventos a publicar. | outbox | Desaparece. |
| processed_events | V1__create_notifications.sql:1 | entity `ProcessedEvent` (`notifications/model/ProcessedEvent.java:14`) | Eventos ya consumidos por grupo. | idempotencia | Desaparece. |
| reminder_dispatch_log | V9__create_reminder_dispatch_log.sql:1 | entity `ReminderDispatchLog` (`notifications/model/ReminderDispatchLog.java:18`) | Recordatorio ya enviado a un alumno por tipo. | dominio | `notifications`: se funde con `notifications_notification` (único por referencia). |
| student_profile_status | V5__create_student_profile_status.sql:1 | entity `StudentProfileStatus` (`notifications/model/StudentProfileStatus.java:15`) | Primer acceso, perfil y tour del alumno copiados de `users`. | copia | Desaparece: lo tiene `identity`. |
| suspended_organization | V120__suspended_organization.sql:5 | entity `SuspendedOrganization` (`notifications/stream/SuspendedOrganization.java:16`) | Organizaciones suspendidas, copiadas por evento. | copia | Desaparece: `identity.spi`. |
| teacher_broadcast_batch | V89__friend_groups_broadcast_and_channel_prefs.sql:24 | entity `TeacherBroadcastBatch` (`chat/teacher/broadcast/TeacherBroadcastBatch.java:14`) | Respuesta guardada de una difusión del docente por lote. | idempotencia | Desaparece; la difusión va en `chat-sala-extras`. |
| trigger_catalog_audit | V6__notification_trigger_catalog.sql:29 | entity `TriggerAudit` (`notifications/triggercatalog/model/TriggerAudit.java:23`) | Cambios al catálogo de disparadores. | auditoría o historial | Desaparece. |
| user_discord_oauth | V97__discord_user_oauth.sql:8 | entity `UserDiscordOauth` (`notifications/useraccount/UserDiscordOauth.java:15`) | Estado del OAuth de Discord. | dominio | Desaparece. |
| user_external_account | V61__external_groups_lifecycle_1to1_and_alerts.sql:9 | entity `UserExternalAccount` (`notifications/useraccount/UserExternalAccount.java:20`) | Cuentas de Telegram y Discord del usuario. | dominio | Desaparece: Telegram y Discord. |
| user_external_bind_code | V61__external_groups_lifecycle_1to1_and_alerts.sql:19 | entity `UserExternalBindCode` (`notifications/useraccount/UserExternalBindCode.java:15`) | Código para vincular Telegram o Discord. | dominio | Desaparece. |
| user_notifications | V10__user_notifications.sql:1 | entity `UserNotification` (`notifications/model/UserNotification.java:21`) | Aviso de la campana de un usuario. | dominio | `notifications`: `notifications_notification`. |
| web_push_subscriptions | V100__web_push_subscriptions.sql:1 | entity `WebPushSubscriptionEntity` (`notifications/channels/webpush/WebPushSubscriptionEntity.java:14`) | Suscripción WebPush del navegador. | dominio | Desaparece: WebPush (`docs/specs/notifications/spec.md`). |
| wellbeing_ai_scores | V70__create_wellbeing.sql:76 | entity `WellbeingAiScore` (`bienestar/model/WellbeingAiScore.java:24`) | Puntaje de IA por entrega copiado de eventos. | copia | Sin dueño. |
| wellbeing_config | V70__create_wellbeing.sql:8 | entity `WellbeingConfig` (`bienestar/model/WellbeingConfig.java:19`) | Pesos y umbrales del índice de bienestar. | configuración | Sin dueño (`docs/specs/notifications/plan.md`, huecos n.º 3). |
| wellbeing_current | V70__create_wellbeing.sql:104 | entity `WellbeingCurrent` (`bienestar/model/WellbeingCurrent.java:21`) | Índice y estado actual de bienestar del alumno. | dominio | Sin dueño. |
| wellbeing_daily_snapshot | V101__create_wellbeing_daily_snapshot.sql:5 | entity `WellbeingDailySnapshot` (`bienestar/model/WellbeingDailySnapshot.java:23`) | Foto diaria del índice. | auditoría o historial | Sin dueño. |
| wellbeing_message_templates | V70__create_wellbeing.sql:145 | entity `WellbeingMessageTemplate` (`bienestar/model/WellbeingMessageTemplate.java:19`) | Mensajes por estado de bienestar. | configuración | Sin dueño. |
| wellbeing_messages_sent | V70__create_wellbeing.sql:155 | entity `WellbeingMessageSent` (`bienestar/model/WellbeingMessageSent.java:17`) | Mensajes de bienestar mostrados. | dominio | Sin dueño. |
| wellbeing_processed_event | V74__create_wellbeing_processed_event.sql:8 | entity `WellbeingProcessedEvent` (`bienestar/model/WellbeingProcessedEvent.java:19`) | Eventos ya consumidos por el bienestar. | idempotencia | Desaparece. |
| wellbeing_recalculations | V70__create_wellbeing.sql:169 | entity `WellbeingRecalculation` (`bienestar/model/WellbeingRecalculation.java:21`) | Cola de recálculos pendientes. | técnica | Sin dueño. |
| wellbeing_signals | V70__create_wellbeing.sql:45 | entity `WellbeingSignals` (`bienestar/model/WellbeingSignals.java:21`) | Señales por alumno copiadas de otros servicios (avance, XP, vidas). | copia | Sin dueño; si se conserva, se calcula sin copia. |
| wellbeing_state_changes | V70__create_wellbeing.sql:124 | entity `WellbeingStateChange` (`bienestar/model/WellbeingStateChange.java:22`) | Cambios de estado de bienestar y si se avisó. | auditoría o historial | Sin dueño. |
| wellbeing_weekly_activity | V70__create_wellbeing.sql:94 | entity `WellbeingWeeklyActivity` (`bienestar/model/WellbeingWeeklyActivity.java:20`) | Actividad semanal por alumno armada desde eventos. | copia | Sin dueño. |

### practical-challenge (116 tablas)

Base: PostgreSQL. Migraciones en `services/practical-challenge/src/main/resources/db/migration/`; código en `services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| ai_code_fragments | V184__ai_code_fragments.sql:5 | SQL en `assessment/evidence/infrastructure/AiCodeFragmentRepository.java:50` | Fragmentos de código que vinieron de la IA en un intento. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos` (ajuste por uso de IA). |
| assessment_batches | V14__assessment_evidence_store.sql:9 | SQL en `assessment/evidence/infrastructure/AssessmentEventReadRepository.java:205` | Lotes encadenados de eventos de telemetría. | dominio | Desaparece: `assessment`. |
| assessment_consents | V13__assessment_sessions.sql:46 | entity `AssessmentConsentEntity` (`assessment/session/infrastructure/AssessmentConsentEntity.java:27`) | Consentimiento del alumno al examen supervisado. | dominio | Desaparece: `assessment`. |
| assessment_events | V14__assessment_evidence_store.sql:27 | SQL en `assessment/adjustment/infrastructure/AttemptGradeAdjustmentRepository.java:158` | Eventos de telemetría del examen. | dominio | Desaparece: `assessment`. |
| assessment_gap_reconciliations | V16__assessment_gaps.sql:36 | SQL en `assessment/evidence/infrastructure/TelemetryReadRepository.java:215` | Recuperación de huecos. | dominio | Desaparece: `assessment`. |
| assessment_gaps | V16__assessment_gaps.sql:9 | SQL en `assessment/evidence/infrastructure/TelemetryReadRepository.java:226` | Huecos detectados en la telemetría. | dominio | Desaparece: `assessment`. |
| assessment_pairing_codes | V12__assessment_pairing_codes.sql:9 | entity `PairingCodeEntity` (`assessment/session/infrastructure/PairingCodeEntity.java:26`) | Código de emparejamiento del cliente desktop. | dominio | Desaparece: `assessment`. |
| assessment_rate_limit_hits | V51__assessment_shared_session_state.sql:19 | SQL en `assessment/session/infrastructure/JdbcSlidingWindowRateLimiter.java:36` | Ventana de límite de pedidos del cliente desktop. | técnica | Desaparece: `assessment`. |
| assessment_review_archive_refs | V217__review_archive_references.sql:4 | entity `ReviewArchiveRefEntity` (`assessment/review/infrastructure/ReviewArchiveRefEntity.java:21`) | Referencias entre archivos de revisión. | dominio | Desaparece: `assessment`. |
| assessment_review_archives | V215__assessment_review_sessions.sql:31 | entity `ReviewArchiveEntity` (`assessment/review/infrastructure/ReviewArchiveEntity.java:28`) | Archivo de la revisión. | dominio | Desaparece: `assessment`. |
| assessment_review_sessions | V215__assessment_review_sessions.sql:10 | entity `ReviewSessionEntity` (`assessment/review/infrastructure/ReviewSessionEntity.java:30`) | Sesión de revisión del docente con código. | dominio | Desaparece: `assessment`. |
| assessment_sessions | V13__assessment_sessions.sql:11 | entity `AssessmentSessionEntity` (`assessment/session/infrastructure/AssessmentSessionEntity.java:47`) | Sesión del examen supervisado (dispositivo, estado). | dominio | Desaparece: `assessment` queda fuera (`PLAN.md` §2). |
| assessment_signature_challenges | V51__assessment_shared_session_state.sql:7 | SQL en `assessment/session/infrastructure/JdbcSignatureChallengeStore.java:39` | Desafíos de firma del dispositivo. | técnica | Desaparece: `assessment`. |
| assistant_steps | V188__assistant_steps_and_turns.sql:8 | SQL en `assessment/evidence/infrastructure/EvidenceErasureRepository.java:143` | Pasos del asistente de código en un intento. | dominio | `ai`: se funde con `ai_usage` (sin texto) y `ai_tutor_message`. |
| assistant_turns | V188__assistant_steps_and_turns.sql:27 | SQL en `assistant/infrastructure/JdbcAssistantStepStore.java:126` | Turnos del asistente con tokens y llamadas a herramientas. | dominio | `ai`: se funde con `ai_usage`. |
| attempt_abort_fences | V169__attempt_abort_identity_fence.sql:9 | entity `AttemptAbortFenceEntity` (`assessment/session/infrastructure/AttemptAbortFenceEntity.java:28`) | Candado que serializa crear y abortar un intento sin fila. | técnica | Desaparece: crear y abortar son transacciones del monolito. |
| attempt_ai_usage_profile | V203__attempt_ai_usage_profile.sql:7 | SQL en `assessment/evidence/infrastructure/AiUsageProfileRepository.java:94` | Perfil de uso de IA calculado por intento. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| attempt_code_comment_revisions | V218__attempt_code_comment_revisions.sql:6 | SQL en `assessment/review/infrastructure/AttemptCodeReviewRepository.java:262` | Historial de ediciones de un comentario. | auditoría o historial | Sin spec. |
| attempt_code_comments | V58__attempt_code_reviews.sql:29 | SQL en `assessment/review/infrastructure/AttemptCodeReviewRepository.java:152` | Comentarios por línea de una revisión de código. | dominio | Sin spec. |
| attempt_code_review_summaries | V219__attempt_code_review_summaries.sql:6 | SQL en `assessment/review/infrastructure/AttemptCodeReviewRepository.java:343` | Resumen de una revisión de código. | dominio | Sin spec. |
| attempt_code_review_summary_comments | V219__attempt_code_review_summaries.sql:26 | SQL en `assessment/review/infrastructure/AttemptCodeReviewRepository.java:367` | Comentarios citados en un resumen. | dominio | Sin spec. |
| attempt_code_reviews | V58__attempt_code_reviews.sql:7 | SQL en `assessment/adjustment/infrastructure/AttemptGradeAdjustmentRepository.java:277` | Revisión de código del docente sobre la entrega. | dominio | Sin spec. Ver Parte 3. |
| attempt_grade_adjustment_criteria | V212__criterion_grade_adjustments.sql:12 | entity `AttemptGradeAdjustmentCriterionEntity` (`assessment/adjustment/infrastructure/AttemptGradeAdjustmentCriterionEntity.java:36`) | Criterios de un ajuste de nota. | dominio | `challenges`, spec siguiente `challenges-notas`. |
| attempt_grade_adjustments | V59__attempt_grade_adjustments.sql:8 | entity `AttemptGradeAdjustmentEntity` (`assessment/adjustment/infrastructure/AttemptGradeAdjustmentEntity.java:36`) | Ajuste de la nota de un intento por el docente, con revisión. | dominio | `challenges`, spec siguiente `challenges-notas`. |
| attempt_published_grades | V85__attempt_published_grades.sql:11 | entity `AttemptPublishedGradeEntity` (`engine/motor/AttemptPublishedGradeEntity.java:27`) | Nota publicada del intento hacia el motor. | copia | Desaparece: la nota publicada es `challenges_attempt.score`. |
| attempt_regrade_plan_evidence | V132__challenge_retest_batches.sql:94 | entity `RetestPlanEvidenceEntity` (`assessment/retest/infrastructure/RetestPlanEvidenceEntity.java:26`) | Resultado por ítem de una recorrección. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| attempt_regrade_profiles | V132__challenge_retest_batches.sql:82 | entity `RetestProfileEntity` (`assessment/retest/infrastructure/RetestProfileEntity.java:21`) | Perfil de evaluación usado en una recorrección. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| attempt_regrade_references | V132__challenge_retest_batches.sql:69 | entity `RetestReferencesEntity` (`assessment/retest/infrastructure/RetestReferencesEntity.java:21`) | Commits de referencia de una recorrección. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| attempt_regrades | V60__attempt_regrades.sql:8 | entity `AttemptRegradeEntity` (`assessment/regrade/infrastructure/AttemptRegradeEntity.java:26`) | Recorrección de un intento tras la revisión de código. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| attempt_review_mark_events | V56__attempt_review_marks.sql:30 | SQL en `assessment/review/infrastructure/AttemptReviewMarkRepository.java:86` | Cambios de estado de una marca. | auditoría o historial | Igual que `attempt_review_marks`. |
| attempt_review_marks | V56__attempt_review_marks.sql:10 | SQL en `assessment/review/infrastructure/AttemptReviewMarkRepository.java:29` | Marca del docente sobre la evidencia grabada de un intento. | dominio | Desaparece con `assessment` (`PLAN.md` §2), si la evidencia es solo de examen supervisado. Ver dudas. |
| attempt_similarity_fingerprints | V137__attempt_similarity.sql:25 | entity `AttemptSimilarityFingerprintsEntity` (`assessment/similarity/infrastructure/AttemptSimilarityFingerprintsEntity.java:26`) | Huellas del código de cada intento. | dominio | `reporting` (similitud). |
| attempt_similarity_jobs | V137__attempt_similarity.sql:6 | entity `AttemptSimilarityJobEntity` (`assessment/similarity/infrastructure/AttemptSimilarityJobEntity.java:24`) | Cola de cálculo de similitud. | técnica | `reporting` (similitud). |
| attempt_similarity_pairs | V137__attempt_similarity.sql:39 | entity `AttemptSimilarityPairEntity` (`assessment/similarity/infrastructure/AttemptSimilarityPairEntity.java:27`) | Pares de intentos parecidos con su puntaje. | dominio | `reporting` (similitud). |
| attempt_sql_answer_snapshots | V125__attempt_sql_answer_snapshot.sql:7 | entity `AttemptSqlAnswerSnapshotEntity` (`sql/git/AttemptSqlAnswerSnapshotEntity.java:26`) | Script SQL entregado por el alumno, por commit. | dominio | `grading`, spec siguiente `grading-sql`. |
| attempt_template_bindings | V26__attempt_template_bindings.sql:2 | entity `AttemptTemplateBindingEntity` (`entities/AttemptTemplateBindingEntity.java:18`) | Commits de plantilla y del espacio de trabajo con que se creó el intento. | dominio | `practical`: se funde con `practical_workspace` y `practical_content`. |
| attempts | V1__baseline.sql:53 | entity `AttemptEntity` (`entities/AttemptEntity.java:49`) | Intento práctico: repositorio del alumno, fechas, conversación del tutor. | dominio | `practical`: `practical_workspace`. |
| authoring_operations | V75__authoring_copilot_operations.sql:12 | entity `AuthoringOperationEntity` (`authoring/domain/AuthoringOperationEntity.java:29`) | Operación del copiloto de autoría sobre un desafío. | dominio | `practical`, spec siguiente `practical-autoria-web`, con `ai`. |
| authoring_proposals | V75__authoring_copilot_operations.sql:54 | entity `AuthoringProposalEntity` (`authoring/domain/AuthoringProposalEntity.java:27`) | Propuesta de cambios del copiloto. | dominio | `practical`, spec siguiente `practical-autoria-web`, con `ai`. |
| bug_fix_baselines | V76__bug_fix_baselines.sql:4 | entity `BugFixBaselineEntity` (`bugfix/infrastructure/BugFixBaselineEntity.java:29`) | Línea base de un desafío de corregir un bug. | dominio | `practical`, sin spec (bugfix, `docs/specs/practical/spec.md`, n.º 8). |
| bug_fix_previews | V78__bug_fix_previews.sql:1 | entity `BugFixPreviewEntity` (`bugfix/infrastructure/BugFixPreviewEntity.java:27`) | Vista previa de un desafío de bugfix. | dominio | `practical`, sin spec (bugfix). |
| challenge_pool_draws | V129__challenge_pool_draws.sql:5 | entity `ChallengePoolDrawEntity` (`entities/ChallengePoolDrawEntity.java:20`) | Variante sorteada para cada alumno. | dominio | `practical`, sin spec (variantes y sorteo). |
| challenge_retest_batches | V132__challenge_retest_batches.sql:16 | entity `RetestBatchEntity` (`assessment/retest/infrastructure/RetestBatchEntity.java:27`) | Lote de recorrección por cambio de tests. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| challenge_retest_items | V132__challenge_retest_batches.sql:38 | entity `RetestItemEntity` (`assessment/retest/infrastructure/RetestItemEntity.java:24`) | Intentos de un lote de recorrección. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| challenge_stack_layer | V180__challenge_stack_layer.sql:4 | entity `ChallengeStackLayerEntity` (`assessment/stacklayer/infrastructure/ChallengeStackLayerEntity.java:21`) | Capas de herramientas de cada desafío para la microVM (Mac), construidas por commit. | técnica | No determinado; ninguna spec la nombra. Ver dudas. |
| challenge_template_validations | V117__challenge_template_validations.sql:7 | entity `ChallengeTemplateValidationEntity` (`workspace/validation/infrastructure/ChallengeTemplateValidationEntity.java:26`) | Validación de la plantilla contra los tests. | dominio | `practical`, spec siguiente `practical-prueba-docente`. |
| challenge_template_version | V83__challenge_template_versions.sql:13 | entity `ChallengeTemplateVersionEntity` (`workspace/authoringgit/versioning/persistence/ChallengeTemplateVersionEntity.java:28`) | Versión de la plantilla Git de un desafío. | dominio | `practical`: se funde con `practical_content` (commits verificados y congelados). |
| challenge_template_version_candidate | V83__challenge_template_versions.sql:90 | entity `ChallengeTemplateVersionCandidateEntity` (`workspace/authoringgit/versioning/persistence/ChallengeTemplateVersionCandidateEntity.java:28`) | Commit candidato observado para una ref. | saga | Desaparece. |
| challenge_template_version_change | V83__challenge_template_versions.sql:74 | entity `ChallengeTemplateVersionChangeEntity` (`workspace/authoringgit/versioning/persistence/ChallengeTemplateVersionChangeEntity.java:30`) | Cambio de ref esperado al mover una versión. | saga | Desaparece: coordinación de refs con el proveedor. |
| challenge_template_version_recovery | V83__challenge_template_versions.sql:104 | entity `ChallengeTemplateVersionRecoveryEntity` (`workspace/authoringgit/versioning/persistence/ChallengeTemplateVersionRecoveryEntity.java:24`) | Recuperación manual de una versión trabada. | saga | Desaparece. |
| challenge_template_version_ref | V83__challenge_template_versions.sql:57 | entity `ChallengeTemplateVersionRefEntity` (`workspace/authoringgit/versioning/persistence/ChallengeTemplateVersionRefEntity.java:26`) | Ref y commit de cada versión. | dominio | `practical`: se funde con `practical_content`. |
| challenge_types | V1__baseline.sql:28 | entity `ChallengeTypeEntity` (`entities/ChallengeTypeEntity.java:28`) | Tipo de desafío práctico ligado a un perfil. | configuración | Desaparece: el tipo es del desafío; el perfil, de `grading`. |
| correction_dimensions | V1__baseline.sql:157 | entity `CorrectionDimensionEntity` (`entities/CorrectionDimensionEntity.java:33`) | Subnotas por dimensión de una corrección. | dominio | `practical`: `practical_submission.suite_points`; las dimensiones de IA, `ai-evaluacion-practicos`. |
| deadline_upload_claims | V229__deadline_upload_claims.sql:12 | entity `DeadlineUploadClaimEntity` (`assessment/session/infrastructure/DeadlineUploadClaimEntity.java:23`) | Subida pendiente al vencer el examen. | dominio | Desaparece: `assessment`. |
| engine_corrections | V1__baseline.sql:129 | entity `EngineCorrectionEntity` (`entities/EngineCorrectionEntity.java:40`) | Corrección automática de un intento: calidad, nota sugerida. | dominio | `practical`: `practical_submission`. |
| evaluation_profiles | V1__baseline.sql:95 | entity `EvaluationProfileEntity` (`entities/EvaluationProfileEntity.java:29`) | Perfil de evaluación con umbral de corrección. | configuración | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| evidence_access_audit | V17__assessment_evidence_read.sql:15 | SQL en `assessment/evidence/infrastructure/EvidenceAccessAuditRepository.java:34` | Accesos a la evidencia del examen. | auditoría o historial | Desaparece: `assessment`. |
| executions | V1__baseline.sql:65 | entity `ExecutionEntity` (`entities/ExecutionEntity.java:36`) | Ejecución en el sandbox de un intento: estado, recursos, tiempos. | copia | Desaparece: es `grading_job`; se pregunta a `grading`. |
| git_evidence_outbox | V22__git_evidence_outbox.sql:3 | SQL en `assessment/git/infrastructure/JdbcGitEvidenceOutboxAdapter.java:105` | Evidencias de Git del examen a entregar. | outbox | Desaparece (outbox y `assessment`). |
| grading_plan_attempt_pins | V91__durable_grading_plan_runs.sql:4 | entity `GradingPlanAttemptPinEntity` (`entities/GradingPlanAttemptPinEntity.java:18`) | Plan fijado a cada intento. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_items | V90__canonical_grading_plan_candidates.sql:16 | entity `GradingPlanItemEntity` (`entities/GradingPlanItemEntity.java:19`) | Ítems de un plan de corrección. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_llm_projections | V92__grading_plan_llm_projections.sql:5 | entity `GradingPlanLlmProjectionEntity` (`entities/GradingPlanLlmProjectionEntity.java:18`) | Proyección de un ítem del plan a una versión de corrección con IA. | copia | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_llm_results | V94__private_plan_llm_results.sql:2 | entity `GradingPlanLlmResultEntity` (`entities/GradingPlanLlmResultEntity.java:20`) | Resultado privado de la IA por ítem. | copia | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_publications | V95__global_plan_feedback_ownership.sql:3 | entity `GradingPlanPublicationEntity` (`entities/GradingPlanPublicationEntity.java:22`) | Nota automática publicada por una corrida. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_run_items | V91__durable_grading_plan_runs.sql:35 | entity `GradingPlanRunItemEntity` (`entities/GradingPlanRunItemEntity.java:22`) | Ítems de una corrida con lease y reintentos. | saga | Desaparece como corrida durable. |
| grading_plan_runs | V91__durable_grading_plan_runs.sql:16 | entity `GradingPlanRunEntity` (`entities/GradingPlanRunEntity.java:25`) | Corrida durable del plan sobre un intento, con estado y próximo paso. | saga | Desaparece como corrida durable; la corrección la decide `ai-evaluacion-practicos`. |
| grading_plan_selections | V90__canonical_grading_plan_candidates.sql:27 | entity `GradingPlanSelectionEntity` (`entities/GradingPlanSelectionEntity.java:17`) | Plan candidato y activo de cada desafío. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_templates | V102__professor_grading_plan_templates.sql:6 | entity `GradingPlanTemplateEntity` (`entities/GradingPlanTemplateEntity.java:23`) | Plantillas de plan del docente. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| grading_plan_versions | V90__canonical_grading_plan_candidates.sql:3 | entity `GradingPlanVersionEntity` (`entities/GradingPlanVersionEntity.java:18`) | Versión del plan de corrección (ítems y pesos) de un desafío. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos` (rúbricas y criterios). |
| grading_recalculation_items | V128__grading_recalculations.sql:32 | entity `GradingRecalculationItemEntity` (`entities/GradingRecalculationItemEntity.java:20`) | Intentos alcanzados por un recálculo. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| grading_recalculations | V128__grading_recalculations.sql:11 | entity `GradingRecalculationEntity` (`entities/GradingRecalculationEntity.java:20`) | Recálculo de notas de un desafío. | dominio | `practical`, spec siguiente `practical-recorreccion`. |
| inline_grading_versions | V46__inline_practical_challenges.sql:8 | entity `InlineGradingVersionEntity` (`entities/InlineGradingVersionEntity.java:30`) | Clave de respuestas de un desafío inline. | dominio | `practical`, sin spec (inline). |
| inline_item_verdicts | V46__inline_practical_challenges.sql:29 | entity `InlineItemVerdictEntity` (`entities/InlineItemVerdictEntity.java:29`) | Veredicto por ítem inline de un intento. | dominio | `practical`, sin spec (inline). |
| languages | V1__baseline.sql:10 | entity `LanguageEntity` (`entities/LanguageEntity.java:18`) | Lenguajes de programación. | configuración | Desaparece: lo define el perfil de `grading`. |
| llm_corrections | V1__baseline.sql:104 | entity `LlmCorrectionEntity` (`entities/LlmCorrectionEntity.java:34`) | Corrección pedida a `llm-service` para un intento. | copia | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_event_outbox | V10__llm_tutor_and_evaluation.sql:20 | entity `LlmOutboxEventEntity` (`llm/outbox/LlmOutboxEventEntity.java:27`) | Eventos hacia `llm-service`. | outbox | Desaparece. |
| llm_grading_feedback | V68__llm_grading_feedback_publication.sql:5 | entity `LlmGradingFeedbackEntity` (`entities/LlmGradingFeedbackEntity.java:18`) | Devolución publicada de la corrección con IA. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_grading_feedback_drafts | V68__llm_grading_feedback_publication.sql:18 | entity `LlmGradingFeedbackDraftEntity` (`entities/LlmGradingFeedbackDraftEntity.java:17`) | Borrador del docente sobre esa devolución. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_grading_feedback_revisions | V68__llm_grading_feedback_publication.sql:28 | entity `LlmGradingFeedbackRevisionEntity` (`entities/LlmGradingFeedbackRevisionEntity.java:16`) | Revisiones publicadas de la devolución. | auditoría o historial | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_grading_inferences | V66__llm_grading_inference_ledger.sql:6 | entity `LlmGradingInferenceEntity` (`entities/LlmGradingInferenceEntity.java:28`) | Registro de cada inferencia de corrección con IA. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_grading_prompt_approvals | V87__llm_grading_prompt_approvals.sql:3 | entity `LlmGradingPromptApprovalEntity` (`entities/LlmGradingPromptApprovalEntity.java:19`) | Aprobación docente de la vista previa del prompt. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| llm_grading_versions | V64__llm_grading_versions.sql:2 | entity `LlmGradingVersionEntity` (`entities/LlmGradingVersionEntity.java:22`) | Versión del prompt y la rúbrica de corrección con IA del desafío. | dominio | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| motor_ai_outbox | V41__motor_ai_outbox.sql:1 | entity `MotorDeliveryEntity` (`llm/motor/MotorDeliveryEntity.java:20`) | Entregas al motor y a la IA pendientes. | outbox | Desaparece. |
| originality_alerts | V1__baseline.sql:171 | entity `OriginalityAlertEntity` (`entities/OriginalityAlertEntity.java:30`) | Alerta de originalidad por similitud. | dominio | `reporting` (similitud, `docs/specs/practical/spec.md`, n.º 8). |
| platform_event_outbox | V42__correction_event_outbox.sql:1 (renombrada en `V48__platform_event_outbox.sql:1`) | entity `PlatformEventOutboxEntity` (`events/kafka/PlatformEventOutboxEntity.java:26`) | Eventos de corrección a publicar. | outbox | Desaparece. |
| practical_challenge_copies | V230__practical_challenge_copies.sql:5 | entity `PracticalChallengeCopyEntity` (`entities/PracticalChallengeCopyEntity.java:29`) | Copia de un desafío práctico a otra cohorte. | dominio | `challenges`, spec siguiente `challenges-versiones` (copiar). |
| practical_challenges | V1__baseline.sql:39 | entity `PracticalChallengeEntity` (`entities/PracticalChallengeEntity.java:41`) | Desafío práctico: enunciado, repositorio plantilla, commit de versión, tipo. | dominio | `practical`: se funde con `practical_content`. |
| practical_publication_components | V120__practical_publications.sql:23 | colección de entity (`publication/infrastructure/PublicationEntity.java:122`) | Componentes de una publicación compuesta. | dominio | `grading`, spec siguiente `grading-composicion`. |
| practical_publications | V120__practical_publications.sql:5 | entity `PublicationEntity` (`publication/infrastructure/PublicationEntity.java:32`) | Publicación de un desafío (commits congelados, composición). | dominio | `practical`: se funde con `practical_content` (`frozen_*`). |
| profile_dimension_weights | V1__baseline.sql:147 | entity `ProfileDimensionWeightEntity` (`entities/ProfileDimensionWeightEntity.java:30`) | Peso de cada dimensión de un perfil de evaluación. | configuración | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| profiles | V1__baseline.sql:17 | entity `ProfileEntity` (`entities/ProfileEntity.java:22`) | Perfil de ejecución (imagen del sandbox, lenguaje). | configuración | `grading`: el perfil es una clave del worker (spec siguiente `grading-perfiles`). |
| refactoring_baselines | V89__refactoring_baselines.sql:4 | entity `RefactoringBaselineEntity` (`refactoring/infrastructure/RefactoringBaselineEntity.java:34`) | Línea base de un desafío de refactorización. | dominio | `practical`, sin spec (refactoring). |
| refactoring_previews | V89__refactoring_baselines.sql:36 | entity `RefactoringPreviewEntity` (`refactoring/infrastructure/RefactoringPreviewEntity.java:28`) | Vista previa de un desafío de refactorización. | dominio | `practical`, sin spec (refactoring). |
| reference_solution_revisions | V20__private_reference_solutions.sql:2 | entity `ReferenceSolutionEntity` (`entities/ReferenceSolutionEntity.java:20`) | Solución de referencia privada del docente. | dominio | `practical`, spec siguiente `practical-prueba-docente`. |
| repository_name_reservations | V107__readable_repository_names.sql:17 | entity `RepositoryNameReservationEntity` (`entities/RepositoryNameReservationEntity.java:33`) | Nombre de repositorio reservado para un intento o desafío. | dominio | `practical`: se funde con `practical_workspace.repo_name`. |
| sandbox_dispatch_pins | V62__sandbox_dispatch_pins.sql:14 | entity `SandboxDispatchPinEntity` (`entities/SandboxDispatchPinEntity.java:23`) | Qué fuentes y tests se mandaron al sandbox por intento. | copia | Desaparece: `grading_job.source_ref` y `tests_ref`. |
| sokoban_attempt_state | V45__sokoban_code_gates.sql:37 | entity `SokobanAttemptStateEntity` (`sokoban/entities/SokobanAttemptStateEntity.java:26`) | Estado del juego de un alumno. | dominio | `practical`, sin spec (Sokoban). |
| sokoban_gates | V45__sokoban_code_gates.sql:23 | entity `SokobanGateEntity` (`sokoban/entities/SokobanGateEntity.java:25`) | Compuertas de código de un nivel. | dominio | `practical`, sin spec (Sokoban). |
| sokoban_levels | V45__sokoban_code_gates.sql:3 | entity `SokobanLevelEntity` (`sokoban/entities/SokobanLevelEntity.java:25`) | Nivel del juego Sokoban de un desafío. | dominio | `practical`, sin spec (Sokoban). |
| stub_engine_challenges | V1__baseline.sql:194 | entity `StubEngineChallengeEntity` (`enginestub/StubEngineChallengeEntity.java:27`) | Copia mínima de desafíos del motor para el stub. | copia | Desaparece: stub del motor (`docs/specs/practical/spec.md`). |
| teacher_corrections | V1__baseline.sql:117 | entity `TeacherCorrectionEntity` (`entities/TeacherCorrectionEntity.java:29`) | Corrección manual del docente con nota. | dominio | `challenges`, spec siguiente `challenges-notas` (corrección manual). |
| teacher_git_authorization | V82__teacher_git_credentials.sql:11 | entity `TeacherGitAuthorizationEntity` (`workspace/authoringgit/credential/infrastructure/TeacherGitAuthorizationEntity.java:30`) | Autorización Git de un docente para un desafío. | dominio | `practical`, spec siguiente `practical-autoria-web` (proxy Git). |
| teacher_git_bootstrap | V82__teacher_git_credentials.sql:36 | entity `TeacherGitBootstrapEntity` (`workspace/authoringgit/credential/infrastructure/TeacherGitBootstrapEntity.java:32`) | Arranque de credencial Git del docente. | dominio | `practical`, spec siguiente `practical-autoria-web`. |
| teacher_git_credential_activity | V148__teacher_git_profile_management.sql:82 | entity `TeacherGitCredentialActivityEntity` (`workspace/authoringgit/credential/infrastructure/TeacherGitCredentialActivityEntity.java:33`) | Uso de las credenciales Git del docente. | auditoría o historial | `practical`, spec siguiente `practical-autoria-web`. |
| teacher_git_credential_group | V148__teacher_git_profile_management.sql:9 | entity `TeacherGitCredentialGroupEntity` (`workspace/authoringgit/credential/infrastructure/TeacherGitCredentialGroupEntity.java:24`) | Grupo de credenciales Git del docente. | dominio | `practical`, spec siguiente `practical-autoria-web`. |
| test_executions | V1__baseline.sql:82 | entity `TestExecutionEntity` (`entities/TestExecutionEntity.java:28`) | Resultado por test de una ejecución. | copia | Desaparece: `grading_job.suites`. |
| tutor_interactions | V18__tutor_interaction_evidence.sql:2 | entity `TutorInteractionEntity` (`tutor/infrastructure/TutorInteractionEntity.java:40`) | Interacción con el tutor (modalidad, sesión, alumno). | dominio | `ai`: se funde con `ai_tutor_message` y `ai_usage`. |
| tutor_transcript_messages | V10__llm_tutor_and_evaluation.sql:8 | entity `TutorTranscriptMessageEntity` (`tutor/infrastructure/TutorTranscriptMessageEntity.java:35`) | Mensajes del tutor de IA en un intento. | dominio | `ai`: `ai_tutor_message`. |
| vpcr_content | V157__virtual_peer_code_review.sql:1 | entity `ReviewChallengeEntity` (`vpcr/entities/ReviewChallengeEntity.java:20`) | Desafío de revisión de código entre pares virtual. | dominio | Sin spec. Ver Parte 3. |
| vpcr_content_file | V157__virtual_peer_code_review.sql:52 | entity `ReviewContentFileEntity` (`vpcr/entities/ReviewContentFileEntity.java:28`) | Archivos del diff. | dominio | Sin spec. |
| vpcr_content_version | V157__virtual_peer_code_review.sql:17 | entity `ReviewContentVersionEntity` (`vpcr/entities/ReviewContentVersionEntity.java:33`) | Versión del diff a revisar. | dominio | Sin spec. |
| vpcr_expected_finding | V160__vpcr_expected_findings.sql:1 | entity `ReviewExpectedFindingEntity` (`vpcr/entities/ReviewExpectedFindingEntity.java:27`) | Hallazgos esperados. | dominio | Sin spec. |
| vpcr_expected_finding_anchor | V160__vpcr_expected_findings.sql:14 | entity `ReviewExpectedFindingAnchorEntity` (`vpcr/entities/ReviewExpectedFindingAnchorEntity.java:23`) | Ubicación de cada hallazgo esperado. | dominio | Sin spec. |
| vpcr_submission | V157__virtual_peer_code_review.sql:64 | entity `ReviewSubmissionEntity` (`vpcr/entities/ReviewSubmissionEntity.java:25`) | Revisión entregada por el alumno. | dominio | Sin spec. |
| vpcr_submission_comment | V157__virtual_peer_code_review.sql:84 | entity `ReviewCommentEntity` (`vpcr/entities/ReviewCommentEntity.java:22`) | Comentarios de la revisión del alumno. | dominio | Sin spec. |
| vpcr_submission_grade | V213__vpcr_auto_grading.sql:1 | entity `ReviewSubmissionGradeEntity` (`vpcr/entities/ReviewSubmissionGradeEntity.java:27`) | Nota automática de la revisión. | dominio | Sin spec. |

### roadmap (41 tablas)

Base: PostgreSQL y Neo4j. Migraciones en `services/roadmap/src/main/resources/db/migration/` y `services/roadmap/src/main/resources/db/migration-vendor/postgresql/`; código en `services/roadmap/src/main/java/com/utn/tpi/roadmap/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| badge | V16__badge_and_badge_award.sql:8 | entity `BadgeEntity` (`entities/BadgeEntity.java:26`) | Insignia de la cohorte con su criterio. | dominio | `roadmap`, spec siguiente `roadmap-insignias`. |
| badge_award | V16__badge_and_badge_award.sql:32 | entity `BadgeAwardEntity` (`entities/BadgeAwardEntity.java:24`) | Insignia otorgada a un alumno. | dominio | `roadmap`, spec siguiente `roadmap-insignias`. |
| chest_attempt | V92__chest_attempt.sql:6 | entity `ChestAttemptEntity` (`entities/ChestAttemptEntity.java:27`) | Jugada del cofre memotest y su premio. | dominio | `roadmap`, spec siguiente `roadmap-cofre`. |
| chest_config | V97__chest_config.sql:3 | entity `ChestConfigEntity` (`entities/ChestConfigEntity.java:24`) | Configuración del cofre memotest de la cohorte. | configuración | `roadmap`, spec siguiente `roadmap-cofre`. |
| completed_node | V1__esquema_inicial.sql:63 (renombrada en `V2__rename_schema_to_english.sql:9`) | entity `CompletedNodeEntity` (`entities/CompletedNodeEntity.java:28`) | Nodo completado por el alumno. | copia | Desaparece: se calcula al leer. |
| content_reading | V4__content_reading.sql:3 | entity `ContentReadingEntity` (`entities/ContentReadingEntity.java:24`) | Nodo de contenido leído por el alumno. | dominio | `roadmap`, spec siguiente `roadmap-lecturas`. |
| course_badge_exclusion | V80__course_badge_exclusion.sql:6 | entity `CourseBadgeExclusionEntity` (`entities/CourseBadgeExclusionEntity.java:23`) | Insignia apagada en una cohorte. | configuración | `roadmap`, spec siguiente `roadmap-insignias`. |
| course_mentor | V33__course_mentor.sql:8 | entity `CourseMentorEntity` (`entities/CourseMentorEntity.java:22`) | Mentor del curso. | dominio | `roadmap`, spec siguiente `roadmap-avatar`. |
| course_ranking_settings | V100__course_ranking_settings.sql:1 | SQL en `repositories/CourseRankingSettingsRepository.java:27` | Visibilidad del ranking de la cohorte. | configuración | `roadmap`, spec siguiente `roadmap-ranking`. |
| course_settings | migration-vendor/postgresql/V45__roadmap_name_and_course_settings.sql:7 | entity `CourseSettingsEntity` (`entities/CourseSettingsEntity.java:24`) | Si la cohorte admite varios caminos. | configuración | `roadmap`, spec siguiente `roadmap-estructura`. |
| daily_activity | V29__daily_activity.sql:6 | entity `DailyActivityEntity` (`entities/DailyActivityEntity.java:29`) | Día con actividad del alumno (racha). | dominio | `roadmap`, spec siguiente `roadmap-rachas`. |
| graph_sync_pending | V50__graph_sync_pending.sql:12 | SQL en `graph/sync/GraphSyncMarks.java:36` | Caminos pendientes de copiar a Neo4j. | estado de Kafka | Desaparece: Neo4j. |
| node | V1__esquema_inicial.sql:22 (renombrada en `V2__rename_schema_to_english.sql:6`) | entity `NodeEntity` (`entities/NodeEntity.java:32`) | Nodo (contenido o desafío) de una sección. | dominio | `roadmap`: `roadmap_node`. |
| node_attempt_started | V109__node_attempt_started.sql:6 | entity `NodeAttemptStartedEntity` (`entities/NodeAttemptStartedEntity.java:26`) | Primera vez que el alumno abrió el desafío de un nodo. | copia | Desaparece: lo sabe `challenges`. |
| node_creation_idempotency | V98__node_creation_idempotency.sql:7 | SQL en `services/NodeCreationIdempotencyService.java:60` | Respuesta guardada al crear un nodo con clave. | idempotencia | Desaparece: idempotencia por clave. |
| node_edit_log | V18__node_edit_log.sql:3 | entity `NodeEditLogEntity` (`entities/NodeEditLogEntity.java:26`) | Registro de ediciones de un nodo. | auditoría o historial | `roadmap`, spec siguiente `roadmap-estructura`. |
| node_prerequisite | V5__node_prerequisite.sql:4 | entity `NodePrerequisiteEntity` (`entities/NodePrerequisiteEntity.java:21`) | Requisito plano entre nodos. | dominio | Desaparece: todo requisito es una regla (`docs/specs/roadmap/spec.md`). |
| node_relation | V38__typed_relations.sql:15 | entity `NodeRelationEntity` (`entities/NodeRelationEntity.java:13`) | Relación con tipo entre nodos. | dominio | `roadmap`, spec siguiente `roadmap-estructura`. |
| node_unlock | V9__node_unlock.sql:5 | entity `NodeUnlockEntity` (`entities/NodeUnlockEntity.java:28`) | Nodo abierto para el alumno. | copia | Desaparece: se calcula al leer. |
| outbox_event | V15__outbox_event.sql:4 | entity `OutboxEventEntity` (`events/outbox/OutboxEventEntity.java:26`) | Eventos a publicar. | outbox | Desaparece. |
| professor_character | V96__professor_character.sql:4 | entity `ProfessorCharacterEntity` (`entities/ProfessorCharacterEntity.java:23`) | Personaje del profesor con diálogos. | dominio | `roadmap`, spec siguiente `roadmap-avatar`. |
| recovery_challenge_candidate | V111__recovery_generation.sql:33 | entity `RecoveryChallengeCandidateEntity` (`entities/RecoveryChallengeCandidateEntity.java:30`) | Desafío candidato para recuperación. | dominio | `roadmap`, spec siguiente `roadmap-recuperacion-pool`. |
| recovery_challenge_use | V101__recovery_challenge_use.sql:7 | entity `RecoveryChallengeUseEntity` (`entities/RecoveryChallengeUseEntity.java:25`) | Uso de un desafío de recuperación de vidas. | dominio | `roadmap`, spec siguiente `roadmap-recuperacion-pool`. |
| recovery_generation_job | V111__recovery_generation.sql:4 | entity `RecoveryGenerationJobEntity` (`entities/RecoveryGenerationJobEntity.java:31`) | Trabajo de generación con IA de un desafío de recuperación. | dominio | `roadmap`, spec siguiente `roadmap-recuperacion-pool`, con `ai`. |
| recovery_provision_pending | V121__recovery_provision_pending.sql:5 | SQL en `services/recovery/RecoveryProvisionPending.java:42` | Secciones con recuperación por aprovisionar. | técnica | `roadmap`, spec siguiente `roadmap-recuperacion-pool`. |
| roadmap | V1__esquema_inicial.sql:3 | entity `RoadmapEntity` (`entities/RoadmapEntity.java:34`) | Camino de una cohorte. | dominio | `roadmap`: `roadmap_roadmap`. |
| roadmap_group | V58__roadmap_group.sql:11 | colección de entity (`entities/RoadmapEntity.java:97`) | Grupos de la cohorte a los que aplica un camino. | dominio | `roadmap`, spec siguiente `roadmap-estructura`. |
| roadmap_hidden_relation_type | V38__typed_relations.sql:53 | entity `HiddenRelationTypeEntity` (`entities/HiddenRelationTypeEntity.java:21`) | Tipos de relación ocultos en un camino. | configuración | `roadmap`, spec siguiente `roadmap-estructura`. |
| roadmap_layout | V86__roadmap_layout.sql:3 | entity `RoadmapLayoutEntity` (`layout/RoadmapLayoutEntity.java:16`) | Posiciones en pantalla del camino. | dominio | `roadmap`, spec siguiente `roadmap-estructura`. |
| roadmap_sync_job | V106__roadmap_sync_job.sql:4 | entity `RoadmapSyncJobEntity` (`entities/RoadmapSyncJobEntity.java:34`) | Sincronización de secciones con `course`. | saga | Desaparece: secciones con `courses-contenidos`. |
| section | V1__esquema_inicial.sql:11 (renombrada en `V2__rename_schema_to_english.sql:5`) | entity `SectionEntity` (`entities/SectionEntity.java:31`) | Sección del camino con orden y umbral de XP. | dominio | `roadmap`: `roadmap_section`. |
| section_prerequisite | V25__section_prerequisite.sql:9 | entity `SectionPrerequisiteEntity` (`entities/SectionPrerequisiteEntity.java:22`) | Requisito plano entre secciones. | dominio | Desaparece: todo requisito es una regla. |
| section_relation | V38__typed_relations.sql:33 | entity `SectionRelationEntity` (`entities/SectionRelationEntity.java:13`) | Relación con tipo entre secciones. | dominio | `roadmap`, spec siguiente `roadmap-estructura`. |
| student_avatar | V26__student_avatar.sql:8 | entity `StudentAvatarEntity` (`entities/StudentAvatarEntity.java:24`) | Avatar del alumno en la cohorte. | dominio | `roadmap`, spec siguiente `roadmap-avatar`. |
| student_course | V1__esquema_inicial.sql:37 (renombrada en `V2__rename_schema_to_english.sql:7`) | entity `StudentCourseEntity` (`entities/StudentCourseEntity.java:20`) | XP total, vidas y vidas perdidas del alumno, copiadas. | copia | Desaparece: se calcula al leer (`docs/specs/roadmap/plan.md`, Enfoque). |
| student_global_avatar | V53__student_global_avatar.sql:5 | entity `StudentGlobalAvatarEntity` (`entities/StudentGlobalAvatarEntity.java:23`) | Avatar global del alumno. | dominio | `roadmap`, spec siguiente `roadmap-avatar`. |
| student_mandatory_availability | V52__student_mandatory_availability.sql:3 | entity `StudentMandatoryAvailabilityEntity` (`entities/StudentMandatoryAvailabilityEntity.java:24`) | Conteo de obligatorios completados y disponibles por alumno. | copia | `roadmap`, spec siguiente `roadmap-paneles` (calculado, sin tabla). |
| student_node_exception | V108__student_node_exception.sql:5 | entity `StudentNodeExceptionEntity` (`entities/StudentNodeExceptionEntity.java:22`) | Fin y reintentos propios de un alumno en un nodo. | dominio | `roadmap`, spec siguiente `roadmap-excepciones`. |
| unlock_rule_group | migration-vendor/postgresql/V28__unlock_rule_tree.sql:16 | entity `UnlockRuleGroupEntity` (`entities/UnlockRuleGroupEntity.java:24`) | Grupo (Y/O) de una regla de apertura. | dominio | `roadmap`: se funde con `rule` (jsonb) de sección y nodo. |
| unlock_rule_operand | migration-vendor/postgresql/V28__unlock_rule_tree.sql:41 | entity `UnlockRuleOperandEntity` (`entities/UnlockRuleOperandEntity.java:22`) | Operando de una regla de apertura. | dominio | `roadmap`: se funde con `rule` (jsonb). |
| xp_movement | V1__esquema_inicial.sql:51 (renombrada en `V2__rename_schema_to_english.sql:8`) | entity `XpMovementEntity` (`entities/XpMovementEntity.java:31`) | Libro de XP copiado de eventos del motor. | copia | Desaparece: la XP se lee de `challenges` (`docs/specs/roadmap/spec.md`). |


#### roadmap: Neo4j

Además de PostgreSQL, `roadmap` tiene una copia del camino en Neo4j. La migración
`services/roadmap/src/main/resources/neo4j/migrations/V0001__Unique_ids_and_lookup_indexes.cypher:4-7` declara
las etiquetas `Roadmap`, `Section`, `Node` y `Rule` (con ids "los mismos que en Postgres", líneas 2-3) y
`:18-22` las relaciones. Clase: copia. Destino: desaparece (`docs/specs/roadmap/spec.md`, Desaparecen: "Neo4j,
su copia, la marca de pendiente").

### sandbox (16 tablas)

Base: PostgreSQL. Migraciones en `services/sandbox/api/src/main/resources/db/migration/`; código en `services/sandbox/api/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| agent_job_token | V22__create_agent_job_token_table.sql:5 | SQL en `security/agent/jobtoken/JdbcJobTokenStore.java:40` | Token de un solo uso por trabajo para el agente de CI. | técnica | Desaparece: el worker usa lease. |
| challenge_target_assignment | V26__create_challenge_target_assignment.sql:4 | entity `ChallengeTargetAssignmentEntity` (`grading/adapter/persistence/ChallengeTargetAssignmentEntity.java:25`) | Destino de CI asignado a un desafío. | configuración | Desaparece: despacho a CI. |
| execution_files | V5__create_execution_files_table.sql:1 | nadie | Archivos de una ejecución guardados en la base. | sin uso | Desaparece: no se guardan archivos en la base (`docs/specs/grading/spec.md`). |
| execution_regrade | V38__add_infra_retry_and_regrade.sql:35 | SQL en `executions/adapter/persistence/JdbcRegradeRegistry.java:22` | Recorrección pedida con clave de idempotencia. | idempotencia | Desaparece; la recorrección es de `practical-recorreccion`. |
| executions | V1__create_executions_table.sql:1 | entity `ExecutionEntity` (`executions/adapter/persistence/ExecutionEntity.java:24`) | Ejecución en el sandbox con salida y reportes. | dominio | `grading`: se funde con `grading_job` (salida, suites). |
| github_dispatches | V14__create_github_dispatches_table.sql:1 | SQL en `grading/adapter/github/GitHubDispatchRepository.java:32` | Despacho de un trabajo a GitHub Actions. | saga | Desaparece: despacho a CI. |
| grading_job | V13__create_grading_job_table.sql:12 | entity `GradingJobEntity` (`grading/adapter/persistence/GradingJobEntity.java:43`) | Trabajo de corrección: fuentes, tests, perfil, estado, reintentos. | dominio | `grading`: `grading_job` y `grading_queue_entry`. |
| grading_profile | V21__create_grading_profile_catalog.sql:4 | entity `GradingProfileEntity` (`grading/adapter/persistence/GradingProfileEntity.java:25`) | Catálogo de perfiles (imagen, CPU, memoria, tiempos). | configuración | `grading`, spec siguiente `grading-perfiles`. |
| grading_profile_audit | V35__create_grading_profile_audit_table.sql:4 | entity `GradingProfileAuditEntity` (`grading/adapter/persistence/GradingProfileAuditEntity.java:22`) | Cambios a los perfiles. | auditoría o historial | `grading`, spec siguiente `grading-perfiles`. |
| jenkins_dispatches | V23__create_jenkins_dispatches_table.sql:5 | SQL en `grading/adapter/jenkins/JenkinsDispatchRepository.java:36` | Despacho de un trabajo a Jenkins. | saga | Desaparece: despacho a CI. |
| organization_status | V46__add_organization_scope.sql:2 | SQL en `authz/OrganizationStatusRepository.java:25` | Estado de cada organización copiado. | copia | Desaparece: `identity.spi`. |
| outbox_messages | V2__create_outbox_table.sql:1 | entity `OutboxMessageEntity` (`executions/adapter/persistence/OutboxMessageEntity.java:20`) | Eventos a publicar. | outbox | Desaparece. |
| pipeline_target | V25__create_pipeline_target.sql:3 | entity `PipelineTargetEntity` (`grading/adapter/persistence/PipelineTargetEntity.java:23`) | Destino de CI (GitHub Actions, Jenkins). | configuración | Desaparece: despacho a CI. |
| sql_operation | V50__sql_isolated_operations.sql:5 | SQL en `sqlops/adapter/persistence/JdbcSqlOperationStore.java:55` | Operación SQL aislada con lease y resultado. | dominio | `grading`, spec siguiente `grading-sql`. |
| sql_operation_capacity | V50__sql_isolated_operations.sql:2 | SQL en `sqlops/adapter/persistence/JdbcSqlOperationStore.java:46` | Fila de candado de capacidad de SQL. | técnica | `grading`, spec siguiente `grading-sql` (o desaparece). |
| sql_worker_heartbeat | V50__sql_isolated_operations.sql:25 | SQL en `sqlops/adapter/persistence/JdbcSqlOperationStore.java:192` | Último latido de cada worker SQL. | técnica | `grading`, spec siguiente `grading-sql` (o desaparece). |

### theoretical-challenge (58 tablas)

Base: PostgreSQL (esquema `teoricos`). Migraciones en `services/theoretical-challenge/src/main/resources/db/migration/`; código en `services/theoretical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| ai_unavailable_reasons | V20261121195314__motivo_sin_ia.sql:17 | solo clave foránea (`V20261121195314__motivo_sin_ia.sql:37`) | Lista de motivos de IA no disponible. | configuración | Desaparece: `CHECK`. |
| anonymization_run | V20261007031423__hu19_anonymization_run.sql:21 | entity `AnonymizationRunEntity` (`entities/AnonymizationRunEntity.java:26`) | Corrida de anonimización por retención académica. | dominio | Sin spec (retención, `PAR-16`). Ver Parte 3. |
| appeal_statuses | V20261024155805__hu122_apelaciones.sql:15 | solo clave foránea (`V20261024155805__hu122_apelaciones.sql:32`) | Lista de estados de apelación. | configuración | Desaparece: `CHECK`. |
| attempt_drawn_items | V20261031200000__bolsa_de_preguntas.sql:28 | entity `AttemptDrawnItemEntity` (`entities/AttemptDrawnItemEntity.java:24`) | Preguntas sorteadas para una entrega. | dominio | `theoretical`: `theoretical_attempt_question`. |
| attempt_telemetry_event | V20261022155736__hu113_integridad_telemetria.sql:29 | entity `AttemptTelemetryEventEntity` (`entities/AttemptTelemetryEventEntity.java:31`) | Telemetría de integridad durante el intento. | dominio | `theoretical`, spec siguiente `theoretical-correccion` (integridad). |
| calculated_item_draw | V20260927164000__hu38_preguntas_calculadas.sql:34 | entity `CalculatedItemDrawEntity` (`entities/CalculatedItemDrawEntity.java:28`) | Valores sorteados de una pregunta calculada. | dominio | `theoretical`, spec siguiente `theoretical-tipos`. |
| challenge_audience_rule | V20261113120000__audiencia_del_desafio.sql:16 | entity `ChallengeAudienceRuleEntity` (`entities/ChallengeAudienceRuleEntity.java:28`) | A qué alumnos o grupos va dirigido un desafío. | dominio | Sin spec. Ver Parte 3. |
| challenge_history | V20261031100000__challenge_history_and_deactivation.sql:3 | entity `ChallengeHistoryEntity` (`entities/ChallengeHistoryEntity.java:23`) | Historial de versiones y desactivaciones del desafío teórico. | auditoría o historial | `challenges`, spec siguiente `challenges-versiones`. |
| challenge_owner | V20260926130000__challenge_owner.sql:7 | entity `ChallengeOwnerEntity` (`entities/ChallengeOwnerEntity.java:27`) | Reclamo de qué autor es dueño de un desafío del motor. | copia | Desaparece (`docs/specs/theoretical/spec.md`). |
| content_copies | V20261011193905__hu89_marketplace_entre_profesores.sql:16 | entity `ContentCopyEntity` (`entities/ContentCopyEntity.java:22`) | Copia de un contenido entre docentes. | dominio | `theoretical`, spec siguiente `theoretical-banco`. |
| content_draw_rules | V20261031200000__bolsa_de_preguntas.sql:13 | entity `ContentDrawRuleEntity` (`entities/ContentDrawRuleEntity.java:29`) | Regla de sorteo de preguntas de un contenido. | dominio | `theoretical`: `theoretical_composition_pool`. |
| content_items | V6__content_and_content_item.sql:29 | entity `ContentItemEntity` (`entities/ContentItemEntity.java:32`) | Pregunta de un contenido con su puntaje. | dominio | `theoretical`: `theoretical_composition_entry`. |
| contents | V6__content_and_content_item.sql:16 | entity `ContentEntity` (`entities/ContentEntity.java:41`) | Contenido (evaluación) de un desafío con puntaje total. | dominio | `theoretical`: `theoretical_composition`. |
| correction_history | V20261008012304__hu34_correction_history.sql:11 | entity `CorrectionHistoryEntity` (`entities/CorrectionHistoryEntity.java:26`) | Historial de cambios de una corrección manual. | auditoría o historial | `theoretical`, spec siguiente `theoretical-correccion`. |
| course_cohort_state | V20261020193119__hu51_curso_del_contenido_y_archivado.sql:18 | entity `CourseCohortStateEntity` (`entities/CourseCohortStateEntity.java:24`) | Cohortes archivadas, copiadas por evento. | copia | Desaparece: `courses.spi`. |
| draft_attempt | V10__hu16_evaluation.sql:17 | entity `DraftAttemptEntity` (`entities/DraftAttemptEntity.java:34`) | Borrador completo de respuestas de una entrega. | dominio | `theoretical`: se funde con `theoretical_answer` (spec: desaparece el borrador completo). |
| evaluation | V10__hu16_evaluation.sql:29 | entity `EvaluationEntity` (`entities/EvaluationEntity.java:33`) | Evaluación de un intento: respuestas congeladas, estado, nota. | dominio | `theoretical`/`challenges`: se funde con `theoretical_attempt_question` y `challenges_attempt.score`. |
| evaluation_item | V13__hu32_grading_and_outbox.sql:19 | entity `EvaluationItemEntity` (`entities/EvaluationItemEntity.java:30`) | Puntaje obtenido por pregunta. | dominio | `theoretical`: `theoretical_attempt_question.earned`. |
| evaluation_revision | V20261019160909__hu53_recalculation.sql:19 | entity `EvaluationRevisionEntity` (`entities/EvaluationRevisionEntity.java:18`) | Evaluación alcanzada por un recálculo. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| evaluation_statuses | V20261004220454__hu33_pending_evaluation_items.sql:3 | solo clave foránea (`V20261004220454__hu33_pending_evaluation_items.sql:13`) | Lista de estados de evaluación. | configuración | Desaparece: `CHECK`. |
| grade_appeal | V20261024155805__hu122_apelaciones.sql:27 | entity `GradeAppealEntity` (`entities/GradeAppealEntity.java:25`) | Apelación del alumno a la nota de una pregunta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| grade_rectification | V20261019152207__hu54_rectificacion_de_notas.sql:16 | entity `GradeRectificationEntity` (`entities/GradeRectificationEntity.java:33`) | Rectificación de la nota de una evaluación. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_access_audit | V20261022163530__hu115_integrity_access_audit.sql:4 | SQL en `services/IntegrityReviewService.java:152` | Accesos del docente a la evidencia de integridad. | auditoría o historial | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_annulment_lift | V20261116120000__levantar_anulacion_al_rectificar.sql:13 | entity `IntegrityAnnulmentLiftEntity` (`entities/IntegrityAnnulmentLiftEntity.java:24`) | Levantamiento de una anulación al rectificar. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_contact | V20261022163716__hu117_contacto_de_integridad.sql:3 | entity `IntegrityContactEntity` (`entities/IntegrityContactEntity.java:16`) | Contacto del docente con el alumno por una alerta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_evaluation_job | V20261105100100__integrity_evaluation_job.sql:4 | entity `IntegrityEvaluationJobEntity` (`entities/IntegrityEvaluationJobEntity.java:16`) | Cola de análisis de integridad. | técnica | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_flag | V20261022155736__hu113_integridad_telemetria.sql:42 | entity `IntegrityFlagEntity` (`entities/IntegrityFlagEntity.java:24`) | Alerta de integridad por pregunta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_flag_code | V20261022155736__hu113_integridad_telemetria.sql:14 | solo clave foránea (`V20261022155736__hu113_integridad_telemetria.sql:47`) | Lista de códigos de alerta de integridad. | configuración | Desaparece: `CHECK`. |
| integrity_flag_resolution | V20261022163635__hu116_resolucion_de_alertas.sql:29 | entity `IntegrityFlagResolutionEntity` (`entities/IntegrityFlagResolutionEntity.java:31`) | Resolución docente de una alerta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| integrity_flag_status | V20261022155736__hu113_integridad_telemetria.sql:22 | solo clave foránea (`V20261022155736__hu113_integridad_telemetria.sql:49`) | Lista de estados de alerta. | configuración | Desaparece: `CHECK`. |
| item_audit | V5__item_audit.sql:7 | entity `ItemAuditEntity` (`entities/ItemAuditEntity.java:27`) | Operaciones sobre una pregunta. | auditoría o historial | Desaparece: las versiones son el historial. |
| item_categories | V20261020161357__hu110_categorias_del_banco.sql:11 | entity `ItemCategoryEntity` (`entities/ItemCategoryEntity.java:25`) | Categoría del banco del docente. | dominio | `theoretical`, spec siguiente `theoretical-banco`. |
| item_category_links | V20261020161357__hu110_categorias_del_banco.sql:26 | entity `ItemCategoryLinkEntity` (`entities/ItemCategoryLinkEntity.java:24`) | Pregunta en una categoría. | dominio | `theoretical`, spec siguiente `theoretical-banco`. |
| item_origin_source | V20261024185014__hu108_item_origin_source.sql:12 | solo clave foránea (`V20261024185014__hu108_item_origin_source.sql:23`) | Lista de orígenes de pregunta importada. | configuración | Desaparece: `CHECK`. |
| item_types | V20260924120000__item_types_reference_table.sql:27 | solo clave foránea (`V20260924120000__item_types_reference_table.sql:47`) | Lista de tipos de pregunta (solo clave foránea). | configuración | Desaparece: `CHECK` en la columna. |
| item_versions | V3__item_and_item_version.sql:14 | entity `ItemVersionEntity` (`entities/ItemVersionEntity.java:39`) | Versión de una pregunta con su enunciado. | dominio | `theoretical`: `theoretical_question_version`. |
| items | V3__item_and_item_version.sql:8 | entity `ItemEntity` (`entities/ItemEntity.java:38`) | Pregunta del banco (autor). | dominio | `theoretical`: `theoretical_question`. |
| level_kinds | V20261011030515__hu74_presentation_navigation_level.sql:47 | solo clave foránea (`V20261011030515__hu74_presentation_navigation_level.sql:61`) | Lista de tipos de nivel. | configuración | Desaparece: `CHECK`. |
| manual_correction | V20261005193212__hu36_manual_correction.sql:11 | entity `ManualCorrectionEntity` (`entities/ManualCorrectionEntity.java:41`) | Corrección manual de una pregunta abierta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| navigation_modes | V20261011030515__hu74_presentation_navigation_level.sql:30 | solo clave foránea (`V20261011030515__hu74_presentation_navigation_level.sql:44`) | Lista de modos de navegación. | configuración | Desaparece: `CHECK`. |
| on_time_limits | V20261016120000__hu102_on_time_limit.sql:15 | solo clave foránea (`V20261016120000__hu102_on_time_limit.sql:30`) | Lista de qué hacer al vencer el tiempo. | configuración | Desaparece: `CHECK`. |
| outbox_event | V13__hu32_grading_and_outbox.sql:29 | entity `OutboxEventEntity` (`entities/OutboxEventEntity.java:27`) | Eventos a publicar. | outbox | Desaparece. |
| presentation_modes | V20261011030515__hu74_presentation_navigation_level.sql:12 | solo clave foránea (`V20261011030515__hu74_presentation_navigation_level.sql:26`) | Lista de modos de presentación. | configuración | Desaparece: `CHECK`. |
| processed_event | V20260926120000__hu66_processed_event.sql:6 | entity `ProcessedEventEntity` (`entities/ProcessedEventEntity.java:23`) | Eventos ya consumidos. | idempotencia | Desaparece. |
| quiz_draft | V20261031400000__quiz_draft.sql:5 | entity `QuizDraftEntity` (`entities/QuizDraftEntity.java:25`) | Borrador del docente de un cuestionario. | dominio | `theoretical`, spec siguiente `theoretical-presentacion`. |
| quiz_modes | V20261008124522__hu78_content_quiz_mode.sql:16 | solo clave foránea (`V20261008124522__hu78_content_quiz_mode.sql:30`) | Lista de modos de cuestionario. | configuración | Desaparece: `CHECK`. |
| reanalysis_statuses | V20261109182259__reanalisis_sugerencia_ia.sql:20 | solo clave foránea (`V20261109182259__reanalisis_sugerencia_ia.sql:45`) | Lista de estados de reanálisis. | configuración | Desaparece: `CHECK`. |
| recalculation | V20261019160909__hu53_recalculation.sql:2 | entity `RecalculationEntity` (`entities/RecalculationEntity.java:19`) | Recálculo por cambio de versión de una pregunta. | dominio | `theoretical`, spec siguiente `theoretical-correccion`. |
| rectification_origin | V20261022163635__hu116_resolucion_de_alertas.sql:12 | solo clave foránea (`V20261022163635__hu116_resolucion_de_alertas.sql:27`) | Lista de orígenes de rectificación. | configuración | Desaparece: `CHECK`. |
| request_idempotency | V20261103170000__request_idempotency.sql:11 | entity `RequestIdempotencyEntity` (`entities/RequestIdempotencyEntity.java:32`) | Respuesta guardada por clave de idempotencia. | idempotencia | Desaparece (`docs/specs/theoretical/spec.md`). |
| saved_criterion | V20261101141125__biblioteca_de_criterios_y_rubricas.sql:17 | entity `SavedCriterionEntity` (`entities/SavedCriterionEntity.java:16`) | Criterio de corrección guardado en la biblioteca. | dominio | Sin spec. Ver Parte 3. |
| saved_criterion_version | V20261101141125__biblioteca_de_criterios_y_rubricas.sql:26 | entity `SavedCriterionVersionEntity` (`entities/SavedCriterionVersionEntity.java:20`) | Versión de un criterio guardado. | dominio | Sin spec. |
| saved_rubric | V20261101141125__biblioteca_de_criterios_y_rubricas.sql:40 | entity `SavedRubricEntity` (`entities/SavedRubricEntity.java:16`) | Rúbrica guardada en la biblioteca. | dominio | Sin spec. |
| saved_rubric_criterion | V20261101141125__biblioteca_de_criterios_y_rubricas.sql:63 | entity `SavedRubricCriterionEntity` (`entities/SavedRubricCriterionEntity.java:19`) | Criterio dentro de una versión de rúbrica. | dominio | Sin spec. |
| saved_rubric_version | V20261101141125__biblioteca_de_criterios_y_rubricas.sql:49 | entity `SavedRubricVersionEntity` (`entities/SavedRubricVersionEntity.java:20`) | Versión de una rúbrica guardada. | dominio | Sin spec. |
| sharing_scopes | V20261028000000__hu112_multi_organization_scope.sql:57 | solo clave foránea (`V20261028000000__hu112_multi_organization_scope.sql:69`) | Lista de alcances de compartir. | configuración | Desaparece: `CHECK`. |
| suggestion_statuses | V20261017201459__hu91_sugerencia_de_correccion.sql:28 | solo clave foránea (`V20261017201459__hu91_sugerencia_de_correccion.sql:59`) | Lista de estados de sugerencia de IA. | configuración | Desaparece: `CHECK`. |
| telemetry_event_type | V20261022155736__hu113_integridad_telemetria.sql:6 | solo clave foránea (`V20261022155736__hu113_integridad_telemetria.sql:33`) | Lista de tipos de evento de telemetría. | configuración | Desaparece: `CHECK`. |

### users (53 tablas)

Base: MySQL. Migraciones en `services/users/src/main/resources/db/migration/`; código en `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| account_access_versions | V165__user_access_grants.sql:30 | entity `AccountAccessVersion` (`users/entities/AccountAccessVersion.java:16`) | Versión del resultado efectivo de los accesos de la cuenta; avanza cuando cambia. | técnica | Desaparece: la sesión se lee en cada pedido (`PLAN.md` §11 n.º 2). |
| admin_emergency_code | V106__admin_emergency_code.sql:3 | SQL en `auth/repositories/AdminEmergencyCodeRepository.java:33` | Código de emergencia del administrador. | dominio | `identity`, spec posterior. |
| agent_personal_access_tokens | V246__agent_pat.sql:4 | entity `AgentPersonalAccessToken` (`auth/entities/AgentPersonalAccessToken.java:22`) | Tokens personales de un docente para agentes externos. | dominio | Sin spec. Ver Parte 3. |
| email_whitelist | V2__email_whitelist.sql:1 | entity `EmailWhitelist` (`users/entities/EmailWhitelist.java:24`) | Correos habilitados para registrarse. | dominio | `identity`, spec posterior (registro e invitaciones). |
| email_whitelist_audit | V58__email_whitelist_audit.sql:1 | entity `EmailWhitelistAudit` (`shared/audit/history/EmailWhitelistAudit.java:23`) | Espejo de la lista. | auditoría o historial | Desaparece. |
| legal_settings | V112__legal_settings.sql:4 | entity `LegalSettings` (`users/entities/LegalSettings.java:17`) | Días mínimos entre versiones e idioma por defecto. | configuración | `identity`, términos legales. |
| legal_settings_audit | V113__legal_settings_audit.sql:2 | entity `LegalSettingsAudit` (`shared/audit/history/LegalSettingsAudit.java:15`) | Espejo de esos ajustes. | auditoría o historial | Desaparece. |
| login_history | V89__login_history.sql:4 | entity `LoginHistory` (`users/entities/LoginHistory.java:21`) | Accesos con IP, agente y geolocalización. | auditoría o historial | `identity`, se decide en su spec (`PLAN.md` §10). |
| notification_preferences | V100__notification_preferences.sql:1 | entity `NotificationPreference` (`users/entities/NotificationPreference.java:18`) | Preferencias de aviso por usuario. | dominio | `notifications`, spec siguiente `notifications-preferencias` (`PLAN.md` §10). |
| notification_preferences_audit | V101__notification_preferences_audit.sql:1 | listener de auditoría, sin entity (`shared/audit/AuditHibernateListener.java:186`) | Espejo de las preferencias. | auditoría o historial | Desaparece. |
| organization_branding_audit | V174__organization_branding.sql:4 | entity `OrganizationBrandingAuditEntry` (`users/entities/OrganizationBrandingAuditEntry.java:16`) | Cambios de logo y color de la organización. | auditoría o historial | Desaparece: el logo es un ajuste de `administration` (SYS-07). |
| organization_email_domain_audit | V173__organization_allowed_email_domains_audit.sql:1 | entity `OrganizationEmailDomainAuditEntry` (`users/entities/OrganizationEmailDomainAuditEntry.java:16`) | Cambios de dominios de correo permitidos. | auditoría o historial | `administration`: `administration_parameter_change` (PAR-26). |
| organization_management_audit | V170__organization_platform_provisioning.sql:11 | entity `OrganizationManagementAuditEntry` (`users/entities/OrganizationManagementAuditEntry.java:15`) | Alta y gestión de organizaciones desde la plataforma. | auditoría o historial | `identity`, spec posterior (cuentas de plataforma). |
| organization_pack_override_items | V185__organization_pack_overrides.sql:17 | colección de entity (`users/entities/OrganizationPackOverride.java:67`) | Permisos de un reemplazo. | dominio | `identity`, spec posterior de permisos. |
| organization_pack_overrides | V185__organization_pack_overrides.sql:3 | entity `OrganizationPackOverride` (`users/entities/OrganizationPackOverride.java:27`) | Reemplazo de un pack del sistema en una organización. | dominio | `identity`, spec posterior de permisos. |
| organization_trusted_devices_audit | V218__organization_trusted_devices_max.sql:10 | entity `OrganizationTrustedDevicesAuditEntry` (`users/entities/OrganizationTrustedDevicesAuditEntry.java:15`) | Cambios del máximo de dispositivos de confianza. | auditoría o historial | `administration`: `administration_parameter_change` (PAR-27). |
| organizations | V159__organizations_and_user_scope.sql:1 | entity `Organization` (`users/entities/Organization.java:26`) | Organización con slug, estado, logo y color. | dominio | `identity`: `identity_organization` (logo a `administration` SYS-07). |
| outbox_events | V6__outbox_events.sql:4 (renombrada en `V40__standardize_transactional_outbox.sql:1`) | entity `OutboxEvent` (`shared/events/entities/OutboxEvent.java:20`) | Eventos a publicar. | outbox | Desaparece. |
| permission_audit | V166__permission_audit.sql:2 | entity `PermissionAuditEntry` (`users/entities/PermissionAuditEntry.java:19`) | Cambios de permisos. | auditoría o historial | `identity`, spec posterior de permisos. |
| permission_catalog_seen_codes | V200__permission_catalog_seen_codes.sql:4 | entity `PermissionCatalogSeenCode` (`users/entities/PermissionCatalogSeenCode.java:17`) | Códigos de permiso vistos por primera vez por pack. | copia | Desaparece: el catálogo es del código. |
| permission_pack_items | V164__permission_packs.sql:31 | colección de entity (`users/entities/PermissionPack.java:128`) | Permisos de un pack. | dominio | `identity`, spec posterior de permisos. |
| permission_packs | V164__permission_packs.sql:3 | entity `PermissionPack` (`users/entities/PermissionPack.java:30`) | Pack de permisos de la organización. | dominio | `identity`, spec posterior de permisos (`docs/specs/identity-entrar/spec.md`). |
| platform_settings | V122__platform_settings.sql:4 | entity `PlatformSettings` (`users/entities/PlatformSettings.java:17`) | Ajuste de plataforma: si se exige vincular Git. | configuración | No determinado; ningún plan lo nombra. Ver dudas. |
| platform_settings_audit | V122__platform_settings.sql:23 | entity `PlatformSettingsAudit` (`shared/audit/history/PlatformSettingsAudit.java:15`) | Espejo de ese ajuste. | auditoría o historial | Desaparece. |
| processed_events | V4__processed_events.sql:4 | entity `ProcessedEvent` (`shared/events/entities/ProcessedEvent.java:11`) | Eventos ya consumidos. | idempotencia | Desaparece. |
| service_client_scopes | V3_1__service_client_scopes.sql:1 | colección de entity (`auth/entities/ServiceClient.java:47`) | Alcances de cada cliente de servicio. | configuración | Desaparece. |
| service_client_token_types | V93__service_client_token_types.sql:1 | colección de entity (`auth/entities/ServiceClient.java:54`) | Tipos de token de cada cliente. | configuración | Desaparece. |
| service_clients | V3__service_clients.sql:1 | entity `ServiceClient` (`auth/entities/ServiceClient.java:29`) | Clientes de servicio con secreto. | configuración | Desaparece: tokens entre servicios. |
| service_clients_audit | V59__service_clients_audit.sql:1 | entity `ServiceClientAudit` (`shared/audit/history/ServiceClientAudit.java:17`) | Espejo de los clientes de servicio. | auditoría o historial | Desaparece. |
| staff_invitation_packs | V215__platform_account_invitation_packs.sql:3 | entity `StaffInvitationPack` (`users/entities/StaffInvitationPack.java:19`) | Packs que trae una invitación. | dominio | `identity`, spec posterior. |
| staff_invitations | V98__staff_invitations.sql:1 | entity `StaffInvitation` (`users/entities/StaffInvitation.java:21`) | Invitación de personal por correo. | dominio | `identity`, spec posterior (invitaciones). |
| staff_invitations_audit | V99__staff_invitation_audit.sql:1 | entity `StaffInvitationAudit` (`shared/audit/history/StaffInvitationAudit.java:24`) | Espejo de las invitaciones. | auditoría o historial | Desaparece. |
| support_grant_audit | V168__support_grant_audit.sql:1 | entity `SupportGrantAudit` (`users/entities/SupportGrantAudit.java:20`) | Acciones sobre un acceso de soporte. | auditoría o historial | `identity`, spec posterior. |
| support_grants | V167__support_grants.sql:1 | entity `SupportGrant` (`users/entities/SupportGrant.java:19`) | Acceso de soporte de plataforma a una organización. | dominio | `identity`, spec posterior (accesos de soporte, `PLAN.md` §10). |
| terms_acceptances | V111__terms_acceptances.sql:5 | entity `TermsAcceptance` (`users/entities/TermsAcceptance.java:24`) | Aceptación de una versión por usuario. | dominio | `identity`, términos legales. |
| terms_audit_log | V127__terms_audit_log.sql:10 | entity `TermsAuditEvent` (`users/entities/TermsAuditEvent.java:23`) | Acciones sobre los términos. | auditoría o historial | `identity`, términos legales. |
| terms_version_sections | V109__terms_version_sections.sql:5 | entity `TermsVersionSection` (`users/entities/TermsVersionSection.java:26`) | Texto de una versión por rol e idioma. | dominio | `identity`, términos legales. |
| terms_version_summaries | V110__terms_version_summaries.sql:3 | entity `TermsVersionSummary` (`users/entities/TermsVersionSummary.java:20`) | Resumen de una versión por idioma. | dominio | `identity`, términos legales. |
| terms_versions | V107__terms_versions.sql:5 | entity `TermsVersion` (`users/entities/TermsVersion.java:35`) | Versión de los términos legales. | dominio | `identity`, se decide en su spec (`PLAN.md` §10). |
| terms_versions_audit | V108__terms_versions_audit.sql:5 | listener de auditoría, sin entity (`shared/audit/AuditHibernateListener.java:186`) | Espejo de las versiones de términos. | auditoría o historial | Desaparece. |
| user_email_scope_locks | V162__organization_scoped_git_and_email_claim_lock.sql:16 | SQL en `users/services/UserEmailScopeGuard.java:37` | Candado del email por alcance al reclamar una cuenta. | técnica | Desaparece: índice único de `identity_account`. |
| user_git_provider_links | V42__user_git_provider_links.sql:1 | entity `GitProviderLink` (`users/entities/GitProviderLink.java:21`) | Vínculo del usuario con su cuenta de GitHub, GitLab o Bitbucket. | dominio | `practical` (`PLAN.md` §10). |
| user_git_provider_links_audit | V79__user_git_provider_links_audit.sql:5 | entity `GitProviderLinkAudit` (`shared/audit/history/GitProviderLinkAudit.java:23`) | Espejo de los vínculos. | auditoría o historial | Desaparece. |
| user_pack_assignments | V165__user_access_grants.sql:2 | entity `UserPackAssignment` (`users/entities/UserPackAssignment.java:20`) | Packs asignados a un usuario. | dominio | `identity`, spec posterior de permisos. |
| user_permission_grants | V165__user_access_grants.sql:15 | entity `UserPermissionGrant` (`users/entities/UserPermissionGrant.java:22`) | Permiso suelto dado o quitado a un usuario. | dominio | `identity`, spec posterior de permisos. |
| user_profile_details | V82__user_profile_details.sql:3 | entity `UserProfileDetails` (`users/entities/UserProfileDetails.java:26`) | País, ciudad, zona horaria y visibilidad del email. | dominio | `identity`, spec posterior de perfil (`docs/specs/identity-entrar/spec.md`). |
| user_profile_details_audit | V83__user_profile_details_audit.sql:3 | listener de auditoría, sin entity (`shared/audit/AuditHibernateListener.java:186`) | Espejo del perfil. | auditoría o historial | Desaparece. |
| user_recovery_code | V105__user_totp.sql:34 | entity `UserRecoveryCode` (`auth/entities/UserRecoveryCode.java:18`) | Códigos de recuperación del TOTP. | dominio | `identity`, spec posterior (TOTP). |
| user_totp | V105__user_totp.sql:7 | entity `UserTotp` (`auth/entities/UserTotp.java:23`) | Segundo factor TOTP cifrado. | dominio | `identity`, spec posterior (TOTP, `docs/specs/identity-segundo-factor/spec.md`). |
| users | V1__users.sql:1 | entity `User` (`users/entities/User.java:41`) | Cuenta: nombres, legajo, email, clave, rol, estado, GitHub, avatar, tour. | dominio | `identity`: `identity_account` (legajo a `courses_enrollment`; GitHub a `practical`). |
| users_audit | V57__users_audit.sql:1 | entity `UserAudit` (`shared/audit/history/UserAudit.java:24`) | Espejo de cada cambio de la cuenta. | auditoría o historial | Desaparece: espejo de auditoría. |
| whitelist_requests | V5__whitelist_requests.sql:1 | entity `WhitelistRequest` (`users/entities/WhitelistRequest.java:22`) | Pedido de alta de un correo en la lista. | dominio | `identity`, spec posterior. |
| whitelist_requests_audit | V60__whitelist_requests_audit.sql:1 | entity `WhitelistRequestAudit` (`shared/audit/history/WhitelistRequestAudit.java:23`) | Espejo de los pedidos. | auditoría o historial | Desaparece. |

### llm-service (212 tablas)

Base: PostgreSQL (esquema `llm`). Migraciones en `services/llm-service/app/src/main/resources/db/migration/`; código en `services/llm-service/app/src/main/java/ar/edu/utn/frc/tup/piv/llm/`.


Agrupadas por área. La clase va por tabla; el destino es el del área salvo que la fila diga otro.

#### 1. Pasarela, consumo y topes (13 tablas)

Registro de cada llamada al modelo, precios, fondos y topes de gasto por función, cohorte y alumno. Destino del área: `ai`: se funde en `ai_usage`, `ai_quota_counter` y `ai_org_settings` (`docs/specs/ai/plan.md`, Datos).

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| ai_call_log | V82__ai_call_log_and_model_price.sql:20 | SQL en `adapter/out/persistence/AiCallLogRepository.java:34` | Cada llamada lógica a un modelo (función, proveedor, modelo, cohorte, usuario, costo). | dominio | `ai`: `ai_usage`. |
| ai_model_price | V82__ai_call_log_and_model_price.sql:7 | SQL en `adapter/out/persistence/AiConsumptionRepository.java:102` | Precio por mil tokens de cada modelo, con vigencia. | configuración | `ai`: configuración de la instalación (`docs/specs/ai/spec.md:101`). |
| ai_provider_funds | V88__ai_provider_funds.sql:7 | SQL en `adapter/out/persistence/AiProviderFundsRepository.java:48` | Fondos cargados por proveedor. | dominio | `ai`, spec siguiente `ai-proveedores`. |
| course_ai_budget | V91__course_ai_budget_and_student_allocation.sql:7 | SQL en `adapter/out/persistence/CourseBudgetRepository.java:63` | Presupuesto en dólares de la cohorte, con versión. | configuración | `ai`: `ai_org_settings` (el tope por cohorte no está en el plan; ver dudas). |
| course_fallback_spend | V260__function_availability_policy.sql:96 | SQL en `adapter/out/persistence/FallbackSpendRepository.java:17` | Gasto del modelo de respaldo por cohorte y período. | dominio | `ai`, spec siguiente `ai-proveedores`. |
| course_practical_grader_budget | V289__course_practical_grader_budget.sql:2 | SQL en `adapter/out/persistence/inference/JdbcInferenceBudget.java:92` | Tope del corrector práctico por cohorte. | configuración | `ai`, spec siguiente `ai-evaluacion-practicos`. |
| gateway_budget_policies | V105__deferred_evaluation_resilience.sql:109 | SQL en `adapter/out/persistence/GatewayBudgetRepository.java:235` | Tope de llamadas y tokens por función y período. | configuración | `ai`: `ai_org_settings`. |
| gateway_budget_reservations | V105__deferred_evaluation_resilience.sql:127 | SQL en `adapter/out/persistence/GatewayBudgetRepository.java:155` | Reserva de presupuesto por llamada en curso. | dominio | `ai`: `ai_quota_counter` (columnas `reserved_*`). |
| inference_budget_reservations | V177__practical_grader_budget.sql:10 | SQL en `adapter/out/persistence/inference/JdbcInferenceOperationRepository.java:223` | Reserva de presupuesto pedida por otro servicio para una inferencia. | saga | Desaparece: reserva entre servicios; queda `ai_quota_counter`. |
| inference_operations | V176__practical_inference_operations.sql:6 | SQL en `adapter/out/persistence/AiHoldAdapter.java:55` | Operación de inferencia pedida por otro servicio, con hash del pedido. | idempotencia | Desaparece: idempotencia entre servicios. |
| llm_usage_records | V17__llm_provider_credentials_and_global_evaluator.sql:26 | SQL en `adapter/out/persistence/ProviderCredentialRepository.java:635` | Tokens usados por despliegue de modelo. | dominio | `ai`: se funde con `ai_usage`. |
| model_invocation_evidence | V113__model_invocation_evidence.sql:2 | SQL en `adapter/out/persistence/ModelInvocationEvidenceRepository.java:25` | Evidencia de cada invocación usada en una evaluación. | auditoría o historial | `ai`: se funde con `ai_usage` (sin texto); el resto, `ai-auditoria`. |
| student_ai_allocation | V91__course_ai_budget_and_student_allocation.sql:18 | SQL en `adapter/out/persistence/AiConsumptionRepository.java:464` | Asignación de presupuesto por alumno. | configuración | `ai`: `ai_org_settings.user_daily_*`. |

#### 2. Economía de créditos de IA (18 tablas)

Libro propio de créditos en dólares: cohortes, fuentes de fondos, lotes, asientos, órdenes del mercado y su liquidación contra el proveedor. Destino del área: `ai`, créditos de IA del mercado (`docs/specs/ai/spec.md`, n.º 10). Ver dudas: es un segundo libro contable junto a `economy`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| credential_economic_availability | V167__credential_economic_availability.sql:2 | SQL en `adapter/out/persistence/economy/credits/JdbcFundingApprovals.java:84` | Credencial suspendida o disponible por cuota económica del proveedor. | dominio | `ai`, spec siguiente `ai-proveedores`. |
| credit_commands | V201__credit_economy_provenance.sql:79 | SQL en `adapter/out/persistence/economy/credits/CreditCommandJournal.java:52` | Comandos de crédito recibidos de otros servicios. | idempotencia | Desaparece: comandos entre servicios. |
| credit_economy_cohorts | V201__credit_economy_provenance.sql:2 | SQL en `adapter/out/persistence/CourseBudgetRepository.java:75` | Modo de la economía de créditos de cada cohorte. | dominio | el del área |
| credit_funding_policies | V201__credit_economy_provenance.sql:33 | SQL en `adapter/out/persistence/economy/credits/CreditFundingPolicies.java:23` | Políticas de financiamiento por organización o sujeto. | configuración | el del área |
| credit_funding_sources | V201__credit_economy_provenance.sql:50 | SQL en `adapter/out/persistence/CourseBudgetRepository.java:76` | Fuentes de fondos de una cohorte. | dominio | el del área |
| credit_lots | V201__credit_economy_provenance.sql:135 | SQL en `adapter/out/persistence/economy/credits/CreditAllocationJournal.java:115` | Lotes de crédito asignados a alumnos. | dominio | el del área |
| credit_market_caps | V201__credit_economy_provenance.sql:99 | SQL en `adapter/out/persistence/economy/credits/CreditMarketLifecycle.java:33` | Tope de créditos autorizado para una oferta del mercado. | dominio | el del área |
| credit_market_order_dispositions | V244__credit_market_order_dispositions.sql:5 | SQL en `adapter/out/persistence/economy/credits/CreditMarketDispositions.java:43` | Destino final de una orden de créditos (entrega, reserva). | saga | Desaparece: saga. |
| credit_market_orders | V201__credit_economy_provenance.sql:114 | SQL en `adapter/out/persistence/economy/credits/CreditMarketDispositions.java:43` | Orden de créditos llegada del mercado. | saga | Desaparece como saga; la compra pasa a una transacción con `market`. |
| credit_postings | V201__credit_economy_provenance.sql:182 | SQL en `adapter/out/persistence/economy/credits/CreditBackingSubstitution.java:110` | Asientos de crédito por lote. | dominio | el del área |
| gateway_economic_accounts | V146__gateway_economic_ledger_and_physical_attempts.sql:3 | SQL en `adapter/out/persistence/credits/CourseCreditHistoryReader.java:59` | Cuenta económica de la pasarela por cohorte o alumno. | dominio | el del área |
| gateway_economic_attempt_balances | V165__gateway_provider_cost_settlement.sql:44 | SQL en `adapter/out/persistence/credits/CreditHistorySql.java:38` | Reservado y retenido por intento. | dominio | el del área |
| gateway_economic_entries | V165__gateway_provider_cost_settlement.sql:51 | SQL en `adapter/out/persistence/credits/CreditHistorySql.java:18` | Asientos en dólares por intento. | dominio | el del área |
| gateway_economic_events | V146__gateway_economic_ledger_and_physical_attempts.sql:96 | SQL en `adapter/out/persistence/credits/CreditHistorySql.java:77` | Eventos económicos por intento de llamada. | dominio | el del área |
| gateway_economic_exposure_resolutions | V234__gateway_exposure_resolutions.sql:13 | SQL en `adapter/out/persistence/economy/ProviderCostExposureResolutions.java:46` | Resolución del costo de proveedor no conciliado. | saga | Desaparece: conciliación. |
| gateway_economic_initializations | V165__gateway_provider_cost_settlement.sql:65 | SQL en `adapter/out/persistence/credits/CreditSummarySql.java:14` | Saldo inicial de una cuenta económica. | dominio | el del área |
| gateway_economic_operations | V146__gateway_economic_ledger_and_physical_attempts.sql:17 | SQL en `adapter/out/persistence/credits/CourseCreditHistoryReader.java:63` | Operación económica con clave de idempotencia. | idempotencia | Desaparece: idempotencia entre servicios. |
| gateway_economic_requests | V165__gateway_provider_cost_settlement.sql:13 | SQL en `adapter/out/persistence/credits/CreditHistorySql.java:39` | Pedido económico con clave e huella. | idempotencia | Desaparece. |

#### 3. Proveedores, modelos y respaldo (18 tablas)

Credenciales de proveedores, adaptadores, despliegues de modelos, modelo por función y cadena de respaldo, con políticas por organización y cohorte. Destino del área: `ai`, spec siguiente `ai-proveedores` (hoy: configuración de la instalación).

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| course_evaluator_change_notices | V219__course_evaluator_change_notices.sql:5 | SQL en `adapter/out/persistence/CourseEvaluatorNoticeRepository.java:28` | Aviso al docente de cambio del evaluador. | dominio | el del área |
| course_function_model_backups | V139__course_function_model_overrides.sql:19 | SQL en `adapter/out/persistence/CourseModelAssignmentRepository.java:45` | Respaldo por función para una cohorte. | configuración | el del área |
| course_function_model_config | V139__course_function_model_overrides.sql:5 | SQL en `adapter/out/persistence/CourseEvaluatorNoticeRepository.java:19` | Modelo por función para una cohorte. | configuración | el del área |
| course_function_policy | V266__course_function_policy.sql:2 | SQL en `adapter/out/persistence/CourseFunctionPolicyRepository.java:32` | Política por función para una cohorte. | configuración | el del área |
| evaluator_availability_snapshots | V111__periodic_calibration_verifications.sql:98 | SQL en `adapter/out/persistence/JdbcDeploymentVerificationPort.java:40` | Foto de disponibilidad por despliegue. | técnica | el del área |
| evaluator_incidents | V63__evaluator_incidents_and_deferred_evaluations.sql:5 | SQL en `adapter/out/persistence/EvaluatorIncidentRepository.java:43` | Incidente de un evaluador (despliegue caído). | dominio | el del área |
| function_availability_policy | V260__function_availability_policy.sql:10 | SQL en `adapter/out/persistence/FunctionModeRepository.java:33` | Modo de cada función por organización. | configuración | el del área |
| function_availability_policy_history | V260__function_availability_policy.sql:63 | SQL en `adapter/out/persistence/FunctionPolicyHistoryRepository.java:46` | Historial de esa política. | auditoría o historial | el del área |
| function_fallback_deployments | V99__skills_catalog_and_resilience.sql:31 | SQL en `adapter/out/persistence/FunctionFallbackRepository.java:52` | Cadena de respaldo por función. | configuración | el del área |
| function_mode | V250__function_mode.sql:1 | nadie | Modo por función y organización; reemplazada por la anterior. | sin uso | Desaparece: sin lector. |
| function_model_backups | V62__function_model_backups.sql:1 | SQL en `adapter/out/persistence/FunctionModelCandidateRepository.java:82` | Modelos de respaldo por función. | configuración | el del área |
| function_model_config | V23__ai_gateway_and_tutor.sql:5 | SQL en `adapter/out/persistence/CourseEvaluatorNoticeRepository.java:57` | Modelo por función. | configuración | el del área |
| model_adapters | V2__golden_set_calibration_domain.sql:111 | SQL en `adapter/out/persistence/CalibrationReproducibilityRepository.java:43` | Adaptadores de proveedor. | configuración | el del área |
| model_deployment_fingerprint_observations | V136__live_provider_fingerprint_observations.sql:1 | SQL en `adapter/out/persistence/JdbcDeploymentVerificationPort.java:39` | Última huella informada por cada despliegue. | técnica | Desaparece. |
| model_deployments | V2__golden_set_calibration_domain.sql:117 | SQL en `adapter/out/persistence/ByokModelRepository.java:46` | Despliegues de modelo con capacidades. | configuración | el del área |
| practical_grader_allowed_model | V288__practical_grader_allowed_models.sql:2 | SQL en `adapter/out/persistence/JdbcPracticalGraderAllowedModels.java:26` | Modelos permitidos para el corrector práctico. | configuración | el del área |
| provider_credentials | V17__llm_provider_credentials_and_global_evaluator.sql:5 | SQL en `adapter/out/persistence/AiCallLogRepository.java:28` | Credenciales de proveedores con el secreto cifrado. | dominio | Desaparece: las claves no se guardan en la base (`docs/specs/ai/spec.md`). |
| provider_switch_audit | V99__skills_catalog_and_resilience.sql:40 | SQL en `adapter/out/persistence/FunctionFallbackRepository.java:110` | Cambios automáticos de proveedor. | auditoría o historial | el del área |

#### 4. Claves propias (BYOK) (12 tablas)

Claves de proveedor de docentes y alumnos, modelos habilitados y su activación por cohorte. Destino del área: `ai`, spec siguiente `ai-claves-propias`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| assistant_turn_credential | V249__student_assistant_keys.sql:64 | SQL en `adapter/out/persistence/AssistantTurnCredentialRepository.java:18` | Credencial usada en cada turno del asistente. | dominio | el del área |
| byok_catalog_only_skipped | V334__byok_catalog_only.sql:203 | nadie | Lo que la migración V334 no pudo mudar al catálogo. | sin uso | Desaparece: registro de una migración. |
| byok_enabled_model | V252__byok_models_per_function.sql:2 | SQL en `adapter/out/persistence/ByokModelRepository.java:48` | Modelos habilitados por despliegue. | configuración | el del área |
| byok_provider | V302__byok_catalog_without_credential.sql:2 | SQL en `adapter/out/persistence/ByokModelRepository.java:47` | Proveedor propio de la organización o cohorte. | dominio | el del área |
| course_student_key_model | V249__student_assistant_keys.sql:51 | SQL en `adapter/out/persistence/ByokModelRepository.java:191` | Modelo permitido por cohorte para claves de alumnos. | configuración | el del área |
| course_student_key_policy | V249__student_assistant_keys.sql:38 | SQL en `adapter/out/persistence/CourseStudentKeyPolicyRepository.java:73` | Política de claves de alumnos por cohorte. | configuración | el del área |
| personal_key_activation_events | V261__personal_key_activation_soft_delete.sql:96 | SQL en `adapter/out/persistence/PersonalKeyActivationRepository.java:230` | Historial de activaciones. | auditoría o historial | el del área |
| personal_key_course_activation | V175__personal_key_course_activation.sql:8 | SQL en `adapter/out/persistence/CourseAiFunctionsReadRepository.java:30` | Clave personal activada en una cohorte. | dominio | el del área |
| student_assistant_key | V249__student_assistant_keys.sql:19 | SQL en `adapter/out/persistence/StudentAssistantKeyRepository.java:42` | Clave propia del alumno. | dominio | el del área |
| student_key_action_count | V253__student_key_hardening.sql:31 | SQL en `adapter/out/persistence/StudentAssistantKeyRepository.java:278` | Conteo de acciones sobre claves por ventana. | técnica | el del área |
| student_key_provider_setting | V295__student_key_switches_and_no_tutor.sql:15 | SQL en `adapter/out/persistence/StudentKeySettingsRepository.java:65` | Proveedores habilitados para claves de alumnos. | configuración | el del área |
| student_key_settings | V295__student_key_switches_and_no_tutor.sql:3 | SQL en `adapter/out/persistence/StudentKeySettingsRepository.java:27` | Si la organización permite claves de alumnos. | configuración | el del área |

#### 5. Tutor y asistente del intento (6 tablas)

Conversaciones del tutor con el alumno y los pasos del asistente de código. Destino del área: `ai`: `ai_tutor_message` y `ai_usage`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| assistant_step | V225__assistant_steps.sql:30 | SQL en `adapter/out/persistence/assistant/JdbcAssistantRegistry.java:52` | Paso de un turno con clave de idempotencia. | dominio | `ai`: se funde con `ai_usage`. |
| assistant_tool_call | V225__assistant_steps.sql:55 | SQL en `adapter/out/persistence/assistant/JdbcAssistantRegistry.java:136` | Llamada a herramienta en un paso. | dominio | `ai`: se funde con `ai_usage`. |
| assistant_turn | V225__assistant_steps.sql:19 | SQL en `adapter/out/persistence/assistant/JdbcAssistantRegistry.java:53` | Turno del asistente en un intento. | dominio | `ai`: se funde con `ai_usage`. |
| assistant_usage_daily | V225__assistant_steps.sql:10 | nadie | Pasos por alumno y día. | sin uso | Desaparece: sin lector; el conteo es `ai_quota_counter`. |
| conversations | V28__tutor_conversations_and_rag.sql:7 | SQL en `adapter/out/persistence/ConversationRepository.java:49` | Conversación del tutor por alumno y desafío. | dominio | `ai`: se funde con `ai_tutor_message` (por intento). |
| messages | V28__tutor_conversations_and_rag.sql:19 | SQL en `adapter/out/persistence/MessageRepository.java:51` | Mensajes de una conversación del tutor. | dominio | `ai`: `ai_tutor_message`. |

#### 6. Agente mencionable y chat con el agente (5 tablas)

Menciones al agente en el chat y la comunidad, y el chat del alumno con el agente. Destino del área: `ai`, spec siguiente `ai-agente`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| agent_chat_conversations | V272__agent_chat_conversations.sql:6 | SQL en `adapter/out/persistence/JdbcAgentChatConversations.java:24` | Conversación del alumno con el agente. | dominio | el del área |
| agent_chat_interaction_usage | V294__agent_chat_interaction_usage.sql:11 | SQL en `adapter/out/persistence/notebook/JdbcInteractionUsage.java:38` | Conteo de interacciones por período. | técnica | el del área |
| agent_chat_messages | V212__agent_chat_messages.sql:6 | SQL en `adapter/out/persistence/JdbcAgentChat.java:30` | Mensajes con el agente, con citas. | dominio | el del área |
| agent_mentions | V65__agent_mentions.sql:6 | SQL en `adapter/out/persistence/JdbcAgentMentionLog.java:22` | Mención al agente con su resultado. | dominio | el del área |
| course_agent_settings | V64__course_agent_settings.sql:5 | SQL en `adapter/out/persistence/CourseAgentSettingsRepository.java:40` | Si el agente está prendido en la cohorte. | configuración | el del área |

#### 7. Cuaderno del alumno (16 tablas)

Fuentes propias del alumno (archivos, notas, enlaces) con fragmentos, etiquetas, resúmenes y PDF, y el tutor sobre ellas. Destino del área: Sin spec. Ver Parte 3.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| notebook_conversation_sources | V281__notebook_conversation_sources.sql:8 | SQL en `adapter/out/persistence/JdbcAgentChatConversations.java:99` | Fuentes usadas en una conversación. | dominio | el del área |
| notebook_course_settings | V293__notebook_course_settings.sql:6 | SQL en `adapter/out/persistence/notebook/JdbcNotebookCourseSettings.java:49` | Límites del cuaderno por cohorte. | configuración | el del área |
| notebook_key_preference | V328__notebook_key_preference.sql:6 | SQL en `adapter/out/persistence/notebook/JdbcNotebookKeyPreference.java:24` | Qué clave usa el alumno en el cuaderno. | configuración | el del área |
| notebook_labels | V271__notebook_sources.sql:65 | SQL en `adapter/out/persistence/notebook/JdbcNotebookLabels.java:44` | Etiquetas del alumno. | dominio | el del área |
| notebook_model_preference | V333__notebook_model_preference.sql:4 | SQL en `adapter/out/persistence/notebook/JdbcNotebookModelPreference.java:23` | Qué modelo usa el alumno en el cuaderno. | configuración | el del área |
| notebook_note_texts | V273__notebook_notes.sql:12 | SQL en `adapter/out/persistence/notebook/JdbcNotebookIngestionQueue.java:62` | Texto de una nota. | dominio | el del área |
| notebook_pdf_jobs | V331__notebook_summary_plans_and_pdf.sql:26 | SQL en `adapter/out/persistence/notebook/JdbcNotebookPdfJobs.java:63` | Trabajo de generación de PDF. | técnica | el del área |
| notebook_platform_settings | V303__notebook_platform_settings.sql:7 | SQL en `adapter/out/persistence/notebook/JdbcNotebookInstitutionSettings.java:48` | Si la organización habilita el cuaderno. | configuración | el del área |
| notebook_source_chunks | V271__notebook_sources.sql:40 | SQL en `adapter/out/persistence/notebook/JdbcNotebookChunkSearch.java:58` | Fragmentos de una fuente. | dominio | el del área |
| notebook_source_files | V331__notebook_summary_plans_and_pdf.sql:60 | SQL en `adapter/out/persistence/notebook/JdbcNotebookPdfJobs.java:131` | Archivo de una fuente con páginas. | dominio | el del área |
| notebook_source_labels | V271__notebook_sources.sql:77 | SQL en `adapter/out/persistence/notebook/JdbcNotebookLabels.java:112` | Etiquetas de cada fuente. | dominio | el del área |
| notebook_source_uploads | V271__notebook_sources.sql:60 | SQL en `adapter/out/persistence/notebook/JdbcNotebookIngestionQueue.java:66` | Bytes subidos de una fuente. | dominio | el del área |
| notebook_sources | V271__notebook_sources.sql:6 | SQL en `adapter/out/persistence/notebook/JdbcNotebookChunkSearch.java:58` | Fuente del alumno. | dominio | el del área |
| notebook_summary_plans | V331__notebook_summary_plans_and_pdf.sql:12 | SQL en `adapter/out/persistence/notebook/JdbcNotebookSources.java:174` | Plan de resumen de un mensaje. | dominio | el del área |
| notebook_turns | V282__notebook_turns.sql:7 | SQL en `adapter/out/persistence/notebook/JdbcNotebookSources.java:170` | Turnos del cuaderno con clave de pedido. | dominio | el del área |
| notebook_tutor_profiles | V279__notebook_tutor_profiles.sql:6 | SQL en `adapter/out/persistence/notebook/JdbcNotebookSources.java:166` | Perfil del tutor del cuaderno. | dominio | el del área |

#### 8. Material de la cohorte (RAG) (14 tablas)

Documentos del material de la cohorte, páginas, fragmentos con embeddings, ingesta, calidad y pruebas de recuperación. Destino del área: `ai`, spec siguiente `ai-rag`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| rag_benchmark_case_results | V77__rag_benchmark_tables.sql:51 | SQL en `adapter/out/persistence/RagBenchmarkRepository.java:129` | Resultado por caso. | dominio | el del área |
| rag_benchmark_cases | V77__rag_benchmark_tables.sql:5 | SQL en `adapter/out/persistence/RagBenchmarkRepository.java:62` | Casos de prueba de recuperación. | dominio | el del área |
| rag_benchmark_runs | V77__rag_benchmark_tables.sql:34 | SQL en `adapter/out/persistence/RagBenchmarkRepository.java:107` | Corridas de esas pruebas. | dominio | el del área |
| rag_chunks | V28__tutor_conversations_and_rag.sql:47 | SQL en `adapter/out/persistence/CourseAiFunctionsReadRepository.java:46` | Fragmento con embedding. | dominio | el del área |
| rag_documents | V28__tutor_conversations_and_rag.sql:30 | SQL en `adapter/out/persistence/CourseAiFunctionsReadRepository.java:47` | Documento del material. | dominio | el del área |
| rag_ingestion_jobs | V59__rag_link_video_materials.sql:27 | SQL en `adapter/out/persistence/RagIngestionJobRepository.java:139` | Trabajo de ingesta de material. | técnica | el del área |
| rag_material_documents | V158__rag_material_documents_link.sql:10 | SQL en `adapter/out/persistence/MaterialSectionRepository.java:41` | Documento ligado a un contenido de `course`. | dominio | el del área |
| rag_material_retirements | V190__rag_material_retirement_evidence.sql:2 | SQL en `adapter/out/persistence/RagIngestionJobRepository.java:588` | Contenido retirado en `course`. | copia | Desaparece: se pregunta a `courses`. |
| rag_material_sections | V180__rag_material_sections.sql:7 | SQL en `adapter/out/persistence/MaterialSectionRepository.java:21` | Sección de `course` de cada contenido. | copia | Desaparece: se pregunta a `courses`. |
| rag_pages | V69__rag_visual_ingestion.sql:7 | SQL en `adapter/out/persistence/RagPageRepository.java:54` | Página de un documento. | dominio | el del área |
| rag_quality_reports | V70__rag_ingestion_quality_reports.sql:3 | SQL en `adapter/out/persistence/RagQualityReportRepository.java:28` | Reporte de calidad de la ingesta. | dominio | el del área |
| rag_section_availability | V292__rag_section_availability.sql:7 | SQL en `adapter/out/persistence/MaterialSectionRepository.java:145` | Disponibilidad de cada sección, copiada. | copia | Desaparece: se pregunta a `courses`. |
| rag_support_settings | V56__rag_support_settings.sql:5 | SQL en `adapter/out/persistence/RagSupportSettingsRepository.java:21` | Puntaje mínimo y cantidad de fragmentos. | configuración | el del área |
| rag_version_transitions | V76__rag_version_transitions.sql:6 | SQL en `adapter/out/persistence/JdbcRagVersionAuditLog.java:28` | Cambios de versión de un documento. | auditoría o historial | el del área |

#### 9. Manuales y chat de ayuda (7 tablas)

Manuales por audiencia en fragmentos e imágenes, rutas de cada funcionalidad y el chat de ayuda. Destino del área: `ai`, sin spec nombrada (`docs/specs/chat/spec.md`: "el de ayuda (`ai`)"). Ver Parte 3.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| help_chat_messages | V220__help_manuals_and_chat.sql:75 | SQL en `adapter/out/persistence/help/JdbcHelpChatMessageRepository.java:43` | Mensajes del chat de ayuda. | dominio | el del área |
| help_chat_sessions | V220__help_manuals_and_chat.sql:58 | SQL en `adapter/out/persistence/help/JdbcHelpChatSessionRepository.java:49` | Sesión del chat de ayuda. | dominio | el del área |
| help_feature_routes | V256__help_feature_routes.sql:3 | SQL en `adapter/out/persistence/help/JdbcHelpFeatureRouteRepository.java:29` | Ruta del front de cada funcionalidad. | configuración | el del área |
| help_manual_chunks | V220__help_manuals_and_chat.sql:37 | SQL en `adapter/out/persistence/help/JdbcHelpManualChunkRepository.java:75` | Fragmentos del manual. | dominio | el del área |
| help_manual_images | V258__help_manual_markdown_images.sql:9 | SQL en `adapter/out/persistence/help/JdbcHelpStepImageRepository.java:38` | Imágenes del manual. | dominio | el del área |
| help_manual_step_details | V258__help_manual_markdown_images.sql:21 | SQL en `adapter/out/persistence/help/JdbcHelpStepImageRepository.java:49` | Pasos con imagen de cada funcionalidad. | dominio | el del área |
| help_manuals | V220__help_manuals_and_chat.sql:4 | SQL en `adapter/out/persistence/help/JdbcHelpManualChunkRepository.java:31` | Manual por audiencia y versión. | dominio | el del área |

#### 10. Calibración, golden set y rúbricas (46 tablas)

Rúbricas versionadas, golden sets, corridas de calibración, verificaciones periódicas y deriva. Destino del área: `ai`, spec siguiente `ai-calibracion`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| active_calibrations | V2__golden_set_calibration_domain.sql:162 | SQL en `adapter/out/persistence/CalibrationExpirationAdapter.java:30` | Calibración activa por cohorte. | dominio | el del área |
| calibration_base_guides | V327__evaluator_base_guide.sql:33 | SQL en `adapter/out/persistence/BaseGuideRepository.java:85` | Guía base con que se certificó una corrida. | dominio | el del área |
| calibration_case_results | V2__golden_set_calibration_domain.sql:149 | SQL en `adapter/out/persistence/CalibrationCaseResultRepository.java:60` | Resultado por caso. | dominio | el del área |
| calibration_copilot_sessions | V315__calibration_copilot_sessions.sql:9 | SQL en `adapter/out/persistence/JdbcCopilotSessionStore.java:72` | Sesión del copiloto de calibración. | dominio | el del área |
| calibration_copilot_turns | V315__calibration_copilot_sessions.sql:37 | SQL en `adapter/out/persistence/JdbcCopilotSessionStore.java:117` | Turnos del copiloto. | dominio | el del área |
| calibration_course_baselines | V103__hierarchical_calibration.sql:3 | SQL en `adapter/out/persistence/CalibrationHierarchyRepository.java:46` | Línea base de la cohorte. | dominio | el del área |
| calibration_draft_resources | V112__calibration_drafts_authorization_audit_and_limits.sql:61 | SQL en `adapter/out/persistence/CalibrationDraftRepository.java:121` | Recursos del borrador. | dominio | el del área |
| calibration_draft_skills | V112__calibration_drafts_authorization_audit_and_limits.sql:51 | SQL en `adapter/out/persistence/CalibrationDraftRepository.java:125` | Habilidades del borrador. | dominio | el del área |
| calibration_drafts | V112__calibration_drafts_authorization_audit_and_limits.sql:28 | SQL en `adapter/out/persistence/CalibrationDraftRepository.java:28` | Borrador de calibración de un desafío. | dominio | el del área |
| calibration_drift_state | V323__calibration_drift_state.sql:8 | SQL en `adapter/out/persistence/CalibrationDriftRepository.java:31` | Si ya se avisó la deriva de una corrida. | dominio | el del área |
| calibration_effect_baselines | V324__calibration_effect_baselines.sql:11 | SQL en `adapter/out/persistence/CalibrationEffectRepository.java:50` | Notas del evaluador sin el paquete docente. | dominio | el del área |
| calibration_policies | V103__hierarchical_calibration.sql:11 | SQL en `adapter/out/persistence/CalibrationLimitPolicyRepository.java:34` | Límites de una calibración por cohorte. | configuración | el del área |
| calibration_required_resource_activity | V102__calibration_required_resource_registry.sql:22 | SQL en `adapter/out/persistence/RequiredResourceRepository.java:73` | Actividad de origen de esos recursos. | copia | el del área |
| calibration_required_resource_sync_batches | V102__calibration_required_resource_registry.sql:39 | SQL en `adapter/out/persistence/RequiredResourceRepository.java:86` | Lotes de sincronización de recursos. | estado de Kafka | Desaparece: sincronización entre servicios. |
| calibration_required_resources | V102__calibration_required_resource_registry.sql:1 | SQL en `adapter/out/persistence/CourseChallengeCalibrationAdapter.java:21` | Cohortes y desafíos que requieren calibración, registrados por eventos de origen. | copia | el del área |
| calibration_run_artifacts | V5__calibration_reproducibility_artifacts.sql:1 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:957` | Artefactos para reproducir una corrida. | auditoría o historial | el del área |
| calibration_runs | V2__golden_set_calibration_domain.sql:128 | SQL en `adapter/out/persistence/CalibratedRubricAdapter.java:61` | Corrida de calibración. | dominio | el del área |
| calibration_skill_snapshots | V100__versioned_skill_artifacts_usage_and_favorites.sql:61 | SQL en `adapter/out/persistence/CalibrationScoreCorrectionRepository.java:116` | Habilidades usadas en una corrida. | dominio | el del área |
| calibration_subcriterion_metrics | V103__hierarchical_calibration.sql:20 | SQL en `adapter/out/persistence/CalibrationMetricsRepository.java:41` | Métricas por subcriterio. | dominio | el del área |
| calibration_teacher_rule_sets | V321__teacher_evaluator_rules.sql:55 | SQL en `adapter/out/persistence/CalibrationScoreCorrectionRepository.java:125` | Reglas docentes usadas en una corrida. | dominio | el del área |
| calibration_verification_audit | V111__periodic_calibration_verifications.sql:78 | SQL en `adapter/out/persistence/JdbcVerificationRepository.java:189` | Auditoría de verificaciones. | auditoría o historial | el del área |
| calibration_verification_results | V111__periodic_calibration_verifications.sql:48 | SQL en `adapter/out/persistence/JdbcVerificationRepository.java:158` | Resultado de una verificación. | dominio | el del área |
| calibration_verification_windows | V111__periodic_calibration_verifications.sql:16 | SQL en `adapter/out/persistence/JdbcVerificationRepository.java:80` | Ventana de verificación periódica. | dominio | el del área |
| challenge_calibration_assignments | V2__golden_set_calibration_domain.sql:168 | SQL en `adapter/out/persistence/ChallengeCalibrationAssignmentRepository.java:50` | Calibración asignada a un desafío. | dominio | el del área |
| challenge_subcalibration_runs | V103__hierarchical_calibration.sql:17 | SQL en `adapter/out/persistence/CalibrationExpirationAdapter.java:93` | Subcorridas por desafío. | dominio | el del área |
| course_calibration_profiles | V27__calibration_expiration_and_time_limits.sql:7 | nadie | Vencimiento de calibración por cohorte. | sin uso | Desaparece: sin lector. |
| evaluation_presets | V43__evaluation_presets.sql:5 | nadie | Presets de evaluación con rúbrica. | sin uso | Desaparece: sin lector. |
| evaluation_profile_snapshots | V105__deferred_evaluation_resilience.sql:5 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:105` | Foto del perfil de evaluación por hash. | dominio | el del área |
| golden_set_cases | V2__golden_set_calibration_domain.sql:72 | SQL en `adapter/out/persistence/CalibrationMetricsRepository.java:86` | Caso de un golden set. | dominio | el del área |
| golden_set_entries | V1__schema_and_rubric.sql:60 | nadie | Casos de ese golden set viejo. | sin uso | Desaparece: sin lector. |
| golden_set_families | V2__golden_set_calibration_domain.sql:45 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:152` | Familia de golden sets. | dominio | el del área |
| golden_set_update_proposals | V3__golden_set_update_proposals.sql:3 | SQL en `adapter/out/persistence/GoldenSetUpdateProposalRepository.java:31` | Propuesta de actualizar un golden set. | dominio | el del área |
| golden_set_versions | V2__golden_set_calibration_domain.sql:57 | SQL en `adapter/out/persistence/CalibrationExpirationAdapter.java:45` | Versión de un golden set. | dominio | el del área |
| golden_sets | V1__schema_and_rubric.sql:48 | nadie | Golden set de la primera versión. | sin uso | Desaparece: sin lector. |
| import_batches | V2__golden_set_calibration_domain.sql:88 | SQL en `adapter/out/persistence/GoldenSetImportRepository.java:38` | Importación de casos al golden set. | dominio | el del área |
| import_rows | V2__golden_set_calibration_domain.sql:101 | SQL en `adapter/out/persistence/GoldenSetImportRepository.java:56` | Filas de una importación. | dominio | el del área |
| institutional_calibration_profiles | V19__par14_real_calibration_stages.sql:12 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:640` | Perfil institucional de calibración. | configuración | el del área |
| legacy_v1_migration_inventory | V7__archive_legacy_v1_and_quarantine_convertible_cases.sql:10 | nadie | Inventario de la migración del esquema v1. | sin uso | Desaparece: registro de una migración. |
| rubric_custom_dimensions | V40__custom_n_dimensions_rubric.sql:42 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:753` | Dimensiones agregadas por el docente. | dominio | el del área |
| rubric_dimension_v2 | V2__golden_set_calibration_domain.sql:34 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:776` | Dimensión de una versión. | dominio | el del área |
| rubric_dimensions | V1__schema_and_rubric.sql:13 | nadie | Dimensiones de esa rúbrica vieja. | sin uso | Desaparece: sin lector. |
| rubric_families | V2__golden_set_calibration_domain.sql:7 | SQL en `adapter/out/persistence/CalibrationRunRepository.java:150` | Familia de rúbricas. | dominio | el del área |
| rubric_version_v2 | V2__golden_set_calibration_domain.sql:19 | SQL en `adapter/out/persistence/CalibrationExpirationAdapter.java:31` | Versión de una rúbrica. | dominio | el del área |
| rubric_versions | V1__schema_and_rubric.sql:3 | nadie | Rúbrica de la primera versión del esquema. | sin uso | Desaparece: sin lector (reemplazada por `rubric_version_v2`). |
| shadow_case_results | V37__shadow_evaluation.sql:32 | SQL en `shadow/infrastructure/JdbcShadowRunStore.java:166` | Resultado por caso de la corrida en sombra. | dominio | el del área |
| shadow_runs | V37__shadow_evaluation.sql:7 | SQL en `shadow/infrastructure/JdbcShadowRunStore.java:78` | Corrida en sombra de una rúbrica candidata. | dominio | el del área |

#### 11. Habilidades del evaluador y reglas docentes (18 tablas)

Catálogo versionado de habilidades del evaluador, su uso, favoritos, etiquetas, reemplazos y la memoria de reglas del docente. Destino del área: `ai`, specs siguientes `ai-calibracion` y `ai-evaluacion-practicos`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| evaluator_base_guide_versions | V327__evaluator_base_guide.sql:8 | SQL en `adapter/out/persistence/BaseGuideRepository.java:41` | Versiones de la guía base del evaluador. | dominio | el del área |
| evaluator_skill_artifacts | V100__versioned_skill_artifacts_usage_and_favorites.sql:5 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:77` | Artefacto de una habilidad. | dominio | el del área |
| evaluator_skill_attachments | V100__versioned_skill_artifacts_usage_and_favorites.sql:38 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:92` | Habilidad adjunta a una cohorte o desafío. | dominio | el del área |
| evaluator_skill_catalog_courses | V101__skills_catalog_clones_tags_and_authorization.sql:4 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:621` | Cohortes donde se publica una habilidad. | dominio | el del área |
| evaluator_skill_catalog_tags | V101__skills_catalog_clones_tags_and_authorization.sql:14 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:158` | Etiquetas del catálogo. | dominio | el del área |
| evaluator_skill_clone_audits | V101__skills_catalog_clones_tags_and_authorization.sql:28 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:629` | Clonaciones de habilidades. | auditoría o historial | el del área |
| evaluator_skill_favorite_visibility_history | V104__skills_catalog_audit_history.sql:35 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:662` | Historial de visibilidad de favoritos. | auditoría o historial | el del área |
| evaluator_skill_replacements | V100__versioned_skill_artifacts_usage_and_favorites.sql:135 | SQL en `adapter/out/persistence/VersionedSkillRepository.java:697` | Reemplazo de una habilidad que falló la calibración. | dominio | el del área |
| evaluator_skill_usage_history | V100__versioned_skill_artifacts_usage_and_favorites.sql:80 | SQL en `adapter/out/persistence/VersionedSkillRepository.java:552` | Uso de una habilidad por cohorte. | auditoría o historial | el del área |
| evaluator_skill_version_favorites | V100__versioned_skill_artifacts_usage_and_favorites.sql:105 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:643` | Favoritos por usuario. | dominio | el del área |
| evaluator_skill_version_state_history | V100__versioned_skill_artifacts_usage_and_favorites.sql:116 | SQL en `adapter/out/persistence/VersionedSkillRepository.java:472` | Historial de estados de una versión. | auditoría o historial | el del área |
| evaluator_skill_version_tags | V101__skills_catalog_clones_tags_and_authorization.sql:22 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:157` | Etiquetas de una versión. | dominio | el del área |
| evaluator_skill_versions | V100__versioned_skill_artifacts_usage_and_favorites.sql:14 | SQL en `adapter/out/persistence/EvaluatorSkillCatalogRepository.java:78` | Versión de una habilidad. | dominio | el del área |
| skill_incident_reprocessing_runs | V108__skill_incident_reprocessing.sql:25 | SQL en `adapter/out/persistence/DeferredEvaluationRepository.java:457` | Reproceso de evaluaciones por un incidente de habilidad. | dominio | el del área |
| teacher_evaluator_rules | V321__teacher_evaluator_rules.sql:13 | SQL en `adapter/out/persistence/TeacherMemoryReadAdapter.java:58` | Regla del docente aprendida de una corrección. | dominio | el del área |
| teacher_rule_conflicts | V321__teacher_evaluator_rules.sql:65 | SQL en `adapter/out/persistence/TeacherRuleStoreAdapter.java:94` | Conflicto entre una propuesta y una regla aprobada. | dominio | el del área |
| teacher_rule_set_members | V321__teacher_evaluator_rules.sql:41 | SQL en `adapter/out/persistence/TeacherMemoryReadAdapter.java:29` | Reglas de un conjunto. | dominio | el del área |
| teacher_rule_sets | V321__teacher_evaluator_rules.sql:4 | SQL en `adapter/out/persistence/TeacherMemoryReadAdapter.java:44` | Conjunto versionado de reglas. | dominio | el del área |

#### 12. Evaluación con IA publicada (12 tablas)

Evaluaciones de IA publicadas con dimensiones y justificación, apelaciones, correcciones docentes, dudas y evaluaciones diferidas. Destino del área: `ai`, specs siguientes `ai-evaluacion-practicos` y `ai-corrector-abiertas`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| deferred_evaluation_failures | V105__deferred_evaluation_resilience.sql:57 | SQL en `adapter/out/persistence/DeferredEvaluationRepository.java:620` | Fallos de una diferida. | saga | Desaparece. |
| deferred_evaluation_policies | V105__deferred_evaluation_resilience.sql:88 | SQL en `adapter/out/persistence/DeferredEvaluationRepository.java:499` | Reintentos por tipo de evaluación. | configuración | Desaparece. |
| deferred_evaluation_resumptions | V105__deferred_evaluation_resilience.sql:73 | SQL en `adapter/out/persistence/DeferredEvaluationRepository.java:472` | Reanudaciones de una diferida. | saga | Desaparece. |
| deferred_evaluations | V63__evaluator_incidents_and_deferred_evaluations.sql:21 | SQL en `adapter/out/persistence/DeferredEvaluationRepository.java:96` | Evaluación diferida por evaluador caído. | saga | Desaparece como cola durable entre servicios; la decide `ai-evaluacion-practicos`. |
| evaluation_appeals | V79__evaluation_appeals.sql:6 | SQL en `adapter/out/persistence/EvaluationAppealRepository.java:25` | Apelación del alumno. | dominio | el del área |
| evaluation_corrections | V80__evaluation_corrections.sql:6 | SQL en `adapter/out/persistence/CalibrationDriftRepository.java:43` | Corrección del docente. | dominio | el del área |
| evaluation_doubts | V318__evaluation_doubts.sql:8 | SQL en `adapter/out/persistence/EvaluationDoubtRepository.java:43` | Duda de la IA que retiene la publicación. | dominio | el del área |
| evaluation_review_flags | V81__evaluation_review_flags.sql:7 | SQL en `adapter/out/persistence/EvaluationReviewFlagAdapter.java:16` | Señales para revisión humana. | dominio | el del área |
| published_evaluation_dimensions | V51__published_evaluations.sql:30 | SQL en `adapter/out/persistence/CalibrationDriftRepository.java:42` | Puntaje por dimensión. | dominio | el del área |
| published_evaluation_justifications | V66__explained_published_evaluations.sql:15 | SQL en `adapter/out/persistence/PublishedEvaluationRepository.java:51` | Justificación por dimensión. | dominio | el del área |
| published_evaluation_transcripts | V66__explained_published_evaluations.sql:27 | SQL en `adapter/out/persistence/PublishedEvaluationRepository.java:58` | Transcripción usada. | dominio | el del área |
| published_evaluations | V51__published_evaluations.sql:5 | SQL en `adapter/out/persistence/CalibrationDriftRepository.java:26` | Evaluación publicada de un intento. | dominio | el del área |

#### 13. Generador y autoría con IA (7 tablas)

Pedidos de generación de preguntas, borradores, revisión docente, y cambios de autoría propuestos por la IA. Destino del área: `ai`, spec siguiente `ai-generador`.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| authoring_changesets | V178__authoring_requests_and_changesets.sql:59 | SQL en `adapter/out/persistence/JdbcAuthoringRequestStore.java:238` | Cambios propuestos. | dominio | el del área |
| authoring_requests | V178__authoring_requests_and_changesets.sql:24 | SQL en `adapter/out/persistence/JdbcAuthoringRequestStore.java:48` | Pedido de autoría sobre un desafío. | dominio | el del área |
| evaluator_authoring_jobs | V171__evaluator_authoring_jobs.sql:6 | SQL en `adapter/out/persistence/JdbcAuthoringJobStore.java:29` | Trabajo asíncrono de autoría del evaluador. | técnica | el del área |
| generation_draft_questions | V52__generation_drafts_and_reviews.sql:34 | SQL en `adapter/out/persistence/JdbcGenerationDraftStore.java:183` | Preguntas de un borrador. | dominio | el del área |
| generation_drafts | V52__generation_drafts_and_reviews.sql:5 | SQL en `adapter/out/persistence/JdbcGenerationDraftStore.java:60` | Borrador generado. | dominio | el del área |
| generation_requests | V50__generation_requests.sql:7 | SQL en `adapter/out/persistence/JdbcGenerationDraftStore.java:300` | Pedido de generación de preguntas. | dominio | el del área |
| generation_review_events | V52__generation_drafts_and_reviews.sql:58 | SQL en `adapter/out/persistence/JdbcGenerationDraftStore.java:274` | Revisión docente de cada pregunta. | auditoría o historial | el del área |

#### 14. Moderación (14 tablas)

Decisiones de moderación, incidentes, apelaciones, políticas versionadas, corpus y golden de moderación. Destino del área: `ai`, spec siguiente `ai-moderacion` (con `chat-moderacion-automatica`).

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| moderation_appeals | V31__create_moderation_appeals_table.sql:17 | entity `ModerationAppealEntity` (`moderation/infrastructure/persistence/ModerationAppealEntity.java:15`) | Apelación del usuario. | dominio | el del área |
| moderation_corpus_audit | V84__moderation_corpus_editable.sql:35 | SQL en `moderation/infrastructure/persistence/ModerationCorpusJdbcRepository.java:89` | Cambios al corpus. | auditoría o historial | el del área |
| moderation_corpus_cases | V84__moderation_corpus_editable.sql:12 | SQL en `moderation/infrastructure/persistence/ModerationCorpusJdbcRepository.java:54` | Casos del corpus. | dominio | el del área |
| moderation_decisions | V30__moderation_decisions_audit.sql:5 | SQL en `moderation/infrastructure/persistence/ModerationDecisionHistoryQuery.java:26` | Decisión sobre un mensaje. | auditoría o historial | el del área |
| moderation_exam_results | V86__moderation_golden_versions.sql:43 | SQL en `moderation/infrastructure/persistence/ModerationGoldenJdbcRepository.java:113` | Resultado del examen de un proveedor contra el golden. | dominio | el del área |
| moderation_golden_version_cases | V86__moderation_golden_versions.sql:26 | SQL en `moderation/infrastructure/persistence/ModerationGoldenJdbcRepository.java:83` | Casos de esa versión. | dominio | el del área |
| moderation_golden_versions | V86__moderation_golden_versions.sql:13 | SQL en `moderation/infrastructure/persistence/ModerationGoldenJdbcRepository.java:62` | Versión del golden de moderación. | dominio | el del área |
| moderation_incidents | V31__create_moderation_appeals_table.sql:4 | entity `ModerationIncidentEntity` (`moderation/infrastructure/persistence/ModerationIncidentEntity.java:12`) | Incidente de moderación. | dominio | el del área |
| moderation_policy_activations | V95__moderation_policy_versions.sql:35 | SQL en `moderation/infrastructure/persistence/ModerationPolicyJdbcRepository.java:60` | Activaciones de la política. | auditoría o historial | el del área |
| moderation_policy_versions | V95__moderation_policy_versions.sql:18 | SQL en `moderation/infrastructure/persistence/ModerationPolicyJdbcRepository.java:57` | Versión de la política. | configuración | el del área |
| moderation_provider_responses | V96__moderation_provider_responses.sql:18 | SQL en `moderation/infrastructure/persistence/ModerationProviderResponseJdbcRepository.java:44` | Respuesta del proveedor guardada por hash del contenido. | técnica | el del área |
| moderation_remoderation_queue | V61__moderation_remoderation_queue.sql:11 | SQL en `moderation/infrastructure/persistence/ModerationRemoderationQueueJdbcRepository.java:58` | Cola de mensajes a moderar de nuevo. | técnica | el del área |
| moderation_resolutions | V32__create_moderation_resolutions_table.sql:5 | entity `ModerationResolutionEntity` (`moderation/infrastructure/persistence/ModerationResolutionEntity.java:15`) | Resolución de un incidente. | dominio | el del área |
| moderation_retention_policies | V33__moderation_retention_and_purge.sql:23 | entity `ModerationRetentionPolicyEntity` (`moderation/infrastructure/persistence/ModerationRetentionPolicyEntity.java:14`) | Días de retención por tipo y severidad. | configuración | el del área |

#### 15. Plomería entre servicios (6 tablas)

Outbox, cartas muertas, idempotencia, auditoría genérica y copia del dueño de cada cohorte. Destino del área: Desaparece.

| Tabla | Migración | Quién la usa | Qué guarda | Clase | Destino en el monolito |
|---|---|---|---|---|---|
| audit_events | V1__schema_and_rubric.sql:86 | SQL en `adapter/out/persistence/AuditRepository.java:59` | Auditoría genérica de acciones por servicio y usuario. | auditoría o historial | Desaparece; la auditoría de IA es `ai-auditoria`. |
| course_organizations | V195__course_organization_registry.sql:5 | SQL en `adapter/out/persistence/AiCallLogRepository.java:29` | Organización dueña de cada cohorte, copiada. | copia | el del área |
| event_dead_letter | V38__event_outbox_drop_event_version_and_dead_letter.sql:11 | SQL en `adapter/out/persistence/RagIngestionJobRepository.java:476` | Mensajes de Kafka que no se pudieron procesar. | estado de Kafka | el del área |
| event_outbox | V35__event_outbox.sql:6 | SQL en `adapter/out/persistence/CalibrationActivationOutboxAdapter.java:37` | Eventos a publicar. | outbox | el del área |
| idempotency_requests | V1__schema_and_rubric.sql:71 | SQL en `adapter/out/persistence/IdempotencyRepository.java:45` | Respuestas guardadas por clave de idempotencia. | idempotencia | el del área |
| kafka_consumed_events | V36__kafka_consumed_events.sql:6 | SQL en `messaging/kafka/consumer/KafkaConsumedEventsRepository.java:29` | Eventos de Kafka ya consumidos. | idempotencia | el del área |


## Parte 2. Tablas del monolito

Migraciones en `backend/src/main/resources/db/migration/`. Hay 39 tablas en siete módulos;
`platform` solo comprueba la versión de PostgreSQL (`platform/V202612190001__platform_baseline.sql:3-10`).
Ninguna es outbox, eventos procesados, idempotencia de Kafka ni copia alimentada por Kafka. Todas llevan
`organization_id`; ninguna tiene clave foránea a una tabla de otro módulo (`PLAN.md` §11 n.º 47).

Veredicto: **bien** (sin observaciones), **observación** (repite algo a propósito o en poco), **a corregir**
o **duda** (lo decide el dueño; va a la Parte 3).

| Tabla | Migración | Qué guarda | Observación | Veredicto |
|---|---|---|---|---|
| `identity_organization` | `identity/V202612190900__identity_nucleo.sql:3` | Organización: slug, nombre, estado; segundo factor por correo (`identity/V202612191200__identity_segundo_factor.sql:5`). | Reemplaza `users.organizations` y `course.institution`. El logo pasa a SYS-07 de `administration`. | bien |
| `identity_account` | `identity/V202612190900__identity_nucleo.sql:16` | Cuenta: email, nombres, rol, estado, hash de clave. | El legajo ya no está en la cuenta: va por cohorte en `courses_enrollment.student_number`. | bien |
| `identity_session` | `identity/V202612190900__identity_nucleo.sql:43` | Sesión con vencimiento y revocación. | Reemplaza Redis (`PLAN.md` §10). | bien |
| `identity_refresh_token` | `identity/V202612190900__identity_nucleo.sql:57` | Hash de cada token de renovación y cuándo se usó. | | bien |
| `identity_attempt_counter` | `identity/V202612191200__identity_segundo_factor.sql:7` | Intentos y bloqueos por clave (hash del email) y ventana. | Es técnica (límite de intentos), en tabla porque no hay Redis. | bien |
| `identity_login_challenge` | `identity/V202612191200__identity_segundo_factor.sql:25` | Código de segundo factor pendiente, con intentos fallidos. | | bien |
| `identity_one_time_token` | `identity/V202612191200__identity_segundo_factor.sql:40` | Enlace de un solo uso por propósito. | | bien |
| `administration_parameter_definition` | `administration/V202612191500__administration_parametros.sql:6` | Catálogo de parámetros con su valor de fábrica. | Junta `parameter_definition` y `global_parameter` del viejo. | bien |
| `administration_parameter_value` | `administration/V202612191500__administration_parametros.sql:25` | Valor propio de una organización. | | bien |
| `administration_parameter_change` | `administration/V202612191500__administration_parametros.sql:38` | Un cambio por versión, con valor anterior y motivo. | | bien |
| `administration_setting_definition` | `administration/V202612191500__administration_parametros.sql:52` | Catálogo de ajustes SYS-*. | | bien |
| `administration_setting_value` | `administration/V202612191500__administration_parametros.sql:59` | Valor de un ajuste por organización, con versión. | No guarda historial, a diferencia de los parámetros. El viejo sí lo tenía para el logo (`users`, `V174__organization_branding.sql:4`). | observación |
| `courses_course_base` | `courses/V202612192000__courses_nucleo.sql:6` | Materia con su nombre y clave normalizada. | | bien |
| `courses_cohort` | `courses/V202612192000__courses_nucleo.sql:30` | Cohorte con fechas, cupo y código de invitación. | Las reglas que el viejo guardaba en `settings` pasan a columnas. | bien |
| `courses_cohort_professor` | `courses/V202612192000__courses_nucleo.sql:68` | Docente de la cohorte y su papel. | | bien |
| `courses_enrollment` | `courses/V202612192000__courses_nucleo.sql:82` | Inscripción con legajo, estado y estado final. | | bien |
| `courses_enrollment_withdrawal` | `courses/V202612192000__courses_nucleo.sql:113` | Retiro con motivo. | | bien |
| `reporting_student_activity` | `reporting/V202612192200__reporting_nucleo.sql:7` | Por alumno y cohorte: intentos, aprobados, fallados, vidas agotadas, última actividad. | **Duplica** datos de otros módulos: intentos, aprobados, fallados y última actividad están en `challenges_attempt` y `challenges_result` (`challenges/V202612192400__challenges_nucleo.sql:77`, `:125`); las vidas agotadas, en el libro de `economy`. **Repite el patrón** de proyección alimentada por oyentes (`PLAN.md` §11 n.º 82) que el monolito descartó para el padrón (§11 n.º 34) y para `roadmap` ("el estado del alumno no se guarda: se calcula al leer", `docs/specs/roadmap/plan.md`, Enfoque). Además, nadie fuera de `reporting` llama a `ActivityRecorder` (`backend/src/main/java/com/aulaquest/reporting/application/ActivityRecorder.java:50-60`; ninguna otra clase de `backend/src/main/java` lo nombra): hoy la tabla solo la llenan los tests. | a corregir (duda n.º 1) |
| `reporting_alert_threshold` | `reporting/V202612192200__reporting_nucleo.sql:26` | Umbral de un indicador por cohorte o para todas. | | bien |
| `reporting_alert` | `reporting/V202612192200__reporting_nucleo.sql:56` | Alerta abierta o resuelta. | `indicator` repite el del umbral; sirve de constancia si el umbral cambia. | observación |
| `reporting_alert_breach` | `reporting/V202612192200__reporting_nucleo.sql:79` | Desde cuándo una cohorte está fuera de un umbral. | | bien |
| `economy_account` | `economy/V202612192300__economy_nucleo.sql:8` | Cuenta por alumno y cohorte con saldo, vidas y reservadas. | Saldo y vidas son la suma de los libros, guardada a propósito: es la fila que se bloquea (`AGENTS.md` n.º 10). | bien |
| `economy_coin_entry` | `economy/V202612192300__economy_nucleo.sql:32` | Libro de monedas inmutable. | | bien |
| `economy_life_entry` | `economy/V202612192300__economy_nucleo.sql:63` | Libro de vidas inmutable. | | bien |
| `economy_coin_grant` | `economy/V202612192300__economy_nucleo.sql:83` | Ajuste manual con hash del pedido y salteados. | La idempotencia vive en la tabla del dato, como pide `AGENTS.md` n.º 10; no es la tabla de idempotencia vieja (§11 n.º 110). | bien |
| `economy_item` | `economy/V202612192300__economy_nucleo.sql:100` | Ítem comprado, con efecto, usos o duración. | Nombre y efecto son una foto de la oferta de `market` al comprar. | bien |
| `economy_life_hold` | `economy/V202612192310__economy_vidas_en_juego.sql:29` | Vida en juego por intento. | `entry_id` apunta al mismo asiento que `economy_settlement.life_entry_id` en un desaprobado con vida en juego: el dato está dos veces dentro del módulo. | observación |
| `economy_settlement` | `economy/V202612192320__economy_correcciones_de_la_revision.sql:22` | Constancia de la liquidación de cada intento y sus asientos. | Es la constancia que pide `AGENTS.md` n.º 10. Lo que deja (monedas, vida perdida) también lo guarda `challenges_attempt`. | duda n.º 2 |
| `challenges_challenge` | `challenges/V202612192400__challenges_nucleo.sql:4` | Desafío con su configuración en borrador. | | bien |
| `challenges_version` | `challenges/V202612192400__challenges_nucleo.sql:48` | Configuración congelada al publicar. | Repite 11 columnas de `challenges_challenge`; es a propósito (borrador contra congelado) y hoy solo hay versión 1. | observación |
| `challenges_attempt` | `challenges/V202612192400__challenges_nucleo.sql:77` | Intento: estado, nota, premio congelado y lo otorgado. | `coins_awarded`, `xp_awarded`, `life_lost` y `life_at_stake` repiten lo que registra `economy` (`economy_settlement`, `economy_life_hold`, asientos). `cohort_id` repite el del desafío (mismo módulo, para los índices). | duda n.º 2 |
| `challenges_result` | `challenges/V202612192400__challenges_nucleo.sql:125` | Resultado por alumno y desafío. | Se puede derivar de los intentos, pero es el cerrojo de todo lo que hace ese alumno en ese desafío (comentario de la línea 124). | bien |
| `theoretical_question` | `theoretical/V202612192401__theoretical_nucleo.sql:5` | Pregunta del banco de la cohorte. | | bien |
| `theoretical_question_version` | `theoretical/V202612192401__theoretical_nucleo.sql:23` | Versión inmutable de la pregunta. | | bien |
| `theoretical_composition` | `theoretical/V202612192401__theoretical_nucleo.sql:39` | Composición del desafío teórico. | `cohort_id` repite la cohorte del desafío, que es de `challenges`. | observación |
| `theoretical_composition_pool` | `theoretical/V202612192401__theoretical_nucleo.sql:51` | Grupo de sorteo. | | bien |
| `theoretical_composition_entry` | `theoretical/V202612192401__theoretical_nucleo.sql:60` | Pregunta de la composición con su puntaje. | | bien |
| `theoretical_attempt_question` | `theoretical/V202612192401__theoretical_nucleo.sql:73` | Preguntas que recibió cada intento y lo obtenido. | La suma de `earned` es la nota que guarda `challenges_attempt.score`: detalle contra total, esperable. | bien |
| `theoretical_answer` | `theoretical/V202612192401__theoretical_nucleo.sql:86` | Respuesta por pregunta del intento. | | bien |

Ninguna tabla nueva está en un módulo equivocado según `PLAN.md` §5: cada prefijo coincide con la carpeta de
su migración y con el plan de su spec. Las duplicaciones entre módulos son las de `reporting_student_activity`,
`challenges_attempt` contra `economy` y `theoretical_composition.cohort_id`.


## Parte 3. Cierre

### Tablas del sistema viejo por servicio y por clase

| Servicio | Tablas | dominio | copia | outbox | saga | idempotencia | estado de Kafka | auditoría o historial | configuración | sin uso | técnica |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| accounting | 30 | 8 |  | 1 | 3 | 1 |  | 17 |  |  |  |
| backoffice | 45 | 9 | 13 | 1 |  | 3 | 5 | 4 | 6 | 3 | 1 |
| community | 22 | 14 | 3 | 1 |  | 1 |  | 3 |  |  |  |
| course | 75 | 38 |  | 1 | 1 | 4 |  | 25 | 6 |  |  |
| engine-challenge | 30 | 14 | 5 | 2 | 6 | 3 |  |  |  |  |  |
| market | 34 | 15 |  | 3 | 3 | 2 |  | 1 | 1 | 9 |  |
| notifications | 85 | 41 | 11 | 4 |  | 11 |  | 7 | 7 | 2 | 2 |
| practical-challenge | 116 | 84 | 8 | 4 | 5 |  |  | 5 | 5 |  | 5 |
| roadmap | 41 | 24 | 6 | 1 | 1 | 1 | 1 | 1 | 5 |  | 1 |
| sandbox | 16 | 3 | 1 | 1 | 2 | 1 |  | 1 | 3 | 1 | 3 |
| theoretical-challenge | 58 | 31 | 2 | 1 |  | 2 |  | 4 | 17 |  | 1 |
| users | 53 | 24 | 1 | 1 |  | 1 |  | 19 | 5 |  | 2 |
| llm-service | 212 | 122 | 6 | 1 | 7 | 6 | 2 | 16 | 33 | 10 | 9 |
| **Total** | **817** | **427** | **56** | **22** | **28** | **36** | **8** | **103** | **88** | **25** | **24** |

### Adónde va cada tabla vieja

| Destino | Tablas |
|---|---:|
| Una tabla del plan de una spec escrita (`docs/specs/<módulo>/plan.md`, "Datos") | 100 |
| … de las cuales la tabla nueva ya existe en `backend/` | 41 |
| Una spec siguiente nombrada en el "Fuera de alcance" de una spec, o la spec posterior de `identity` (`PLAN.md` §10) | 372 |
| Desaparece | 278 |
| Sin spec, sin dueño o no determinado | 67 |
| **Total** | **817** |

Lo que desaparece es sobre todo plomería entre servicios: 21 de los 22 outbox (el que queda es la bandeja
de correo, `mail_log`), 35 de las 36 de idempotencia, las 8 de estado de Kafka, 27 de las 28 de saga, 43 de
las 56 copias, las 25 sin uso y 51 espejos de auditoría escritos por trigger o listener (15 en
`accounting`, 24 en `course`, 12 en `users`).

Fuera de la cuenta: 41 tablas creadas y después borradas, 5 vistas y cuatro etiquetas de
Neo4j en `roadmap` (`Roadmap`, `Section`, `Node`, `Rule`), que copian el camino de PostgreSQL.

### Lista 1. Tablas viejas con datos de dominio que ninguna spec recoge

Clase `dominio` y ningún documento de `docs/specs/` las nombra, ni como tabla del plan ni como spec
siguiente (39 tablas; con las 10 de abajo, 49):

| Servicio | Tablas | Qué es |
|---|---|---|
| llm-service | `notebook_sources`, `notebook_source_uploads`, `notebook_source_files`, `notebook_source_chunks`, `notebook_note_texts`, `notebook_labels`, `notebook_source_labels`, `notebook_conversation_sources`, `notebook_turns`, `notebook_tutor_profiles`, `notebook_summary_plans` | Cuaderno del alumno: fuentes propias y el tutor sobre ellas (11 de dominio; el área tiene 16). |
| llm-service | `help_manuals`, `help_manual_chunks`, `help_manual_images`, `help_manual_step_details`, `help_chat_sessions`, `help_chat_messages` | Manuales y chat de ayuda. `docs/specs/chat/spec.md:66` dice que el chat de ayuda va a `ai`, pero ninguna spec de `ai` los nombra (6 de dominio; el área tiene 7). |
| practical-challenge | `attempt_code_reviews`, `attempt_code_comments`, `attempt_code_review_summaries`, `attempt_code_review_summary_comments` | Revisión de código del docente sobre la entrega (más `attempt_code_comment_revisions`, de historial). |
| practical-challenge | `vpcr_content`, `vpcr_content_version`, `vpcr_content_file`, `vpcr_expected_finding`, `vpcr_expected_finding_anchor`, `vpcr_submission`, `vpcr_submission_comment`, `vpcr_submission_grade` | Desafío de revisión de código entre pares virtual. |
| theoretical-challenge | `saved_criterion`, `saved_criterion_version`, `saved_rubric`, `saved_rubric_version`, `saved_rubric_criterion` | Biblioteca de criterios y rúbricas del docente. |
| theoretical-challenge | `challenge_audience_rule` | A qué alumnos o grupos va un desafío. |
| theoretical-challenge | `anonymization_run` | Corrida de anonimización por retención. `PAR-16` existe en el catálogo nuevo (`administration/V202612191500__administration_parametros.sql:112`), pero ninguna spec lo aplica. |
| users | `agent_personal_access_tokens` | Tokens personales de un docente para agentes externos. |
| notifications | `wellbeing_current`, `wellbeing_messages_sent` | Bienestar: sin dueño (`docs/specs/notifications/plan.md:253`; el área tiene 11 tablas). |

Nombradas solo como "fuera de alcance", sin spec siguiente (`docs/specs/practical/spec.md`, n.º 8; 10
tablas): `bug_fix_baselines`, `bug_fix_previews`, `refactoring_baselines`, `refactoring_previews`,
`challenge_pool_draws`, `inline_grading_versions`, `inline_item_verdicts`, `sokoban_levels`,
`sokoban_gates`, `sokoban_attempt_state`.

### Lista 2. Tablas nuevas a corregir

| Tabla | Qué pasa | Qué haría |
|---|---|---|
| `reporting_student_activity` | Duplica lo que ya tienen `challenges` y `economy`, repite la proyección alimentada por oyentes que el monolito descartó, y hoy nadie la carga fuera de los tests (Parte 2). | Calcular el resumen al leer, preguntando a `challenges.spi` y `economy.spi`, y borrar la tabla; o, si el dueño la quiere, decidir quién la carga (duda n.º 1). |

Para revisar, sin urgencia:

- `challenges_attempt` (`coins_awarded`, `xp_awarded`, `life_lost`, `life_at_stake`) contra `economy_settlement`
  y `economy_life_hold`: el mismo hecho en dos módulos (duda n.º 2).
- `economy_life_hold.entry_id` y `economy_settlement.life_entry_id` apuntan al mismo asiento.
- `theoretical_composition.cohort_id` repite la cohorte del desafío, que es de `challenges`.
- `administration_setting_value` no guarda historial de cambios y `administration_parameter_value` sí.

Ninguna tabla nueva está en el módulo equivocado.

### Lista 3. Dudas que decide el dueño

1. **`reporting_student_activity`**: ¿se calcula al leer o se mantiene como tabla? Si se mantiene, falta el
   oyente que la cargue (`PLAN.md` §11 n.º 82 lo supone, pero no existe).
2. **Monedas y vida de un intento**: ¿la fuente es `challenges_attempt` o `economy_settlement`? Hoy están
   en las dos.
3. **Economía de créditos de IA** (`llm-service`, área 2, 20 tablas): es un segundo libro contable en dólares,
   con lotes, asientos, órdenes del mercado y liquidación contra el proveedor. ¿Se rehace en `ai`, se
   reduce a los topes de `ai_quota_counter` o pasa a `economy`?
4. **Bienestar** (`notifications`, 11 tablas): sin dueño. ¿Se conserva y en qué módulo, o se elimina?
5. **Cuaderno del alumno** (16 tablas) y **manuales y chat de ayuda** (7): ¿entran en `ai` y con qué spec?
6. **Revisión de código del docente** (5 tablas) y **revisión entre pares virtual** (8): ¿se conservan? Si
   sí, ¿en `practical`?
7. **`theoretical`**: biblioteca de criterios y rúbricas (5), audiencia del desafío (1) y anonimización por
   retención (1). ¿Specs propias o se eliminan?
8. **Tokens personales para agentes** (`users.agent_personal_access_tokens`): ¿siguen?
9. **Tipos de desafío práctico sin spec** (bugfix, refactoring, inline, Sokoban, variantes; 10 tablas):
   ¿se conservan?
10. **`attempt_review_marks` y `attempt_review_mark_events`** (`practical-challenge`): marcan la evidencia
    grabada (`services/practical-challenge/src/main/resources/db/migration/V56__attempt_review_marks.sql:1-10`, `:30`). Si esa evidencia es solo del examen supervisado, salen
    con `assessment`; si no, ¿adónde van?
11. **No determinado**: `chat_unread_window` (`notifications`), `platform_settings` (`users`, si se exige
    vincular Git) y `challenge_stack_layer` (`practical-challenge`, capas para la microVM de Mac).
12. **`audit_entries`** (`accounting`): ¿`economy-reportes` la necesita o alcanza con el libro?
13. **Tope de IA por cohorte** (`course_ai_budget`, `course_practical_grader_budget`): el plan de `ai` solo
    tiene topes por organización y por usuario.
14. **`attendance_export_audit`** (`course`): ¿la conserva `courses-asistencia`?
