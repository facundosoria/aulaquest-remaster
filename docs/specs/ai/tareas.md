# Tareas: puerta única a los modelos y tutor del intento práctico

Identificador para el gate: `ai/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo. T3 a T7 van
de a una: comparten `ai/application`. T6 espera además a `practical/T1` (`ChallengeKind.PRACTICAL` y
`gradingPending` en `challenges.spi`; `plan.md`, huecos n.º 7).

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`). Si una tarea necesita tocar algo fuera de "Puede tocar", avisa antes de hacerlo
(`fuera-de-alcance`). **Ningún test llama a un proveedor real**, y ninguna tarea escribe una clave real,
un prompt con datos de una persona ni una respuesta copiada de un modelo en el repositorio: los ejemplos
se inventan.

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/ai/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `ai` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `Redactor` (datos de quien escribe, sin distinguir mayúsculas ni tildes, y correos,
  UUID y números de 8 a 12 dígitos, con marcas fijas); `PromptAssembler` (piezas tipadas, topes del
  pedido, últimos 6 turnos); `ReplyCleaner` (lista de lo permitido por categoría Unicode, 8.000
  caracteres, vacía es falla); `Quota` (reserva y ajuste contra los topes, con estimación de entrada de
  caracteres sobre 3); `CostEstimate` (tokens por tarifa, seis decimales); `Breaker` (cerrado, abierto
  30 s, a prueba; con el `Clock`); `RetryPolicy` (qué fallas se reintentan y si queda plazo).
- **Listo cuando:** la parte unitaria de los criterios 5, 6, 16 y 17 (`RedactorTest`,
  `PromptAssemblerTest`, `ReplyCleanerTest`) y `QuotaTest`, `BreakerTest` y `RetryPolicyTest` en verde
  + gate en verde. Los criterios se cierran por la API en T5 y T6.
- **Evidencia:** nombres de los tests y los bordes (con datos inventados): "ÁLVAREZ" y "alvarez"
  reemplazados cuando el apellido es "Álvarez"; un número de 8 dígitos reemplazado y uno de 7 no;
  `U+202E`, `U+200B`, `U+0000` y `\r` fuera, `\n` y `\t` quedan; 8.000 caracteres sí y uno más cortado;
  con 5 llamadas y 3 fallas el *breaker* se abre y a los 30 s deja pasar una. Rotura a propósito: dejar
  pasar la categoría de formato (`Cf`) en `ReplyCleaner` (falla el test con `U+202E`).

### Evidencia de T1 (2026-12-21)

Tests en `backend/src/test/java/com/aulaquest/ai/domain/rules`, todos con datos inventados.

| Bordes pedidos | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| "ÁLVAREZ", "alvarez", compuesto y descompuesto, pegado, partido, invisibles (criterio 5) | `RedactorTest.reemplaza_cada_dato_por_su_marca`, `.ningun_truco_de_unicode_deja_pasar_el_apellido`, `.compuesto_y_descompuesto_dan_lo_mismo_en_el_texto_y_en_el_dato` | No descartar las marcas al plegar |
| 8 dígitos sí, 7 no | `RedactorTest.lo_que_no_es_un_dato_queda_como_estaba` | Aceptar 7 dígitos |
| Todos los turnos saneados, 6 + el actual (criterio 6), topes | `PromptAssemblerTest` | No pasar los turnos por `Redactor` |
| `U+202E`, `U+200B`, `U+0000`, `\r` fuera; `\n` y `\t` quedan; 8.000 y 8.001 (criterios 16 y 17) | `ReplyCleanerTest` | Permitir la categoría `Cf` |
| Justo en el tope entra, uno más no | `QuotaTest.justo_en_cada_tope_entra_y_uno_mas_no` | `<` en vez de `<=` en los tokens |
| 5 llamadas con 3 fallas abre; a los 30 s deja pasar una | `BreakerTest` | `>` en vez de `>=` en la tasa |
| Qué se reintenta y con qué plazo | `RetryPolicyTest` | Reintentar un 4xx |

Decisiones tomadas en T1:

- **Números, lista cerrada de formatos** (corrige la unión de grupos por cercanía, que borraba cuentas y listas),
  dentro de una línea: 8 a 12 dígitos seguidos; documento `12.345.678`; CUIL `20-12345678-9`; teléfono de 10 a 13
  dígitos con `+` (país de hasta tres) o `0` y área (`011`, `02xx`, `03xx`), con un espacio o un guion entre grupos.
- **Nombres:** la palabra entera o la parte de un identificador separada por mayúscula, guion, guion bajo o dígito;
  un pedazo de otra palabra queda. La spec dice "donde aparezcan": se lee como la palabra, no como sus letras dentro
  de otra. Las partículas y las letras sueltas no se buscan solas.
- **Correos:** un salto de línea antes del `@`, `{}` en la parte local, un dominio cuyo último tramo no empieza con
  una letra, o (con espacio solo antes del `@`) un dominio con mayúscula inicial o seguido de `(`, no son un correo.
- **El contexto también se sanea** (criterio 5, "en ningún lado"). Test: `PromptAssemblerTest`.
- **Costo** redondeado hacia arriba a 6 decimales. Test: `QuotaTest.el_costo_lleva_seis_decimales...`.
- **Cortacircuitos** con ventana de las últimas 10 llamadas, como el viejo
  (`services/llm-service/app/src/main/java/ar/edu/utn/frc/tup/piv/llm/application/service/gateway/ProviderBreakers.java:22` y `:57`).
