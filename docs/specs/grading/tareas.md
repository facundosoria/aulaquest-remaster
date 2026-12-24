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
    proceso. Lo que atrapa y lo que no (los huecos conocidos), después de la corrección de la revisión: en
    "Corrección de la revisión de T1 a T6", al final de T6.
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
    cada perfil (`sbx-mig/V60__add_grading_profile_minimum_limits.sql:5-8`). La spec pone 50 suites y el viejo
    aceptaba 100 en el plan de corrida; ya está decidido: `practical` arma de 1 a 50 suites, "el tope de suites
    de un resultado en `grading`" (`docs/specs/practical/spec.md:136`).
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
  - `verify -Dmodulo=grading`: 55 s. Gate: verde, backend completo, 218 s (`D:\dev-cache\tmp\grading\gate-T4.txt`).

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

- **Entregado** (opus-5.5-alto, 2026-12-21): `api.WorkerController` (los cuatro endpoints, `@PublicEndpoint`);
  `infrastructure.WorkerGate` (registrado por `GradingWebConfig` para el prefijo y todo lo que cuelga de él) y
  `LeaseExpiryJob` (cada minuto, en el segundo 30); `application.WorkerSettings` y `WorkerCredential` (el único
  lugar que compara la credencial: SHA-256 y `MessageDigest.isEqual`), `WorkerService` y `LeaseExpirySweep`;
  `domain.rules.ClaimLimits` y `ResultLimits.MAX_BODY_BYTES`. La propiedad `aulaquest.grading.worker-token` va en
  `application.yml` (de `AULAQUEST_GRADING_WORKER_TOKEN`, sin valor por defecto) y en `application-test.yml`. En los
  tests, el worker por HTTP `grading/Trabajador.java`.
  - Criterio 7, `comprobado`. `WorkerApiIT.sin_la_credencial_es_401_y_no_se_entrega_nada` cubre 10 formas de
    `Authorization`: sin el encabezado, vacía, `Bearer` solo, recortada, con un carácter de más, `bearer`, dos
    espacios, `Basic` y sin esquema. El trabajo sigue `QUEUED`. `cada_ruta_del_worker_pide_la_credencial_y_las_de_un_trabajo_el_lease`
    recorre las rutas registradas bajo el prefijo (son las cuatro): sin credencial, 401; en las de un trabajo, con
    credencial y sin lease, 404; y una ruta inventada bajo el prefijo, 401. La credencial sin configurar:
    `WorkerCredentialTest.sin_configurar_no_reconoce_nada`. La que frena el arranque, en
    `WorkerCredentialTest.una_credencial_corta_o_con_otros_caracteres_frena_el_arranque` y en la app:
    `D:\dev-cache\tmp\grading\T5-arranque-corta.txt` ("APPLICATION FAILED TO START", sin el valor en el log).
    Rotura: registrar la puerta solo para `/claims`, `/source` y `/tests`. Falla la prueba de las rutas: `/result`
    sin credencial da 400, no 401.
  - Criterio 8, `comprobado`: `WorkerApiIT.el_worker_recibe_el_mas_viejo_de_sus_perfiles_sin_alumno_ni_organizacion`.
    Los campos de la respuesta son exactamente `jobId`, `lease`, `leaseExpiresAt`, `profile`, `limits` y `runPlan`.
    En la base queda solo el hash del lease. Sin trabajo de sus perfiles, 204. Los topes del pedido van en
    `un_pedido_de_trabajo_fuera_de_los_topes_es_400`, con 13 casos y el `workerId` de 100 caracteres.
  - Criterio 9, `comprobado`. `RepartoConcurrenteIT.dos_workers_a_la_vez_con_un_solo_trabajo_uno_lo_recibe_y_el_otro_204`
    usa transacciones reales: el test tiene el candado, los dos workers esperan (lo ve en `pg_stat_activity`) y al
    soltarlo uno recibe 200 y el otro 204. `sueltos_veinte_veces_nunca_reciben_los_dos_el_mismo` corre la misma carrera
    20 veces sin orden externo. Roturas:
    - Sacar `lockQueue()` de repartir: falla la primera, porque nadie espera el candado (`RepartoConcurrenteIT.java:85`).
    - Sacar además el bloqueo de la entrada: fallan las dos. En la vuelta 0 llegan `[200, 500]`: el segundo
      bloquea el trabajo, lo encuentra `RUNNING` y la máquina de estados lanza. No recibe el mismo trabajo, como
      decía la tarea, pero tampoco 204.
  - Criterio 10, `comprobado`: `WorkerApiIT.un_lease_equivocado_de_otro_trabajo_o_vencido_es_404`. Cubre el lease de
    otro trabajo, uno inventado, uno de 44 y uno de 42 caracteres, uno vacío, el lease de un trabajo con el id del
    otro, un id que no existe y el lease vencido (por base). Siempre 404, sin contenido, y el trabajo sigue `RUNNING`.
  - Criterio 11, `comprobado`. `WorkerApiIT.el_codigo_y_las_pruebas_bajan_enteros_hasta_10_mib_justos` baja
    10.485.760 bytes enteros con 200. `un_codigo_de_10_mib_y_un_byte_corta_el_pedido_y_rechaza_el_trabajo`
    comprueba que el cliente ve el corte (`IOException`) con 10 MiB como mucho, que el trabajo queda `DONE`,
    `REJECTED`, `SOURCE_TOO_LARGE`, con un solo `GradingFinished`, y que el mismo lease después da 404 al bajar y
    409 `grading-job-closed` al mandar el resultado. Cómo corta está en `plan.md`, "API del worker y vencimiento
    (T5)". Si la fuente falla: `si_quien_encolo_no_da_el_archivo_es_502_y_el_trabajo_sigue`.
  - Criterio 12, `comprobado`: `WorkerApiIT.un_resultado_valido_termina_el_trabajo_y_repetido_no_cambia_nada`. El
    resultado guarda dos suites, la salida con el NUL sacado y la mitad suelta cambiada por U+FFFD, `worker_id` y
    `duration_ms`. Sale un solo evento. El mismo resultado otra vez da 200 con `repeated`. Otro resultado da 409,
    sin cambios ni otro evento.
  - Criterio 13, `comprobado`. `WorkerApiIT.un_resultado_fuera_de_los_topes_es_400_y_el_trabajo_sigue_corriendo`:
    un caso (más aprobadas que totales) da 400, el trabajo sigue `RUNNING` y sin evento; los bordes de cada tope
    están en `ResultLimitsTest` (T2). `un_cuerpo_que_no_se_lee_como_resultado_es_400`: lo que revisa el controller
    al leer el cuerpo, con 8 casos (un entero con decimales, un campo desconocido, una clave repetida, algo después
    del objeto, un resultado en minúsculas, vacío, `null` y una lista). Así quedó en la corrección de la revisión;
    antes eran 17 casos en un solo test.
    `un_resultado_de_mas_de_1_mib_es_413_y_en_1_mib_justo_entra` da 413 con `Content-Length` y en trozos, y 1 MiB
    justo entra.
  - Criterio 14, `comprobado`. `LeaseIT.vencido_vuelve_a_la_cola_una_vez_y_la_segunda_queda_infra_failed` pasa por
    estos pasos:
    - con la hora de ahora no vence;
    - con la hora del test vuelve a `QUEUED` sin lease y otro worker lo toma;
    - el lease viejo da 404;
    - la segunda vez queda `INFRA_FAILED` con un `GradingFinished` sin `outcome`;
    - una tercera pasada no hace nada.

    `un_error_en_uno_no_frena_a_los_demas` usa un trabajo terminado por fuera con la entrada tomada: ese falla y el
    otro vuelve a la cola. `el_resultado_y_el_vencimiento_a_la_vez_gana_uno_solo` usa transacciones reales: el
    test tiene la entrada, esperan el resultado y después el vencimiento. Gana el resultado y el vencimiento, que
    relee, no hace nada. Rotura: que la pasada no venza ninguno. Fallan las dos primeras.
  - Criterio 15, `comprobado`: `WorkerApiIT.timeout_y_memoria_se_guardan_con_sus_puntos_parciales`.
  - Escrituras con `@Transactional`, en `TransactionTemplate` por organización:
    - Repartir bloquea el candado de la cola, después la entrada en cola más vieja de esos perfiles
      (`lockOldestQueued`) y después el trabajo. Toma la hora después.
    - Mandar el resultado, marcar `SOURCE_TOO_LARGE` y vencer un lease bloquean la entrada y después el trabajo, los
      releen y toman la hora después.
    - Bajar un archivo no escribe ni abre transacción: `GradingSources.open` corre sin transacción, en la
      organización del trabajo.
  - Medición: 100 en cola y 4 workers, 104 pedidos en 1.120 ms; mediana 21 ms, p95 32 ms, máximo 60 ms (`PLAN.md`
    §12). La corre `RepartoConcurrenteIT.cien_en_cola_y_cuatro_workers_cada_trabajo_sale_una_vez`, que desde la
    corrección de la revisión solo corre a pedido: `./mvnw verify -Dmodulo=grading -Dmedir=grading`.
  - Contra la app en `local` (puerto 8083, PostgreSQL propio en 5443, la credencial de una variable), en
    `D:\dev-cache\tmp\grading\T5-curl.txt`:
    - `/claims` sin credencial y con una equivocada: 401 `unauthenticated`;
    - con la credencial y la cola vacía: 204;
    - un perfil desconocido: 400;
    - `/source` sin lease y `/result` con un lease inventado: 404.
  - Gate: verde, backend completo, 219 s (`D:\dev-cache\tmp\grading\gate-T5.txt`); `verify -Dmodulo=grading`: 55 s.
  - Diferencias (en `plan.md`, "API del worker y vencimiento (T5)"): cómo se corta la bajada; dónde se revisa el
    lease; la devolución sin el candado; la forma de la credencial; la propiedad solo en `application.yml`; la
    respuesta del resultado.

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

