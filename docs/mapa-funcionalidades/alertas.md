# Alertas de la cohorte

Avisar cuando un indicador de una cohorte (tasa de fallos, días sin actividad, alumnos en riesgo
alto, abandono) sale del rango que fijó el administrador.

## Partes

- Umbrales (`/api/v1/reporting/alert-thresholds`): listar (`GET`), crear (`POST`, 201), ver
  (`GET /{id}`), cambiar (`PUT /{id}`) y borrar (`DELETE /{id}`, 204, borrado lógico). Cuerpo:
  `{indicator, cohortId, minValue, maxValue, enabled, durationMinutes}`.
  - `indicator`: `FAILURE_RATE`, `INACTIVITY_DAYS`, `HIGH_RISK_STUDENTS_RATE`, `DROPOUT_RATE`.
  - `cohortId` en `null`: todas las cohortes activas de la organización.
  - Al cambiar, el indicador y la cohorte no se cambian (si vienen, tienen que ser los mismos);
    `cohortId` en `null` es "no vino", no "todas" (un umbral de una cohorte sigue siéndolo). El
    mínimo y el máximo se reemplazan; la duración y `enabled` que no vienen (o en `null`) quedan
    como estaban, como en el sistema viejo. Para sacarle la duración a un umbral, se borra y se
    crea otro (`PLAN.md` §11 n.º 70 y 81).
  - `durationMinutes` en minutos enteros: `15.5` responde 400 (n.º 84).
- Alertas (`/api/v1/reporting/alerts`): listar con `?status=ACTIVE|RESOLVED&cohortId=&page=&size=`
  (la más nueva primero), evaluar ya (`POST /evaluate`, devuelve las que abrió, actualizó o
  cerró) y cerrar a mano (`POST /{id}/resolve`).
- Evaluación programada: `AlertEvaluationJob`, cada 15 minutos, para cada organización activa
  (`identity.spi.OrganizationDirectory`).

## Cómo se llega

Pantalla (modo monolito): La pantalla de alertas (`/admin/alerts`), para el docente y el administrador.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Acción | Permiso | Quién |
|---|---|---|
| Ver alertas | `reporting.alerts.read` | Administrador (todas); docente (las de sus cohortes). Sin `cohortId` se ve lo mismo que pidiendo cada cohorte: la regla es la del panel (`CohortReportAccess`, n.º 85) |
| Umbrales, evaluar, cerrar a mano | `reporting.alerts.manage` | Administrador |
| Nada de alertas | — | Gestor y alumno: 403 |

Código: `backend/.../reporting` (`ThresholdController`, `AlertController`, `ThresholdService`,
`AlertService`, `AlertEvaluator`, `AlertEvaluationJob`; las reglas en `domain/alert`:
`ThresholdSettings`, `ThresholdEvaluation`).

## Cómo se prueba

Como `admin@demo.test` (cookies en `admin.jar`), con una cohorte activa que tenga un alumno
inscripto hace más de 10 días (sin actividad sale en rojo):

```
curl -b admin.jar -H 'Content-Type: application/json' \
  -d '{"indicator":"HIGH_RISK_STUDENTS_RATE","cohortId":"<cohorte>","maxValue":0}' \
  http://localhost:8080/api/v1/reporting/alert-thresholds
curl -b admin.jar -X POST http://localhost:8080/api/v1/reporting/alerts/evaluate
curl -b admin.jar 'http://localhost:8080/api/v1/reporting/alerts?status=ACTIVE'
curl -b admin.jar -X POST http://localhost:8080/api/v1/reporting/alerts/<alerta>/resolve
```

En local, para que el alumno quede inactivo sin esperar 10 días, se puede correr su inscripción
hacia atrás en la base: `docker exec aulaquest-postgres psql -U aulaquest -d aulaquest_local`.

Los tests que la recorren son `AlertasIT`, `ThresholdTest` y `ThresholdEvaluationTest`: desde
`backend/`, `./mvnw verify -Dmodulo=reporting`.

## Qué prueba que funciona

- Evaluar con un alumno rojo de uno responde la alerta abierta: `status: ACTIVE`,
  `currentValue: 100.00` y el detalle con el valor y el rango. Evaluar otra vez no abre otra:
  actualiza la misma.
- Cerrarla a mano responde `RESOLVED` con `resolvedAt`; cerrarla otra vez, lo mismo sin cambios.
  Si el indicador sigue fuera de rango, la próxima evaluación abre una nueva.
- Con `durationMinutes: 30`, la primera evaluación no abre nada; abre la que pasa 29 minutos o
  más después (un minuto de tolerancia).
- Un segundo umbral del mismo indicador para la misma cohorte (o para todas) responde 409.
- `durationMinutes: 15.5` responde 400 ("La duración va en minutos enteros."). Un `PUT` con
  `{"maxValue":60,"enabled":false}` responde el umbral apagado, con su cohorte y su duración de
  antes.

## Cuidados

- Una cohorte sin alumnos no se evalúa. Un umbral apagado o borrado tampoco, y apagarlo o borrarlo
  cierra sus alertas abiertas.
- El umbral de una cohorte se evalúa también si está archivada; el de todas, solo con las activas
  (`PLAN.md` §11 n.º 71).
- Cambiar el umbral reinicia la cuenta de la duración. Cerrar una alerta a mano también: si sigue
  fuera de rango, la próxima evaluación vuelve a esperar la duración.
- La evaluación toma la hora y mide con el umbral bloqueado: si espera a otra evaluación o a un
  cambio del umbral, aplica lo que ve después (n.º 83).
- Límites con hasta dos decimales; duración de 15 en 15 minutos, hasta un año (`PLAN.md` §11
  n.º 68 y 69).
- `size` llega hasta 100.
