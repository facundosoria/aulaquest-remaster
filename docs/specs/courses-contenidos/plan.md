# Plan: secciones, enlaces y archivos

**Primera entrega aprobada el 2026-12-24; la segunda, propuesta.** Rutas abreviadas como en `spec.md`.

## Enfoque

- **Primera entrega: todo en `courses`**, dos tablas y sin piezas nuevas.
- **Segunda: `platform.spi.files.FileStore`**, la única pieza que toca el disco. No sabe de cursos ni permisos.
- **Los archivos no se modifican nunca.** El nombre en disco es un UUID que elige la aplicación,
  `<2 primeras letras>/<uuid>`; el nombre original es solo un dato de la base. Reemplazar es subir otro.
- **Subir:**
  1. permiso, cohorte y cupo, sin bloquear, para rechazar temprano;
  2. fuera de toda transacción: al temporal, contando bytes y calculando SHA-256; mirar el tipo; `fsync` y mover;
  3. transacción corta: cohorte bloqueada, cupo otra vez, y la fila. Si falla, se borra el archivo.
- **El tipo se decide con una lista de lo permitido:** los primeros bytes en PDF e imágenes; en Office, el ZIP se abre
  con un lector que limita entradas y tamaño, tiene que traer su parte principal y ninguna de macros; en texto, UTF-8
  (o Windows-1252) sin nulos ni controles. Un solo punto, `FileTypes`. El tipo que declara el navegador no se usa.
- **Bajar pasa por la aplicación**, que mira la sesión y la inscripción cada vez. La consulta termina antes de mandar
  el primer byte, así no hay una conexión a la base tomada mientras un alumno baja lento.
- **Tope de transferencias a la vez** (10 bajadas y 4 subidas): Tomcat atiende 40 pedidos (`application.yml`), y una
  comisión bajando el mismo apunte no puede dejar sin lugar a los demás. Son de toda la instalación: por eso además hay
  un tope de 2 por persona, y cada bajada se corta a los 10 minutos (se mira entre bloque y bloque).
- **Borrar en dos pasos.** La fila del contenido se va ya y, **en la misma transacción**, se anota el archivo en
  `courses_deleted_file` con la hora. También al borrar una sección, uno por archivo. Una tarea nocturna borra del disco:
  - lo anotado hace más de 7 días, y después saca la anotación. Si se corta en el medio, un archivo que ya no está no es
    un error: la noche siguiente saca la anotación;
  - lo que ningún módulo usa ni tiene anotado (lo que dejó un corte al subir), si la fecha del archivo tiene más de 7
    días.

  La carpeta es una sola para toda la instalación, así que la tarea junta las respuestas de **todas las organizaciones**,
  una por una, antes de borrar nada: preguntando en una sola, los archivos de las demás parecerían sin uso. Si una falla,
  no borra nada.

  Esos 7 días hacen que una copia de la base de ayer encuentre sus archivos. La fecha del archivo no sirve para lo
  borrado: es la de subida, y un apunte de marzo se iría la misma noche.

## Contratos

### API (`/api/v1/courses`)

| Endpoint | Acceso | Sale |
|---|---|---|
| `GET /cohorts/{id}/sections` | `courses.contents.read` + ver la cohorte | secciones con sus contenidos |
| `POST /cohorts/{id}/sections`; `PUT`, `DELETE /sections/{id}` | `courses.contents.write` + editar la cohorte | 201; 200; 204 |
| `PUT /cohorts/{id}/sections/order`; `PUT /sections/{id}/contents/order` | igual | 200 |
| `POST /sections/{id}/links`; `PUT`, `DELETE /contents/{id}` | igual | 201; 200; 204 |
| `POST /sections/{id}/files?name=&title=` | igual | cuerpo `application/octet-stream` → 201; 400; 409; 413; 503 |
| `GET /contents/{id}/file` | leer | los bytes |
| `GET /cohorts/{id}/storage` | escribir | `{usedBytes, maxBytes}` |

- Los `PUT` de datos llevan `version`: si cambió, 409.
- Encabezados al bajar: `Content-Disposition: attachment` con el nombre codificado, `X-Content-Type-Options: nosniff`,
  `Content-Security-Policy: sandbox; default-src 'none'`, `Cache-Control: private, no-store`.
- Problemas nuevos: `file-type-not-allowed` (400), `storage-quota-exceeded` (409), `files-unavailable` y `files-busy`
  (503).

### Datos (`db/migration/courses`, con fecha posterior a la última de `develop` al juntar; hoy `V202612240100`)

- `courses_section`: `id`, `version`, `organization_id`, `cohort_id`, `title varchar(200)`, `description varchar(2000)`,
  `position`, `visible`, autoría y fechas.
