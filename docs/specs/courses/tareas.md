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
- **Entregado:** `identity.spi.AccountDirectory` y `AccountSummary` (con `isActive()` e
  `isStudent()`), implementados por `identity.application.AccountDirectoryService`. Sin
  organización en el hilo lanza `IllegalStateException`, como `administration.spi.Parameters`.
  `DirectorioDeCuentasIT` (2) pasa: con dos organizaciones, el docente de A se ve con email,
  nombres, rol y estado; el de B no aparece desde A ni el de A desde B; `findAll` con dos de A, dos
  de B y un id inventado devuelve solo los dos de A; sin organización en el hilo, las dos
  búsquedas lanzan. Gate verde en 44 s (backend completo, 37 s).
- **Roturas a propósito:** sin el chequeo de organización en el hilo falla
  `sin_organizacion_en_el_hilo_no_busca`. Restaurado y comprobado con `git diff`.
- **Cambió respecto del plan:** nada.
- **Se amplió lo que puede tocar:** `identity/domain/port/Accounts.java`, para sumar
  `findByIdIn(Collection<UUID>)`: sin eso `findAll` haría una consulta por cuenta (un padrón de
  200 alumnos, 200 consultas). Nadie más trabaja en `identity` ahora (`PLAN.md` §11 n.º 45).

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
- **Entregado:** en `courses/domain/rules`: `NameKeys.of` (como `NameKeys.normalize` del viejo),
  `InvitationCodes` (`generate` con el alfabeto y `normalize`, que devuelve vacío si el código no
  es de la lista de lo permitido) y `EnrollmentRules` (período, lugar, y `check` con el motivo en
  orden: `NOT_ACTIVE`, `CLOSED`, `FULL`; rechaza un cierre anterior a la apertura y un máximo
  menor que 1). `NameKeysTest` (16), `InvitationCodesTest` (30) y `EnrollmentRulesTest` (5) pasan.
  Casos: `Inglés I`, `ingles-i` e `INGLÉS_I` dan `ingles-i`; `Inglés II` e `InglésI` no chocan;
  `ingles-2027` se guarda `INGLES-2027`; no valen `ñandú`, `código`, `ıngles` (la `ı` que
  `toUpperCase` convierte en `I`), letras y dígitos de ancho completo o arábigos, espacios en el
  medio, puntos, barras, comillas, controles, un espacio de ancho cero y 21 caracteres; 1.000
  generados con semilla fija son distintos, de 10 caracteres del alfabeto y sin `I`, `O`, `0` ni
  `1`. Con el período del 1 al 15 de marzo: el 28 de febrero cerrado, el 1 y el 15 abiertos, el 16
  cerrado; con 30 lugares, 29 ocupados entra y 30 no. Gate verde en 42 s.
- **Roturas a propósito:** aceptar cualquier letra o número Unicode en el código propio (6 casos de
  `InvitationCodesTest` fallan); dejar cerrado el último día del período (2 de
  `EnrollmentRulesTest`). Restaurado y comprobado con `git diff`.
- **Cambió respecto del plan:** el motivo de "no se puede inscribir" (`EnrollmentRules.Closed`)
  vive en la regla, para que el orden de los chequeos se pruebe sin base. `InvitationCodes` compara
  sin los espacios de alrededor, como el viejo; un espacio en el medio no es un código.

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
- **Entregado:** `V202612192000__courses_nucleo.sql` con las cinco tablas; entities `CourseBase`,
  `Cohort`, `CohortProfessor`, `Enrollment` y `EnrollmentWithdrawal` (todas con `@TenantId`), los
  enums `EnrollmentStatus`, `EnrollmentType` y `FinalStatus`, `ProfessorAssignment`, sus puertos
  en `domain/port` y los repositorios. `CohortTest` (12) y `EnrollmentTest` (8) pasan: borrador sin
  código, nombre visible con su clave (200 sí, 201 no), inicio hoy sí y ayer no, inicio igual o
  posterior al fin, cierre de inscripción después del fin, sin docentes, docente repetido, 50
  docentes sí y 51 no (al crear y de a uno), borrador → activa → archivada y nada más, un código
  propio puesto en borrador sobrevive a la activación, el código queda escrito pero libre al
  archivar, una archivada no se edita ni cambia docentes ni código, editar acepta un inicio
  pasado, la baja libera el código, el último docente no se quita; legajo de 30 sí y 31 no,
  motivo de 500 sí y 501 no, aprobar o rechazar solo una pendiente, retirar una pendiente o una
  validada (no una rechazada ni dos veces) con su registro, condición final solo de una validada
  sin retirar. La aplicación arranca sobre la base vacía de los tests (Hibernate valida el
  esquema y Spring Data, las consultas JPQL) y las reglas de arquitectura pasan. Contra la base
  local, después de levantar la app con `local`: `flyway_schema_history` tiene `202612192000
  courses nucleo` en `t`; están `courses_cohort` (18 columnas), `courses_cohort_professor` (6),
  `courses_course_base` (13), `courses_enrollment` (14) y `courses_enrollment_withdrawal` (6), con
  sus 17 índices (los únicos parciales de nombre, nombre corto, código, alumno y legajo). Gate
  verde en 42 s.
