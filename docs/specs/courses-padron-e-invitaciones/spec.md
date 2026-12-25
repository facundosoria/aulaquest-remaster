# Courses-padrón-e-invitaciones: cargar la lista del curso y registrarse con el código

**Estado: el dueño decidió las preguntas 2, 4 y 5 el 2026-12-24.** La 1 y la 3 las decidió el mismo día, antes de T4. La 6,
decidido por el agente el 2026-12-24 con la opción recomendada, a confirmar por el dueño. Función n.º 2 de las que faltan. Sigue a
`docs/specs/courses/` y a `docs/specs/identity-altas/`, que la dejaron pendiente.

Rutas del sistema viejo: `course/` es `services/course/src/main/java/ar/edu/utn/frc/tup/p4/`, `course-mig/` es
`services/course/src/main/resources/db/migration/`, `course-props` es
`services/course/src/main/resources/application.properties` y `us/` es
`services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/`.

## Problema

Hoy un administrador o un gestor invita a los alumnos de a uno, cada alumno se inscribe con el código y el
docente aprueba cada inscripción. Con una cohorte de 100 son cientos de pasos a mano.

## Qué hacía el viejo

**La lista (padrón)**

- Un CSV con **una sola columna**, `institutional_email`, y ese encabezado exacto
  (`course/services/studentRoster/StudentRosterCsvStructureValidator.java:89`). Hasta 2.000 filas (`:43`).
  UTF-8 y, si no lo era, Windows-1252, que es como guarda Excel (`:117`).
- Las filas buenas entraban y las malas volvían en un informe con número de fila y motivo; las repetidas, en
  el archivo o en la lista, se salteaban (`course/services/studentRoster/StudentRosterProcessingService.java:125-168`).
  Hasta 350 activos por cohorte (`:156-158`, `course/services/courseCohort/CohortSettingsValidator.java:88`);
  pasarse rechazaba todo.
- La coma era el único separador (`course/services/studentRoster/StudentRosterProcessingService.java:66`).
- También se agregaba de a uno (`course/services/studentRoster/StudentRosterEntryService.java:100-129`).
- Al **leer** no miraba fórmulas; al **escribir** el informe les ponía un apóstrofo
  (`course/services/invitation/InvitationReportCsv.java:24`, `:57`).

**Las invitaciones**

- Con la cohorte activa se invitaba al cargar; en borrador esperaba la activación
  (`course/services/invitation/InvitationService.java:92-97`). Lotes de 200, reintento a los 5 minutos y
  hasta 5 envíos (`course-props:134-137`).
- Diez estados por fila (`course-mig/V23__roster_invitations.sql`), incluidos los rebotes. El aviso de
  invitaciones sin usar venía apagado (`course-props:138`).

**El registro propio**

- La persona ponía nombre, legajo, correo, clave y código. Se creaba la cuenta solo si el correo **estaba en
  la lista** de la cohorte activa de ese código (`us/users/services/RegistrationService.java:297-300`,
  `course/services/courseCohort/CourseCohortService.java:308-322`), y se mandaba un enlace para activarla.
- **Registrarse ya inscribía** en la cohorte del código, sin otro paso
  (`course/services/enrollment/StudentRegistrationEnroller.java:68-104`, `:128-151`).
- **Contestaba distinto** si el correo ya tenía cuenta, si el legajo ya estaba o si no figuraba en la lista
  (`us/users/services/RegistrationService.java:294`, `:299`, `:364`): cualquiera con el código podía averiguar
  quién cursaba.

**La inscripción**

- Quien estaba en la lista quedaba validado sin que el docente lo aprobara. Se buscaba por correo y, si no,
  **por legajo**; una fila ya tomada por otro no se tocaba
  (`course/services/enrollment/RosterClaimResolver.java:76-91`, `:132-145`).

## Qué se quiere lograr

- El docente sube el archivo de su planilla y ve qué entró y qué no, fila por fila.
- Con un botón, el sistema invita a todos de a poco. El docente ve quién falta y vuelve a invitar.
- Quien está en la lista también puede pedir su acceso con el código de la cohorte y su correo.
- Quien está en la lista queda inscripto y validado al confirmar, sin aprobación a mano.
- Quien no está no entra por este camino, y nadie puede averiguar quién está.
- A quien un administrador suspendió o dio de baja no lo devuelve ni una lista ni un código.

### El archivo

| Regla | Valor |
|---|---|
| Columnas | `email`, `first_names`, `last_names` obligatorias; `student_number` (legajo) opcional. Cualquier orden, sin columnas de más |
| Separador | Coma o punto y coma: el que use el encabezado |
| Codificación | UTF-8, con o sin marca inicial; si no es válido, Windows-1252. UTF-16 se rechaza |
| Comillas | Las de CSV, con comillas dobladas y saltos de línea adentro. Una sin cerrar rechaza el archivo |
| Tope | 256 KB y 1.000 filas. La lista, 350 personas por cohorte |
| Celda que empieza con `=`, `+`, `-`, `@`, tabulación o retorno | Esa fila es un error: ni un correo ni un nombre empiezan así |
| Correo, nombres y apellidos | Los que acepta una cuenta: lo dice `identity` con sus propias reglas, dominio permitido incluido. "Juan (h)" es un error de esa fila |
| Legajo | Hasta 30 caracteres |
| Caracteres nulos o de control en una celda | Esa fila es un error: la base no los guarda |
| Repetida en el archivo | Entra la primera; las demás se informan |
| Ya está en la lista | Se informa y no cambia |

