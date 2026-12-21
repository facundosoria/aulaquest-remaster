# Tareas: <nombre del trabajo>

Las tareas se cortan por funcionalidad de punta a punta, no por capa: T1 deja algo que funciona
y se puede probar. Se detallan las próximas; las lejanas pueden quedar solo con título hasta que
les toque.

Cada tarea tiene que poder dársela a un agente que no sabe nada más que lo que dice acá, la spec
y el plan. Dos tareas sin dependencia entre sí no pueden tocar los mismos archivos.

## T1 — <título>

- **Depende de:** <ninguna | T…>
- **Puede tocar:** <carpetas o archivos>
- **No puede tocar:** <lo que queda afuera, sobre todo lo que toca otra tarea en paralelo>
- **Riesgo:** <bajo | alto>, con el motivo. Es alto si no se deshace con un revert (datos,
  borrados, contratos que otros ya usan) o si toca una zona de lectura completa del `AGENTS.md`.
  Sin dato es alto.
- **Qué hacer:** <el cambio, con referencia al contrato del plan>
- **Listo cuando:** <criterios de la spec que cubre + `git gate` en verde>. Lo fija quien
  planifica; quien implementa no lo edita.
- **Evidencia:** <un estado por criterio (`comprobado`, `no hecho`, `no pude comprobar`, con el
  motivo), lo que lo muestra sin releer el código (salida del comando, captura, valor guardado) y
  el recibo del gate (`git gate --recibo`). "Funciona" no es evidencia.>

## T2 — <título>

- **Depende de:** T1
- **Puede tocar:**
- **No puede tocar:**
- **Riesgo:**
- **Qué hacer:**
- **Listo cuando:**
- **Evidencia:**