- `ReplyCleaner` saca además las letras y marcas que no se ven (rellenos de hangul, `U+034F`, selectores
  suplementarios); `U+FE0F` queda (emojis).

Lo que `Redactor` no reconoce (es una capa de más) está en su javadoc.

### Corrección de la revisión (2026-12-22)

| Qué | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| Números que están juntos quedan; solo los formatos de la lista salen | `RedactorTest.reemplaza_cada_dato_por_su_marca`, `.lo_que_no_es_un_dato_queda_como_estaba`, `.un_dni_seguido_de_otro_numero_sale_solo` | Juntar grupos; aceptar 7 o 9; quitar documento, CUIL o teléfono; cualquier `0`; punto o dos separadores; cruzar líneas |
| El código no se toma por correo | `RedactorTest.lo_que_no_es_un_dato...`, `.un_correo_sale_sin_llevarse_lo_que_lo_rodea` | Cada condición de "Correos", de a una |
| Nombres por palabra o parte de identificador | `RedactorTest.un_nombre_sale_como_palabra_o_parte_de_un_identificador` | Buscar los largos dentro de otra palabra; no cortar `PEREZTutor` |
| `UsageRecord`: cortes, día UTC y `OK` sin falla | `UsageRecordTest` | No cortar el modelo; UTC-12; UTC+12; aceptar `OK` con falla |

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/ai/domain` (menos `domain/rules`), `ai/infrastructure` (menos
  `infrastructure/provider`), `db/migration/ai`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`
- **Qué hacer:** la migración con las cuatro tablas del plan, sus `CHECK`, únicos (con
  `NULLS NOT DISTINCT` en los contadores) e índices; las entities `AiOrgSettings`, `QuotaCounter`,
  `UsageRecord` y `TutorMessage`; los puertos en `domain/port` (contador del día bloqueado,
  `PESSIMISTIC_WRITE`, y creado si falta; consumo por rango; mensajes por intento y por alumno y desafío
  en el día) y la interfaz `ModelProvider`.
- **Listo cuando:** `QuotaCounterTest` y `TutorMessageTest` en verde; la aplicación arranca sobre la
  base vacía + gate en verde.
- **Evidencia:** nombres de los tests; `\d ai_quota_counter` en la base local. Rotura a propósito: quitar
  `NULLS NOT DISTINCT` (dos contadores de organización el mismo día en un test de integración corto con
  dos inserciones).

### Evidencia de T2 (2026-12-21)

| Qué | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| Un contador de organización por día | `ContadoresDeCupoIT.la_organizacion_tiene_un_solo_contador_por_dia` | Quitar `NULLS NOT DISTINCT` |
| El contador se bloquea (`FOR UPDATE`) y se relee | `ContadoresDeCupoIT.quien_bloquea_despues_espera_y_relee_la_fila` | Quitar el `@Lock`; quitar el `refresh` |
| Sin transacción no se bloquea | `ContadoresDeCupoIT.sin_transaccion_no_hay_bloqueo_y_se_rechaza` | — |
| El contador guarda lo que dice `Quota` | `QuotaCounterTest` | — |
| 8.000 caracteres de 4 bytes, sin `NUL` ni sustitutos sueltos | `TutorMessageTest` | Aceptar 8.001 |

La aplicación arrancó con el perfil `local` sobre una base vacía (24 migraciones, hasta `202612212343`) y
`\d ai_quota_counter` muestra `ai_quota_counter_key UNIQUE (organization_id, day, scope, account_id) NULLS NOT DISTINCT`
y los dos `CHECK`.

Qué fila bloquea cada método que escribe: `QuotaCounters.lockOrganization` y `.lockUser` bloquean su contador
(siempre organización y después usuario). `ModelProvider` y los demás puertos no bloquean nada.

Para T4 a T6:

- Si dos crean el mismo contador a la vez, el que pierde recibe la violación de `ai_quota_counter_key` y tiene que
  empezar **otra** transacción (como `reporting.ActivityRecorder`). `TenantScope` se fija antes de abrirla.
- `TutorMessage` rechaza `NUL` y sustitutos sueltos (PostgreSQL no los guarda): T6 tiene que responder 400.
- Los valores de fábrica de los ajustes no están en la entity: entran con T5.
- `TutorMessages` cuenta los mensajes desde la hora que se le pida. El tope por desafío es por día (`PLAN.md`
  §11 n.º 209).

## T3 — Proveedor y configuración

- **Depende de:** T1
- **Puede tocar:** `backend/**/ai/infrastructure/provider`, la configuración de `ai`
  (`ai/infrastructure/config`), `backend/src/main/resources/application*.yml` (solo `aulaquest.ai.*`,
  con `provider: none`; en `local`, el proveedor de variables), `AiTestBeans`
  (nuevo, en los tests de `ai`) con `ScriptedModelProvider` (nuevo en `testsupport`) y
  `aulaquest.ai.provider=scripted`, tests unitarios del adaptador y de la configuración
