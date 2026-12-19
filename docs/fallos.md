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

**Clases que ya se repiten y esperan su regla** (anotado el 2026-12-19, sin resolver: lo decide el
dueño):

- `criterio-sin-test` (cuatro veces). La regla más alta posible sería un test de arquitectura que
  exija que cada criterio de cada `spec.md` esté citado por al menos un test. No se escribió: obliga
  a marcar los 38 criterios de las dos specs y no prueba que el test muerda. Lo barato: que la
  plantilla de `tareas.md` pida, en "Evidencia", el test de cada criterio, y que `docs/revision.md`
  pida romper cada criterio. Las dos son archivos del kit: no se tocaron.
- `fuera-de-alcance` (tres veces). Se puede comprobar solo con un commit por tarea: el gate compara
  los archivos del commit con el "puede tocar". Hoy no hay commits.
