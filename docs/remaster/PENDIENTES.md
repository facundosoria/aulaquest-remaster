# Qué falta y cómo seguir

Al 2026-12-25. Para quien se suma o retoma el trabajo. Quien termina algo de acá borra su fila en el mismo pull request.

- El plan y las decisiones: [`PLAN.md`](PLAN.md) (las decisiones numeradas están en §11).
- Las reglas para trabajar: [`AGENTS.md`](../../AGENTS.md).
- Dónde está cada funcionalidad y cómo probarla: [`mapa-funcionalidades`](../mapa-funcionalidades/README.md).

## Dónde estamos

| Parte | Estado |
|---|---|
| Backend (`backend/`) | Andan cuentas, cursos, material, desafíos teóricos, camino, notas, economía, tienda, comunidad, avisos, chat y reportes |
| Front (`frontend/app`, modo monolito) | Conectado a todo eso. Faltan los textos (abajo, n.º 1) |
| Desafíos prácticos | **No se pueden usar:** solo está escrita la conexión con GitHub |
| IA | Está el tutor del intento práctico, sin probar con un proveedor real. Apagada si no se configura |
| Producción | Preparada en `despliegue/` y [`despliegue.md`](../despliegue.md). Nunca se corrió en un servidor |

Se recorrió en el navegador una cursada completa, de crear la materia a archivar el curso, con los cuatro roles.

## Levantarlo en tu máquina

Hace falta Java 21, Node 22 o más y Docker prendido. En PowerShell, `.\mvnw.cmd` en lugar de `./mvnw`.

```
# 1. Backend: http://localhost:8080
cd backend
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local

# 2. Librería visual (una sola vez), en otra terminal
cd frontend/ui-kit
npm ci --ignore-scripts
npm run build

# 3. Front: http://localhost:4200/o/demo/login
cd frontend/app
npm ci --install-links --ignore-scripts
node scripts/patch-monaco-codicon-font.mjs
npm run dev:monolith
```

**No saques `--ignore-scripts`:** sin eso, la instalación del front cambia los hooks de git del repo por los suyos y el push deja de pasar por
el gate.

Las cuentas de prueba están en el [mapa](../mapa-funcionalidades/README.md) y en `iniciar-sesion.md`. Los correos no salen de la máquina: se leen en
`http://localhost:8025`.

Las instrucciones de `frontend/app/README.md` son del sistema viejo.

## Para mandar un cambio

1. Rama desde `develop`, push de esa rama y pull request contra `develop`. A `main` solo pasa el dueño.
2. Antes, `git gate` en verde y con todo commiteado. GitHub Actions está apagado: **el gate de tu máquina es el único control.**
3. El push se frena sin la lista privada `.git/agent-kit/privado/datos-reales.txt`. No está en el repo: pedísela al dueño.
4. **El gate no compila ni prueba el front.** Si tocás `frontend/`, compilá con `npx ng build --configuration monolith`, corré sus tests y
   contá en el pull request qué probaste en el navegador.
5. Si el push trae solo un merge, el gate puede saltear el backend: corré `git gate` a mano después de traer `develop`.
6. Revisá que no haya dos migraciones con la misma versión. La última es `V202612251210`.

## Lo que falta, en orden

### 1. Para poder desplegar

| Qué | Estado | Dónde mirar |
|---|---|---|
| Textos del front en los tres idiomas | Hechos y probados en la rama `tarea/front-textos`. Esperan que el gate deje de tomar "mil millones", escrito con puntos, por una IP (rama `tarea/gate-ip-miles`; la mergea el dueño). Sin ellos se ven claves como `auth.monolith.accounts.title` | `docs/specs/front-monolito`, T40 |
| Elegir servidor, dirección, HTTPS, correo y copias | Decide el dueño | [`despliegue.md`](../despliegue.md), "Lo que tenés que decidir" |
| Migraciones que entran fuera de orden | Decide el dueño: permitirlas o exigir orden. Hoy, en producción, la aplicación no arrancaría | `PLAN.md` §11 n.º 893 |
| Primera instalación en un Linux real | Sin hacer. Probar correo, certificado, copia, restauración y vuelta atrás | [`despliegue.md`](../despliegue.md) |
| Pasar `develop` a `main` | Falta que el dueño lea los pull requests de riesgo alto | Zonas de lectura completa de `AGENTS.md` |

### 2. Desafíos prácticos

Es lo más grande que falta. Va en este orden, porque cada paso necesita el anterior:

