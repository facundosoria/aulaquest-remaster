# Tareas: parámetros y ajustes de la organización

Identificador para el gate: `administration/T<n>`. T1 va primero y sola: la necesitan también
`courses` y `reporting`. Después, T2 y T3 pueden ir en paralelo; T4 y T5 dependen de ellas.

Las hizo un solo agente (Opus, esfuerzo alto), en orden y en este checkout (`PLAN.md` §11 n.º 45).
El gate corrió una vez por tarea (T1 y T5 dos veces) y quedó verde las siete: entre 36 y 41 s, siempre
"backend completo" porque nada está commiteado. Las cinco tareas tocaron además `PLAN.md` (§11 y
§12) y este archivo, como pidió la coordinación.

## T1 — Permisos declarados por cada módulo

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/platform/spi/security`, `identity/application/SessionIssuer.java`,
  `identity/application/SessionService.java`, tests de `platform` y de `identity`,
  `backend/README.md` (sección "Quién puede llamar a un endpoint")
- **No puede tocar:** el resto de `identity`, `administration`, `courses`, `reporting`
- **Qué hacer:** la interfaz `PermissionGrants` del plan. `identity` junta los permisos de todas
  las implementaciones con los suyos, en los dos lugares donde hoy llama a
  `IdentityPermissions.of`. Un permiso mal formado (`modulo.entidad.accion`) o con un prefijo
  distinto del paquete del módulo que lo declara falla al arrancar. Explicar en el README cómo un
  módulo declara sus permisos.
- **Listo cuando:** `PermissionGrantsTest` en verde, `SesionIT` y `CuentasIT` siguen verdes, gate
  en verde.
- **Evidencia:** salida de `PermissionGrantsTest`; un módulo de sonda (anidado en el test) que da
  un permiso al docente y el `GET /auth/me` del docente que lo muestra.
- **Entregado:** `PermissionGrants` (la interfaz) y `ModulePermissions` (junta y revisa) en
  `platform.spi.security`. `SessionIssuer` los recibe todos al crearse, los revisa y suma los de
  cada módulo a `IdentityPermissions`; `SessionService` usa la misma suma al reconocer el pedido.
  Un permiso mal formado o ajeno lanza al crear el bean: la aplicación no arranca.
  `PermissionGrantsTest` (29, con 19 formas de nombre mal formado y 4 de prefijo ajeno, un proxy
  fuera de los módulos y un `null`), `SessionIssuerTest` (2) y `PermisosDeModulosIT` (1: la sonda
  le da `identity.sonda.probar` al docente y `GET /auth/me` lo muestra; al alumno y al
  administrador no). `SesionIT` y `CuentasIT` siguen verdes. README: cómo declara un módulo sus
  permisos. El formato del nombre y dónde se revisa: `PLAN.md` §11 n.º 52.
- **Roturas a propósito:** sin el chequeo de prefijo fallan 5 de `PermissionGrantsTest`; sin sumar
  los permisos de los módulos fallan `SessionIssuerTest` y `PermisosDeModulosIT`.
- **Cambió respecto del plan:** `SesionIT` comparaba la lista exacta de permisos del administrador;
  ahora compara solo los `identity.*`, porque desde T4 `administration` le suma los suyos.
- **Se amplió lo que puede tocar:** `testsupport/PostgresTestConfiguration.java`, para registrar la
  sonda como bean. Anidada en su test con `@TestConfiguration` habría sido una segunda
  configuración de Spring (`SpringContextBudgetTest`); suelta, un `@Component` de test. La clase de
  la sonda sí vive anidada en `PermisosDeModulosIT`.

## T2 — Reglas de los valores

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/administration/domain/rules`, tests unitarios de esas reglas
- **No puede tocar:** las entities y `domain.port` (son de T3), `api`, `application`,
  `infrastructure`, migraciones
- **Qué hacer:** `ParameterRules` (entero, decimal, booleano, texto, lista, XP por dificultad,
  montos, curva, vidas, tolerancia, dominios) y `SettingRules` (los ocho ajustes), según las
  reglas de la spec. Devuelven la lista de errores; no lanzan.
- **Listo cuando:** criterios 6, 13 (la parte de la regla) y 14 cubiertos por unitarios + gate en
  verde.