- **No puede tocar:** el resto de `ai`, otros módulos
- **Qué hacer:** `NoProvider`; `OpenAiCompatibleProvider` (plan, "Proveedor"); la validación de la
  configuración al arrancar (con `openai-compatible`: clave, modelo, tarifa y `https` obligatorios);
  `ScriptedModelProvider` (respuesta, tokens, demora y falla programables; registro de cada
  `ModelPrompt`).
- **Listo cuando:** criterios 2, 3 y 25 + la parte del adaptador del 4 + gate en verde.
- **Evidencia:** resultado de `OpenAiCompatibleProviderTest` (lo que recibió el servidor local: modelo,
  `max_tokens`, `store: false`, sin `user`, la clave solo en `Authorization`; una redirección no se sigue;
  un 401 con la clave en el cuerpo da un error sin ella), `AiPropertiesTest` y `ProveedorDePruebaTest`.
  Roturas a propósito: armar el mensaje del error con el cuerpo de la respuesta (falla el 4) y dejar que
  el cliente siga redirecciones (falla el 3).

### Evidencia de T3 (2026-12-22)

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 2: sin clave, modelo, tarifa, dirección o `https`, no arranca | `AiPropertiesTest` | Aceptar `http` a `localhost` sin el perfil; proveedor por defecto distinto de `none` |
| 3: modelo, `max_tokens`, `store: false`, sin `user`, clave solo en `Authorization`, sin redirecciones | `OpenAiCompatibleProviderTest.manda_el_modelo...` y `.no_sigue_una_redireccion` | Seguir redirecciones |
| 4 (adaptador): la clave no sale en errores ni en el log | `OpenAiCompatibleProviderTest.un_error_lleva_solo_la_categoria...`, `.una_respuesta_que_no_se_entiende_o_repite_la_clave...`, `AiPropertiesTest` (`toString` y errores de arranque) | Armar el error con el cuerpo; no mirar si la respuesta repite la clave; escribir la clave en la salida al armar el cliente |
| 25: el proveedor de los tests es el de prueba, sin clave ni dirección | `ProveedorDePruebaIT` (se llama `IT` y no `Test` porque levanta el contexto) | Poner una clave en `application-test.yml` |
| El plazo cubre también el cuerpo | `OpenAiCompatibleProviderTest.un_cuerpo_que_no_termina...` | Esperar sin el plazo de la llamada |

Comprobado con la app (perfil `local`): con `none` arranca y `/actuator/health` responde `UP`; con
`openai-compatible` sin clave, y con una clave inventada con un espacio, no arranca, y la clave no está en el log.

Decisiones tomadas en T3:

- `http` a `localhost` solo con el perfil `local` o `test` (spec, "salvo `localhost` en `local` y en tests"; el
  criterio 2 dice solo "fuera de `localhost`": se tomó lo más estricto).
- Respuesta del proveedor de hasta 1 MiB, y descartada si repite la clave.
- `max-output-tokens` de 1 a 512; la tarifa, mayor que cero.
- `provider: scripted` fuera de los tests se comporta como `none`.

El techo y el valor de fábrica de **tokens por usuario y día** no están en la spec: los propone el "Qué hacer" de
T5.

Corrección de la revisión (2026-12-22): con un status de error no se espera el cuerpo.
`OpenAiCompatibleProviderTest.un_error_con_el_cuerpo_sin_terminar...` falla si se vuelve a leer;
`AiPropertiesTest.el_proveedor_de_prueba_fuera_de_los_tests...` falla si `scripted` arma el adaptador.

Para T4: `application` no puede ver `AiProperties` (está en `infrastructure.config`, como pide la tarea): T4 le
pone una interfaz en `domain.port` o mueve ahí lo que necesite. El adaptador hace una sola llamada: los reintentos,
el cortacircuitos (`domain.rules.Breaker`, `RetryPolicy`) y el plazo total son de `Gateway`.

## T4 — La puerta (`AiGateway`)

- **Depende de:** T2, T3
- **Puede tocar:** `backend/**/ai/**` (menos `infrastructure/provider` salvo arreglos que T3 apruebe en
  este archivo), `ai/spi/AiProblem.java` (nuevo, implementa `ProblemKind`), tests de `ai`
- **No puede tocar:** otros módulos
- **Qué hacer:** `ai.spi` completo con su `package-info` (que `complete` corre sin transacción, qué
  lanza, que el actor no sale); `Gateway`: sin transacción (`IllegalTransactionStateException`),
  validación, `PromptAssembler` con `Redactor`, reserva con los contadores bloqueados en orden
  organización → usuario, llamada con plazo, reintentos y *breaker*, `ReplyCleaner`, ajuste y una fila
  de `ai_usage`; una falla libera la reserva del usuario; `InstructionCatalog` con la instrucción del
  tutor; los tipos de error del plan. Además: un puerto en `domain/port` para que `application` lea la
  configuración; los tokens que informa el proveedor se acotan antes de anotarlos; se reserva de más y,
  si el gasto real pasa un tope, los pedidos siguientes se cortan.
- **Listo cuando:** criterios 1, 12 a 15 y 26 + gate en verde.
- **Evidencia:** resultado de `GatewayTest`, `ResilienciaIT` y `GatewayTransaccionIT`; el tiempo medido
  del 12 (plazo más margen). Roturas a propósito: reintentar también los 400 (falla el 13) y llamar al
  proveedor con el *breaker* abierto (falla el 14).

