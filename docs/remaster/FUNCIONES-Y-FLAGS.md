# Funciones apagadas, funciones que faltan y flags

Al 2026-12-25, mirado sobre el código de `develop` (`4f385ec08`). Para quien quiere prender algo, retomar una función o saber por qué una
pantalla no aparece. Qué conviene hacer primero está en [`PENDIENTES.md`](PENDIENTES.md); lo que hay que arreglar, en
[`DEUDA-TECNICA.md`](DEUDA-TECNICA.md).

Quien prende o termina algo de acá corrige su fila en el mismo pull request.

- [1. Escrito y apagado](#1-escrito-y-apagado)
- [2. El backend lo tiene y ninguna pantalla lo usa](#2-el-backend-lo-tiene-y-ninguna-pantalla-lo-usa)
- [3. Se puede configurar y no hace nada](#3-se-puede-configurar-y-no-hace-nada)
- [4. El front lo oculta porque falta en el backend](#4-el-front-lo-oculta-porque-falta-en-el-backend)
- [5. Sin hacer, por módulo](#5-sin-hacer-por-módulo)
- [6. Todas las flags de hoy](#6-todas-las-flags-de-hoy)
- [7. Las flags del sistema viejo](#7-las-flags-del-sistema-viejo)

## 1. Escrito y apagado

El código está; falta configurarlo, probarlo o las dos cosas.

| Función | Por qué está apagada | Cómo se prende | Qué falta antes de usarla |
|---|---|---|---|
| Tutor de IA del intento práctico | `aulaquest.ai.provider` vale `none` | 1. En la instalación: `AULAQUEST_AI_PROVIDER=openai-compatible` y las cuatro `AULAQUEST_AI_*` de la sección 6. 2. En cada organización: `PUT /api/v1/ai/settings` ([`ia.md`](../mapa-funcionalidades/ia.md)); arranca apagada | Que el dueño decida si el texto de los alumnos puede salir y a qué proveedor; probarlo con uno real; una pantalla; y prácticos, porque solo responde en un intento práctico |
| Conexión con GitHub | Sin las variables de la App, Git queda apagado | Las `AULAQUEST_GITHUB_APP_*`. Incompletas, la aplicación no arranca | Probarla contra GitHub de verdad (`practical/T5b`) y una pantalla |
| Corrector de código (`grader/`) | Sin credencial, el backend le responde 401 | La misma `AULAQUEST_GRADING_WORKER_TOKEN` en el backend y en el corrector ([`correccion-automatica.md`](../mapa-funcionalidades/correccion-automatica.md)) | **No prenderlo en producción hasta cerrar `grading-confianza/T12`** (`PLAN.md` §11 n.º 616) |
| Probar la solución del docente | La lógica está (`ReferenceRunService`), sin endpoint | No se puede todavía | `grading-confianza/T9` |
| Código por correo al entrar | Prendido en producción; apagado en `local` y en los tests | `aulaquest.identity.second-factor.email-enabled` | Probarlo con un correo real |
| Aceptar los términos al activar la cuenta | Prendido, pero sin un texto publicado no exige nada | El administrador publica uno en `/admin/legal/terms` | El texto, que lo escribe la institución |
| Escudos y multiplicadores de XP y monedas en la tienda | No tienen efecto, así que no se venden: publicar uno es 409 `NO_EFFECT_YET` (`SellableItems.java`) | No se puede todavía | `economy-items` con `challenges-items` |
| Perfiles `node22-vitest`, `java21-spring` y `dotnet10-mstest` del corrector | Existen y no se ofrecen (`PLAN.md` §11 n.º 320) | No se puede todavía | Su imagen y su corredor: `grading-perfiles` |

Los archivos (material del curso) y el chat **ya están prendidos** en `despliegue/`. Fuera de ahí, sin `AULAQUEST_FILES_DIR` los archivos
responden 503, y sin las claves del chat la aplicación no arranca.

## 2. El backend lo tiene y ninguna pantalla lo usa

Se encontró comparando las rutas de los controllers con las que pide el front. Son buenas tareas para empezar: solo falta el front.

| Función | Ruta | Documentación |
|---|---|---|
| Dar o sacar monedas a mano, y anular el ajuste | `/api/v1/economy/cohorts/{cohortId}/coin-grants` | [`ajuste-manual.md`](../mapa-funcionalidades/ajuste-manual.md) |
| Bloquear a una persona en el chat | `/api/v1/chat/blocks` | [`chat.md`](../mapa-funcionalidades/chat.md) |
| Historial de moderación del chat y de la comunidad | `…/cohorts/{cohortId}/moderation-actions` en `chat` y en `community` | [`chat.md`](../mapa-funcionalidades/chat.md), [`comunidad.md`](../mapa-funcionalidades/comunidad.md) |
| Cuánto espacio usa una cohorte | `/api/v1/courses/cohorts/{cohortId}/storage` | [`material-del-curso.md`](../mapa-funcionalidades/material-del-curso.md) |
| Ajustes y consumo de la IA; tutor | `/api/v1/ai/…` | [`ia.md`](../mapa-funcionalidades/ia.md) |
| Conectar la organización con GitHub | `/api/v1/practical/git/…` | [spec de `practical`](../specs/practical/spec.md) |
| Trabajos y perfiles del corrector | `/api/v1/grading/jobs`, `/api/v1/grading/profiles` | [`correccion-automatica.md`](../mapa-funcionalidades/correccion-automatica.md) |
| Comprobar un parámetro antes de guardarlo y ver los valores para cursos | `/api/v1/administration/parameters/{key}/validate`, `…/course-defaults` | [`parametros.md`](../mapa-funcionalidades/parametros.md) |

Algunas ya tienen pantalla del sistema viejo, que pide otras rutas. Para conectarla: una traducción en
`frontend/app/src/app/core/monolith/adapters/` y el permiso en `adapters/permissions.ts`. Un permiso que no está en esa tabla no muestra nada.

## 3. Se puede configurar y no hace nada

La pantalla de parámetros muestra los 24. **Solo 6 cambian algo hoy:** `PAR-01` (XP por dificultad), `PAR-03` (monedas por desafío), `PAR-09`
(niveles), `PAR-12` (vidas), `PAR-13` (reintentos) y `PAR-26` (dominios de correo). Los otros 18 se guardan y nadie los lee:

| Parámetro | Lo va a usar |
|---|---|
| `PAR-02`, `PAR-22` desafíos personalizados | `ai`, última etapa |
| `PAR-04` variación por calidad y tiempo · `PAR-08` XP para desbloquear | Nadie: tampoco los usaba el sistema viejo (`PLAN.md` §11 n.º 144; `docs/specs/roadmap/plan.md`). Decidir si se borran |
| `PAR-05` ajuste por uso de IA | `ai-evaluacion-practicos` |
| `PAR-06` precio de una vida · `PAR-07` precios de equipamiento | Nadie: hoy el precio lo pone cada oferta de la tienda. Decidir si se borran |
| `PAR-10`, `PAR-11` auditoría de IA y anti-fuga | `ai-auditoria` |
| `PAR-14`, `PAR-15` calibración | `ai-calibracion` |
| `PAR-16`, `PAR-17` conservación de datos | `chat-retencion` |
| `PAR-18` mínimo de respuestas de una encuesta | `courses-encuestas` |
| `PAR-19`, `PAR-20` entrega tardía | `challenges`, "Fuera de alcance", punto 5 |
| `PAR-24` vencimiento de sesión | Nadie: una sesión sin usar vence a los 7 días (`IdentitySettings.java`) |
| `PAR-27` dispositivos de confianza | `identity`, sin spec |

**Arreglo chico recomendado:** que la pantalla (`frontend/app/src/app/features/admin/monolith/parameters.page.*`) avise cuáles todavía no tienen
efecto.

De los ajustes de la organización (`SYS-*`), el gráfico por defecto (`SYS-09`) no lo lee ninguna pantalla, y los límites de los reportes
(`SYS-05`) solo pantallas del sistema viejo que no están conectadas.

## 4. El front lo oculta porque falta en el backend

El front tiene las pantallas del sistema viejo. En modo monolito se esconden con la constante `MONOLITH`
(`frontend/app/src/app/core/monolith/monolith-mode.ts`), con `hidden-capabilities.ts` o porque el permiso no se traduce.

**Para prender una:** se hace la función en `backend/`, se suma su adaptador y su permiso, y se saca el `!monolith` de la pantalla.
Con `git grep -n "MONOLITH\|monolith" frontend/app/src/app` salen todos los lugares.

| Zona | Qué está oculto | Spec que lo trae |
|---|---|---|
| Entrar y perfil | Google | sin spec |
| Curso | Ranking, asistencia, consumo de IA, lista de entregas y resumen del curso (`cohort-layout-page.component.ts`, `hiddenTabs`) | `roadmap-ranking`, `courses-asistencia`, `ai`, `practical`, `reporting` |
| Curso, al crearlo | Modalidad, días y horario de clase, aula, copiar otra cohorte e importar | `courses-participantes`, `courses-configuracion` |
| Participantes | Editar la ficha y ver el progreso desde la tabla | `courses-participantes` |
| Material | Página HTML, HTML interactivo y requisitos de una subsección | `courses-contenidos`, "Fuera de alcance" |
| Chat del agente del curso | Todo | `ai-agente` |
| Banco de preguntas | Categorías, importar, variantes y generar con IA | `theoretical-banco`, `ai-generador` |
| Intento teórico | Registro de integridad (cambios de ventana) | `theoretical-correccion`, "Fuera de alcance" |
| Comunidad | Destacados, resoluciones, adjuntos, HTML, borrar o restaurar foros, buscar en la moderación, marcar duplicado | `community-moderadores`, `-resoluciones`, `-busqueda`, `-adjuntos` |
| Billetera | Historial de XP, compras directas y planes de compra | `economy-reportes` |
| Tienda | Cofres, subastas, metas colectivas y resumen de ventas | `market-cofres`, `-subastas`, `-metas`, `-ventas` |
| Alertas | Alertas manuales y avisar al alumno | `reporting-avisos` |
| Reportes | Armador de reportes | `reporting-reportes` |
| Avisos | Parte de los filtros, y que lleguen solos: hoy se pregunta cada tanto | `notifications-preferencias`, `-tiempo-real` |
| Ayuda | El manual cargado: se muestran las guías escritas en el front | sin spec; decide el dueño |

## 5. Sin hacer, por módulo

Cada spec lo explica en "Fuera de alcance", con el archivo del sistema viejo donde mirar la regla. Los nombres de abajo son de specs que
**todavía no están escritas**: el primer paso es escribirla con la plantilla de [`docs/specs/_plantilla`](../specs/_plantilla).

| Módulo | Qué falta |
|---|---|
| [`practical`](../specs/practical/spec.md) | **Lo principal, ya con spec y tareas:** contenido, repositorio del alumno, entrega y nota (`T5b` a `T9`). Después: `practical-recorreccion`, `-autoria-web`, `-git-cohorte`, `-git-otros`, `-limpieza`, `-tutor`; variantes y rúbricas |
| [`grading`](../specs/grading/spec.md) | Con tareas: `grading/T8` y [`grading-confianza`](../specs/grading-confianza/tareas.md) `T8` a `T12`, `T14`; después `T6`, `T15` a `T17`. Sin spec: `grading-sql`, `-perfiles`, `-composicion`, `-retencion` |
| [`ai`](../specs/ai/spec.md) | Todo menos el tutor: `ai-moderacion`, corregir abiertas, generar preguntas, evaluar prácticos, calibración, leer el material (`ai-rag`), agente, más proveedores, claves propias, borrado y auditoría |
| [`challenges`](../specs/challenges/spec.md) | `challenges-versiones` (editar lo publicado y copiar), `challenges-items`, entrega tardía, espera entre intentos. De [`challenges-notas`](../specs/challenges-notas/spec.md): corregir la nota de un práctico (`T9`), reclamos y exportar |
| [`theoretical`](../specs/theoretical/spec.md) | `theoretical-tipos` (arrastrar, completar, calculadas), `theoretical-banco` (banco personal, categorías, importar), `theoretical-presentacion` (de a una pregunta) |
| [`roadmap`](../specs/roadmap/spec.md) | `roadmap-lecturas`, `-excepciones`, `-paneles`, `-insignias`, `-rachas`, `-ranking`, `-cofre`, `-recuperacion-pool`, `-estructura`, `-avatar` |
| [`courses`](../specs/courses/spec.md) | `courses-participantes` (grupos, copiar cohortes), `-asistencia`, `-encuestas`, `-configuracion`; copiar el material de otra cohorte, que se usa cada cuatrimestre |
| [`identity`](../specs/identity-segundo-factor/spec.md) | Google, dispositivos de confianza, aplicación de códigos, ver y cerrar sesiones, cuentas de plataforma, permisos a medida, foto |
| [`community`](../specs/community/spec.md) | `community-resoluciones`, `-moderadores`, `-busqueda`, `-adjuntos` |
| [`chat`](../specs/chat/spec.md) | `chat-tiempo-real`, `-grupos`, `-sala-extras`, `-moderacion-automatica`, `-retencion` |
| [`economy`](../specs/economy/spec.md) y [`market`](../specs/market/spec.md) | `economy-items`, `-reservas`, `-reportes`; `market-ventas`, `-cofres`, `-subastas`, `-metas`, `-aspectos` |
| [`notifications`](../specs/notifications/spec.md) | `notifications-tiempo-real`, `-preferencias`, `-correos` (con diseño), `-cursos-y-mercado` |
| [`reporting`](../specs/reporting/spec.md) | `reporting-reportes` (exportar a CSV, Excel y PDF), `-avisos`, `-encuestas` |
| [`administration`](../specs/administration/spec.md) | `administration-auditoria`, `-parametros-propios`, exportar el catálogo |

**Van juntas**, porque una sin la otra no sirve: `economy-items` con `challenges-items`; `economy-reservas` con `market-subastas` y
`market-metas`; `ai-moderacion` con `chat-moderacion-automatica`; `courses-encuestas` antes de `reporting-encuestas`; `market-aspectos` con
`roadmap-avatar`.

## 6. Todas las flags de hoy

### Backend

Están en `backend/src/main/resources/application.yml`; las obligatorias para arrancar, en [`backend/README.md`](../../backend/README.md) y
[`despliegue.md`](../despliegue.md). Las claves van por variable de entorno, **nunca en el repo**.

| Variable o propiedad | De fábrica | Qué hace |
|---|---|---|
| `AULAQUEST_FILES_DIR` | vacía | Carpeta de los archivos. Vacía: archivos apagados |
| `AULAQUEST_CHAT_ENCRYPTION_KEYS`, `…_ACTIVE_KEY` | vacías | Cifran el chat. Obligatorias. Si se pierden, los mensajes no se leen más |
| `AULAQUEST_AI_PROVIDER` | `none` | `openai-compatible` prende la salida a la IA |
| `AULAQUEST_AI_BASE_URL`, `_MODEL`, `_USD_PER_1K_TOKENS`, `_API_KEY` | vacías | Las cuatro hacen falta si hay proveedor |
| `aulaquest.ai.ceilings.*` | `AiProperties.java` | Topes de la instalación por día: pedidos, tokens y dólares |
| `AULAQUEST_GITHUB_APP_ID`, `_SLUG`, `_CLIENT_ID`, `_PRIVATE_KEY`, `_CLIENT_SECRET` | vacías | La App de GitHub. Las dos últimas aceptan `_FILE` |
| `AULAQUEST_GRADING_WORKER_TOKEN` | vacía | Credencial del corrector |
| `AULAQUEST_TRUSTED_PROXIES` | vacía | Proxies de los que se acepta la IP del usuario |
| `aulaquest.identity.second-factor.email-enabled` | `true` | Código por correo al entrar. Apagado en `local` |
| `aulaquest.identity.terms.enforced` | `true` | Exigir los términos publicados. Apagarlo es la salida de emergencia |
| `aulaquest.identity.cookies.secure` | `true` | En `false` solo en `local` |
| `AULAQUEST_SMTP_STARTTLS` | `true` | Exige correo cifrado |
| `spring.flyway.out-of-order` | `false` | En `true` solo en `local`. Ver la deuda B1 |

El perfil `local` además crea las cuentas de demo, con una clave conocida: **nunca se usa en producción**.

### Por organización

Las cambia el administrador, sin volver a desplegar: los parámetros (`PAR-*`), los ajustes (`SYS-*`), los de IA (`PUT /api/v1/ai/settings`) y
el texto de los términos.

### Front

En `frontend/app/src/environments/environment.monolith-produccion.ts`. Vienen del sistema viejo; en modo monolito casi todas dan igual, porque
la pantalla que las usa está oculta.

| Flag | Vale | Qué hacer |
|---|---|---|
| `helpFromManual` | `false` | Depende de la decisión sobre la ayuda con manuales |
| `googleClientId`, `agentMcpServerUrl` | vacías | Quedan vacías mientras no exista la función |
| `organizationLogoEnabled` | `true` | Siempre prendida: se puede sacar la flag |
| `customNotificationSoundsEnabled` | `true` | Decide el dueño si se conservan los sonidos |
| `gradingPlanEnabled`, `variantsEnabled`, `vpcrEnabled` | `true`, `false`, `false` | Son de prácticos: revisarlas al hacer sus pantallas |
| `chestCoinPrizesEnabled`, `chestXpPrizesEnabled` | `true` | De los cofres (`market-cofres`) |
| `courseJsonImportEnabled` | `true` | El monolito igual oculta la importación (`courses-configuracion`) |
| `surveyCommentsEnabled` | `false` | De las encuestas (`courses-encuestas`) |
| `aiCreditsMockEnabled`, `notebookKeyChoiceEnabled` | `false`, `true` | Se recomienda no traer ni los créditos de IA ni el cuaderno: al confirmarlo, borrar flag y pantallas |

**Al terminar la migración se van dos cosas:** la constante `MONOLITH` y, con ella, las pantallas que solo usa el sistema viejo.

## 7. Las flags del sistema viejo

Las 457 están una por una, con su destino, en [`flags-del-viejo.md`](flags-del-viejo.md). **No se copian al monolito:** si una función vuelve,
vuelve prendida o con un ajuste por organización.

| Destino | Cantidad |
|---|---|
| Eliminadas | 208 (34 para confirmar) |
| Llegan con una spec que falta escribir | 187 (25 para confirmar) |
| Ya están siempre prendidas | 36 |
| Reemplazadas por otra cosa | 18 (1 para confirmar) |
| Perdidas: andaban y ninguna spec las trae | 8 (3 para confirmar) |

Las perdidas son tres funciones: la **ayuda con manuales**, el **historial de entradas con aviso de una nueva** y el **bienestar del alumno**.

Lo que falta decidir son los 17 temas de la tabla "Perdidas y dudosas" de ese archivo. El 5, términos legales, ya está hecho. Los que frenan a
otros: el **4** (guardarraíles, antes de prender el tutor con alumnos), el **1** (ayuda), el **8** (recuperar una organización sin
administrador) y el **10** (créditos de IA).
