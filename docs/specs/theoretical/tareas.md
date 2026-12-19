# Tareas: banco de preguntas, composición y corrección

Identificador para el gate: `theoretical/T<n>`. T1, T2 y T3 no dependen entre sí y pueden ir en
paralelo (tocan archivos distintos). De T4 en adelante van de a una: comparten
`theoretical/application` y `theoretical/api`. T5 espera además a `challenges/T3` (el `spi` y el
puerto), T6 a `challenges/T4` (abrir y entregar) y T7 a `challenges/T5`.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Formas, vista pública y reglas de composición

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/theoretical/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `theoretical` (T2 trabaja en `domain/grading`, T3 en el resto de
  `domain` y en `infrastructure`)
- **Qué hacer:** `QuestionShapes` (por tipo, la lista de lo permitido del `payload`, de la clave y
  de la respuesta, con todos los límites de `spec.md`; el enunciado recortado y contado en
  caracteres; los JSON medidos serializados); `PublicView` (la proyección pública, campo por campo,
  con el orden del intento para emparejar y ordenar; no recibe la clave); `CompositionRules` (suma
  100 con el desvío, grupos con más preguntas que N y mismos puntos, sin repetidas, topes de 100
  entradas y 20 grupos); `Draw` (sorteo y orden con un `RandomGenerator` dado; en ordenar, nunca el
  orden correcto).
- **Listo cuando:** `QuestionShapesTest`, `PublicViewTest`, `CompositionRulesTest` y `DrawTest` en
  verde + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: enunciado de 10.000 sí (también en hangul) y
  10.001 no; 2 y 20 opciones sí, 1 y 21 no; identificador de 40 sí, 41 y con `ñ` no; pesos que
  suman 99,95 sí y 99,9 no; `correct` dentro del `payload` no; respuesta de 5.000 sí y 5.001 no;
  `{"value": "true"}` en verdadero o falso no; 33,33 + 33,33 + 33,34 sí; un grupo de 2 que sortea 2
  no; `PublicView` de una pregunta con un campo inventado en el `payload` guardado no lo copia; con
  semilla fija, mil sorteos de ordenar nunca dan el orden correcto.

## T2 — Correctores

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/theoretical/domain/grading`, sus tests unitarios
- **No puede tocar:** el resto de `theoretical`
- **Qué hacer:** la interfaz `Corrector` (fracción de -1 a 1, nunca lanza, sin respuesta o mal
  formada da 0) y un corrector por tipo con las reglas de la tabla de `spec.md`; `Grade` (lo obtenido
  por pregunta con `HALF_UP` a dos decimales y la nota sobre lo posible, entre 0 y 100).
- **Listo cuando:** un test por corrector y `GradeTest` en verde + gate en verde.
- **Evidencia:** nombres de los tests; los casos del criterio 16 uno por uno y la suma 45; todo mal
  con penalidad da 0; `Zanahória ` acepta `zanahoria`; con tolerancia a errores, una letra de
  diferencia en una palabra de 5 sí y en una de 4 no; numérica justo en la tolerancia sí y un
  millonésimo afuera no. Rotura a propósito: que la penalidad se aplique a una pregunta sin responder
  (falla el test del corrector).

## T3 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/theoretical/domain` (menos `domain/rules` y `domain/grading`),
  `theoretical/infrastructure`, `db/migration/theoretical`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `domain/grading` (T2), `api`, `application`, `spi`
- **Qué hacer:** la migración con las siete tablas del plan, sus `CHECK` y únicos; las entities
  (`Question`, `QuestionVersion` inmutable, `Composition` con sus grupos y entradas,
  `AttemptQuestion`, `Answer`), todas con `@TenantId`; `Question` sabe crear su versión siguiente y
  borrarse; `Composition` no cambia congelada; los puertos en `domain/port`.
- **Listo cuando:** `QuestionTest` y `CompositionTest` en verde; la aplicación arranca sobre la base
  vacía; las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; las tablas en la base local; rotura a propósito: dejar que
  una composición congelada cambie (falla `CompositionTest`).

## T4 — Banco

- **Depende de:** T1, T3
- **Puede tocar:** `backend/**/theoretical/**` (menos `domain/rules` y `domain/grading`), tests de
  `theoretical`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `TheoreticalAccess` (permiso más papel, una sola clase); `TheoreticalPermissions` y
  su `PermissionGrants`; los endpoints del banco del plan; todo lo que entra pasa por
  `QuestionShapes`; cohorte archivada, 409.
