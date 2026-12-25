# Camino de la cohorte

El docente arma el camino de una cohorte: secciones ordenadas, cada una con nodos de contenido o de desafío, y reglas
que dicen qué hay que aprobar o completar, o cuánta XP hace falta, para abrir cada sección y cada nodo.

## Partes

- Ver el camino con sus reglas: `GET /api/v1/roadmap/cohorts/{cohortId}/roadmap`. Sin camino, uno vacío.
- Secciones: crear `POST /api/v1/roadmap/cohorts/{cohortId}/roadmap/sections`, reemplazar
  `PUT /api/v1/roadmap/sections/{sectionId}`, borrar `DELETE /api/v1/roadmap/sections/{sectionId}`. El camino se crea
  con la primera sección.
- Nodos: crear `POST /api/v1/roadmap/sections/{sectionId}/nodes`, reemplazar o mover de sección
  `PUT /api/v1/roadmap/nodes/{nodeId}` y borrar `DELETE /api/v1/roadmap/nodes/{nodeId}`.
  - Un nodo de desafío lleva `"type": "CHALLENGE"`, `challengeId` (un desafío de la misma cohorte, no archivado y en
    un solo nodo) y `livesPolicy` (`STANDARD` o `RECOVERY`).
  - Uno de contenido lleva `"type": "CONTENT"`, título, descripción y enlace `https://`.
- Reglas (`rule`): un grupo `{op: AND|OR, minXp?, operands: [{node: id} | {section: id} | grupo]}`.
  - Un campo de más, un tipo equivocado o una clave repetida en un mismo objeto es 400 `validation-error`.
  - Una regla no se guarda si cierra un ciclo: 409 `rule-cycle`.
  - Un nodo o una sección que nombra una regla no se borra: 409 `referenced-by-rule`, con quién la nombra.
  - Una sección con nodos tampoco se borra: 409 `section-not-empty`.
- Apertura (`availableFrom`) por sección y por nodo.
- Topes, todos 400 `validation-error` (`RoadmapLimits`):
  - nombres de 3 a 80 caracteres, títulos de 2 a 80;
  - descripción y enlace de hasta 2.000;
  - hasta 50 secciones y 500 nodos;
  - XP mínima de una regla de 1 a 10.000.000.

## Cómo se llega

Pantalla: el front en modo monolito tiene el editor del camino del docente y el camino del alumno (`features/challenges/monolith`), con sus rutas en `monolith-challenges.routes.ts`.

Solo backend.
- Ver: `roadmap.roadmaps.read`, que tienen el docente con papel en la cohorte, el gestor y el administrador.
- Armar: `roadmap.roadmaps.write`, que tienen el docente con papel de escritura, el gestor y el administrador.
- El gestor y el administrador llegan a cualquier cohorte de la organización (`roadmap.roadmaps.manage-all`).
- Lo de otra organización es 404 en la ruta y 400 en el cuerpo.

Código: `backend/.../roadmap` (`RoadmapController`, `RoadmapStructureService`, `RoadmapAccess`; reglas `Rule`,
`RuleParser`, `DependencyGraph`, `RoadmapLimits`; el `rule` del pedido se lee con `RuleJson`).

## Cómo se prueba

```
curl -b docente.jar -H 'Content-Type: application/json' -d '{"name":"Unidad 1","position":0}' \
  http://localhost:8080/api/v1/roadmap/cohorts/<cohorte>/roadmap/sections
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"type":"CHALLENGE","challengeId":"<desafio>","title":"Nodo A","position":0}' \
  http://localhost:8080/api/v1/roadmap/sections/<seccion>/nodes
curl -b docente.jar http://localhost:8080/api/v1/roadmap/cohorts/<cohorte>/roadmap
```

Tests: `EstructuraRoadmapIT`, `CiclosConcurrentesIT`, `AislamientoRoadmapIT`, y los unitarios de
`roadmap/domain/rules`.

## Qué prueba que funciona

- El `GET` devuelve las secciones y los nodos en orden de posición, con sus reglas. Cada nodo de desafío trae el
  título, el estado y el vencimiento de su desafío.
- Una regla de A que pide B, cuando B ya pide A, da 409 `rule-cycle`, y lo guardado no cambia.
- Dos cambios a la vez que juntos cierran un ciclo: uno da 200 y el otro 409. El camino se bloquea por fila.

## Cuidados

- Un desafío archivado sigue en su nodo, y su hoja en una regla se da por cumplida.
- Una hoja no puede apuntar a un nodo de contenido, a uno de recuperación ni a algo de otro camino.
- Pendiente del dueño (`docs/specs/roadmap/spec.md`, "Pendientes del dueño"): una hoja **sí** puede apuntar a un nodo
  cuyo desafío es optativo, un nodo de recuperación puede tener regla propia y un camino puede no tener ningún nodo
  de recuperación. En el viejo, las tres cosas se rechazaban.
- El grafo vive en Postgres (`roadmap_section`, `roadmap_node`): no hay Neo4j.
