# Material del curso

El docente ordena la materia de una cohorte en secciones que los alumnos ven cuando las hace visibles.
Cada sección lleva enlaces y archivos (`docs/specs/courses-contenidos`). Los archivos se suben y se bajan.

## Partes

- Listar, en orden: `GET /api/v1/courses/cohorts/{cohortId}/sections`; ver una: `GET …/courses/sections/{id}`.
- Crear (nace oculta y va al final): `POST …/cohorts/{cohortId}/sections` con `{title, description}`.
- Editar y mostrar u ocultar: `PUT …/sections/{id}` con `{title, description, visible, version}`, donde
  `version` es la que se leyó.
- Borrar: `DELETE …/sections/{id}`, que borra también sus enlaces.
- Agregar un enlace (va al final de la sección): `POST …/sections/{id}/links` con `{title, description, url}`.
- Editarlo: `PUT …/contents/{id}` con `{title, description, url, version}`; borrarlo: `DELETE …/contents/{id}`.
- Los enlaces y los archivos se leen con su sección, en `contents`; un archivo trae `fileName`, `mediaType` y `size`.
- Subir un archivo (va al final): `POST …/sections/{id}/files?name=&title=`, con los bytes como cuerpo
  `application/octet-stream`. Borrarlo, o borrar su sección, libera el cupo y anota cuándo (`courses_deleted_file`).
- Cuánto ocupa una cohorte: `GET …/cohorts/{id}/storage`, `{usedBytes, maxBytes}`.
- Bajar un archivo: `GET …/contents/{id}/file`, siempre como descarga. De un archivo se editan título y descripción.
- Ordenar: `PUT …/cohorts/{cohortId}/sections/order` y `PUT …/sections/{id}/contents/order` con `{ids}`, que
  nombra todo lo que hay, cada uno una vez (si no, 400). Lo que se mueve cambia de versión.

## Cómo se llega

En modo monolito, si el acceso venció justo al pedir el archivo de la vista previa, el front renueva la sesión y lo pide una vez más (`features/courses/data-access/content-preview.ts`).

Pantalla: el front en modo monolito muestra y edita las secciones, enlaces y archivos en `/courses/<id>/general`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Acción | Permiso | Quién |
|---|---|---|
| Ver las visibles y bajar sus archivos | `courses.contents.read` | El alumno validado |
| Ver también las ocultas | `courses.contents.read` | Quien tiene papel (también `PROFESSOR_READ_ONLY`) y el administrador |
| Crear, editar y borrar | `courses.contents.write` | Papel `GESTOR` o `PROFESSOR`; administrador en cualquiera |

Código: `backend/.../courses` (`SectionController`, `ContentController`, `SectionService`, `ContentService`,
`CourseSection`, `CourseContent`, `FileController`, `FileDownloadService`, `FileUploadService`, `ContentText`, `LinkRules`, `CohortAccess`).

## Cómo se prueba

```
curl -b docente.jar -H 'Content-Type: application/json' -d '{"title":"Unidad 1"}' \
  http://localhost:8080/api/v1/courses/cohorts/<id>/sections
curl -b alumno.jar http://localhost:8080/api/v1/courses/cohorts/<id>/sections
```

Los tests que las recorren son `SeccionesIT`, `ContenidosIT`, `OrdenarMaterialIT`, `BajarArchivoIT`, `ArchivosIT`, `LimpiezaDeArchivosIT`, `TransferenciasArchivosIT`, `FileCleanupTest` y `LinkRulesTest`: desde `backend/`, `./mvnw verify -Dmodulo=courses`. Con la app levantada, `cd e2e && npx playwright test tests/material.spec.ts tests/material-del-curso.spec.ts`.

## Qué prueba que funciona

- Crear responde 201 con `visible: false` y `version: 0`; el alumno no la ve en la lista y por su
  dirección recibe 404.
- Editar con `visible: true` y la versión leída responde 200 y el alumno la ve; repetir con la
  versión vieja, 409.

## Cuidados

- A las 3:30 la limpieza (`FileCleanup`) borra del disco lo borrado hace más de 7 días y lo que nadie usa. Ante una
  duda no borra nada y lo dice en el log. Si hay más archivos que la base no conoce que el 1 % de los que conoce (hasta
  20, al menos 1), no borra ninguno de esos: hay que mirar la carpeta a mano. No sigue subcarpetas que sean enlaces.
  **Un módulo nuevo que guarde archivos tiene que implementar `FileReferences`**, o se los borran. Borrar una sección, un
  contenido o dar de baja la cohorte anota sus archivos.
- Hasta 20 MB cada archivo (413) y 500 MB por cohorte (409 `storage-quota-exceeded`). El tipo se decide por el
  contenido (400 `file-type-not-allowed`). El nombre no lleva barras ni caracteres de control, y hasta 255.
- Los archivos necesitan `AULAQUEST_FILES_DIR` (`backend/README.md`): sin carpeta, o si el archivo falta en el disco, 503.
- Hay 10 bajadas a la vez y 2 por persona; la que sobra recibe 503 con `Retry-After`. A los 10 minutos se corta.
- Un enlace es `http` o `https` con servidor, hasta 2.048, sin usuario, clave ni espacios; hasta 100 por sección.
  Un servidor con letras fuera de ASCII o con guion bajo no se acepta.
- Título de hasta 200 y descripción de hasta 2.000, contados ya normalizados; solo caracteres visibles.
- Hasta 100 secciones por cohorte (409).
- Con la cohorte archivada se lee y no se cambia (409).
- Un pendiente, un retirado, uno de otra cohorte o quien daba la cohorte y hoy es alumno: 403. De otra
  organización: 404.