### Evidencia de T4 (2026-12-22)

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 1: sin proveedor, 503 y sin conexión | `GatewayTest.sin_proveedor_es_503_sin_gastar_ni_dejar_filas` (`NoProvider` no tiene cliente HTTP) | — (el "no abre conexión" es del tipo, T3) |
| 12: plazo, falla anotada, cupo del alumno sin bajar. Medido: 6.030 ms con plazo de 6.000 | `ResilienciaIT.un_proveedor_mas_lento_que_el_plazo...` | Dar a cada intento un plazo de 40 s; que el alumno pague la falla; que la organización no pague lo cobrable. "No se guarda la conversación" es de T6 |
| 13: 500 y después 200, 2 intentos; un 400 no se reintenta | `ResilienciaIT.un_500_se_reintenta_y_un_400_no` | Reintentar los 400 |
| 14: 3 fallas en 5 abren; a los 30 s pasa una | `ResilienciaIT.con_tres_fallas_en_cinco_se_abre...` | Llamar con el cortacircuitos abierto |
| 15: con transacción, `IllegalTransactionStateException`; sin conexión tomada al llamar | `GatewayTransaccionIT` | No mirar la transacción; llamar dentro de una |
| 26: función o instrucción que no existen | `GatewayTest.sin_funcion_o_sin_instruccion_no_se_llama` | La clave desconocida usada como instrucción |
| Tope de llamadas a la vez | `GatewayTest.con_el_tope_de_llamadas_a_la_vez...` | Sin tope; no soltar el permiso |
| Ni pedido, ni respuesta, ni error del adaptador en el log | `GatewayTest.ni_el_pedido_ni_la_respuesta...` | Loguear el mensaje de la excepción |
| Tokens informados acotados | `ResilienciaIT.los_tokens_que_informa_el_proveedor_se_acotan` | Creer la entrada; creer la salida |
| Respuesta vacía: la paga la organización, no el alumno | `ResilienciaIT.una_respuesta_vacia...` | Las dos de "paga" de arriba |
| Caída entre reserva y ajuste: la reserva queda | `ResilienciaIT.si_no_se_llega_a_ajustar...` | — |

Qué fila bloquea cada paso de `Gateway` que escribe: la reserva y el ajuste, cada uno en su transacción corta (sin
anidar), bloquean el contador de la organización y después el del usuario (`QuotaCounters`), releídos. La hora de la
reserva se toma después del segundo bloqueo y, si cruzó la medianoche UTC, se bloquean los del día nuevo. El ajuste
usa el día de la reserva. Las carreras las prueba T5 (`TopesConcurrentesIT`), que es donde hay topes que fijar.

**Si la aplicación se cae** (o falla la base) entre la reserva y el ajuste: la reserva queda en los contadores de ese
día y cuenta contra los topes hasta que cambia el día UTC (se frena de más, nunca de menos); el pedido no queda en
`ai_usage`. No hay tarea que la libere.

Las decisiones de T4 están en `PLAN.md` §11 n.º 240 a 247, como quedaron después de la revisión.

T4 aplicaba los valores de fábrica a todos; los ajustes de cada organización y `ai-disabled` llegaron con T5.

## T5 — Ajustes de la organización y consumo

- **Depende de:** T4
- **Puede tocar:** `backend/**/ai/**` (menos `spi` e `infrastructure/provider`), tests de `ai`
- **No puede tocar:** otros módulos
- **Qué hacer:** `AiAccess` (una sola clase) y los tres permisos con su `PermissionGrants`;
  `GET`/`PUT /settings` (sin fila: apagada con los valores de fábrica; topes contra los techos);
  `GET /usage` (hasta 92 días); los topes de la organización y del usuario aplicados en `Gateway` con los
  ajustes; `ai-disabled`; `nosniff` en `/api/v1/ai/**` si `platform` no lo pone. El tope de tokens por
  usuario y día tiene **50.000 de fábrica y techo 600.000** (propuesta). La cuenta: un mensaje del tutor se
  estima en 3.000 tokens (512 de salida y unos 2.500 de entrada con los 6 turnos; no está medido).
  De fábrica, 15 mensajes (el tope por desafío) x 3.000 = 45.000, redondeado a 50.000: un 2,5 % de los
  2.000.000 de la organización, parecido a 60 de 2.000 llamadas. Techo, 200 mensajes (su techo) x 3.000 =
  600.000: un 3 % de los 20.000.000.
- **Listo cuando:** criterios 9 a 11, 22 y 23 (9 y 10 contra `AiGateway`, sin el tutor) + gate en verde.
- **Evidencia:** resultado de `AjustesIaIT`, `ConsumoIT`, `TopesIT` y `TopesConcurrentesIT`; la salida
  de la carrera del 10; la tabla "Quién puede qué" con los permisos reales de cada rol
  (`AiAccessTest`). Roturas a propósito: reservar sin bloquear el contador (la carrera pasa el tope) y
  aceptar un tope por encima del techo (falla el 11).

