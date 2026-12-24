# Grading-confianza: cuánto vale la nota automática de un práctico

**Estado: diseño, sin código; corregido después de la revisión del 2026-12-23.** Desarrolla lo que el dueño decidió el
2026-12-23 sobre la n.º 401 de `docs/remaster/PLAN.md` §11 ("dale con B y el aviso"). Cruza `grading` (backend y
`grader/`) y `practical`. Riesgo alto: decide la nota de los alumnos.

Va en dos entregas:

- **Primera:** probar la solución antes de publicar, comparar la cantidad de pruebas y avisar al docente que la nota es
  orientativa en todos los lugares donde la ve. Cierra el circuito y permite habilitar el worker.
- **Segunda**, con el circuito andando: las **notas del código** (marcar lo típico de una trampa), la lista "para
  mirar" y dos controles que ayudan pero no evitan un 0 injusto. Los criterios de esta entrega dicen **(2.ª)**.

Rutas del sistema viejo: `sbx/` es `services/sandbox/api/src/main/java/ar/edu/utn/frc/tup/p4/`,
`sbx-props` es `services/sandbox/api/src/main/resources/application.properties`, `pc/` es
`services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/` y `reg` es
`platform/registry/services.yml`.

Palabras que usa esta spec:

- **Solución**: la que escribe el docente, en `tests/reference/` de la rama `tests` de la plantilla.
- **Prueba de la solución**: correrla en el corrector, con las mismas pruebas, límites e imagen que una
  entrega.
- **Cantidad esperada**: cuántas pruebas de JUnit hubo en cada suite cuando corrió la solución.
- **Nota del código**: el aviso de que el código nombra algo poco común. No es la nota del alumno.

## Problema

El código del alumno corre en la misma JVM que las pruebas (n.º 401). Hoy, además:

1. Si hace que se generen menos pruebas sin que nada falle, las que quedan valen el total de la suite
   (n.º 487).
2. Se puede publicar un práctico cuyas pruebas no compilan en el corrector, o que dan 0 a todos por un
   `@Disabled` de clase o un informe grande. Lo descubren los alumnos con un 0 (n.º 402, 485 y 486), y con
   una biblioteca que falta el alumno puede poner una propia y aprobar.
3. Quien falsea su informe no deja ninguna señal para el docente, ni está dicho en ningún lado que puede.

## Qué hacía el viejo

- El docente podía probar un borrador con una solución modelo
  (`sbx/executions/adapter/DryRunApplicationService.java:86-115`): un trabajo sin ejecución de alumno, con hasta 10
  por hora y 1 en curso por desafío (`sbx-props:252-259`). Lo pedía solo el docente y lo leían el administrador y él
  (`reg:1681-1694`; el docente, solo las suyas: `sbx/executions/adapter/controller/GetDryRunQuery.java:65-69`). **Era
  optativo**: busqué quién lo llamaba en `services`, `frontend`, `clients` y `platform` y no hay nadie fuera de
  `sandbox` (el `dry-run` de `services/course` es otro: el de importar un curso).
- Para publicar miraba la sintaxis de las pruebas (`pc/publication/infrastructure/HiddenTestsLayoutCheck.java:52-67`)
  y que `main` no tuviera archivos privados
  (`pc/publication/infrastructure/ChallengeContentPublicationGate.java:158-178`). No corría nada.
- La solución vivía en `tests/reference/` y nunca entraba al proyecto que se corre
  (`services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/TestLanguage.java:12-17`, `:51-53`).
  El worker nuevo ya copia esa regla (n.º 314).
- No comparaba la cantidad de pruebas ni avisaba nada del código: busqué una cantidad esperada
  (`expectedTests`, `expected_tests`, `expectedCount`) en los `src/main` de `services/sandbox` y no hay.

## Qué se quiere lograr

- El docente prueba su solución antes de publicar y ve, suite por suite, cuántas pruebas corrieron y por
  qué una dio 0. Sin eso no se publica.
- Una entrega que corre otra cantidad de pruebas no suma en esa suite. Si la culpa es de las pruebas
  (cambian solas, cambió la imagen), el alumno no paga con un 0.
- Queda dicho, en todos los lugares donde el docente ve la nota de un práctico, que es orientativa.
- Un intento cuya corrección falló no queda trabado sin que nadie lo vea: el docente ve el motivo y puede repetirla.
- (2.ª) El docente encuentra juntas las entregas que conviene mirar, con archivo y línea, y sin que el sistema
  acuse a nadie.

