# Tareas: entrar

Las hace un solo agente, en orden: cada una depende de la anterior. Identificador para el gate:
`identity-entrar/T<n>`.

## T1 — Aislamiento por organización

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/platform/spi/tenant`, `backend/**/platform/infrastructure/persistence`,
  tests de `architecture`, `backend/README.md`
- **No puede tocar:** el resto
- **Qué hacer:** `TenantScope`, resolutor para Hibernate, `@GlobalEntity`, y tres reglas: toda
  entity tiene `@TenantId` o `@GlobalEntity`; la tabla de una entity y las tablas de una migración
  llevan el prefijo de su módulo; no hay SQL nativo en los módulos.
- **Listo cuando:** criterio 15 + `git gate` en verde.
- **Evidencia:** las tres reglas fallando con una rotura puesta a propósito, y el gate verde sin ella.
- **Entregado:** cada regla se rompió una vez y falló, y volvió a pasar al sacar la rotura:
  entity sin `@TenantId` ni `@GlobalEntity`; tabla sin el prefijo `identity_`; `createNativeQuery`,
  `JdbcTemplate`, `@Query(nativeQuery = true)` y `@NativeQuery` dentro de un módulo; una migración
  de `identity` creando una tabla con otro prefijo (`DataOwnershipTest`, `ModuleStructureTest`).
  `TenantScopeTest`: 3 tests.

## T2 — Acceso a los endpoints

- **Depende de:** T1
- **Puede tocar:** `backend/**/platform/spi/security`, `platform/spi/page`,
  `platform/infrastructure/security`, `platform/infrastructure/time`, `platform/api`,
  `platform/spi/error/ProblemType`, tests de
  `platform` y de `architecture`, `application*.yml`
- **Qué hacer:** `AuthenticatedUser`, `RequestAuthenticator`, `CurrentUser`, las tres anotaciones,
  filtro de autenticación, interceptor de acceso (cerrado por defecto), rutas públicas por
  anotación, filtro de `Origin`, regla "todo endpoint declara su acceso".
- **Listo cuando:** criterios 12 y 18 (parte unitaria) + gate verde.
- **Evidencia:** la regla fallando con un endpoint sin anotación; `OriginPolicyTest`.
- **Entregado:** sacando `@Authenticated` de `GET /auth/me`, `CodingConventionsTest
  .todo_endpoint_declara_quien_puede_llamarlo` falla y nombra el método. `OriginPolicyTest`: 9
  tests. Apagando `OriginCheckFilter`, `SesionIT` falla con "expected 403 but was 204".

## T3 — Dominio y datos de identity

- **Depende de:** T1
- **Puede tocar:** `backend/**/identity/domain`, `identity/infrastructure`, `db/migration/identity`,
  tests de `identity`
- **Qué hacer:** organización, cuenta (estados, rol, permisos del rol), sesión, token de
  renovación con su decisión de rotación, política de claves, token de acceso, migración,
  repositorios.
- **Listo cuando:** reglas de la spec cubiertas por tests unitarios + gate verde.
- **Evidencia:** nombres de los tests unitarios y su resultado.
- **Entregado:** `AccountTest` (13), `OrganizationTest` (12), `PasswordPolicyTest` (4),
  `RefreshTokenTest` (4), `JwtAccessTokensTest` (13): todos pasan. No hay test de la tabla de
  permisos por rol: la cubren los criterios 10 y 11 en `CuentasIT`.

## T4 — Entrar, renovar, salir y cuentas

- **Depende de:** T2 y T3
- **Puede tocar:** `backend/**/identity/**`, `testsupport`, tests de `identity`
- **Qué hacer:** servicios y controllers del contrato del plan; autenticador de pedidos;
  organización de prueba con un usuario por rol para los tests de todos los módulos.
- **Listo cuando:** criterios 1 a 11, 13, 14, 16, 17 y 18 + gate verde.
- **Evidencia:** resultado de `SesionIT`, `CuentasIT` y `AislamientoIT`; un login real con `curl`
  contra el backend levantado.
- **Entregado:** `SesionIT` (9), `CuentasIT` (5), `AislamientoIT` (3): pasan. Dos roturas a
  propósito que tienen que hacerlos fallar, y lo hacen: no cerrar la sesión ante el reuso de un
  token de renovación (`SesionIT`, "expected 401 but was 200") y no mirar si la sesión sigue
  abierta (tres tests de `SesionIT`). Con `curl` contra el backend local: login 200 con las dos
  cookies `HttpOnly; SameSite=Strict`, `me` 200, clave equivocada 401, `refresh` 200, logout con
  `Origin` ajeno 403, logout 204 y después `me` 401.

## T5 — Usuarios de prueba y mapa

- **Depende de:** T4
- **Puede tocar:** `backend/**/identity/infrastructure`, `application-local.yml`,
  `docs/mapa-funcionalidades`, `backend/README.md`, `AGENTS.md`
- **Qué hacer:** datos del perfil `local` (organización `demo` y un usuario por rol); archivos del
  mapa.
- **Listo cuando:** criterio 19 + gate verde.
- **Evidencia:** `curl` de login de cada rol contra el backend local.
- **Entregado:** sobre una base vacía el log dice "Datos locales creados: organización 'demo'";
  login 200 de `admin`, `gestor`, `docente` y `alumno` (`@demo.test`), cada uno con su rol y sus
  permisos; el gestor lista cuentas (`totalItems: 4`) y el alumno recibe 403. Los pasos están en
  `docs/mapa-funcionalidades/`.

## T6 — Sesiones guardadas de Playwright

- **Depende de:** T5
- **Puede tocar:** `e2e/`, `.gitignore`, `docs/mapa-funcionalidades`
- **Qué hacer:** proyecto mínimo de Playwright: una preparación que entra por la API con cada rol
  y guarda la sesión, y un test que las usa.
- **Listo cuando:** criterio 20.
- **Evidencia:** salida de la corrida de Playwright.
- **Entregado:** `cd e2e && npx playwright test`: 9 pasan en 2,2 s (4 sesiones guardadas, 4
  pruebas que las usan sin volver a entrar, 1 sin sesión que recibe 401). No se instalaron
  navegadores.

## Después de la revisión

Revisó otro agente (Opus, esfuerzo alto) siguiendo `docs/revision.md`: gate verde en las seis
tareas y cuatro hallazgos, anotados en `docs/fallos.md` y corregidos:

- La regla contra SQL nativo ahora frena todo `java.sql`, `javax.sql` y `org.springframework.jdbc`,
  y las consultas nativas con nombre. `DataOwnershipRulesTest` prueba diez formas de escribirlo.
- La regla de prefijo de las migraciones ve tablas, vistas, secuencias, renombres y nombres con
  esquema. Sus quince casos están en `ModuleStructureTest.la_regla_ve_cada_forma_de_ddl`.
- `ClockConfig` (el reloj que usan los servicios) quedó sumado a lo que T2 puede tocar.
- `CuentasIT` comprueba que el gestor recibe el listado.

De sus dos dudas: se prohibieron los endpoints armados con `RouterFunction` (no llevan anotación
de acceso), y el mapa avisa que los usuarios de `demo` aparecen un instante después de "Started".

## Después del barrido de `challenges` (2026-12-21)

La revisión de `challenges` encontró que renovar decidía el reuso con el token leído fuera de la
transacción, sin bloqueo y con la hora de antes (`carrera-sin-bloqueo`, `docs/fallos.md`).
`SessionService.rotate` ahora bloquea y relee la sesión y el token (`identity.domain.port.RowLocks`) y
decide con la hora de después: dos renovaciones a la vez con el mismo token se ordenan y la segunda
ve el uso de la primera (dentro de los 30 s se acepta, criterio 6; pasados, cierra la sesión,
criterio 7).

- **Test:** `identity.HoraDespuesDelBloqueoIT.una_renovacion_que_espera_a_otra_con_el_mismo_token_ve_su_uso`
  (criterio 7 con la carrera; esta línea decía "6 y 7", y el 6 no tenía test: ver la sección de abajo):
  con el código anterior responde 200 en vez de 401.
- **Contra la app (`local`, `alumno@demo.test`):** dos renovaciones a la vez con el mismo token, 200 y
  200, la sesión abierta y el token marcado una sola vez; lo mismo con la sesión tomada 2 s en `psql`
  para que se encimen (las dos esperan en `pg_stat_activity`). Con el token tomado en `psql`, usado
  hace 28 s y soltado a los 3 s: 401 `session-closed` y la sesión cerrada con `REFRESH_REUSE`.

## Después de la revisión de la hora después del bloqueo (2026-12-21)

- **T4, criterio 6 con la carrera** (`criterio-sin-test`, `docs/fallos.md`):
  `identity.SellosDespuesDelBloqueoIT.dos_renovaciones_a_la_vez_dentro_de_la_gracia_responden_las_dos_200`.
  El test tiene la sesión hasta que las dos renovaciones la esperan: las dos 200, la sesión abierta, el
  token con un solo uso (con la hora de después de esperar). No había un defecto que arreglar, así que
  pasa con el código de hoy; para ver que muerde, se trató la gracia como reuso en `rotate` (`!=
  FIRST` en vez de `== REUSE`): el test falla. Se volvió el archivo a como estaba (mismo md5).
- **T4, criterio 8** (`logout`, `carrera-sin-bloqueo`): la sesión se bloquea antes de tomar la hora;
  `identity.SellosDespuesDelBloqueoIT.salir_mientras_otro_tiene_la_sesion_la_cierra_con_la_hora_de_despues`
  falla con el código anterior (`revoked_at` antes de soltar) y pasa con el arreglo.

## Después de la revisión de `community` (2026-12-21)

- La revisión deshizo cada arreglo de la segunda corrección y vio que
  `SellosDespuesDelBloqueoIT.dos_renovaciones_a_la_vez_dentro_de_la_gracia_responden_las_dos_200` no falla.
  **No puede fallar así:** es el test de un criterio que no tenía test (`criterio-sin-test`), no de un
  arreglo; no hubo código que deshacer. Lo que muestra que muerde es la rotura de arriba (tratar la gracia
  como reuso en `rotate`, `!= FIRST`), con la que falla. No se cambió.
