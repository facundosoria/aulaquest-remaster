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