## Lo que esto **no** garantiza (riesgo aceptado por el dueño, 2026-12-23)

**Un alumno decidido todavía puede falsear su nota automática**, conservando la cantidad de pruebas y sin
que salte ningún aviso. Comparar cantidades frena la lista más corta. **No** frena un informe reescrito, ni una lista
propia con la misma cantidad de casos pero fáciles, que ni siquiera necesita tocar el informe. Por eso:

- la nota automática de un práctico es **orientativa**;
- si de ella depende una aprobación, **el docente tiene que mirar el código**;
- que una entrega no tenga notas del código no prueba que esté bien, y que las tenga no prueba nada malo.

Lo único que lo cierra es decidir el resultado fuera de la JVM del alumno (opción (c) de la n.º 401), que
pide otra forma de escribir los prácticos. Queda descartado por ahora.

Tampoco se cierra que las pruebas usen una clase de `main` que el alumno puede editar: lo que esa clase
conteste lo decide él. Es del mismo tipo que "una prueba que hereda de una clase del alumno" (n.º 401).

Un alumno también puede hacer que su programa mate al corredor y quedar **sin nota** en vez de con un 0 (n.º 484). No
gana nada: el intento sigue en corrección, con la vida en juego; no puede editar ni abrir otro; solo puede entregar de
nuevo el mismo commit; y el docente ve el motivo. Consigue más corridas de ese commit, que solo le sirven a un
programa que juega al azar: hasta 6 por su cuenta (dos entregas de 3 trabajos) y hasta 18 si el docente repite las 4
veces; es otra forma de la trampa que esta sección acepta, y más visible. No se le pone 0 solo,
porque la máquina puede causar lo mismo.

## Fuera de alcance

- **Que el docente cambie la nota de un práctico**: es la primera entrega de `docs/specs/challenges-notas/` (rama
  `tarea/spec-challenges-notas`, criterios 7 a 13 y 23 a 29; falta la aprobación del dueño). Esa nota no la pisa
  ninguna corrección automática. Hace falta **antes** de usar prácticos que deciden una aprobación.
- Volver a correr una entrega que **ya tiene nota** (`practical-recorreccion`). Repetir una que quedó sin nota sí
  está acá.
- Comprobar que el código inicial **no** apruebe solo.
- Comparar entregas entre alumnos (similitud), y sancionar.
- Los perfiles que no son `java21-junit`.
- Las pantallas: acá se fija la API y los textos que va a mostrar el front.

## Reglas

**La solución y su prueba**

- Se corre `main` con `tests/reference/` puesto encima (sin ese prefijo), más las pruebas: lo mismo que
  tendría un alumno que resolvió bien. Los dos salen de los commits **verificados** de la plantilla.
- **Aprueba** si termina `COMPLETED` y en todas las suites hubo al menos una prueba y aprobaron todas. Una
  prueba salteada no aprueba: con ella nadie llegaría a 100.
- Para publicar corre **dos veces**, en dos contenedores, y las cantidades tienen que coincidir.
- Si no aprueba en un control, corre otra vez a los 10 minutos: **un solo desaprobado no le saca la nota a nadie**.
- Vale para una **versión**: commit de `main`, commit de `tests` (que trae pruebas y solución), plan de
  corrida, perfil y límites. Cambiar cualquiera deja sin efecto la prueba anterior. La cantidad esperada
  vale, además, para **una imagen** del corrector.
- Hasta 10 pedidos por hora y 1 en curso por desafío (como el viejo), y hasta 5 sin terminar pedidas
  por docentes en la organización (cuenta también la que se reemplazó, mientras su trabajo siga en la cola).
- **Sin corrector encendido, la prueba espera sin plazo:** el trabajo queda en la cola y nada lo vence (lo que vence
  es un trabajo ya tomado). Mientras tanto el docente ve la prueba en curso, sin resultado; volver a pedirla devuelve
  la misma y no puede publicar (criterio 20). Cambiar la versión y pedir otra gasta cupo: con 5 sin correr, recibe
  429 `reference-busy` hasta que el corrector vuelva.
- No es una entrega: no tiene alumno, intento, nota, monedas, vidas ni XP.

