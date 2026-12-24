# AulaQuest Remaster

AulaQuest es una plataforma educativa con gamificación. Se está rehaciendo: 14 microservicios
pasan a un monolito modular en `backend/`. El plan, las decisiones y las etapas están en
[`docs/remaster/PLAN.md`](docs/remaster/PLAN.md).

Mantené este archivo en una página. Si una regla se puede verificar con código, va al gate
(`scripts/gate.pasos`) y no acá.

## Arquitectura

- Un solo desplegable Spring Boot 4 (Java 21) y un PostgreSQL. El detalle está en
  [`backend/README.md`](backend/README.md).
- 16 módulos bajo `com.aulaquest.<modulo>`, cada uno con cinco paquetes: `spi`, `api`,
  `application`, `domain`, `infrastructure`.
- Un módulo solo usa a otro por su paquete `spi`, o por un evento posterior al commit.
- `services/`, `libs/`, `clients/` y `platform/` son el código viejo: se leen como referencia y
  no se modifican. El código nuevo no copia su estructura.

## Comandos

| Para | Comando |
|---|---|
| Verificar un cambio (gate) | `git gate` |
| Tests unitarios de un módulo, mientras se trabaja | `cd backend && ./mvnw test -Drapido=<modulo>` |
| Levantar la app | `cd backend && docker compose up -d && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local` |
| Pruebas de punta a punta, con la app levantada | `cd e2e && npx playwright test` |

En PowerShell: `.\mvnw.cmd` y el argumento entre comillas (`"-Drapido=identity"`). El gate
necesita Docker encendido cuando hay cambios en `backend/` o `grader/`.

## Reglas que no se rompen

| Regla | Qué la hace cumplir | Origen |
|---|---|---|
| Un módulo solo alcanza a otro por su `spi`; sin ciclos; `platform` no depende de nadie | `ModuleArchitectureTest`, paso "backend" | 2026-12-19, `PLAN.md` §5 |
| Las capas respetan su dirección; `application` y `domain` no conocen HTTP | `ModuleArchitectureTest`, paso "backend" | 2026-12-19, `PLAN.md` §5 |
| Controllers en `api`, entities en `domain`, repositorios y configuración en `infrastructure`, `@Service` en `application`; las entities no salen del módulo; sin inyección por campo | `CodingConventionsTest`, paso "backend" | 2026-12-19, `PLAN.md` §5 |
| Un solo manejador de errores; los módulos lanzan `ProblemException` | `CodingConventionsTest`, paso "backend" | 2026-12-19, `PLAN.md` §5 |
| Todo endpoint declara quién puede llamarlo: `@PublicEndpoint`, `@Authenticated` o `@RequirePermission` | `CodingConventionsTest`, paso "backend" | 2026-12-19, piloto de `identity` |
| Toda entity es de una organización (`@TenantId`) o se declara `@GlobalEntity`; su tabla lleva el prefijo del módulo; sin SQL nativo | `DataOwnershipTest` y `ModuleStructureTest`, paso "backend" | 2026-12-19, piloto de `identity` |
| Los módulos son los del plan, con sus cinco paquetes; cada migración en la carpeta de su módulo | `ModuleStructureTest`, paso "backend" | 2026-12-19, `PLAN.md` §5 |
| Una sola configuración de tests de integración; nadie usa `@DirtiesContext` | `SpringContextBudgetTest`, paso "backend" | 2026-12-19, `PLAN.md` §6 |
| Java 21 y Maven 3.9 o más | Maven Enforcer, paso "backend" | 2026-12-19, `PLAN.md` §2 |
| No hay claves ni contraseñas en el código | gitleaks, paso "secretos" | kit |
| No sale ningún dato real: el repo es público | pasos "ip publicas" y "nombres reales" | 2026-12-19, `PLAN.md` §3 |
| El código viejo no se modifica y los archivos restaurados sin anonimizar no se suben | paso "codigo viejo" | 2026-12-19, `PLAN.md` §3 |
| El gate tarda menos de 240 s si prueba hasta tres módulos (400 s si cambia `grader/`) y menos de 15 minutos si prueba más | límite de tiempo del gate | 2026-12-19, `PLAN.md` §6 |
| No sale un push con el gate en rojo ni con cambios sin commitear | hook `pre-push` | kit |
| Tests: unitarios puros para reglas de negocio y pocos de integración. Sin mocks de servicios y sin probar lo mismo dos veces (`PLAN.md` §6) | solo este archivo y la revisión | 2026-12-19, `PLAN.md` §6 |
| Cada agente trabaja en su worktree y solo toca lo que dice su tarea | solo este archivo y la revisión | 2026-12-19, `PLAN.md` §7; `fuera-de-alcance` |
| Se commitea y se pushea solo la rama de la propia tarea (punto 15); nada más sin que el dueño lo pida. Sin atribución a Claude ni a Anthropic | solo este archivo | dueño |
| A `main` y a `develop` no se pushea: se llega por pull request y el merge lo decide el dueño | `solo_por_merge` en `scripts/gate.pasos`, hook `pre-push` | kit |
| No se saltea ni se fuerza un push, no se mergea, no se tocan los hooks ni la protección de la rama | guardia del kit (hook de Claude Code) | kit |
| No se toca `notas/`. Nada de desarrollo va al disco `C:` (`PLAN.md` §2) | solo este archivo | 2026-12-19, `PLAN.md` §2 |