### Evidencia de T5 (2026-12-22)

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 9: tope de llamadas, de tokens y de costo de la organización, y del usuario; 429 con `Retry-After`, sin llamar; el costo sale de la tarifa | `TopesIT` | Sin tope de costo; sin tope de tokens; sin tope del usuario |
| 10: un mensaje libre y dos a la vez, pasa uno | `TopesConcurrentesIT.con_un_mensaje_libre...` (cada pedido por una puerta distinta, para que llegue a la base) | Reservar sin bloquear el contador (fallan las tres carreras) |
| 10: los dos primeros pedidos del día a la vez | `TopesConcurrentesIT.los_dos_primeros_pedidos...` | Sin reintento al chocar la creación |
| Medianoche mientras se espera el bloqueo | `TopesConcurrentesIT.quien_espera_el_bloqueo...` | Tomar el día antes del bloqueo |
| 11: de 0 a los techos; uno más, negativo, faltante, 3 decimales o entero con decimales, 400 | `AjustesIaIT.los_topes_van_de_cero_a_los_techos` | Aceptar techo + 1 |
| 22: ajustes, solo el administrador, sin clave ni dirección ni tarifa, `nosniff`; cada organización los suyos | `AjustesIaIT` | Dar los ajustes al gestor |
| Dos cambios de ajustes a la vez | `AjustesIaIT.dos_cambios_a_la_vez...` | Cambiar sin bloquear la fila |
| 23: consumo por día y función, sin textos ni personas; 92 días sí, 93 no; el de la propia organización | `ConsumoIT` | Aceptar 93 días; dar el consumo al docente |
| `ai-disabled`: sin fila, apagada o tutor apagado, sin llamar ni crear contadores | `TopesIT.sin_fila_o_apagada...` | No mirar `enabled`; no mirar `tutorEnabled` |
| Gasto real mayor que lo reservado: se entrega, se anota y corta los siguientes (§11 n.º 208) | `TopesIT.si_el_gasto_real_pasa_el_tope...` | Al usuario no se le anota el exceso |
| Guardado por encima del techo: vale el techo | `TopesIT.lo_guardado_por_encima_del_techo...` | Aplicar lo guardado tal cual |
| Aislamiento: una organización gasta su tope y la otra sigue | `TopesIT.el_tope_de_llamadas_de_la_organizacion...`, `ConsumoIT`, `AjustesIaIT` | — |

Quién puede qué (permisos reales, `AiAccess`; `AiAccessTest`):

| Rol | `ai.settings.manage` | `ai.usage.read` | `ai.tutor.use` |
|---|---|---|---|
| Administrador | sí | sí | no |
| Gestor | no | no | no |
| Docente | no | no | no |
| Alumno | no | no | sí |

Carrera del criterio 10: con la fila de la organización tomada por el test, los dos pedidos quedan esperando en
PostgreSQL (`pg_stat_activity`); al soltarla salen `ok` y `ai-quota-exceeded`, con `calls` 2 y `reserved_calls` 0.

Contra la app (perfil `local`, puerto 8091, `provider: none`): `GET /settings` 200 apagada con los valores de fábrica
y `nosniff`; `PUT` sobre el techo 400; `PUT` válido 200; `GET /usage` 200 y 400 con 93 días; el docente, 403.

Filas que se bloquean: `SettingsService.update` bloquea la fila de ajustes de la organización (si no hay, inserta; dos
primeras a la vez chocan contra el único y la que pierde reintenta). `Gateway` lee los ajustes con los dos contadores
ya bloqueados.

Las decisiones de T5 están en `PLAN.md` §11 n.º 248 y 249. `AiProperties.Ceilings` suma `userDailyTokens` (600.000),
con un constructor de cinco campos para no cambiar los tests de T3.

`nosniff` ya lo pone `platform` (cabeceras de Spring Security): `ai` no agregó nada.

Quedan para después: el tope por desafío (guardado y editable, lo aplica T6) y el criterio 1 "los ajustes dicen
`provider: none`" (comprobado a mano contra la app; en los tests el proveedor es `scripted`). El mapa de
funcionalidades es de T7.

### Corrección de la revisión de T4 y T5 (2026-12-22)

| Hallazgo | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 1: 400, 413, 422 y 200 vacío no cuentan para el cortacircuitos; resultado neutro | `ResilienciaIT.un_pedido_rechazado...`, `.una_prueba_que_termina_en_neutro...`, `FallasDelProveedorTest` | Que un 400 cuente; que una vacía cuente; 413 y 422 como del proveedor; la prueba neutra no libera; la prueba neutra cierra |
| 2 y 5: una en curso por persona y freno tras 5 fallas propias; lo rechazado sin llamar no deja fila | `GatewayTest.una_persona_tiene...`, `.con_cinco_fallas_propias...`, `.las_fallas_del_proveedor...`, `PersonBrakeTest` | Sin una en curso; sin freno; que frenen las del proveedor; la ventana no vence; memoria sin cota; dejar fila sin llamar |
| 3: un 200 cortado se cobra y no se reintenta | `ResilienciaIT.un_200_con_el_cuerpo_cortado...` | Tratarlo como falla de conexión |
| 4: reserva por bytes no ASCII | `TopesIT.un_texto_de_emojis...`, `ReservaDeEntradaTest` | Reservar solo por caracteres |
| 6: tokens que no entran en `int`, la cota | `FallasDelProveedorTest.una_cuenta_con_decimales...`, `OpenAiCompatibleProviderTest.sin_cuenta_de_tokens...` | Tratarlos como ausentes |
| 7: ajuste y consumo en el día de la reserva | `ResilienciaIT.el_ajuste_y_el_consumo...` | Ajustar en el día actual; anotar con la hora del ajuste |
| 7: un solo plazo para todos los intentos | `ResilienciaIT.el_plazo_es_uno_solo...` | El plazo entero a cada intento |
| 7: `INVALID_REPLY` cuenta y se cobra | `ResilienciaIT.una_respuesta_inservible...` | No contarlo; no cobrarlo |
| 7: los ajustes se leen con los contadores bloqueados | `TopesConcurrentesIT.apagar_la_ia_mientras...` | Leerlos antes |