El archivo no se guarda. Subirlo otra vez no cambia nada.

**Cambia respecto del viejo:** el nombre va en el archivo, porque ahora la cuenta nace al invitar y necesita
uno. Se acepta el punto y coma, que es lo que escribe Excel en español.

### El registro propio

La persona escribe la organización, el código y su correo. La respuesta es **siempre la misma**: "si estás en
la lista, te llega un correo". Si está, recibe el mismo enlace que en una invitación y ahí elige su clave. No
escribe nombre ni clave en esa pantalla: la prueba de que es ella es que abre ese correo.

**Cambia respecto del viejo:** registrarse no inscribe. La persona entra, ve la cohorte que la espera y confirma; ahí
escribe su legajo si no venía en la lista (decidido por el dueño, 2026-12-24,
pregunta 5).

### Cuentas suspendidas o dadas de baja

La baja libera el correo (`docs/mapa-funcionalidades/cuentas.md`): sin una regla, la lista o el código le crearían una
cuenta nueva. *Decidido por el dueño, 2026-12-24 (pregunta 4):* no vuelve por ninguno de los dos caminos.

| Qué hay con ese correo | Lista | Registro con código |
|---|---|---|
| Cuenta suspendida | "No se puede invitar", sin correo | Misma respuesta de siempre, sin correo |
| Ninguna viva, y una **dada de baja** | Igual | Igual |
| Ninguna viva, y solo una **invitación anulada** | Se invita: nadie echó a esa persona | Recibe el enlace |
| La volvió a invitar de a uno quien puede | Manda la cuenta nueva, como cualquiera | Igual |

**CAMBIO de lo que hoy hace `develop` (pregunta 6): quién vuelve a invitar de a uno a una dada de baja.**
*Decidido por el agente el 2026-12-24 con la opción recomendada, a confirmar por el dueño.*

- *Hoy:* la puede invitar un administrador o un gestor, de cualquier rol que ya puedan invitar. `InvitationService.invite`
  solo mira las cuentas vivas.
- *Cambia a:* **el gestor puede si la baja la hizo un gestor; si la hizo un administrador, decide un administrador.** Es la
  regla que ya rige para reactivar a un suspendido (`AccountManagementPolicy.requireMayReactivate`). Alcanza a gestores,
  docentes y alumnos, no solo a la lista. Un gestor no puede dar de baja alumnos, así que a un alumno lo volvería a
  invitar siempre un administrador.
- La lista y el código no dependen de esto. Si el dueño dice que no, invitar de a uno queda como está hoy.

## Fuera de alcance

1. Rebotes de correo: la bandeja no los conoce. El docente ve quién no activó y vuelve a invitar.
2. Aviso de invitaciones sin usar (estaba apagado) y vigencia del enlace por cohorte: 7 días para todos, como
   ya decidió el dueño.
3. Validar por **legajo**. El legajo lo escribe el alumno y nadie lo comprueba: con el de otro, uno entraría en
   su lugar. Si coincide solo el legajo, queda pendiente y decide el docente.
4. Leer `.xlsx`: se guarda como CSV desde la planilla.
5. Validar de golpe a los que ya estaban pendientes cuando se carga la lista, y volver a inscribir a un
   retirado, que ya se hace con "reinscribir": sigue decidiendo el docente.
6. Términos legales al registrarse: el viejo los exigía (`us/users/services/RegistrationService.java:355`). El
   dueño los dejó para una spec aparte (`docs/specs/identity-altas/spec.md`, decisión 4).
7. Las pantallas.

## Criterios de aceptación

**Archivo**

1. El mismo archivo con coma, con punto y coma, con marca inicial y en Windows-1252 con tildes deja la misma
   lista, con los nombres bien escritos.
2. Un archivo de 10 filas con un correo mal escrito, uno repetido, uno de otro dominio y un nombre que empieza
   con `=`: entran 6 y vuelven 4 errores con número de fila y código, sin repetir el contenido de la celda.
3. Sin una columna obligatoria, con una de más o repetida, vacío, en UTF-16, con una comilla sin cerrar o con
   1.001 filas: 400 y no entra nada. Con más de 256 KB: 413.