**Comparar una entrega**

- Se compara solo si la entrega sumaría algo. Con otra cantidad, **más o menos**, esa suite vale 0; las
  demás siguen igual.
- Antes de poner ese 0 tiene que haber una prueba de la solución **reciente**: con la misma imagen, del
  mismo día y empezada hasta 60 minutos antes que la entrega, o después de ella. Si no la hay, se corre una
  (el **control**): nunca más de una a la vez por desafío, y sirve para todas las que esperan. Mientras
  tanto, la entrega sigue "en corrección".
- Una corrida tiene día solo si **empezó y terminó el mismo día** (en UTC, con la hora del servidor). Una prueba de la
  solución que cruza las 00:00 no se compara. Una entrega que las cruza **nunca queda en 0 por cantidad**: tiene la nota
  de siempre si coincide entera con una prueba aprobada y, si no, se corre de nuevo, sin pedir control, dentro de sus 3
  trabajos (a lo sumo 2 veces). Si cruza la del último trabajo (hayan cruzado o no las anteriores), `FAILED` con `DAY_CHANGED_WHILE_RUNNING`: la ve el docente.
- Coincidir alcanza aunque la prueba sea vieja: una entrega igual a la de ayer tiene la nota de siempre aunque el
  control de hoy diga otra cantidad (favorece al alumno; §11 n.º 685).
- Si el control salió con **otra imagen u otro día**, no sirve para comparar: se vuelve a correr **la entrega**, dentro
  de sus 3 trabajos. Agotados, `FAILED`. Así ninguna espera sin fin ni se compara con lo que no corresponde.
- **Si el corredor muere** después de que el código del alumno empezó a correr, con una salida que no se cobra (n.º 484),
  se corre de nuevo, hasta los 3 trabajos. Si el último también muere así, `FAILED` con `KILLED_AFTER_START`: sin nota,
  y el docente lo ve y puede repetir. **Tras dos entregas seguidas así, solo puede repetir el docente.**
- Si la que falla o cambia es la solución, la entrega queda `FAILED`, sin nota: es lo que `practical` ya
  hace cuando falla la máquina (`docs/specs/practical/spec.md`, "Entrega, corrección y nota").
- Un intento con la entrega `FAILED` sigue abierto y frena el archivo del desafío y de la cohorte. Lo destraba el
  **alumno**, entregando otra vez el mismo commit (hasta 5 entregas, como en `practical`, salvo tras dos muertes
  seguidas), o el **docente**, que puede repetir la corrección (hasta 4 veces más).
- **Si se agotan las repeticiones**, el intento sigue en corrección y frenando el archivo. La salida buena es que el
  docente ponga la nota: `challenges-notas`, T9 (su criterio 26). Hasta entonces, queda la de "Salida por retiro".
- Una nota ya puesta no cambia nunca por esto.

**Salida por retiro.** Usa lo que ya existe para quien no cursa, más "deshacer un retiro" de `courses` (rama
`tarea/courses-reinscribir`, `1b3e2082`, en revisión; `PLAN.md` §11 n.º 580 a 583 en esa rama). La hace una sola persona
con escritura en la cohorte, y **los cuatro primeros pasos van antes de archivar**:

1. Retirar la inscripción, con motivo.
2. Pedir la repetición: no corre nada y **cancela** el intento, sin nota.
3. Deshacer el retiro. Lo hace el docente, sin que el alumno pida nada ni se mire el período de inscripción. Responde 409
   si la cohorte está llena o si otro tomó el legajo.
4. Mirar que la condición final esté cargada, y cargarla si falta.
5. Archivar.

Qué se pierde:

- **La condición final, si se archiva con el alumno retirado**: queda fuera de la lista de quienes la necesitan y después
  no se lo puede volver a sumar. Deshaciendo el retiro vuelve con la que tenía. Si en cambio el alumno se inscribe de
  nuevo con el código, es otra inscripción y hay que cargarla otra vez.
- **Las vidas en juego de todos sus intentos abiertos** en la cohorte se liberan y no vuelven a jugarse. Los otros
  intentos se cancelan si se entregan, vencen o reciben la nota mientras está retirado.
- **El intento cancelado gasta uno de los gratis**, aunque no cuenta como desaprobado.
- Mientras está retirado no ve la cohorte. Las monedas y las vidas vuelven como estaban.