Al cambiar de modelo o de versión del kit, revisá las reglas que solo viven en este archivo: la
que no tuvo ningún fallo desde entonces se borra.

## Zonas de lectura completa

Un cambio que toca una de estas zonas es de riesgo alto: la persona lo lee entero.

- Login, sesiones y segundo factor (`identity`).
- Permisos y aislamiento entre organizaciones (`@RequirePermission`, `@TenantId`).
- Saldo, monedas y vidas (`economy`, `market`).
- Migraciones de datos.
- Anonimización y los controles del gate (`scripts/gate*`, `architecture/`).

## Cómo se trabaja

1. Lo que sale caro si sale mal tiene su carpeta en `docs/specs/<trabajo>/` con `spec.md`,
   `plan.md` y `tareas.md` (plantillas en `docs/specs/_plantilla/`): toca más de una
   funcionalidad, cambia un contrato o datos, o no se deshace con un revert. Lo demás va directo
   a implementar.
2. Cada tarea dice qué puede tocar. No toques nada fuera de eso; si hace falta, avisá. Toda tarea
   puede, además, anotar decisiones y mediciones en `docs/remaster/PLAN.md` (§11 y §12) y su
   evidencia en el `tareas.md` de su spec (`fuera-de-alcance`, `docs/fallos.md`). La tarea que
   suma un `spi` a un módulo puede sumar consultas de solo lectura al `domain/port` de ese módulo.
3. Antes de decir que algo está listo: corré `git gate`, probá el cambio contra el endpoint (o en
   la app, cuando haya pantalla) y mostrá la evidencia que pide la tarea, con el estado de cada
   criterio: `comprobado`, `no hecho` o `no pude comprobar`. Para encontrar una funcionalidad,
   mirá `docs/mapa-funcionalidades/`.
4. Si el gate está rojo, se arregla el código. No se debilita el gate ni se usa
   `git push --no-verify`. Si la guardia te bloquea un comando, no busques otra forma: avisá.
5. Si agregás o movés una funcionalidad, actualizá el mapa en el mismo cambio.
6. Si te toca revisar el cambio de otro, seguí `docs/revision.md`.
7. Una regla de seguridad (contenido activo, permisos, límites) se escribe con un parser o con
   la lista de lo permitido, nunca buscando lo prohibido con expresiones regulares, y pasa por un
   solo punto que revisa todo, también lo del propio módulo (`regla-con-huecos`, `docs/fallos.md`).
8. Toda entrada que llega de afuera (texto, lista, página, cuerpo) tiene un tope, y la columna
   que la guarda alcanza para el valor ya normalizado, con un test en el largo máximo
   (`entrada-sin-limite`).
9. Lo que una spec o `PLAN.md` §11 dice del sistema viejo cita archivo y línea; sin cita, no se
   afirma (`afirmacion-sin-medir`). Una regla del viejo se copia entera, con sus condiciones y
   sus estados, no solo el permiso (`regla-perdida-del-viejo`).
10. Cada criterio de la spec y cada decisión de §11 que cambia lo que hace el código tiene un test
   que falla si se rompe; `tareas.md` dice cuál (`criterio-sin-test`). Lo que lee y después
   escribe un dato compartido (saldo, cupo, estado) lo hace bajo bloqueo de fila, y la hora y el
   valor se toman después del bloqueo; el bloqueo relee la fila aunque la entity ya esté cargada,
   y la carrera tiene un test con hilos o transacciones reales (`carrera-sin-bloqueo`). Un oyente de un evento de otro
   módulo es idempotente y nunca lanza; si falla, lo que necesita se reconstruye preguntándole al
   dueño, o la spec dice qué se pierde. Lo idempotente por referencia deja constancia aunque no
   mueva nada, y la misma referencia con otro contenido es 409 (`idempotencia-con-huecos`).
11. Si una persona o la revisión te corrigen algo, agregá una fila en `docs/fallos.md` en el mismo
   cambio. Si esa clase de fallo ya estaba anotada, avisá: toca convertirla en regla.
12. Al correr el gate para una tarea, indicá quién sos y cuál es:
   `git gate --agente=<modelo>-<esfuerzo> --tarea=<spec>/T<n>`.
13. No modifiques ni borres tests que ya existían, ni los criterios de "Listo cuando", para llegar
   al verde. Si están mal, avisá.
14. Al cerrar una tarea, decí si las tareas que quedan siguen valiendo.
15. **Activo desde el 2026-12-21** (`PLAN.md` §11 n.º 15 y 184). Cada tarea va en su rama, salida de
   `develop` al día: commit por rutas, push de esa rama al remoto `remaster` (nunca a `origin`) y pull
   request contra `develop`; `main` es producción y el pull request de `develop` a `main` lo pide y lo
   mergea el dueño. El pull request enlaza la spec y lleva la evidencia y el recibo (`git gate --recibo`,
   con todo commiteado). Tope: 4 pull requests abiertos; con el tope lleno no se empieza otra tarea.