De `OpenAiCompatibleProviderTest` (T3) cambiaron dos expectativas, las que la revisión pide cambiar: un 400 es
`HTTP_REJECTED` (era `HTTP_4XX`) y 99999999999 tokens es el mayor `int` (era `null`).

### Lo que T6 tiene que saber

- `AiGateway.complete` corre sin transacción y sin alcance transaccional: ni el controller ni el servicio que la
  llama pueden ser `@Transactional`.
- El tope por desafío no se puede revisar con la fila del usuario bloqueada mientras se llama: va en una transacción
  propia antes, y otra vez al guardar. Una persona tiene una sola llamada en curso (en esta instancia).
- 429 `ai-quota-exceeded` sale por tres motivos (tope del día, consulta en curso, fallas seguidas), todos con
  `Retry-After`; un doble clic da 429. No reintentar solo.
- Lo rechazado sin llamar no deja fila en `ai_usage`: el criterio 12 y el 13 cuentan filas solo de lo que llegó al
  proveedor.
- Un pedido rechazado por el proveedor (400, 413, 422) o una respuesta vacía son 503 para el alumno y cuentan para su
  freno: un test que programe varias fallas tiene que usar alumnos distintos o su propia puerta (`Puerta`).
- El cortacircuitos y los frenos del bean del contexto son compartidos por todos los tests: las fallas se programan
  contra una puerta propia.
- Las tareas T6 y T7 siguen valiendo.

## T6 — Tutor del intento práctico

- **Depende de:** T5 y `practical/T1`
- **Puede tocar:** `backend/**/ai/**` (menos `spi` e `infrastructure/provider`), tests de `ai`
- **No puede tocar:** otros módulos (el contenido de prueba de `challenges` en `ChallengesTestBeans`
  se usa tal como lo dejó `practical/T1`)
- **Qué hacer:** `POST` y `GET /tutor/attempts/{attemptId}/messages`: intento del alumno, abierto, no en
  corrección, de un desafío `PRACTICAL`, alumno validado (`courses.spi`), IA y tutor prendidos; los datos
  de quien escribe para `Redactor` (`identity.spi.AccountDirectory` y `courses.spi.CohortRoster`); el
  contexto (título y últimos 6 turnos); el tope por desafío con la fila del usuario bloqueada; guardar los
  dos turnos solo si hubo respuesta. El tope de mensajes del tutor por desafío es por día.
- **Listo cuando:** criterios 5 a 8 y 16 a 21 (7 y 8 se suman a `TopesIT` por el endpoint del tutor) +
  gate en verde.
- **Evidencia:** resultado de `TutorIT` con lo que registró `ScriptedModelProvider` para el criterio 5
  (con datos inventados: el pedido con las marcas y sin identidad). Roturas a propósito: no pasar el
  mensaje por `Redactor` (falla el 5), aceptar un intento teórico (falla el 19) y guardar el turno cuando
  el proveedor falla (falla el 12 en `TutorIT`).

### Evidencia de T6 (2026-12-22)

Entró entera en un pull request (unas 320 líneas de producción, solo `ai`): no se partió.

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 5: al proveedor llegan las marcas y ninguna identidad | `TutorIT.al_proveedor_no_llega_ningun_dato_de_quien_escribe` | No pasarle a la puerta los datos de quien escribe |
| 6: instrucción, título, 6 turnos y el mensaje | `TutorIT.van_la_instruccion_el_titulo_y_los_ultimos_seis_turnos` | Leer 4 turnos en vez de 6 |
| 7: IA o tutor apagado, 403 sin llamar | `TopesIT.por_el_tutor_apagada_es_403_sin_llamar` | Que el tutor no mire los ajustes (deja creado el contador) |
| 8: 60 en el día o 15 en el desafío, 429 con `Retry-After` | `TopesIT.por_el_tutor_los_topes_del_dia_y_del_desafio` | — |
| 8: el tope, con la fila bloqueada y el día tomado después | `TutorConcurrenteIT` (tres) | Contar sin bloquear; no volver a mirar al guardar; tomar la hora antes del bloqueo |
| 12: si el proveedor falla, ni turnos ni cupo | `TutorIT.si_el_proveedor_falla...` | Guardar el mensaje cuando falla |
| 16 y 17: texto limpio en JSON, `nosniff`, cortada en 8.000, vacía 503 | `TutorIT.la_respuesta_es_texto_limpio_dentro_de_un_json` | No pasar `truncated` |
| 18: respuesta, lo que queda, dos turnos y una fila de consumo | `TutorIT.responde_guarda_los_dos_turnos...` | Contar mal lo que queda en el desafío |
| 19: teórico, cerrado, en corrección o vencido 409; ajeno 404; personal y retirado 403 | `TutorIT.un_intento_teorico...`, `.solo_el_alumno_dueno_que_cursa` | Aceptar un teórico; no usar `lockOpen`; no filtrar por dueño |
| 20: de 1 a 2.000, también hangul y emojis | `TutorIT.el_mensaje_va_de_1_a_2000...` | Aceptar 2.001 |
| 21: del más viejo al más nuevo, de a 100 como mucho | `TutorIT.la_conversacion_va_del_mas_viejo...` | Ordenar al revés |

