# Reporting: panel del docente, riesgo y alertas

Primera spec de `reporting` (ola A, `docs/remaster/PLAN.md` §7). Es el núcleo del módulo: ver cómo
va cada alumno de una cohorte, quién está en riesgo, y avisar cuando un indicador se pasa de un
umbral. Las specs siguientes están al final de "Fuera de alcance".

## Problema

En el sistema viejo la analítica vive en `services/backoffice` (contexto `reporting`). Para no
llamar a nadie, copia todo por Kafka: un padrón por cohorte, un resumen de actividad por alumno,
encuestas, vidas, prácticas. Para sostener esas copias tiene ingesta idempotente, cartas muertas,
contratos de datos por equipo, un monitor de frescura y seguridad por fila en PostgreSQL. Es la
mitad del servicio (502 archivos de producción) y casi todo es plomería.

En el monolito el padrón se puede preguntar a `courses` en el momento, y la actividad llega por
eventos del mismo proceso. Pero hoy el backend nuevo no tiene ni el panel ni las alertas, y la
ola B (`challenges`, `economy`) necesita saber dónde avisar lo que pasa.

## Qué se quiere lograr

- Un docente abre el panel de una cohorte suya y ve a cada alumno con su actividad y su nivel de
  riesgo (verde, amarillo, rojo) y por qué; arriba, cuántos hay en cada nivel y la tasa de
  aprobación de la cohorte.
- Un administrador ve el panel de cualquier cohorte de su organización.
- Un administrador define umbrales sobre indicadores (tasa de fallos, días sin actividad, alumnos
  en riesgo alto, abandono), para una cohorte o para todas. El sistema los evalúa solo cada 15
  minutos, abre una alerta cuando un indicador se pasa y la cierra cuando vuelve.
- Docentes y administradores ven las alertas; el administrador puede cerrarlas a mano.
- La regla de riesgo es una función pura, probada sin base.

## Fuera de alcance

