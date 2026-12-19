# AI: puerta única a los modelos y tutor del intento práctico

Primera spec de `ai` (ola C, `docs/remaster/PLAN.md` §7). `PLAN.md` §5 le da a `ai` todo
`llm-service`, con sus proveedores como adaptadores. Es demasiado grande para una spec (268k líneas de
código y 385k de tests, 269 migraciones y 229 tablas; `PLAN.md` §4 y §8), así que este núcleo es lo que
todas las funciones de IA necesitan primero:

- **la puerta única** a un proveedor externo de modelos, con lo que sale minimizado, la clave como
  secreto de la instalación, topes de uso y de costo, y qué pasa si el proveedor no responde;
- **los ajustes de la organización** (prender la IA, sus topes) y **el consumo** para el
  administrador;
- **un primer uso de punta a punta, el tutor de un intento práctico**, que es lo que el viejo le daba
  a `practical-challenge` durante el intento.

Lo que otras specs le piden a `ai` (moderación del chat, notas del agente en la comunidad, corrector y
generador de teóricos, calibración y gobernanza, ajuste por uso de IA) queda en specs posteriores con
nombre ("Fuera de alcance").

Rutas del sistema viejo: `llm/` es `services/llm-service/app/src/main/java/ar/edu/utn/frc/tup/piv/llm/`,
`llm-yml` es `services/llm-service/app/src/main/resources/application.yml`, `llm-prod` es
`services/llm-service/app/src/main/resources/application-prod.yml`, `llm-readme` es
`services/llm-service/README.md` y `reg` es `platform/registry/services.yml`.

## Problema

En el sistema viejo `llm-service` es una "única puerta a los modelos" con proveedores
intercambiables, failover, claves por curso guardadas en Vault, fondos, presupuesto y registro de
consumo (`llm-readme:35`), y además evaluación, calibración, moderación, tutor, agente, generador y
RAG. Para el núcleo importa:

- **La clave del proveedor estaba en la base, cifrada**, por curso, con una clave maestra
  (`llm-readme:35`, `:66-69`), y además había claves propias de docentes y alumnos (`llm-yml:81-113`).
- **Lo que salía al proveedor se saneaba solo en el evaluador:** correos, identificadores y números de
  8 a 12 dígitos (`llm/application/service/EvaluatorTranscriptScreen.java:24-35`). El tutor mandaba el
  mensaje del alumno sin tope de largo (`llm/adapter/in/web/TutorInteractionController.java:145-148`).
- **Topes:** por organización, función y día UTC (`llm-yml:533-585`), 60 mensajes del tutor por alumno
  y día y 15 por desafío (`llm-yml:1093-1094`); sin tarifa configurada, el costo se registraba en 0
  (`llm-yml:627`).
- **Si el proveedor fallaba:** 3 intentos con 200 ms de espera y un *circuit breaker* (`llm-yml:602-606`);
  el turno del tutor tenía 6 s (`llm-yml:1092`).
- **En producción no había proveedor** hasta configurarlo desde la interfaz: el proveedor de prueba
  apagado y el de Groq vacío (`llm-prod:31-39`). El de prueba (`provider-fake`) vivía en el código de
  producción.

El backend nuevo no tiene IA: el chat y la comunidad moderan a mano, y el alumno no tiene tutor.

## Qué se quiere lograr

- Un módulo de AulaQuest pide una respuesta a un modelo por `ai.spi.AiGateway`, con una función con
  nombre. Sale solo lo que la función arma con piezas tipadas; ningún dato que identifique a una
  persona entra en el pedido.
- El proveedor, el modelo, la URL y la clave los elige la configuración de la instalación. Sin
  configurar, no sale nada y la IA responde "no disponible".
- Cada organización prende la IA y fija sus topes (por día, para la organización y para cada usuario),
  dentro de los techos de la instalación. Nadie se pasa, tampoco con dos pedidos a la vez.
- El administrador ve el consumo de su organización (llamadas, tokens, costo estimado, fallas), sin
  contenido.
- El alumno con un intento práctico abierto le escribe al tutor y recibe una respuesta que guía sin
  resolver. La respuesta es texto: nunca se muestra como HTML.
