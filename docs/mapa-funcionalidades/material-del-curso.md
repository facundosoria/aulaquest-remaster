# Material del curso

El docente ordena la materia de una cohorte en secciones que los alumnos ven cuando las hace visibles.
Hoy son solo las secciones: los enlaces y los archivos vienen después (`docs/specs/courses-contenidos`).

## Partes

- Listar, en orden: `GET /api/v1/courses/cohorts/{cohortId}/sections`; ver una: `GET …/courses/sections/{id}`.
- Crear (nace oculta y va al final): `POST …/cohorts/{cohortId}/sections` con `{title, description}`.
- Editar y mostrar u ocultar: `PUT …/sections/{id}` con `{title, description, visible, version}`, donde
  `version` es la que se leyó.
- Borrar: `DELETE …/sections/{id}`.

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Acción | Permiso | Quién |
|---|---|---|
| Ver las visibles | `courses.contents.read` | El alumno validado |
| Ver también las ocultas | `courses.contents.read` | Quien tiene papel (también `PROFESSOR_READ_ONLY`) y el administrador |
| Crear, editar y borrar | `courses.contents.write` | Papel `GESTOR` o `PROFESSOR`; administrador en cualquiera |

Código: `backend/.../courses` (`SectionController`, `SectionService`, `CourseSection`, `ContentText`,
`CohortAccess`).

## Cómo se prueba

```
curl -b docente.jar -H 'Content-Type: application/json' -d '{"title":"Unidad 1"}' \
  http://localhost:8080/api/v1/courses/cohorts/<id>/sections
curl -b alumno.jar http://localhost:8080/api/v1/courses/cohorts/<id>/sections
```

El test que las recorre es `SeccionesIT`: desde `backend/`, `./mvnw verify -Dmodulo=courses`.

## Qué prueba que funciona

- Crear responde 201 con `visible: false` y `version: 0`; el alumno no la ve en la lista y por su
  dirección recibe 404.
- Editar con `visible: true` y la versión leída responde 200 y el alumno la ve; repetir con la
  versión vieja, 409.

## Cuidados

- Título de hasta 200 y descripción de hasta 2.000, contados ya normalizados; solo caracteres visibles.
- Hasta 100 secciones por cohorte (409).
- Con la cohorte archivada se lee y no se cambia (409).
- Un pendiente, un retirado, uno de otra cohorte o quien daba la cohorte y hoy es alumno: 403. De otra
  organización: 404.
