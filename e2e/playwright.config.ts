import { defineConfig } from '@playwright/test';

/**
 * Las pruebas corren contra el backend local ya levantado (perfil `local`, que trae la
 * organización `demo` y un usuario por rol).
 *
 * Primero corre el proyecto `sesiones`, que entra una vez con cada rol y guarda la sesión.
 * Las pruebas la reutilizan: ninguna vuelve a pasar por el login.
 */
export default defineConfig({
  outputDir: 'test-results',
  reporter: 'list',
  forbidOnly: true,
  use: {
    baseURL: process.env.AULAQUEST_URL ?? 'http://localhost:8080',
  },
  projects: [
    { name: 'sesiones', testDir: '.', testMatch: 'sesiones.setup.ts' },
    { name: 'pruebas', testDir: 'tests', dependencies: ['sesiones'] },
  ],
});
