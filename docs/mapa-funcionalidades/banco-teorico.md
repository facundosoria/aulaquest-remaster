# Banco de preguntas teóricas

Los docentes de una cohorte cargan, editan y borran preguntas de siete tipos, con la clave aparte de
lo que ve el alumno; cada edición es una versión nueva.

## Partes

- Listar: `GET /api/v1/theoretical/cohorts/{cohortId}/questions` (página; las borradas no salen).
- Cargar: `POST .../cohorts/{cohortId}/questions` con `{type, statement, payload, answerKey}` (201,
  versión 1). Tipos: `MULTIPLE_CHOICE`, `TRUE_FALSE`, `SHORT_ANSWER`, `NUMERIC`, `MATCHING`,
  `ORDERING`, `OPEN_ANSWER`.
- Ver: `GET /api/v1/theoretical/questions/{id}`, con la clave. Editar: `PUT` (versión siguiente; el
  tipo no cambia; las anteriores no cambian). Borrar: `DELETE` (204, lógico: las composiciones que
  ya la usan siguen con su versión).
- `payload` y `answerKey` pasan por la lista de lo permitido de cada tipo (`QuestionShapes`): un
  campo de más, 400.

| Tipo | `payload` | `answerKey` |
|---|---|---|
| Opción múltiple | `{options: [{id, text}], multiple}` | `{mode: SINGLE, correct}` o `{mode: WEIGHTED, weights: {id: peso}}`, `floor` optativo |
| Verdadero o falso | `{}` | `{value}`, `floor` optativo |
| Respuesta corta | `{}` | `{accepted: [...], typoTolerance}` |
| Numérica | `{unit}` optativo | `{value, tolerance}` |
| Emparejar | `{left: [{id, text}], right: [{id, text}]}` | `{pairs: {izquierda: derecha}}` |
| Ordenar | `{items: [{id, text}]}` | `{order: [ids]}` |
| Abierta | `{instructions}` optativo | `{rubric}` optativo (el alumno no la ve nunca) |

## Cómo se llega

Pantalla: el front en modo monolito lista, crea y edita preguntas en `/courses/<id>/question-bank`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permiso | Qué puede |
|---|---|---|
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte | `theoretical.questions.write` | Todo |
| Docente de solo lectura en la cohorte | `theoretical.questions.read` | Ver, con la clave |
| Sin papel, administrador, alumno | — | 403 |

Topes (400): enunciado de 1 a 10.000 caracteres; de 2 a 20 opciones, elementos o pares, de 1 a
1.000 caracteres; ids de 1 a 40 de `a-z0-9_-`, sin repetir; pesos de -100 a 100 con hasta cinco
decimales y los positivos sumando 100 ± 0,05; `floor` 0 o -100; de 1 a 20 respuestas aceptadas de
hasta 200; numérica con hasta seis decimales y tolerancia de 0 o más; `payload` y clave juntos hasta
262.144; consigna y rúbrica de la abierta, hasta 5.000 cada una. Cohorte archivada: 409.

Código: `backend/.../theoretical` (`QuestionController`, `QuestionService`, `TheoreticalGuard`,
`TheoreticalAccess`; reglas en `domain/rules`: `QuestionShapes`).

## Cómo se prueba

```
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"type":"TRUE_FALSE","statement":"¿El sol es una estrella?","payload":{},"answerKey":{"value":true}}' \
  http://localhost:8080/api/v1/theoretical/cohorts/<cohorte>/questions
```

Tests: `BancoIT`, `QuestionShapesTest`, `QuestionTest`, `TheoreticalAccessTest`
(`./mvnw verify -Drapido=theoretical`).

## Qué prueba que funciona

- La carga responde 201 con `versionNumber: 1` y la clave; editar da `versionNumber: 2` y en
  `theoretical_question_version` siguen las dos.

## Cuidados

- El administrador no ve el banco (como en el viejo); sí ve la composición de un desafío.