- **Entregado** (opus-5.5-alto, 2026-12-21): `application.GradingAccess` (la única clase de permisos: los dos
  permisos y el `PermissionGrants`), `application.GradingStaffService` y `api.GradingController`
  (`GET /api/v1/grading/profiles` y `GET /api/v1/grading/jobs`); la entrada del mapa
  `docs/mapa-funcionalidades/correccion-automatica.md` y su fila en el `README`.
  - "Quién puede qué", `comprobado` en `GradingAccessTest.cada_rol_tiene_los_permisos_de_la_tabla`:

    | Rol | Permisos de `grading` |
    |---|---|
    | `ADMIN` | `grading.profiles.read`, `grading.jobs.read-all` |
    | `GESTOR` | `grading.profiles.read` |
    | `PROFESSOR` | `grading.profiles.read` |
    | `STUDENT` | ninguno |
  - Criterio 16, `comprobado`: el estado en `EncolarIT.su_organizacion_ve_el_trabajo_y_otra_no` (T4); el resultado
    con suites y salida por `GradingJobs.find` en `WorkerApiIT.un_resultado_valido_termina_el_trabajo_y_repetido_no_cambia_nada`
    (T5); desde otra organización, vacío, en `AislamientoGradingIT.por_el_spi_cada_organizacion_ve_solo_lo_suyo`.
  - Criterio 17, `comprobado`: `ConsultaGradingIT.los_perfiles_los_ven_administrador_gestor_y_docente` (alumno 403,
    sin sesión 401) y `el_administrador_lista_los_trabajos_por_estado_y_paginados` (los más nuevos primero, la
    segunda página, por estado, `size=100` pasa; `size=101`, `size=0`, `page=-1`, `status=running`, `status=0` y
    `status=OTRO` son 400; gestor, docente y alumno 403).
  - Criterio 18, `comprobado`: `AislamientoGradingIT.el_administrador_de_una_no_ve_los_trabajos_de_la_otra` (sin
    filtro, por estado y con `size=100`). Rotura: listar con una consulta nativa que no pasa por `@TenantId`: el
    administrador de A ve 7 trabajos en vez de 1 (`AislamientoGradingIT.java:78`). Además,
    `el_worker_ve_un_trabajo_de_otra_organizacion_solo_con_su_lease`: el lease de un trabajo no sirve para el de
    otra organización (404); la sesión del administrador de A sin la credencial no abre el API del worker (401); con
    la credencial y esa sesión, el trabajo de B se baja y se termina con el lease de B, y el de A no cambia.
  - Criterios 1 a 15 siguen verdes: `verify -Dmodulo=grading` en verde (36 de integración y 94 unitarios de
    `grading`, más la regla de T1).
  - Contra la app en `local` (8083), en `D:\dev-cache\tmp\grading\T6-curl.txt`: los perfiles con 200 para
    `admin`, `gestor` y `docente` de `demo` y 403 para `alumno`; los trabajos con 200 para `admin` (vacío: no hay
    quién encole hasta `practical`) y 403 para `docente`; `size=101` y `status=0` dan 400; sin sesión, 401; la
    sesión del administrador en `/worker/claims`, 401.
  - Medición: `verify -Dmodulo=grading` tarda 50 s (55 y 64 en otras dos corridas); los tests de `grading` suman
    12,2 s más el arranque del contexto (16 s). El módulo, 53 archivos y 2.860 líneas; sus tests, 19 archivos y
    2.607 líneas (`PLAN.md` §12).
  - Escrituras con `@Transactional`: ninguna nueva (`GradingStaffService.jobs` es de solo lectura).
  - Diferencia con el plan: los perfiles salen también con `minTimeoutSeconds` y `minMemoryMb`, el mínimo que T2
    copió del viejo.
  - Gate: verde, backend completo, 232 s (`D:\dev-cache\tmp\grading\gate-T6.txt`). La primera corrida salió roja
    en "secretos": el ejemplo de `curl` del mapa llevaba una credencial inventada en `Authorization: Bearer`.
    Ahora el ejemplo la toma de la variable.

- **Corrección de la revisión de T1 a T6** (opus-5.5-alto, 2026-12-21; informe del revisor en
  `D:\dev-cache\tmp\rev-grading\informe.md`, el de la corrección en `D:\dev-cache\tmp\corr-grading\informe.md`).
  - Hallazgo 1 (`regla-con-huecos`), `comprobado`. La regla de T1 atrapa ahora 13 formas más, cada una con su
    sonda en `CodeExecutionProbes`, que fallaban todas con la regla de antes (14 fallos: las 13 y
    `ConGetClassDeRuntime`, que resultó ser un hueco). La regla prohíbe en `backend/src/main`: lanzar procesos
    (`ProcessBuilder`, `Runtime.exec`, el servlet CGI de Tomcat, `Desktop`), hablar con Docker por su cliente
    (docker-java, Testcontainers) o por su socket (`UnixDomainSocketAddress`), compilar o evaluar código dentro de
    la JVM (`javax.tools`, `javax.script`, `jdk.jshell`, SpEL), y cargar código nativo (`System.load`,
    `System.loadLibrary`) o clases armadas con bytes o bajadas de una URL (`defineClass`, `URLClassLoader`). De
    `Runtime` solo se usan `getRuntime`, `availableProcessors`, `freeMemory`, `totalMemory`, `maxMemory` y
    `version`, y `Runtime.class` no se usa. Huecos conocidos, que no se ven sin correr el código: lo que se arma
    por reflexión o con `MethodHandles` sin nombrar el tipo en el código (su nombre en un texto,
    `Class.forName("java.lang.ProcessBuilder")`, o el `getClass()` de un objeto, que el compilador escribe como
    `Object.getClass`); una expresión SpEL que evalúa Spring desde un texto de una anotación (`@Value("#{…}")`,
    `@PreAuthorize`, la condición de `@EventListener`) o de la configuración; hablarle a Docker por TCP o por la
    tubería de Windows, que es un cliente HTTP o un archivo con la dirección en un texto; y una biblioteca que
    compila o evalúa código y que hoy no está en el classpath (Groovy, GraalJS, …), que hay que sumar a la regla
    si entra.
    - Tests: `CodingConventionsTest.cada_forma_de_ejecutar_codigo_rompe_la_regla` (24 sondas),
      `los_huecos_declarados_no_la_rompen` (`HuecoForNameDeUnTexto`, `HuecoGetClassDeRuntime`,
      `HuecoSpelEnUnaAnotacion`: si uno empieza a romperla, el hueco se cerró y hay que sacarlo de los documentos)
      y `el_codigo_que_no_ejecuta_nada_no_la_rompe` (ahora también con `SinEjecutarNada`, lo permitido de
      `Runtime`).
    - Roturas, cada una atrapada: sin `Runtime.class` fallan las dos sondas de reflexión y `MethodHandles`; sin
      `cargaCodigoNativoOClases` fallan cinco (`System.load`, `loadLibrary`, los dos `define` de `Lookup` y el
      `ClassLoader` propio); sin la lista de `Runtime` falla `ConLoadLibraryDeRuntime`; sacando del predicado
      `CGIServlet`, `UnixDomainSocketAddress`, `Desktop`, `URLClassLoader` o `org.springframework.expression`
      falla su sonda.
    - Ninguna regla anterior a esta rama cambió: `git diff remaster..HEAD -- backend/src/test/java/com/aulaquest/architecture/`
      sigue siendo solo agregados.
  - Hallazgo 2 (`comentario-que-miente`), `comprobado`: `plan.md` ("Diferencias", "Suites por resultado") y T2 de
    este archivo dicen lo decidido, con la cita a `docs/specs/practical/spec.md:136`.
  - Hallazgo 3 (`comentario-que-miente`), `comprobado`: la sección "Diferencias" pasó al final de `plan.md`. Las
    líneas que citan las auditorías (`:16-17`, `:56`, `:287`, `:296`, `:297-298`, `:331`, `:333`) tienen el mismo
    texto que en `remaster`. La decisión de `plan.md:297` ("comprobado por ArchUnit") no se tocó porque la citan
    las auditorías; lo que la regla atrapa y sus huecos están en "Diferencias", "La regla (T1)".
  - Hallazgo 4 (`carrera-sin-bloqueo`), `comprobado`: `LeaseIT.el_resultado_bloquea_la_entrada_antes_que_el_trabajo`
    y `el_vencimiento_bloquea_la_entrada_antes_que_el_trabajo`. Con transacciones reales: el test bloquea el
    trabajo; mientras la operación lo espera (`pg_stat_activity`), otra transacción pide la entrada con
    `FOR UPDATE NOWAIT` y tiene que recibir `55P03`. Roturas: `locks.lockEntry(jobId)` cambiado por
    `entries.findById(jobId)` en `WorkerService.java:213` (M3) falla el primero; en `LeaseExpirySweep.java:77`
    (M8) falla el segundo (`LeaseIT.java:228`, "Expecting code to raise a throwable"). Bloquear el trabajo antes
    que la entrada en el resultado también lo rompe (falla el primero).
  - Hallazgo 5 (`test-repetido`), `comprobado`: `WorkerApiIT` deja un caso para el criterio 13 y pasa a
    `un_cuerpo_que_no_se_lee_como_resultado_es_400` lo que solo revisa el controller (no tiene otro test);
    `EncolarIT.un_pedido_fuera_de_los_topes_lanza_y_no_deja_nada` deja un tope (el tiempo) y el `requester` sin
    `GradingSources`, que no prueba otro test; la medición de T5 corre solo con `-Dmedir=grading` (el criterio 9
    lo cubren `dos_workers_a_la_vez…` y `sueltos_veinte_veces…`). `./mvnw verify -Dmodulo=grading`: 43 s de reloj
    (Maven 39,3 s), contra 45,5 s (39,8 s) del revisor; `RepartoConcurrenteIT` baja de 2,1 s a 0,6 s y `LeaseIT`
    sube de 0,4 s a 0,9 s con los dos tests del hallazgo 4. La máquina es compartida: la diferencia de reloj está
    dentro del ruido.
  - Gate: verde, backend completo, 195 s (`D:\dev-cache\tmp\corr-grading\gate.log`).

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

### Partes de T7

T7 se entrega en partes, cada una un pull request verde por sí solo. Identificador para el gate:
`grading/T7a`, etc. Lo de T7 (arriba) sigue valiendo entero; acá se reparte. Los tamaños son líneas de
código de producción estimadas contando el código viejo (`services/sandbox`: `runner` 6.043 líneas con
comentarios, `supervisor.sh` 633); una parte que pase de unas 500 se vuelve a partir.