- **Listo cuando:** criterios 1 a 4 + la parte del banco del 20 + gate en verde.
- **Evidencia:** resultado de `BancoIT` y `TheoreticalAccessTest` (la tabla "Quién puede qué" con
  los permisos reales de cada rol); con `curl` contra la app levantada en `local`: el docente de
  `demo` carga una pregunta de cada tipo (201), la edita (versión 2), el administrador recibe 403 en
  el banco.

## T5 — Composición y el enchufe con `challenges`

- **Depende de:** T4, `challenges/T3`
- **Puede tocar:** `backend/**/theoretical/**` (menos `domain/rules` y `domain/grading`), tests de
  `theoretical`
- **No puede tocar:** otros módulos (`challenges` se usa por su `spi`), `ProblemType`
- **Qué hacer:** los endpoints de composición del plan; la implementación de
  `challenges.spi.ChallengeContent` (`notReadyReason`, `freeze`, `prepare`; `grade` queda para T6);
  el `RandomGenerator` como bean de `theoretical/infrastructure`.
- **Listo cuando:** criterios 5 a 8 + la parte de composición del 20 + gate en verde.
- **Evidencia:** resultado de `ComposicionIT`; con `curl` contra `demo`: componer (200), publicar el
  desafío por la API de `challenges` (200), componer otra vez (409). Rotura a propósito: no congelar
  al publicar (falla el criterio 7).
- **Ojo:** en los tests, `challenges` registra un `ChallengeContent` de prueba `@Primary` que delega
  en el real para todo desafío que el test no programó (`docs/specs/challenges/plan.md`, "Entre
  módulos"). Los tests de esta spec no lo programan: pasan por la implementación de `theoretical`.
  Si un test de `theoretical` ve la nota del contenido de prueba, es que lo programó sin querer.

## T6 — Preguntas del intento, respuestas, corrección y revisión

- **Depende de:** T2, T5, `challenges/T4`
- **Puede tocar:** `backend/**/theoretical/**` (menos `domain/rules` y `domain/grading`), tests de
  `theoretical`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `prepare` ya guarda las preguntas del intento (T5); acá, los endpoints de preguntas,
  respuestas y revisión del plan; `grade` del puerto con los correctores de T2; guardar una respuesta
  pide `AttemptLocks.lockOpen` antes de escribir; el `package-info` de `application` con ese orden.
- **Listo cuando:** criterios 9 a 19 + gate en verde.
- **Evidencia:** resultado de `PreguntasDelIntentoIT`, `RespuestasIT`, `RespuestasConcurrentesIT`,
  `CorreccionIT` y `RevisionIT`; el cuerpo crudo de las preguntas de un intento (sin clave) y el de
  la revisión aprobada (con clave); la salida de la carrera. Roturas a propósito: devolver la versión
  entera en vez de `PublicView` (falla el criterio 9), guardar sin pedir el bloqueo del intento
  (falla el criterio 15).

## T7 — Aislamiento, mapa, punta a punta y cierre

- **Depende de:** T6, `challenges/T5`
- **Puede tocar:** `backend/**/theoretical/**` (menos `domain/rules` y `domain/grading`), tests de
  `theoretical`, `docs/mapa-funcionalidades`, `e2e/tests/desafio-teorico.spec.ts` (nuevo)
- **No puede tocar:** otros módulos, otros archivos de `e2e`
- **Qué hacer:** `AislamientoTeoricoIT` completo; las entradas del mapa (`banco-teorico.md`,
  `composicion-teorica.md`, `responder-desafio-teorico.md`) y sus filas en el `README`; la prueba de
  punta a punta del criterio 21, por la API (`request`) con las sesiones guardadas por rol, como
  `e2e/tests/sesion.spec.ts`. Crea su propia materia, cohorte e inscripción con nombres únicos, así
  se puede correr muchas veces sobre la misma base.
- **Listo cuando:** criterios 20 y 21 + gate en verde con el backend completo + `npx playwright test`
  en verde con la app levantada.
- **Evidencia:** resultado de `AislamientoTeoricoIT`; salida de `npx playwright test` con el flujo
  nuevo; tiempo del gate.
