# Plan: front actual contra el monolito

## Enfoque

No se reescriben las pantallas. Se traduce en un solo punto: un interceptor responde cada ruta
vieja con una o varias del monolito y devuelve la forma que la pantalla ya espera. Lo que no tiene
traducción se oculta (tabla de la spec). Así el modo viejo no cambia y borrar el adaptador, cuando
el front use el cliente generado (etapa 6), no toca las pantallas.

El trabajo ya está hecho y probado en una rama de integración (`tarea/front-primer-tramo`). Las
tareas lo llevan a `develop` en pull requests de unas 400 líneas de código (tests y traducciones se
cuentan aparte), en orden, cada uno compilando solo en los dos modos.

## Contratos

- **Modo:** `MONOLITH` (`core/monolith/monolith-mode.ts`).
- **Adaptador:** `AdapterRoute` (`core/monolith/adapter.ts`): método, ruta vieja y función que
  devuelve la respuesta. Se suman en `adapters/index.ts`; gana la primera ruta que coincide.
- **Errores:** el `ProblemDetail` del monolito se traduce a la forma vieja
  (`core/monolith/problem.ts`).
- **Permisos de pantalla:** una sola tabla por rol (`adapters/permissions.ts`). Solo decide qué se
  muestra; quién puede llamar lo sigue decidiendo el backend.
- **Endpoints:** los de `backend/` en `develop`. Registrarse con código usa
  `POST /api/v1/auth/registration`, que al 2026-12-25 todavía no está en `develop` (T3 lo espera).

## Qué se toca

| Parte | Cambio |
|---|---|
| `frontend/app/src/app/core/monolith/` | Modo, interceptor, errores y adaptadores (nuevo) |
| `frontend/app/src/app/features/*/monolith/` | Pantallas que el front viejo no tiene (nuevo) |
| Archivos existentes del front | Rutas y controles detrás de `MONOLITH` |
| `frontend/app/src/assets/i18n/` | Claves nuevas en los tres idiomas |
| `frontend/app/angular.json`, `proxy.conf.monolith.cjs` | Configuración de compilación |
| `docs/mapa-funcionalidades/` | La pantalla de cada funcionalidad que se conecta |

Orden de entrega: T1 deja la configuración sin cambiar nada; desde T2 se puede entrar; cada tarea
siguiente suma pantallas. Con el tope de 4 pull requests abiertos van de a tandas.

## Cómo se verifica

En cada tarea, desde `frontend/app`:

```
npx tsc -p tsconfig.app.json --noEmit && npx tsc -p tsconfig.spec.json --noEmit
npx ng build
npx ng build --configuration monolith
npx ng test --watch=false --include=<specs tocados y vecinos>
npx eslint <archivos tocados>
```

Los tests en rojo se comparan contra la base (`472bfdfa` ya tenía 45 archivos fallando), no contra
cero. `npx eslint src` entero se queda sin memoria: se pasa por archivos.

| Criterio de la spec | Verificación |
|---|---|
| 1 | Compilación y tests del modo viejo en cada tarea |
| 2 a 10 | Recorrido en el navegador contra la app levantada, por rol, con cuentas de prueba |
| 11 | Consola y red del navegador durante el recorrido |
| 12 | `core/i18n/dictionaries.spec.ts` |

## Riesgos

- El gate da verde sin mirar el front. Se nota solo si la tarea no trae su evidencia: sin ella no
  se mergea.
- Los pasos intermedios del corte no se compilaron: el orden se comprobó leyendo imports y claves.
  Cada tarea compila antes de abrir su pull request.
- Un cambio en un endpoint del monolito rompe su adaptador sin que ningún test del gate lo vea.
- El bundle inicial supera el presupuesto de 2 MB de `angular.json` (2,45 MB en modo viejo). No se
  comparó contra `develop`.