**Común a todas.** Puede tocar: `grader/**`, este archivo y `docs/remaster/PLAN.md` §11 y §12. No puede
tocar: `backend/`, `services/` (se lee y se copia anonimizado; no se modifica), `scripts/`, hooks. Para
T7a, la coordinación autorizó además `plan.md` (solo el hueco n.º 1), `spec.md` (solo sacar de "Dudas
abiertas" la ubicación del worker, que el dueño decidió el 2026-12-22) y las filas de `docs/fallos.md`. El
código de un alumno solo se ejecuta dentro de un contenedor con todos sus límites: no hay corredor sin
aislamiento, tampoco para tests. Los tests que usan Docker corren aparte de los unitarios (perfil de
Maven `docker`, desde T7c).

| Parte | Qué | Líneas | Depende de | "Listo cuando" (criterios) | Evidencia |
|---|---|---|---|---|---|
| T7a | Proyecto Maven, configuración, techo propio, cliente HTTP del contrato | 550 (hecho) | T5 | 29; unitarios sin Docker | Salida de `./mvnw verify`; roturas |
| T7b | El archivo del alumno y el de pruebas: revisar y extraer con topes, con la lista de lo permitido (tipos de entrada, nombres), sin salirse de la carpeta y sin enlaces que salgan | 438 (hecho) | T7a | 27 (cada archivo hostil da `REJECTED` con su motivo; que no corre nada se prueba en T7d); unitarios sin Docker | Un tar por caso; rotura: aceptar `..` |
| T7c | El contenedor y sus límites (lanzar, esperar, matar, borrar, salida acotada), imagen por digest, socket local. `TrabajosHostilesIT` con una imagen base de sondeo | 450 | T7a | La parte del contenedor de 20 a 26 y 28 (red, `MemorySwap`, plazo, `PidsLimit`, solo lectura, usuario y capacidades, registro de 8 MiB, entorno) | `TrabajosHostilesIT` en Linux o Docker Desktop; `docker ps -a --filter label=…` vacío; `id`, `CapEff` y `NoNewPrivs`; roturas: sacar `NetworkMode("none")`, sacar `PidsLimit`, raíz con escritura |
| T7d | El ciclo: pedir, revisar el techo, bajar, revisar el archivo, correr, mandar; N lugares (2); salidas a 64 KiB; barrido de huérfanos; apagado; cómo se empaqueta y arranca | 350 | T7b, T7c | 29 (se rechaza sin bajar ni crear contenedor), 27 (no se crea contenedor), 28 (la credencial no entra) | Contra la app en `local` (`localhost`, credencial de una variable): sin trabajo, 204; unitarios sin Docker |
| T7e | Corredor mínimo dentro del contenedor: compilar con `javac` todo el `.java` del proyecto y correr JUnit 5 (consola), una JVM por suite con el tiempo de la suite, informes XML a la carpeta de salida. Lee `stripComponents: 1` y las suites del plan de corrida; solo corre clases que vinieron en el archivo de pruebas | 300 | T7b, T7c | 22 (la suite se corta a su tiempo) y 23, para Java | Unitarios sin Docker que no ejecutan código de alumnos; en contenedor, un proyecto que aprueba y uno que no compila |
| T7f | Resultados: leer los XML en el worker, con topes y sin entidades externas, y armar el resultado del contrato (puntos, parciales, `TIMEOUT`, `MEMORY_LIMIT`, `REJECTED`) | 300 | T7d, T7e | Formato del contrato; un XML hostil no lee archivos ni tumba al worker | Unitarios sin Docker; roturas |
| T7g | Imagen `java21-junit` reconstruida desde las fuentes (JDK 21 y la consola de JUnit, con su SHA-256) y los trabajos hostiles de punta a punta | 250 | T7f | 20 a 28 con `java21-junit`; cierra T7 para Java, con el gate en verde | `TrabajosHostilesIT` con cada criterio y su resultado (`COMPLETED` desaprobado, `MEMORY_LIMIT`, `TIMEOUT` con el tiempo medido) y las roturas de T7 |

**Corredor mínimo, solo Java** (dueño, 2026-12-22; `PLAN.md` §11 n.º 310). El corredor del viejo no se porta: se
escribe uno mínimo para `java21-junit`. `grading/T8` necesita **T7g**.

Quedan **para después, a pedido del dueño**, cuando un curso los necesite. Sus criterios no se borran:

| Después | Qué le toca cuando se haga | Líneas | Criterios |
|---|---|---|---|
| Modo supervisado (`supervisor.sh`, tope de 55 s) | Lo usan los perfiles que no son `java21-junit` | 500 | La parte supervisada de 20 a 28 |
| `node22-vitest` | Imagen y lectura de resultados | 450 | 20 a 28 con Node; la medición con Node de T8 |
| `java21-spring` | Imagen y corredor de Spring | 400 | 20 a 28 con Spring |
| `dotnet10-mstest` | Imagen y lectura de `.trx` | 500 | 20 a 28 con .NET |

Cómo quedan los criterios de T7 con lo de arriba: 29, para cualquier perfil; 20 a 28, **solo para Java** al
cerrar T7g (20, 21, 24 a 26 y 28 son del contenedor, que los demás perfiles van a compartir, pero hay que
probarlos con cada imagen).

En qué se simplifica respecto del viejo, y **qué se pierde**:

- Sin Maven ni `pom.xml`: se compila con `javac` contra lo que trae la imagen (el JDK y JUnit 5). El alumno y
  el docente no pueden sumar dependencias, procesadores de anotaciones ni plugins. La imagen vieja traía además
  ArchUnit, H2 y SLF4J (`services/sandbox/images/java21-junit/Dockerfile:38-67`): no van hasta que se pidan.
- Sin supervisor ni grupo de procesos por suite: un proceso que una suite deje andando vive hasta que se borra el
  contenedor y puede molestar a las suites siguientes.
- Sin separar al corredor de las pruebas más que por la JVM: el código del alumno corre en la misma JVM que las
  pruebas y puede falsear el resultado, como ya dice `plan.md`, "Riesgos".
- Sin análisis estático (PMD, Checkstyle) ni composición de varios componentes.
- Los recursos del alumno con otra extensión o sin ella (`banner.md`, `META-INF/services/...`) no entran; el
  `java21-junit` viejo los copiaba (`services/sandbox/runner/.../workspace/StudentProjectCopier.java`).
- De las pruebas solo entran los `.java`: **los datos de prueba** (un `.txt` o `.json` junto a los tests) **no
  llegan**, como en el camino `java21-junit` del viejo (`TestLanguage.java:16`).
- El archivo es más estricto que el viejo: solo nombres ASCII `[A-Za-z0-9._-]` sin `-` inicial (ni espacios ni acentos), un
  enlace en cualquier parte del repositorio rechaza todo y no se acepta gzip.
- **Node, Spring y .NET no corren.** Por eso el monolito ofrece solo `java21-junit` y `practical` rechaza los demás
  (`GradingProfile.isOffered`, `PLAN.md` §11 n.º 320). La cola no lo impide: si otro módulo encolara un perfil que
  ningún worker corre, el trabajo quedaría `QUEUED` para siempre y ocuparía cupo.

- **T7a entregado** (sonnet-medio, 2026-12-22): `grader/` (Java 21, una dependencia: Jackson).
  `config.GraderConfig` (archivo `.properties`; la credencial en `AULAQUEST_GRADING_WORKER_TOKEN` o en
  `worker.token-file`), `config.WorkerToken`, `job.Ceiling`, `client.MonolithClient` y `GraderMain` (revisa
  la configuración y termina: el ciclo es T7d). El contrato no tiene un pedido para renovar el lease, así que
  no se renueva.
  - Criterio 29, `comprobado` la parte de la configuración (`GraderConfigTest.una_imagen_sin_digest_frena_el_arranque`,
    `GraderMainTest.con_una_imagen_sin_digest_el_worker_no_arranca`) y la decisión del techo
    (`CeilingTest.fuera_del_techo_o_sin_limite_se_rechaza`). Que el trabajo se devuelva `REJECTED` sin correrlo,
    `no hecho`: lo une el ciclo (T7d).
  - Criterios 20 a 28, `no hecho`.
  - Unitarios sin Docker: `comprobado`, 96 (`cd grader && ./mvnw verify`). El gate no los corre.
  - Cliente contra el monolito levantado: `no pude comprobar` (se probó contra un servidor de mentira del JDK,
    con los campos leídos de `WorkerController`); va en la evidencia de T7d.
  - Roturas, cada una atrapada: imagen sin digest aceptada (`GraderConfigTest`, `GraderMainTest`); sin techo
    de memoria o memoria 0 (`CeilingTest`); `http` a cualquier máquina y claves desconocidas ignoradas
    (`GraderConfigTest`); la credencial en `toString` (`GraderConfigTest`, `GraderMainTest`); seguir
    redirecciones, sin tope de cuerpo, dejar la bajada a medias, repetir el pedido de trabajo, plazo que no
    cubre el cuerpo y reintentos sin tope (`MonolithClientTest`).
- **Corrección de la revisión de T7a** (sonnet-medio, 2026-12-22; informe en
  `D:\dev-cache\tmp\grader-t7a\revision.md`, siete hallazgos, ninguno bloqueante, todos aceptados).
  - La bajada vencida ya no deja archivo: `client.FileBody` crea, escribe y descarta bajo el mismo candado
    (`FileBodyTest`, con los momentos puestos a mano).
  - Un límite desconocido es `LIMIT_NOT_SUPPORTED`; un campo nuevo en el resto del trabajo se ignora
    (`PLAN.md` §11 n.º 306).
  - Plan de corrida profundo: antes, con 500 niveles (el máximo del monolito) el pedido daba `PROTOCOL` y el
    worker no tenía con qué contestar: el trabajo vencía dos veces y quedaba `INFRA_FAILED`. Ahora se lee
    (`lee_un_plan_con_toda_la_profundidad_que_el_monolito_acepta`). Más hondo no puede llegar, así que el
    monolito no necesita otro tope.
  - Con test: `worker.id`, el tope de los archivos de configuración y de credencial, algo después del objeto y
    el destino que ya existe. Un puerto fuera de 1 a 65535 no arranca.
  - Roturas, de a una y cada una atrapada: esas cuatro, el puerto, descartar sin sellar o sin borrar, el
    cliente sin descartar, el límite desconocido ignorado y el tope de anidamiento de 500.
- **T7b entregado** (sonnet-medio, 2026-12-22): `grader/`, paquete `archive`, sin dependencias nuevas.
  `ProjectAssembler.assemble(código, pruebas, carpeta)` lee y revisa los dos archivos en memoria y recién después
  escribe la carpeta del proyecto; `TarReader` acepta solo un tar POSIX sin comprimir como el de GitHub. Los
  motivos son `SOURCE_` o `TESTS_` más `UNREADABLE`, `ENTRY_TYPE`, `ENTRY_NAME`, `NAME_COLLISION`, `LAYOUT`,
  `TOO_MANY_ENTRIES`, `FILE_TOO_LARGE`, `TOTAL_TOO_LARGE`, `TOO_DEEP` o `PATH_TOO_LONG`, y `TESTS_EMPTY`.
  - Qué entra (corrección de la revisión de T7b): de las pruebas, los `.java` bajo `tests/` fuera de
    `reference/`; del alumno, las extensiones de un proyecto Java sin `tests/`, `.git/`, `.idea/`, `.mvn/`,
    `node_modules/`, ni `target/` o `build/` fuera de `src/` (`PLAN.md` §11 n.º 314 y 315). Tests en `ProjectAssemblerTest`:
    `de_las_pruebas_solo_entran_los_java_y_nunca_la_solucion_del_docente`,
    `una_rama_de_pruebas_con_solo_la_solucion_y_la_configuracion_esta_vacia`, `del_alumno_solo_entra_lo_de_un_proyecto_java`.
  - Criterio 27, `comprobado` el rechazo y su motivo (`TarReaderTest`: `un_nombre_fuera_de_lo_permitido_no_entra`,
    `un_enlace_un_dispositivo_o_un_tipo_raro_no_entra`, `hasta_5000_entradas`,
    `un_archivo_hasta_10_mib_aunque_el_encabezado_prometa_mas_sin_traerlo`,
    `hasta_32_niveles_y_256_bytes_sin_contar_la_carpeta_de_github`); que el worker no corra nada y mande
    `REJECTED`, `no hecho` (T7d).
  - Las pruebas no se pisan y si algo falla no queda nada: `comprobado` (`ProjectAssemblerTest`).
  - Sin permisos heredados: `no pude comprobar` en esta máquina (`no_hereda_los_permisos_del_archivo` pide un
    disco POSIX y en Windows se saltea).
  - Con un repositorio real de GitHub: `no pude comprobar` (los tar de los tests se arman a mano).
- **Para T7d** (de T7b): revisar contra el techo y `stripComponents: 1` antes de armar; una carpeta nueva por
  trabajo, que se borra al terminar; `ArchiveRejected` se manda con `Result.rejected(reason())`; un
  `IOException` no manda resultado. El worker no tiene que arrancar con un perfil que no sea `java21-junit`.
  El plan de corrida va fuera de la carpeta del proyecto. El proyecto puede traer
  `junit-platform.properties` o `META-INF/services` del alumno: T7e no los tiene que dejar actuar.
- **Para T7e y T7f** (`PLAN.md` §11 n.º 381). Docker puede perder el aviso de falta de memoria si el contenedor muere
  en el acto. El corredor mira `memory.events` después de cada suite y lo anota (T7e), y T7f arma `MEMORY_LIMIT` con
  eso. Un 137 del contenedor entero sin aviso es ambiguo: ni falta de memoria ni falla del alumno. El criterio 21
  de T7c vale solo si el contenedor sigue vivo después.
- **Para T7e** (de la revisión de T7b). El proyecto armado puede traer cosas del alumno que el corredor tiene que
  anular:
  - `module-info.java` y las carpetas que empiezan con punto: no compilarlos, como el viejo
    (`services/sandbox/runner/src/main/java/ar/edu/utn/frc/tup/p4/runner/compile/SourceFiles.java:46-47`, `:53`).
  - Clases en los paquetes de JUnit (`org/junit`, `org/opentest4j`, `org/apiguardian`): el jar de JUnit va antes
    que las clases compiladas en el classpath.
  - Archivos del alumno donde las pruebas busquen datos: como los datos del docente no llegan, una prueba que lea
    `datos/casos.txt` leería el del alumno. Correr las pruebas sin que puedan confiar en archivos del proyecto.
  - Nombres que empiezan con `-`: acá se rechazan; igual pasar las fuentes a `javac` en un argfile y con ruta
    absoluta, y con `-proc:none`.
  - Borrar las fuentes de las pruebas después de compilar, como el viejo (`runner/.../RunnerMain.java:183`).
- **Para `practical`** (de T7b): la rama `tests` tiene que traer las pruebas bajo `tests/`, o el trabajo da
  `TESTS_EMPTY`; conviene que la verificación del contenido lo exija, y que rechace nombres y enlaces que el
  worker no acepta. En particular, el editor hoy deja guardar un nombre que empieza con `-`
  (`WorkspacePath.java`) y el worker rechaza por él toda la entrega (`SOURCE_ENTRY_NAME`).
- **Para T7d** (de la revisión de T7a): un plan de corrida que se lee pero no se entiende se devuelve
  `REJECTED` con su motivo, no se deja vencer; puede tener hasta 500 niveles. Un archivo de más de 10 MiB lo
  corta el monolito: el cliente lo ve como `UNAVAILABLE`, reintenta y recibe `NOT_FOUND`, y el ciclo descarta
  el trabajo sin tratarlo como falla. Para `http` a la propia máquina, evaluar fijar `NO_PROXY` en el cliente.

- **T7c entregado** (sonnet-medio, 2026-12-22): `grader/`, paquete `container`: `ContainerSpec` (los límites y
  el pedido de creación), `DockerApi` (solo socket local), `ContainerRunner` (crear, arrancar, esperar, matar,
  leer la salida y borrar). Dependencia nueva: solo el transporte de docker-java (`PLAN.md` §11 n.º 330).
  512 líneas de producción con comentarios e imports (336 de código), sobre 450 estimadas y apenas sobre el
  corte de unas 500. Probado en Windows con Docker Desktop 29.8 y cgroup v2. Según la revisión, `verify -Pdocker`
  pasó también desde un contenedor de Linux sobre WSL2 (181 y 13 tests, del commit `e9208d16`); en una máquina
  Linux aparte y en GitHub, `no pude comprobar`.
  - Las pruebas con Docker (`TrabajosHostilesIT`, 13, imagen `alpine` por digest) corren solo con
    `cd grader && ./mvnw verify -Pdocker`, y desde la n.º 380 también en el gate; los unitarios corren siempre,
    que comparan entero el pedido de creación y prueban el ciclo contra un demonio de mentira.
  - Parte del contenedor de cada criterio, en `TrabajosHostilesIT`:

    | Criterio | Estado | Test y lo que se vio |
    |---|---|---|
    | 20 red | `comprobado` | `sin_red`: sin rutas; `192.0.2.1` y `172.17.0.1` dan `Network unreachable`; no resuelve |
    | 21 memoria | `comprobado` | `pasar_la_memoria_del_perfil_...` (`OOM_KILLED` y el siguiente corre); `los_topes_...` (`memory.swap.max` 0) |
    | 22 tiempo | pendiente de T7e; `comprobado` solo el corte del contenedor | `un_bucle_infinito_...`: `TIMED_OUT`; con 1 s de tiempo el plazo es 31 s y la corrida vuelve entre 31,4 y 32,4 s: el contenedor muere **al** cumplirse tiempo + 30, no antes. Cortar la suite a su tiempo es de T7e |
    | 23 procesos | `comprobado` | `no_pasa_del_tope_de_procesos`: `can't fork` con menos de 32 |
    | 24 archivos | `comprobado` | `solo_se_puede_escribir_en_work`, `work_tiene_64_mb_...` (33 MiB cortado en 32), `un_binario_copiado_a_work_...` (126), `el_proyecto_entra_de_solo_lectura` |
    | 25 privilegios | `comprobado` | `usuario_1000_sin_capacidades_...`: `uid=1000 gid=1000`, `CapEff`, `CapPrm`, `CapBnd`, `CapInh` y `CapAmb` en cero, `NoNewPrivs: 1`, PID 1 `docker-init` |
    | 26 salida | `comprobado` | `de_10_mb_de_salida_...`: 64 KiB de cada flujo y menos de 8 MiB en el registro |
    | 28 entorno | `comprobado` en el contenedor | `el_entorno_solo_suma_el_heap_...`: `PATH` (de la imagen), `HOSTNAME`, `HOME` (de Docker) y `SUITE_HEAP_MB`. Con la credencial cargada en el worker, T7d |

    Además, `interrumpido_a_mitad_de_camino_no_deja_el_contenedor`. 27 y 29 no son de esta parte.
  - `docker ps -a --filter label=com.aulaquest.grader` vacío después de la corrida.
  - Tiempos: 181 unitarios antes de la corrección de la revisión (1 salteado, el de POSIX); `TrabajosHostilesIT` 39 a 43 s; `verify -Pdocker` 50 a 63 s.
  - Roturas, de a una, todas revertidas. "Pedido" es `ContainerSpecTest.el_pedido_de_creacion_lleva_todos_...`:

    | Rotura | La atrapa |
    |---|---|
    | Sin `NetworkMode("none")` ni `NetworkDisabled` | Pedido, `sin_red` |
    | Sin `NetworkMode("none")` solo | Solo Pedido: `NetworkDisabled` (copiado del viejo) deja igual sin red |
    | Sin `PidsLimit` | Pedido, `no_pasa_del_tope_de_procesos`, `los_topes_...` |
    | Raíz con escritura; sin `IpcMode none` | Pedido, `solo_se_puede_escribir_en_work` |
    | Sin `Memory` y `MemorySwap`; sin `MemorySwap`; sin `NanoCpus` | Pedido, `los_topes_...` (la primera, además, `pasar_la_memoria_...`) |
    | Sin `CapDrop`, `no-new-privileges`, `Init` o usuario 1000 | Pedido, `usuario_1000_...` |
    | tmpfs con `exec`; sin tope; sin `fsize`; registro sin tope | Pedido y, en orden, `un_binario_...`, `work_tiene_64_mb_...` (dos), `de_10_mb_...` |
    | Proyecto montado con escritura | `ContainerSpecTest.la_carpeta_del_proyecto_...`, `el_proyecto_entra_...` |
    | Una variable más en el entorno | Pedido, `el_entorno_...` |
    | Imagen sin digest o límite 0 aceptados | `ContainerSpecTest.una_imagen_sin_digest_...`, `.sin_alguno_de_los_limites_...` |
    | Borrar solo si sale bien; borrar otro nombre | `ContainerRunnerTest` (cinco) e `interrumpido_...`; los 13 de `TrabajosHostilesIT` |
    | Al plazo no matar; la salida 0 no gana | `ContainerRunnerTest.pasado_el_plazo_...`, `.sin_memoria_solo_si_...` |
    | Salida sin recortar a 64 KiB | `de_10_mb_...` |
    | El pedido en el hilo de quien llama | `ContainerRunnerTest.el_pedido_a_docker_no_corre_...`, `interrumpido_...` |
    | El pedido sin plazo | `ContainerRunnerTest.un_pedido_que_docker_no_contesta_...` |
    | Aceptar TCP | `DockerApiTest.solo_un_socket_de_esta_maquina` |
- **Corrección de la revisión de T7c** (sonnet-medio, 2026-12-22; informe en
  `D:\dev-cache\tmp\grader-t7c\revision.md`, aprobada sin bloqueantes).
  - Un pedido vencido a Docker dejaba tomados un hilo y una conexión, y a los 20 el worker no llegaba más. Ahora
    cada pedido usa su cliente y lo cierra al terminar o vencer (n.º 332): `DockerApiTest.los_pedidos_vencidos_...`
    (25 vencidos contra un demonio de mentira y después contesta). Cerrar el cliente suelta al hilo que lee: visto
    con un demonio mudo por tubería de Windows y por socket unix en Linux (25 pedidos, ningún hilo vivo). Un
    cliente cerrado antes de abrir su conexión no la corta; el plazo de 5 s para conectar no vale en
    un socket unix. Con Docker de verdad no se acumula: la cola de conexiones pendientes es de miles y se abren enseguida.
  - Margen, salida y plazo de la API: `ContainerRunnerTest.el_margen_es_de_30_s_...` y
    `.de_cada_salida_quedan_64_kib`. `DOCKER_HOST` mal escrito: `DockerApiTest.un_docker_host_mal_escrito_...`.
  - Roturas, cada una atrapada: sin cerrar el cliente, margen de 3.000 s, salida de 16 MiB, plazo de 30 h y sin
    atrapar el `DOCKER_HOST` mal escrito.
  - `./mvnw test`: 185 en Windows (1 salteado) y 185 en Linux (un contenedor con JDK 21, ninguno salteado).
  - Sin corregir: con muchas líneas vacías el registro rota a mitad de la salida y la evidencia puede traer
    menos de 64 KiB (la revisión midió de 12 a 24 KB). T7g no puede sacar los resultados de la salida estándar.
- **Para T7d** (de T7c): se usa `DockerApi.connect(entorno)` y `ContainerRunner.run(ContainerSpec)`; un
  `ContainerException` no manda resultado. El barrido busca la etiqueta `com.aulaquest.grader` (si un pedido de
  creación vence, el contenedor puede aparecer después del borrado y queda para el barrido). **El barrido borra también los contenedores que siguen
  corriendo**: el plazo vive solo en el worker, y si muere (o el borrado falla) el contenedor sigue sin plazo. Lo
  corre al arrancar y cada tanto, y el servicio se tiene que reiniciar solo. Comprobar al
  arrancar que el demonio usa cgroup v2 y que la imagen está: el worker no la baja. Docker Desktop crea la
  carpeta de un montaje que no existe.
- **Para T7e** (de T7c): el proyecto entra de solo lectura en `/input` y **no hay `/output`**. El viejo montaba
  además una carpeta con escritura (`RunnerSpec.java:104-108`): el alumno puede llenar el disco del worker (solo
  topa cada archivo, a 32 MiB) y es escribir fuera de `/work` (criterio 24). T7e decide cómo salen los informes.
  `/tmp` es de solo lectura: la JVM necesita `-Djava.io.tmpdir=/work`.
- **Para T7g** (de T7c): justo después de rotar el registro (`max-file` 1) la evidencia puede traer menos de
  64 KiB, como en el viejo. Repetir 20 a 28 con la imagen de Java, y en Linux.

- **T7d entregado** (sonnet-medio, 2026-12-23): `grader/`, paquete `worker` (`Worker`, `JobCycle`,
  `WorkFolders`, `Corridor`), la comprobación de la máquina y el barrido en `container`, y el empaque en `pom.xml`
  (jar y `target/lib`). 528 líneas de código de producción sin comentarios ni `import` con la corrección de la
  revisión (438 antes; 350 estimadas; pasa las "unas 500" y se entrega en tres partes). `PLAN.md` §11 n.º 360 a 369.
  - Sin corredor (`Corridor`, T7e y T7f) el worker de verdad no pide trabajos (n.º 365).
  - Criterio 27, `comprobado`: `JobCycleTest.un_archivo_hostil_se_devuelve_rejected_sin_crear_contenedor`.
  - Criterio 28, `comprobado` con la credencial cargada: `CredencialFueraDelContenedorTest` (lo que se le pide a
    Docker) y `CicloIT` (lo que ve el contenedor). Con la imagen de Java, T7g.
  - Criterio 29, `comprobado`: `JobCycleTest.sobre_el_techo_se_devuelve_rejected_sin_bajar_ni_crear_contenedor`
    (y la parte de la configuración, de T7a). A mano, contra el monolito: `REJECTED MEMORY_OUT_OF_RANGE`.
  - Criterios 20 a 26, solo la parte del contenedor (T7c); con Java, T7g.
  - Test que ya existía: ninguno cambiado. `GraderMain.run` de cuatro argumentos sigue revisando solo la
    configuración (`GraderMainTest`); `main` usa el de cinco.
  - Qué pasa si el worker muere (proceso matado) en cada paso:

    | Paso | Qué queda | Cómo termina |
    |---|---|---|
    | Pidiendo (respuesta perdida) | Trabajo `RUNNING` | Vence el lease; vuelve a la cola |
    | Revisando, bajando o armando | Carpeta del trabajo | Ídem; la carpeta se borra al arrancar |
    | Corriendo | Contenedor **sin plazo** y carpeta | Ídem; el barrido del arranque los borra |
    | Con el resultado, sin mandar | Carpeta ya borrada | Ídem; se corre otra vez |
    | Mandado, sin leer la respuesta | Nada | `DONE` |

  - A mano (Windows, Docker Desktop, app en `local` en el 8087 con base propia; `GradingSources` y un corredor de
    sondeo de prueba, fuera del repositorio, en `D:\dev-cache\tmp\grader-t7d\manual`): sin trabajo, 204; un
    trabajo `COMPLETED` y otro `REJECTED`; matado a mitad de camino y con la app caída, como dice la evidencia de
    abajo. El apagado por señal no se probó a mano (en Windows no hay cómo mandar SIGTERM): `no pude comprobar`
    fuera de `WorkerTest`.
  - Roturas, de a una y revertidas:

    | Rotura | La atrapa |
    |---|---|
    | Sin revisar el techo; sin mirar `stripComponents` | `JobCycleTest.sobre_el_techo_...`, `.un_plan_que_no_se_entiende_...` |
    | Un archivo rechazado tratado como falla de disco | `JobCycleTest.un_archivo_hostil_...` |
    | No borrar la carpeta; sin recortar las salidas; la duración del corredor | `JobCycleTest` (once casos), `.las_salidas_van_recortadas_...`, `.corre_el_proyecto_...` |
    | Docker caído informado `REJECTED` | `JobCycleTest.si_falla_docker_no_manda_nada` |
    | No insistir al mandar; insistir con cualquier rechazo; insistir sin mirar el lease; 404 como falla | `JobCycleTest.con_el_monolito_caido_...`, `.si_el_monolito_no_lo_acepta_...`, `.deja_de_insistir_...`, `.si_no_puede_bajar_...` |
    | Sin atrapar la falla inesperada | `JobCycleTest.una_falla_inesperada_...` |
    | La credencial en el comando del contenedor | `CredencialFueraDelContenedorTest` |
    | Pedir sin comprobar la máquina; espera que no crece, sin tope o que no vuelve a empezar | `WorkerTest.sin_docker_...`, `.con_el_monolito_caido_...` |
    | Un solo lugar; no cortar pasada la gracia; un lugar muerto que no apaga; sin barrido periódico | `WorkerTest.corre_dos_trabajos_...`, `.pasada_la_gracia_...`, `.si_un_lugar_se_muere_...`, `.barre_cada_tanto_...` |
    | Sin candado de `worker.id`; sin barrer carpetas al abrir; carpeta sin sufijo | `WorkFoldersTest` |
    | Barrer sin mirar el dueño, también los en curso o solo detenidos; sin etiqueta de dueño | `BarridoTest` |
    | Sin exigir cgroup v2, el límite de swap o la imagen | `BarridoTest.sin_cgroup_v2_...` |
    | Proxy para `http` local | `SinProxyTest` |
    | Arrancar con otro perfil | `ArranqueTest.con_un_perfil_que_no_es_java_...` |
    | Pedir sin corredor; arrancar sin barrer | `ArranqueIT` (con Docker) |

- **Corrección de la revisión de T7d, comprobación y barrido** (sonnet-medio, 2026-12-23; `PLAN.md` §11 n.º 367).
  Cada test falló al deshacer su corrección:

    | Deshecho | Falla |
    |---|---|
    | La corrida se marca en curso después de arrancar | `BarridoTest.no_toca_un_contenedor_que_se_esta_creando_o_arrancando` |
    | No mirar las CPU | `BarridoTest.con_menos_cpu_que_el_techo_del_worker_no_sirve` |
    | El barrido corta en el primer borrado que falla | `BarridoTest.un_contenedor_que_no_se_puede_borrar_...` |

- **Corrección de la revisión de T7d, ciclo de un trabajo** (n.º 368):

    | Deshecho | Falla |
    |---|---|
    | No mirar que la carpeta exista; sin probar la escritura; sin mirar el lugar | `WorkFoldersTest.sin_poder_escribir_sin_lugar_o_sin_la_carpeta_no_sirve` |
    | Borrar siguiendo junturas; `Files.walk` al borrar; carpeta raíz enlazada | `WorkFoldersTest.borrar_un_trabajo_...`, `.si_su_carpeta_es_un_enlace_...`, `FoldersTest` |

- **Corrección de la revisión de T7d, lugares, arranque y apagado** (n.º 369):

    | Deshecho | Falla |
    |---|---|
    | Sin comprobar antes de pedir o al arrancar; sin barrido periódico, del arranque o del apagado; sin enganche | `ArmadoTest` |
    | Sin comprobar la carpeta o las CPU en el armado | `ArmadoTest.comprueba_la_carpeta_...`, `.con_menos_cpu_...` |
    | La hora del pedido tomada después; tiempos por defecto | `WorkerTest.el_lease_se_cuenta_...`, `.los_tiempos_de_siempre_...` |
    | Pedir con el apagado empezado | `WorkerTest.si_empieza_a_apagarse_...` |
    | Un 404 sin esperar | `WorkerTest.un_trabajo_que_ya_no_es_suyo_...` |
    | Un corte por lugar; último barrido sin plazo; barrido periódico en el hilo principal | `WorkerTest.con_docker_colgado_el_apagado_no_se_estira` |

  `no pude comprobar`: SIGTERM, Linux y systemd (el enganche se prueba con `System.exit` en otro proceso), enlaces
  simbólicos (en Windows se prueba con junturas), un disco lleno de verdad y la app levantada (no cambió el contrato).

- **Prueba a mano de T7d**, en orden. El `jar` de verdad comprueba la máquina y sale: "todavía no está el
  corredor". Con el corredor de sondeo: un trabajo `COMPLETED` (el contenedor vio los dos archivos y ninguna
  credencial) y otro de 4.096 MB `REJECTED MEMORY_OUT_OF_RANGE`. Proceso matado con el contenedor corriendo: el
  contenedor siguió; al reiniciar, "se borra un contenedor que quedó", y al vencer el lease (210 s) el trabajo
  salió `COMPLETED` con `attempts` 2. App matada con un trabajo corriendo: el otro lugar espera cada vez más
  (7 avisos en unos 2 minutos) y el resultado llegó al volver la app, sin volver a correrlo (`attempts` 1).