Corrección de la revisión (2026-12-22):

| Hallazgo | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 1: el tope es por alumno y desafío | `TutorIT.el_tope_del_desafio_cuenta_por_alumno_en_todos_sus_intentos` | Contar por intento; contar a todos los alumnos |
| 2: con la IA apagada se lee | `TutorIT.con_la_ia_o_el_tutor_apagados_se_lee_pero_no_se_escribe` | Mirar los ajustes al leer |
| 3: un mensaje sin nada visible es 400 | `TutorIT.el_mensaje_va_de_1_a_2000...` | Volver a `isBlank` |
| 4: `toString` sin texto | `TextoOcultoTest` | Que muestren el texto |
| 5: el contexto en un renglón | `PromptAssemblerTest.un_texto_de_contexto_queda_en_un_solo_renglon...` | No juntarlo |
| 6: valor de `Retry-After` del desafío | `TutorConcurrenteIT.el_tope_del_desafio_dice_cuanto_falta_para_manana` | Devolver 1 |
| Intento cerrado mientras responde (n.º 293) | `TutorConcurrenteIT.si_el_intento_se_cierra_mientras_responde_se_guarda_igual` | Volver a comprobarlo después de llamar |

Qué fila bloquea cada paso de `TutorService`, cada uno en su transacción corta y sin anidar: el intento
(`lockOpen`, se suelta enseguida), el contador del usuario antes de llamar y el mismo contador al guardar.
`TutorIT` le habla al endpoint por HTTP con el proveedor de prueba; el camino completo no se probó a mano contra la
app, porque publicar un desafío práctico fuera de los tests pide GitHub.

Las decisiones están en `PLAN.md` §11 n.º 290 a 295. `docs/mapa-funcionalidades/ia.md` ya tiene ajustes, consumo y
tutor: a T7 le queda revisarlo. T7 sigue valiendo.

## T7 — Secretos, aislamiento, mapa y cierre

- **Depende de:** T6
- **Puede tocar:** tests de `ai`, `docs/mapa-funcionalidades`
- **No puede tocar:** `backend/src/main` (salvo arreglos de `ai` que encuentre esta tarea, anotados
  acá), otros módulos
- **Qué hacer:** `SecretosIaIT` (criterio 4 de punta a punta: la clave de los tests en respuestas,
  `ai_usage`, `ai_tutor_message` y el log capturado, con un proveedor que la devuelve en su error);
  `AislamientoIaIT` (cada endpoint y los topes); la entrada del mapa (`ia.md`) y su fila en el `README`;
  medir `./mvnw verify -Dmodulo=ai`. Si el dueño lo pide y ya decidió el hueco n.º 1, una corrida manual
  contra un proveedor real con la app en `local` y la clave en una variable (nunca escrita en un archivo
  del repositorio), con mensajes inventados.
- **Listo cuando:** criterios 4 y 24 + todos los de T1 a T6 siguen verdes + gate en verde con el backend
  completo.
- **Evidencia:** resultado de `SecretosIaIT` (dónde se buscó y cuántas coincidencias: cero) y
  `AislamientoIaIT`; tiempo del módulo y del gate (anotados en `PLAN.md` §12); si hubo corrida real, el
  proveedor, el modelo, la latencia y los tokens de cada turno (sin textos); salida de
  `git gate --agente=<modelo>-<esfuerzo> --tarea=ai/T7`. Rotura a propósito: loguear la clave al armar el
  cliente del proveedor (falla el 4 por el log).

### Evidencia de T7 (2026-12-22)

| Criterio | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 4: la clave no sale | `SecretosIaIT` | Loguear la clave (nivel `debug`) al armar el cliente: falla por el log. No descartar la respuesta que la repite: 200 en vez de 503 |
| 1: por la API, 503 y `provider: none` | `SinProveedorIT` | Que `NoProvider` se llame de otra forma |
| 24: aislamiento | `AislamientoIaIT` | No filtrar el intento por dueño: 200 en vez de 404. Quitar `@TenantId` de `UsageRecord`: el consumo suma las dos organizaciones |

`SecretosIaIT` usa el adaptador real, armado por `AiConfig`, contra un servidor local que responde un 401 con la clave
en el cuerpo y después un 200 que la repite. Buscó en: las 5 respuestas de la API (cuerpo y encabezados; las dos del
tutor, la conversación, los ajustes y el consumo), las tablas `ai_usage`, `ai_tutor_message`, `ai_quota_counter` y
`ai_org_settings`, y todo el log con `com.aulaquest` en `TRACE`. Coincidencias: cero. El servidor sí la recibió, en
`Authorization`.

