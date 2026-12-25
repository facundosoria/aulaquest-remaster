# Courses-contenidos: secciones, enlaces y archivos del curso

**Estado: primera entrega (T1, T2, T9 y T3) aprobada por el dueño el 2026-12-24.** De la segunda, archivos, el dueño
aprobó el 2026-12-24 guardarlos en el disco de la instalación (pregunta 1); van T4 y T5. Función n.º 1 de las que faltan. Sigue a
`docs/specs/courses/spec.md` ("Fuera de alcance" n.º 1).

Rutas del sistema viejo: `course/` es `services/course/src/main/java/ar/edu/utn/frc/tup/p4/` y `course-props` es
`services/course/src/main/resources/application.properties`.

## Problema

El docente no tiene dónde poner el material de la materia. Lo único que existe es un nodo del camino con un texto
y un enlace. Tampoco hay, en todo el sistema nuevo, un lugar donde guardar un archivo.

## Qué hacía el viejo

**Secciones**

- Título de hasta 200, orden, visible u oculta (nacía oculta), y subsecciones de hasta cinco niveles
  (`course/entities/CourseSection.java:38`, `:150-153`; `course/services/CourseSectionService.java:57`, `:110`).
- El orden se mandaba entero, con todas las secciones (`course/services/CourseSectionService.java:357-383`). Borrar una
  borraba las de adentro (`:294-307`).
- El alumno veía las visibles, y además había restricciones por fecha o grupo (`:207-219`).
- El alumno marcaba la sección como completa y podía desmarcarla
  (`course/services/StudentSectionCompletionService.java:62-88`).

**Contenidos**

- Cinco tipos: archivo, página HTML interactiva, enlace, video externo y repositorio de GitHub
  (`course/entities/CourseContentType.java:4-20`). Descripción de hasta 2.000 y enlace de hasta 2.048
  (`course/entities/CourseContent.java:42-48`).
- El enlace: solo `http` o `https`, con dominio y sin usuario ni clave adentro
  (`course/services/content/ExternalUrl.java:43-53`). Uno de GitHub se rechazaba para obligar a usar el tipo
  repositorio (`course/services/content/CourseContentService.java:200-202`, `course-props:182`).

**Archivos**

- PDF, Word, Excel, PowerPoint (viejos y nuevos), CSV, texto, HTML, Markdown, PNG, JPEG y WEBP, hasta 20 MB
  (`course/services/content/FileKind.java:15-57`). El tipo lo decían **el navegador y la extensión**; nadie miraba el
  contenido (`course/services/content/ContentInput.java:58-70`).
- Iban a un almacenamiento propio compatible con S3, en el mismo servidor. El navegador subía directo con un enlace
  firmado de 5 minutos y después confirmaba; solo se comparaban tamaño y tipo declarado
  (`course/services/content/CourseContentService.java:55`, `:217-270`). Lo no confirmado se borraba a las 24 horas
  (`course/jobs/PendingFileCleanupJob.java`).
- Para bajar daba un enlace firmado de 30 minutos (`course/services/content/CourseContentService.java:58`, `:494-505`):
  **quien recibía ese enlace bajaba el archivo sin entrar**. Un HTML nunca se mostraba, solo se descargaba
  (`course/services/storage/ObjectStorageService.java:117-127`).
- Un archivo se podía reemplazar sin cambiar de contenido: el nuevo tomaba su lugar al confirmarse
  (`course/services/content/CourseContentService.java:232-253`, `:280-317`).
- No encontré ningún cupo por cohorte en `course/services/content` ni `course/services/storage`.

**Quién**

- Escribía el docente o gestor con papel, o quien podía escribir en cualquier cohorte; archivada, solo lectura
  (`course/services/SectionAccessPolicy.java:78-90`). Leía el personal, y el alumno con la inscripción **validada**
  (`:109-128`).

## Dónde guardar los archivos

Un solo servidor y poco presupuesto. Hoy la aplicación necesita solo la base de datos.