- Si el proveedor no responde, el alumno recibe "no disponible" a los 6 s, no gasta su cupo, y tras
  varias fallas seguidas nadie espera: se corta enseguida por 30 s.
- Los tests nunca llaman a un proveedor real.

## Fuera de alcance

Specs siguientes de `ai`, en este orden sugerido:

1. `ai-moderacion`: moderación automática del chat y de la comunidad, junto con
   `chat-moderacion-automatica` (`docs/specs/chat/plan.md`, huecos n.º 4).
2. `ai-corrector-abiertas` y `ai-generador`: corrección de respuestas abiertas y borradores de
   evaluaciones teóricas; piden un `spi` de `theoretical` (`docs/specs/theoretical/plan.md`, huecos
   n.º 4).
3. `ai-evaluacion-practicos`: rúbrica con IA sobre el código entregado y el ajuste por uso de IA
   (`PAR-05`); pide un puerto de lectura en `practical.spi`.
4. `ai-calibracion`: golden set, rúbricas versionadas, calibración (`PAR-14`, `PAR-15`) y los avisos de
   gobernanza que hoy están en `notifications` (`docs/specs/notifications/plan.md`, huecos n.º 4).
5. `ai-rag`: material de la cohorte, embeddings locales y citas para el tutor.
6. `ai-agente`: el agente mencionable en el chat y las notas del agente en la comunidad
   (`docs/specs/community/plan.md`, huecos n.º 4).
7. `ai-proveedores`: Anthropic, Gemini y la cadena de respaldo entre proveedores.
8. `ai-claves-propias`: claves de docentes y alumnos (`llm-yml:81-113`), con el cifrado en reposo que
   eso pide.
9. `ai-retencion`: purga de las conversaciones del tutor; `ai-auditoria`: muestreo de auditoría
   (`PAR-10`) y umbral anti-fuga (`PAR-11`).
10. Desafíos personalizados (`PAR-02`, `PAR-22`; `docs/specs/challenges/plan.md`, huecos n.º 5) y
    créditos de IA del mercado (`docs/specs/market/plan.md`).

Desaparecen: el proveedor de prueba en el código de producción (va solo a los tests; `PLAN.md` §2:
"Se eliminan … mocks en producción"), las claves guardadas en Vault o en la base, Kafka, los tokens
entre servicios y los servicios confiables (`llm-yml:1087`).

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Proveedor y modelo (configuración de la instalación)**

- `aulaquest.ai.provider`: `none` (por defecto) u `openai-compatible`. Con `none` no hay proveedor y
  toda llamada responde "no disponible" sin abrir una conexión. *Cambia:* el viejo dejaba el proveedor
  en la base, por curso; en producción arrancaba sin ninguno (`llm-prod:31-39`), que es lo mismo que
  `none`.
- Con `openai-compatible`: `base-url` (`https`, salvo `localhost` en `local` y en tests), `model`, la
  clave en `AULAQUEST_AI_API_KEY` y la tarifa en dólares por 1.000 tokens. Faltando alguno, la
  aplicación no arranca. *Cambia:* sin tarifa el viejo registraba costo 0 (`llm-yml:627`).
- Ejemplo documentado, que es el que traía el viejo: Groq (`https://api.groq.com/openai/v1`) con
  `openai/gpt-oss-20b` (`llm-yml:657-659`) y 0,0006 por 1.000 tokens (`llm-yml:622`). No es valor por
  defecto: el valor por defecto es `none`.
- La clave es un **secreto de la instalación**: no está en la base, ni en `application.yml`, ni en
  ninguna respuesta (los ajustes dicen solo proveedor y modelo), ni en un log, ni en un error. Si el
  proveedor devuelve un error que la contiene, el detalle se descarta (como
  `llm/adapter/out/ai/ProviderInvocationGateway.java:366-390`).
- Salida de tokens: hasta 512 por respuesta (`llm-yml:289`, el valor del tutor, `:388`).

**Qué sale hacia el proveedor**

