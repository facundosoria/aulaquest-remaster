# Plan: materias, cohortes e inscripciones

Tamaño de partida (`services/course`, contado el 2026-12-19): 785 archivos y 113.555 líneas de
código de producción, de los que 244 archivos y unas 47.800 líneas llevan `@Generated` (DTO e
interfaces de openapi-generator) y otras 10.165 son las interfaces `*Api.java`; 287 archivos de
test con 74.504 líneas y unos 3.430 tests; 84 migraciones. De todo eso, esta spec toma unas 40
clases: materia, cohorte, docentes, código, inscripción, retiro, condición final y archivo.

## Enfoque

- **Las reglas viven en las entities y en reglas puras.** `Cohort` sabe sus transiciones
  (borrador, activa, archivada), sus docentes y su código; `EnrollmentRules` sabe si hay período y
  lugar; `Enrollment` sabe aprobarse, rechazarse y retirarse; `NameKeys` y `InvitationCodes`
  normalizan. Todo eso se prueba con unitarios.
- **El papel de alguien en una cohorte es una consulta**, no un permiso del token: el permiso dice
  qué acción puede intentar; el papel dice en qué cohorte. Una sola clase lo resuelve
  (`CohortAccess`) y la usan todos los servicios.
- **Aislamiento por `@TenantId`** en materia, cohorte, docentes, inscripción y retiro.
- **Eventos después del commit** con `ApplicationEventPublisher`; los oyentes de otros módulos
  usan `@TransactionalEventListener(phase = AFTER_COMMIT)`. Records en `courses.spi.event`.
- **Puerto invertido para archivar:** `courses.spi.CohortArchiveCondition`. `courses` junta las
  implementaciones que haya y las llama antes de archivar.
- **Contrato a mano, sin generador.** Los DTO son records en `api`; el OpenAPI sale del código en
  la etapa 6.

## Contratos

### API (`/api/v1/courses`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /course-bases?active=&page=&size=` | `courses.course-bases.read` | — | 200 `PageResponse<CourseBaseResponse>` |
| `GET /course-bases/{id}` | `courses.course-bases.read` | — | 200 `CourseBaseResponse` |
| `POST /course-bases` | `courses.course-bases.write` | `CourseBaseRequest` | 201 `CourseBaseResponse` |
| `PUT /course-bases/{id}` | `courses.course-bases.write` | `CourseBaseRequest` | 200 |
| `POST /course-bases/{id}/activate` · `/deactivate` | `courses.course-bases.write` | — | 200 |
| `GET /cohorts?status=&courseBaseId=&page=&size=` | `courses.cohorts.read` | — | 200 `PageResponse<CohortResponse>` (las visibles) |
| `GET /cohorts/{id}` | `courses.cohorts.read` + papel | — | 200 `CohortResponse` con `myRole` |
| `POST /cohorts` | `courses.cohorts.create` | `CohortCreateRequest` | 201 `CohortResponse` |
| `PATCH /cohorts/{id}` | `courses.cohorts.write` + papel, o `courses.cohorts.write-all` | `CohortUpdateRequest` | 200 |
| `POST /cohorts/{id}/activate` | `courses.cohorts.write` + papel, o `courses.cohorts.manage-all` | — | 200 (con `invitationCode`); 409 si la materia está desactivada |
| `POST /cohorts/{id}/archive` | `courses.cohorts.write` + papel, o `courses.cohorts.archive-all` | — | 200 |
| `DELETE /cohorts/{id}` | `courses.cohorts.write` + papel, o `courses.cohorts.manage-all` | — | 204 (baja lógica) |
| `POST /cohorts/{id}/invitation-code` | `courses.cohorts.write` + papel, o `courses.cohorts.write-all` | — | 200 código nuevo |
| `PUT /cohorts/{id}/invitation-code` | `courses.cohorts.write` + papel, o `courses.cohorts.write-all` | `{code}` | 200 |
| `GET /cohorts/{id}/professors` | `courses.cohorts.read` + papel, o quien maneja sus docentes | — | 200 `[ProfessorResponse]` |
| `POST /cohorts/{id}/professors` | `courses.cohorts.write` + papel, o `courses.cohorts.manage-all` | `{accountId, role}` | 201 |
| `PATCH /cohorts/{id}/professors/{accountId}` | `courses.cohorts.write` + papel, o `courses.cohorts.manage-all` | `{role}` | 200 (no deja la cohorte sin gestor ni docente: 409) |
| `DELETE /cohorts/{id}/professors/{accountId}` | `courses.cohorts.write` + papel, o `courses.cohorts.manage-all` | — | 204 (no deja la cohorte sin docentes ni sin gestor o docente: 409) |
| `GET /cohorts/{id}/enrollments?status=&page=&size=` | `courses.enrollments.read` + papel, o `courses.cohorts.read-all` | — | 200 `PageResponse<EnrollmentResponse>` |
| `PUT /cohorts/{id}/final-statuses` | `courses.enrollments.write` + papel, o `courses.cohorts.write-all` | `{items: [{enrollmentId, status}]}` | 200 |
| `POST /enrollments` | `courses.enrollments.self` | `{invitationCode, studentNumber}` | 201 `EnrollmentResponse` |
| `GET /enrollments/me` | `courses.enrollments.self` | — | 200 `[EnrollmentResponse]` (activas: pendientes y validadas) |
| `POST /enrollments/{id}/approve` · `/reject` | `courses.enrollments.write` + papel, o `courses.cohorts.write-all` | `{reason}` | 200 |
| `POST /enrollments/{id}/withdraw` | `courses.enrollments.write` + papel, o `courses.cohorts.write-all` | `{reason}` | 200 |

