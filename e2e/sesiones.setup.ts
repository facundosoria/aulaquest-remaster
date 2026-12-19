import { expect, test as preparar } from '@playwright/test';
import { CLAVE, ORGANIZACION, ROLES, USUARIOS, sesionDe } from './roles';

// Entra por la API, sin navegador: es lo más rápido y no depende de que exista la pantalla de login.
for (const rol of ROLES) {
  preparar(`guardar la sesión de ${rol}`, async ({ request }) => {
    const respuesta = await request.post('/api/v1/auth/login', {
      data: { organization: ORGANIZACION, email: USUARIOS[rol], password: CLAVE },
    });
    expect(respuesta.status(), await respuesta.text()).toBe(200);

    await request.storageState({ path: sesionDe(rol) });
  });
}
