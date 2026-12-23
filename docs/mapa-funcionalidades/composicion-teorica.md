# Composición de un desafío teórico

El docente arma el contenido de un desafío teórico en borrador con preguntas del banco de la
cohorte: puntos, grupos que se sortean y si se mezcla el orden. Publicar el desafío la congela.

## Partes

- Componer: `PUT /api/v1/theoretical/challenges/{challengeId}/composition` con `{shuffleQuestions,
  entries: [{questionId, points, pool}], pools: [{key, drawCount}]}` (200). Se arma entera de una
  vez y usa la versión vigente de cada pregunta.
- Ver: `GET .../challenges/{challengeId}/composition`, con la versión, el enunciado y la clave de
  cada entrada, y `frozen`.
- Reglas (400): puntos de más de 0 a 100 con dos decimales; sin preguntas repetidas; hasta 100
  entradas y 20 grupos; cada pregunta del banco de la cohorte del desafío y sin borrar; un grupo
  tiene más preguntas que las que sortea y todas valen lo mismo; lo que recibe cada intento suma 100
  con un desvío de 0,005 por pregunta hasta 0,05.
- Solo en borrador; publicado, 409. Un desafío que no es teórico, 409.
- Para `challenges`: `TheoreticalContent` implementa `challenges.spi.ChallengeContent`
  (`notReadyReason` → `NO_COMPOSITION` u `OPEN_ANSWER_NOT_AVAILABLE`, `freeze`, `prepare`, `grade`).
- Una pregunta abierta se puede componer, pero el desafío no se publica (409) hasta que exista la
  corrección manual (`docs/specs/theoretical-correccion`, T4).

## Cómo se llega

Solo backend. Componer: docente con papel `GESTOR` o `PROFESSOR` en la cohorte
(`theoretical.compositions.write`). Ver: cualquier papel en la cohorte o el administrador
(`theoretical.compositions.read-all`). Alumno o sin papel: 403.

Código: `backend/.../theoretical` (`CompositionController`, `CompositionService`,
`TheoreticalContent`; reglas `CompositionRules` y `Draw`).

## Cómo se prueba

```
curl -b docente.jar -X PUT -H 'Content-Type: application/json' \
  -d '{"shuffleQuestions":false,"entries":[{"questionId":"<p1>","points":50},{"questionId":"<p2>","points":50}],"pools":[]}' \
  http://localhost:8080/api/v1/theoretical/challenges/<desafio>/composition
curl -b docente.jar -X POST http://localhost:8080/api/v1/challenges/challenges/<desafio>/publish
```

Tests: `ComposicionIT`, `AbiertasIT`, `CompositionRulesTest`, `DrawTest`, `CompositionTest`.

## Qué prueba que funciona

- Después de publicar, `GET .../composition` dice `frozen: true` y componer otra vez da 409.
- Editar una pregunta del banco después no cambia lo que ve un intento nuevo (sigue la versión 1).

## Cuidados

- El grupo se nombra con `key` en `pools` y con `pool` en cada entrada.
