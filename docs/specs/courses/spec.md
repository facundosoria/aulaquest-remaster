# Courses: materias, cohortes e inscripciones

Primera spec de `courses` (ola A, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la
materia, la cohorte que la dicta en un período, quiénes la dan y quiénes la cursan. Casi todos los
módulos de la ola B dependen de esto. `services/course` es demasiado grande para una sola spec:
las siguientes están al final de "Fuera de alcance".

## Problema

En el sistema viejo `services/course` hace de todo: materias, cohortes, contenidos, asistencia
con QR, encuestas, padrón, invitaciones, grupos, Git, IA, importaciones. Tiene 785 archivos, casi
la mitad generados por openapi-generator y versionados, y avisa a los demás servicios por Kafka
y por HTTP con tokens entre servicios. Sus tests de Spring corren sobre H2 y no validan las
migraciones.

El backend nuevo todavía no tiene cohortes. Sin ellas no hay panel del docente (`reporting`), ni
desafíos por cohorte (`challenges`), ni cuentas de monedas por cohorte (`economy`).

## Qué se quiere lograr

- Un docente, gestor o administrador crea una materia y, sobre ella, una cohorte con fechas y
  docentes. La cohorte nace en borrador; al activarla recibe un código de inscripción.
- Un alumno se inscribe con ese código y su número de legajo; queda pendiente hasta que un
  docente lo aprueba (o lo rechaza, con un motivo).
- El docente ve a sus alumnos, puede retirar a uno, carga la condición final de cada uno y
  archiva la cohorte cuando no queda nada pendiente.
- Cada uno ve solo lo suyo: el docente, sus cohortes; el alumno, sus inscripciones; el
  administrador, todo lo de su organización.
- Los demás módulos saben, por el `spi` de `courses`, qué cohortes hay, quiénes son sus alumnos y
  qué papel tiene alguien en una cohorte; y se enteran por eventos cuando alguien se inscribe, se
  va, o cuando una cohorte se activa o se archiva.

## Fuera de alcance

Specs siguientes de `courses`, en este orden sugerido:

1. `courses-contenidos`: secciones, subsecciones, contenidos (archivos, enlaces, HTML
   interactivo, cuestionarios), restricciones de acceso y avance del alumno.
2. `courses-padron-e-invitaciones`: padrón de alumnos por CSV (inscripción validada al coincidir
   el legajo), invitaciones por correo a alumnos y docentes, alertas de invitaciones sin usar.
   (Reactivar una inscripción retirada se sacó de acá: está más abajo, "Reinscripción".)
3. `courses-participantes`: grupos, cambio de papel de un participante, búsqueda de
   participantes, clonado de cohortes.
4. `courses-asistencia`: clases, registro de asistencia, QR de entrada y salida, alertas de
   ausencias, exportación.
5. `courses-encuestas`: plantillas, encuestas por cohorte, respuestas y su resumen (lo usa
   `reporting`).
6. `courses-configuracion`: valores de parámetros por cohorte (sobre los de `administration`),
   racha, importación de cursos.

Van a otros módulos: habilitar IA y calibración de la cohorte (`ai`, ola C), instalación de
GitHub y repositorios de contenidos (`practical`, ola C), indexado de materiales para la IA
(`ai`). Desaparecen: clientes HTTP y Kafka, outbox, eventos procesados, reenvíos de membresías
(`/admin/course-memberships/replay`), endpoints solo para servicios (`by-organization`,
`roster-membership`, `teaching-memberships`), diagnóstico del gateway y el código generado.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Materia** (`course_base`)

- Nombre obligatorio de hasta 200 caracteres; nombre corto de hasta 50; descripción corta de
  hasta 255 y larga de hasta 4.000.
- Nombre y nombre corto son únicos en la organización entre las materias activas, comparados sin
  tildes, sin mayúsculas y tomando espacios, `_` y `-` como iguales ("Inglés I" choca con
  "ingles-i").
- Se activa y se desactiva. No se desactiva mientras tenga una cohorte sin dar de baja, en
  cualquier estado (409), como el sistema viejo (`services/course/.../courseBase/CourseBaseService.java:257`,
  `existsByCourseBaseIdAndActiveTrue`). Sobre una materia desactivada no se crean cohortes ni se
  activa un borrador.
- *Cambia:* la materia es de la organización y no de una "institución". En el sistema viejo había
  una tabla global de instituciones sin forma de crearlas por la API.

**Cohorte**

- Pertenece a una materia. Tiene fecha de inicio y de fin, nombre visible opcional y reglas de
  inscripción opcionales: desde qué día, hasta qué día y cuántos alumnos como máximo.
- Al crearla: el inicio no puede estar en el pasado; el inicio es anterior al fin; el cierre de
  inscripción no es anterior a su apertura ni posterior al fin de la cohorte.
- El nombre visible, si está, es único entre las cohortes de la organización (también las
  archivadas: llevan el año y repetirlo confunde el historial), con la misma comparación que la
  materia.
- **Estados:** borrador → activa → archivada. Solo un borrador se activa; solo una activa se
  archiva. Una archivada no se edita.
- **Baja lógica:** una cohorte se puede dar de baja en cualquier estado; deja de verse.
- **Docentes:** al menos uno. Quien la crea queda asignado: como gestor si puede manejar todas las
  cohortes, si no como docente. Papeles: gestor, docente y docente de solo lectura. Un docente no
  se repite. Tienen que ser cuentas de la organización. Siempre queda un gestor o docente: al
  último no se lo quita ni se lo pasa a solo lectura (409), como el sistema viejo
  (`CohortParticipantRoleManager.java:295-300` y `:388`, `ensureAnotherResponsible`).
- **Código de inscripción:** se crea al activarla, de 10 caracteres sin los que se confunden
  (`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`). Se puede pedir otro o poner uno propio de 1 a 20 letras,
  dígitos, `-` o `_`. Se guarda en mayúsculas y se compara sin espacios ni mayúsculas. No se
  repite entre las cohortes vivas. Al archivar, el código se libera.
- *Cambia:* el código es único dentro de la organización, no en toda la plataforma: el alumno se
  inscribe con la sesión de su organización.
- **Archivar** pide que no quede ninguna inscripción pendiente y que cada alumno validado tenga su
  condición final. Otros módulos pueden sumar su condición (por ejemplo `challenges`: que no haya
  intentos abiertos); cada una que falla es un 409 con su motivo.

**Inscripción**

- El alumno se inscribe con el código y su número de legajo (obligatorio, hasta 30). La cohorte
  tiene que estar activa, dentro del período de inscripción y con lugar: ocupan lugar las
  pendientes y las validadas.
- No puede tener otra inscripción activa en la misma cohorte (409). El legajo no puede ser de otro
  alumno de la misma cohorte (409).
- Queda **pendiente**. Un docente con permiso de escritura en la cohorte la **aprueba** o la
  **rechaza**, siempre con un motivo de hasta 500 caracteres. Solo una pendiente se resuelve.
- *Cambia (hasta la spec del padrón):* hoy, si el legajo está en el padrón de la cohorte, la
  inscripción nace validada. Sin padrón, todas nacen pendientes.
- **Retirar:** el docente retira una inscripción pendiente o validada, con un motivo; queda
  registrado quién y cuándo.
- **Condición final:** promocionado, regular, libre o abandono. Se carga por lote, solo para
  inscripciones validadas y activas, con la cohorte activa; un mismo alumno no se repite en el
  lote.

**Reinscripción** (deshacer un retiro; `T8`, copiada del viejo:
`services/course/.../services/enrollment/EnrollmentWithdrawalService.java:158-220`)

- La hacen los mismos que retiran: papel de gestor o docente con escritura en la cohorte, o el
  administrador (`:175-178`). El gestor de la organización sin papel, no.
- Con la cohorte archivada, 409 (`:179`). Solo una retirada; una activa es 409 (`:181-184`).
- Si la cuenta tiene otra inscripción sin retirar en la cohorte (se inscribió de nuevo), 409
  (`:186-191`).
- Vuelve a ocupar lugar: con la cohorte llena, 409 (`:192`, `:212-219`). El período de inscripción
  no se mira (`:208-209`).
- Vuelve con el estado, el legajo, el tipo y la condición final que tenía (`:195-198`). El registro
  del retiro queda. Solo una validada publica `StudentEnrolled` (`:200-202`).
- *Cambia:* si otro alumno tomó el legajo mientras tanto, 409 (el legajo es único entre las
  inscripciones que ocupan lugar; el viejo no lo revisaba).
- *Cambia:* para ver a quién reinscribir, la lista de la cohorte acepta `?withdrawn=true`. El viejo
  no las daba en la lista de inscripciones, que trae solo las activas
  (`services/course/.../repositories/EnrollmentRepository.java:128-141`, usada en
  `services/enrollment/EnrollmentService.java:116`); las mostraba la lista de participantes, con estado
  `WITHDRAWN` (`controllers/CourseCohortsApi.java:805`).

Qué pasa en los otros módulos, que preguntan la inscripción en el momento o escuchan el evento:

- `economy`: la misma cuenta se reabre con su saldo, sus vidas y sus ítems, sin asientos nuevos. La
  vida que estaba en juego se liberó con el retiro y no vuelve a jugarse: desaprobar ese intento
  después no la cuesta (queda así; pendiente del dueño). Si el aviso de la reapertura se pierde, la
  abre el primer uso; si antes de eso se archiva la cohorte, queda como la de un retirado.
- `challenges`: un intento cancelado sigue cancelado (y cuenta para los reintentos); uno que seguía
  abierto se puede entregar; los resultados y premios ya dados no se repiten.
- `roadmap` (avance y experiencia), `chat`, `community`, `market`, `notifications` y `reporting` no
  borran nada al retirar: miran la inscripción al pedir, así que vuelve a ver lo que tenía. El
  retiro y la reinscripción no mandan avisos.

**Quién puede qué** (del catálogo de permisos viejo; papel = asignación en la cohorte)

Para el administrador y el gestor sin papel, lo mismo que el sistema viejo. Ahí, cada acción sobre
una cohorte pide `membership.isCanWrite()` (`services/course/.../courseCohort/CohortMembershipResolver.java:110-145`):
con papel, `canWrite` es tener papel de gestor o docente **o** `course.cohort-content.write`
(solo ADMIN, línea 124); sin papel, el que tiene `course.cohort-scope.read` (solo ADMIN) recibe
`canWrite = canWriteAnyCohort()` (líneas 131-133 y 200-202), verdadero para ADMIN; el gestor sin
papel no tiene `membership` (403). Activar y dar de baja usan en cambio
`canChangeAnyCohortLifecycle()` (`course.cohort-lifecycle.write`: GESTOR y ADMIN;
`CourseCohortService.java:135` y `:484`), y los docentes, `canManageAnyCohort()`
(`course.cohort-management.write`: GESTOR y ADMIN; `CohortParticipantRoleManager.java:150`).
Los paquetes por rol están en `platform/registry/services.yml:655-661` y `:843-882`.

| Acción | Quién |
|---|---|
| Ver y editar materias | administrador, gestor, docente |
| Crear cohortes | administrador, gestor, docente |
| Ver una cohorte | quien tiene papel en ella, el alumno validado, o el administrador |
| Editar una cohorte y cambiar su código | papel de gestor o docente en la cohorte; o administrador, en cualquiera (`CourseCohortConfigurationService.java:135`, `CourseCohortService.java:265-266`) |
| Activar, dar de baja y manejar docentes (y ver la lista) | papel de gestor o docente en la cohorte; o administrador o gestor de la organización, en cualquiera |
| Archivar | papel de gestor o docente en la cohorte; o administrador, en cualquiera (`CourseCohortArchiveService.java:109`) |
| Ver las inscripciones de una cohorte | cualquier papel en la cohorte (también solo lectura); o administrador, en cualquiera (`EnrollmentService.java:112-113`) |
| Aprobar, rechazar, retirar, reinscribir, cargar condición final | papel de gestor o docente en la cohorte; o administrador, en cualquiera, también con papel de solo lectura (`enrollment/EnrollmentService.java:155-157`, `EnrollmentWithdrawalService.java:97`, `FinalAcademicStatusService.java:101`) |
| Inscribirse y ver las propias | alumno (y administrador, como hoy) |

## Criterios de aceptación

**Materias**

1. Dado un docente, cuando crea una materia "Inglés I", entonces recibe 201; cuando crea otra
   "ingles-i", recibe 409.
2. Dada una materia con una cohorte sin dar de baja (en borrador, activa o archivada), cuando la
   quieren desactivar, entonces recibe 409. Desactivada, crear una cohorte sobre ella responde 404.
3. Dado un alumno, cuando pide las materias, entonces recibe 403.

**Cohortes**

4. Dado un docente, cuando crea una cohorte con inicio mañana y fin en cuatro meses, entonces nace
   en borrador, sin código, y él queda asignado como docente. Si la crea un gestor, queda como
   gestor.
5. Dado un inicio en el pasado, un inicio posterior al fin, un cierre de inscripción después del
   fin, un docente de otra organización o un docente repetido, entonces recibe 400. Una fecha
   fuera de los años 1900 a 9999 también es 400, como en toda la aplicación (`PLAN.md` §11 n.º 222).
6. Dada una cohorte en borrador, cuando un docente asignado la activa, entonces pasa a activa y
   tiene un código de 10 caracteres del alfabeto. Activarla de nuevo responde 409.
7. Dado un docente sin papel en la cohorte, cuando intenta activarla o editarla, entonces recibe
   403; un gestor de la organización puede activarla, pero editarla o cambiarle el código le da 403;
   el administrador puede las dos cosas.
8. Dado un código propio `ingles-2027`, cuando se lo pone a una cohorte, entonces queda
   `INGLES-2027`; si otra cohorte viva ya lo tiene, recibe 409; con `ñandú` recibe 400.
9. Dado un docente, cuando lista cohortes, entonces ve solo aquellas donde tiene papel; el
   administrador ve todas las de la organización.

**Inscripción**

10. Dado un alumno con el código de una cohorte activa, cuando se inscribe con su legajo, entonces
    recibe 201 con la inscripción pendiente, y la ve en "mis inscripciones".
11. Dada una cohorte en borrador o archivada, fuera del período de inscripción o sin lugar,
    entonces el alumno recibe 409 con el motivo. Con un código que no existe, 404.
12. Dado un alumno ya inscripto, cuando se inscribe de nuevo, entonces recibe 409; dado un legajo
    que ya usa otro alumno de la cohorte, 409.
13. Dada una inscripción pendiente, cuando un docente asignado la aprueba con motivo, entonces
    queda validada y se publica `StudentEnrolled`. Sin motivo, 400; aprobarla otra vez, 409.
14. Dada una inscripción validada, cuando el docente la retira con motivo, entonces deja de estar
    activa, queda el registro del retiro y se publica `StudentUnenrolled`.
15. Dado un docente de solo lectura, cuando intenta aprobar o retirar, entonces recibe 403.

**Archivar**

16. Dada una cohorte activa con una inscripción pendiente, o con un alumno validado sin condición
    final, cuando se la archiva, entonces recibe 409 con el motivo.
17. Dada una cohorte activa con todo resuelto, cuando se archiva, entonces queda archivada, su
    código queda libre para otra cohorte y se publica `CohortArchived`.
18. Dada una condición de archivo que suma otro módulo y que falla, entonces el archivo responde
    409 con el motivo de ese módulo y la cohorte sigue activa.

**Aislamiento y uso desde otros módulos**

19. Dadas dos organizaciones, cuando una pide una cohorte o una materia de la otra por id, entonces
    recibe 404; un alumno no se inscribe con el código de una cohorte de otra organización.
20. Dado un módulo que pregunta por `courses.spi` los alumnos validados de una cohorte, entonces
    recibe solo los validados y activos, con nombre y legajo; y el papel de una cuenta en una
    cohorte es el que tiene asignado.

**Reinscripción**

21. Dada una validada retirada, cuando el docente la reinscribe, entonces vuelve activa con su
    estado, legajo y condición final, se publica `StudentEnrolled` y el alumno vuelve a ver la
    cohorte. Antes aparece en `?withdrawn=true`.
22. Dada una pendiente retirada, con el período ya cerrado, cuando la reinscriben, entonces vuelve
    pendiente y no se publica nada.
23. Reinscribe quien puede retirar; el de solo lectura, el docente sin papel, el gestor sin papel y
    el alumno reciben 403; desde otra organización, 404.
24. Ya activa, con otra inscripción de la cuenta, con el legajo tomado, sin lugar o con la cohorte
    archivada, responde 409 y no cambia nada.
25. Dos reinscripciones a la vez: una 200 y otra 409, un solo evento. Reinscribir a la vez que se
    retira, o que otro toma el último lugar, espera y decide con lo que quedó.
26. La cuenta del reinscripto es la misma, con lo que tenía, sin asientos nuevos.
27. El aviso de un retiro que llega después de la reinscripción no cierra su cuenta.
28. Al volver, el intento cancelado sigue cancelado y el premio de un desafío ya aprobado no se paga de
    nuevo.

**Ex docentes** (`T9`; `PLAN.md` §11 n.º 585 a 587)

29. Dado quien daba una cohorte archivada y hoy es alumno, entonces no la ve ni la lista, no ve sus
    docentes ni su sala de chat, y no figura en la lista de docentes ni en `courses.spi`. Si vuelve a
    ser docente, recupera su lugar.
30. Un alumno inscripto ve lo de un alumno aunque tenga una asignación en esa cohorte.
31. La cuenta suspendida o de baja conserva su papel.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; para la lista de `PLAN.md` §11:

- **Sin padrón, toda inscripción nace pendiente** hasta la spec `courses-padron-e-invitaciones`.
  *Descartado:* traer el padrón por CSV a esta spec (suma carga de archivos, correos e
  invitaciones).
- **Sale la "institución".** La materia es de la organización. *Descartado:* conservar una
  institución por organización sin pantalla para crearla.
- **El código de inscripción es único por organización.** *Descartado:* único global, que obliga a
  buscar sin filtro de organización.
- **Los eventos se publican ya**, aunque en la ola A solo los escucha un test: la ola B
  (`economy`, `challenges`, `roadmap`) los necesita con la forma fija. *Descartado:* esperar a que
  haya oyentes (como se hizo con la activación por correo en el piloto).
- **El archivo consulta a otros módulos por un puerto invertido** (`CohortArchiveCondition` en
  `courses.spi`, que implementan `challenges` y `ai`). En la ola A no hay ninguna implementación.
  *Descartado:* que `courses` llame a `challenges` (sería un ciclo cuando `challenges` lea
  cohortes).
- **`courses` necesita leer cuentas de `identity`** (que un docente sea de la organización, nombres
  para el padrón). Se suma `identity.spi.AccountDirectory`. Es la primera pieza de `identity.spi`.
- **Docentes asignables:** cualquier cuenta activa de la organización que no sea alumno. El sistema
  viejo solo verificaba que fuera de la organización. *Descartado:* aceptar también alumnos.
- **Permisos nuevos con nombre `courses.*`** (ver plan). El viejo `course.cohort.write` incluía al
  alumno para cosas que no están en esta spec; acá no lo incluye.