- **Para T7e y T7f** (de T7d): se enchufan en `worker.Corridor` y en `GraderMain.corridor()`. `command` recibe el
  trabajo (suites y `runPlan`); `result` no puede lanzar por nada que escriba el alumno. La duración y el tope de
  las salidas los pone el ciclo. Si T7e suma una carpeta de salida, la tienen que recibir `ContainerSpec` y
  `Corridor.result`. **Una salida 137 sin `OOMKilled` puede ser Docker o la máquina apagándose**: T7f no la
  tiene que informar como falla del alumno sin mirarlo; para decir "fue la máquina", `result` necesita poder
  lanzar `ContainerException`.
- **Para T7g** (de T7d): la máquina del worker necesita la imagen ya bajada, el servicio con reinicio automático
  y `-Xmx` (dos lugares, cada archivo hasta 50 MiB en memoria).

- **T7e entregado** (sonnet-medio, 2026-12-23): `grader/`, paquete `runner` (`Runner`, `Sandbox`, `Shadows`,
  `Reserved`), `worker.JavaCorridor`, y en `container` el borrado de las pruebas y la salida más larga. Unas 700
  líneas de código de producción sin comentarios ni `import` (300 estimadas). Después de la segunda revisión se
  entrega en cuatro ramas encadenadas: `tarea/grader-t7e-a` (borrado de las pruebas, barrido al arrancar y tests de
  T7d), `-b` (`Runner` y `Sandbox`), `-c` (`Shadows` y `Reserved`) y `-d` (lado del worker y pruebas con
  contenedores). `PLAN.md` §11 n.º 392 a 401, y la n.º 391 para el pendiente de T7d. `JavaCorridor` es abstracto
  (le falta `result`, de T7f): el worker de verdad sigue sin pedir trabajos.

  | Qué | Estado | Test |
  |---|---|---|
  | Compila todo `.java` con argfile, rutas absolutas y `-proc:none`, sin `module-info.java` ni carpetas con punto | `comprobado` | `RunnerTest.compila_todo_el_java_...`; `CorredorIT.un_proyecto_que_aprueba_y_uno_que_no` |
  | Aprueba y desaprueba, con su informe | `comprobado` | `CorredorIT.un_proyecto_que_aprueba_y_uno_que_no` |
  | No compila: no corre nada | `comprobado` | `RunnerTest.si_no_compila_...`; `CorredorIT.uno_que_no_compila_...` |
  | 22, la suite se corta a su tiempo, para Java | `comprobado` (8 s de suite, la corrida entera 10 s) | `CorredorIT.una_suite_pasada_de_tiempo_...`; `RunnerTest.los_informes_salen_al_final_...` |
  | 22, `TIMEOUT` como resultado del trabajo | `no hecho` (T7f) | |
  | 23, procesos, para Java | `comprobado` solo que lo que queda andando muere antes de la suite siguiente; el tope de procesos, el de T7c | `CorredorIT.una_suite_pasada_...`; `TrabajosHostilesIT.no_pasa_del_tope_...`. Una bomba de procesos en Java, `no hecho` (T7g) |
  | Plan y suites del contrato; solo clases de las pruebas; lo que no se entiende, con motivo | `comprobado` | `JavaCorridorTest`; `RunnerTest.una_clase_que_no_vino_...`, `.una_prueba_que_no_se_compila_...`; `CorredorIT.ni_clases_en_los_paquetes_...` |
  | No actúan `junit-platform.properties`, `META-INF/services`, clases en paquetes de JUnit ni datos del alumno; las fuentes de las pruebas no están al correr | `comprobado` | `CorredorIT.lo_que_trae_el_alumno_no_actua`, `.ni_clases_...`; `RunnerTest`; `PruebasOcultasTest` |
  | Una suite sin memoria (del kernel o del heap) queda anotada y no frena la siguiente | `comprobado` en Docker Desktop; la pérdida del aviso en Linux, `no pude comprobar` | `CorredorIT.una_suite_que_el_kernel_...`, `.una_suite_sin_memoria_...`; `RunnerTest.una_suite_que_el_kernel_...`, `.javac_sin_memoria_...` |
  | Corredor sin dependencias más que el JDK y la consola | `comprobado` | `RunnerTest.el_corredor_no_usa_nada_...` |
  | No arranca fuera de su contenedor (sin llegar al código que mata) | `comprobado` | `RunnerTest.fuera_de_un_contenedor_...`; `SandboxTest.esta_maquina_no_es_...`; `CorredorIT.si_no_es_el_hijo_del_init_...` |
  | No corre una suite con las pruebas todavía en el proyecto | `comprobado` | `SandboxTest.no_sigue_hasta_...`, `.si_las_pruebas_no_desaparecen_...` |
  | Sin pruebas no aprueba; sin variables de entorno; sin agentes; no lee un informe enlazado | `comprobado` | `CorredorIT.una_suite_sin_ninguna_prueba_...`, `.una_suite_no_ve_...`, `.un_informe_cambiado_por_un_enlace_...`; `SandboxTest`, `RunnerTest.una_suite_sin_pruebas_...` |
  | Una salida que perdió la línea de una suite se reconoce | `comprobado` en el corredor; quien la lee es T7f, `no hecho` | `CorredorIT.si_el_registro_pierde_...` |
  | Una clase del alumno no tapa un nombre de las pruebas (n.º 399) | `comprobado` para lo medido; lo que queda abierto, n.º 401 | `ShadowsTest`; `CorredorIT.*tapa*`, `.una_clase_propia_...` |
  | Ninguna clase del alumno usa un nombre de paquete de Java o de JUnit (n.º 400) | `comprobado` | `ReservedTest`; `CorredorIT.una_clase_llamada_como_un_paquete_...`, `.tampoco_como_un_paquete_del_jdk`, `.una_entrega_con_nombres_parecidos_...` |
  | `/work` se vacía aunque haya carpetas más hondas que `PATH_MAX` | `comprobado` | `CorredorIT.una_suite_que_deja_carpetas_mas_hondas_...` |
  | Linux nativo | `no pude comprobar` (Windows con Docker Desktop) | |

  - Qué puede seguir falseando un alumno: todo lo que corre en la JVM de las pruebas (`plan.md`, "Riesgos"):
    escribir su informe, terminar la JVM, devolver objetos con su propio `equals` o `compareTo`, cambiar estado
    global al cargar una clase, escribir en la salida del corredor hasta que se pierdan líneas (no hay resultado
    bueno) o matarlo. Una prueba que **hereda** de una clase del alumno o implementa una interfaz suya le da a esa
    clase todo lo que la prueba llama sin calificar, salvo los nombres que la n.º 399 reconoce. Las pruebas
    compiladas se pueden leer desde la suite.
  - **Antes de habilitar el worker** (T7f/T7g):
    1. Ninguna clase del alumno llamada como un paquete aprueba una solución mala (n.º 400): hecho en T7e.
    2. T7f exige una línea por cada suite del plan y `grader1 end <n>`, con su test (n.º 392).
    3. El dueño acepta por escrito que el código del alumno puede falsear la nota desde la JVM de las pruebas, o se
       cambia el diseño (n.º 401).
    4. Se repite en Linux nativo.
    5. Una prueba que usa una biblioteca que la imagen no trae no llega a corregir entregas (n.º 402). Falta decidir
       cómo; ninguna tarea lo recoge todavía.
    6. Una solución que hace generar menos pruebas sin que nada falle no suma más de lo que merece (n.º 487). Falta
       decidir cómo; ninguna tarea lo recoge todavía.
    7. El docente ve el motivo cuando una suite vale 0 **al probar su propia solución**, no recién con los alumnos:
       `@Disabled` o condición sobre una clase o una parametrizada, asunción en `@BeforeAll`, `@AfterAll` que lanza e
       informe de más de 3 MiB (n.º 485 y 486). Hoy la verificación de `practical` solo mira los repositorios
       (`docs/specs/practical/plan.md:101`), no corre nada, y nadie muestra `stderr`. Ninguna tarea lo recoge todavía.
  - **Para T7f** (de T7e): extender `JavaCorridor` y enchufarlo en `GraderMain.corridor()`. La regla de lectura es
    la de `PLAN.md` §11 n.º 392 y la 398. **Tiene que exigir una línea por cada suite del plan** y `grader1 end <n>`
    con esa cantidad, con un test donde falta una: esa corrida no aprueba ni suma puntos, y como la puede causar el
    alumno llenando el registro, no se trata como falla de la máquina. `failed SHADOWS_TEST_NAME <nombre>` trae el
    nombre de lo que tapa (texto del alumno: con tope) y es `REJECTED` con ese motivo, para que sepa qué cambiar; el
    docente lo ve al probar su solución de referencia. `OOM` de una suite y `failed OOM` son `MEMORY_LIMIT`; un 137 del contenedor
    entero sin `grader1 end` ni `OOMKilled` es ambiguo y no se le informa al alumno. Salida de una suite: 0 y 1 con informe; 2, ninguna prueba; 3, sin memoria de heap;
    137, la mató una señal sin que fuera la memoria; `!`, el informe no entra. Con el contenedor `TIMED_OUT` no hay líneas: `TIMEOUT`. Con
    `grader1 compiled` presente, una salida distinta de 0 la puede haber causado el alumno: no conviene tratarla
    siempre como falla de la máquina (ver "Para T7e y T7f" de T7d). La salida de error puede citar líneas de las
    pruebas (errores de `javac`, trazas): `practical` no se la tiene que mostrar al alumno.
  - **Para T7g** (de T7e): la imagen lleva el `ENTRYPOINT` y la consola de la n.º 397, un JDK (no un JRE) y
    `Init` puesto por el worker (el corredor exige que su padre sea el proceso 1). Falta repetir 20 a 28 con ella, en
    Linux, con una bomba de procesos en Java y con memoria cerca del techo.

