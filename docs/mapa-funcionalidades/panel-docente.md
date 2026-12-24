# Panel del docente

Ver cómo va cada alumno de una cohorte: su actividad, su nivel de riesgo (verde, amarillo o rojo)
con los motivos, y cómo va la cohorte entera.

## Partes

- Panel de una cohorte: `GET /api/v1/reporting/cohorts/{cohortId}/panel`. Devuelve
  `{cohortId, cohortName, students: [...], riskDistribution: {GREEN, YELLOW, RED}, approvalRate}`.
  Cada alumno trae `accountId`, nombres, apellidos, legajo, `enrolledAt`, `lastActivityAt` (`null`
  si nunca hizo nada), intentos, desafíos aprobados y fallados, vidas agotadas, `riskLevel` y
  `riskFactors`.
- Los alumnos son los del padrón de `courses` en ese momento (validados y sin retirar), en el orden
  en que se inscribieron.
- `approvalRate`: aprobados sobre resueltos de toda la cohorte, en porcentaje con dos decimales;
  `null` si nadie resolvió nada.
- La actividad llega sola por eventos (`ActivityEvents`, después del commit): abrir el primer
  intento de un desafío mueve `lastActivityAt`; cada aviso de `challenges` deja en `attempts` el total de intentos corregidos que dice su `spi` (el que cerró el vencimiento no mueve `lastActivityAt`); un cambio de
  resultado deja `challengesPassed` y `challengesFailed` como los dice `challenges`; corregir o anular una nota
  (`AttemptCorrected`) vuelve a copiar esos tres números y no mueve `lastActivityAt`; perder la
  última vida suma en `livesExhausted`. El mismo evento dos veces no suma dos. Qué se pierde si un
  oyente falla: `docs/specs/reporting/spec.md`, "Si un oyente falla".

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permiso | Qué cohortes ve |
|---|---|---|
| Administrador | `reporting.reports.read` y `reporting.reports.read-all` | Cualquiera de su organización |
| Docente | `reporting.reports.read` | Donde tiene cualquier papel (`GESTOR`, `PROFESSOR`, `PROFESSOR_READ_ONLY`), también archivadas |
| Gestor | `reporting.reports.read` | Solo donde su papel es `GESTOR` |
| Alumno | ninguno | 403 |

Una cohorte que no existe, es de otra organización o fue dada de baja responde 404; una de la
organización donde no tiene papel, 403.

Código: `backend/.../reporting` (`PanelController`, `CohortPanelService`, `CohortReportGuard`,
`CohortStudents`, `CohortReportAccess`; la regla de riesgo en `domain/risk`: `RiskClassifier`,
`CohortIndicators`; la carga de la actividad: `ActivityEvents`, `ActivityRecorder`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`), con una cohorte suya activa y un alumno
aprobado (ver [`cohortes.md`](cohortes.md) e [`inscripcion.md`](inscripcion.md)):

```
curl -b docente.jar http://localhost:8080/api/v1/reporting/cohorts/<cohorte>/panel
```

Los tests que la recorren son `PanelIT`, `ActividadPorEventosIT`, `ActivityRecorderIT`, `RiskClassifierTest`,
`CohortIndicatorsTest` y `CohortReportAccessTest`: desde `backend/`,
`./mvnw verify -Dmodulo=reporting`.

## Qué prueba que funciona

- El docente de la cohorte recibe 200 con sus alumnos. Uno sin actividad, inscripto hace más de 10
  días, sale `RED` con `INACTIVITY_GT_10_DAYS`; inscripto hoy, `GREEN` con `INSUFFICIENT_SAMPLE`
  (todavía no resolvió 3 desafíos).
- Cuando el alumno entrega un intento, el panel muestra sus intentos y su última actividad; si
  aprueba uno que había desaprobado, cuenta como aprobado y ya no como fallado.
- El docente de otra cohorte y el alumno reciben 403.

## Cuidados

- Riesgo: rojo con más de 10 días sin actividad, o con 3 resueltos o más y más del 60 % fallado;
  amarillo con 5 días o más, o más del 40 % fallado, o menos del 70 % de aprobación. Con menos de
  3 resueltos no cuentan los porcentajes. Las vidas agotadas no cuentan (apagado, como el viejo).
- Sin actividad, los días se cuentan desde la inscripción.
- Quién es gestor lo dice el rol de la cuenta (`PLAN.md` §11 n.º 77).