- **Roturas a propósito:** dejar archivar un borrador y dejar quitar al último docente (2 de
  `CohortTest` fallan); sacar `@TenantId` de `EnrollmentWithdrawal` (falla `DataOwnershipTest`).
  Restaurado y comprobado con `git diff`.
- **Cambió respecto del plan:**
  - `courses_enrollment` lleva `version` (`@Version`): dos docentes que aprueban la misma
    inscripción a la vez no publican dos `StudentEnrolled`; el segundo recibe 409.
  - Al archivar, el código **queda escrito** en la cohorte y el índice único lo deja de contar
    (`WHERE active AND status <> 'ARCHIVED'`). Así otra cohorte lo toma y un alumno que llega con
    el código viejo recibe 409 "no está activa" (criterio 11) en vez de 404.
  - El legajo es único entre las inscripciones que ocupan lugar (pendientes y validadas): una
    rechazada no lo retiene. La cuenta sí es única entre todas las sin retirar, también la
    rechazada, como el sistema viejo (`PLAN.md` §11 n.º 55).
  - Tope de 50 docentes por cohorte (`PLAN.md` §11 n.º 56).
  - Las cohortes y los docentes guardan la materia y la cohorte como relación (`@ManyToOne`);
    la inscripción guarda solo el id de la cohorte.
- **Se amplió lo que puede tocar:** `courses/spi/CohortStatus.java` y `courses/spi/StaffRole.java`.
  Las entities los usan y el `spi` de T6 los devuelve: definidos en `domain`, el `spi` no podría
  nombrarlos (el `spi` no ve las capas de adentro) y habría dos enums iguales.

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
- **Entregado:** `CohortAccess` (en `domain`: ver, manejar, archivar, ver y resolver inscripciones,
  ver el código, `myRole` y el papel de quien crea), `CoursesPermissions` y
  `CoursesPermissionGrants`; en `application`, `CourseBaseService`, `CohortService`, `CohortGuard`
  (trae la cohorte y aplica `CohortAccess`: 404 si no existe en la organización, 403 si no le
  toca), `ProfessorAccounts` (cuenta activa, de la organización y no alumno, por
  `identity.spi.AccountDirectory`) y `CoursesTime`; `CourseBaseController`, `CohortController` y sus
  DTO; los eventos `CohortActivated`, `ProfessorAssigned` y `ProfessorUnassigned` en
  `courses.spi.event`; `COHORT_NOT_OPEN`, `COHORT_ARCHIVE_BLOCKED` y `NAME_TAKEN` en `ProblemType`.
  Tests: `CohortAccessTest` (17: la tabla "Quién puede qué" con los permisos reales de cada rol, y
  los permisos de cada rol), `MateriasIT` (6) y `CohortesIT` (9), todos en verde. Criterios: 1
  (`Inglés I` 201, `ingles-i` 409 `name-taken` con `field`), 2 (con una activa 409; desactivada,
  crear cohorte 404), 3 (el alumno 403 en materias y en crear cohorte), 4 (borrador, sin código,
  docente como `PROFESSOR`, gestor y administrador como `GESTOR`, `ProfessorAssigned` después del
  commit), 5 (diez pedidos con 400: inicio ayer, inicio después del fin, igual al fin, cierre
  después del fin, cierre antes de la apertura, máximo 0, docente de otra organización, repetido,
  alumno, papel inexistente; empezar hoy sí), 6 (código de 10 del alfabeto, `CohortActivated`,
  activar de nuevo 409 sin otro evento), 7 (docente sin papel 403 al activar, editar y ver; el
  gestor de la organización edita y activa; *la revisión lo cambió: sin papel, el gestor activa pero
  no edita*), 8 (`ingles-2027` queda `INGLES-2027`, otra viva 409,
  `ñandú` y otros tres 400; otra organización lo puede usar; al cambiarlo queda libre), 9 (cada
  docente ve las suyas, el administrador todas sin `myRole`, gestor y alumno ninguna). Con `curl`
  contra `demo` (app levantada con `local`): el docente crea `Inglés I` (201) e `ingles-i` (409
  `name-taken`, `field: name`); crea la cohorte `Inglés I 2027` desde mañana (201, `DRAFT`,
  `invitationCode: null`, `myRole: PROFESSOR`); la activa (200, `ACTIVE`, código `M6SNTZZCZA`);
  activarla otra vez da 409; el alumno pide las materias y recibe 403. Gate verde en 45 s.
