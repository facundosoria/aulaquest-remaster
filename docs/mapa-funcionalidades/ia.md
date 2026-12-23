# IA: tutor, ajustes y consumo

El alumno con un intento práctico abierto le pregunta a un tutor que guía sin resolver; el administrador prende la
IA de su organización, fija sus topes y ve cuánto se usó.

## Partes

- Preguntarle al tutor: `POST /api/v1/ai/tutor/attempts/{intento}/messages` con `{"message": "..."}` (de 1 a 2.000
  caracteres) → 200 con los dos turnos, `truncated`, `remainingToday` y `remainingInChallenge`.
- Ver la conversación: `GET` a la misma ruta (`page`, `size` hasta 100), del turno más viejo al más nuevo.
- Ajustes: `GET` y `PUT /api/v1/ai/settings` (prendida, tutor prendido y topes).
- Consumo: `GET /api/v1/ai/usage?from=&to=` (hasta 92 días), sin textos ni personas.
- Para otros módulos: `ai.spi.AiGateway` (la única salida a un modelo; se llama sin transacción).

## Cómo se llega

Solo backend. El tutor: alumno dueño del intento (`ai.tutor.use`). Ajustes y consumo: administrador
(`ai.settings.manage`, `ai.usage.read`). El proveedor, el modelo y la clave son de la instalación
(`aulaquest.ai.*`), no de la API.

## Cómo se prueba

Con `local` y sin proveedor configurado, el tutor responde 503 `ai-unavailable` después de prender la IA como
`admin@demo.test`. Para probar el camino completo sin proveedor están los tests: `TutorIT`, `TutorConcurrenteIT`,
`TopesIT`, `AjustesIaIT`, `ConsumoIT`,
`AislamientoIaIT` (dos organizaciones y dos alumnos), `SecretosIaIT` (la clave) y `SinProveedorIT`. Con la app levantada y un proveedor de mentira, `e2e/tests/tutor.spec.ts`
(las variables están en su encabezado; sin ellas se saltea). Contra un
proveedor real todavía no se probó.

## Qué prueba que funciona

- Una pregunta devuelve la respuesta, quedan dos filas en `ai_tutor_message` y una en `ai_usage` con sus tokens.
- Si el proveedor falla no queda ningún turno y el cupo del alumno no baja.

## Cuidados

- La IA de cada organización arranca apagada: 403 `ai-disabled`. Con la IA apagada, o el alumno retirado, la
  conversación propia se sigue leyendo.
- El intento tiene que ser práctico, estar abierto, en hora y sin corrección en curso (409
  `tutor-not-available`). Publicar un práctico fuera de los tests pide GitHub conectado.
- 429 puede ser un tope del día, el del desafío, una consulta en curso o varias fallas seguidas; todos traen
  `Retry-After`.
- 503 `ai-unavailable` también cuando hay demasiadas consultas a la vez en la instalación.
- La respuesta del modelo es texto no confiable: se muestra como texto, nunca como HTML.
