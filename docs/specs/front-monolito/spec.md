# Front actual contra el monolito

## Problema

El front (`frontend/app`) habla con los microservicios viejos. El monolito (`backend/`) tiene las
reglas migradas, pero desde el navegador no se puede recorrer una cursada: para probar algo hay que
llamar a los endpoints a mano, y el dueño no puede ver el sistema funcionando.

## Qué se quiere lograr

Que administrador, gestor, docente y alumno recorran en el front actual, contra el monolito, lo que
el monolito ya resuelve: entrar, armar un curso, cargar material y preguntas, rendir un desafío
teórico, ver el resultado, el camino, la billetera, la tienda, la comunidad y los avisos. Sin
rediseñar ni reestructurar pantallas. El front sigue sirviendo igual contra los microservicios.

## Dos modos

El modo se elige al compilar: la configuración `monolith` de `angular.json` cambia
`core/monolith/monolith-mode.ts` por `monolith-mode.on.ts`.

- **Modo viejo (por defecto).** Se compila, se sirve y se comporta como hoy. Ninguna tarea puede
  cambiar un pedido, una ruta o una pantalla de este modo. Lo compartido se toca detrás de la
  constante `MONOLITH`. La única excepción es un arreglo de un fallo que también tiene el modo
  viejo: una lectura ya contestada seguía compartiéndose con quien la volvía a pedir
  (`in-flight-get-dedupe.interceptor.ts`). Va en su propio pull request, con su test (T38).
- **Modo monolito.** Un interceptor contesta las rutas viejas con las del monolito (`/api/v1/...`),
  con un archivo por funcionalidad en `core/monolith/adapters/`. Las pantallas que el viejo no
  tiene (activar cuenta, inscribirse, parámetros, camino, tienda, planilla) se suman aparte.

## Qué se oculta en modo monolito y por qué

Regla: si el monolito no tiene el dato o la operación, la pantalla no lo pide y no lo muestra. No
se inventan valores ni se usan datos simulados. Lo que falta del lado del monolito se comprobó
buscando sus controllers en `backend/` en `develop` al 2026-12-25.

| Se oculta o no se pide | Por qué |
|---|---|
| Entrar con Google y vincular la cuenta | El monolito no tiene ese inicio de sesión |
| Espacio `platform` y búsqueda pública de la organización (se muestra su identificador, sin logo ni color) | No hay endpoint público de organizaciones |
| Ranking y asistencia (tarjeta de inicio y pantallas) | No hay endpoints |
| Chat o agente de IA del curso, clave de IA del alumno y créditos de IA | El monolito solo tiene el tutor del intento práctico, los ajustes y el consumo |
| Telemetría de integridad al rendir | No hay endpoint que la reciba |
| Subastas, cofres, metas, rebajas e historial de XP en tienda y billetera | No existen en `economy` ni en `market` |
| Insignias, trabajos de recuperación y progreso por nodo del camino | No hay endpoints |
| Lista de entregas y pestañas de resumen del curso | No hay endpoints con esa forma |
| Avisos manuales y motor de reportes del panel docente | `reporting` tiene panel, alertas y umbrales, no esos dos |
| Botón del modo aventura 3D para docentes y administradores | Se reemplaza por "Desafíos" y "Camino" |

## Fuera de alcance

- Cambiar `backend/`. Si una pantalla necesita algo que no existe, se oculta y se anota.
- Rediseñar, mover carpetas o partir archivos grandes del front (etapas 6 y 7 de `PLAN.md`).
- Sumar el front al gate. Hoy `scripts/gate.pasos` no compila ni prueba `frontend/`: cada tarea
  trae su evidencia a mano.
- Arreglar los tests del front que ya fallaban antes de este trabajo.

## Criterios de aceptación

1. Dado el modo viejo, cuando se compila y se corren sus tests, entonces compila y no falla ningún
   test que antes pasaba.
2. Dado un usuario de cualquier rol, cuando entra, recarga la página y sale en modo monolito,
   entonces la sesión se mantiene, se cierra y no aparecen errores por pedidos posteriores.
3. Dado un administrador, cuando invita cuentas, cambia parámetros y ajustes y publica los
   términos, entonces la persona invitada activa su cuenta y acepta los términos.
4. Dado un alumno con el código de un curso, cuando se registra o se inscribe, entonces el curso
   aparece en "Mis cursos".
5. Dado un docente, cuando crea y activa un curso, suma secciones, enlaces y archivos y administra
   a sus participantes, entonces el alumno ve ese material.
6. Dado un docente con preguntas en el banco, cuando publica un desafío teórico y el alumno lo
   rinde, entonces el alumno ve el resultado, sus vidas y lo que ganó, y el docente puede corregir
   o anular el intento.
7. Dado un curso con camino, cuando entran docente y alumno, entonces lo editan y lo recorren.
8. Dado un alumno con monedas, cuando compra una oferta del curso, entonces la ve en su inventario
   y baja su saldo.
9. Dado un curso, cuando sus miembros usan la comunidad, el chat y la campana, entonces ven lo que
   los otros escribieron y la moderación atiende los reportes.
10. Dado un docente, cuando abre la planilla, el progreso, el panel y las alertas, entonces ve los
    datos del monolito.
11. Dado el modo monolito, cuando se recorren las pantallas de los criterios 2 a 10, entonces no
    hay pedidos que contesten 404 ni controles que lleven a una pantalla sin terminar.
12. Los textos nuevos existen en español, inglés y portugués.

## Dudas abiertas

- Ninguna que cambie el diseño. Queda para el dueño cuándo sumar el front al gate.