4. Nombre de 100 caracteres hangul, correo de 255 y legajo de 30 entran; con uno más, error de fila.
5. Con 349 en la lista y 2 filas nuevas: 409 y no entra ninguna. Dos cargas a la vez no pasan de 350.
6. Subirlo dos veces: la segunda agrega 0. Con `dryRun=true` informa lo mismo y no guarda.
7. Sube quien puede aprobar inscripciones de esa cohorte; el docente de solo lectura, 403; de otra
   organización, 404. Con la cohorte archivada, 409.
19. "Juan (h)", un correo que `identity` rechaza y una celda con un carácter nulo son errores de su fila al importar, con
    el mismo criterio que al invitar de a uno; las demás entran.

**Invitar**

8. Con la cohorte activa, el botón encola a los no invitados; repetirlo no encola dos veces. En borrador, 409.
9. Salen como mucho 20 por minuto **en toda la instalación**, sumando cohortes y organizaciones: el límite del
   proveedor es uno solo. Si la aplicación se corta a la mitad, sigue donde estaba y no se crean dos invitaciones para
   la misma fila. (Un correo repetido es posible: la bandeja entrega al menos una vez.)
10. Un correo sin cuenta crea una pendiente y manda el enlace; uno pendiente recibe un enlace nuevo; un alumno
    activo recibe el aviso de que lo esperan en la cohorte; el correo de un docente no recibe nada y la fila
    queda "no se puede invitar".
11. Volver a invitar a la misma persona: hasta 3 veces cada 15 minutos.
20. Dadas 20 filas que fallan al invitar (por ejemplo, cambió el dominio permitido) delante de una buena, entonces
    quedan en "no se puede invitar", no se reintentan solas, y la buena sale en el minuto siguiente. El docente puede
    volver a encolarlas.
21. Con una cuenta suspendida o dada de baja con ese correo: "no se puede invitar", sin cuenta, enlace ni correo. Con
    solo una invitación anulada, se invita. Si ya la invitaron de nuevo de a uno, vale esa cuenta.
22. *(Pregunta 6, a confirmar por el dueño.)* Un docente dado de baja por un gestor: otro gestor lo vuelve a invitar. Dado de baja por un
    administrador, o por un comando del servidor: el gestor recibe 409 y el administrador lo invita. Lo mismo con un
    alumno. Una invitación anulada la rehace cualquiera de los dos, como hoy.

**Registro propio**

12. En la lista, fuera de la lista, código inventado, cohorte archivada, cuenta ya activa, suspendida o dada de baja,
    y con la cola de pedidos llena: mismo estado, mismo cuerpo, y la respuesta sale antes de buscar nada.
13. En la lista: una cuenta pendiente, un correo y un solo enlace vivo, también con dos pedidos a la vez.
    Fuera de la lista, suspendida o dada de baja: ninguna cuenta ni correo.
14. El cuarto pedido en 15 minutos para un correo es 429, esté o no en la lista.

**Inscripción**

15. Quien activó su cuenta ve la cohorte que lo espera y, al confirmar, queda validado, su cuenta activa y la
    cohorte lista, sin que nadie apruebe. Con legajo en la lista, vale ese. Pasa lo mismo que al aprobarla a mano:
    sale un `StudentEnrolled`, que le abre la cuenta de monedas y vidas.
16. Fuera de la lista, o si coincide solo el legajo: queda pendiente, como hoy.
17. Fila ya usada por otra cuenta, o alumno retirado: no se valida sola. Con la cohorte llena o fuera de fecha:
    409, como hoy.
18. Dos inscripciones a la vez del mismo alumno dejan una. Si mientras confirma su cuenta deja de ser de alumno, no
    queda inscripto.

## Preguntas al dueño

1. **¿Se invita al subir el archivo o con un botón?** *Decidido, 2026-12-24: con un botón, no salen solas.* Deja revisar la
   lista antes de que salgan cien correos. El viejo invitaba al subir.
2. **¿El docente puede armar la lista con nombre y apellido?** *Decidido, 2026-12-24: sí.* Así la persona no los
   escribe. Si la cátedra solo tiene correos, hay que pedir el nombre al activar, y suma una tarea.
3. **¿Cuántos correos deja mandar el proveedor por hora y por día?** *Decidido, 2026-12-24: el tope es de 20 por minuto en
   total para toda la instalación.* No hay tope por hora ni por día; si el proveedor tiene uno diario más bajo que una
   cohorte, hay que revisarlo.
4. **Si un administrador dio de baja o suspendió a alguien y un docente lo pone en su lista, ¿vuelve a entrar?**
   *Decidido, 2026-12-24: no; lo decide el administrador.*
5. **¿El alumno de la lista queda inscripto solo al registrarse, como en el viejo, o confirma?** *Decidido,
   2026-12-24: confirma y ahí escribe su legajo.* Así ve a qué curso entra.
6. **Hoy un gestor puede volver a invitar a alguien dado de baja. ¿Lo dejamos solo para el administrador?** *Decidido por el agente el 2026-12-24 con la opción recomendada, a confirmar por el dueño;
   no frena.* El gestor puede si la baja la hizo un gestor, y si la hizo un
   administrador decide un administrador.