- Un pedido se arma con piezas tipadas: la instrucción de la función (un texto fijo del código), el
  contexto que la función decide (para el tutor, el título del desafío) y los turnos de la
  conversación. **No hay pieza para un dato de una persona**: id de cuenta, correo, nombre, legajo,
  organización y cohorte nunca entran en el pedido.
- El texto libre que escribe una persona se sanea antes de salir (*cambia:* el viejo solo lo hacía en
  el evaluador, `EvaluatorTranscriptScreen.java:24-35`): el nombre, el apellido, el correo y el legajo
  **de quien escribe** se reemplazan donde aparezcan (sin distinguir mayúsculas ni tildes), y además
  cualquier correo, UUID o número de 8 a 12 dígitos. Es una capa de más: no es una regla de seguridad
  (una persona siempre puede escribir datos que no se reconocen), y la garantía es la de arriba.
- Al proveedor no se le manda un identificador de usuario y se le pide no guardar el intercambio
  (`store: false`), como el viejo con las claves de alumnos (`ProviderInvocationGateway.java:404`).
- Lo que se guarda del pedido es el consumo: función, quién (para los topes), tokens, costo, duración y
  resultado. **Ni el pedido ni la respuesta** van al registro de consumo ni al log.

**Topes**

- Por organización y día UTC (como `llm-yml:533-585`): llamadas, tokens y costo estimado. Por usuario y
  día: llamadas y tokens. El tutor suma un tope por alumno y desafío.
- La IA de una organización está **apagada** por defecto; la prende el administrador. *Cambia:* el viejo
  la prendía por curso (`llm-readme:36`); por cohorte queda para cuando `courses` tenga configuración
  por cohorte.
- Valores con la IA prendida (de fábrica, editables por el administrador dentro de los techos):

  | Tope | De fábrica | Techo de la instalación | Viejo |
  |---|---|---|---|
  | Llamadas por organización y día | 2.000 | 20.000 | 2.000 del agente, que hereda del tutor (`llm-yml:577-581`) |
  | Tokens por organización y día | 2.000.000 | 20.000.000 | — (*cambia*) |
  | Costo por organización y día | USD 5 | USD 50 | USD 5 (`llm-yml:577-581`) |
  | Mensajes al tutor por alumno y día | 60 | 200 | 60 (`llm-yml:1093`); el techo diario de las interacciones del cuaderno era 200 (`llm-yml:897`) |
  | Mensajes al tutor por alumno y desafío | 15 | 100 | 15 (`llm-yml:1094`) |

- Antes de llamar se **reserva** lo que el pedido puede gastar (la salida máxima y una estimación de la
  entrada) bajo bloqueo; después se ajusta con lo que informó el proveedor. Un pedido que se pasaría
  recibe 429 y no llama.
- Un pedido que falla no gasta el cupo del usuario; queda en el consumo como falla.

**Si el proveedor no responde**

- Plazo por llamada: 6 s para el tutor (`llm-yml:1092`), incluidos los reintentos.
- Hasta 3 intentos con 200 ms de espera, solo ante error de conexión, 429 o 5xx, y solo si queda plazo
  (`llm-yml:602-603`).
- *Circuit breaker* por proveedor: con al menos 5 llamadas y la mitad o más fallidas, se abre 30 s y
  toda llamada responde "no disponible" sin intentar; después deja pasar una de prueba
  (`llm-yml:604-606`).
- Sin respuesta de reglas: el tutor dice "no disponible" (el respaldo por reglas del viejo estaba
  apagado, `llm-yml:1102-1106`).
- La llamada al proveedor nunca corre dentro de una transacción: no se tiene un bloqueo de la base
  mientras se espera.

**Lo que devuelve el modelo es contenido no confiable**

- Se devuelve como texto en un campo JSON; nunca como HTML ni con `Content-Type` de HTML.
- Se limpia con la **lista de lo permitido**: quedan letras, marcas, números, puntuación, símbolos,
  espacios, saltos de línea y tabulaciones; se descarta todo carácter de control y de formato (también
  los que invierten la dirección del texto y los de ancho cero). Se corta en 8.000 caracteres con
  `truncated`. Una respuesta vacía después de limpiar cuenta como falla.
