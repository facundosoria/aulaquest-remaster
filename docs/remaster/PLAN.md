# Remaster de AulaQuest: plan y traspaso

Escrito el 2026-12-19, al cerrar la etapa 0. Sirve para retomar el trabajo en una sesión nueva sin releer la auditoría.

## 1. Objetivo

Rehacer AulaQuest en tres pasos, en este orden:

1. **Backend**: pasar los 14 microservicios a un monolito modular por capas, sin código espagueti ni duplicación.
2. **Tests**: borrar casi todos los actuales y dejar pocos, útiles y rápidos. Es la prioridad del dueño.
3. **UI**: rehacer la parte visual, la experiencia de usuario y las animaciones.

Modelo a seguir en estructura, arquitectura y tests: `Chapadiex/appKine-api` y `Chapadiex/appKine-web` (Akine). No se copia su diseño visual ni su dominio.

## 2. Decisiones

Confirmadas por el dueño:

- Monolito modular con la estructura de Akine.
- La cobertura no es un gate. Si da 80% o más, bien; no se fuerza.
- No hay GitHub Actions: toda la suite corre en la máquina local (o en un servidor propio).
- El tiempo de los tests es lo que más importa.

- Discos: `C:` (SSD chico, Windows) no recibe nada de desarrollo. `D:` (SSD) tiene lo que se usa todo el tiempo: este repositorio, Maven, npm y Docker. `E:` (disco duro) guarda respaldos, referencias y lo que casi no se toca.

Confirmadas también el 2026-12-19 (eran recomendaciones):

- El monolito arranca con base vacía; no se migran los datos del respaldo.
- El cliente desktop y el examen supervisado (`assessment` de practical-challenge) quedan fuera.
- El código nuevo vive en `backend/` dentro de este repo, rama `remaster`; el código viejo queda como referencia hasta terminar.
- Se eliminan modos demo, caminos "legacy", mocks en producción y tablas sin uso.
- Se conservan los tests de integración, pero pocos (ver §6).

## 3. Estado del repo

- `main` es la copia de los repos oficiales (`2026-P4-BE`, `2026-P4-FE`) al 2026-11-23, anonimizada. `MANIFEST.md` dice el commit de cada carpeta.
- Comparado archivo por archivo contra los oficiales: 38.986 idénticos, 843 con cambios de anonimización (nombres e IP).
- La limpieza se había llevado código real. Se restauró en disco desde los repos oficiales, **sin commit**:
  - `services/llm-service`: 787 archivos de los paquetes `adapter/out` y `port/out`.
  - `clients/practical-challenge-desktop/agent/`: 157 archivos.
  - `services/sandbox`: 26 archivos de paquetes llamados `target`.
  - `services/backoffice`: 3 archivos de `src/main/resources/reports/`.
  - Falta restaurar: 4 modelos `.glb` (`Skeleton_*`) en `frontend/app/src/assets/roadmap/world-3d/`.
- **Lo restaurado no está anonimizado.** El repo es público: no subirlo sin pasarle la misma limpieza.
- `.gitignore` corregido en la rama `remaster` para no excluir paquetes de código llamados `out` o `target`.

Entorno verificado: Java 21 (Temurin), Maven 3.9.9, Docker 29.8 (12 CPU, 16 GB asignados, datos en `D:\Docker`), Node 24, 6 núcleos / 12 hilos, 32 GB de RAM.

Disco: nada pesado va a `C:`. El repositorio de trabajo está en `D:\AulaQuest-Remaster`. Cachés y referencias:

- Repositorio de Maven: `D:\dev-cache\m2\repository` (fijado en `~/.m2/settings.xml`).
- Caché de npm: `D:\dev-cache\npm-cache` (fijado con `npm config`).
- Copia de referencia de Akine: `E:\dev-cache\akine-ref\appKine-api` y `appKine-web`.

Siguen en `C:` y conviene mover si se usan: navegadores de Playwright (744 MB en `AppData\Local\ms-playwright`; se cambia con la variable `PLAYWRIGHT_BROWSERS_PATH`) y los paquetes globales de npm (1,5 GB en `AppData\Roaming\npm`). La carpeta temporal del usuario ocupa 4,1 GB.