- **Lo que encontró la prueba en local:** nada del backend. Desde Git Bash en Windows, `curl -d`
  con una tilde manda el texto en la codificación de la consola y el backend responde 400 "el
  cuerpo no se puede interpretar"; con el cuerpo en un archivo UTF-8 (`--data-binary @archivo`)
  anda. Quedó una materia `ingles-i (PRUEBA_T4)` de ese intento; se borra al final con el resto.
- **Roturas a propósito:** que `canManage` no mire el papel y que quien crea quede siempre como
  docente: fallan 3 de `CohortAccessTest` y 3 de `CohortesIT` (403 esperado y 200 recibido, y el
  papel del gestor). Restaurado y comprobado con `git diff`.
- **Cambió respecto del plan:**
  - Ver una cohorte sigue la tabla de la spec al pie de la letra: el gestor de la organización
    edita, activa y maneja docentes de cualquiera, pero sin papel en ella no la ve (403) ni la
    lista.
  - `myRole` y el código de cada cohorte del listado salen de dos consultas por página, no de
    dos por cohorte.
  - Un código propio también se puede poner en borrador; al activarla se conserva.
  - Decisiones nuevas en `PLAN.md` §11: n.º 54 (el "hoy" es el de la zona de la organización),
    57 (`PATCH` con `null` deja el campo como estaba) y 58 (cambiar el papel no publica evento).
- **Se amplió lo que puede tocar:** `testsupport/PostgresTestConfiguration.java`, para registrar
  `CohortesIT.Oyente` (el oyente de prueba de los eventos) como bean, igual que la sonda de
  permisos de `administration/T1`. `courses` usa además `administration.spi.OrganizationSettings`
  (la zona) e `identity.spi.AccountDirectory`, sin tocar esos módulos.

## T5 — Inscripción

- **Depende de:** T4
- **Puede tocar:** `backend/**/courses/**`, tests de `courses`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** inscribirse con código, mis inscripciones, listado por cohorte, aprobar,
  rechazar, retirar; eventos `StudentEnrolled` y `StudentUnenrolled`.
- **Listo cuando:** criterios 10 a 15 + gate en verde.
- **Evidencia:** resultado de `InscripcionIT`; con `curl`: el alumno de `demo` se inscribe con el
  código de T4, el docente aprueba y el alumno ve la inscripción validada.
- **Entregado:** `EnrollmentService` (inscribirse, las propias, el listado por cohorte, aprobar,
  rechazar y retirar), `EnrollmentController` y sus DTO, y los eventos `StudentEnrolled` y
  `StudentUnenrolled` en `courses.spi.event`. Inscribirse bloquea la fila de la cohorte, así dos
  alumnos no toman a la vez el último lugar; el código se normaliza con `InvitationCodes` (uno mal
  formado es 404, como uno que no existe) y el legajo se recorta (hasta 30). Aprobar y rechazar
  piden la cohorte activa; retirar, que no esté archivada, y deja el registro en
  `courses_enrollment_withdrawal`. Solo se anuncian la aprobación (`StudentEnrolled`) y el retiro de
  una validada (`StudentUnenrolled`), después del commit. Tests: `InscripcionIT` (8, en verde):
  criterio 10 (201 `PENDING` con el código en minúsculas y con espacios, aparece en `/me`, la
  pendiente todavía no ve la cohorte ni se anuncia), 11 (borrador con código propio `NOT_ACTIVE`,
  período desde pasado mañana `CLOSED`, máximo 1 ocupado `FULL`, y cuatro códigos 404:
  inexistente, `ñandú`, vacío y de 500 caracteres; el último día del período todavía entra), 12
  (reinscribirse 409, el legajo de otro 409 aunque venga con espacios; rechazada, el legajo queda
  libre para otro pero el rechazado no se reinscribe), 13 (sin motivo, en blanco o de 501: 400;
  aprobar da `VALIDATED` y `MANUAL_TEACHER` con `StudentEnrolled`; aprobar o rechazar otra vez 409;
  el alumno validado ve la cohorte con `myRole: STUDENT` y sin código, y la lista), 14 (retirar sin
  motivo 400; retirar deja `active: false`, el registro con motivo y quién, `StudentUnenrolled`; otra
  vez 409; ya no aparece en `/me` ni en el listado; se puede inscribir de nuevo; retirar una
  pendiente no se anuncia), 15 (el de solo lectura lista, filtra por estado y recibe 403 al aprobar,
  rechazar y retirar; el docente sin papel y el gestor sin papel 403 al listar; el administrador
  lista pero recibe 403 al aprobar; el alumno 403 al listar y al aprobar la suya; el docente 403 al
  inscribirse). Con `curl` contra `demo`: el alumno se inscribe con `m6sntzzcza` y el legajo
  `T5-0001` (201, `PENDING`); el docente la ve en `?status=PENDING` y la aprueba con motivo (200,
  `VALIDATED`, `MANUAL_TEACHER`); el alumno la ve validada en `/enrollments/me`, ve la cohorte
  `Inglés I 2027` con `myRole: STUDENT` e `invitationCode: null`, y aprobarla él mismo da 403. Gate
  verde en 48 s.
