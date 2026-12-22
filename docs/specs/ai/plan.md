# Plan: puerta única a los modelos y tutor del intento práctico

Tamaño de partida (`services/llm-service`, `PLAN.md` §4 y §8): 268k líneas de código y 385k de tests,
269 migraciones y 229 tablas, en un `app` y siete módulos de proveedor (`provider-spi`, `-fake`,
`-openai-compatible`, `-anthropic`, `-gemini`, `-onnx-local`, `-onnx-toxicity`, `-chatgpt-codex`). De
todo eso, esta spec toma la puerta a los modelos con un solo proveedor (OpenAI-compatible), los topes,
el registro de consumo, la resiliencia y el tutor. Rutas abreviadas como en `spec.md` (`llm/`,
`llm-yml`, `llm-prod`, `llm-readme`, `reg`).

## Enfoque

- **Una sola puerta y un solo punto por regla** (`AGENTS.md` n.º 7). Todo pedido a un modelo pasa por
  `ai.application.Gateway` (expuesto como `ai.spi.AiGateway`), que en este orden: comprueba que no haya
  transacción, valida el pedido, arma el texto con `domain/rules/PromptAssembler` (que solo acepta piezas
  tipadas y pasa todo texto de una persona por `Redactor`), reserva cupo, llama al proveedor con plazo,
  reintentos y *breaker*, limpia la respuesta con `domain/rules/ReplyCleaner` y ajusta el consumo. Una
  función nueva no puede saltearse nada de eso: el adaptador del proveedor solo lo ve `Gateway`.
- **Minimizar por construcción.** `AiRequest` no tiene campos para el id de cuenta, el correo ni el
  nombre: el actor viaja aparte (`AiActor`, solo para los topes y el consumo) y nunca llega al
  adaptador. El adaptador recibe un `ModelPrompt` (instrucción, mensajes con rol y texto, salida máxima)
  y nada más. `Redactor` es una capa de más sobre el texto libre, no la garantía.
- **La respuesta es texto.** `ReplyCleaner` copia solo los caracteres de categorías permitidas (lista de
  lo permitido por categoría Unicode, no expresiones regulares de lo prohibido) y corta en 8.000. La API
  la devuelve en JSON; nadie arma HTML con ella.
- **Topes con reserva y bloqueo.** Los contadores del día (`ai_quota_counter`, uno por organización y
  día, y uno por usuario y día) se bloquean con `SELECT … FOR UPDATE` en una transacción corta antes de
  llamar; si la fila no existe se crea, y si dos la crean a la vez, el que pierde contra el único vuelve
  a empezar una vez y la encuentra (como `reporting.application.ActivityRecorder`). Orden de bloqueos,
  siempre: organización → usuario. La llamada al proveedor va **fuera de transacción**; el ajuste es otra
  transacción corta con el mismo orden. El tope por desafío del tutor se cuenta con la fila del usuario
  bloqueada (todo lo que hace ese alumno ese día pasa por ella).
- **El proveedor lo elige la configuración.** `ModelProvider` es un puerto de `ai.domain.port`; hay tres
  implementaciones: `NoProvider` (`none`, responde "no disponible" sin abrir una conexión),
  `OpenAiCompatibleProvider` (el `HttpClient` de la JDK, sin redirecciones, plazo por llamada) y, solo en
  los tests, `ScriptedModelProvider`. La configuración se valida al arrancar.
- **El *breaker* vive en memoria** del proceso, por proveedor, con el `Clock` de `platform`. Una sola
  instancia (como las n.º 18 y 38 de `PLAN.md` §11).
- **Sin eventos.** `ai` no publica ni escucha eventos en este núcleo; pregunta en el momento a
  `challenges.spi`, `courses.spi` e `identity.spi`.

## Contratos

### API (`/api/v1/ai`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /settings` | `ai.settings.manage` | — | 200 `SettingsResponse` |
| `PUT /settings` | `ai.settings.manage` | `SettingsRequest` | 200 `SettingsResponse` |
| `GET /usage?from=&to=` | `ai.usage.read` | fechas UTC, hasta 92 días | 200 `[UsageDay]` |
| `POST /tutor/attempts/{attemptId}/messages` | `ai.tutor.use` y dueño | `{message}` | 200 `TutorReply` |
| `GET /tutor/attempts/{attemptId}/messages?page=&size=` | `ai.tutor.use` y dueño | — | 200 `PageResponse<TutorMessage>` |

