# Deuda técnica

Al 2026-12-25, sobre `develop` (`4f385ec08`). Lo que anda y habría que mejorar, y lo que puede fallar. Lo que directamente no existe está en
[`FUNCIONES-Y-FLAGS.md`](FUNCIONES-Y-FLAGS.md); el orden general, en [`PENDIENTES.md`](PENDIENTES.md).

Quien resuelve una fila la borra en el mismo pull request. Quien encuentra otra, la suma.

**Tamaño:** chico (un pull request), medio (varios), grande (necesita spec). **"Decide el dueño":** no la empieces sin su respuesta.

## Primero estas

1. **B1** antes del primer despliegue: puede impedir que la aplicación arranque.
2. **C1** y **F1**: hoy nada controla el front antes de mergear.
3. **B2** antes de que otro módulo guarde archivos: se pueden borrar archivos en uso.
4. **B3** antes de sumar módulos.

## Backend

| # | Qué pasa | Por qué importa | Cómo resolverlo | Tamaño |
|---|---|---|---|---|
| B1 | Fuera de `local`, una migración con fecha anterior a la última aplicada frena el arranque (`PLAN.md` §11 n.º 893) | Las ramas entran en otro orden que sus fechas: pasa en una actualización normal | Permitirlo (`SPRING_FLYWAY_OUT_OF_ORDER=true`) o que el gate exija que cada migración sea la más nueva. **Decide el dueño** | chico |
| B2 | Nada obliga a un módulo que usa `FileStore` o `FileTransfers` a implementar `FileReferences` (n.º 878) | La limpieza borra los archivos que nadie declara como propios | Un test en `architecture/`. Zona protegida: **lo pide el dueño** | chico |
| B3 | Ningún test prohíbe usar `org.postgresql..` desde un módulo (`docs/fallos.md`, 2026-12-24, "revisión de log-hibernate") | Es una puerta al SQL nativo, que saltea la separación entre organizaciones | Sumarlo a `DataOwnershipTest`. Zona protegida: **lo pide el dueño** | chico |
| B4 | "Olvidé mi clave" tarda distinto si la cuenta existe (n.º 340: 15 ms contra 6 ms en local) | Midiendo el tiempo se puede saber qué correos tienen cuenta | Hacer el trabajo después de responder, igual en los dos casos | chico |
| B5 | A un alumno rechazado no se le puede deshacer el rechazo (n.º 55 y 584) | Un error del docente no tiene salida | Permitir reinscribir. **Decide el dueño** | chico |
| B6 | La planilla no enlaza al intento anulado (`GradesheetService.java`) | El docente no llega al intento desde ahí | Sumar el id del anulado a la celda y el enlace en el front | chico |
| B7 | `chat_moderation_action` tiene índice por mensaje y no por sala y fecha | El historial de moderación se vuelve lento con muchos datos | Una migración con el índice. Medir antes | chico |
| B8 | El gestor sin papel en un curso puede cosas distintas en cada módulo: edita el camino y modera la comunidad, pero no ve los desafíos | Arma un camino con un desafío que no puede abrir (403) | Una sola regla para todos. **Decide el dueño** | medio |
| B9 | El administrador edita cualquier práctico y no puede ver el banco teórico | Lo mismo que B8 | Junto con B8 | medio |
| B10 | Un reporte de la comunidad avisa solo a quien tiene papel en la cohorte, aunque también moderan el administrador y el gestor (`CommunityNotices.java`) | Un reporte puede quedar sin que nadie lo vea | **Decide el dueño** a quién avisar | chico |
| B11 | Los topes de la IA cortan el día en UTC; `courses` usa la zona de la organización | El cupo del alumno se renueva a las 21 de Argentina, no a medianoche | Usar la zona de la organización en `Gateway` y `TutorService` | chico |
| B12 | `ai` y `practical` se van a necesitar uno al otro | El test de arquitectura rechaza los ciclos | Decidir qué puerto se invierte antes de `practical-tutor` o `ai-evaluacion-practicos` ([`orden-de-implementacion.md`](../specs/orden-de-implementacion.md) §5, punto 6) | medio |
| B13 | 18 parámetros se pueden editar y no hacen nada | El administrador cree que cambió algo | Ver [`FUNCIONES-Y-FLAGS.md`](FUNCIONES-Y-FLAGS.md) §3 | chico |