- El backend no interpreta *markdown*. El front la muestra como texto (interpolación, nunca
  `innerHTML`); el *markdown* con un sanitizador por lista de lo permitido es otra spec.

**Tutor del intento práctico**

- Lo usa el alumno dueño de un intento **abierto** (y no en corrección) de un desafío **práctico**,
  validado en la cohorte, con la IA y el tutor prendidos en su organización. *Cambia:* en el viejo lo
  llamaba `practical-challenge` como servicio confiable (`llm-yml:1087`); acá lo pide el alumno y `ai`
  comprueba todo por los `spi`. Para teóricos no hay tutor: sería ayuda durante una evaluación.
- Mensaje de 1 a 2.000 caracteres. *Cambia:* el viejo no tenía tope.
- Al proveedor van: la instrucción del tutor (guía con preguntas, no da la solución), el título del
  desafío, los últimos 6 turnos de la conversación de ese intento y el mensaje, saneados.
- Se guardan el mensaje del alumno y la respuesta. Si el proveedor falla, no se guarda nada y el cupo
  no se gasta.

**Quién puede qué** (catálogo viejo `reg:972-985`, `:1085-1112`, `:1940-1946`, `:2695-2701`)

En el viejo, el consumo y sus límites eran del administrador (`llm.consumption.read` y `.write`,
`reg:972-985`), los proveedores también (`llm.provider.*`, `reg:1099-1112`), y las credenciales de
proveedor las manejaban administrador, gestor y docente (`reg:1085-1098`); "usar tutoría" era del
alumno (`reg:1940-1946`). *Cambia:* proveedor, modelo y clave no se manejan por la API: son de la
instalación.

| Acción | Quién |
|---|---|
| Ver y cambiar los ajustes de IA de la organización (prender, topes) | administrador |
| Ver el consumo de la organización | administrador |
| Escribirle al tutor y ver su conversación | el alumno dueño del intento |
| Llamar a `AiGateway` | otro módulo, por `ai.spi` (sin HTTP), con una función declarada |
| Elegir proveedor, modelo y clave | la configuración de la instalación; nadie por la API |
| Ver la clave o lo que se le mandó al proveedor | nadie |

## Criterios de aceptación

**Proveedor y configuración**

1. Dada la instalación sin proveedor (`none`, por defecto), cuando un alumno le escribe al tutor,
   entonces recibe 503 `ai-unavailable`, no se abre ninguna conexión y los ajustes dicen
   `provider: none`.
2. Dado `openai-compatible` sin clave, sin modelo, sin tarifa o con una URL que no es `https` (fuera de
   `localhost`), entonces la aplicación no arranca.
3. Dado el adaptador contra un servidor HTTP de prueba, cuando llama, entonces manda el modelo, la
   salida máxima, los mensajes y `store: false`, no manda un identificador de usuario, manda la clave
   solo en `Authorization` y solo a la URL configurada, y no sigue redirecciones.
4. Dado un proveedor que responde 401 con la clave en el cuerpo, entonces la clave no aparece en la
   respuesta al alumno, en el registro de consumo ni en el log capturado; los ajustes nunca la muestran.

**Qué sale**

5. Dado un alumno con nombre, apellido, correo y legajo conocidos que escribe un mensaje con ellos (con
   otras mayúsculas y sin tildes), con el correo de otra persona, un UUID y un número de 10 dígitos,
   cuando se lo manda al tutor, entonces lo que recibe el proveedor tiene cada uno reemplazado por su
   marca, y el pedido no tiene el id de cuenta, el correo, el nombre, el legajo, la organización ni la
   cohorte en ningún lado; un número de 7 dígitos queda.
6. Dada una conversación de 10 turnos, cuando el alumno escribe, entonces al proveedor van la
   instrucción, el título y los últimos 6 turnos más el mensaje.

**Topes**

7. Dada una organización con la IA apagada (por defecto), cuando un alumno le escribe al tutor,
   entonces recibe 403 `ai-disabled` y no hay llamada.