- **Roturas a propósito:** que aprobar y rechazar pidan solo ver las inscripciones, y que todo
  retiro se anuncie: fallan 2 de `InscripcionIT` (el de solo lectura aprueba con 200 en vez de 403,
  y el retiro de una pendiente publica `StudentUnenrolled`). Restaurado y comparado con la copia
  (el archivo todavía no está en git).
- **Cambió respecto del plan:**
  - Un código mal formado (`ñandú`, vacío, de más de 20) es 404 y no 400: para el alumno es un
    código que no existe, como en el sistema viejo.
  - El código que solo tiene una cohorte archivada responde 409 `NOT_ACTIVE` y no 404: queda
    escrito en la cohorte archivada, pero libre para otra viva.
  - El administrador lista las inscripciones de cualquier cohorte (como en el sistema viejo) pero
    no las aprueba, rechaza ni retira sin papel: n.º 59 de `PLAN.md` §11. *La revisión mostró que el
    viejo sí lo dejaba resolver; corregido (ver "Después de la revisión", hallazgo 4).*
- **Se amplió lo que puede tocar:** nada. `CohortesIT.Oyente` ahora también escucha
  `StudentEnrolled` y `StudentUnenrolled` (el bean ya estaba registrado en T4).

## T6 — El `spi` de `courses`

- **Depende de:** T5
- **Puede tocar:** `backend/**/courses/spi`, `courses/application`, tests de `courses`
- **No puede tocar:** otros módulos, `courses/api`
- **Qué hacer:** `CohortDirectory`, `CohortRoster` y `CohortMemberships` del plan, sobre los
  servicios de T4 y T5. Explicar en el `package-info` del `spi` qué devuelve cada uno y qué
  eventos hay.
- **Listo cuando:** criterios 19 y 20 + gate en verde.
- **Evidencia:** resultado de `CursosSpiIT` y `AislamientoCursosIT`.
- **Entregado:** en `courses.spi`, `CohortDirectory` y `CohortSummary`, `CohortRoster` y
  `RosterStudent`, y `CohortMemberships`, con las firmas del plan; los implementa
  `application/CoursesSpiService` (el nombre de cada alumno sale de `identity.spi.AccountDirectory`,
  de una vez para todo el padrón). Todo lanza `IllegalStateException` sin organización en el hilo.
  El `package-info` del `spi` dice qué devuelve cada uno y qué eventos hay. Tests: `CursosSpiIT`
  (4) y `AislamientoCursosIT` (2), en verde. Criterio 20: de cinco alumnos (dos validados, uno
  pendiente, uno rechazado y uno validado y después retirado) el padrón trae solo los dos validados,
  en el orden en que se inscribieron, con nombre, apellido, legajo y fecha; `isValidatedStudent` da
  sí solo para ellos; el papel es `PROFESSOR` para quien creó, `PROFESSOR_READ_ONLY` para el lector
  y vacío para el administrador y para una cohorte en la que no está; `cohortsWhereStaff` trae
  las de cualquier estado (el test probaba borrador y activa; la archivada se sumó en la revisión,
  `PLAN.md` §11 n.º 64), y deja de traer la que se dio de baja; desde otra organización todo da vacío;
  `CohortSummary` trae el nombre visible o el de la materia, estado y fechas, y `active()` solo las
  activas. Criterio 19: el administrador de otra organización recibe 404 al ver, editar y desactivar
  la materia, al ver, editar, cambiar el código, ver y sumar docentes, dar de baja y listar las
  inscripciones de la cohorte; su docente, al crear una cohorte con esa materia y al aprobar o
  retirar la inscripción; su alumno, al inscribirse con el código; sus listados están vacíos y en la
  organización dueña nada cambió. Además, el mismo código vive en dos organizaciones y cada alumno
  entra en la suya. Gate verde en 49 s.
- **Roturas a propósito:** sacar el chequeo de organización y que `isValidatedStudent` acepte
  cualquier estado: fallan 2 de `CursosSpiIT` (sin organización la consulta no lanza, y el pendiente
  y el rechazado aparecen como alumnos). Restaurado y comparado con la copia.