Sin esa rama, el paso 3 es que el alumno se inscriba de nuevo, con la inscripción en fecha, y que el docente lo apruebe.

**Cuánto puede esperar el alumno.** Cuentas sobre los límites (120 s por trabajo), no mediciones, y **sin contar la
cola**, que se suma en cada corrida: con 100 delante y un solo worker, hasta unas 4 horas.

| Caso | Espera |
|---|---|
| La cantidad coincide | una corrida, como hoy |
| Otra cantidad, y el control aprueba | unos 5 minutos |
| El control no aprueba ninguna de las dos veces | hasta unos 30 minutos |
| La máquina falla en todo | unas 2 horas |
| Además cambia la imagen o el día | unas 3 horas, o más |

Siempre termina: con nota o con `FAILED`. Mientras, ve "en corrección" y la hora en que entregó. El día de comparación
cambia a las 21:00 de Argentina (0:00 UTC), hora de muchas entregas: cuesta corridas de más y, a una entrega cuya
corrida con el último trabajo cruce ese momento, la deja para que la mire el docente: es raro, y pide fallas de la máquina o
imágenes mezcladas antes, o cruzar tres veces. Si el desafío vence
en la espera y el intento desaprueba, ya no puede abrir otro, como hoy con cualquier corrección lenta.

| Qué cambió | Entregas en la cola o en corrección | Ya corregidas |
|---|---|---|
| Las pruebas, la solución o `main`, antes de publicar | No hay entregas; la prueba anterior deja de valer | — |
| Lo mismo en GitHub, después de publicar | Nada: se usan los commits congelados al publicar | Nada |
| La imagen del corrector | La primera que llegue con la imagen nueva hace correr la solución con ella, y espera. Si corrió con la anterior y ya no se la puede comparar, se corre de nuevo | No cambian; queda anotado con qué prueba se compararon |
| La cantidad, sola (fecha) | La corrida de control la ve: se compara con la cantidad de ese momento | No cambian |
| La cantidad, sola (azar) | Si varió entre pruebas aprobadas del mismo día y la misma imagen, `FAILED` con `UNSTABLE_TEST_COUNT`; el docente lo ve | No cambian |

Para cambiar las pruebas de un práctico publicado se arma otro desafío, como hasta ahora.

**Qué ve cada uno**

| | Alumno | Docente y demás personal de la cohorte |
|---|---|---|
| Suite que no se contó (cantidad distinta, no terminó, sin informe) | 0 y "no se contó", **igual en todos los casos** | El motivo, cuántas pruebas corrieron y cuántas se esperaban |
| Por qué una entrega quedó sin nota | "No se pudo corregir" | El motivo |
| Notas del código (2.ª) | Nada, ni que existen | Código de la nota, archivo y línea |
| Prueba de la solución y sus archivos | Nada: 403 | Todo |
| Que la nota es orientativa | Ver "Preguntas para el dueño" | Siempre, junto a la nota |

El texto para el alumno: *"Esta suite no se contó. Revisá que tu programa termine normalmente; si creés
que es un error, hablá con tu docente."* No dice cantidades ni que se comparan.

**Dónde ve el docente la nota** (y lleva el aviso)

| Lugar | Quién lo cambia |
|---|---|
| Entregas de un intento, en `practical` | T11 |
| Resultados de un desafío, `GET /challenges/{id}/results` | T13 |
| Un intento, `GET /attempts/{id}`, cuando lo pide el personal | T13 |
| Planilla, respuesta de corregir y revisiones | `challenges-notas`, cuando existan: con el mismo campo |

Busqué la nota en los demás módulos: el panel y las alertas (`reporting`) y el camino (`roadmap`) usan aprobado o
desaprobado y la XP, sin la nota; los avisos no la traen (`NotificationTexts`). El panel no lleva el aviso campo por
campo: mezcla teóricos y prácticos, y su pantalla lo dice en el texto. Una nota que puso el docente no es automática
y no lo lleva.

**Las notas del código** (2.ª)

- Salen de los árboles del compilador, dentro del contenedor y antes de que corra nada del alumno. Se mira
  **a qué se refiere** cada nombre, no cómo está escrito: un `motor.halt()` propio, un comentario o una
  variable llamada `StackWalker` no cuentan.