- **Evidencia:** nombres de los tests y su resultado; para cada regla, el caso de borde que pasa y
  el que no (por ejemplo `PAR-12` con 10 y con 11 vidas).
- **Entregado:** en `administration/domain/rules`: `ValueType`, `ValueRule` (la regla de cada
  parámetro, leída del JSON del catálogo), `ParameterRules`, `SettingRules`, `RuleError` y
  `Numbers` (compara números sin pasar por `double`). `ParameterRulesTest` (29) y
  `SettingRulesTest` (34) pasan. Bordes, el que pasa y el que no: porcentaje 100/101; entero
  2147483647/2147483648; XP por dificultad 10.000/10.001, 10/11 dificultades, nombre de 32/33;
  montos 2147483647/2147483648; curva 1.000.000/1.000.001 y 10/11 niveles; vidas 10/11 y
  inicial 3/4 con máximo 3; tolerancia 10/10 contra 11/10 y 100/100,5; reportes 366/367 y 1/0;
  formato de fecha de 40/41 caracteres y `yyyy-MM-dd`/`HH:mm`; imagen de 512 KB/512 KB + 1 byte.
  El SVG con contenido activo se prueba de 18 formas (mayúsculas, espacios, `/onload`, `&#106;`,
  `&#x6A;`, tabulador, entidades declaradas…).
- **Roturas a propósito:** sin el chequeo de vidas iniciales mayores que el máximo falla el test de
  vidas; sin resolver las referencias `&#…;` del SVG fallan 4 formas de `javascript:`.
- **Cambió respecto del plan:** la regla no recibe la entity de la definición (es de T3) sino un
  `ValueRule`, que se lee del JSON del catálogo. Decisiones nuevas en `PLAN.md` §11, n.º 48 a 51.