- **Cambió respecto del plan:**
  - `CursosSpiIT` llama al `spi` con `TenantScope.call`, como lo hará otro módulo desde un oyente o
    un servicio, y no desde una sonda dentro de un pedido HTTP: un controller de prueba sería un
    endpoint más en el contexto de todos los tests, y el pedido solo pone la organización en el hilo,
    que es lo que hace `TenantScope.call`.
  - Una cohorte dada de baja no existe para el `spi`; una archivada sí: n.º 60 de `PLAN.md` §11.
  - `active()` viene ordenada por fecha de inicio y el padrón por fecha de inscripción. Si una
    cuenta no apareciera en `identity`, el alumno sigue en el padrón, sin nombre.
- **Se amplió lo que puede tocar:** nada.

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
- **Entregado:** `PUT /cohorts/{id}/final-statuses` (`EnrollmentService.recordFinalStatuses`, con
  el lote revisado por `domain/FinalStatusBatch`: de 1 a 500 ítems, sin repetir una inscripción ni
  dejar un ítem a medias) y `POST /cohorts/{id}/archive` (`CohortArchiveService`); los dos bloquean
  la fila de la cohorte. La carga revisa todo el lote antes de cambiar una sola inscripción. El
  archivo pide la cohorte activa, sin pendientes (`PENDING_ENROLLMENTS` con `count`), con la
  condición final de cada validada (`MISSING_FINAL_STATUS` con `count`) y lo que diga cada
  `courses.spi.CohortArchiveCondition` (el `reason` es el código que devuelve ese módulo); publica
  `CohortArchived` después del commit. Tests: `FinalStatusBatchTest` (4) y `ArchivoIT` (5), en
  verde. Criterio 16 (una pendiente: 409 `PENDING_ENROLLMENTS` 1; aprobada sin condición: 409
  `MISSING_FINAL_STATUS` 1; sigue activa, con su código y sin evento), carga por lote (un ítem
  pendiente, retirado, de otra cohorte o inexistente: 409 con `enrollmentId` y no cambia ni el ítem
  bueno; vacío, 501 ítems, repetido, condición inexistente, sin condición o sin `items`: 400; se
  puede corregir; el de solo lectura, el alumno, el docente sin papel y el administrador: 403; en un
  borrador: 409), criterio 17 (200 `ARCHIVED` sin código, `CohortArchived` con la organización;
  archivar otra vez, cargar condición, retirar y activar: 409; el alumno la sigue viendo con su
  condición; el código viejo da 409 `NOT_ACTIVE` y otra cohorte lo toma e inscribe), quién archiva
  (el de solo lectura, el docente sin papel, el gestor sin papel y el alumno: 403; el administrador
  sin papel: 200; un borrador: 409) y criterio 18 (la condición de prueba frena con su `reason` y
  sin `count`, la cohorte sigue activa y sin evento; al soltarla, se archiva). Con `curl` contra
  `demo`, sobre la cohorte de T4 con el alumno validado en T5: archivar responde 409
  `cohort-archive-blocked` `MISSING_FINAL_STATUS` con `count: 1`; la carga de `PROMOTED` responde
  200 con la inscripción y su `finalStatus`; archivar responde 200 `ARCHIVED` con
  `invitationCode: null`; el alumno con `M6SNTZZCZA` recibe 409 `cohort-not-open` `NOT_ACTIVE`; el
  docente crea y activa `Ingles I 2027 turno tarde`, le pone `m6sntzzcza` (200, queda
  `M6SNTZZCZA`) y el alumno se inscribe con ese código a la cohorte nueva (201); archivarla con esa
  pendiente responde 409 `PENDING_ENROLLMENTS` con `count: 1`, y el alumno que intenta archivar
  recibe 403. Entrada del mapa: `materias.md`, `cohortes.md` e `inscripcion.md`, y sus tres filas
  en el `README`. Gate verde en 50 s.
- **Roturas a propósito:** que el archivo no mire la condición final ni las condiciones de otros
  módulos: fallan 2 de `ArchivoIT` (200 en vez de 409); que el lote acepte una inscripción
  repetida: falla 1 de `FinalStatusBatchTest`. Restaurado y comparado con las copias.
- **Lo que encontró la prueba en local:** el detalle del 409 decía "Quedan 1 inscripciones…" y "A 1
  alumnos…". Ahora dice "Inscripciones pendientes de resolver: 1." y "Alumnos validados sin
  condición final: 1.".
- **Cambió respecto del plan:**
  - El tope del lote (500) es nuevo: n.º 61 de `PLAN.md` §11.
  - Archivar algo que no está activo es 409 `conflict` (estado que no corresponde), no
    `cohort-archive-blocked`: ese tipo queda para lo que falta resolver.
  - La condición final se puede corregir mientras la cohorte está activa, como en el sistema viejo.
  - Aprobar y rechazar no bloquean la cohorte: el archivo igual nunca deja una validada sin
    condición, porque mientras haya una pendiente responde 409.
