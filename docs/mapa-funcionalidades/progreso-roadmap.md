# Progreso del alumno en el camino

El alumno ve su camino con el estado de cada sección y cada nodo, lo que le falta para abrir lo cerrado, su XP y su
nivel. El docente ve lo mismo de cada alumno. Abrir un desafío del camino respeta esas reglas.

## Partes

- Su camino: `GET /api/v1/roadmap/cohorts/{cohortId}/roadmap/me`. Devuelve:
  - `xp`: `{challenges, credited, total}`;
  - `level`: `{level, xpRequired, nextLevelXp, xpToNextLevel, maxLevel}`, con la curva de `PAR-09`;
  - `sections`, cada una con su estado y sus `nodes`, cada uno con su estado y `missing`.
- El de un alumno: `GET /api/v1/roadmap/cohorts/{cohortId}/roadmap/students/{studentId}`.
- Estado de una sección: `OPEN`, `NOT_YET_OPEN` o `LOCKED`.
- Estado de un nodo, en este orden de precedencia: `PASSED`, `UNAVAILABLE`, `CLOSED`, `NOT_YET_OPEN`, `LOCKED`,
  `AVAILABLE`.
- `missing` es `{nodes, sections, xp, reason}`, con `reason` `RULE_NOT_MET` o `LIVES_AVAILABLE`.
- Abrir un intento nuevo de un desafío que está en el camino (`POST /api/v1/challenges/challenges/{id}/attempts`)
  pregunta al camino (`challenges.spi.AttemptOpeningCondition`). Si no se puede, da 409 `challenge-locked` con
  `reason`: `NOT_YET_OPEN`, `RULE_NOT_MET` o `LIVES_AVAILABLE`. Retomar el intento abierto no pregunta.
- XP que acreditan otros módulos: `roadmap.spi.XpCredits.credit`. Es idempotente por referencia: la misma referencia
  con otros datos es 409 `xp-credit-mismatch`. Suma al nivel y no a las reglas.
- Para otros módulos, `roadmap.spi.StudentProgress.of`: XP y nivel.

## Cómo se llega

Pantalla (modo monolito): El progreso del alumno, el panel docente y el inicio usan estas rutas.

Solo backend.
- El propio: el alumno validado (`roadmap.progress.self`).
- El de un alumno:
  - el docente con cualquier papel en la cohorte (`roadmap.progress.read`);
  - el administrador (`roadmap.progress.read-all`);
  - el gestor, el docente sin papel y otro alumno reciben 403.

Código: `backend/.../roadmap` (`ProgressService`, `ProgressReader`, `ProgressEvaluator`, `RoadmapOpeningCondition`,
`RoadmapSpiService`; reglas `RuleEvaluator`, `NodeState`, `LevelCurve`).

## Cómo se prueba

Con un camino de dos nodos, donde B pide A:

```
curl -b alumno.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<B>/attempts    # 409 RULE_NOT_MET
curl -b alumno.jar http://localhost:8080/api/v1/roadmap/cohorts/<cohorte>/roadmap/me         # B LOCKED, falta A
```

Después de aprobar A, el mismo `POST` da 201.

Tests: `ProgresoRoadmapIT`, `AperturaRoadmapIT`, `XpCreditsIT`, `AislamientoRoadmapIT` y `ProgressEvaluatorTest`. Con
la hora fija, `ProgressEvaluatorTest` cubre los criterios 11 a 14 y 17. `CondicionAperturaIT` (en `challenges`) cubre
el orden de la pregunta.

## Qué prueba que funciona

- B está `LOCKED` con `missing.nodes = [A]`. Después de aprobar A pasa a `AVAILABLE`, y la XP y el nivel suben.
- El 409 no deja intento ni vida reservada.
- La XP acreditada sube el nivel, pero no abre una regla de XP mínima.

## Cuidados

- Nada de esto se copia: se calcula en cada pedido con los resultados de `challenges`. Con 500 nodos, la mediana es
  de 34 ms (`PLAN.md` §12).
- Un nodo de contenido fuera de `AVAILABLE` no lleva descripción ni enlace.
- Una sección se completa aprobando sus desafíos obligatorios que no son de recuperación. Sin ninguno, está completa.