- **T7f, 1 de 2** (sonnet-medio, 2026-12-23; `tarea/grader-t7f`): `worker.JunitReport`, el lector del informe XML
  (`PLAN.md` §11 n.º 480). Nada lo usa todavía.

  | Criterio | Estado | Test | Rotura (falla ese test) |
  |---|---|---|---|
  | El XML se lee sin DTD ni entidades externas | `comprobado` | `JunitReportTest.sin_dtd_ni_entidades` | sacar `disallow-doctype-decl` |
  | Solo los elementos de la consola, cada uno en su lugar | `comprobado` | `.lo_que_no_es_como_el_de_la_consola_no_se_cuenta` | admitir cualquier elemento; no comparar totales; dos resultados en un caso |
  | Una salteada no es aprobada | `comprobado` | `.cuenta_aprobadas_rotas_y_salteadas` | contarla como aprobada |
  | Tope de pruebas | `comprobado` | `.hasta_cien_mil_pruebas` | sacar el tope |

- **T7f, 2 de 2** (sonnet-medio, 2026-12-23; `tarea/grader-t7f-2`): `worker.JavaResults` y `JavaCorridor.result`
  (`PLAN.md` §11 n.º 481 a 483). `JavaCorridor` ya no es abstracto; **no está enchufado**.

  | Criterio | Estado | Test (`JavaResultsTest`) | Rotura (falla ese test) |
  |---|---|---|---|
  | Una línea por cada suite del plan y `grader1 end <n>`; si falta, no suma nada | `comprobado` | `si_falta_la_linea_de_una_suite_no_suma_ninguna`; `en_el_ciclo_lo_incompleto_...` | no exigir `end <n>`; sumar las que estén |
  | Lo repetido, desordenado, de más o mal formado no mejora | `comprobado` | `lo_que_sobra_se_repite_o_llega_desordenado_no_mejora` | no mirar el id, la forma o el estado |
  | Sin salida 0 no hay resultado bueno (ver n.º 484) | `comprobado` | `con_las_clases_andando_estas_salidas_son_del_alumno`; `las_demas_salidas_...` | cobrar cualquier salida |
  | 137 o 143 sin `OOMKilled` no se informa | `comprobado` | `las_demas_salidas_no_dejan_resultado`; `en_el_ciclo_...` | sumar 137 a la lista del alumno |
  | `TIMEOUT` y `MEMORY_LIMIT` | `comprobado` con corridas armadas | `el_plazo_y_el_aviso_de_docker`; `como_termino_cada_suite` | plazo como `COMPLETED`; ignorar el aviso; 3 sin memoria; `TIMEOUT` pisando a memoria |
  | `REJECTED` con su motivo; no compilar en 0 | `comprobado` | `por_que_no_se_corrio_nada` | copiar cualquier motivo; no mirar el prefijo; compilar como rechazo; nombre sin revisar |
  | Puntos y parciales | `comprobado` | `puntos_en_proporcion_...`; `casi_todas_no_redondea_a_todas` | redondear la mitad hacia arriba |
  | Informe que no coincide con la salida, ilegible o sobre el tope: 0 | `comprobado` | `sin_un_informe_que_coincida_...`; `como_termino_cada_suite`; `los_informes_tienen_tope_entre_todos` | leer el informe con cualquier estado; no cruzar salida e informe; sin tope |
  | La salida cruda y las pruebas no van en `stdout` | `comprobado` | `puntos_en_proporcion_...` | mandar la salida cruda |
  | Formato del contrato contra el monolito | `no pude comprobar` | Los nombres son los de `job.Result` (`MonolithClientTest`); no se mandó a un monolito levantado | |
  | La salida del corredor de verdad se lee | `comprobado` en Docker Desktop (una suite a medias y una que no compila) | `CorredorIT.lo_que_escribe_el_corredor_de_verdad_...` | |
  | `TIMEOUT` y `MEMORY_LIMIT` en contenedor, y Linux nativo | `no pude comprobar` acá: T7g | | |

  - **De "Antes de habilitar el worker":** la 2 queda hecha. Siguen la 3 (n.º 401), la 4 (Linux) y la 5 (n.º 402).
  - **Para T7g:** enchufar `new JavaCorridor()` en `GraderMain.corridor()` sigue pendiente y depende de esa lista.
  - **Para `practical`:** `INCOMPLETE_OUTPUT` es un `REJECTED` que puede ver el alumno; `stderr` no se le muestra.

