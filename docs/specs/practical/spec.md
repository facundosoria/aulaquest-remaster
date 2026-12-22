# Practical: desafíos prácticos con repositorio Git y corrección automática

Primera spec de `practical` (ola C, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: la
organización conecta su GitHub; el docente arma un desafío práctico con un repositorio plantilla,
pruebas ocultas y un plan de corrida; el alumno edita su código en un repositorio propio desde el
editor web, lo entrega, `grading` lo corre fuera del monolito y `practical` convierte el resultado en
la nota del intento. Sale de `services/practical-challenge` sin `assessment` (`PLAN.md` §2), que es
demasiado grande para una sola spec: las siguientes están en "Fuera de alcance".

**Frontera con `grading`** (fijada en `docs/specs/grading/spec.md` y respetada acá): `grading` tiene
la cola, los perfiles, el worker y el resultado crudo; `practical` decide cuándo corregir y qué
pruebas correr, maneja Git y sus tokens, convierte el resultado en nota, implementa
`grading.spi.GradingSources` y escucha `GradingFinished`, reconstruyendo con
`GradingJobs.findByKey` si el evento se pierde.

**Frontera con `challenges`**: `practical` es un tipo de desafío. Implementa
`challenges.spi.ChallengeContent` (`docs/specs/challenges/plan.md`) para `PRACTICAL`, como
`theoretical` para `THEORETICAL`. El desafío, el intento, la vida en juego, las monedas y la XP son de
`challenges`. Para que la corrección pueda ser asíncrona hace falta un cambio chico en
`challenges.spi` (`plan.md`, "Cambios en `challenges`" y huecos n.º 1).

Rutas del sistema viejo: `pc/` es `services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/`,
`bo/` es `services/backoffice/src/main/java/ar/edu/utn/frc/tup/p4/administration/`, `bo-mig/` es
`services/backoffice/src/main/resources/db/migration/`, `bo-props` es
`services/backoffice/src/main/resources/application.properties`, `sbx/` es
`services/sandbox/api/src/main/java/ar/edu/utn/frc/tup/p4/`, `usr/` es
`services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/`, `ec/` es
`services/engine-challenge/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es
`platform/registry/services.yml`.

## Problema

En el sistema viejo `services/practical-challenge` (contado el 2026-12-19: 2.611 archivos y 270.963
líneas de producción, 1.515 archivos y 293.389 líneas de test, 209 migraciones) son cuatro productos
en uno (`PLAN.md` §8). Sobre Git en particular:

- **Los tokens de GitHub salían del servicio.** Un endpoint entregaba tokens de instalación a otros
  servicios (`pc/workspace/web/GitHubInstallationTokenController.java:67-72`); la lectura de archivos
  usaba un token de instalación sin acotar a un repositorio
  (`pc/workspace/infrastructure/git/github/GitHubProviderAdapter.java:1970`).
- **La clave privada de la App podía venir escrita en la configuración** (`inline:`,
  `pc/workspace/infrastructure/git/AbstractSecretStore.java:24-34`), y el almacén de Vault no estaba
  implementado (`pc/workspace/infrastructure/git/VaultSecretStore.java:13-21`).
- **Conectar el GitHub de la organización** se autorizaba solo con el `state` del flujo
  (`bo/controllers/GitIntegrationCallbackController.java:73`, `:83-85`): nada comprobaba que quien
  volvía de GitHub tuviera acceso a esa instalación.
- **Datos del alumno en GitHub:** el nombre del repositorio de cada intento llevaba el legajo
  (`pc/services/RepositoryNamingService.java:186`).
- **Guardar no tenía topes:** la lista de archivos y su contenido no tenían límite
  (`pc/workspace/web/dto/WorkspaceSyncRequest.java:15`, `pc/workspace/web/dto/WorkspaceFilePayload.java:16-18`),
  y la ruta se revisaba con una lista de lo prohibido (`pc/dtos/validation/SafeRelativePathValidator.java:31-35`).
- La corrección iba por Kafka y outbox hacia `sandbox` (`pc/engine/kafka/`), y fuera de producción
  un corredor local compilaba el código del alumno sin aislamiento (lo resuelve `grading`).

El backend nuevo no tiene desafíos prácticos: `grading` no tiene a nadie que encole.

## Qué se quiere lograr

- El administrador conecta el GitHub de su organización (una instalación de la GitHub App de la
  instalación de AulaQuest). Ningún token de Git queda guardado ni sale en una respuesta o un log.
- El docente de una cohorte arma el contenido de un desafío práctico: el repositorio plantilla (en el
  GitHub de la organización, con el código inicial en `main` y las pruebas ocultas en la rama
  `tests`), el perfil de ejecución y las suites con sus puntos. Lo verifica y lo publica (en
  `challenges`); al publicar, el contenido queda congelado en dos commits.
- El alumno abre un intento y tiene un repositorio privado propio, copiado del commit congelado, sin
  las pruebas. Lo edita desde el editor web y lo entrega. No necesita cuenta de GitHub.
- La entrega encola la corrección en `grading` con el commit entregado. Al terminar, `practical`
  calcula la nota de 0 a 100 y cierra el intento en `challenges` (que paga monedas y vidas).
- Si el aviso de `grading` se pierde, la nota llega igual.

## Fuera de alcance

Specs siguientes de `practical`, en este orden sugerido:

1. `practical-prueba-docente`: correr las pruebas contra una solución de referencia antes de
   publicar (`pc/services/ReferenceSolutionService.java`, `pc/workspace/application/TemplateCertificationGate.java`).
2. `practical-recorreccion`: reencolar y recalcular notas (`pc/controllers/AttemptCorrectionController.java:232`,
   `pc/controllers/GradingRecalculationController.java:101`).
3. `practical-autoria-web`: crear la plantilla desde bases por tecnología y editarla desde el editor
   web (`pc/workspace/provisioning/`, `pc/workspace/web/TemplateAuthoringController.java`), y el proxy
   Git para docentes con sus propios tokens (`pc/workspace/authoringgit/`, 179 archivos).
4. `practical-git-cohorte`: una instalación de GitHub por cohorte (`course.git-installation.write`,
   `reg:669-675`).
5. `practical-git-otros`: GitLab, Gitea, Bitbucket. El viejo los nombraba
   (`pc/workspace/domain/GitProviderType.java`) pero solo GitHub tenía adaptador
   (`GitHubProviderAdapter.java`; el otro era `pc/demo/DemoGitProviderAdapter.java`). La regla para
   guardar un token en reposo, si un proveedor lo exige, queda fijada en "Secretos de Git".
6. `practical-limpieza`: archivar o borrar los repositorios de intentos cerrados
   (`pc/workspace/provisioning/AttemptCleanupSweeper.java`).
7. `practical-tutor`, con `ai`: darle al tutor el enunciado del desafío (ver huecos de
   `docs/specs/ai/plan.md`). El tutorial del IDE (`PAR-22`; `docs/specs/challenges/plan.md`, huecos
   n.º 5) va en `practical-tutorial`.
8. Variantes y sorteo (`pc/controllers/PracticalChallengeController.java:373`), composición
   (`pc/composition/`), bugfix, refactoring, inline, Sokoban, rúbricas y criterios con IA
   (`pc/engine/rubric/`, `pc/llm/`: van a `ai-evaluacion-practicos`), similitud y tableros (van a
   `reporting`). SQL va con `grading-sql`.

Desaparecen: el endpoint que entrega tokens a otros servicios
(`GitHubInstallationTokenController.java:67-72`: en un proceso, `grading` pide los archivos por
`GradingSources`), Kafka, outbox y el stub del motor (`pc/engine/kafka/`, `pc/llm/outbox/`,
`pc/enginestub/`), el proveedor Git de demo (`pc/demo/`), el almacén de secretos sin implementar
(`VaultSecretStore.java:13-21`) y los secretos `inline:` (`AbstractSecretStore.java:24`).

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Conexión con GitHub de la organización**

- Una organización tiene como mucho una conexión, con una instalación de la GitHub App de esta
  instalación de AulaQuest, y una instalación es de una sola organización
  (`bo-mig/V157__organization_git_integration.sql:28-29`). Se guarda la cuenta de GitHub (`login`),
  el id de la instalación, el estado, quién y cuándo. **Ningún secreto**: así era también la tabla
  vieja (`V157__organization_git_integration.sql:36-37`).
- Conectar es un flujo: el administrador pide empezar y recibe la URL de instalación con un `state`
  al azar de un solo uso, que vence a los 15 minutos (`bo-props:389`); en la base queda su SHA-256
  (`V157__organization_git_integration.sql:53`). *Cambia:* pedir otro flujo anula el pendiente (el
  viejo respondía 409, `bo/services/impl/GitInstallationFlowService.java:76`).
- GitHub vuelve a un endpoint público con `installation_id`, `state` y `code`. *Cambia:* además del
  `state`, se canjea el `code` por un token de usuario y se comprueba que esa instalación esté entre
  las que esa persona puede ver en GitHub. El token de usuario se usa una vez, en memoria, y se
  descarta. La instalación tiene que ser de una organización de GitHub, no de un usuario (como el
  viejo, `pc/workspace/infrastructure/git/github/GitHubInstallationTokenProvider.java:415-435`).
- Desconectar deja la conexión apagada: guardar, crear repositorios y bajar archivos fallan hasta
  volver a conectar. *Cambia:* volver a conectar **otra** cuenta de GitHub con contenido práctico ya
  creado en la organización responde 409 (los repositorios son de la cuenta anterior).

**Contenido de un desafío práctico** (lo arma el docente sobre un desafío `PRACTICAL` en borrador de
`challenges`)

- Repositorio plantilla: `owner/nombre` en la cuenta conectada; dueño igual al `login` de la conexión,
  nombre de 1 a 100 caracteres `[A-Za-z0-9._-]`. Tiene que ser **privado** y marcado como plantilla
  (como el viejo, `GitHubProviderAdapter.java:1349-1350`). El código inicial está en `main` y las
  pruebas ocultas en la rama `tests` (como las plantillas compuestas del viejo,
  `pc/workspace/provisioning/CompositePrivateTests.java:15`).
- Perfil: uno de los que ofrece `grading.spi.GradingProfile` (por ahora, solo `java21-junit`); tiempo y memoria opcionales, nunca por encima del
  máximo del perfil.
- Suites: de 1 a 50 (el tope de suites de un resultado en `grading`). Cada una: id
  `[A-Za-z0-9][A-Za-z0-9._-]{0,63}` sin punto final, de 1 a 100 selectores de hasta 300 caracteres,
  tiempo de 1 s al máximo del perfil, y puntos enteros de 1 a 1.000 (ids, selectores y tiempos como
  `sbx/grading/domain/manifest/ManifestSuite.java:20-29`). Los puntos son pesos relativos: la nota
  sale sobre 100 (como `sbx/grading/domain/scoring/ScoreCalculator.java:102`). *Cambia:* el viejo
  leía las suites de `tests/grading.yml` dentro del repositorio (`pc/bugfix/domain/DraftSnapshot.java:38`);
  acá vienen por la API.
- **Verificar** (antes de publicar): `practical` lee GitHub fuera de cualquier transacción y anota el
  commit de `main` y el de `tests`. Falla si el repositorio no es privado o no es plantilla, si no
  existe la rama `tests` o no tiene archivos, o si `main` pasa de 100 archivos, 1 MiB por archivo o
  4 MiB en total (los topes de lectura del viejo,
  `pc/workspace/infrastructure/git/WorkspaceGitProperties.java:23-29`).
- Cambiar el contenido borra la verificación. Publicar (en `challenges`) pide contenido verificado y
  conexión activa; al publicar, los dos commits verificados quedan **congelados** y el contenido ya no
  se edita.

**Espacio de trabajo del alumno**

- Abrir un intento anota su espacio de trabajo, sin llamar a GitHub. El primer pedido del alumno crea
  el repositorio: privado, en la cuenta conectada, **sin colaboradores** (la App es la única que
  escribe, como el viejo, `GitHubProviderAdapter.java:1291-1295`), con los archivos de `main` del
  commit congelado copiados en un commit. *Cambia:* el viejo generaba el repositorio desde la
  plantilla (`GitHubProviderAdapter.java:1345`), que copia el `main` del momento y no el publicado.
- Nombre del repositorio: `aq-` y el id del intento. *Cambia:* sin el legajo
  (`RepositoryNamingService.java:186`). Autor y committer de cada commit son una identidad neutra de
  AulaQuest, nunca el nombre ni el correo del alumno. *Cambia:* el viejo firmaba como committer a la
  App (`GitHubProviderAdapter.java:305-310`) pero ponía como autor la identidad de GitHub de la
  persona (`pc/workspace/application/WorkspaceService.java:1388`).
- Leer: los archivos de texto UTF-8 del último commit; los demás se listan sin contenido.
- Guardar: un commit con los archivos cambiados y los borrados, sobre el commit que el alumno tenía
  (`baseSha`); si no es el último, 409. Topes (*cambia*, el viejo no tenía): hasta 100 archivos, 1 MiB
  por archivo y 4 MiB en total, contados en bytes UTF-8; hasta 60 guardados por hora por intento.
- Rutas: relativas, de hasta 255 bytes y 32 niveles, cada parte de `[A-Za-z0-9._-]` sin ser `.` ni
  `..`; no se aceptan las que empiezan por `.git/` ni `.github/` (un alumno no puede agregar flujos de
  GitHub Actions a la cuenta de la organización). *Cambia:* se revisan con la lista de lo permitido,
  no con la de lo prohibido.
- Solo el alumno dueño, con el intento abierto y sin entrega pendiente.

**Entrega, corrección y nota**

- Se entrega por la única puerta de `challenges` (`POST /api/v1/challenges/attempts/{id}/submit`). Para
  un desafío práctico, entregar fija el último commit del repositorio y encola en `grading`
  (`requester` `practical`) dentro de la misma transacción: el intento queda abierto "en
  corrección" y ya no se guarda nada.
- Al vencer el intento sin entrega, se entrega solo lo último guardado (como los teóricos en
  `challenges`). *Cambia:* el viejo, para prácticos, lo marcaba tarde y no entregaba
  (`ec/attempts/service/AttemptExpirationPolicy.java:31-32`). Si el alumno nunca abrió su espacio, la
  nota es 0 sin encolar.
- **Nota:** por cada suite del plan, la fracción obtenida (puntos obtenidos sobre máximos que informa
  el worker, entre 0 y 1) por sus puntos; la suma sobre el total de puntos del plan, por 100, con dos
  decimales redondeando la mitad hacia arriba (como `pc/engine/kafka/SandboxResultAdapter.java:590-597`).
  Se usan los puntos del plan, no los que informa el worker: una suite que no vino vale 0, una que no
  está en el plan no cuenta, y una repetida invalida el resultado.
- `TIMEOUT` y `MEMORY_LIMIT` dan 0 (como `SandboxResultAdapter.java:459-462` y `:235-236`); `REJECTED`
  (archivo demasiado grande o no aceptado) da 0 con el motivo.
- `INFRA_FAILED` no es culpa del alumno: se reencola, hasta 3 trabajos por entrega. Después, la entrega
  queda fallida, el intento sigue abierto en corrección y el docente lo ve. (El viejo no ponía nota,
  `SandboxResultAdapter.java:464-466`.)
- El alumno ve la nota. Ve los puntos por suite solo cuando `challenges` dice que la corrección es
  visible (`AttemptDirectory.correctionVisible`), y **nunca** la salida de la corrida, que puede
  mostrar las pruebas ocultas. El docente ve todo.

**Secretos de Git**

| Secreto | Dónde vive | Cómo se protege | Quién lo ve |
|---|---|---|---|
| Clave privada de la GitHub App | Variable de entorno o archivo de la instalación (`AULAQUEST_GITHUB_APP_PRIVATE_KEY` o `…_FILE`) | No entra en la base ni en el repositorio; la cuida el gestor de secretos del despliegue | Solo el adaptador de GitHub, en memoria |
| Client secret de la App | Igual (`AULAQUEST_GITHUB_APP_CLIENT_SECRET`) | Igual | Igual |
| Token de instalación (vence en 1 h en GitHub) | Memoria del proceso, por instalación, repositorio y permiso, hasta 60 s antes de vencer (como el viejo, `GitHubInstallationTokenProvider.java:173`, `:297`, `:312`) | Nunca se persiste; un reinicio pide otro | Solo el adaptador |
| Token de usuario del canje del `code` | Memoria, durante el pedido | Se descarta al terminar | Nadie |
| `state` del flujo de conexión | Base, como SHA-256 | Un solo uso, 15 minutos | Nadie |
| Token de un proveedor que haya que guardar (no hay en este núcleo) | Base, cifrado | AES-256-GCM con una clave de la instalación (`AULAQUEST_PRACTICAL_TOKEN_KEY`), la organización y el proveedor como datos asociados y la versión de la clave al lado, como el secreto TOTP del viejo (`usr/auth/twofactor/SecretCipher.java:12-25`) | Solo su adaptador |

- Cada token de instalación se pide para lo mínimo: un solo repositorio y `contents: read` para leer,
  `contents: write` para guardar, y `administration: write` sin repositorios solo para crear uno. *Cambia:*
  el viejo leía con uno sin acotar (`GitHubProviderAdapter.java:1970`).
- Un token nunca sale en una respuesta, en un mensaje de error, en un log ni en una columna. Nadie lo
  pide por la API: no hay endpoint que entregue tokens.
- El adaptador habla solo con las URL configuradas de GitHub. Las redirecciones (la descarga del
  `tarball`) se siguen a mano, solo a hosts de una lista y **sin** el encabezado `Authorization`.
- **El backend no ejecuta código** (regla de `grading/T1`): `practical` no compila, no corre pruebas y
  no clona: habla con GitHub por su API y no escribe archivos del alumno en disco.

**Quién puede qué** (catálogo viejo `reg:1855-1946`, `:2060-2130`, `:2702-2708`; papel = asignación
en la cohorte, de `courses.spi.CohortMemberships`)

En el viejo, la integración Git de la organización era del administrador (`backoffice.git.write`,
`reg:2702-2708`); leer y editar desafíos, del docente (`practical-challenge.challenge.read` y `.write`,
`reg:1897-1910`); el alumno guardaba, entregaba y veía su espacio (`reg:1862-1868`, `:2073-2079`,
`:2119-2125`); leer correcciones, docente y alumno (`reg:1925-1931`).

| Acción | Quién |
|---|---|
| Conectar, ver y desconectar el GitHub de la organización | administrador |
| Ver el contenido de un desafío práctico (plantilla, suites, commits) | cualquier papel en la cohorte; o administrador, en cualquiera |
| Editar y verificar el contenido | papel de gestor o docente en la cohorte; o administrador, en cualquiera |
| Ver las entregas de un intento, sus archivos y la salida de la corrida | cualquier papel en la cohorte; o administrador, en cualquiera |
| Ver y guardar su espacio de trabajo, ver sus entregas y su nota | el alumno dueño del intento |
| Ver un token de Git | nadie |

## Criterios de aceptación

**Conexión con GitHub**

1. Dado un administrador y la GitHub App configurada, cuando pide conectar, entonces recibe 200 con
   la URL de instalación y su vencimiento; en la base queda solo el SHA-256 del `state`. Un segundo
   pedido anula el primero: el `state` viejo ya no sirve.
2. Dado un `state` válido, un `code` cuyo usuario ve esa instalación y una instalación de una
   organización de GitHub, cuando GitHub llama al callback, entonces la conexión queda activa con el
   `login` y el id de la instalación, el callback redirige con `result=connected` y el `state` queda
   usado.
3. Dado un `state` vencido, usado o desconocido, un `code` cuyo usuario **no** ve esa instalación, una
   instalación de una cuenta de usuario o una instalación ya conectada a otra organización, cuando
   GitHub llama al callback, entonces redirige con el motivo y no queda ninguna conexión nueva.
4. Dado un administrador, cuando pide la conexión, entonces ve proveedor, cuenta, instalación, estado,
   quién y cuándo, y ningún token; un docente recibe 403.
5. Dada una conexión desconectada, cuando un alumno guarda o abre su espacio, entonces recibe 409
   `git-not-connected`. Dado contenido práctico en la organización, cuando se conecta otra cuenta de
   GitHub, entonces 409 `git-account-mismatch`.
6. Dada la App sin configurar, cuando el administrador pide conectar, entonces 503
   `git-not-configured` y la aplicación arranca igual; dada la App configurada a medias (por ejemplo,
   el id sin la clave privada), la aplicación no arranca.

**Contenido**

7. Dado un docente con papel de escritura y un desafío `PRACTICAL` en borrador, cuando guarda el
   contenido, entonces recibe 200. Con un dueño distinto de la cuenta conectada, un nombre de 101
   caracteres, 0 o 51 suites, un id de suite de 65 caracteres o terminado en punto, 101 selectores, un
   selector de 301 caracteres, 0 o 1.001 puntos, un perfil que no se ofrece, o un tiempo o una memoria por encima del máximo del
   perfil, recibe 400; con 100, 50, 64, 100, 300, 1.000 y el máximo, pasa.
8. Dado un contenido guardado, cuando el docente verifica, entonces quedan anotados los commits de
   `main` y `tests`. Con el repositorio público, sin marcar como plantilla, sin rama `tests`, con
   `tests` vacía, o con `main` de 101 archivos o de más de 4 MiB, recibe 409 `content-invalid` con el
   motivo y no queda verificado.
9. Dado un desafío sin contenido, sin verificar o con el contenido cambiado después de verificar,
   cuando se publica en `challenges`, entonces recibe 409 `content-not-ready` con el motivo de
   `practical`. Verificado, se publica, quedan congelados los dos commits, y editar el contenido
   responde 409.
10. Dado un docente de solo lectura, uno sin papel, un gestor sin papel o un alumno, cuando editan o
    verifican el contenido, entonces reciben 403. El de solo lectura lo ve; el administrador sin papel
    hace todo.

**Espacio de trabajo**

11. Dado un intento abierto de un desafío práctico, cuando el alumno pide su espacio por primera vez,
    entonces se crea un repositorio privado `aq-<intento>` sin colaboradores, con los archivos de
    `main` del commit congelado en un commit firmado por la identidad neutra, sin la rama `tests` ni
    sus archivos, y recibe los archivos y el commit. Pedirlo otra vez no crea otro.
12. Dados dos primeros pedidos del mismo alumno a la vez, entonces queda un solo repositorio con un
    solo commit inicial.
13. Dado un espacio listo, cuando el alumno guarda sobre el último commit, entonces queda un commit
    nuevo y recibe su id; sobre un commit anterior, 409 `workspace-conflict` y el último sigue siendo
    el mismo.
14. Dado un guardado con 101 archivos, un archivo de 1 MiB y un byte, 4 MiB y un byte en total, o una
    ruta absoluta, con `..`, con `\`, con un carácter de control, que empieza por `.git/` o `.github/`,
    de 256 bytes o de 33 niveles, entonces recibe 400 y no hay commit; con 100 archivos, 1 MiB justo
    en caracteres de más de un byte, 4 MiB justos, 255 bytes y 32 niveles, pasa.
15. Dado un intento con 60 guardados en la última hora, cuando guarda otra vez, entonces recibe 429
    `workspace-busy` con `Retry-After`.
16. Dado el intento de otro alumno, cuando un alumno pide o guarda su espacio, entonces recibe 404;
    dado un intento cerrado o en corrección, 409 `attempt-closed`.

**Entrega, corrección y nota**

17. Dado un espacio con commits, cuando el alumno entrega en `challenges`, entonces queda una entrega
    con el último commit y un trabajo en `grading` (`requester` `practical`, el perfil, los límites y el
    plan de corrida), y el intento sigue abierto con `gradingPending`. Entregar otra vez devuelve lo
    mismo sin otro trabajo; guardar después responde 409.
18. Dados un guardado y una entrega que llegan a la vez, entonces la entrega lleva el commit que quedó
    anotado: o el guardado entra antes y la entrega lo lleva, o el guardado recibe 409. Dadas dos
    entregas a la vez, queda un solo trabajo.
19. Dado un trabajo `DONE` `COMPLETED` de un plan con suites de 30 y 70 puntos, con 1 de 2 y 7 de 7,
    entonces la nota es 85,00 y el intento queda corregido en `challenges` con esa nota y sus
    recompensas. Una suite que no vino vale 0; una que no está en el plan no cuenta; una con más
    obtenidos que máximos cuenta como completa; una repetida hace que el resultado se trate como falla
    de infraestructura.
20. Dado un trabajo `DONE` con `TIMEOUT`, `MEMORY_LIMIT` o `REJECTED`, entonces la nota es 0 con el
    motivo y el intento queda corregido.
21. Dado un trabajo `INFRA_FAILED`, entonces se encola otro para la misma entrega; al tercero fallido,
    la entrega queda `FAILED`, el intento sigue en corrección y el docente la ve.
22. Dado un `GradingFinished` que no llegó (el oyente apagado en el test) o una nota guardada cuyo
    intento sigue abierto, cuando corre la tarea de reconstrucción (con la hora fija del test),
    entonces el intento queda corregido con la nota de `GradingJobs.findByKey`. El mismo evento dos
    veces deja una sola nota y un solo asiento de monedas.
23. Dado un intento vencido con commits y sin entrega, cuando la tarea de vencimiento de `challenges`
    lo toma, entonces se encola el último commit; dado uno vencido cuyo espacio nunca se abrió, queda
    corregido con 0 sin encolar.
24. Dada una entrega, cuando `grading` pide su código y sus pruebas por `GradingSources`, entonces
    recibe el tar (sin comprimir) del repositorio del alumno en el commit entregado y el de la
    plantilla en el commit de `tests` congelado, cada uno pedido con un token de lectura de ese solo
    repositorio. Una referencia mal formada, desconocida o de otra organización lanza `IOException`.
25. Dado un alumno con nota, cuando pide sus entregas, entonces ve la nota y el estado; los puntos por
    suite solo si la corrección es visible; la salida de la corrida, nunca. Un docente con papel ve
    todo, también la salida.

**Secretos de Git**

26. Dado el flujo completo contra el GitHub de prueba (conectar, verificar, crear el repositorio,
    guardar, entregar, bajar archivos y un GitHub que responde 401 y 500 con el token en el cuerpo),
    entonces ningún token de instalación, token de usuario, client secret, clave privada ni `state`
    aparece en ninguna columna de ninguna tabla `practical_*`, en ningún cuerpo ni encabezado de
    respuesta, ni en el log capturado.
27. Dado cada pedido de token al GitHub de prueba, entonces lleva un solo repositorio y el permiso
    mínimo de la operación (`contents: read`, `contents: write`, o `administration: write` sin
    repositorios para crear).
28. Dadas dos operaciones sobre el mismo repositorio dentro de la vida del token, entonces se pide un
    solo token; a 60 s del vencimiento (con la hora fija del test), se pide otro.
29. Dada una descarga que GitHub redirige a un host de la lista, entonces se sigue sin el encabezado
    `Authorization`; a un host fuera de la lista, no se sigue y la descarga falla.
30. Dado GitHub caído, lento (más que el tiempo configurado) o respondiendo 5xx, cuando el alumno
    guarda, entonces recibe 502 `git-unavailable` sin detalles de GitHub.
31. Dada una clase de `practical` fuera del paquete del adaptador de GitHub que usa el tipo del token o
    de la clave, o cualquier clase de `practical` que depende de JGit, entonces falla el test de
    arquitectura; la regla tiene su propio test con cada forma. El `toString()` del token no lo
    muestra.

**Aislamiento y `challenges`**

32. Dadas dos organizaciones, cuando una pide la conexión, el contenido, el espacio o las entregas de
    la otra, entonces recibe 404 o ve la suya; una referencia de `GradingSources` de la otra lanza
    `IOException`.
33. Dado un desafío teórico, cuando se entrega, entonces se corrige en el momento como hasta ahora
    (`ChallengeContent.startGrading` por defecto); dado un intento en corrección,
    `AttemptLocks.lockOpen` responde `attempt-closed` y la tarea de vencimiento no lo toma.

## Dudas abiertas

- El cambio en `challenges.spi` (corrección asíncrona) lo tiene que aceptar quien lleva
  `challenges`: está propuesto en `plan.md`, "Cambios en `challenges`", y frena las tareas T6 a T9.
- El formato del plan de corrida y del tar lo lee el worker de `grading` (su T7): se fija con esa
  tarea (`plan.md`, huecos n.º 2).
- Lo demás está tomado por la opción más conservadora; está en `plan.md`, "Decisiones para
  `PLAN.md` §11".
