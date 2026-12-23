# Tareas: secciones, enlaces y archivos

**Propuesta, sin aprobar.** Identificador para el gate: `courses-contenidos/T<n>`. Cada tarea es un pull request de unas
400 líneas con sus tests.

**Primera entrega:** T1 → T2 → T3. **Segunda:** T4 (independiente) → T5 → T6 → T7 → T8; T6 espera además a T2.

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo. Cada
criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que ya existen. Los
archivos de prueba se arman en el test: no se sube material de nadie.

## T1 — Secciones

- **Depende de:** ninguna
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** medio
- **Qué hacer:** tabla, crear, editar, borrar, ordenar y listar; permisos `courses.contents.*`.
- **Listo cuando:** criterios 1, 2, 4, 5, 6 y 7 en lo de secciones + gate en verde.
- **Evidencia:** `SeccionesIT`; rotura: mostrar las ocultas al alumno.
- **Tamaño estimado:** 480 líneas.

## T2 — Enlaces

- **Depende de:** T1
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** medio, un enlace puede ser contenido activo
- **Qué hacer:** contenidos de tipo enlace, con la dirección leída con `URI` como en `RoadmapLimits`.
- **Listo cuando:** criterios 1, 3, 4 y 7 + gate en verde.
- **Evidencia:** `LinkRulesTest`, `ContenidosIT`; rotura: aceptar cualquier esquema.
- **Tamaño estimado:** 400 líneas.

## T3 — Recorrido de la primera entrega

- **Depende de:** T2
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** bajo
- **Qué hacer:** docente arma dos secciones, el alumno ve la visible y no la oculta.
- **Listo cuando:** pasa contra la app levantada + gate en verde.
- **Evidencia:** `e2e/tests/material-del-curso.spec.ts`.
- **Tamaño estimado:** 150 líneas.

## T4 — Reconocer el tipo de un archivo

- **Depende de:** ninguna
- **Puede tocar:** `platform/spi/files`, `platform/domain`, sus tests
- **No puede tocar:** el resto
- **Riesgo:** alto, regla de seguridad
- **Qué hacer:** `FileTypes`, con la lista de lo permitido.
- **Listo cuando:** criterio 9 y un ZIP que se infla sin límite + gate en verde.
- **Evidencia:** `FileTypesTest`; roturas: mirar solo la extensión, no buscar macros.
- **Tamaño estimado:** 350 líneas.

## T5 — Guardar en el disco

- **Depende de:** T4 y el sí del dueño a la pregunta 1
- **Puede tocar:** `platform` (`spi/files`, `infrastructure/files`), configuración, `backend/README.md`, sus tests
- **No puede tocar:** `platform/infrastructure/security`, otros módulos
- **Riesgo:** alto
- **Qué hacer:** `FileStore` en disco, espacio libre, tope de transferencias.
- **Listo cuando:** criterios 13, 15, 16 y 17 en lo que es de `platform` + gate en verde.
- **Evidencia:** `DiskFileStoreTest`, `TransferenciasTest`; roturas: usar el nombre del usuario en la ruta, no borrar el
  temporal.
- **Tamaño estimado:** 420 líneas.

## T6 — Subir y bajar

- **Depende de:** T2, T5
- **Puede tocar:** `courses`, su migración, `BodyLimitFilter` (solo sumar la ruta), `max-swallow-size`, sus tests, mapa
- **No puede tocar:** el resto de `platform/infrastructure/security`
- **Riesgo:** alto, archivos y quién los ve; lectura completa
- **Qué hacer:** los endpoints de archivo y el cupo.
- **Listo cuando:** criterios 8 a 13 y 17 + probado con la app levantada + gate en verde.
- **Evidencia:** `ArchivosIT`; roturas: no mirar la inscripción al bajar, contar el cupo sin bloquear.
- **Tamaño estimado:** 550 líneas. Si pasa, bajar va en otro pull request, antes de habilitar subir.

## T7 — Borrar y limpiar

- **Depende de:** T6
- **Puede tocar:** `platform` (la limpieza), `courses` (`FileReferences`), sus tests
- **No puede tocar:** los endpoints
- **Riesgo:** alto, borra archivos
- **Qué hacer:** la tarea nocturna como en `plan.md`.
- **Listo cuando:** criterios 14 y 15, y que con una carpeta vacía o un módulo que falla no borra nada + gate en verde.
- **Evidencia:** `LimpiezaDeArchivosIT`; roturas: sin los 7 días de gracia, seguir si un módulo falla.
- **Tamaño estimado:** 330 líneas.

## T8 — Copia, restauración y recorrido

- **Depende de:** T7
- **Puede tocar:** `backend/README.md`, `e2e`, mapa
- **No puede tocar:** `backend/src`
- **Riesgo:** medio
- **Qué hacer:** los pasos de copia y restauración, probados, y el recorrido de subir y bajar.
- **Listo cuando:** criterio 18 + gate en verde.
- **Evidencia:** la restauración hecha, con lo que se vio; `e2e/tests/material-del-curso.spec.ts`.
- **Tamaño estimado:** 200 líneas.