- **Se amplió lo que puede tocar:** en `courses/spi`, además de `CohortArchiveCondition`, el
  evento `spi/event/CohortArchived` (lo pide la misma tarea) y el `package-info` del `spi` (para
  nombrar la condición y el evento); `testsupport/PostgresTestConfiguration.java`, para registrar
  `ArchivoIT.Bloqueo` (la condición de prueba) como bean, igual que el oyente en T4.

## Después de la revisión

Revisó otro agente siguiendo `docs/revision.md` y encontró cuatro cosas. Están en `docs/fallos.md`
y corregidas (gate verde en 51 s, `courses/T7`); cada corrección se comprobó rompiendo el código a
propósito (ocho roturas, ocho atrapadas) y probando contra la app levantada en `local`:

1. **Una materia desactivada podía quedar con una cohorte activa, y los alumnos se inscribían**
   (T4). Desactivar solo miraba las cohortes activas y activar un borrador no miraba la materia.
   Ahora, como el viejo (`services/course/.../courseBase/CourseBaseService.java:257`), una materia no
   se desactiva mientras tenga una cohorte sin dar de baja, en cualquier estado (archivadas
   incluidas), y `Cohort.activate` pide la materia activa (409). Tests:
   `MateriasIT.con_cohortes_sin_dar_de_baja_no_se_desactiva_y_desactivada_no_recibe_cohortes`
   (borrador, activa y archivada frenan con 409; dada de baja, no) y
   `CohortTest.no_se_activa_si_su_materia_esta_desactivada`. **Cambió:** el criterio 2 y la regla de
   la materia en `spec.md`; antes un borrador no frenaba. Roturas: no mirar las cohortes al desactivar
   (falla el de `MateriasIT`: 200 en vez de 409) y no mirar la materia al activar (falla el de
   `CohortTest`). Con `curl`: el docente crea una materia y un borrador; desactivar la materia
   responde 409 `conflict`; ya archivada la cohorte, también 409.
2. **Carrera entre retirar y archivar** (T5). `withdraw` usa `guard.requireLocked`, como la
   condición final y el archivo. El revisor decía "como aprobar y rechazar", pero esos no bloquean
   (T7, "Cambió respecto del plan": el archivo igual no pasa con una pendiente), y se dejaron así.
   Test: `InscripcionIT.retirar_espera_al_archivo_y_con_la_cohorte_archivada_responde_409` reproduce
   la carrera: un hilo toma la fila de la cohorte, la archiva y no confirma hasta que el retiro
   termine o pase un segundo; el retiro tiene que responder 409, sin fila en
   `courses_enrollment_withdrawal` ni `StudentUnenrolled`. Rotura: volver a `guard.require` (el retiro
   responde 200 con el archivo a medias). Con `curl`: retirar de una cohorte archivada, 409.
3. **Un nombre válido en hangul respondía 409 "nombre en uso"** (T3). Migración nueva
   `V202612192100__courses_claves_de_nombre.sql`: `name_key`, `short_name_key` y `display_name_key`
   pasan a `text` (la de T3 no se tocó: la base local ya la había aplicado). `CourseBaseService` y
   `CohortService` traducen a "nombre en uso" (o a "código en uso") solo la violación de ese índice
   único, por el nombre de la restricción (`application/UniqueKeys`); cualquier otra sigue al
   manejador de errores. Tests: `MateriasIT.un_nombre_en_hangul_del_largo_maximo_entra_y_repetido_choca`
   (200 sílabas en el nombre y 50 en el corto: 201; repetidos, 409 `name-taken` con su `field`;
   editar con 200, 200), `CohortesIT.un_nombre_visible_en_hangul_del_largo_maximo_entra` (crear y
   `PATCH` con 200 sílabas) y `UniqueKeysTest` (2). Roturas: sin la migración nueva (fallan los dos
   IT: 409 en vez de 201; hizo falta `clean`, porque la migración quedaba en `target/classes`) y que
   `UniqueKeys` acepte cualquier violación (falla `UniqueKeysTest`). Con `curl`: una materia de 70
   sílabas y nombre corto de 20, 201; repetida, 409 `name-taken`; el `PATCH` de un nombre visible de
   70 sílabas, 200. En la base local las tres columnas quedaron `text`.