De las 11 dudas de `orden-de-implementacion.md` §5, las que siguen abiertas son las de B8, B9, B10, B11 y B12. Al usar el resto de ese archivo,
comprobá contra el código: es anterior a buena parte de lo implementado.

## Vencimientos y limpiezas

En el sistema viejo muchos vencimientos eran de Redis, un mensaje de Kafka o la duración de una copia guardada en cada servicio. Acá **la fecha
está en la fila y cada lectura la mira**; una tarea programada borra o cierra después. Si la tarea se atrasa, lo vencido igual no vale.

Lo que ya está bien, para no rehacerlo:

| Qué vence | Cuánto dura | Quién lo limpia |
|---|---|---|
| Sesión sin usar, código de ingreso, enlaces por correo, intentos fallidos | 7 días; 5 minutos; 15 minutos o 7 días; 24 horas | `IdentityHousekeepingJob`, 3:30 |
| Correo que no pudo salir | 15 minutos | `MailRetryTask`; el que sale se borra en el acto |
| Aviso leído de la campana | 90 días; el no leído no se borra | `NotificationRetentionJob`, 4:00 |
| Archivo que ningún módulo usa | 7 días | `FileCleanup`, 3:30 (ver B2) |
| Intento con límite de tiempo | Lo que diga el desafío | `AttemptExpiryJob`, cada minuto: lo entrega con lo guardado |
| Trabajo que el corrector no devolvió | Su plazo | `LeaseExpiryJob`, cada minuto: vuelve a la cola |
| Reserva de monedas de una compra (300 s en el viejo) | No existe más | Cobrar y entregar es una sola transacción (`PLAN.md` §11 n.º 86) |

Lo que falta:

| # | Qué pasa | Por qué importa | Cómo resolverlo | Tamaño |
|---|---|---|---|---|
| V1 | Los pedidos de conexión con GitHub vencen a los 15 minutos y no se borran nunca (`practical_git_install_flow`) | La tabla solo crece, aunque despacio | Una tarea que borre los vencidos hace más de un día. El callback puede estar usando uno recién vencido (`GitConnectionService.IN_FLIGHT`, 1 hora) | chico |
| V2 | La salida de cada corrección queda para siempre: hasta 64 KB de `stdout`, 64 KB de `stderr` y 256 KB del plan por entrega (`grading_job`); tampoco se borran las entradas cerradas de `grading_queue_entry` | Es lo que más va a crecer cuando se usen los prácticos | Spec `grading-retencion`: vaciar el texto a los N días y dejar la nota. **Decide el dueño** cuántos días | medio |
| V3 | Las conversaciones con el tutor (`ai_tutor_message`) y los contadores diarios (`ai_quota_counter`) no se borran | Son textos de alumnos: guardarlos sin plazo es un problema de privacidad | Spec `ai-retencion`. **Decide el dueño** el plazo. Conviene antes de prender la IA | medio |
| V4 | El chat no borra nada y `PAR-16` y `PAR-17` (conservación) no tienen efecto | El administrador cree que fijó un plazo | Spec `chat-retencion` | medio |
| V5 | `PAR-24` (vencimiento de sesión) no tiene efecto: la sesión dura 7 días sin usar, fijo por instalación (`IdentitySettings.refreshTtl`) | Lo mismo que V4 | Que `identity` lea el parámetro, o sacarlo. Zona de login: riesgo alto | chico |
| V6 | Las tareas programadas suponen **una sola instancia** de la aplicación (`PLAN.md` §11 n.º 18 y 38) | Con dos, algunas correrían dos veces a la vez | Nada mientras haya una. Antes de sumar otra, revisar una por una | medio |

