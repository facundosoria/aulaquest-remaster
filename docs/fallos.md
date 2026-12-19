# Fallos observados

Acá se anota cada vez que una persona o la revisión tienen que corregir a un agente. Sirve para
dos cosas: saber cuándo un fallo se repite (y toca convertirlo en regla) y medir cuánta ayuda
humana necesita cada tarea.

Lo que frena el gate no se anota acá: el gate ya lleva su propio registro.

## Cómo se anota

1. Buscá en la tabla si la clase de fallo ya existe. Si existe, usá el mismo nombre.
2. Agregá una fila al final. Una fila por corrección, no por tarea.
3. Si la clase ya aparecía una vez, esta es la segunda: se convierte en regla, en la capa más alta
   que se pueda (arquitectura, después gate, después `AGENTS.md`), y se anota dónde quedó.

| Columna | Qué va |
|---|---|
| Fecha | `AAAA-MM-DD` |
| Tarea | `<carpeta de la spec>/T<n>`, o `-` si fue un cambio sin spec |
| Clase | Nombre corto y repetible del tipo de fallo. Ej.: `dijo-listo-sin-probar` |
| Qué pasó | Una frase |
| Quién lo vio | `persona` o `revision` |
| Qué se hizo | `corregido`, o `regla: <dónde quedó>` |

## Registro

| Fecha | Tarea | Clase | Qué pasó | Quién lo vio | Qué se hizo |
|---|---|---|---|---|---|
| 2026-12-19 | identity-entrar/T1 | `regla-con-huecos` | La regla contra SQL nativo dejaba pasar `JdbcOperations` y `DataSource.getConnection()` | revision | corregido |
| 2026-12-19 | identity-entrar/T1 | `regla-con-huecos` | La regla de prefijo en migraciones no veía `UNLOGGED`, vistas, secuencias ni `RENAME TO` | revision | regla: una regla que prohíbe algo lleva su propio test con las formas de romperla (`DataOwnershipRulesTest`, `ModuleStructureTest.la_regla_ve_cada_forma_de_ddl`) y `docs/revision.md` lo pide |
| 2026-12-19 | identity-entrar/T2 | `fuera-de-alcance` | Se creó `platform/infrastructure/time/ClockConfig` y ninguna tarea permitía tocar esa carpeta | revision | corregido |
| 2026-12-19 | identity-entrar/T4 | `criterio-sin-test` | El criterio 11 (el gestor recibe el listado) no tenía test: el caso pedía una cuenta por id | revision | corregido |
| 2026-12-19 | identity-segundo-factor/T3 | `hash-adivinable` | El código de seis dígitos se guardaba con SHA-256 sin clave: se invierte en menos de un segundo | revision | corregido (HMAC con clave de la instalación) |
| 2026-12-19 | identity-segundo-factor/T3 | `afirmacion-sin-medir` | La spec decía "no más flojo que el viejo" y se podían probar cuatro veces más códigos | revision | corregido (cinco errores por hora por cuenta, como el viejo) |
| 2026-12-19 | identity-segundo-factor/T3 | `criterio-sin-test` | El criterio 3 no probaba un código equivocado con el desafío abierto | revision | corregido; regla pendiente (segunda vez: ver abajo) |
| 2026-12-19 | identity-segundo-factor/T4 | `criterio-sin-test` | El criterio 20 no probaba que la purga estuviera programada | revision | corregido; regla pendiente |
| 2026-12-19 | identity-segundo-factor/T3 | `criterio-sin-test` | Nada probaba que el segundo factor estuviera prendido por defecto | revision | corregido; regla pendiente |
| 2026-12-19 | identity-segundo-factor/T1 | `comentario-que-miente` | El comentario decía que el log no guardaba direcciones y la traza las traía | revision | corregido |
| 2026-12-19 | identity-segundo-factor/T1-T5 | `fuera-de-alcance` | Se editó `docs/remaster/PLAN.md` y ninguna tarea lo permitía | revision | corregido en `tareas.md`; regla pendiente (segunda vez: ver abajo) |
| 2026-12-19 | administration/T5 | `regla-con-huecos` | El SVG del logo y el favicon se revisaba con expresiones regulares: pasaban `<s:script>`, un `script` de XHTML, `<s:foreignObject>`, `&colon;` y `&Tab;`, y cualquier cosa con un `<svg` en un comentario | revision | regla: AGENTS.md |
| 2026-12-19 | administration/T1 | `regla-con-huecos` | La regla de nombre y prefijo de los permisos revisaba los de los demás módulos y no los de `identity`: uno ajeno o mal formado en `IdentityPermissions.of` dejaba arrancar | revision | regla: AGENTS.md |
| 2026-12-19 | administration/T4 | `entrada-sin-limite` | El historial respondía 500 con `page=21474837&size=100`: `Pages` no acotaba `page*size` y JPA lanzaba | revision | corregido |
| 2026-12-19 | administration/T1-T5 | `fuera-de-alcance` | Las cinco tareas editaron `docs/remaster/PLAN.md` y ninguna lo tenía en "Puede tocar" | revision | regla: AGENTS.md |
| 2026-12-19 | courses/T4 | `regla-perdida-del-viejo` | Desactivar una materia solo miraba sus cohortes activas y activar un borrador no miraba la materia: se desactivaba la materia con un borrador, el borrador se activaba (200) y el alumno se inscribía (201). El viejo no dejaba desactivar con cualquier cohorte sin dar de baja (`CourseBaseService.java:257`) | revision | corregido |
| 2026-12-19 | courses/T5 | `carrera-sin-bloqueo` | Retirar leía la cohorte sin bloquearla: con un archivo en el medio quedaba una cohorte archivada con una inscripción validada retirada después, y `StudentUnenrolled` salía tras `CohortArchived` | revision | corregido |
| 2026-12-19 | courses/T3 | `entrada-sin-limite` | Las columnas de las claves de nombre tenían el largo del nombre, y en hangul la clave (NFD) sale hasta tres veces más larga: PostgreSQL la rechazaba y el `catch` de `DataIntegrityViolationException` respondía 409 "nombre en uso" a un nombre válido | revision | regla: AGENTS.md ("Cómo se trabaja", n.º 8) |
| 2026-12-19 | courses/T4 | `afirmacion-sin-medir` | La tabla "Quién puede qué" de la spec y la decisión 59 de `PLAN.md` decían que el viejo no dejaba al administrador aprobar, rechazar, retirar ni cargar la condición final sin papel; sí lo dejaba (`CohortMembershipResolver.java:124` y `:131-133`) | revision | regla: AGENTS.md ("Cómo se trabaja", n.º 9) |
| 2026-12-19 | courses/T1 | `fuera-de-alcance` | Se tocó `identity/domain/port/Accounts.java` (sumó `findByIdIn`) y la tarea decía "No puede tocar: el resto de `identity`" | revision | corregido en `tareas.md`: T1 ya lo anotaba en "Se amplió lo que puede tocar" (sin eso, `findAll` hacía una consulta por cuenta, y nadie más trabajaba en `identity`), pero lo hizo sin avisar antes; la sección "Después de la revisión" lo deja dicho |
| 2026-12-19 | reporting/T6 | `criterio-sin-test` | Seis reglas sin un test que fallara al romperlas: cambiar un umbral reinicia la ventana; la evaluación mira si el umbral sigue prendido con la fila bloqueada; cerrar a mano bloquea el umbral y borra la ventana; borrar un umbral cierra sus alertas; el umbral de una cohorte archivada se evalúa | revision | regla: AGENTS.md |
| 2026-12-19 | reporting/T6 | `carrera-sin-bloqueo` | La evaluación tomaba la hora al empezar la organización y medía el indicador antes de bloquear el umbral: si esperaba a otra evaluación, aplicaba la hora y el valor de antes de esperar | revision | regla: AGENTS.md |
| 2026-12-19 | reporting/T2 | `valor-cambiado-sin-avisar` | Una duración de `15.5` minutos se guardaba como 15 (Jackson convierte un número con decimales a entero) y el endpoint respondía 201 | revision | corregido |
| 2026-12-19 | reporting/T4 | `fuera-de-alcance` | Se tocó `identity/domain/port/Organizations.java` (sumó `findIdsByStatus`) y la tarea decía "No puede tocar: el resto de `identity`". Lo anotó en "Se amplió lo que puede tocar", pero sin avisar antes: el mismo caso que `courses/T1` | revision | regla: AGENTS.md |