| Paso | Qué es | Tarea |
|---|---|---|
| 1 | Probar la conexión con una organización y una App de GitHub **de prueba**. Las crea el dueño | `practical/T5b` |
| 2 | Que el docente cargue el contenido de un práctico | `practical/T6` |
| 3 | Probar la solución del docente antes de publicar | `grading-confianza/T9` |
| 4 | Repositorio del alumno, entrega y nota | `practical/T7` a `T9` |
| 5 | Repetir en Linux nativo las pruebas del corrector | `grading-confianza/T8` |
| 6 | Comparar entregas, destrabar un intento y circuito completo | `grading-confianza/T10`, `T11`, `T14`, `T12`; `grading/T8` |
| 7 | Pantallas del front para todo lo anterior | sin spec |

**El corrector (`grader/`) no se prende en producción hasta cerrar `grading-confianza/T12`** (`PLAN.md` §11 n.º 616). Corrige solo Java.

### 3. Cosas empezadas

| Qué | Estado | Dónde mirar |
|---|---|---|
| Avisar en la campana cuando cambian los términos | Escrito, en la rama `tarea/terminos-t6`, que está solo en la máquina del dueño. Falta su sí para cambiar un test que cuenta los tipos de aviso (de 13 a 14) | `identity-terminos/T6` |
| Tutor de IA con un proveedor real | Sin probar. Antes, el dueño decide si los textos de los alumnos pueden salir y a qué proveedor | `docs/specs/ai/tareas.md`, "Lo que queda pendiente" |
| Lecturas del camino | El alumno abre el material, pero no se puede marcar como leído | `docs/specs/roadmap/spec.md`, `roadmap-lecturas` |

### 4. Arreglos chicos

| Qué pasa | Dónde |
|---|---|
| El front hace tres pedidos a direcciones viejas que dan 404. No se vio que rompan nada | `/api/roadmap/courses/:id/challenges` (foro), `/api/llm/v1/help/features` (alumno), `/api/market/courses/catalog/summary` (docente) |
| "Legajo" queda en español en inglés y portugués, cuando el alumno no tiene nombre | `enrollments.adapter.ts` y `roster.adapter.ts` |
| La planilla no enlaza al intento anulado | `GradesheetService.java` |
| Una imagen o descarga abierta con la sesión vencida no la renueva | `docs/specs/front-monolito/tareas.md`, T16 |
| Tests del front que ya fallaban antes de conectar el monolito | `courses.service`, `cohort-ai-credits-page`, `course-cohort-form-modal`, `problem-details.model`, `password-scorer` y varios de `roadmap` |
| La evidencia de cada tarea del front está en su pull request, no en la spec | tabla de `docs/specs/front-monolito/tareas.md` |

### 5. Más adelante

- **Limpieza:** borrar `services/`, `libs/`, `clients/` y `platform/` cuando ya no hagan falta como referencia. No se modifican; borrarlos sí
  pasa el gate.
- **Front:** reestructura y rediseño, en pausa (`PLAN.md` §7, etapas 6 y 7).
- **Funciones del sistema viejo que quedaron afuera:** cada spec las lista en "Fuera de alcance". Las más grandes son insignias, rachas y
  ranking (`roadmap`), moderadores, búsqueda y adjuntos (`community`), y el resto de la IA (`ai`). Lo que estaba detrás de una opción
  apagada, en [`flags-del-viejo.md`](flags-del-viejo.md).

## Preguntas abiertas para el dueño

No las decidas por tu cuenta: cambian lo que hace la plataforma.

| Pregunta | Recomendación |
|---|---|
| ¿El docente puede deshacer el rechazo de una inscripción? Hoy no hay salida (`PLAN.md` §11 n.º 55 y 584) | Sí |
| ¿Un gestor sin papel en un curso puede verlo? Hoy recibe 403, aunque puede activarlo | Que lo vea, sin editar |
| ¿Se puede invitar alumnos antes de abrir la inscripción? | No |
| ¿Un desafío obligatorio archivado deja al alumno "en curso"? | No |
| ¿Se suma el front al gate? | Sí, cuando compile en un tiempo razonable |
| Lo que quedó de la auditoría del sistema viejo | [`auditoria-flags.md`](auditoria-flags.md), "Preguntas para el dueño" |

## Antes de producción, por seguridad

- Cambiar toda clave del sistema viejo que todavía se use en algún lado: ninguna pasa al nuevo.
- Generar claves nuevas para la sesión y para el chat, y guardarlas fuera del servidor: sin la del chat, los mensajes no se pueden leer.
- Dejar andando la copia diaria y **probar restaurarla**.
- Si el proxy del HTTPS está en otra máquina, poner su dirección en `AULAQUEST_PROXY_EXTERNO`; si no, los límites por IP toman a todos los
  usuarios como uno solo.
