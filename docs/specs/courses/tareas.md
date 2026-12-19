# Tareas: materias, cohortes e inscripciones

Identificador para el gate: `courses/T<n>`. T1, T2 y T3 no dependen entre sí y pueden ir en
paralelo. T4 espera además a `administration/T1` (permisos de los módulos). `reporting/T5`
espera a T6 de esta spec.

## T1 — Cuentas desde `identity`

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/identity/spi/AccountDirectory.java`,
  `identity/spi/AccountSummary.java`, una clase nueva en `identity/application` que lo implemente,
  tests de `identity`
- **No puede tocar:** el resto de `identity` (en paralelo, `reporting/T4` suma
  `OrganizationDirectory` y `administration/T1` cambia `SessionIssuer` y `SessionService`)
- **Qué hacer:** `AccountDirectory` del plan. Busca en la organización del hilo; una cuenta de
  otra organización no aparece.
- **Listo cuando:** un IT de `identity` con dos organizaciones (la cuenta de la otra no aparece) +
  gate en verde.
- **Evidencia:** resultado del test.

## T2 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/courses/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `courses`
- **Qué hacer:** `NameKeys` (sin tildes, minúsculas, separadores iguales), `InvitationCodes`
  (generar con el alfabeto, validar uno propio, normalizar) y `EnrollmentRules` (período abierto
  en un día dado, cohorte llena con N lugares ocupados).
- **Listo cuando:** `NameKeysTest`, `InvitationCodesTest` y `EnrollmentRulesTest` en verde + gate
  en verde.
- **Evidencia:** nombres de los tests; los casos `Inglés I` = `ingles-i`, `ñandú` inválido, el
  último día del período abierto y el día siguiente cerrado.

## T3 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/courses/domain` (menos `domain/rules`), `courses/infrastructure`,
  `db/migration/courses`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T2), `api`, `application`
- **Qué hacer:** la migración con las cinco tablas del plan; entities con sus reglas: `Cohort`
  (fechas al crear, transiciones, docentes sin repetir y al menos uno, código que se libera al
  archivar) y `Enrollment` (aprobar, rechazar, retirar, condición final); repositorios.
- **Listo cuando:** `CohortTest` y `EnrollmentTest` en verde; arranca sobre una base vacía; las
  reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; las tablas creadas en la base local.

## T4 — Materias y cohortes

- **Depende de:** T1, T2, T3, `administration/T1`
- **Puede tocar:** `backend/**/courses/**`, `platform/spi/error/ProblemType.java` (solo la sección
  courses), tests de `courses`
- **No puede tocar:** otros módulos
- **Qué hacer:** `CohortAccess` (papel de la cuenta y qué puede), servicios y endpoints de
  materias, cohortes, docentes y código del contrato; eventos `CohortActivated`,
  `ProfessorAssigned` y `ProfessorUnassigned`; `PermissionGrants` de `courses`; los tres tipos de
  error.
- **Listo cuando:** criterios 1 a 9 + gate en verde.
- **Evidencia:** resultado de `MateriasIT` y `CohortesIT`; con `curl` contra el backend local: el
  docente de `demo` crea una materia y una cohorte, la activa y recibe el código; el alumno recibe
  403 al pedir las materias.

## T5 — Inscripción

- **Depende de:** T4
- **Puede tocar:** `backend/**/courses/**`, tests de `courses`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** inscribirse con código, mis inscripciones, listado por cohorte, aprobar,
  rechazar, retirar; eventos `StudentEnrolled` y `StudentUnenrolled`.
- **Listo cuando:** criterios 10 a 15 + gate en verde.
- **Evidencia:** resultado de `InscripcionIT`; con `curl`: el alumno de `demo` se inscribe con el
  código de T4, el docente aprueba y el alumno ve la inscripción validada.

## T6 — El `spi` de `courses`

- **Depende de:** T5
- **Puede tocar:** `backend/**/courses/spi`, `courses/application`, tests de `courses`
- **No puede tocar:** otros módulos, `courses/api`
- **Qué hacer:** `CohortDirectory`, `CohortRoster` y `CohortMemberships` del plan, sobre los
  servicios de T4 y T5. Explicar en el `package-info` del `spi` qué devuelve cada uno y qué
  eventos hay.
- **Listo cuando:** criterios 19 y 20 + gate en verde.
- **Evidencia:** resultado de `CursosSpiIT` y `AislamientoCursosIT`.

## T7 — Condición final y archivo

- **Depende de:** T6 (comparten `courses/application`; T6 va primero porque la espera
  `reporting`)
- **Puede tocar:** `backend/**/courses/**`, tests de `courses`, `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos; en `courses/spi`, solo agrega `CohortArchiveCondition`
- **Qué hacer:** carga de la condición final por lote; archivar con las condiciones propias y las
  de `CohortArchiveCondition`; evento `CohortArchived`; entrada del mapa de funcionalidades para
  materias, cohortes e inscripción.
- **Listo cuando:** criterios 16 a 18 + gate en verde.
- **Evidencia:** resultado de `ArchivoIT`; con `curl`: archivar con un alumno sin condición
  final responde 409 con el motivo; con todo cargado, 200, y el código queda libre (otra cohorte
  lo toma).