## Lo que era Kafka

**No vuelve.** De los 73 usos revisados, 12 eran eventos de verdad; el resto eran llamadas, copias de datos, vencimientos o mensajes que nadie leía. El
detalle, tópico por tópico y con su reemplazo, está en [`auditoria-kafka.md`](auditoria-kafka.md). Es de antes de escribir varios módulos: si dice que
algo no tiene spec, comprobalo.

| Para | Hoy se usa |
|---|---|
| Pedirle algo a otro módulo o leer un dato suyo | Una llamada a su `spi`, en la misma transacción si hace falta |
| Avisar algo que ya pasó | Un evento interno, después del commit (`<modulo>/spi/event`) |
| Algo que tiene que pasar a cierta hora | Una fecha en la fila y una tarea programada |
| Hablar con el corrector | Una cola en PostgreSQL (`grading_queue_entry`): el corrector pide trabajo por HTTP |

Un evento interno **se pierde** si la aplicación se cae justo después del commit. Por eso, lo que no se puede perder no depende solo de un evento:

| # | Qué falta | Por qué importa | Cómo resolverlo | Tamaño |
|---|---|---|---|---|
| K1 | Un aviso de la campana perdido no se recupera (`notifications/plan.md`) | Está aceptado: el dato de fondo (nota, monedas) no se pierde | Nada, salvo que un aviso pase a ser obligatorio: ese necesita una bandeja como la del correo | — |
| K2 | Seis eventos se publican y nadie los escucha: `ChallengeArchived`, `CohortActivated`, `ProfessorAssigned`, `ProfessorUnassigned`, `LivesMoved` y `PurchaseConfirmed` | Parece que hacen algo y no hacen nada | Usarlos en el módulo que los necesite, o borrarlos | chico |
| K3 | Avisos del viejo que no se trajeron: subastas y metas de la tienda, corrección manual por vencer, revisión de integridad, incidentes de moderación del chat (filas N1, H10b y T4 de la auditoría) | Quien los usaba no se entera | Escribirlos con la función a la que pertenecen, no antes | medio |

Si algún día otro programa tiene que recibir lo que pasa en AulaQuest, primero va una bandeja de salida en PostgreSQL, como la del correo.

## Front

| # | Qué pasa | Por qué importa | Cómo resolverlo | Tamaño |
|---|---|---|---|---|
| F1 | Hay tests rojos desde antes de conectar el monolito: 62 en `post-editor-page.component.spec.ts` (por `BackLinkComponent`), 1 en `courses.service.spec.ts` y otros en `roadmap`, `cohort-ai-credits-page`, `cohort-final-status-card`, `course-cohort-form-modal`, `notebook-settings-drawer`, `problem-details.model` y `password-scorer` | Con rojos conocidos nadie mira si apareció uno nuevo, y no se puede sumar el front al gate | Empezar por `BackLinkComponent`: un arreglo limpia 62 | medio |
| F2 | El front habla con el monolito traduciendo el contrato del sistema viejo (`core/monolith/adapters/`) | Cada función nueva se escribe dos veces y los nombres no coinciden | Generar el cliente del backend y pasar pantalla por pantalla (`PLAN.md` §7, etapa 6). En pausa por el dueño | grande |
| F3 | `MONOLITH` repartida por todo el front | Cada pantalla tiene dos comportamientos | Cuando se apague el sistema viejo, borrar la rama vieja de cada `if` | grande |
| F4 | 27 archivos de código pasan las 2.000 líneas. Los mayores: `world-3d.service.ts` (8.624), `template-authoring-v2-page` (8.035), `challenge-node-create-page` (6.793), `entity-editor-dialog` (4.948), `archipelago-3d.service.ts` (4.401) | Son difíciles de cambiar sin romper algo | Partirlos al tocarlos. Mirar antes si el modo monolito los usa: algunos se borran | grande |
| F5 | 208 archivos que nadie usa, contados al empezar el remaster (`PLAN.md` §7) | Ruido y tiempo de compilación | Volver a contarlos y borrarlos | medio |
| F6 | Los avisos y el chat preguntan cada tanto en vez de recibir | Llegan tarde y suman pedidos | `notifications-tiempo-real` y `chat-tiempo-real` | grande |
| F7 | Abrir un archivo con Ctrl o con el botón del medio cuando venció el acceso da error | Con el clic común anda; con ese no se renueva la sesión | Que el enlace pase por una ruta del front que renueve | chico |
| F8 | `frontend/app/README.md` describe el sistema viejo | Confunde a quien llega | Reescribirlo; mientras tanto vale [`PENDIENTES.md`](PENDIENTES.md) | chico |

