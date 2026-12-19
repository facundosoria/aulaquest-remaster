# Administration: parámetros y ajustes de la organización

Primera spec de `administration` (ola A, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: los
valores que configuran el juego (XP, monedas, vidas, intentos) y los ajustes de presentación de
cada organización. Las specs siguientes están al final de "Fuera de alcance".

## Problema

En el sistema viejo los parámetros viven en `services/backoffice` (contexto `administration`) y
llegan a los demás servicios por Kafka: cada consumidor guarda su copia, descarta versiones viejas
y a veces se desincroniza. Hay dos tablas que dicen casi lo mismo (`global_parameter` y
`parameter_definition`), un catálogo que los servicios declaran por eventos, una caché de
idempotencia y un outbox.

En el monolito nada de eso hace falta: quien necesita un valor lo pregunta en el momento. Pero los
módulos de la ola B (`challenges`, `economy`, `market`, `roadmap`) necesitan esos valores desde el
primer día, y hoy el backend nuevo no tiene dónde guardarlos ni cómo leerlos.

## Qué se quiere lograr

- Un administrador ve los parámetros de su organización, cambia los que le corresponden con un
  motivo, ve el historial de cada uno y puede volver al valor de fábrica.
- Un docente ve los parámetros (no los cambia).
- Cualquier usuario con sesión lee los ajustes de su organización (idioma, zona horaria, formato
  de fecha, logo); el administrador los cambia.
- Los demás módulos leen el valor vigente de un parámetro o de un ajuste con una llamada, siempre
  el de la organización del pedido.
- Un valor inválido nunca se guarda: cada parámetro tiene su regla y la regla se prueba sin base.

## Fuera de alcance

- **Parámetros propios de una organización** (claves `org.*` creadas a mano o declaradas por un
  servicio): spec `administration-parametros-propios`, si alguien los usa.
- **Editar el valor de fábrica de la plataforma** (`PUT` sin organización) y los parámetros de
  alcance plataforma: llega con las cuentas de plataforma de `identity`. Hasta entonces el valor
  de fábrica es el de la migración.
- **Registro de auditoría administrativa** (`/audit`, su exportación a PDF y la ingesta de eventos
  de cursos): spec `administration-auditoria`. Ver "Dudas abiertas".
- **Exportar el catálogo** a CSV o Excel (`/parameters/export`).
- **Gobierno de la IA** (proveedores, credenciales, modelos, calibración contra el Golden Set): hoy
  es un pasamanos hacia `llm-service`. Va con el módulo `ai` (ola C). Ver "Dudas abiertas".
- **Integración con GitHub de la organización** (instalación de la app, repositorio de la
  organización): va con `practical` (ola C).
- **Overrides de parámetros por cohorte**: son de `courses` (lo guarda `courses`, con los valores
  por defecto que da este módulo).
- Catálogo declarado por eventos, `capabilities`, `readiness` y `drift`, outbox, eventos
  `GlobalConfigurationChanged`, cachés de los consumidores, `Idempotency-Key`: desaparecen.
- Front: no hay pantallas. Todo se prueba contra la API.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Catálogo**

- Cada parámetro tiene clave (`PAR-01`…), nombre, descripción, módulo dueño, tipo (de curso o de
  sistema), tipo de valor (entero, decimal, booleano, texto, objeto, lista), una regla de
  validación y un valor de fábrica.
- Los de curso son los que una cohorte puede ajustar después (`courses`); los de sistema valen
  para toda la organización.
- **Alcance.** La mayoría son de la organización. Cinco son de la plataforma y una organización
  no los cambia: `PAR-10` (muestreo de auditoría de IA), `PAR-11` (umbral anti-fuga), `PAR-23`
  (frescura de analítica), `PAR-24` (vencimiento de sesión), `PAR-27` (dispositivos de confianza).
- *Cambia:* `PAR-23` sale del catálogo. Medía cuánto tardaban en llegar los eventos de Kafka a la
  analítica; en el monolito no hay demora que medir.
- El catálogo lo trae una migración. No se crea ni se borra por la API.

**Valor vigente**

- El valor vigente de un parámetro en una organización es el que fijó la organización; si no fijó
  ninguno, el de fábrica.
- Cada cambio sube la versión en uno y deja una fila en el historial con el valor, el motivo, quién
  y cuándo. El valor de fábrica es la versión 1.
- El motivo es opcional, de hasta 500 caracteres; sin motivo se guarda vacío.
- Guardar el mismo valor que ya está también es un cambio: sube la versión (como hoy).
- **Volver al valor de fábrica** borra el valor propio, sube la versión y deja en el historial el
  valor de fábrica con el motivo `OVERRIDE_REMOVED`. Si no había valor propio, responde 409.
- Un parámetro de alcance plataforma no se cambia ni se vuelve a fábrica desde una organización:
  403.
- *Cambia:* el `PUT` ya no pide `Idempotency-Key`. Repetir un `PUT` deja una versión más con el
  mismo valor, que no rompe nada.

**Reglas de cada valor** (se aplican al cambiar y al validar)

- Entero: número sin decimales dentro de `min` y `max` del catálogo. Porcentajes de 0 a 100.
- XP por dificultad (`PAR-01`, `PAR-02`): objeto de hasta 10 dificultades; nombres que empiezan
  con letra (letras, dígitos y `_`, hasta 32); XP enteros de 0 a 10.000, distintos entre sí; tiene
  que conservar las dificultades de fábrica y crecer en ese orden.
- Montos de catálogo (`PAR-03`, `PAR-07`): objeto de enteros de 0 a 2.147.483.647.
- Curva de niveles (`PAR-09`): de 1 a 10 niveles, el primero en 0 XP, estrictamente crecientes,
  hasta 1.000.000; claves `level_<n>` sin números repetidos.
- Vidas (`PAR-12`): `0 <= initial_lives <= max_lives <= 10`, enteros.
- Tolerancia de calibración (`PAR-14`): `0 < average <= dimension <= 100`.
- Dominios de correo (`PAR-26`): lista, puede estar vacía (vacía = sin restricción); cada dominio
  en minúsculas, con al menos un punto, sin repetidos.
- Un valor con la forma equivocada o que rompe su regla responde 400 con la lista de errores.
  *Cambia:* el sistema viejo respondía 400 a la forma y 422 a la regla; acá es un solo 400 con el
  detalle.

**Ajustes de la organización**

| Clave | Qué es | De fábrica | Regla |
|---|---|---|---|
| `SYS-01` | Idioma | `es` | `es`, `en` o `pt` |
| `SYS-02` | Zona horaria | `America/Argentina/Cordoba` | Zona IANA válida |
| `SYS-03` | Formato de fecha y hora | `dd/MM/yyyy HH:mm` | Hasta 40 caracteres, con día, mes y año, patrón válido |
| `SYS-04` | Formato de números | `es-AR` | `xx-XX` y soportado por Java |
| `SYS-05` | Límites de los reportes | `{min_days: 7, default_days: 30, max_days: 180}` | Enteros de 1 a 366, `min <= default <= max` |
| `SYS-07` | Logo | `null` | `null` o imagen SVG, PNG o WebP en `data:` base64, hasta 512 KB, que sea lo que dice ser; el SVG sin `<script>`, `on…=`, `javascript:` ni `<foreignObject>` |
| `SYS-08` | Favicon | `null` | Como el logo, y además ICO |
| `SYS-09` | Gráfico por defecto | `donut` | `donut`, `bar`, `bar-horizontal` o `table` |

- Cada cambio sube la versión del ajuste. No hay historial (como hoy: el historial era la
  auditoría).
- *Cambia:* `SYS-06` (dominio institucional) sale. Era una segunda forma de escribir `PAR-26` y
  el sistema viejo copiaba uno en el otro.

**Quién puede qué**

- Ver parámetros y los valores por defecto de curso: administrador y docente.
- Cambiar un parámetro, volverlo a fábrica y ver su historial: administrador.
- Leer los ajustes: cualquier usuario con sesión. Cambiarlos: administrador.

## Criterios de aceptación

**Parámetros**

1. Dado un administrador de una organización nueva, cuando pide los parámetros, entonces recibe
   todo el catálogo con el valor de fábrica, versión 1, su tipo, su alcance y si es editable.
2. Dado un administrador, cuando cambia `PAR-13` a 5 con un motivo, entonces recibe 200 con el
   valor 5 y la versión 2, y al pedirlo de nuevo ve 5.
3. Dado ese cambio, cuando pide el historial de `PAR-13`, entonces ve primero la versión 2 (valor
   5, su motivo, quién, cuándo, valor anterior) y después la 1.
4. Dado un valor propio en `PAR-13`, cuando lo vuelve a fábrica, entonces recibe el valor de
   fábrica con la versión 3, y el historial tiene esa fila con el motivo `OVERRIDE_REMOVED`. Sin
   valor propio, recibe 409.
5. Dado un parámetro de alcance plataforma (`PAR-24`), cuando el administrador intenta cambiarlo o
   volverlo a fábrica, entonces recibe 403 y nada cambia.
6. Dado un valor que rompe la regla (una curva de niveles que baja, vidas iniciales mayores que el
   máximo, un porcentaje de 120, un texto donde va un número), cuando intenta guardarlo, entonces
   recibe 400 con el detalle y la versión no cambia.
7. Dado cualquier valor, cuando se pide validarlo (`/validate`), entonces recibe 200 con
   `valid: true` o con la lista de errores, y nada se guarda.
8. Dada una clave que no existe, cuando se la pide, se la cambia o se la valida, entonces recibe
   404.
9. Dado un administrador, cuando pide los valores por defecto de curso, entonces recibe solo los
   parámetros de curso con su valor vigente en la organización.

**Permisos**

10. Dado un docente, cuando pide los parámetros, entonces los recibe; cuando intenta cambiar uno o
    ver su historial, recibe 403.
11. Dado un alumno o un gestor, cuando pide los parámetros, entonces recibe 403.

**Ajustes**

12. Dado cualquier usuario con sesión, cuando pide los ajustes, entonces recibe los ocho con su
    valor vigente.
13. Dado un administrador, cuando cambia `SYS-03` a `yyyy-MM-dd`, entonces recibe 200 con la
    versión 2; con `HH:mm` (sin día, mes ni año) recibe 400.
14. Dado un logo SVG con `<script>`, o un PNG que en realidad no es PNG, cuando se lo guarda en
    `SYS-07`, entonces recibe 400. Con `null` se borra el logo.
15. Dado un docente, cuando intenta cambiar un ajuste, entonces recibe 403.

**Aislamiento y uso desde otros módulos**

16. Dadas dos organizaciones, cuando una cambia `PAR-13`, entonces la otra sigue viendo el valor de
    fábrica, en la API y desde otro módulo.
17. Dado un módulo que pide por el puerto de `administration` el valor de `PAR-13` dentro de un
    pedido de la organización A, entonces recibe el valor vigente de A, ya convertido al tipo que
    pidió.
18. Dado un cambio concurrente del mismo parámetro en la misma organización, entonces las dos
    versiones quedan distintas y consecutivas, o uno recibe 409 (`concurrent-modification`); nunca
    dos filas de historial con la misma versión.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; para la lista de `PLAN.md` §11:

- **Los permisos de los módulos nuevos no tienen dónde declararse.** Hoy `IdentityPermissions`
  da los permisos por rol y solo conoce los de `identity`. Se propone una pieza en
  `platform.spi.security` que cada módulo implementa con "rol → permisos" y que `identity` junta
  (tarea T1 del plan). La usan también `courses` y `reporting`. *Descartado:* que cada módulo
  edite `IdentityPermissions` (tres agentes en paralelo tocando el mismo archivo de otro módulo).
- **Gobierno de la IA va a `ai`, no a `administration`.** `PLAN.md` §5 dice que `administration`
  sale de backoffice, pero esa parte solo reenvía pedidos a `llm-service`, que en el monolito es
  `ai`. *Descartado:* migrarla acá y que `administration` dependa de `ai.spi`.
- **La auditoría administrativa queda para su propia spec.** `PLAN.md` §5 pone la auditoría en
  `platform`, y la de backoffice es un registro de eventos de varios servicios. Hay que decidir si
  es de `platform` o de `administration`. *Descartado:* escribirla ahora en `administration`.
  Ojo: en el sistema viejo el corte entre `administration` y `reporting` no es limpio. 36 clases
  de `reporting` usan la auditoría y los parámetros de `administration`, y 7 de `administration`
  usan los exportadores de `reporting` para el PDF de auditoría. Es un ciclo que en el monolito
  no puede existir: los parámetros van por `administration.spi` y el PDF de auditoría no puede
  usar a `reporting` si `reporting` escribe en la auditoría.
- **Sin `Idempotency-Key`** en el `PUT`: un `PUT` repetido solo agrega una versión con el mismo
  valor. *Descartado:* conservar la tabla de claves de idempotencia.
- **Sin evento de "parámetro cambiado".** Nadie lo escucha en la ola A: los módulos preguntan el
  valor en el momento. Se agrega cuando un módulo lo necesite. *Descartado:* publicarlo ya.
- **Salen `PAR-23` y `SYS-06`** (ver reglas). *Descartado:* conservarlos sin uso.
- **El valor de fábrica es la versión 1 de cada organización.** En el sistema viejo la versión de
  una organización arrancaba en la versión de la plataforma más uno. Sin cambios de plataforma, da
  lo mismo y es más simple.
- **Error de regla en 400** con el detalle, en vez del 422 viejo. *Descartado:* sumar un tipo 422
  al catálogo de errores.