- **Corrección de la revisión de T7f** (sonnet-medio, 2026-12-23; informe en `D:\dev-cache\tmp\grader-t7f\revision.md`,
  dos bloqueantes en la rama 2). En `tarea/grader-t7f-2`: B2 y los menores M1 y M2 (`PLAN.md` §11 n.º 484 y 485).
  **B1 no está protegido en esta rama**: si falla, se aborta o se saltea un contenedor de pruebas (`@MethodSource`,
  `@TestFactory`, `@BeforeAll`), los puntos se reparten sobre las pruebas que quedaron y se puede sumar casi todo con
  una solución mala. Se cierra en `tarea/grader-t7f-3`; no se habilita el worker sin ella.

  | Qué | Estado | Test | Rotura (falla ese test) |
  |---|---|---|---|
  | B2: imagen sin corredor o sin consola, y `javac` muerto, no dejan resultado | `comprobado` en contenedor | `CorredorIT.*no_deja_resultado` (los tres fallaban antes) | mirar la consola después de `javac` (`RunnerTest.sin_la_consola_...`) |
  | B2: solo se cobran las salidas de la lista y con "compiled" | `comprobado` | `JavaResultsTest.las_demas_salidas_...`, `.con_las_clases_andando_...` | cobrar todo; no mirar "compiled"; sumar 137; sacar el 1 |
  | B2: sin las pruebas sacadas, salida 70 | `comprobado` | `RunnerTest.si_no_le_sacan_las_pruebas_...` | salir con 1 |
  | B2: con INT y HUP el alumno que mata al corredor no lo disfraza (las señales que sí se escapan, n.º 484) | `comprobado` en contenedor | `CorredorIT.el_alumno_que_mata_al_corredor_...` | |
  | B2: un proyecto que voltea al corredor se dice | `comprobado` con un host de mentira; con un proyecto real, `no pude comprobar` | `RunnerTest.un_proyecto_que_no_entra_...` | no atraparlo |
  | M1: el motivo del informe que no entra | `comprobado` | `JavaResultsTest.el_docente_puede_saber_...` | sacar la nota |
  | M2: el tope de 3 MiB | `comprobado` | `.un_informe_de_3_mib_justos_se_lee` | bajarlo a 1 MiB |