| Código | Qué lo produce |
|---|---|
| `RUNS_AT_SHUTDOWN` | `Runtime.addShutdownHook` |
| `STOPS_JVM` | `Runtime.halt` |
| `READS_CALL_STACK` | El tipo `StackWalker` |
| `HANDLES_PROCESSES` | El tipo `ProcessHandle` |
| `USES_TEST_LIBRARY` | Algo de `org.junit` u `org.opentest4j`. En un archivo bajo `src/test/java/` no cuentan `org.junit.jupiter.api` ni `.params` (sin `.extension`): son las pruebas propias del alumno, una buena práctica |
| `NAMES_REPORT_FILE` | Un texto con `TEST-junit-jupiter.xml` |
| `NAMES_TEMP_FOLDER` | Un texto con `java.io.tmpdir` |
| `USES_REFLECTION` | `Class.forName`, los `get…Method(s)`, `get…Field(s)` y `get…Constructor(s)` de `Class`, `ClassLoader`, `java.lang.invoke` y `java.lang.reflect` menos `Array`. `getClass()` y `getSimpleName()` no cuentan |
| `NOT_ANALYZED` | El análisis no terminó: no se miró |

- Hasta 3 lugares por código. **No cambian la nota**, ni frenan, ni le sacan tiempo a las pruebas: el
  análisis entra en el arranque del contenedor, con un tope medido, y se saltea si no hay lugar.
- No se muestra lo que la solución del docente también usa en el mismo archivo.
- Para que no se lea como una acusación: los códigos y textos dicen qué hace el código, no qué quiso el
  alumno; va siempre el texto *"Este código usa algo poco común en un práctico. Puede tener una buena
  razón: miralo antes de sacar conclusiones. No cambió la nota."*; no hay totales por alumno, ni
  ranking, ni orden por cantidad de notas, ni aviso por la campana o por correo.
- **Lo que se escapa:** un nombre armado por partes, y cualquier otro camino que no pase por esta tabla.
  Es un aviso, no un control.

**Quién puede qué**

| Acción | Quién |
|---|---|
| Probar la solución, repetir una corrección fallida | quien edita el contenido: papel de gestor o docente en la cohorte; o administrador |
| Ver las pruebas de la solución y su salida, las notas y las entregas para mirar | cualquier papel en la cohorte; o administrador |

*Cambia:* en el viejo la pedía solo el docente y cada uno veía las suyas; acá sigue la regla de editar y
ver el contenido de `practical`, sin permisos nuevos.

## Criterios de aceptación

**Contrato entre el monolito y el worker**

1. Dado un resultado con `image` y `reason` por suite, cuando el worker lo manda, entonces se
   guarda y `GradingJobs.find` lo devuelve. Dado uno sin esos campos (un worker anterior), se acepta igual
   y quedan vacíos.
2. Dado un resultado con una imagen que no es `sha256:` y 64 hexadecimales, o un motivo de suite de 101 caracteres,
   entonces 400 y el trabajo sigue `RUNNING`; con 100, pasa. Un motivo desconocido con buena forma, pasa.
3. Dado el mismo resultado mandado dos veces, entonces 200 con `repeated`; con otra imagen u otro motivo de
   suite, 409. El hash de un resultado sin los campos nuevos es el mismo de antes.
4. Dado un monolito que no dice `contract: 2` al dar un trabajo, entonces el worker manda el resultado sin
   los campos nuevos. Dado un monolito configurado para pedir `contract` 2, un worker anterior recibe 204: los trabajos
   esperan en la cola, ninguna entrega se gasta y el registro del monolito lo avisa, con el worker y las dos versiones.

**Correr la solución en el worker**

5. Dado un plan `schema` 2 con `solution: "REFERENCE"`, entonces se corre `main` con `tests/reference/`
   encima. Sin ningún `.java` ahí, `REJECTED` con `REFERENCE_EMPTY`.
6. Dado un plan `schema` 1 y un archivo de pruebas que trae la solución, entonces ningún archivo de ella
   está en el proyecto que se monta. Un plan `schema` 1 con `solution`, o uno 2 sin él, se rechaza.
7. Dada una suite que no se contó, entonces trae su motivo: `COMPILE`, `TIMEOUT`, `OUT_OF_MEMORY`, `NO_TESTS`,
   `NOT_WHOLE`, `REPORT_TOO_LARGE`, `BAD_REPORT` o `NOT_RUN`. Una con puntos no lo trae. Si se
   cortó el contenedor entero (`TIMEOUT` o `MEMORY_LIMIT` sin suites), el motivo es el del trabajo.

