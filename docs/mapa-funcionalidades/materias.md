# Materias

Crear las materias de la organización (el "qué se enseña"), editarlas y desactivarlas. Una
materia no tiene alumnos: los tiene cada cohorte (ver [`cohortes.md`](cohortes.md)).

## Partes

- Listar, con filtro `?active=true|false`, y ver una: `GET /api/v1/courses/course-bases`,
  `GET /api/v1/courses/course-bases/{id}`.
- Crear: `POST /api/v1/courses/course-bases` con `{name, shortName, shortDescription,
  longDescription}` (solo `name` es obligatorio).
- Editar: `PUT /api/v1/courses/course-bases/{id}` con los mismos campos.
- Activar y desactivar: `POST …/course-bases/{id}/activate` y `…/deactivate`.

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Endpoint | Permiso | Quién |
|---|---|---|
| Listar y ver | `courses.course-bases.read` | Administrador, gestor y docente |
| Crear, editar, activar y desactivar | `courses.course-bases.write` | Administrador, gestor y docente |

Código: `backend/.../courses` (`CourseBaseController`, `CourseBaseService`, `CourseBase`, la
comparación de nombres en `domain/rules/NameKeys`).

## Cómo se prueba

Después de entrar como `docente@demo.test` guardando las cookies en `docente.jar` (si el nombre
lleva tildes, el cuerpo va en un archivo UTF-8 con `--data-binary @archivo`):

```
curl -b docente.jar -H 'Content-Type: application/json' -d '{"name":"Historia I"}' \
  http://localhost:8080/api/v1/courses/course-bases
curl -b docente.jar -H 'Content-Type: application/json' -d '{"name":" historia_i "}' \
  http://localhost:8080/api/v1/courses/course-bases
```

Los tests que la recorren son `MateriasIT` y `NameKeysTest`: desde `backend/`,
`./mvnw verify -Dmodulo=courses`.

## Qué prueba que funciona

- La primera responde 201 con `active: true`; la segunda, 409 `name-taken` con `field: name`
  (mismo nombre sin tildes, mayúsculas, espacios ni guiones).
- Desactivar una materia con alguna cohorte sin dar de baja (borrador, activa o archivada) responde
  409; sin cohortes, o con todas dadas de baja, 200, y ya no se puede crear una cohorte con ella
  (404).
- Un nombre de 200 caracteres en hangul (o 50 en el nombre corto) responde 201: la clave de
  comparación puede ser hasta tres veces más larga que el nombre, y su columna es `text`.
- El alumno recibe 403 en todos.

## Cuidados

- El nombre (hasta 200) y el nombre corto (hasta 50) no se repiten entre las materias activas de
  la organización; "Inglés I", "ingles-i" e "INGLES_I" son el mismo. Otra organización puede usar
  el mismo nombre.
- Otra organización recibe 404 por id, no 403.
- Una cohorte en borrador no se activa si su materia está desactivada (409).
