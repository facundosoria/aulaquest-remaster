import { expect, test } from '@playwright/test';
import { ROLES, USUARIOS, sesionDe } from '../roles';

for (const rol of ROLES) {
  test.describe(`como ${rol}`, () => {
    test.use({ storageState: sesionDe(rol) });

    test('la sesión guardada alcanza para que el backend sepa quién soy', async ({ request }) => {
      const respuesta = await request.get('/api/v1/auth/me');

      expect(respuesta.status()).toBe(200);
      expect((await respuesta.json()).account.email).toBe(USUARIOS[rol]);
    });
  });
}

test.describe('sin sesión', () => {
  test.use({ storageState: { cookies: [], origins: [] } });

  test('el backend no reconoce a nadie', async ({ request }) => {
    expect((await request.get('/api/v1/auth/me')).status()).toBe(401);
  });
});