**Notas del código (2.ª)**

8. Dado un código que usa cada fila de la tabla, entonces sale esa nota con su archivo y su línea; dados un
   método propio `halt()`, un comentario con los nombres, una clase propia `StackWalker` y un `getClass()`
   en `equals`, no sale ninguna.
9. Dado un archivo de `src/test/java/` con `@Test` y `Assertions`, no sale nota; con `org.junit.platform`, sale.
   El mismo `@Test` fuera de esa carpeta, sale.
10. Dado el mismo código con y sin notas, los puntos son iguales. Dado un análisis que no termina en su tope, que ya no
    tiene lugar en el arranque o se queda sin memoria, sale `NOT_ANALYZED`, el corredor sigue vivo y la corrección
    termina. Los tests del margen de 30 s del contenedor pasan sin cambios.
11. Dado un código que escribe en la salida líneas con la forma de una nota, entonces no se toman. Dada una
    imagen anterior, que no sabe de notas, el worker no manda resultado (falla de la máquina): nunca un 0.
    Dado un proyecto con un plugin de `javac` plantado, el plugin no corre.

**Probar la solución**

12. Dado un contenido verificado, cuando quien lo edita pide la prueba, entonces 202 y queda un trabajo sin
    alumno. Sin verificar, 409. Otro pedido con la misma versión en curso devuelve la misma prueba, también
    con dos a la vez.
13. Dado el undécimo pedido de la hora de un desafío, o el sexto sin terminar de la organización, entonces 429
    `reference-busy` con `Retry-After` y nada queda encolado.
14. Dada una solución que aprueba dos veces con las mismas cantidades, entonces la prueba queda `PASSED` con
    la cantidad de cada suite y la imagen. Con cantidades distintas, `NOT_PASSED` con `UNSTABLE_TEST_COUNT`.
15. Dada una solución que no compila porque a la imagen le falta una biblioteca, una suite con `@Disabled` en
    la clase, una prueba suelta salteada o un `TIMEOUT`, entonces `NOT_PASSED`, y el docente ve qué suite y
    por qué, y la salida de error.
16. Dado un trabajo de la prueba que termina `INFRA_FAILED`, entonces se encola otro, hasta 3; después la
    prueba queda `FAILED`. Si el aviso de `grading` se pierde, la tarea de cada minuto la cierra igual.
    Dada la cola llena cuando toca la segunda vuelta, la prueba sigue en curso y la encola la misma tarea.
17. Dada una prueba en curso y un cambio del contenido, entonces la prueba no vale para lo nuevo aunque
    apruebe después, y se puede pedir otra enseguida.
18. Dada una prueba de la solución de punta a punta, entonces no hay fila en los intentos ni en las entregas,
    ni movimiento en `economy`.
19. Dado un alumno, cuando pide la lista, el detalle o la salida de una prueba, entonces 403; otra
    organización, 404. Un docente de solo lectura las ve y no puede pedir una.

**Publicar**

20. Dado un contenido verificado sin prueba, con una en curso, `NOT_PASSED` o `FAILED`, cuando se publica en
    `challenges`, entonces 409 `content-not-ready` con `REFERENCE_NOT_RUN`, `REFERENCE_RUNNING`,
    `REFERENCE_NOT_PASSED` o `REFERENCE_FAILED`. Con la última `PASSED` de esa versión, se publica.
21. Dado un contenido con prueba `PASSED`, cuando cambia un punto, un selector, el tiempo, o se vuelve a
    verificar con otro commit de `main` o de `tests`, entonces publicar responde `REFERENCE_NOT_RUN` (o
    `NOT_VERIFIED`).
22. Dados un publicar y un cambio de contenido o un pedido de prueba a la vez, entonces nunca queda publicado
    un contenido cuya última prueba no sea `PASSED` para lo congelado.
23. Dada una plantilla sin `.java` en `tests/reference/` o con algo bajo `tests/` en `main`, cuando se verifica, entonces
    409 `content-invalid` con `NO_REFERENCE_SOLUTION` o `TESTS_IN_MAIN`. (2.ª) Con una solución idéntica a `main`,
    `REFERENCE_SAME_AS_MAIN`.