Respaldo de los servidores (datos, imágenes, secretos): `E:\Aulaquest Server`, ver su `RESTAURAR.md`. No hace falta para el código.

## 4. Tamaño de partida

| Módulo | Código (líneas) | Tests (líneas) |
|---|---|---|
| llm-service | 268k | 385k |
| practical-challenge | 272k | 293k |
| course | 114k (46% generado) | 75k |
| notifications | 104k | 98k |
| market | 100k | 178k |
| users | 75k | 82k |
| theoretical-challenge | 74k | 106k |
| backoffice | 71k | 143k |
| roadmap | 71k | 129k |
| engine-challenge | 70k | 135k |
| sandbox | 68k | 121k |
| accounting | 65k | 123k |
| community | 30k | 66k |
| api-gateway | 10k | 16k |
| frontend/app | 857k | 841k |
| frontend/ui-kit | 53k | 45k |
| desktop | 123k | 138k |

Entre el 24% y el 37% del código de backend son comentarios obligados por la regla `CommentRequired` de PMD.

## 5. Arquitectura objetivo

### Backend (`backend/`)

Un solo desplegable Spring Boot (4.x, Java 21), un PostgreSQL. Cada módulo tiene cinco paquetes:

```
<modulo>.spi              única entrada desde otros módulos: interfaces, records, eventos. Nunca entities.
<modulo>.api              controllers y DTO
<modulo>.application      reglas de negocio y transacciones; no conoce HTTP
<modulo>.domain           modelo y entities
<modulo>.infrastructure   repositorios, configuración, adaptadores
```

Reglas, verificadas con ArchUnit desde el primer commit:

- Un módulo solo alcanza a otro por su `spi` o por evento posterior al commit.
- Sin ciclos entre módulos. Para la dependencia que sería circular: puerto invertido (el módulo base declara la interfaz en su `spi`, el consumidor la implementa).
- Cada tabla tiene un módulo dueño.
- Controllers solo en `api`, entities solo en `domain`, repositorios solo en `infrastructure`, `@Service` solo en `application`.

Módulos y qué absorben:

| Módulo | Sale de |
|---|---|
| `platform` | Lo que cada servicio reescribió: seguridad, errores, auditoría, storage, paginación. Una sola vez. |
| `identity` | users, authz-starter, la parte de seguridad de api-gateway |
| `administration`, `reporting` | backoffice (el corte ya existe adentro) |
| `courses` | course |
| `challenges` | engine-challenge: desafío, versión, intento, nota, recompensas, progreso |
| `theoretical` | theoretical-challenge: banco, composición, correctores |
| `practical` | practical-challenge sin `assessment`: autoría, Git, corrección |
| `grading` | solo el coordinador (`api`) de sandbox |
| `economy` | accounting |
| `market` | market |
| `roadmap` | roadmap, sin Neo4j |
| `community` | community |
| `notifications`, `chat` | notifications (hoy son tres aplicaciones en una) |
| `ai` | llm-service; sus proveedores siguen como adaptadores |

Quedan como proceso aparte: `runner`, `sql-runner` y `grader-agent` de sandbox, porque ejecutan código de alumnos.

Desaparece: api-gateway, Eureka, la malla, los tokens entre servicios, los clientes HTTP y Kafka entre servicios, las sagas, los 6 outbox (queda uno, solo para lo que sale del proceso), Neo4j y MySQL. La auditoría estimó unas 120.000 líneas solo de esa plomería.

A corregir respecto de Akine: un solo manejador de errores con un catálogo único de tipos, no uno por módulo.

### Frontend (`frontend/app`)

```
core/      auth, http, interceptores, guards, i18n, permisos   (no importa features)
shell/     layout y navegación                                 (único que compone features)
shared/    componentes y utilidades sin reglas de dominio
features/  una carpeta por dominio, alineada con los módulos del backend
api/generated/   cliente generado desde el OpenAPI; no se edita
```

