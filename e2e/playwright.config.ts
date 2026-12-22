import { defineConfig } from '@playwright/test';

/**
 * Las pruebas corren contra el backend local ya levantado (perfil `local`, que trae la
 * organización `demo` y un usuario por rol).
 *
 * Variables, con el valor que sirve para `docker compose up -d`:
 * - `AULAQUEST_URL` (`http://localhost:8080`) y `AULAQUEST_MAILPIT_URL` (`http://localhost:8025`).
 * - `AULAQUEST_PG_CONTAINER` (`aulaquest-postgres`): algunas pruebas preparan por SQL lo que la API no puede.
 * - `AULAQUEST_GRADING_WORKER_TOKEN`: la misma con la que arrancó la app; sin ella se saltea una prueba.
 *
 * Primero corre el proyecto `sesiones`, que entra una vez con cada cuenta local y guarda la sesión.
 * Las pruebas la reutilizan: ninguna vuelve a pasar por el login.
 */
export default defineConfig({
  outputDir: 'test-results',
  reporter: 'list',
  forbidOnly: true,
  // Con cinco escrituras con oyente a la vez la aplicación se traba (ver `tests/concurrencia.spec.ts`).
  // Cuando eso se arregle, se puede sacar este tope.
  workers: 4,
  use: {
    baseURL: process.env.AULAQUEST_URL ?? 'http://localhost:8080',
  },
  projects: [
    { name: 'sesiones', testDir: '.', testMatch: 'sesiones.setup.ts' },
    { name: 'pruebas', testDir: 'tests', testIgnore: 'concurrencia.spec.ts', dependencies: ['sesiones'] },
    { name: 'al-final', testDir: 'tests', testMatch: 'concurrencia.spec.ts', dependencies: ['pruebas'] },
  ],
});