## Controles y tests

| # | Qué pasa | Por qué importa | Cómo resolverlo | Tamaño |
|---|---|---|---|---|
| C1 | El gate no compila ni prueba el front | Un cambio del front puede entrar roto | Sumar un paso, después de F1. Zona protegida: **decide el dueño** | medio |
| C2 | Si el push trae solo un merge, el gate saltea el backend | Dos ramas que andan por separado pueden romperse juntas | Mientras tanto, `git gate` a mano después de cada merge. El arreglo va en el kit | chico |
| C3 | GitHub Actions está apagado | El único control es la máquina de cada uno | Al volver a prenderlo, limitar en `gate.yml` qué ramas lo disparan para no gastar los minutos | chico |
| C4 | Algunos tests fallan a veces con la máquina cargada: `OpenAiCompatibleProviderTest` (caso 204) y `HoraDespuesDelBloqueoIT` de `identity` y de `challenges` | Un rojo que no es un error hace perder confianza en el gate | Esperar una condición y no un tiempo. Las causas ya vistas están en `docs/fallos.md`, `test-intermitente` | chico |
| C5 | La evidencia de las tareas del front está en sus pull requests y la spec dice "pendiente" | No se sabe qué se probó sin abrir cada uno | Pasar un resumen a `docs/specs/front-monolito/tareas.md` | chico |

## Sin comprobar

No se sabe que falle: nadie lo probó todavía.

- Un servidor Linux real, con correo y certificado de verdad.
- La instalación desde cero en una máquina limpia, siguiendo [`PENDIENTES.md`](PENDIENTES.md).
- El tutor con un proveedor real, y la conexión con GitHub real.
- El corrector en Linux nativo: hasta ahora corrió en Docker de Windows (`grading-confianza/T8`).
- Cuánta gente a la vez aguanta. El backend atiende 40 pedidos juntos (`application.yml`, `server.tomcat.threads.max`).
- El portugués: se comprobó que están todos los textos, no se recorrió pantalla por pantalla.

## Código viejo por borrar

`services/`, `libs/`, `clients/` y `platform/`. Es la referencia de las reglas: las specs lo citan por archivo y línea. Se borra cuando ya no
falte traer nada de esa carpeta, y **lo decide el dueño**. Antes hay que revisar qué claves quedaron en la historia del repo y cambiarlas.

## En qué se falla más

De las filas de [`docs/fallos.md`](../fallos.md). Sirve para revisar un cambio propio antes de mandarlo:

| Clase | Veces | Qué mirar |
|---|---|---|
| `criterio-sin-test` | 75 | Cada criterio tiene un test que falla si se rompe |
| `regla-con-huecos` | 52 | Las reglas de seguridad dicen lo permitido, no lo prohibido |
| `carrera-sin-bloqueo` | 32 | Saldo, cupos y estados se leen con la fila bloqueada |
| `comentario-que-miente` | 30 | El comentario sigue siendo cierto después del cambio |
| `afirmacion-sin-medir` | 21 | Lo que se afirma se midió o cita archivo y línea |
| `regla-perdida-del-viejo` | 19 | La regla del viejo se trajo con todas sus condiciones |
