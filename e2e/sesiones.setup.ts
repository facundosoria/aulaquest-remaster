import { expect, test as preparar } from '@playwright/test';
import { CLAVE, CUENTAS, sesionDe, type Cuenta } from './roles';

// Entra por la API, sin navegador: es lo más rápido y no depende de que exista la pantalla de login.
for (const cuenta of Object.keys(CUENTAS) as Cuenta[]) {
  preparar(`guardar la sesión de ${cuenta}`, async ({ request }) => {
    const { organizacion, email } = CUENTAS[cuenta];
    const respuesta = await request.post('/api/v1/auth/login', {
      data: { organization: organizacion, email, password: CLAVE },
    });
    expect(respuesta.status(), await respuesta.text()).toBe(200);

    await request.storageState({ path: sesionDe(cuenta) });
  });
}
