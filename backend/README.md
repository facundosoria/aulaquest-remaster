# AulaQuest backend

Monolito modular: un solo desplegable Spring Boot 4 (Java 21) y un PostgreSQL. El plan, las decisiones y las etapas están en [`docs/remaster/PLAN.md`](../docs/remaster/PLAN.md).

Hoy es el esqueleto de la etapa 1: los módulos están vacíos salvo `platform`.

## Comandos

Desde `backend/`. En PowerShell, `.\mvnw.cmd` en lugar de `./mvnw` y el argumento entre comillas: `.\mvnw.cmd test "-Drapido=identity"`.

| Comando | Qué corre | Docker |
|---|---|---|
| `./mvnw test -Drapido=identity` | **Rápido.** Unitarios del módulo. | No |
| `./mvnw verify -Dmodulo=identity` | **Módulo.** Unitarios e integración del módulo y de los módulos que dependen de él, más arquitectura. | Sí |
| `./mvnw verify` | **Completo.** Todo. | Sí |

- `-Drapido` y `-Dmodulo` aceptan varios módulos separados por coma.
- Qué módulos dependen de cuál se calcula de los fuentes en cada corrida (`ModuleTestFilter`).
- `./mvnw test`, sin más, corre todos los unitarios y la arquitectura, sin Docker.
- Cobertura, cuando se quiera medir (no es un gate): `./mvnw verify -Pcobertura`, reporte en `target/site/jacoco`.

Para levantar la aplicación:

```
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

## Módulos

`platform`, `identity`, `administration`, `reporting`, `courses`, `challenges`, `theoretical`, `practical`, `grading`, `economy`, `market`, `roadmap`, `community`, `notifications`, `chat`, `ai`. Cada uno tiene cinco paquetes bajo `com.aulaquest.<modulo>`:

| Paquete | Qué va |
|---|---|
| `spi` | Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities. |
| `api` | Controllers y DTO. |
| `application` | Reglas de negocio y transacciones. No conoce HTTP. |
| `domain` | Modelo y entities. |
| `infrastructure` | Repositorios, configuración y adaptadores. |

Las reglas no son documentación: son los tests de `src/test/java/com/aulaquest/architecture/` y fallan el build.

- Un módulo solo alcanza a otro por su `spi`; sin ciclos; `platform` no depende de nadie.
- Controllers en `api`, entities en `domain`, repositorios en `infrastructure`, `@Service` en `application`.
- Nada vive fuera de una de las cinco capas.

## Errores

Hay un solo manejador (`platform.api.error.GlobalExceptionHandler`) y un solo catálogo de tipos (`platform.spi.error.ProblemType`). Para rechazar una operación, desde cualquier capa de cualquier módulo:

```java
throw new ProblemException(ProblemType.CONFLICT, "No alcanzan las monedas.", Map.of("faltan", 3));
```

Un tipo nuevo se agrega al enum, en la sección de su módulo. Ningún módulo declara `@ControllerAdvice`, `@ExceptionHandler` ni arma un `ProblemDetail`.

## Tests

- **Unitarios** (`*Test`): sin Spring ni Docker. Las clases corren en paralelo, así que no comparten estado.
- **Integración** (`*IT`): llevan `@IntegrationTest` y nada más que cambie el contexto. Es la aplicación completa sobre HTTP real contra un PostgreSQL que se levanta una vez por corrida, con una base por contexto de Spring.
- No se limpian datos: cada test crea su propia organización.
- `SpringContextBudgetTest` falla si aparece una segunda configuración de contexto o un `@DirtiesContext`. Cada configuración distinta es un arranque más de Spring.
- Un controller de sonda va anidado en su clase de test; suelto, entraría al contexto de todos.

## Migraciones

`src/main/resources/db/migration/<modulo>/V<AAAAMMDDHHMM>__<descripcion>.sql`: una carpeta por módulo dueño de las tablas y la fecha como versión, para que dos ramas en paralelo no choquen.