- **B1 de la revisión de T7f** (sonnet-medio, 2026-12-23; `tarea/grader-t7f-3`, `PLAN.md` §11 n.º 486 y 487). Cierra
  lo que la entrada anterior dejaba sin proteger en la rama 2: `runner.ConsoleSummary` y la línea `grader1 whole`.

  | Qué | Estado | Test | Rotura (falla ese test) |
  |---|---|---|---|
  | `@MethodSource` abortado o roto, por el alumno o por un error honesto | `comprobado` en contenedor (fallaba antes) | `CorredorIT.un_method_source_...` | |
  | `@TestFactory`, contenedor dinámico, `@BeforeAll`, `@AfterAll`, contenedor salteado | `comprobado` en contenedor (fallaba antes) | `CorredorIT.una_fabrica_o_un_before_all_...` | |
  | Las tres filas de la tabla tienen que ser 0 | `comprobado` | `ConsoleSummaryTest.un_contenedor_salteado_...` | ignorar salteados, abortados o fallidos |
  | Una sola tabla, entera y en orden | `comprobado` (también en contenedor, con una falsa) | `.sin_la_tabla_entera_...`; `CorredorIT.un_resumen_falso_...` | aceptar dos; no mirar los nombres de las filas |
  | El corredor escribe `whole` solo con la tabla sana | `comprobado` | `RunnerTest.detras_de_una_suite_entera_...` | no escribirlo; escribirlo siempre |
  | El worker no suma sin `whole` en su lugar | `comprobado` | `JavaResultsTest.sin_constancia_...` | ignorarlo; aceptarlo en cualquier parte |
  | Menos pruebas sin que nada falle | `no hecho` (n.º 487) | | |

  - **Sigue abierto** (n.º 401): el alumno puede imprimir una tabla falsa y sacar la verdadera de los 16 KiB que se
    guardan, igual que puede reescribir su informe.
  - **Para `practical`:** un docente que apague una clase o una parametrizada deja esa suite en 0 para todos; lo vería
    al probar su solución, que hoy no existe (n.º 402).