| | Disco del servidor | Base de datos | Servicio S3 contratado | S3 propio, como el viejo |
|---|---|---|---|---|
| Costo | Nada | Nada, pero la base crece | Un abono, más la bajada de datos en algunos | Nada, pero un programa más (512 MB de memoria en el viejo, `platform/docker-compose.storage.yml`) |
| Algo más que mantener | Una carpeta | Nada | Cuenta, claves y su vencimiento | Versiones, claves y su propio respaldo |
| Copia de seguridad | Aparte de la base | Una sola | La hace el proveedor, si se configura | Aparte de la base |
| Si se rompe el servidor | Se recupera de la copia | Igual | Los archivos siguen | Se recupera de la copia |
| Quién puede bajar | Lo decide la aplicación | Igual | Enlaces firmados, o pasar por la aplicación | Igual |
| Punto débil | Hay que copiarla fuera del servidor | Cada copia de la base lleva todos los archivos y tarda más | Depende de otra empresa | Mismo disco, sin ganar nada |

**Recomendación: el disco del servidor**, en una carpeta que no sirve ningún servidor web, detrás de una pieza chica
del código (guardar, abrir, borrar). Si un día hacen falta dos servidores, se cambia esa pieza por S3 sin tocar el
resto. **Vale solo si la carpeta se copia todos los días fuera del servidor**: sin eso, si se rompe el disco se
pierde el material.

## Qué se quiere lograr

**Primera entrega: secciones y enlaces.** No necesita guardar archivos y ya sirve: el docente ordena la materia y
enlaza lo que tenga en otro lado.

- Secciones con título, texto, orden y visible u oculta. Nacen ocultas.
- Adentro, enlaces con título, descripción y orden.
- El alumno que cursa ve las visibles.

**Segunda entrega: archivos.** El docente sube un archivo a una sección y quien cursa lo baja.

| Regla | Valor |
|---|---|
| Tipos | PDF, DOCX, XLSX, PPTX, PNG, JPEG, WEBP, CSV, TXT y Markdown |
| Cómo se decide el tipo | Mirando el contenido, y tiene que coincidir con la extensión |
| Tamaño | Hasta 20 MB |
| Cupo | 500 MB por cohorte |
| Disco | Si queda libre menos del 10 % y menos de 5 GB, no se sube más; bajar sigue andando (`PLAN.md` §11 n.º 900) |
| Bajar | Siempre como descarga, con la sesión de quien cursa. No hay enlaces que anden sin entrar. Hasta 2 a la vez por persona y 10 minutos cada una |
| Borrar | Desaparece en el momento y queda anotado cuándo; el archivo se borra del disco 7 días después **de borrarlo**, no de subirlo |

**Cambia respecto del viejo:** no se aceptan HTML, ni los formatos viejos de Office, ni documentos con macros: son los
que pueden ejecutar algo en la máquina de quien los abre. SVG tampoco, como en el viejo.
Un archivo no se reemplaza: se sube otro y se borra el anterior.

## Fuera de alcance

1. Página HTML interactiva: ejecuta lo que escribió otro. Necesita otro dominio y su propia spec.
2. Repositorio de GitHub como contenido. Un enlace a GitHub se acepta como cualquiera.
3. Subsecciones. Una lista de secciones alcanza para empezar.
4. Restricciones por fecha o grupo: el camino ya abre y cierra cosas. Para una sección alcanza con visible u oculta.
5. Marcar una sección como completa: el avance lo lleva el camino.
6. Que el tutor de IA lea el material, copiar el material de otra cohorte y enlazar una sección desde el camino. Copiar
   es lo primero que conviene después: se usa cada cuatrimestre.
7. Ver el PDF dentro de la página, y videos subidos: un video va como enlace.
8. Antivirus. Ver "Riesgos" en `plan.md`.
9. Las pantallas.

## Criterios de aceptación

**Primera entrega**