- `SettingsRequest`: `{enabled, tutorEnabled, limits: {orgDailyCalls, orgDailyTokens, orgDailyCostUsd,
  userDailyCalls, userDailyTokens, tutorMessagesPerChallenge}}`. Enteros de 0 al techo; el costo, de 0
  al techo con dos decimales.
- `SettingsResponse`: lo anterior más `{provider, model, ceilings: {…}}`. Nunca la clave, la URL ni la
  tarifa.
- `UsageDay`: `{day, function, calls, failures, inputTokens, outputTokens, costUsd}`.
- `TutorReply`: `{studentMessage: TutorMessage, reply: TutorMessage, truncated, remainingToday,
  remainingInChallenge}`. `TutorMessage`: `{id, role, text, createdAt}`; `role`: `STUDENT`, `TUTOR`.
- Toda respuesta de `/api/v1/ai/**` lleva `Content-Type: application/json` y
  `X-Content-Type-Options: nosniff` (si `platform` no lo pone ya, lo pone `ai` para su prefijo).

### Errores (`ai.spi.AiProblem`)

| Tipo | Status | Cuándo |
|---|---|---|
| `ai-disabled` | 403 | La IA o el tutor están apagados en la organización |
| `ai-quota-exceeded` | 429 | Un tope del día (organización o usuario) o del desafío; con `Retry-After` |
| `ai-unavailable` | 503 | Sin proveedor, *breaker* abierto, plazo vencido, error del proveedor o respuesta vacía; sin detalle del proveedor |
| `tutor-not-available` | 409 | El intento no es práctico, no está abierto o está en corrección |

Lo demás usa `VALIDATION_ERROR`, `FORBIDDEN` y `NOT_FOUND`.

### Permisos

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `ai.settings.manage` | administrador | `llm.consumption.write`, `backoffice.llm.write` (`reg:979-985`, `:2695-2701`) |
| `ai.usage.read` | administrador | `llm.consumption.read` (`reg:972-978`) |
| `ai.tutor.use` | alumno | `practical-challenge.git-authorization.read`, "Usar tutoría" (`reg:1940-1946`) |

Se declaran con `PermissionGrants`. Una sola clase, `AiAccess`, decide.

### Entre módulos

`ai.spi`:

```java
public enum AiFunction { TUTOR }                       // una función nueva entra con su spec y sus topes

public record AiActor(UUID accountId) {}               // para topes y consumo; nunca llega al proveedor
public record AiTurn(Role role, String text) { public enum Role { PERSON, MODEL } }
public record AiRequest(AiFunction function,
                        String instructionKey,         // clave de un texto fijo del código de quien llama
                        List<String> context,          // textos que no son de una persona (título, etc.)
                        List<AiTurn> turns,            // el último es el de la persona
                        PersonText redactWith) {}      // datos de quien escribe, para sanear; no salen
public record PersonText(String firstNames, String lastNames, String email, String studentNumber) {}
public record AiReply(String text, boolean truncated, int inputTokens, int outputTokens) {}

public interface AiGateway {                           // NEVER: sin transacción
    /** ai-disabled, ai-quota-exceeded o ai-unavailable como ProblemException. */
    AiReply complete(AiActor actor, AiRequest request);
}
```

- Topes del pedido: hasta 10 textos de contexto de hasta 4.000 caracteres, hasta 13 turnos de hasta
  8.000; si no, `IllegalArgumentException` (es un error de programación de quien llama).
- `complete` pregunta por la organización del hilo y lanza `IllegalStateException` sin ella.
- Las instrucciones son textos fijos registrados por función (`InstructionCatalog`), nunca texto de una
  persona: el del tutor guía con preguntas y no da la solución.

Usa: `challenges.spi.AttemptDirectory` (dueño, estado y `gradingPending` del intento) y
`ChallengeDirectory` (tipo y título), `courses.spi.CohortMemberships` (alumno validado),
`courses.spi.CohortRoster` (legajo, para sanear), `identity.spi.AccountDirectory` (nombre y correo,
para sanear), `platform` (seguridad, `TenantScope`, `Clock`, `Pages`). `gradingPending` y
`ChallengeKind.PRACTICAL` llegan con `practical/T1`.

No implementa puertos de otros módulos ni publica eventos.

### Proveedor (`ai.domain.port.ModelProvider`)

```java
public record ModelPrompt(String instruction, List<Message> messages, int maxOutputTokens) {}
public record ModelAnswer(String text, Integer inputTokens, Integer outputTokens) {}
public interface ModelProvider {
    String id();                                        // "none", "openai-compatible", "scripted"
    ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure;
}
```