- Una feature no importa de otra, impuesto por lint. Hoy hay 888 imports cruzados.
- Cero DTO a mano: salen del cliente generado. Hoy hay 262 archivos de modelos.
- El UI kit se conserva y se rediseña desde los tokens.

## 6. Política de tests

Qué se escribe:

- **Unitarios puros** para reglas de negocio (notas, monedas, permisos, correctores, validadores). Sin Spring, sin Docker.
- **Integración**, pocos: dinero y concurrencia, aislamiento entre organizaciones, y el flujo principal de cada módulo.
- **Arquitectura**: ArchUnit.
- **Punta a punta**: 10 a 15 flujos con Playwright, buscando por rol y etiqueta.

Qué no se escribe: tests de servicio con mocks que repiten la implementación, tests de DTO, mappers, properties o métricas, tests de página atados a clases CSS o a textos, y el mismo comportamiento probado dos veces.

Los tests viejos no se migran, salvo los de reglas puras y los que sirven de especificación (por ejemplo las invariantes del ledger en `services/accounting/.../support/AccountInvariants.java` y los 267 escenarios BDD de roadmap).

Cómo se mantienen rápidos (tomado de Akine):

- Un solo PostgreSQL por corrida, en memoria, con `fsync` apagado; una base por contexto de Spring.
- Una configuración canónica de test de integración. Prohibido `@DirtiesContext`. Un test cuenta las configuraciones distintas y falla si crecen.
- Sin limpieza de datos: cada test crea su propia organización.
- `mvnw test` corre solo unitarios y no necesita Docker.

Por qué importa: en una corrida real de llm-service (18.206 tests, 35 minutos de máquina), los 2.619 de integración se llevaron 27,5 minutos; Spring arrancó 98 veces (16,8 minutos) y se iniciaron 68 contenedores. Los 15.587 unitarios tardaron 7,9 minutos.

Qué se corre y cuándo, sin CI:

| Comando | Qué corre | Cuándo |
|---|---|---|
| Rápido: `./mvnw test -Drapido=<modulo>` | Unitarios del módulo tocado | Mientras se trabaja |
| Módulo: `./mvnw verify -Dmodulo=<modulo>` | Unitarios e integración del módulo tocado y de los que dependen de él | Antes de cada push, con un hook local (el hook todavía no existe) |
| Completo: `./mvnw verify` | Todo | Antes de un deploy o al cerrar una etapa, en segundo plano |

Se corren desde `backend/`; el detalle está en `backend/README.md`.

Objetivos: módulo en menos de 2 minutos, completo en menos de 15. Se confirman o se corrigen con el piloto.

Medido al cerrar la etapa 1 (2026-12-19, tres corridas de cada uno, con el esqueleto: 34 tests unitarios y de arquitectura y 4 de integración): rápido de 7 a 9 s, módulo de 21 a 26 s, completo de 22 a 26 s. Módulo y completo todavía corren lo mismo porque solo `platform` tiene código. Es casi todo costo fijo: unos 2,5 s de arranque de Maven y unos 7 s del único arranque de Spring, de los cuales 3 son el contenedor de PostgreSQL.

## 7. Etapas

| Etapa | Qué se hace | Agentes | Modelo y esfuerzo |
|---|---|---|---|
| 0. Preparación | Entorno, repo, decisiones, este documento | Sin subagentes | Hecha |
| 1. Cimientos | Esqueleto en `backend/`: módulos vacíos, ArchUnit, `platform`, infraestructura de tests, los tres comandos | 1, sin paralelismo | Hecha |
| 2. Piloto | `identity` completo con sus tests nuevos. Medir tiempos. | 1 que migra, 1 que revisa | Fable 5.2 alto; revisor Opus 5.5 alto |
| 3. Ola A | `administration`, `reporting`, `courses` | 2 en paralelo y revisor | Opus 5.5, alto |
| 4. Ola B | `economy`, `market`, `challenges`, `theoretical`, `community`, `notifications`, `chat` | 4 en paralelo y revisor | Opus 5.5 alto; community y notifications con Sonnet 5.5 medio |
| 5. Ola C | `roadmap`, `practical`, `grading`, `ai` | 4 a 6 en paralelo | Fable 5.2 alto para `ai` y `practical`; Opus 5.5 alto el resto |
| 6. Front | Cliente generado, fronteras por lint, borrar los 208 archivos muertos, partir los 27 archivos de más de 2.000 líneas | 4 en paralelo | Sonnet 5.5 medio lo mecánico; Opus 5.5 alto los archivos grandes |
| 7. UI | Tokens, navegación con nivel/XP/racha/monedas, inicio del alumno, sistema de movimiento | 1 de diseño, 1 que verifica en el navegador | Fable 5.2, alto |