1. El docente crea una sección: nace oculta y el alumno no la ve, ni en la lista ni por su dirección (404). La hace
   visible y aparece, con sus enlaces en orden.
2. Mandar el orden con una sección de menos, de más, repetida o de otra cohorte: 400 y no cambia nada.
3. Un enlace `javascript:`, `data:`, `file:`, sin dominio, con usuario o clave, o con espacios: 400. Uno `https` de
   2.048 caracteres entra; de 2.049, no.
4. Título de 200 y descripción de 2.000 caracteres hangul entran; con uno más, 400. La sección 101 y el contenido 101
   de una sección: 409.
5. Ve el material quien tiene papel, el administrador y el alumno validado. Un pendiente, un retirado o uno de otra
   cohorte, 403; de otra organización, 404. El docente de solo lectura lee y no escribe.
6. Con la cohorte archivada se lee y no se cambia nada (409).
7. Dos docentes que editan lo mismo: el segundo recibe 409 y no pisa al primero.

**Segunda entrega**

8. El docente sube un PDF y un alumno que cursa lo baja idéntico, con su nombre (también con tildes), como descarga y
   con encabezados que impiden abrirlo como página.
9. Un HTML llamado `apunte.pdf`, un SVG llamado `foto.png`, un ZIP cualquiera llamado `guia.docx`, un DOCX con macros
   y un texto con bytes nulos: 400 y no queda nada en el disco.
10. 20 MB justos entran; un byte más, 413 sin leer el resto. Vacío, 400.
11. Con 495 MB usados, uno de 10 es 409. Dos subidas a la vez no pasan el cupo.
12. El que no cursa, el retirado y quien no entró no bajan nada, aunque tengan la dirección; una sección que se oculta
    deja de servir sus archivos.
13. Un nombre con `../`, una barra, un salto de línea o comillas no escribe fuera de la carpeta ni rompe la respuesta.
14. Borrar: 404 enseguida y se libera el cupo. Un archivo **subido hace 60 días** y borrado hoy sigue en el disco a los 6
    días de borrado y no está a los 8. Borrar la sección hace lo mismo con sus archivos.
15. Si la aplicación se corta mientras sube, no aparece un contenido a medias, y lo que quedó en el disco se borra a los 7
    días de su fecha. Si se corta mientras limpia, la noche siguiente termina. La limpieza mira **todas** las
    organizaciones: con archivos en uso en dos, no borra ninguno, y lo borrado hace 8 días en cada una se va de las dos.
16. Con diez bajadas lentas a la vez (cinco personas, dos cada una), la número once recibe 503 con `Retry-After`, y pedir
    las secciones de otra cohorte contesta 200 en menos de un segundo. La tercera de una misma persona es 503 aunque
    haya lugar, y una que pasa los 10 minutos se corta y libera el suyo.
17. Sin la carpeta configurada la aplicación arranca, las secciones y enlaces andan, y subir es 503.
18. Restaurar en una carpeta vacía la copia de la base y la de los archivos deja todo bajable. Se prueba a mano y se
    escriben los pasos.

## Dudas abiertas (para el dueño)

Ninguna frena la primera entrega: las tres primeras son de archivos, y la 4 se puede sumar después.

1. **Decidido el 2026-12-24: en el disco de la instalación** (§11 n.º 645). Falta dónde va la copia diaria.
   **¿Dónde se guardan?** Recomiendo el disco del servidor, con copia diaria a otro lugar. ¿A dónde puede ir esa
   copia, y quién la configura?
2. **¿Cuánto disco hay?** Recomiendo 500 MB por cohorte: veinte cohortes son hasta 10 GB. Con menos disco, bajarlo.
3. **¿Quedan afuera el HTML interactivo y los `.doc`, `.xls` y `.ppt` viejos?** Recomiendo que sí. Si la cátedra usaba
   HTML interactivo, va en una spec aparte.
4. **¿Hace falta "marcar como completa"?** Recomiendo que no: el avance ya lo muestra el camino.
