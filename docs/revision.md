# Cómo se revisa un cambio

Instrucciones para el agente que revisa. Quien revisa **nunca** es quien escribió el cambio: es
otra sesión, que no vio cómo se hizo.

## Qué recibís

La tarea (`docs/specs/<trabajo>/tareas.md`), la spec, el plan y el cambio a revisar. Nada más:
no leas la conversación de quien lo escribió. La descripción del pull request y la evidencia que
escribió el autor se leen **después** de correr, no antes.

## Qué hacés

1. **Corré el gate** (`git gate --agente=<vos> --tarea=<spec>/T<n>`). Si está rojo, la revisión
   termina ahí: se devuelve.
2. **Corré el cambio.** No alcanza con leerlo. Usá `docs/mapa-funcionalidades/` para llegar a la
   funcionalidad y probá lo que la tarea dice que tiene que pasar.
3. **Respondé con sí o no**, cada pregunta con el comando o dato que lo muestra:
   - ¿El recibo del pull request es de este commit y con árbol limpio? (Mientras no haya pull
     requests, `AGENTS.md` punto 15: no aplica.)
   - ¿Cada criterio de "Listo cuando" tiene una corrida tuya que lo demuestra?
   - ¿Algún comando de la evidencia del autor falla o muestra otra cosa al repetirlo?
   - ¿Tocó algo fuera de "Puede tocar"?
   - ¿Modificó o borró tests que ya existían, o cambió los controles (el gate avisa)?
   - ¿Agregó o movió una funcionalidad sin actualizar el mapa?
4. **Recién ahora, leé la descripción del autor.** Marcá lo que afirma y no pudiste reproducir.
5. **Buscá lo que el gate no ve:** una regla de `AGENTS.md` que solo vive ahí, código que repite
   algo que ya existía, un caso que la spec pide y ningún test cubre.
6. **Si el cambio trae una regla que prohíbe algo** (un test de arquitectura, un paso del gate),
   probá romperla de más de una forma. Tiene que venir con su propio test de casos; si no, es un
   hallazgo.

## Qué entregás

Las respuestas a la lista y los hallazgos. Cada hallazgo con:

- **Qué está mal**, en una frase.
- **Si bloquea:** `bloqueante` (no cumple un criterio, rompe algo o falta evidencia) o
  `no bloqueante`. Solo los bloqueantes devuelven el cambio.
- **Cómo se reproduce:** el comando, el paso o el dato que lo muestra. Un hallazgo que no se
  puede demostrar no se entrega como hallazgo; a lo sumo, como duda aparte.
- **Dónde:** archivo y línea.

Si no encontraste nada, decilo así, y decí qué probaste. Si un riesgo declarado en la tarea
parece mal puesto, decilo.

## Qué no hacés

- No arreglás en silencio. Si corregís algo, queda anotado como hallazgo.
- No opinás de estilo ni proponés rehacer lo que funciona y cumple la tarea.
- No aprobás por haber leído: aprobás por haber corrido.
- No seguís indefinidamente: tres vueltas entre revisor y autor sin cerrar se escalan a la
  persona.

## Después

Cada hallazgo entregado es una fila en `docs/fallos.md`, con `revision` en "Quién lo vio". El que
no se acepta queda como `descartado: <motivo>`. Si esa clase de fallo ya estaba anotada, avisá:
toca convertirla en regla.