- `CourseBaseRequest`: `{name, shortName?, shortDescription?, longDescription?}`.
- `CohortCreateRequest`: `{courseBaseId, startDate, endDate, displayName?, enrollmentStartDate?,
  enrollmentDeadline?, maxStudents?, professors?: [{accountId, role}]}`.
- `CohortResponse`: `{id, courseBase: {id, name}, displayName, status, startDate, endDate,
  enrollmentStartDate, enrollmentDeadline, maxStudents, invitationCode, myRole}`. El código solo
  lo ve el personal de la cohorte.
- `EnrollmentResponse`: `{id, cohortId, accountId, studentNumber, status, type, enrolledAt,
  decisionReason, finalStatus, active}`. `status`: `PENDING`, `VALIDATED`, `REJECTED`.
  `finalStatus`: `PROMOTED`, `REGULAR`, `NOT_REGULAR`, `DROPPED_OUT`.
- *Cambia:* rutas en inglés plural y sin el prefijo del gateway; `PATCH …/activate` pasa a
  `POST`; la baja lógica de una cohorte es `DELETE`.

### Errores (`ProblemType`, sección courses)

| Tipo | Status | Cuándo |
|---|---|---|
| `cohort-not-open` | 409 | Inscribirse a una cohorte que no está activa, fuera del período o sin lugar. Lleva `reason`: `NOT_ACTIVE`, `CLOSED`, `FULL` |
| `cohort-archive-blocked` | 409 | Archivar con algo pendiente. Lleva `reason` y `count` |
| `name-taken` | 409 | Nombre de materia, nombre corto o nombre de cohorte repetido |

Lo demás usa los transversales: `VALIDATION_ERROR`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT` (estado
que no corresponde, código o legajo repetido, ya inscripto).

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `courses.course-bases.read` | administrador, gestor, docente | `course.course-base.read` |
| `courses.course-bases.write` | administrador, gestor, docente | `course.course-base.write` |
| `courses.cohorts.read` | los cuatro (filtrado por papel) | `course.cohort.read` |
| `courses.cohorts.read-all` | administrador | `course.cohort-scope.read` |
| `courses.cohorts.create` | administrador, gestor, docente | `course.cohort-creation.write` |
| `courses.cohorts.write` | administrador, gestor, docente (filtrado por papel) | `course.cohort.write` |
| `courses.cohorts.manage-all` | administrador, gestor | `course.cohort-lifecycle.write` y `course.cohort-management.write` |
| `courses.cohorts.write-all` | administrador | `course.cohort-content.write` y el `canWrite` de `course.cohort-scope.read` (`CohortMembershipResolver.java:124` y `:131-133`) |
| `courses.cohorts.archive-all` | administrador | `course.cohort-archive.write` |
| `courses.enrollments.read` | administrador, gestor, docente | `course.enrollments.read` |
| `courses.enrollments.write` | administrador, gestor, docente (filtrado por papel) | `course.enrollment.write` |
| `courses.enrollments.self` | administrador, alumno | `course.enrollment.self` |

Se declaran con `PermissionGrants` (tarea T1 de `administration`).

### Entre módulos

`courses.spi` (lo usan `reporting` en la ola A y la ola B entera):

```java
public interface CohortDirectory {
    Optional<CohortSummary> find(UUID cohortId);        // de la organización del hilo
    List<CohortSummary> active();
}
public record CohortSummary(UUID id, UUID courseBaseId, String name, CohortStatus status,
                            LocalDate startDate, LocalDate endDate) {}

public interface CohortRoster {
    List<RosterStudent> validatedStudents(UUID cohortId);
}
public record RosterStudent(UUID accountId, String firstNames, String lastNames,
                            String studentNumber, Instant enrolledAt) {}

public interface CohortMemberships {
    Optional<StaffRole> staffRole(UUID cohortId, UUID accountId);   // GESTOR, PROFESSOR, PROFESSOR_READ_ONLY
    Set<UUID> cohortsWhereStaff(UUID accountId);
    boolean isValidatedStudent(UUID cohortId, UUID accountId);
}