- **Actividad real de los desafíos.** El resumen por alumno (intentos, desafíos aprobados y
  fallados, vidas agotadas, última actividad) se carga por un servicio de aplicación de
  `reporting`. Quien lo llama desde un evento es `challenges` (ola B) y, para vidas, `economy`.
  Acá los tests lo cargan llamando a ese servicio. Los oyentes los suma T7 (abajo, "Actividad que
  llega por eventos").
- **Encuestas e indicadores de satisfacción** (CSAT, NPS, `CSAT_SATISFACTION`,
  `CSAT_DETRACTORS`): spec `reporting-encuestas`, cuando `courses` tenga encuestas.
- **Reportes dinámicos** (métricas, plantillas, favoritos, `/run`) y **exportaciones** a CSV,
  Excel y PDF con trabajos en segundo plano: spec `reporting-reportes`.
- **Avisos a los alumnos** desde una alerta (`/notify`) y **alertas manuales**: spec
  `reporting-avisos`, cuando exista `notifications`.
- **Historial de alertas, insignias y borrado lógico** de alertas: spec `reporting-avisos`.
- **Vista de toda la plataforma** (panel general, resumen por organización, exportación de la
  plataforma): llega con las cuentas de plataforma de `identity`.
- **Prácticas y vidas por cohorte** (`practice`, `lives`): con `practical` y `economy`.
- Desaparecen: ingesta de Kafka, eventos procesados, cartas muertas, monitor de ingesta y de
  frescura, contratos de datos (`/contracts`), copia del padrón, registro de cohortes por
  organización, seguridad por fila de PostgreSQL y el rol `backoffice_rls`.
- Front: no hay pantallas. Todo se prueba contra la API.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Riesgo de un alumno**

- Se calcula con: desafíos aprobados y fallados (los ya resueltos), vidas agotadas, fecha de la
  última actividad y fecha de inscripción. La inactividad se cuenta desde la última actividad o,
  si no hubo ninguna, desde la inscripción.
- Hace falta un mínimo de 3 desafíos resueltos para mirar las tasas.
- **Rojo** si se cumple alguna: más de 10 días sin actividad; con muestra suficiente, más de 60%
  de fallos; vidas agotadas (este factor está apagado por defecto, como hoy).
- **Amarillo** si no es rojo y se cumple alguna: entre 5 y 10 días sin actividad; con muestra
  suficiente, entre 40% y 60% de fallos. Si además no hay muestra suficiente, se suma el factor
  "muestra insuficiente".
- **Verde** si no es rojo ni amarillo y, con muestra suficiente, aprueba 70% o más; o si no hay
  muestra suficiente. Con muestra suficiente y menos de 70% de aprobación es **amarillo**
  ("brecha moderada").
- Cada nivel lleva sus factores: `INACTIVITY_GT_10_DAYS`, `INACTIVITY_5_TO_10_DAYS`,
  `FAILURE_RATE_GT_60`, `FAILURE_RATE_40_TO_60`, `APPROVAL_RATE_GE_70`, `INSUFFICIENT_SAMPLE`,
  `LIVES_EXHAUSTED`, `MODERATE_PERFORMANCE_GAP`.
- *Cambia:* el riesgo se calcula al leer, con la hora del pedido. Antes se guardaba al llegar
  cada evento y se recalculaba con un trabajo programado, así que la inactividad se veía
  atrasada. Los umbrales (10 y 5 días, 60%, 40%, 70%, 3) quedan como constantes, no como
  configuración.

**Panel de una cohorte**

- Muestra a los alumnos con inscripción validada (lo dice `courses`), aunque no tengan actividad.
- Distribución por nivel (verde, amarillo, rojo; los tres aunque sean cero) y tasa de aprobación
  de la cohorte: aprobados sobre resueltos, en porcentaje con dos decimales; sin desafíos
  resueltos, vacía.

**Quién ve qué**

- El administrador ve cualquier cohorte de su organización.
- El docente ve las cohortes donde está asignado (como docente, docente de solo lectura o
  gestor).
- El gestor ve las cohortes donde está asignado como gestor.
- Una cohorte que no existe o es de otra organización responde 404. Una cohorte de la
  organización donde no está asignado responde 403.

**Umbrales**

- Indicadores: tasa de fallos, días sin actividad, alumnos en riesgo alto y abandono.
- Un umbral es de una cohorte o de todas las cohortes activas de la organización. Lleva mínimo,
  máximo o los dos; ninguno negativo; mínimo no mayor que el máximo; en los porcentajes, hasta
  100.
- Duración opcional, de 15 minutos o más: la alerta nace recién cuando el indicador está fuera de
  rango durante ese tiempo (con un minuto de tolerancia). Si vuelve al rango, la cuenta empieza de
  nuevo. Cambiar el umbral también la reinicia. *Cambia:* la duración va en minutos enteros; con
  decimales responde 400 (no se trunca, `PLAN.md` §11 n.º 84).
- No puede haber dos umbrales vivos del mismo indicador para la misma cohorte (o para todas).
- El indicador y la cohorte de un umbral no se cambian: se crea otro. Se puede prender, apagar,
  cambiar los valores y la duración, y borrar (queda borrado lógico).
- Al cambiarlo, el mínimo y el máximo se reemplazan; la duración y si está prendido, si no vienen,
  quedan como estaban; la cohorte en `null` es "no vino" (`PLAN.md` §11 n.º 70 y 81).

**Indicadores** (por cohorte, sobre los alumnos del panel)

- Tasa de fallos: fallados sobre resueltos de toda la cohorte; sin resueltos, 0.
- Días sin actividad: el mayor número de días desde la última actividad entre los alumnos que
  tuvieron alguna; si nadie tuvo, 0.
- Alumnos en riesgo alto: porcentaje de alumnos en rojo.
- Abandono: porcentaje de alumnos sin ningún intento.
- Una cohorte sin alumnos no se evalúa.

**Alertas**

- Fuera de rango es menor que el mínimo o mayor que el máximo.
- Fuera de rango y sin alerta abierta: se abre una (con la duración cumplida, si tiene). Fuera de
  rango y con alerta abierta: se actualiza el valor. Dentro del rango y con alerta abierta: se
  cierra sola.
- Hay como mucho una alerta abierta por umbral y cohorte.
- La evaluación corre cada 15 minutos para todas las organizaciones, y el administrador la puede
  pedir para la suya. Un umbral apagado no se evalúa.
- El administrador cierra una alerta a mano. Si el indicador sigue fuera de rango, la próxima
  evaluación abre una nueva.
- El docente ve solo las alertas de sus cohortes; el administrador, todas las de la organización.

**Permisos** (tomados del catálogo viejo)

- Ver el panel: administrador, gestor y docente, con la regla de asignación de arriba.
- Ver alertas: administrador y docente. Manejar umbrales, evaluar y cerrar alertas:
  administrador.

**Actividad que llega por eventos** (T7)

- Los intentos **no se suman**: en cada aviso de `challenges` se pregunta a
  `challenges.spi.ChallengeResults.gradedAttempts` cuántos intentos corregidos tiene el alumno en la
  cohorte, con su fila bloqueada. Cuentan el de recuperación y el que cerró el vencimiento; no el
  abierto ni el cancelado (*cambia*, `PLAN.md` §11 n.º 385).
- **El que cerró el vencimiento no mueve la última actividad** (decidido por el dueño el
  2026-12-22): cuenta como intento, pero la inactividad se sigue midiendo desde lo último que hizo
  el alumno. Tampoco la mueven las vidas que se agoten con él. Abrir el primer intento de un desafío
  sí la mueve; abrir un reintento no publica evento y no la mueve. Excepción conocida: un alumno sin
  fila de actividad (el intento se abrió antes de T7 o el aviso de la apertura falló) queda con la
  hora del cierre, porque la columna no admite vacío.
- Un cambio de resultado (`ChallengeResultChanged`) vuelve a preguntar a
  `challenges.spi.ChallengeResults` los resultados del alumno en la cohorte: aprobados y fallados son
  los de ahora, no una suma. Un desaprobado que aprueba con una vida pasa de fallado a aprobado.
- Abrir el primer intento de un desafío también es actividad.
- Quedarse sin vidas (`economy.spi.event.LivesExhausted`) suma una vez.
- El mismo evento dos veces no suma dos.

**Si un oyente falla** (queda en el log con los ids; no hay reintento y quien causó el hecho recibe
su respuesta igual)

- `AttemptGraded`: los intentos, aprobados y fallados quedan atrasados hasta el siguiente aviso de `challenges` del
  alumno en la cohorte, que los pregunta de nuevo enteros. La última actividad de esa entrega **no se reconstruye**: la
  mueve recién lo próximo que haga.
- `ChallengeResultChanged`: aprobados y fallados quedan atrasados hasta el siguiente aviso de `challenges` del alumno
  en la cohorte (un intento corregido, una nota cambiada, un resultado o la apertura de un desafío), que los pregunta de
  nuevo enteros.
- `AttemptCorrected` (una nota corregida o anulada): intentos, aprobados y fallados quedan atrasados hasta el siguiente
  aviso de `challenges` del alumno en la cohorte, que los pregunta de nuevo enteros.
- `LivesExhausted`: esas vidas agotadas no se cuentan y no se reconstruyen. Hoy el factor está
  apagado, así que el riesgo no cambia.
- Lo mismo si el proceso se cae entre el commit y el oyente.
- Las vidas agotadas anteriores a T7 no se cargan hacia atrás. Los intentos, aprobados y fallados
  anteriores aparecen, enteros, con el primer aviso de `challenges` del alumno en la cohorte; hasta
  entonces no.

## Criterios de aceptación

**Riesgo**

1. Dado un alumno con 2 desafíos resueltos (muestra insuficiente) y actividad hace 2 días,
   entonces es verde con `INSUFFICIENT_SAMPLE`.
2. Dado un alumno con 10 resueltos y 7 fallados, entonces es rojo con `FAILURE_RATE_GT_60`.
3. Dado un alumno inscripto hace 11 días y sin actividad, entonces es rojo con
   `INACTIVITY_GT_10_DAYS`; inscripto hace 6 días, amarillo con `INACTIVITY_5_TO_10_DAYS` e
   `INSUFFICIENT_SAMPLE`.
4. Dado un alumno con actividad de ayer y 20 resueltos, cuando aprobó 13 (65%, fallos 35%),
   entonces es amarillo con `MODERATE_PERFORMANCE_GAP`; con 12 aprobados (fallos 40%), amarillo con
   `FAILURE_RATE_40_TO_60`; con 14 aprobados, verde con `APPROVAL_RATE_GE_70`.

**Panel**

5. Dada una cohorte con tres alumnos validados, uno sin actividad, cuando el docente asignado pide
   el panel, entonces recibe los tres con su actividad, su nivel y sus factores, la distribución y
   la tasa de aprobación.
6. Dado un docente que no está asignado a la cohorte, cuando pide el panel, entonces recibe 403.
   Dada una cohorte de otra organización o que no existe, recibe 404.
7. Dado un administrador, cuando pide el panel de cualquier cohorte de su organización, entonces
   lo recibe sin estar asignado.
8. Dado un alumno, cuando pide el panel, entonces recibe 403.
9. Dado un alumno pendiente o retirado de la cohorte, entonces no aparece en el panel.

**Umbrales y alertas**

10. Dado un administrador, cuando crea un umbral sin mínimo ni máximo, con mínimo mayor que el
    máximo, con un porcentaje de 120 o con duración de 10 minutos, entonces recibe 400. Si ya hay
    uno vivo del mismo indicador para la misma cohorte, recibe 409.
11. Dado un umbral de alumnos en riesgo alto con máximo 20 para una cohorte con 2 de 5 alumnos en
    rojo, cuando se evalúa, entonces se abre una alerta con valor 40. Una segunda evaluación no
    abre otra.
12. Dada esa alerta abierta, cuando los alumnos dejan de estar en rojo y se evalúa, entonces la
    alerta se cierra sola.
13. Dado un umbral con duración de 30 minutos, cuando el indicador está fuera de rango en la
    primera evaluación, entonces no se abre alerta; cuando sigue fuera de rango 30 minutos
    después, se abre.
14. Dado un umbral para todas las cohortes, cuando se evalúa, entonces se mira cada cohorte activa
    de la organización por separado.
15. Dado un umbral apagado, cuando se evalúa, entonces no abre alertas.
16. Dado un administrador, cuando cierra una alerta a mano, entonces queda cerrada con la hora.
17. Dado un docente, cuando lista las alertas, entonces ve solo las de sus cohortes; cuando
    intenta crear un umbral, evaluar o cerrar una alerta, recibe 403.

**Aislamiento y tiempo**

18. Dadas dos organizaciones con umbrales, cuando corre la evaluación programada, entonces cada
    alerta queda en su organización y ninguna lista muestra las de la otra.
19. Dada una actividad cargada para un alumno, cuando pasan días sin actividad (se simula
    corriendo la fecha), entonces el panel muestra el riesgo nuevo sin que corra nada en el medio.

**Actividad por eventos**

20. Dado un alumno que abre un desafío, entonces tiene última actividad y ningún intento; cuando
    entrega, el panel muestra el intento.
21. Dado un alumno que desaprobó un desafío y después lo aprueba, entonces cuenta un aprobado y
    ningún fallado, con dos intentos.
22. Dado un alumno que pierde su última vida, entonces cuenta una vez como vidas agotadas.
23. Dado un intento corregido o unas vidas agotadas que llegan otra vez, también a la vez, entonces
    no suman de nuevo.
24. Dado un hecho que no se puede guardar, entonces el oyente no lanza y la actividad queda como
    estaba.
25. Dado un alumno que abre el primer intento de un desafío y lo deja vencer, entonces el intento cuenta y la última
    actividad queda en la hora de la apertura; si con él pierde la última vida, tampoco se mueve.

## Dudas abiertas

Ninguna que frene. Tomadas por la opción más conservadora; para la lista de `PLAN.md` §11:

- **El padrón se pregunta a `courses` en el momento**, por su `spi`, en vez de copiarlo. Es el
  cambio más grande respecto del sistema viejo y el que borra la ingesta. *Descartado:* mantener
  una copia alimentada por eventos de `courses`.
- **La actividad por alumno sí se guarda en `reporting`**, alimentada por eventos de los módulos
  de la ola B. Contar intentos al leer el panel obligaría a `reporting` a recorrer los datos de
  `challenges`. *Descartado:* preguntar todo a `challenges` al leer. Se revisa en la ola B.
- **El riesgo se calcula al leer** (ver reglas). Se pierde el "nivel anterior" que guardaba el
  sistema viejo, que solo servía para avisar cambios de nivel (fuera de alcance).
  *Descartado:* guardarlo y recalcularlo con un trabajo.
- **Esta spec depende de `courses`.** Necesita su `spi` (cohortes, alumnos validados, asignación
  de docentes). Las tareas que lo usan esperan a la tarea de `courses` que lo publica. La primera
  tarea de `reporting` (la regla de riesgo) no espera.
- **Los permisos cambian de nombre** a `reporting.*` (`reporting.reports.read`,
  `reporting.alerts.read`, `reporting.alerts.manage`). `backoffice.org-reports.read`, que daba ver
  todas las cohortes, pasa a ser `reporting.reports.read-all`. *Descartado:* conservar
  `backoffice.*`.
- **La evaluación programada es un trabajo del proceso**, sin `ShedLock`: el monolito corre en
  una sola instancia (`PLAN.md` §10). *Descartado:* conservar el bloqueo distribuido.
