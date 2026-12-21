# Fallos observados

Acá se anota cada vez que una persona o la revisión tienen que corregir a un agente. Sirve para
dos cosas: saber cuándo un fallo se repite (y toca convertirlo en regla) y medir cuánta ayuda
humana necesita cada tarea. Sirve también para medir a la revisión (cuántos de sus hallazgos se
aceptan) y los merges que después necesitaron arreglo.

Lo que frena el gate no se anota acá: el gate ya lleva su propio registro.

## Cómo se anota

1. Buscá en la tabla si la clase de fallo ya existe. Si existe, usá el mismo nombre.
2. Agregá una fila al final. Una fila por corrección, no por tarea. Todo hallazgo de la revisión
   se anota, aceptado o no.
3. Si la clase ya aparecía una vez, esta es la segunda: se convierte en regla, en la capa más alta
   que se pueda (arquitectura, después gate, después `AGENTS.md`), y se anota dónde quedó.

| Columna | Qué va |
|---|---|
| Fecha | `AAAA-MM-DD` |
| Tarea | `<carpeta de la spec>/T<n>`, o `-` si fue un cambio sin spec |
| Clase | Nombre corto y repetible del tipo de fallo. Ej.: `dijo-listo-sin-probar` |
| Qué pasó | Una frase |
| Quién lo vio | `persona`, `revision` o `despues-del-merge` (el fallo apareció con el cambio ya mergeado) |
| Qué se hizo | `corregido`, `regla: <dónde quedó>` o `descartado: <motivo>` (hallazgo de la revisión que no se aceptó) |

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
| 2026-12-19 | economy/T4 | `carrera-sin-bloqueo` | El bloqueo de la cuenta devolvía la entity ya cargada en la transacción, con el saldo de antes de esperar: con un `EconomyAccounts.find` antes, dos cobros de 60 sobre 100 pasaban (saldo 40, el libro en -20) | revision | corregido: el bloqueo relee la fila (`AccountLocks`) y `find` es una proyección (`LibroIT.un_cobro_relee_la_cuenta_aunque_quien_cobra_ya_la_haya_leido`). Regla existente (`AGENTS.md`, "Cómo se trabaja" n.º 10); se repite |
| 2026-12-19 | economy/T8 | `idempotencia-con-huecos` | Un intento sin vida en juego (desaprobado, aprobado con 0 o con el premio cortado en el máximo) no dejaba rastro y se podía volver a liquidar: la segunda vez cobraba el premio | revision | corregido: cada liquidación deja constancia (`economy_settlement`, n.º 122), con un test por camino en `VidasEnJuegoIT` |
| 2026-12-19 | economy/T7 | `transaccion-que-se-espera` | Liberar una reserva y después mover en la misma transacción se trababa para siempre: la reapertura en `REQUIRES_NEW` esperaba el bloqueo que tenía su propio hilo | revision | corregido: reabrir va en la transacción de quien llama (n.º 123); `CuentaAseguradaIT.liberar_y_despues_mover_en_la_misma_transaccion_reabre_sin_trabarse`, con tiempo límite |
| 2026-12-19 | economy/T7 | `carrera-sin-bloqueo` | Un primer uso cruzado con un retiro dejaba abierta la cuenta del retirado: preguntaba a `courses` sin orden contra el retiro, y el oyente del retiro pasaba antes de que la cuenta existiera | revision | corregido: `CohortMemberships.confirmStudying` con la cohorte en `FOR SHARE` (n.º 124); `CuentaAseguradaIT.el_primer_uso_espera_al_retiro_en_curso_y_no_abre_la_cuenta_del_retirado`. Regla existente (n.º 10); se repite |
| 2026-12-19 | economy/T3 | `regla-perdida-del-viejo` | El alumno retirado volvía a ver su cuenta cuando se archivaba la cohorte; el viejo pedía que la cuenta estuviera activa al archivar (`GatewayCourseAuthorizationAdapter.java:144-152`), y la decisión 118 citaba otra línea (`:63`) | revision | corregido: `withdrawn_at_archive` (n.º 125, migración nueva), `CuentasEconomiaIT.el_retirado_no_ve_su_cuenta_despues_del_archivo`; 118 y el mapa corregidos. Segunda vez (ver abajo) |
| 2026-12-19 | economy/T3-T6 | `criterio-sin-test` | Tres decisiones de §11 sin un test que fallara al romperlas: 98 (orden de bloqueo de un ajuste), 105 (el archivo libera las reservas) y 117 (orden de los listados) | revision | corregido: `AjustesIT.dos_ajustes_cruzados_a_la_vez_no_se_traban`, `VidasEnJuegoIT.archivar_la_cohorte_libera_las_vidas_en_juego`, `CuentasEconomiaIT.los_listados_van_del_mas_nuevo_al_mas_viejo`, cada uno con su rotura. Regla existente (n.º 10); se repite |
| 2026-12-19 | economy/T4 | `idempotencia-con-huecos` | Vidas compradas con una referencia ya usada y otra cantidad devolvían el asiento viejo; el cobro con otro monto ya respondía 409 (n.º 112) | revision | regla: AGENTS.md ("Cómo se trabaja", n.º 10). Corregido: 409 (n.º 127), `EconomiaSpiIT.las_vidas_con_la_misma_referencia_y_otra_cantidad_no_se_acreditan`. Segunda vez en la misma revisión (ver abajo) |
| 2026-12-19 | economy/T5, T8 | `unico-sin-organizacion` | El `grantId` y el `attempt_id`, que pone quien llama, eran únicos en toda la base: la organización B recibía 409 con un id que ya había usado A, y así sabía que existía | revision | corregido: únicos por organización con una migración nueva (n.º 126), `AislamientoEconomiaIT.un_id_que_ya_uso_otra_organizacion_vale_como_nuevo`. Clase nueva |
| 2026-12-19 | economy/T5 | `regla-perdida-del-viejo` | Anular un ajuste no miraba si la cohorte estaba archivada; el viejo sí (`CoinGrantVoider.java:85-87`): con el aviso del archivo perdido, la anulación pasaba | revision | regla: AGENTS.md ("Cómo se trabaja", n.º 9). Corregido: 409 después de la idempotencia (n.º 129), `AjustesIT.con_la_cohorte_archivada_no_se_anula`. Tercera vez (ver abajo) |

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

**Después de la revisión de `economy`** (2026-12-19; resuelto: las dos clases que tocaba convertir
quedaron como regla en `AGENTS.md`, "Cómo se trabaja", n.º 9 y n.º 10):

- `carrera-sin-bloqueo` y `criterio-sin-test` ya tenían regla (`AGENTS.md`, "Cómo se trabaja" n.º
  10) y se repitieron, dos veces y una.
- `regla-perdida-del-viejo` va por la tercera vez (`courses/T4` y dos en `economy`): toca convertirla
  en regla.
- `idempotencia-con-huecos` aparece dos veces en la misma revisión: el mismo pedido repetido con otros
  datos o sin nada que lo registre. Toca convertirla en regla.
- `transaccion-que-se-espera` y `unico-sin-organizacion` son clases nuevas.