- `courses_content`: `id`, `version`, `organization_id`, `cohort_id`, `section_id`, `kind` (`LINK`, `FILE`), `title`,
  `description`, `position`, `url varchar(2048)`, `file_id`, `file_name varchar(255)`, `media_type varchar(100)`,
  `size_bytes`, `sha256 char(64)`, autoría y fechas. `CHECK`: un enlace tiene solo `url`; un archivo, solo lo suyo. Las
  columnas y el `CHECK` de archivos llegan con la segunda entrega.
- `courses_deleted_file` (segunda entrega): `file_id` (clave), `organization_id`, `cohort_id`, `deleted_at`; índice por
  `deleted_at`.

### `spi`

- `platform.spi.files.FileStore`: `store(InputStream, maxBytes, check)` → `StoredFile{id, size, sha256}`; `open(id)`;
  `delete(id)`; `available()`.
- `platform.spi.files.FileReferences`: puerto que implementa cada módulo que guarda archivos. `usedOrDeleted(ids)` dice, de
  cada id que conoce, si lo usa o cuándo lo borró; `deletedBefore(instant)` da lo que ya se puede borrar; `forget(ids)`
  saca la anotación. Cada respuesta es de la organización puesta en el hilo. La limpieza borra solo lo que **ninguno** usa
  en **ninguna** organización; si uno falla, no borra nada.

### Configuración

`AULAQUEST_FILES_DIR` (vacía: archivos apagados). Al arrancar comprueba que se puede escribir y no está vacía si la base
tiene archivos; si no, avisa en el log y apaga la limpieza, para no confundir un disco sin montar con archivos borrados.

### `platform`

`BodyLimitFilter` suma la ruta de subida con 20 MB, y `max-swallow-size` pasa a 21 MB. `multipart` sigue apagado.

## Copias de seguridad

1. Primero la base, después la carpeta. Un archivo se escribe antes que su fila: al revés, podría faltar.
2. La copia de la carpeta es incremental y no borra enseguida lo que ya no está.
3. Van cifradas a otro lugar. Una copia en el mismo disco no cuenta.
4. Una vez por cuatrimestre se prueba restaurar (criterio 18).

El programa y el destino los elige quien administra el servidor (pregunta 1). El repositorio lleva los pasos, no claves
ni direcciones.

## Con qué choca

- **`courses-padron-e-invitaciones`:** quien queda validado por la lista ve el material. Las dos suman permisos en
  `CoursesPermissions` y `CoursesPermissionGrants`: **T1 de esta va primero y su T2 después**, nunca en paralelo.
- **`challenges-notas`:** solo `PLAN.md` y el mapa. Orden sugerido entre las tres: `challenges-notas` T1, T10, T2 y T3 y la
  primera entrega de esta; después la lista del curso; al final `challenges-notas` T9 y los archivos.
- **`roadmap`:** el nodo con enlace sigue igual. Que apunte a una sección es otra spec (`docs/specs/roadmap/plan.md:365`).
- **`practical`:** `BodyLimitFilter` ya tiene una ruta suya de 5 MiB; se suma otra, no se cambia.
- **Perfil con foto, ayuda con manuales y chat con archivos** van a querer `FileStore`: por eso vive en `platform`.

## Cómo se verifica

| Criterios | Verificación |
|---|---|
| 1, 2, 4, 5, 6, 7 | `SeccionesIT`, `ContenidosIT` |
| 3 | `LinkRulesTest` |
| 8, 12, 14 | `ArchivosIT` |
| 9, 13 | `FileTypesTest`, `DiskFileStoreTest` |
| 10, 11, 17 | `ArchivosIT` (cupo con hilos) |
| 14 (los 7 días), 15 | `DiskFileStoreTest`, `LimpiezaDeArchivosIT`, con el reloj de prueba |
| 16 | `TransferenciasTest`, y a mano con la app levantada |
| 18 | A mano, con los pasos escritos |

## Riesgos

- **Perder el material** si nadie copia la carpeta. Por eso T5 a T8 no se habilitan en producción sin la copia probada.
- **Un archivo dañino.** Sin antivirus, un PDF o un Office sin macros puede atacar al programa que lo abre. Suben solo
  docentes, se baja y no se muestra. Un antivirus pide cerca de 1 GB de memoria: no entra en un servidor chico.
- **Disco lleno** tira también la base si comparten disco: por eso el 10 % libre. Mejor, un volumen aparte.
- **Borrar de más.** La limpieza es el único código que borra: prueba propia, 7 días de gracia y se frena ante la duda.
- **Derechos de autor y datos personales** en lo que se sube: responsabilidad del docente.
- En la configuración vieja (`course-props`, almacenamiento) parece haber una clave escrita. No se copió nada; conviene
  revisarla y darla de baja si sigue en uso.

## Decisiones

`PLAN.md` §11 n.º 644 a 656.
