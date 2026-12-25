# Parámetros

Ver los valores que configuran el juego en la organización propia (XP, monedas, vidas, intentos,
curva de niveles…), cambiarlos con un motivo, ver su historial y volver al valor de fábrica.

## Partes

- Listar el catálogo con el valor vigente: `GET /api/v1/administration/parameters`
  (`?kind=COURSE` o `?kind=SYSTEM` para filtrar). Ordenado por clave, sin paginar.
- Ver uno: `GET /api/v1/administration/parameters/{key}`.
- Los de curso, con su valor vigente: `GET /api/v1/administration/parameters/course-defaults`.
- Cambiar uno: `PUT /api/v1/administration/parameters/{key}` con `{value, reason?}`.
- Volverlo a fábrica: `DELETE /api/v1/administration/parameters/{key}`.
- Historial: `GET /api/v1/administration/parameters/{key}/history?page=0&size=20`.
- Validar un valor sin guardarlo: `POST /api/v1/administration/parameters/{key}/validate` con
  `{value}`.
- Desde otro módulo: `administration.spi.Parameters` (`effective(key, tipo)` y
  `courseDefaults()`), con las claves de `ParameterKeys`. Lee la organización del hilo.

## Cómo se llega

Pantalla (modo monolito): Los parámetros se editan en `/admin/parameters`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Endpoint | Permiso | Quién lo tiene |
|---|---|---|
| Listar, ver, valores de curso y validar | `administration.parameters.read` | Administrador y docente |
| Cambiar, volver a fábrica e historial | `administration.parameters.write` | Administrador |

Código: `backend/.../administration` (`ParameterController`, `ParameterService`, reglas en
`domain/rules/ParameterRules`). El catálogo lo siembra
`db/migration/administration/V202612191500__administration_parametros.sql`.

## Cómo se prueba

Después de entrar como `admin@demo.test` guardando las cookies en `admin.jar`:

```
curl -b admin.jar -X PUT http://localhost:8080/api/v1/administration/parameters/PAR-13 \
  -H 'Content-Type: application/json' -d '{"value":5,"reason":"Prueba"}'
curl -b admin.jar 'http://localhost:8080/api/v1/administration/parameters/PAR-13/history'
curl -b admin.jar -X DELETE http://localhost:8080/api/v1/administration/parameters/PAR-13
```

Los tests que la recorren son `ParametrosIT` (API, permisos, aislamiento, el puerto y cambios a la
vez) y `ParameterRulesTest` y `ParameterValueTest` (reglas, sin base): desde `backend/`,
`./mvnw verify -Dmodulo=administration`.

## Qué prueba que funciona

- Una organización nueva ve los 24 parámetros con el valor de fábrica y versión 1; `PAR-10`,
  `PAR-11`, `PAR-24` y `PAR-27` vienen con `editable: false`.
- `PUT` de `PAR-13` a 5 responde 200 con `value: 5` y `version: 2`; el historial muestra la
  versión 2 (valor, `previousValue: 3`, motivo, quién y cuándo) y después la 1 (el de fábrica).
- `DELETE` responde el valor de fábrica con una versión más, y el historial suma una fila con
  motivo `OVERRIDE_REMOVED`. Otra vez `DELETE` responde 409.
- Un valor que rompe la regla responde 400 con `errors: [{field, message}]` y la versión no cambia.
- Otra organización sigue viendo el valor de fábrica.

## Cuidados

- Los de alcance plataforma responden 403 al cambiarlos o volverlos a fábrica.
- `PAR-21`, `PAR-23` y `PAR-25` no existen (404). `SYS-*` son ajustes, no parámetros: ver
  [`ajustes.md`](ajustes.md).
- Un número en texto (`"5"`) no es un número: 400. `5.0` se acepta y se guarda como `5`.
- Repetir un `PUT` con el mismo valor deja una versión más: no hay `Idempotency-Key`.
- Dos cambios a la vez del mismo parámetro se hacen uno después del otro. Si los dos son el primer
  cambio de la organización, uno puede recibir 409 (`concurrent-modification`).
- El historial es solo para el administrador; el docente recibe 403.