- `OpenAiCompatibleProvider`: `POST {base-url}/chat/completions` con `model`, `messages`,
  `max_tokens`, `store: false`, sin `user`; clave en `Authorization: Bearer`; un error se arma con el
  status y la categoría (`TIMEOUT`, `CONNECTION`, `HTTP_429`, `HTTP_5XX`, `HTTP_4XX`, `INVALID_REPLY`),
  nunca con el cuerpo. Si el proveedor no informa tokens, el ajuste deja la reserva como gastada.
- Configuración (`aulaquest.ai.*`): `provider` (`none`), `base-url`, `model`, `api-key` (de
  `AULAQUEST_AI_API_KEY`), `usd-per-1k-tokens`, `max-output-tokens` (512), `tutor-timeout` (6 s),
  `retry.max-attempts` (3), `retry.backoff` (200 ms), `breaker.min-calls` (5), `breaker.failure-rate`
  (50), `breaker.open-wait` (30 s), y los techos de los topes. Ninguno con valor de proveedor real en
  `application.yml`.

### Datos (prefijo `ai_`, todas por organización)

- `ai_org_settings`: id, organization_id (único), enabled, tutor_enabled, org_daily_calls,
  org_daily_tokens `bigint`, org_daily_cost_usd `numeric(10,2)`, user_daily_calls, user_daily_tokens,
  tutor_messages_per_challenge, updated_by, updated_at. Sin fila: apagada, con los valores de fábrica.
- `ai_quota_counter`: id, organization_id, day `date`, scope (`ORG`, `USER`), account_id nulo (nulo
  solo con `ORG`), calls, tokens `bigint`, cost_usd `numeric(12,6)`, reserved_calls, reserved_tokens,
  reserved_cost_usd, updated_at. Único `(organization_id, day, scope, account_id)` con
  `NULLS NOT DISTINCT`.
- `ai_usage`: id, organization_id, day, function, account_id, outcome (`OK`, `FAILED`,
  `UNAVAILABLE`), failure `varchar(20)` nulo, attempts `int`, input_tokens, output_tokens, cost_usd
  `numeric(12,6)`, latency_ms, provider `varchar(40)`, model `varchar(100)`, created_at. Índice
  `(organization_id, day)`. **Sin texto** del pedido ni de la respuesta.
- `ai_tutor_message`: id, organization_id, attempt_id, challenge_id, student_id, role, text `text`
  `CHECK (char_length(text) <= 8000)`, created_at. Índices `(attempt_id, created_at)` y
  `(challenge_id, student_id)`.

Topes de las columnas contra lo que entra (`AGENTS.md` n.º 8): el mensaje del alumno se cuenta en
caracteres (2.000) y la respuesta limpia también (8.000); `text` en PostgreSQL no tiene límite de
bytes. El modelo se guarda cortado a 100 caracteres. Cada uno lleva su test en el máximo con caracteres
de más de un byte.

## Qué se toca

| Parte | Cambio |
|---|---|
| `ai` (las cinco capas) | Todo lo de esta spec |
| `ai.spi.AiProblem` | Los cuatro tipos de error, en un enum que implementa `ProblemKind` |
| `db/migration/ai` | Una migración con las cuatro tablas |
| `AiTestBeans` (tests de `ai`) | `ScriptedModelProvider` (`@Primary`, programable: respuesta, tokens, demora, falla, y registro de cada `ModelPrompt` recibido) y `aulaquest.ai.provider=scripted` en la configuración única de tests |
| `application*.yml` | Las propiedades `aulaquest.ai.*` con `provider: none`; en `local`, el proveedor de una variable |
| `docs/mapa-funcionalidades` | IA: ajustes, consumo y tutor |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 | `GatewayTest` (unitario, con `NoProvider`: `ai-unavailable` y ninguna conexión, porque `NoProvider` no tiene cliente HTTP) y `AiPropertiesTest` (sin `aulaquest.ai.provider`, el valor es `none` y los ajustes lo informan) |
| 2 | `AiPropertiesTest` (unitario, sin Spring) |
| 3 | `OpenAiCompatibleProviderTest` contra un `HttpServer` de la JDK |
| 4 | `OpenAiCompatibleProviderTest` y `SecretosIaIT` (busca la clave de los tests en respuestas, `ai_usage` y el log capturado) |
| 5, 6 | `RedactorTest`, `PromptAssemblerTest` y `TutorIT` (lo que registró `ScriptedModelProvider`) |
| 7 a 9, 11 | `TopesIT`; `QuotaTest` |
| 10 | `TopesConcurrentesIT`: dos hilos con un `CountDownLatch`, uno toma el bloqueo del usuario y espera |
| 12 a 14 | `ResilienciaIT` con demoras y fallas programadas y el `Clock` de prueba; `BreakerTest` |
| 15 | `GatewayTransaccionIT` |
| 16, 17 | `ReplyCleanerTest` y un caso por la API en `TutorIT` |
| 18 a 21 | `TutorIT` (con el contenido de prueba de `challenges` y un desafío `PRACTICAL`) |
| 22, 23 | `AjustesIaIT`, `ConsumoIT` |
| 24 | `AislamientoIaIT` con dos organizaciones |
| 25 | `ProveedorDePruebaTest` (el bean y las propiedades del contexto de tests) |
| 26 | `GatewayTest` |