### Las pruebas con Docker del corrector, a la vez (antes de T7g, 2026-12-23)

El paso `grader` del gate tardaba entre 203 y 216 s de 240. Ahora los `*IT` corren a la vez con un tope de 4
pruebas (`grader/pom.xml`, perfil `docker`); las clases que usan la imagen de sondeo van de a una
(`ProbeImage.LOCK`). Antes y después: 326 pruebas unitarias (1 salteada) y 47 de integración. `./mvnw clean verify
-Pdocker` pasó de 182 s a 93, 100 y 113 s en tres corridas seguidas, con un máximo de 4 contenedores a la vez.
En un corredor de 4 CPU (GitHub Actions): `no pude comprobar`.

**Falla intermitente** (la vio la revisión): con 4 CPU y sin imágenes bajadas fallaban el plazo del bucle infinito
(tope 41 s) y el `create` de una prueba (30 s). **Causa:** en un Docker anidado con 4 CPU y nada corriendo, el primer
`docker create` después de bajar `eclipse-temurin` tardó 11,8, 1,5, 8,4, 1,5 y 23,4 s, y en ese rato Docker atiende
tarde lo demás. Pasa también sin el paralelo (17,7 s en una de 6 corridas de `develop`), pero ahí ninguna prueba que
mire el tiempo corría encima. **Arreglo:** `PreparaDocker` baja las imágenes y crea un contenedor de cada una antes de
la primera prueba. En las mismas condiciones, 8 corridas seguidas en verde (105 a 131 s), con el bucle en 31,2 a
31,5 s; en una, el contenedor de preparación tardó 32,5 s.

- **Tiempo del paso `grader` con T7g** (2026-12-23). Con 4 CPU en un Docker anidado y sin imágenes, alternando las dos
  versiones con la misma carga ajena: antes de T7g 181, 205 y 192 s; con T7g 209, 200 y 215 s (+8 %). Para que las clases
  no esperen un `@ResourceLock` ocupando hilos del pool, `ProbeImage` ya no toca los campos estáticos de
  `TrabajosHostilesIT` (reemplaza lo que dice arriba sobre `ProbeImage.LOCK`): corren 4 contenedores a la vez y no 2.
  **Estimación para GitHub Actions: 215 a 230 s** de un límite de 240; el objetivo de 200 `no hecho`. Con las imágenes
  ya bajadas la misma corrida tardó 135, 141 y 168 s: bajarlas en el paso "Preparar" de `gate.yml` es lo que más saca.

- **T7g, 1 de 2** (sonnet-medio, 2026-12-23; `tarea/grader-t7g`): la imagen (`PLAN.md` §11 n.º 520) y los criterios
  20 a 23 con `java21-junit`, de punta a punta: `JobCycle`, `JavaCorridor`, la imagen y un contenedor de verdad; el
  monolito es de mentira. `GraderMain.corridor()` sigue vacío: el worker **no está habilitado**.

  | Criterio | Resultado medido (Docker Desktop) | Test (`TrabajosHostilesJavaIT`) | Rotura (falla ese test) |
  |---|---|---|---|
  | 20, red | `COMPLETED`, 0 de 4: sin interfaz, `Network is unreachable` a 192.0.2.1 (reservada para documentación: hace de IP pública) y al host, `UnknownHostException` | `sin_red_la_prueba_desaprueba` | `NetworkMode` `bridge` y sin `NetworkDisabled` |
  | 21, memoria (heap y nativa) | `MEMORY_LIMIT` las dos, con 384 MB; el trabajo siguiente sale bien | `pasarse_de_memoria_es_memory_limit_...` | nativa: el cuádruple de memoria; heap: sin `-XX:+ExitOnOutOfMemoryError` |
  | 22, tiempo de la suite | `TIMEOUT`, suite de 5 s: 7 a 10 s en total | `un_bucle_infinito_se_corta_al_tiempo_de_la_suite` | límite de la suite por 6 (30 s) |
  | 22, plazo del trabajo | `TIMEOUT`, trabajo de 5 s: 35,4 a 36,3 s con crear y borrar (el plazo corta a los 35) | `un_bucle_infinito_se_mata_al_plazo_...` | margen de 60 s |
  | 23, procesos | `COMPLETED` desaprobado: 49 procesos con un tope de 128 (cuenta también los hilos) | `una_bomba_de_procesos_no_pasa_del_tope` | sin `PidsLimit` |
  | Sin programas setuid ni setgid en la imagen (n.º 520) | `COMPLETED` aprobado | `la_imagen_no_trae_programas_que_cambien_de_usuario` | sin el `chmod a-s` |
  | La consola, por SHA-256 | Con otro SHA-256 la imagen no se construye | `TrabajosHostilesJavaIT.build` | cambiar un dígito |

- **T7g, 2 de 2** (sonnet-medio, 2026-12-23; `tarea/grader-t7g-2`): criterios 24 a 26 y 28.

  | Criterio | Resultado medido (Docker Desktop) | Test (`TrabajosHostilesJavaIT`) | Rotura (falla ese test) |
  |---|---|---|---|
  | 24, archivos | `COMPLETED`, 0 de 8: `/`, `/etc`, `/tmp`, `/input` y `/opt/grader` de solo lectura; `/work` se llena; 33 MiB no entran; un binario en `/work` no corre | `no_escribe_fuera_de_work_ni_tiene_privilegios_ni_ve_la_credencial` (suite `criterio24`) | raíz con escritura (`tmp`); `/work` con `exec` (`binario`); sin `fsize` (`grande`) |
  | 25, privilegios | usuario y grupo 1000, `CapEff`, `CapPrm` y `CapBnd` en cero, `NoNewPrivs: 1` | `no_escribe_fuera_de_work_ni_tiene_privilegios_ni_ve_la_credencial` (suite `criterio25`) | sin `no-new-privileges`; como `root` (el corredor sale con 1 y cae el trabajo entero, sin nombrar criterio) |
  | 26, salida | 10 MiB por la consola y 10 MiB directo al contenedor: `COMPLETED`, 65.536 bytes de evidencia, registro de 2,5 MB | `de_10_mib_de_salida_quedan_64_kib_...` | registro de 64 MiB |
  | 27 y 29 | No repetidos con la imagen (n.º 521) | `JobCycleTest` | |
  | 28, entorno | La suite no ve ninguna variable; en `/proc/1/environ` están las de la imagen y `SUITE_HEAP_MB`, sin la credencial | `no_escribe_fuera_de_work_ni_tiene_privilegios_ni_ve_la_credencial` (suite `criterio28`) | una variable más |

  - 24, 25 y 28 piden los mismos límites y van en un solo trabajo (un contenedor, una compilación) con una suite por
    criterio, para bajar el costo del paso `grader`: en GitHub tardó 264 s y 252 s (límite 240). El fallo nombra el
    criterio y la prueba. El 26 va aparte: sus 20 MiB de salida pueden tapar la evidencia de los demás.
  - Medido en frío en un Docker anidado con 4 CPU (`clean verify -Pdocker`, 4 corridas de cada uno, alternadas):
    antes 213, 184, 166 y 206 s; después 237, 162, 187 y 224 s. La máquina tenía otros Maven y la diferencia **no se ve
    en el total del paso**. La suma de los tres tests bajó de 18,9 a 8,8 s (una corrida de cada uno), pero corren
    en 4 hilos. No alcanza para asegurar los 240 s en GitHub.
  - Los unitarios se reparten en 4 JVM (`forkCount` de surefire en `grader/pom.xml`): en el Docker anidado con 4 CPU y
    las imágenes bajadas, mediana de 5 corridas alternadas, los unitarios pasan de 24 a 16 s y `verify` de 137 a 126 s.
    Las 5 en verde. La integración no mejora con 5, 6 u 8 pruebas a la vez: la frena la CPU. No llega a los 190 s
    buscados en la máquina lenta de GitHub.
  - **No comprobado:** Linux nativo (la "Antes de habilitar" 4) y GitHub Actions; la memoria al tope se repitió con
    384 MB, no con 1.024.
  - **Siguen sin implementar** las n.º 401, 402 y 487 (decididas el 2026-12-23, `docs/specs/grading-confianza/`), y la lista "Antes de habilitar el worker" (3 a 7): el worker no se
    habilita y la imagen no se publica.

## T8 — Circuito completo y cierre

- **Depende de:** T6, T7 y la tarea de `practical` que implementa `GradingSources` y encola
- **Puede tocar:** tests de `grading`, `docs/mapa-funcionalidades`, `e2e/tests` (solo una prueba del
  circuito, si el dueño quiere que la corrección quede en las pruebas de punta a punta)
- **No puede tocar:** `backend/**` fuera de los tests de `grading`, el worker
- **Qué hacer:** con la app levantada en `local` y el worker corriendo en Docker Desktop contra
  `localhost` (credencial de una variable, nunca la de producción): un alumno de `demo` entrega un
  desafío práctico, `practical` encola, el worker corre y `practical` recibe la nota. Medir de punta a
  punta (encolar → resultado) con un perfil Java y uno Node.
- **Nota** (dueño, 2026-12-22): el corredor de ahora es solo de Java; T8 espera a T7g, y la medición con Node
  queda para cuando exista ese perfil.
- **Listo cuando:** el circuito anda con un intento que aprueba, uno que desaprueba y uno con bucle
  infinito (`TIMEOUT`) + gate en verde con el backend completo.
- **Evidencia:** los tres trabajos en `GET /api/v1/grading/jobs` del administrador con su resultado;
  los tiempos medidos (anotados en `PLAN.md` §12); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=grading/T8`.