## T3 — Datos y catálogo

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/administration/domain` (menos `domain/rules`),
  `administration/infrastructure`, `db/migration/administration`, tests unitarios de las entities
- **No puede tocar:** las reglas de T2, `api`, `application`
- **Qué hacer:** las cinco tablas del plan en una migración, la siembra del catálogo (24
  parámetros) y de los ocho ajustes, entities y repositorios. `ParameterValue` sube la versión de
  a uno y sabe volver a fábrica.
- **Listo cuando:** `ParameterValueTest` en verde, la aplicación arranca sobre una base vacía y
  las reglas de arquitectura pasan (prefijo, dueño de cada entity, sin SQL nativo) + gate en
  verde.
- **Evidencia:** la consulta del catálogo sembrado (clave, alcance, valor de fábrica) contra la
  base local.
- **Entregado:** `V202612191500__administration_parametros.sql` (cinco tablas, 24 parámetros y 8
  ajustes), entities `ParameterDefinition`, `ParameterValue`, `ParameterChange`,
  `SettingDefinition` y `SettingValue`, sus puertos y repositorios. `ParameterValueTest` (7) pasa;
  la aplicación arranca sobre la base vacía de los tests y Hibernate valida el esquema. Contra la
  base local (`aulaquest-postgres`, después de levantar la app con `local`), `select key, scope,
  kind, default_value from administration_parameter_definition` devolvió las 24 filas de `PAR-01`
  a `PAR-27` (sin 21, 23 ni 25), con `PLATFORM` solo en `PAR-10`, `PAR-11`, `PAR-24` y `PAR-27`, y
  los ocho `SYS-*` con su valor de fábrica.
- **Roturas a propósito:** subir la versión de a dos rompe 4 de `ParameterValueTest`; sacar
  `@GlobalEntity` del catálogo rompe `DataOwnershipTest`.
- **Cambió respecto del plan:** sin `@Version` (ver §11 n.º 46): la fila se bloquea al cambiar. Al
  volver a fábrica la fila no se borra, queda sin valor. El historial guarda también el valor
  anterior (`previous_value`). Los ajustes guardan todo en `jsonb`, sin `value_type`. Sin clave
  foránea a `identity_organization` (n.º 47).

## T4 — Parámetros: servicio, API y puerto

- **Depende de:** T1, T2 y T3
- **Puede tocar:** `backend/**/administration/**`, tests de `administration`
- **No puede tocar:** otros módulos
- **Qué hacer:** servicio de parámetros (vigente, cambiar, volver a fábrica, historial, validar,
  valores por defecto de curso), los endpoints de parámetros del contrato, `Parameters` en el
  `spi` y `PermissionGrants` de `administration`.
- **Listo cuando:** criterios 1 a 11 y 16 a 18 + gate en verde.
- **Evidencia:** resultado de `ParametrosIT`; con `curl` contra el backend local: el administrador
  de `demo` cambia `PAR-13`, ve el historial y lo vuelve a fábrica; el docente recibe 403 al
  cambiarlo.
- **Entregado:** `ParameterService` (implementa `spi.Parameters`), `ParameterController`, sus DTO,
  `ParameterKeys` y `AdministrationPermissionGrants`. `ParametrosIT` (12) pasa: catálogo de fábrica,
  cada valor de fábrica cumple su regla, cambiar/historial/volver a fábrica/409, paginado del
  historial, plataforma 403, cuatro valores inválidos 400 sin cambiar la versión, validar sin
  guardar, 404 (también `PAR-23` y `SYS-01`), valores de curso, permisos por rol (y lo que muestra
  `/auth/me`), dos organizaciones por API y por el puerto (tipos pedidos, tipo equivocado,
  sin organización), y cuatro cambios a la vez dos veces. Con `curl` contra `demo`: `PUT PAR-13`
  200 con `value: 5, version: 2`; historial con la versión 2 (`previousValue: 3`, motivo, quién,
  cuándo) y la 1; `DELETE` 200 con `value: 3, version: 3`; el docente 403 al cambiar y 200 al leer;
  vidas iniciales 4 con máximo 3, 400 con el detalle.
- **Lo que encontró la prueba en local:** la respuesta del `PUT` traía la hora con nanosegundos y el
  historial (la base) con microsegundos. Ahora se trunca a microsegundos y `ParametrosIT` compara
  las dos.
- **Roturas a propósito:** sin el bloqueo de la fila falla el test de cambios a la vez; dejando
  cambiar los de plataforma falla el criterio 5; sin truncar la hora falla el del historial.
- **Cambió respecto del plan:** el historial de la versión 1 se arma al leer (n.º 46). La prueba de
  cambios a la vez mostró que, con la fila ya creada, los cuatro pasan en serie (200 los cuatro);
  el 409 queda para dos primeros cambios a la vez.

## T5 — Ajustes: servicio, API y puerto

- **Depende de:** T4 (comparten `PermissionGrants` y el controller de errores de validación)
- **Puede tocar:** `backend/**/administration/**`, tests de `administration`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos
- **Qué hacer:** servicio y endpoints de ajustes, `OrganizationSettings` en el `spi`, y la entrada
  del mapa de funcionalidades para parámetros y ajustes.
- **Listo cuando:** criterios 12 a 15 + gate en verde.
- **Evidencia:** resultado de `AjustesIT`; con `curl`: el alumno lee los ajustes, el administrador
  cambia `SYS-03` y un logo PNG válido, y un SVG con `<script>` recibe 400.
- **Entregado:** `SettingService` (implementa `spi.OrganizationSettings`, que devuelve
  `spi.SettingsView`), `SettingController` y sus DTO; `administration.settings.write` para el
  administrador. `AjustesIT` (7) pasa: todos los roles leen los ocho, sin sesión 401, `SYS-03`,
  logo (SVG con script y PNG falso 400, PNG 200, `null` lo borra), solo el administrador cambia,
  404 para `SYS-06`, dos organizaciones por API y por el puerto. Con `curl` contra `demo`: el
  alumno lee los ocho; el administrador cambia `SYS-03` a `yyyy-MM-dd` (200, versión 2) y sube un
  PNG (200); un SVG con `<script>` 400 con el detalle; el alumno 403 al cambiar; `null` borra el
  logo (versión 3). Mapa: `parametros.md`, `ajustes.md` y dos filas en el índice.
- **Cambió respecto del plan:** `SettingsView` no lleva logo ni favicon (§11 n.º 53).
- **Roturas a propósito:** darle `settings.write` al docente rompe `AjustesIT` y `ParametrosIT`
  (lo que muestra `/auth/me`); guardar sin validar rompe tres de `AjustesIT`.
- **Se amplió lo que puede tocar:** `backend/README.md`, la línea que dice qué módulos tienen código.