Ninguno llama a un proveedor real. El adaptador real se prueba solo contra el `HttpServer` local.

## Riesgos

- **El texto del alumno sale a un tercero.** Es lo que hace un tutor con un modelo externo. Se reduce
  (sin identidad, saneado, `store: false`, solo la conversación de ese intento) pero no se elimina. Por
  eso todo arranca apagado (huecos n.º 1).
- **El saneo no ve todo.** Un dato escrito de otra forma ("mi DNI es treinta millones…") sale. No es una
  regla de seguridad y no se presenta como tal.
- **El tutor se puede convencer de dar la solución.** La instrucción no es una frontera; el viejo tenía
  capas de guardarraíles (`llm-yml:1107-1114`, clasificador de intención). Queda para
  `ai-guardarrailes`; mientras, el docente decide prender el tutor.
- **La estimación de tokens de entrada es gruesa** (caracteres sobre 3, sin tokenizador): la reserva
  puede frenar un poco antes del tope. Se ajusta con lo que informa el proveedor.
- **El *breaker* en memoria** se pierde al reiniciar; con varias instancias, cada una tendría el suyo.
- **La tarifa es una cota** que pone el operador; si es baja, el tope de costo frena tarde (como avisaba
  el viejo, `llm-yml:623-627`).

## Decisiones para `PLAN.md` §11

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El núcleo es la puerta a los modelos, los ajustes y topes por organización, el consumo y el tutor del intento práctico | Es lo que toda función de IA necesita primero, más un uso de punta a punta para probarlo; lo demás depende de `theoretical`, `practical`, `chat` o `community` y va en specs con nombre | Migrar `llm-service` entero |
| Proveedor, modelo, URL y clave los elige la configuración de la instalación; **por defecto `none`** | Sin configurar no sale nada. Es lo que hacía el viejo en producción hasta configurarlo (`llm-prod:31-39`) | Groq con `openai/gpt-oss-20b` por defecto, como la configuración base del viejo (`llm-yml:657-659`) |
| Un solo adaptador real en el núcleo (OpenAI-compatible) | Cubre Groq, OpenAI y servidores locales; Anthropic y Gemini van en `ai-proveedores` | Los cinco adaptadores del viejo |
| La clave es un secreto de la instalación (`AULAQUEST_AI_API_KEY`), nunca en la base | Un volcado de la base no da la clave. El viejo las guardaba por curso en Vault con una clave maestra (`llm-readme:35`, `:66-69`) | Claves por organización cifradas en la base |
| La IA de cada organización arranca **apagada** | Mandar texto de alumnos a un tercero lo decide la institución. El viejo lo prendía por curso (`llm-readme:36`) | Prendida por defecto |
| Ningún dato de identidad entra en el pedido, por tipo; el texto libre se sanea además | Lo seguro es lo que no se puede escribir mal. El viejo saneaba solo la transcripción del evaluador (`EvaluatorTranscriptScreen.java:24-35`) | Sanear con expresiones regulares y confiar en eso |
| Al proveedor no va un identificador de usuario y se pide `store: false` | Menos datos fuera; el viejo pedía no guardar solo con claves de alumnos (`ProviderInvocationGateway.java:404`) | Mandar un seudónimo para el abuso |
| La respuesta es texto: lista de lo permitido por categoría Unicode, 8.000 caracteres, JSON y `nosniff` | Es contenido no confiable (`AGENTS.md` n.º 7); sin HTML no hace falta sanitizador de HTML | Convertir *markdown* a HTML en el backend |
| Topes por organización, por usuario y por desafío del tutor, por día UTC, con reserva bajo bloqueo | Como el viejo (`llm-yml:533-585`, `:1093-1094`); con reserva, dos pedidos a la vez no pasan el tope | Contar después de llamar |
| Los valores de fábrica son los del viejo; los techos, nuevos y fijos en la configuración | El viejo no tenía techo por organización para la mayoría (sí para el cuaderno, `llm-yml:897`) | Sin techo |
| La tarifa es obligatoria con un proveedor configurado | Sin tarifa el viejo registraba 0 y el tope de costo no frenaba (`llm-yml:627`) | Tarifa 0 por defecto |
| Plazo de 6 s, 3 intentos con 200 ms y *breaker* 5 / 50 % / 30 s | Son los valores del viejo (`llm-yml:1092`, `:602-606`) | Sin reintentos |
| La llamada al proveedor nunca corre dentro de una transacción (`NEVER`) | No se tiene un bloqueo mientras se espera hasta 6 s | Llamar dentro de la transacción de quien pide |
| Sin respuesta por reglas cuando el proveedor falla | El viejo la tenía apagada (`llm-yml:1102-1106`) | Traerla |
| El proveedor de prueba vive solo en los tests (`ScriptedModelProvider`, `@Primary`), y el adaptador real se prueba contra un `HttpServer` local | `PLAN.md` §2 elimina los mocks en producción; el viejo tenía `provider-fake` en el código de producción | Un perfil `fake` en producción |
| El tutor es solo para intentos prácticos abiertos, y lo pide el alumno | En el viejo lo usaba `practical-challenge` (`llm-yml:1087`); en un teórico sería ayuda durante una evaluación | Tutor para cualquier desafío |
| El mensaje al tutor tiene hasta 2.000 caracteres | El viejo no tenía tope (`TutorInteractionController.java:145-148`): entrada sin límite (`AGENTS.md` n.º 8) | Sin tope |
| Al proveedor van los últimos 6 turnos de la conversación de ese intento | Contexto suficiente con un tope de tokens previsible | Toda la conversación |
| Si el proveedor falla, no se guarda el turno ni se gasta el cupo del alumno | El alumno no paga una falla del proveedor; el consumo la anota igual | Guardar el mensaje sin respuesta |
| El consumo se guarda sin texto | Para topes y costo alcanza con los números | Guardar pedido y respuesta para auditar (`ai-auditoria`) |
| Permisos nuevos `ai.*` (tres) | El módulo nuevo es `ai` (como la n.º 4) | Conservar `llm.*` |