`SecretosIaIT` y `SinProveedorIT` ponen, mientras duran, otro proveedor detrás de los controllers (`Instalada`), sin
abrir un segundo contexto de Spring.

No se encontraron defectos en `backend/src/main`. No se modificó ningún test que ya existía.

### Criterios de la spec y sus tests

`ai/` es `backend/src/test/java/com/aulaquest/ai`.

| # | Qué pide | Test |
|---|---|---|
| 1 | Sin proveedor: 503, sin conexión, `provider: none` | `SinProveedorIT`, `GatewayTest.sin_proveedor_es_503...`, `AiPropertiesTest.sin_configurar...`. "Sin conexión" lo da el tipo: `NoProvider` no tiene cliente HTTP, no hay a quién espiar |
| 2 | Configuración incompleta no arranca | `AiPropertiesTest.al_que_le_falta_algo_no_arranca`, `.una_direccion_que_no_es_segura...` |
| 3 | Qué manda el adaptador | `OpenAiCompatibleProviderTest.manda_el_modelo...`, `.no_sigue_una_redireccion` |
| 4 | La clave no sale | `SecretosIaIT`, `OpenAiCompatibleProviderTest.un_error_lleva_solo_la_categoria...` |
| 5 | Sin identidad y saneado | `TutorIT.al_proveedor_no_llega_ningun_dato_de_quien_escribe`, `RedactorTest` |
| 6 | Instrucción, título y 6 turnos | `TutorIT.van_la_instruccion...`, `PromptAssemblerTest.salen_los_ultimos_seis_turnos...` |
| 7 | Apagada: 403 sin llamar | `TopesIT.por_el_tutor_apagada...`, `.sin_fila_o_apagada...` |
| 8 | 60 al día o 15 por desafío | `TopesIT.por_el_tutor_los_topes...`, `TutorConcurrenteIT.el_tope_del_desafio_dice_cuanto_falta...` |
| 9 | Topes de la organización | `TopesIT.el_tope_de_llamadas...`, `.el_tope_de_tokens...`, `.el_tope_de_costo_usa_la_tarifa` |
| 10 | Dos a la vez | `TopesConcurrentesIT.con_un_mensaje_libre...` |
| 11 | Topes de 0 al techo | `AjustesIaIT.los_topes_van_de_cero_a_los_techos` |
| 12 | Plazo vencido | `ResilienciaIT.un_proveedor_mas_lento...`, `TutorIT.si_el_proveedor_falla...` |
| 13 | Reintento de 500, no de 400 | `ResilienciaIT.un_500_se_reintenta_y_un_400_no` |
| 14 | Cortacircuitos | `ResilienciaIT.con_tres_fallas_en_cinco...`, `BreakerTest` |
| 15 | Sin transacción | `GatewayTransaccionIT` |
| 16 | HTML como texto en JSON, `nosniff` | `TutorIT.la_respuesta_es_texto_limpio...` |
| 17 | Limpieza, corte y vacía | `TutorIT.la_respuesta_es_texto_limpio...`, `ReplyCleanerTest` |
| 18 | Respuesta, lo que queda y lo guardado | `TutorIT.responde_guarda_los_dos_turnos...` |
| 19 | Quién y con qué intento | `TutorIT.un_intento_teorico...`, `.solo_el_alumno_dueno_que_cursa` |
| 20 | De 1 a 2.000 | `TutorIT.el_mensaje_va_de_1_a_2000...` |
| 21 | Conversación paginada | `TutorIT.la_conversacion_va_del_mas_viejo...` |
| 22 | Ajustes | `AjustesIaIT` |
| 23 | Consumo | `ConsumoIT` |
| 24 | Dos organizaciones | `AislamientoIaIT`, `TopesIT.el_tope_de_llamadas...`, `AjustesIaIT`, `ConsumoIT` |
| 25 | Ningún proveedor real en los tests | `ProveedorDePruebaIT` |
| 26 | Función o instrucción inválidas | `GatewayTest.sin_funcion_o_sin_instruccion_no_se_llama`. Una función no declarada no se puede escribir (`AiFunction` es un enum): se prueba la nula |

### Lo que queda pendiente

- **Corrida contra un proveedor real: no hecha.** Falta que el dueño decida si el texto de los alumnos puede salir y
  con qué proveedor (`plan.md`, huecos n.º 1). Sin ella no se sabe la latencia, los tokens reales de un turno (la
  estimación de 3.000 no está medida) ni si la instrucción del tutor guía sin resolver.
- La IA apagada mientras el modelo responde: `TutorConcurrenteIT.si_la_ia_se_apaga_mientras_responde_se_guarda_igual`
  (`PLAN.md` §11 n.º 293); falla si se vuelven a mirar los ajustes al guardar.
- El camino del tutor no se probó a mano contra la app: publicar un práctico fuera de los tests pide GitHub.

Tiempos (`PLAN.md` §12): módulo, de 87 a 93 s; backend completo, 309 s en verde (2.008 unitarios y de arquitectura,
803 de integración). `git gate` no tiene una opción para pedir el backend completo: por el alcance prueba `ai`, y el
completo se corrió aparte con `./mvnw clean verify`.