8. Dado un alumno con 60 mensajes hoy, cuando escribe otro, entonces recibe 429 `ai-quota-exceeded` con
   `Retry-After` hasta el próximo día UTC; con 15 en ese desafío, también 429.
9. Dada una organización en su tope de llamadas, de tokens o de costo del día, cuando alguien escribe,
   entonces recibe 429 y no hay llamada; el costo se calcula con la tarifa configurada.
10. Dado un alumno al que le queda un mensaje, cuando manda dos a la vez, entonces uno pasa y el otro
    recibe 429, y los contadores nunca pasan el tope.
11. Dado un administrador, cuando fija topes iguales a los techos, entonces pasa; uno por encima o
    negativo responde 400.

**Si el proveedor no responde**

12. Dado un proveedor que tarda más que el plazo, entonces el alumno recibe 503 `ai-unavailable` dentro
    del plazo más un margen, el consumo anota la falla, el cupo del alumno no baja y no se guarda la
    conversación.
13. Dado un proveedor que responde 500 y después 200, entonces el alumno recibe la respuesta y el
    consumo anota una llamada con 2 intentos; con 400, no se reintenta.
14. Dadas 5 llamadas con 3 fallidas, cuando llega la sexta, entonces responde 503 sin llamar al
    proveedor; a los 30 s (con la hora fija del test) deja pasar una, y si anda, se cierra.
15. Dada una llamada a `AiGateway` dentro de una transacción, entonces lanza
    `IllegalTransactionStateException`.

**Respuesta no confiable**

16. Dada una respuesta con `<script>`, `<img src=x onerror=…>` y `[x](javascript:…)`, entonces el
    alumno la recibe como texto tal cual dentro de un JSON, con `Content-Type: application/json` y
    `X-Content-Type-Options: nosniff`.
17. Dada una respuesta con caracteres de control, `U+202E`, `U+200B` y `NUL`, entonces llegan sin ellos;
    una de 8.001 caracteres llega cortada en 8.000 con `truncated: true`; una que queda vacía es 503.

**Tutor**

18. Dado un alumno con un intento práctico abierto y la IA prendida, cuando escribe, entonces recibe 200
    con la respuesta y lo que le queda hoy y en el desafío; se guardan los dos turnos y una fila de
    consumo con sus tokens.
19. Dado un intento teórico, cerrado o en corrección, entonces 409 `tutor-not-available`; el intento de
    otro alumno, 404; un docente, 403; un alumno retirado de la cohorte, 403.
20. Dado un mensaje vacío o de 2.001 caracteres (también en hangul), entonces 400; de 2.000, pasa.
21. Dado un alumno, cuando pide su conversación, entonces ve sus turnos de ese intento, del más viejo al
    más nuevo, paginados de a 100 como mucho.

**Ajustes y consumo**

22. Dado un administrador, cuando ve y cambia los ajustes, entonces ve proveedor, modelo, prendida,
    topes y techos; un docente o un alumno reciben 403.
23. Dado un administrador, cuando pide el consumo de un rango de hasta 92 días, entonces ve por día y
    función llamadas, fallas, tokens y costo, sin textos ni personas; 93 días responde 400.

**Aislamiento y tests**

24. Dadas dos organizaciones, cuando una gasta su tope, entonces la otra sigue; ajustes, consumo y
    conversaciones de una no se ven desde la otra (404 o los propios).
25. Dada la configuración única de tests, entonces el proveedor es el de prueba (`ScriptedModelProvider`)
    y ninguna propiedad tiene una clave o una URL de un proveedor real; un test lo comprueba.
26. Dada una función que no está declarada en `AiFunction`, o un pedido sin instrucción, cuando un
    módulo llama a `AiGateway`, entonces `IllegalArgumentException`.

## Dudas abiertas

- **Si el texto de los alumnos puede salir a un proveedor externo** es una decisión del dueño (y de la
  institución): por eso el valor por defecto es `none` y la IA de cada organización arranca apagada.
  Ver `plan.md`, huecos n.º 1.
- Lo demás está tomado por la opción más conservadora; está en `plan.md`, "Decisiones para
  `PLAN.md` §11".
