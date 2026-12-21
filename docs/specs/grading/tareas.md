# Tareas: cola de corrección y ejecución aislada del código de los alumnos

Identificador para el gate: `grading/T<n>`. T1, T2 y T3 no dependen entre sí y pueden ir en
paralelo. T4 a T6 van de a una: comparten `grading/application` y `grading/api`. T7 (el worker) no
toca `backend/` y puede ir en paralelo con T4 a T6 una vez fijado el contrato del worker (T5 lo
implementa del lado del monolito), pero **no empieza sin la decisión del dueño** sobre dónde vive su
código y cómo entra al gate (`plan.md`, huecos n.º 1). T8 espera además a la tarea de `practical`
que implementa `GradingSources` y encola.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`). Si una tarea necesita tocar algo fuera de "Puede tocar", avisa antes de hacerlo
(`fuera-de-alcance`).

## T1 — Regla: el backend no ejecuta código

- **Depende de:** ninguna
- **Puede tocar:** `backend/src/test/java/com/aulaquest/architecture/CodingConventionsTest.java`
  (una regla nueva), `backend/src/test/java/com/aulaquest/architecture/probes` (las clases de
  prueba de la regla)
- **No puede tocar:** `backend/src/main`, `grading`, las demás reglas
- **Qué hacer:** una regla de ArchUnit sobre `backend/src/main`: ninguna clase usa
  `java.lang.ProcessBuilder`, llama a `Runtime.exec` (cualquier sobrecarga), ni depende de
  `com.github.dockerjava..` ni de `org.testcontainers..`. Su propio test, con una clase de prueba por
  forma de romperla (`new ProcessBuilder`, `Runtime.getRuntime().exec(String)`,
  `exec(String[])`, un import de docker-java, uno de Testcontainers), que comprueba que la regla
  falla con cada una (como `DataOwnershipRulesTest`, `docs/fallos.md`, `regla-con-huecos`).
- **Listo cuando:** criterio 19 + gate en verde con el backend completo (la regla pasa hoy).
- **Evidencia:** nombres de los tests; la salida de la regla fallando contra cada clase de prueba.
  Rotura a propósito: sacar `Runtime.exec` de la regla (falla su test).

- **Entregado** (opus-5.5-alto, 2026-12-21): la regla `CodingConventionsTest.el_backend_no_ejecuta_codigo`
  y sus sondas en `architecture/probes/CodeExecutionProbes.java`.
  - Tests: criterio 19 → `CodingConventionsTest.el_backend_no_ejecuta_codigo` (sobre `backend/src/main`,
    pasa hoy) y `CodingConventionsTest.cada_forma_de_ejecutar_codigo_rompe_la_regla`, una sonda por forma:
    `new ProcessBuilder(…).start()`, `ProcessBuilder.startPipeline`, `Runtime.exec(String)`,
    `exec(String[])`, `exec(String[], String[], File)`, `exec` dentro de una lambda, la referencia a método
    `Runtime.getRuntime()::exec`, docker-java (`DockerClient`) y Testcontainers (`GenericContainer`); el
    contrario, `el_codigo_que_no_ejecuta_nada_no_la_rompe`. Los dos tests de la regla son métodos JUnit de
    `CodingConventionsTest` (el motor de ArchUnit corre los `@ArchTest` y el de JUnit los `@Test` de la
    misma clase): la regla es un campo de esa clase, que no es pública, y la tarea no deja sumar otro
    archivo en `architecture/`.
  - Además de lo que pide la tarea, la regla prohíbe compilar o evaluar código dentro de la JVM
    (`javax.tools`, `javax.script`, `jdk.jshell`), con dos sondas más (`ConCompiladorEnLaJvm`,
    `ConMotorDeScripts`): correr el código de un alumno en el proceso del monolito es peor que lanzar un
    proceso. Lo que no ve: una clase armada por reflexión con su nombre en un texto
    (`Class.forName("java.lang.ProcessBuilder")`).
  - La regla fallando contra cada sonda (el detalle de ArchUnit), en
    `D:\dev-cache\tmp\grading\T1-regla-contra-sondas.txt`; por ejemplo, la referencia a método:
    `Method <…ConReferenciaDeMetodoARuntimeExec.run()> references method <java.lang.Runtime.exec([Ljava.lang.String;)>`.
  - Rotura: sacar `.orShould().accessTargetWhere(esRuntimeExec())` → fallan 5 casos de
    `cada_forma_de_ejecutar_codigo_rompe_la_regla` (las tres sobrecargas, la lambda y la referencia).
  - Gate: verde, backend completo, 211 s (`D:\dev-cache\tmp\grading\gate-T1.txt`).

## T2 — Reglas puras y perfiles

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/grading/domain/rules`, `grading/spi/GradingProfile.java`, sus tests
  unitarios
- **No puede tocar:** el resto de `grading` (T3 trabaja en paralelo en `domain` e
  `infrastructure`)
- **Qué hacer:** `GradingProfile` con los cuatro perfiles y sus límites (`plan.md`, "Entre
  módulos"); `RequestLimits` (requester, clave, referencias, tiempo y memoria contra el perfil, plan
  de corrida como objeto JSON de hasta 256 KiB, hash de los datos para "la misma clave con otros
  datos"); `ResultLimits` (resultado, motivo solo con `REJECTED`, hasta 50 suites, `suiteId` hasta
  100, puntos de 0 a 1.000.000 con dos decimales y `earned ≤ max`, `passed ≤ total ≤ 100.000`,
  salidas de hasta 64 KiB en UTF-8); `Lease` (32 bytes al azar en base64url, su SHA-256, vencimiento
  = tiempo + 150 s); `BoundedCopy` (copia contando bytes y corta al pasar el tope).
- **Listo cuando:** `RequestLimitsTest`, `ResultLimitsTest`, `LeaseTest` y `BoundedCopyTest` en
  verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: referencia de 500 caracteres en hangul sí y 501
  no; tiempo igual al máximo del perfil sí y uno más no; plan de 256 KiB sí y uno más no; un JSON que
  es una lista no; salida de 64 KiB en UTF-8 sí y un byte más no; 50 suites sí y 51 no; copia de
  10 MiB entera y de 10 MiB + 1 cortada. Rotura a propósito: comparar la salida en caracteres en vez
  de bytes (falla `ResultLimitsTest` con texto de más de un byte).

- **Entregado** (opus-5.5-alto, 2026-12-21): `grading.spi.GradingProfile` y, en `grading/domain/rules`,
  `RequestLimits`, `ResultLimits`, `Lease`, `BoundedCopy` y `Texts` (lo que comparten).
  - Tests y bordes: `RequestLimitsTest` → `la_referencia_llega_a_500_caracteres_en_hangul_y_no_a_501`,
    `la_clave_llega_a_100_caracteres_en_hangul_y_no_a_101`,
    `el_tiempo_y_la_memoria_van_del_minimo_al_maximo_del_perfil` (cada perfil: el máximo sí, uno más no; el
    mínimo sí, uno menos no), `el_plan_de_corrida_llega_a_256_kib_y_no_a_un_byte_mas`,
    `el_plan_de_corrida_se_mide_en_bytes_y_no_en_caracteres`, `el_plan_de_corrida_tiene_que_ser_un_objeto_json`
    (una lista, un texto, un número, `null`, vacío, dos objetos, basura después, una clave repetida, comillas
    simples, un sustituto suelto), `el_hash_cambia_con_cualquier_dato_y_no_con_el_tiempo_por_defecto_escrito`;
    `ResultLimitsTest` → `llega_a_50_suites_y_no_a_51`, `la_salida_llega_a_64_kib_en_utf8_y_no_a_un_byte_mas`,
    `la_salida_se_mide_en_bytes_y_no_en_caracteres` (hangul y emojis), `la_salida_se_mide_ya_normalizada`,
    `los_puntos_van_de_0_a_un_millon_con_dos_decimales`, `las_aprobadas_no_pasan_las_totales_ni_las_totales_100000`,
    `el_id_de_la_suite_lleva_los_caracteres_del_viejo`, `el_motivo_va_solo_con_rejected_y_ahi_es_obligatorio`,
    `un_timeout_o_memory_limit_guarda_sus_puntos_parciales` (parte pura del 15); `LeaseTest` (43 caracteres
    base64url, SHA-256, vence a los segundos del trabajo + 150, lo que no tiene forma de lease no llega a la
    base, comparación en tiempo constante); `BoundedCopyTest` → `diez_mib_justos_se_copian_enteros`,
    `diez_mib_y_un_byte_se_cortan_en_el_tope`, `un_flujo_sin_fin_deja_de_leerse_en_el_tope_mas_uno`.
  - Roturas: comparar la salida en caracteres (`normalized.length()`) → fallan
    `ResultLimitsTest.la_salida_se_mide_en_bytes_y_no_en_caracteres` y `la_salida_se_mide_ya_normalizada`;
    aceptar como plan cualquier JSON y no solo un objeto → fallan 5 casos de
    `RequestLimitsTest.el_plan_de_corrida_tiene_que_ser_un_objeto_json`.
  - Además de la tarea (del viejo, anotado en `plan.md`, "Diferencias"): los mínimos de tiempo y memoria de
    cada perfil (`sbx-mig/V60__add_grading_profile_minimum_limits.sql:5-8`). Queda para el dueño: la spec
    pone 50 suites y el viejo aceptaba 100 en el plan de corrida.
  - Se amplió lo que puede tocar: `docs/specs/grading/plan.md` (sección "Diferencias"), lo pide la tarea del
    coordinador ("cada diferencia con el sistema viejo se anota en `plan.md`").
  - Gate: verde, backend completo, 196 s (`D:\dev-cache\tmp\grading\gate-T2.txt`).

## T3 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/grading/domain` (menos `domain/rules`), `grading/infrastructure`,
  `db/migration/grading`, tests unitarios de las entities; en `grading/spi`, solo `JobStatus` y
  `Outcome`
- **No puede tocar:** `domain/rules` y `GradingProfile` (T2), `api`, `application`, el resto de `spi`
- **Qué hacer:** la migración con las tres tablas del plan, sus `CHECK`, el único, los índices y la
  fila del candado; las entities `GradingJob` (`@TenantId`), `QueueEntry` y `QueueLock`
  (`@GlobalEntity`); `GradingJob` sabe terminar una sola vez (`DONE` con resultado o `INFRA_FAILED`)
  y `QueueEntry` sabe tomarse, devolverse y vencer; los puertos en `domain/port`, con el candado, la
  entrada y el trabajo bloqueados (`PESSIMISTIC_WRITE`), el más viejo en cola de unos perfiles, los
  leases vencidos, y los cupos (en cola en total, sin terminar por alumno).
- **Listo cuando:** `GradingJobTest` y `QueueEntryTest` en verde; la aplicación arranca sobre la base
  vacía; `DataOwnershipTest` acepta las dos tablas globales + gate en verde.
- **Evidencia:** nombres de los tests; `\d grading_queue_entry` y `select * from grading_queue_lock`
  en la base local. Rotura a propósito: dejar que `GradingJob` termine dos veces (falla
  `GradingJobTest`).

- **Entregado** (opus-5.5-alto, 2026-12-21): `db/migration/grading/V202612192700__grading_cola.sql`;
  `GradingJob` (`@TenantId`), `QueueEntry` y `QueueLock` (`@GlobalEntity`), `EntryStatus`, `ProfileConverter`,
  `SuitesJson`; `spi.JobStatus` y `spi.Outcome`; los puertos `Jobs`, `QueueEntries` y `RowLocks` (candado de la
  cola, entrada y trabajo bloqueados con `PESSIMISTIC_WRITE` y releídos, como `community.CommunityRowLocking`) y
  sus repositorios en `infrastructure`.
  - Tests: `GradingJobTest` (nace en cola; termina una sola vez con el resultado del worker, rechazado por el
    monolito o como falla de infraestructura; vuelve a la cola una vez; no se toma una tercera vez) y
    `QueueEntryTest` (se toma con un lease que vale hasta su vencimiento; vencida la primera vez vuelve sin lease,
    la segunda se cierra; cerrada por un resultado recuerda el lease; una nueva siempre se inserta).
    `DataOwnershipTest` y `ModuleStructureTest` pasan con las dos tablas globales (`verify -Dmodulo=grading`,
    48 s). La aplicación arranca sobre la base vacía: `AulaQuestApplicationIT` en el mismo verify, y en local
    contra un PostgreSQL propio en el puerto 5443 (`/actuator/health` en `UP`).
  - `\d grading_queue_entry`, `select * from grading_queue_lock` (una fila, `id = 1`) y la fila de Flyway, en
    `D:\dev-cache\tmp\grading\T3-base-local.txt`.
  - Rotura: sacar `require(RUNNING)` de `GradingJob.finish` → fallan `GradingJobTest.no_termina_dos_veces`,
    `rechazado_por_el_monolito_queda_done_sin_hash_y_no_acepta_resultado` y `sin_tomar_no_termina`.
  - Diferencias con el plan (anotadas en `plan.md`, "Diferencias"): `run_plan` es `text` y no `jsonb`; la entrada
    no se borra al terminar, queda `CLOSED`; el trabajo suma `result_hash`, `worker_id` y `duration_ms`; los
    hashes son `varchar(64)` (con `char(64)` la validación de Hibernate no arranca).
  - Escrituras con `@Transactional`: ninguna en esta tarea (solo entities y puertos; las escrituras llegan en T4
    y T5).
  - Gate: verde, backend completo, 243 s (`D:\dev-cache\tmp\grading\gate-T3.txt`).

## T4 — `spi` y encolar

- **Depende de:** T2, T3
- **Puede tocar:** `backend/**/grading/**`, `platform/spi/error/ProblemType.java` (solo una sección
  grading nueva), `testsupport/PostgresTestConfiguration.java` (solo el `GradingSources` de prueba, con
  `requester` `prueba`, programable por referencia: contenido, tamaño o falla; y una sonda que
  encola dentro de una transacción de prueba), tests de `grading`
- **No puede tocar:** otros módulos
- **Qué hacer:** todo `grading.spi` del plan, con su `package-info` (qué lanza cada método, en qué
  transacción corre, que `GradingSources.open` se llama sin transacción); `GradingQueue.submit`
  (`MANDATORY`, topes, candado de la cola, cupos, repetido, `grading-request-mismatch`);
  `GradingJobs`; el arranque falla con dos `GradingSources` del mismo nombre; `GradingFinished`; los
  tipos de error del plan.
- **Listo cuando:** criterios 1 a 6 y 16 + gate en verde.
- **Evidencia:** resultado de `EncolarIT` y `CuposIT`; la salida de la carrera del criterio 5 (entra
  uno, el otro 429). Roturas a propósito: contar los cupos sin tomar el candado (la carrera deja 4
  sin terminar) y aceptar la misma clave con otros datos (falla el 2).

- **Entregado** (opus-5.5-alto, 2026-12-21): `grading.spi` (`GradingRequest`, `GradingTicket`, `GradingQueue`,
  `GradingJobs`, `GradingJobView`, `SuiteResult`, `GradingSources`, `event.GradingFinished`, con su
  `package-info`); `application.GradingQueueService`, `GradingJobsService`, `JobViews` y `SourcesDirectory`; la
  sección grading de `ProblemType` (seis tipos: los cinco del plan y `grading-source-unavailable` 502, que usa
  T5); en los tests, `FuentesDePrueba` (registrado en `PostgresTestConfiguration`) y la sonda `grading/Cola.java`.
  - Criterio 1, `comprobado`: `EncolarIT.un_pedido_valido_queda_en_cola_y_el_mismo_otra_vez_devuelve_el_mismo_trabajo`
    (y `la_misma_clave_en_otra_organizacion_es_otro_trabajo`).
  - Criterio 2, `comprobado`: `EncolarIT.la_misma_clave_con_otros_datos_es_409_y_nada_cambia`. Rotura: tratar
    como repetido aunque el hash sea otro → falla en `EncolarIT.java:77`.
  - Criterio 3, `comprobado`: `EncolarIT.un_pedido_fuera_de_los_topes_lanza_y_no_deja_nada` y
    `en_el_maximo_de_cada_tope_entra_y_se_guarda_entero` (clave de 100 y referencias de 500 en hangul y emoji,
    plan de 262.144 bytes justos, tiempo y memoria máximos); los bordes de cada tope en `RequestLimitsTest` (T2).
  - Criterio 4, `comprobado`: `CuposIT.un_alumno_con_3_sin_terminar_recibe_429_al_cuarto`,
    `el_cupo_del_alumno_es_de_su_organizacion` y `con_100_esperando_en_la_instalacion_el_siguiente_recibe_429`
    (vacía la cola antes y después: es de toda la instalación).
  - Criterio 5, `comprobado`: `CuposIT.dos_pedidos_a_la_vez_con_2_sin_terminar_entra_uno_solo`, con dos
    transacciones reales: la primera encola y espera con el candado tomado; la segunda queda esperando el candado
    (el test lo ve en `pg_stat_activity`); al confirmar la primera, la segunda recibe 429 `grading-busy` y quedan
    3 sin terminar. Rotura: tomar el candado después de contar → falla en `CuposIT.java:140` ("Expecting code to
    raise a throwable": entran los dos y quedan 4).
  - Criterio 6, `comprobado`: `EncolarIT.fuera_de_una_transaccion_no_encola`,
    `si_la_transaccion_de_quien_encola_se_deshace_no_queda_trabajo` y `sin_organizacion_en_el_hilo_no_encola`.
  - Criterio 16, `comprobado` en lo que existe en T4 (el estado; el resultado llega con T5):
    `EncolarIT.su_organizacion_ve_el_trabajo_y_otra_no`.
  - Dos `GradingSources` con el mismo nombre frenan el arranque: `SourcesDirectoryTest` (tres casos).
  - Escrituras con `@Transactional`: `GradingQueueService.submit` (`MANDATORY`) bloquea la fila 1 de
    `grading_queue_lock` y la relee; después busca el repetido, cuenta los cupos y toma la hora. Los dos
    `GradingJobsService` son de solo lectura.
  - Diferencias con el viejo (anotadas en `plan.md`, "Encolar (T4)"): el cupo cuenta trabajos sin terminar y no
    entregas distintas; el 502 se suma acá; la sonda vive en los tests de `grading`.
  - `verify -Dmodulo=grading`: 55 s. Gate: `D:\dev-cache\tmp\grading\gate-T4.txt`.

## T5 — API del worker y vencimiento del lease

- **Depende de:** T4
- **Puede tocar:** `backend/**/grading/**`, `backend/src/main/resources/application*.yml` (solo la
  propiedad de la credencial del worker: sin valor en `application.yml`; en `local`, de una
  variable), la propiedad de la credencial en la configuración única de los tests, tests de
  `grading`
- **No puede tocar:** otros módulos, `platform`
- **Qué hacer:** `WorkerGate` (un `HandlerInterceptor` para `/api/v1/grading/worker/**`: credencial
  y lease, plan "Enfoque"); al arrancar, una credencial configurada de menos de 32 caracteres frena
  la aplicación; los cuatro endpoints del worker (pedir trabajo con el candado de la cola; bajar el
  código y las pruebas en flujo, fuera de transacción, con `BoundedCopy` y `SOURCE_TOO_LARGE`;
  mandar el resultado con el cuerpo acotado a 1 MiB, repetido igual, `grading-job-closed`);
  `LeaseExpirySweep` cada minuto (devolver una vez, `INFRA_FAILED` la segunda, un error no frena a
  los demás); `GradingFinished` al terminar. Medir pedir trabajo con 100 en cola y 4 workers.
- **Listo cuando:** criterios 7 a 15 + gate en verde.
- **Evidencia:** resultado de `WorkerApiIT`, `RepartoConcurrenteIT` y `LeaseIT`; la medición
  (anotada en `PLAN.md` §12). Con `curl` contra la app levantada en `local` (con la credencial de
  una variable): sin credencial 401; pedir trabajo con la cola vacía 204. Roturas a propósito:
  registrar el interceptor para un prefijo que no cubre `/result` (falla el 7 o el 10), repartir sin
  el candado (la carrera da el mismo trabajo a los dos) y no devolver a la cola al vencer (falla el
  14).

## T6 — API del personal, aislamiento, mapa y cierre del backend

- **Depende de:** T5
- **Puede tocar:** `backend/**/grading/**` (menos `spi`), tests de `grading`,
  `docs/mapa-funcionalidades`
- **No puede tocar:** otros módulos
- **Qué hacer:** `GradingAccess` (una sola clase) y los dos permisos con su `PermissionGrants`;
  `GET /profiles` y `GET /jobs`; `AislamientoGradingIT` completo (cada endpoint del personal, el
  `spi` y el worker, que nunca ve un trabajo de otra organización salvo por su lease); la entrada del
  mapa (`correccion-automatica.md`) y su fila en el `README`; medir
  `./mvnw verify -Dmodulo=grading`.
- **Listo cuando:** criterios 16 a 18 + todos los de T1 a T5 siguen verdes + gate en verde con el
  backend completo.
- **Evidencia:** resultado de `ConsultaGradingIT`, `AislamientoGradingIT` y `GradingAccessTest`
  (la tabla "Quién puede qué" con los permisos reales de cada rol); tiempo del gate y del módulo
  (anotado en `PLAN.md` §12). Rotura a propósito: listar trabajos sin el filtro de la organización
  (falla el 18).

## T7 — El worker y su prueba hostil

- **Depende de:** T5 (el contrato del worker en el monolito) y la decisión del dueño sobre dónde vive
  el worker y su paso en el gate (`plan.md`, huecos n.º 1)
- **Puede tocar:** la carpeta que decida el dueño (propuesta: `grader/`), y `scripts/gate.pasos` solo
  si el dueño pide el paso "grader" en esta tarea
- **No puede tocar:** `backend/`, `services/` (se lee y se copia; no se modifica), los archivos
  restaurados sin anonimizar tal cual (`PLAN.md` §3)
- **Qué hacer:** el worker del plan ("Worker (fuera del backend)"): copiar y anonimizar de
  `services/sandbox` el lanzamiento del contenedor y sus límites, la lectura del archivo, el corredor
  y las imágenes de los cuatro perfiles, sin las fuentes de credencial de la CI; el ciclo de pedir,
  bajar, revisar contra el techo propio, correr y mandar; la configuración (perfil → imagen por
  digest, techos, URL `https`, credencial de una variable o archivo); el barrido de contenedores
  huérfanos al arrancar. `TrabajosHostilesIT`: un trabajo hostil por criterio, corriendo de verdad
  contra Docker con cgroup v2.
- **Listo cuando:** criterios 20 a 29; los unitarios del worker en verde sin Docker; la prueba
  hostil en verde en Linux o en Docker Desktop (motor Linux) + gate en verde.
- **Evidencia:** la salida de `TrabajosHostilesIT` con cada criterio y el resultado de cada trabajo
  (`COMPLETED` con la prueba desaprobada en red, `MEMORY_LIMIT`, `TIMEOUT` con el tiempo medido,
  etc.); `docker ps -a --filter label=…` vacío después de la corrida; el `id`, `CapEff` y `NoNewPrivs`
  que vio el código hostil. Roturas a propósito, una por vez y cada una atrapada: sacar
  `NetworkMode("none")` (falla el 20), sacar el `PidsLimit` (falla el 23) y montar la raíz con
  escritura (falla el 24).

## T8 — Circuito completo y cierre

- **Depende de:** T6, T7 y la tarea de `practical` que implementa `GradingSources` y encola
- **Puede tocar:** tests de `grading`, `docs/mapa-funcionalidades`, `e2e/tests` (solo una prueba del
  circuito, si el dueño quiere que la corrección quede en las pruebas de punta a punta)
- **No puede tocar:** `backend/**` fuera de los tests de `grading`, el worker
- **Qué hacer:** con la app levantada en `local` y el worker corriendo en Docker Desktop contra
  `localhost` (credencial de una variable, nunca la de producción): un alumno de `demo` entrega un
  desafío práctico, `practical` encola, el worker corre y `practical` recibe la nota. Medir de punta a
  punta (encolar → resultado) con un perfil Java y uno Node.
- **Listo cuando:** el circuito anda con un intento que aprueba, uno que desaprueba y uno con bucle
  infinito (`TIMEOUT`) + gate en verde con el backend completo.
- **Evidencia:** los tres trabajos en `GET /api/v1/grading/jobs` del administrador con su resultado;
  los tiempos medidos (anotados en `PLAN.md` §12); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=grading/T8`.