**Comparar**

24. Dada una entrega con las cantidades esperadas, entonces la nota es la de siempre y no se corre nada más.
25. Dada una suite de 40 puntos esperada en 10 pruebas y otra de 60 que coincide, cuando la entrega corre 1 de 1
    en la primera y todo en la segunda, entonces, confirmada la cantidad, la nota es 60,00. Con 11 de 11 en
    la primera, también.
26. Dada una entrega con otra cantidad y sin prueba reciente (la última es de hace 61 minutos, o de ayer a las
    23:50 y la entrega de hoy a las 00:05), entonces no hay nota, el intento sigue en corrección y
    hay **un** trabajo de control; con 20 de esas entregas a la vez, sigue habiendo uno.
27. Dada una cantidad que depende de la fecha y cambió, entonces la entrega se compara con la del control y
    suma. Dada una que cambió entre pruebas aprobadas del mismo día y la misma imagen, `FAILED` con
    `UNSTABLE_TEST_COUNT`; si el cambio fue entre días distintos, no cuenta como inestable.
28. Dada una entrega corregida con una imagen sin prueba, entonces espera a que la solución corra con ella; si
    aprueba, se compara con esa cantidad; si no aprueba ninguna de las dos vueltas, `FAILED` con
    `REFERENCE_NOT_PASSING`.
29. Dado un control que falla tres veces por la máquina, entonces las entregas que esperaban quedan `FAILED`
    con `REFERENCE_NOT_AVAILABLE`, sin 0 y sin gastar vidas.
30. Dado un control que terminó con el aviso perdido, entonces la tarea corrige igual las que esperaban, una
    sola vez cada una. 150 entregas esperando no frenan a las demás.
31. Dada una entrega con nota, cuando después cambia la imagen o corre otro control, entonces su nota no
    cambia y sigue diciendo con qué prueba se comparó.
32. Dada una entrega en 0, `TIMEOUT`, `MEMORY_LIMIT` o `REJECTED` (salvo `KILLED_AFTER_START`, el 41),
    entonces no se compara ni hace correr nada.
39. Dada una entrega corregida con la imagen A y un control que salió con la B, entonces la entrega se vuelve a correr
    sin quedar atada a ese control; si la nueva corrida sale con B, tiene su nota, también si empezó a más de 60
    minutos de ese control (ahí pide otro). Si sus 3 trabajos se agotan sin poder compararla, `FAILED` con
    `REFERENCE_NOT_COMPARABLE`. Lo mismo con una entrega de las 23:59 y un control de las 00:01.
40. Dado un control que la primera vez no aprueba (por ejemplo, `TIMEOUT`) y a los 10 minutos aprueba, entonces se
    corrigen todas las que esperaban, sin ningún `FAILED`. Una entrega que llega después de un control desaprobado
    pide otro, no antes de 10 minutos, y no hereda el fallo.
41. Dada una entrega cuyo corredor muere con 137 después de `compiled` en sus 3 trabajos, entonces queda `FAILED` con
    `KILLED_AFTER_START`, sin nota y sin correr la solución. Después, el alumno recibe 409 al guardar; al abrir el
    desafío le vuelve el mismo intento, en corrección; la vida sigue en juego, sin monedas ni XP; y al entregar otra
    vez va el mismo commit. Muerto **antes** de `compiled`, o con una salida fuera de la lista, falla de la máquina.
46. Dada una entrega de las 00:05 con 11 pruebas, una prueba aprobada de ayer a las 23:50 con 10 y el control que
    esperó, de hoy a las 00:40, con 11, entonces suma con la nota de siempre. Vale coincidir entera con la más cercana o
    con la reciente más cercana; una suite de cada una, no.
47. Dada una entrega que esperó un control aprobado, de la misma imagen y día, que empezó más de 60 minutos antes que ella,
    y que difiere, entonces no hay 0 ni se corre de nuevo la entrega: espera otro control.
48. Dada una entrega que empezó a las 23:59:50 y terminó después de las 00:00 UTC, con 11 pruebas, y un control de las
    23:30 con 10, entonces no hay 0 ni pide otro control: se corre de nuevo con el trabajo siguiente. Si coincide entera
    con una prueba aprobada tiene la nota de siempre. Si no coincide y la que cruza es la del último de sus 3 trabajos,
    `FAILED` con `DAY_CHANGED_WHILE_RUNNING`, aunque las anteriores no hayan cruzado.