**Clases que ya se repiten y esperan su regla** (anotado el 2026-12-19, sin resolver: lo decide el
dueño):

- `criterio-sin-test` (cuatro veces). La regla más alta posible sería un test de arquitectura que
  exija que cada criterio de cada `spec.md` esté citado por al menos un test. No se escribió: obliga
  a marcar los 38 criterios de las dos specs y no prueba que el test muerda. Lo barato: que la
  plantilla de `tareas.md` pida, en "Evidencia", el test de cada criterio, y que `docs/revision.md`
  pida romper cada criterio. Las dos son archivos del kit: no se tocaron.
- `fuera-de-alcance` (tres veces). Se puede comprobar solo con un commit por tarea: el gate compara
  los archivos del commit con el "puede tocar". Hoy no hay commits.

**Reglas escritas después de la revisión de `administration`** (2026-12-19), en `AGENTS.md`,
"Cómo se trabaja":

- `fuera-de-alcance` (cuatro veces; dos por `PLAN.md`): toda tarea puede anotar en `PLAN.md` §11 y
  §12 y en el `tareas.md` de su spec. Lo demás fuera de "Puede tocar" sigue siendo un fallo.
- `regla-con-huecos` (cuatro veces): una regla de seguridad se escribe con un parser o con la lista
  de lo permitido, y pasa por un solo punto que revisa todo, también lo del propio módulo.

**Reglas escritas después de la revisión de `courses`** (2026-12-19), en `AGENTS.md`, "Cómo se
trabaja" (las escribió la coordinación):

- `entrada-sin-limite` (dos veces): n.º 8, toda entrada de afuera tiene tope y la columna alcanza
  para el valor ya normalizado, con un test en el largo máximo.
- `afirmacion-sin-medir` (dos veces): n.º 9, lo que una spec o `PLAN.md` §11 dice del sistema viejo
  cita archivo y línea.