Reglas de ejecución:

- El piloto va solo y se mide antes de paralelizar.
- Cada agente trabaja en su propio worktree y solo toca su módulo.
- Un módulo se cierra cuando compila, pasa ArchUnit y su suite cumple el tiempo.
- Revisa un agente distinto del que escribió.
- No se hace commit ni push sin que el dueño lo pida. Los commits no llevan atribución a Claude.

## 8. Hallazgos que conviene tener a mano

- **users**: `ApiException` con 126 fábricas estáticas; ciclos entre `auth`, `users` y `shared`; MySQL con 166 migraciones.
- **course**: 52.600 líneas de salida de openapi-generator versionada; sus tests de Spring corren sobre H2 y no validan las migraciones.
- **backoffice**: 38 `*ServiceImpl`, 72 interfaces de una o dos firmas, 32 flags con implementaciones `NoOp`.
- **community**: el más sano; ya tiene ArchUnit y 103 tests de integración contra Postgres.
- **notifications**: 11 `@ControllerAdvice`, 3 outbox, puertos simulados en producción.
- **accounting**: el núcleo del ledger está bien; sobra estructura (31 clases que solo reenvían, 38 flags).
- **market**: 20 clases `Mock*` en producción y `mock` como valor por defecto; tablas de casino sin código.
- **roadmap**: `GraphService` de 1.567 líneas con 27 dependencias; Neo4j es solo una copia de lectura de Postgres.
- **engine-challenge**: el 18% es pegamento hacia otros servicios; `AttemptEntity.builder()` aparece 698 veces en los tests.
- **theoretical-challenge**: correctores y validadores son lógica pura y sana; 133 de 173 tests de Spring corren sobre H2.
- **sandbox**: 37 clases `Sql*` duplicadas con practical; los tests de aislamiento del contenedor no corren por defecto.
- **practical-challenge**: cuatro productos en uno; `WorkspaceService` de 3.356 líneas; conviven dos arquitecturas.
- **llm-service**: `application/service` es un cajón de 243 clases; 269 migraciones y 229 tablas; gate de cobertura de 90% (97% en `domain.rag`).
- **frontend/app**: 99 archivos de más de 1.000 líneas; `core` importa features; 199 funciones auxiliares copiadas; casi no hay `any`.
- **UI**: dos identidades visuales a la vez (arcade y sobria), más de 40 combinaciones de tema, navegación triplicada, gamificación ausente de la navegación.

## 9. Referencia

Akine está clonado en `E:\dev-cache\akine-ref\` (commits del 2026-12-13). Si falta, volver a clonar ahí:

```
gh repo clone Chapadiex/appKine-api
gh repo clone Chapadiex/appKine-web
```

Archivos para leer primero:

- `appKine-api/AGENT.md` §4 (reglas de módulo) y §11 (tests).
- `appKine-api/src/test/java/com/akine/architecture/ModuleArchitectureTest.java` y `CodingConventionsTest.java`.
- `appKine-api/src/test/java/com/akine/TestcontainersConfiguration.java`.
- `appKine-api/src/test/java/com/akine/testsupport/`.
- `appKine-web/AGENT.md` §4 y §5, `eslint.config.js`, `DESIGN.md`.

Qué no copiar de Akine: los umbrales de cobertura de hasta 95%, los tests de servicio con mocks, los specs de página de más de 1.000 líneas, los 21 manejadores de errores y el `CLAUDE.md` usado como bitácora.