49. Dado un control que cruza las 00:00 UTC, entonces no se compara con él (ni para coincidir, ni para el 0, ni para
    decir que la cantidad varía) y quien lo esperaba espera otro; esa espera no gasta un trabajo. Si el control cruzó del
    día de la entrega al siguiente, el próximo ya es de otro día y la entrega se corre de nuevo (fila 8), gastando uno.

**Destrabar un intento**

42. Dado un intento cuya entrega más nueva **por hora de creación** es `FAILED`, cuando el docente la repite, entonces se
    corrige el mismo commit como otra entrega, sin gastar las 5 del alumno; la quinta repetición, 409. Con cualquiera en
    cola o con nota, 409, también si el docente repitió primero y el alumno entregó después. Un docente de solo lectura
    o un alumno, 403. Dos docentes a la vez, o un docente y el alumno a la vez, dejan **una sola** entrega en cola.
43. Dado un intento sin repeticiones y su alumno retirado, cuando el docente pide repetir, entonces no corre nada, el
    intento queda cancelado, sin nota y con la vida liberada, y la cohorte se puede archivar. Si después se deshace el
    retiro, el alumno vuelve con su condición final, el intento sigue cancelado y repetir es 409. Si vuelve a cursar justo
    entre que se lo mira y se cancela, 409, sin cambiar nada, y no 500.
44. Dadas dos entregas seguidas, por hora de creación, en `FAILED` con `KILLED_AFTER_START`, cuando el alumno entrega otra
    vez, entonces no se crea otra ni corre nada, y el intento sigue en corrección; el docente sí la puede repetir. Con
    una sola, o con una falla por otro motivo en el medio, el alumno puede.
45. Dado un intento que se cierra mientras un docente pide repetir, entonces la repetición, con el espacio ya bloqueado, lo
    ve cerrado: 409, sin entrega nueva ni trabajo en la cola.

**Lo que se ve**

33. Dado un alumno con la corrección visible, cuando una suite no se contó por cantidad distinta y otra porque
    no terminó, entonces ve lo mismo en las dos (0 y `counted: false`), y en la respuesta no hay
    cantidades, motivos, notas ni que hubo un control.
34. Dado un docente, entonces ve por suite cuántas pruebas corrieron, cuántas se esperaban y el motivo; y el
    motivo de una entrega `FAILED`. (2.ª) Y las notas con archivo y línea, sin las que la solución también tiene en
    ese archivo.
35. (2.ª) Dado un desafío con entregas, cuando el docente pide las que conviene mirar, entonces recibe las que
    tienen notas, una suite con otra cantidad o quedaron `FAILED`, de la más nueva a la más vieja, paginadas.
36. Dado un práctico con nota, cuando el personal pide sus entregas, los resultados del desafío o el intento, entonces
    las tres respuestas traen `gradeNotice: "ORIENTATIVE"`. Un teórico, un práctico sin nota y las respuestas del
    alumno no lo traen.

**La solución no sale**

37. Dado el circuito completo, entonces ningún archivo de `tests/` está en el repositorio del alumno, ni en
    `GET …/workspace`, ni en `GET …/submissions`, ni en el proyecto que corre con su código.
38. Dada una referencia de prueba de la solución de otra organización, mal formada o desconocida, entonces
    `GradingSources.open` lanza `IOException`; la de una entrega nunca da la solución como código.

## Preguntas para el dueño

Ninguna frena las tareas que se pueden hacer ya. Mientras no conteste, vale la recomendación.

1. **¿Qué hace el docente si mira el código y no está de acuerdo con la nota?** Hoy, nada. Lo resuelve la primera
   entrega de `docs/specs/challenges-notas/`, que espera la aprobación del dueño. Recomendación: aprobarla y tenerla
   antes de usar prácticos que deciden una aprobación.
2. **¿Se le dice al alumno que la nota puede ser revisada?** Recomendación: sí, un texto igual para todos
   ("Nota automática. Tu docente puede revisar el código."), sin contar cómo.
3. (2.ª) **¿El aviso de las notas del código llega también por la campana?** Recomendación: no. Alcanza la lista "para
   mirar"; una campana por entrega se lee como denuncia.