public interface CohortArchiveCondition {                 // lo implementan otros módulos
    Optional<String> blockingReason(UUID cohortId);       // vacío = no bloquea
}
```

`name` de `CohortSummary` es el nombre visible o, si no tiene, el de la materia.

Eventos (`courses.spi.event`, después del commit, todos con `organizationId`, `cohortId` y
`occurredAt`):

| Evento | Cuándo | Datos extra |
|---|---|---|
| `CohortActivated` | Borrador → activa | — |
| `CohortArchived` | Activa → archivada | — |
| `StudentEnrolled` | Una inscripción queda validada | `accountId`, `enrollmentId` |
| `StudentUnenrolled` | Se retira una inscripción validada | `accountId`, `enrollmentId` |
| `ProfessorAssigned` | Se asigna un docente (también al crear) | `accountId`, `role` |
| `ProfessorUnassigned` | Se quita un docente | `accountId` |

Usa de `identity.spi` (nuevo, tarea T1 de esta spec):

```java
public interface AccountDirectory {
    Optional<AccountSummary> find(UUID accountId);          // de la organización del hilo
    List<AccountSummary> findAll(Collection<UUID> ids);
}
public record AccountSummary(UUID id, String email, String firstNames, String lastNames,
                             String role, String status) {}
```

### Datos (prefijo `courses_`, todas por organización)

- `courses_course_base`: id, organization_id, name, name_key, short_name, short_name_key,
  short_description, long_description, active, created_at, created_by, updated_at, updated_by.
  Únicos `(organization_id, name_key)` y `(organization_id, short_name_key)` entre las activas.
- `courses_cohort`: id, organization_id, course_base_id, display_name, display_name_key, status,
  start_date, end_date, enrollment_start_date, enrollment_deadline, max_students,
  invitation_code, active, created_at, created_by, updated_at, updated_by, version. Único
  `(organization_id, display_name_key)` entre las activas; único `(organization_id,
  invitation_code)` entre las activas no archivadas.
- `courses_cohort_professor`: id, organization_id, cohort_id, account_id, role, created_at.
  Único `(cohort_id, account_id)`.
- `courses_enrollment`: id, organization_id, cohort_id, account_id, student_number, type, status,
  decision_reason, final_status, enrolled_at, active, updated_at, updated_by. Único
  `(cohort_id, account_id)` entre las activas; único `(cohort_id, student_number)` entre las
  activas.
- `courses_enrollment_withdrawal`: id, organization_id, enrollment_id, reason, withdrawn_by,
  withdrawn_at.

*Cambia:* las reglas de inscripción eran un mapa JSON libre (`settings`); acá son columnas.

## Qué se toca

| Parte | Cambio |
|---|---|
| `identity.spi` e `identity.application` | `AccountDirectory` y su implementación |
| `courses` (las cinco capas) | Todo lo de esta spec |
| `platform.spi.error.ProblemType` | Tres tipos en la sección courses |
| `db/migration/courses` | Una migración con las cinco tablas |
| `docs/mapa-funcionalidades` | Materias, cohortes, inscripción |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 3 | `MateriasIT`; `NameKeysTest` |
| 4, 5 | `CohortesIT`; `CohortTest` (fechas, docentes, papel del creador) |
| 6 a 9 | `CohortesIT`; `InvitationCodesTest` (generado, propio, normalización) |
| 10 a 15 | `InscripcionIT`; `EnrollmentRulesTest` (período y lugar), `EnrollmentTest` (transiciones) |
| 13, 14, 17 | `InscripcionIT` y `CohortesIT` con un oyente de prueba anidado que registra los eventos |
| 16 a 18 | `ArchivoIT`, con una `CohortArchiveCondition` de prueba anidada que bloquea |
| 19 | `AislamientoCursosIT` con dos organizaciones |
| 21 a 27 | `ReinscripcionIT` y `ReinscripcionCuentaIT` (`POST /enrollments/{id}/reactivate`) |
| 20 | `CursosSpiIT`: una sonda que llama al `spi` dentro de un pedido |

## Riesgos

- **Es el módulo del que más dependen.** Un cambio en `courses.spi` o en un evento rompe a la ola
  B. Por eso T6 publica el `spi` antes que los endpoints de inscripción, y el contrato no se toca
  sin avisar.
- **Tres módulos tocan `identity` en la ola A** (`administration` en T1, `reporting` y `courses`
  con una interfaz nueva cada uno). Son archivos distintos; T1 de esta spec no puede tocar lo de
  `administration/T1`.
- **Las reglas de inscripción eran un mapa libre** con claves que el front escribía. Al pasar a
  columnas, el front tiene que adaptarse (etapa 6).
- **Sin padrón, todo pendiente.** Hasta la spec del padrón, cada inscripción la aprueba un docente.
  En una demo hay que aprobar a mano.