## Huecos del plan

1. **Que el texto de los alumnos salga a un proveedor externo** necesita una decisión del dueño y de la
   institución (acuerdo con el proveedor, aviso a los alumnos). Hasta entonces, `none` y apagado: el
   código está, la IA no se usa.
2. **El tutor solo conoce el título del desafío.** `challenges.spi.ChallengeSummary` no trae la
   descripción, y el enunciado práctico es el `README.md` de la plantilla, en GitHub. Se propone un
   puerto invertido `ai.spi.TutorContextSource` (por `ChallengeKind`) que `practical` implemente con el
   enunciado congelado (`practical-tutor`; `docs/specs/practical/plan.md`, huecos n.º 5).
3. **La IA se prende por organización, no por cohorte.** El viejo lo hacía por curso; hace falta la
   configuración por cohorte de `courses` (la misma que `PAR-12`, `PLAN.md` §11, huecos n.º 8).
4. **Nadie más que el alumno ve la conversación**, y no se purga. Si el docente tiene que verla, y
   cuánto tiempo se guarda, lo deciden `ai-retencion` y el dueño.
5. **Los parámetros de IA del catálogo de `administration`** (`PAR-05`, `PAR-10`, `PAR-11`, `PAR-14`,
   `PAR-15`; `docs/specs/administration/plan.md`) no los usa nadie hasta sus specs.
6. **El front tiene que mostrar la respuesta como texto.** Conviene una regla de lint en la etapa 6 que
   prohíba `innerHTML` (y `bypassSecurityTrust*`) con datos de `/api/v1/ai/**`.
7. **El tutor necesita `ChallengeKind.PRACTICAL` y `gradingPending`** en `challenges.spi`, que llegan con
   `practical/T1`: la tarea del tutor (T6) espera a esa.
8. **Otros módulos que van a llamar a `AiGateway`** (moderación, corrector, generador, agente) suman su
   `AiFunction`, sus topes y su instrucción en su spec; `AiGateway` no acepta funciones sin topes.