4. **La tabla "Quién puede qué" y la decisión 59 describían mal el viejo** (T4). En el viejo el
   administrador aprobaba, rechazaba, retiraba y cargaba la condición final en cualquier cohorte
   (`CohortMembershipResolver.java:124` y `:131-133`; `enrollment/EnrollmentService.java:155-157`).
   `CohortAccess` hace ahora lo mismo que el viejo para administrador y gestor: permiso nuevo
   `courses.cohorts.write-all` (administrador) para editar, el código y resolver inscripciones en
   cualquiera; `canEdit` se separa de `canManage` (activar, dar de baja y docentes, que el gestor
   sigue haciendo en cualquiera), y `canSeeProfessors` deja al que maneja los docentes ver la lista.
   La tabla de `spec.md` cita archivo y línea de cada fila; `plan.md` (accesos y permisos) y la n.º
   59 de `PLAN.md` §11, reescrita, también. Tests: `CohortAccessTest` cubre la tabla nueva (ocho
   columnas, doce filas); `InscripcionIT` (el administrador aprueba y retira sin papel; el gestor sin
   papel, 403) y `ArchivoIT` (el administrador carga la condición final). Rotura: que resolver
   inscripciones vuelva a pedir papel (fallan las dos filas del administrador sin papel y con papel de
   solo lectura). Con `curl`: el gestor recibe 403 al aprobar y el administrador aprueba (200) y carga
   la condición final (200).

De las dudas del revisor, se cerraron las cuatro por la opción del viejo:

- **El gestor sin papel y el `PATCH`** (n.º 62): editar y cambiar el código le dan 403, como en el
  viejo (`CourseCohortConfigurationService.java:135`); activar y los docentes, no.
  `CohortesIT.el_gestor_de_la_organizacion_activa_cualquiera_pero_sin_papel_no_la_edita` (antes
  `…edita_y_activa_cualquiera`): `PATCH {}`, `PATCH` con datos y los dos cambios de código, 403; ver
  los docentes y activar, 200; el administrador edita y pone el código. **Cambió** el criterio 7. Rotura:
  que el `PATCH` pida `canManage` (200 en vez de 403). Con `curl`: `PATCH {}` del gestor, 403.
- **El último con escritura** (n.º 63): no se pasa a solo lectura ni se quita, como el viejo
  (`CohortParticipantRoleManager.java:295-300` y `:388`).
  `CohortTest.el_ultimo_con_escritura_no_pasa_a_solo_lectura_ni_se_quita`. Rotura: no revisarlo al
  cambiar el papel (falla). Con `curl`: el docente que se pasa a solo lectura, 409.
- **`cohortsWhereStaff` y las archivadas** (n.º 64): el código ya hacía lo del viejo (todas las que
  no se dieron de baja); se corrigió el texto de T6 y `CursosSpiIT` archiva la cohorte y comprueba
  que sigue.
- **La baja de una cohorte activa no publica evento** (n.º 65): no se cambió. El viejo sí publicaba
  `COURSE_COHORT_DEACTIVATED`, que escuchaba `notifications`: queda anotado para cuando exista.

**Fuera de alcance de T1** (`docs/fallos.md`): T1 tocó `identity/domain/port/Accounts.java` (sumó
`findByIdIn`) con "No puede tocar: el resto de `identity`". Lo anotó en "Se amplió lo que puede
tocar" pero no avisó antes de hacerlo. Queda dicho: T1 tocó también ese archivo.

**Se amplió lo que puede tocar** para estas correcciones: `docs/specs/courses/spec.md` y `plan.md`
(hallazgos 1 y 4 y las dudas), `docs/fallos.md`, `PLAN.md` §11 (n.º 59 y 62 a 67) y §12, y el mapa
(`materias.md`, `cohortes.md`, `inscripcion.md`). La base local quedó como estaba (sin filas de
`courses`), con la migración nueva aplicada.

## Después de la revisión de `community` (2026-12-21)

- **`CohortMemberships.confirmOpen(cohortId)`**, spi nuevo, pedido por el hallazgo A2 de la revisión de
  `community` (`carrera-sin-bloqueo`: una escritura del personal confirmaba después del archivo de la
  cohorte). Es `confirmStudying` sin la inscripción: toma la cohorte para compartir
  (`findForShareByIdAndActiveTrue`) y después lee el estado de la base (`findStatusById`); `false` si no
  existe, es de otra organización, está dada de baja o archivada. `MANDATORY`, como `confirmStudying`.
  Implementado en `CoursesSpiService`, sin cambiar nada de lo que ya estaba (ni consultas nuevas en
  `domain/port`). Lo autorizó el coordinador con ese límite; los tests de `courses` que ya existían no se
  tocaron.
  - Test: `courses.ConfirmarAbiertaIT` (3 casos): la activa pasa y queda tomada hasta el final de la
    transacción (otra transacción no la toma `FOR UPDATE NOWAIT` mientras tanto, y sí después); la
    archivada, la de otra organización, la que no existe y `null` no pasan; sin transacción es
    `IllegalTransactionStateException` y sin organización `IllegalStateException`. El 409 que responde
    `community` con eso lo prueba `community.HoraDespuesDelBloqueoComunidadIT.un_voto_del_personal_que_espera_la_cohorte_mientras_se_archiva_es_409`.
  - `market` tiene el mismo hueco (publicar o editar una oferta contra el archivo de la cohorte, declarado
    en el informe de `market`) y podría usar este método; no se cambió.

