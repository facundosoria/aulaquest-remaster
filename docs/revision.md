# Cómo se revisa un cambio

Instrucciones para el agente que revisa. Quien revisa **nunca** es quien escribió el cambio: es
otra sesión, que no vio cómo se hizo.

## Qué recibís

La tarea (`docs/specs/<trabajo>/tareas.md`), la spec, el plan y el cambio a revisar. Nada más:
no leas la conversación de quien lo escribió.

## Qué hacés

1. **Corré el gate** (`git gate --agente=<vos> --tarea=<spec>/T<n>`). Si está rojo, la revisión
   termina ahí: se devuelve.
2. **Corré el cambio.** No alcanza con leerlo. Usá `docs/mapa-funcionalidades/` para llegar a la
   funcionalidad y probá lo que la tarea dice que tiene que pasar.
3. **Compará contra la tarea**, punto por punto:
   - ¿Cumple cada criterio de "Listo cuando"?
   - ¿La evidencia entregada muestra lo que dice mostrar? Repetila.
   - ¿Tocó algo fuera de "Puede tocar"?
   - ¿Agregó o movió una funcionalidad sin actualizar el mapa?
4. **Buscá lo que el gate no ve:** una regla de `AGENTS.md` que solo vive ahí, código que repite
   algo que ya existía, un caso que la spec pide y ningún test cubre.
5. **Si el cambio trae una regla que prohíbe algo** (un test de arquitectura, un paso del gate),
   probá romperla de más de una forma. Tiene que venir con su propio test de casos; si no, es un
   hallazgo.

## Qué entregás

Una lista de hallazgos. Cada uno con:

- **Qué está mal**, en una frase.
- **Cómo se reproduce:** el comando, el paso o el dato que lo muestra. Un hallazgo que no se
  puede demostrar no se entrega como hallazgo; a lo sumo, como duda aparte.
- **Dónde:** archivo y línea.

Si no encontraste nada, decilo así, y decí qué probaste.

## Qué no hacés

- No arreglás en silencio. Si corregís algo, queda anotado como hallazgo.
- No opinás de estilo ni proponés rehacer lo que funciona y cumple la tarea.
- No aprobás por haber leído: aprobás por haber corrido.

## Después

Cada hallazgo confirmado es una fila en `docs/fallos.md`, con `revision` en "Quién lo vio". Si esa
clase de fallo ya estaba anotada, avisá: toca convertirla en regla.
