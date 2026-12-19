import { expect, test } from '@playwright/test';
import { ORGANIZACION, USUARIOS } from '../roles';

/** La casilla de desarrollo (Mailpit, de `backend/compose.yaml`): recibe todo y no entrega nada. */
const CASILLA = process.env.AULAQUEST_MAILPIT_URL ?? 'http://localhost:8025';

test.describe('correo', () => {
  test.use({ storageState: { cookies: [], origins: [] } });

  /**
   * Es la única prueba que manda un correo de verdad: los tests del backend los dejan en memoria.
   * No usa el enlace, así el alumno de `demo` conserva su clave.
   */
  test('pedir recuperar la clave deja en la casilla un correo con el enlace', async ({ request }) => {
    const desde = Date.now();
    const pedido = await request.post('/api/v1/auth/password/reset', {
      data: { organization: ORGANIZACION, email: USUARIOS.alumno },
    });
    // El backend acepta tres pedidos cada 15 minutos por email: si la prueba se corrió varias
    // veces seguidas, no hay forma de pedir otro.
    test.skip(pedido.status() === 429, 'Cupo de pedidos agotado: volver a correr en 15 minutos.');
    expect(pedido.status()).toBe(204);

    // El correo sale aparte del pedido: llega un momento después.
    let correo: { ID: string; Subject: string } | undefined;
    await expect(async () => {
      const casilla = await request.get(`${CASILLA}/api/v1/search`, { params: { query: `to:${USUARIOS.alumno}` } });
      correo = (await casilla.json()).messages.find(
        (mensaje: { Created: string }) => new Date(mensaje.Created).getTime() >= desde - 1000,
      );
      expect(correo).toBeDefined();
    }).toPass({ timeout: 15_000 });

    expect(correo!.Subject).toBe('Elegí una contraseña nueva para AulaQuest');
    const texto = (await (await request.get(`${CASILLA}/api/v1/message/${correo!.ID}`)).json()).Text;
    expect(texto).toMatch(new RegExp(`/o/${ORGANIZACION}/reset\\?token=[\\w-]{40,}`));
  });
});