## T8 — Reinscribir a un retirado

- **Depende de:** T7
- **Puede tocar:** `backend/**/courses/**`; en `economy`, solo `AccountLifecycle` y `CoursesEvents`;
  tests nuevos; `docs/specs/courses`, `docs/mapa-funcionalidades`, `PLAN.md` §11. Después de la
  revisión, autorizado: un test nuevo en `challenges`, `docs/specs/economy/spec.md` y `plan.md` (solo
  decir que el cierre pregunta antes a `courses`) y `docs/fallos.md`
- **No puede tocar:** el resto de los módulos; los tests que ya existían
- **Qué hacer:** `POST /enrollments/{id}/reactivate` y `?withdrawn=true` en la lista, con las reglas
  de "Reinscripción" de la spec.
- **Listo cuando:** criterios 21 a 28 + gate en verde.
- **Evidencia:** cada criterio, su test y la rotura que lo hace fallar (todas probadas y
  restauradas):

| Criterio | Test | Rotura | Estado |
|---|---|---|---|
| 21 | `ReinscripcionIT.la_validada_vuelve_con_lo_que_tenia_y_se_anuncia` | la lista ignora `withdrawn`, con y sin `status` | comprobado |
| 22 | `ReinscripcionIT.la_pendiente_vuelve_pendiente_sin_anunciarse_y_el_periodo_no_se_mira` | anunciar siempre | comprobado |
| 23 | `ReinscripcionIT.reinscribe_quien_puede_retirar` | que alcance con poder ver las inscripciones | comprobado |
| 24 | `ReinscripcionIT.no_vuelve_si_ya_esta_activa_si_perdio_su_lugar_o_si_la_cohorte_se_archivo` | sin cupo; sin mirar el archivo; sin mirar otra inscripción; sin mirar el legajo (en estas dos el índice único da el mismo 409: el test mira el detalle) | comprobado |
| 25 | `ReinscripcionIT`, los cuatro "a la vez" y "espera" | sin bloqueo de la cohorte; leer la inscripción antes del bloqueo | comprobado |
| 26 | `ReinscripcionCuentaIT.vuelve_con_lo_que_tenia_sin_premios_ni_vidas_de_mas` | sin rotura: no cambia código de `economy` | comprobado |
| 27 | `ReinscripcionCuentaIT.un_aviso_de_retiro_atrasado_no_cierra_la_cuenta_de_quien_cursa` | el oyente cierra sin preguntar | comprobado |
| 28 | `ReinscripcionIntentosIT.el_cancelado_no_revive_y_el_premio_no_se_paga_dos_veces` | no cancelar el intento del que no cursa; no recordar que ya aprobó | comprobado |

- **Cambió respecto de lo que había:** retirar ahora también lee la inscripción después de bloquear
  la cohorte, y el oyente del retiro de `economy` pregunta a `courses` antes de cerrar (es el camino
  del repaso diario, `closeIfNotStudying`; se borró `AccountLifecycle.unenrolled`).

## T9 — El papel de quien pasó a alumno

- **Depende de:** `identity-cuentas/T2` (cambio de rol)
- **Puede tocar:** `backend/**/courses/**`, tests nuevos, `docs/specs/courses`, la frase de
  `docs/specs/identity-cuentas/spec.md` que lo daba por pendiente, mapa, `PLAN.md` §11, `docs/fallos.md`
- **No puede tocar:** los demás módulos; los tests que ya existían
- **Qué hacer:** `ProfessorAccounts` decide si el papel cuenta hoy; lo usan `CohortGuard`, la lista y
  los docentes de `CohortService` y `CoursesSpiService`. Sin migración.
- **Listo cuando:** criterios 29 a 31 + gate en verde.
- **Evidencia** (`ExDocenteIT`; rojo antes del cambio y cada rotura probada y restaurada):

| Criterio | Test | Rotura | Estado |
|---|---|---|---|
| 29 | `el_papel_de_quien_hoy_es_alumno_no_cuenta_en_ningun_lado_y_vuelve_con_su_rol` | el papel sin filtrar en la vista; en `cohortsWhereStaff`; en `staff`; en la lista de docentes; en la lista de cohortes | comprobado |
| 30 | `el_alumno_inscripto_que_tiene_una_asignacion_ve_lo_de_un_alumno` | el papel sin filtrar en la vista y en la lista de cohortes | comprobado |
| 31 | `la_cuenta_suspendida_o_de_baja_conserva_su_papel` | mirar además el estado | comprobado |
