import { expect } from '@playwright/test';
import { cliente, ok } from './api';

/** La casilla de desarrollo (Mailpit, de `backend/compose.yaml`): recibe todo y no entrega nada. */
const CASILLA = process.env.AULAQUEST_MAILPIT_URL ?? 'http://localhost:8025';

/** El texto del último correo a esa dirección que cumple el patrón. */
export async function delCorreo(para: string, patron: RegExp, distintoDe?: string): Promise<string> {
  const http = await cliente();
  let hallado = '';
  await expect(async () => {
    const { messages } = await ok(http.get(`${CASILLA}/api/v1/search`, { params: { query: `to:${para}` } }));
    for (const mensaje of messages) {
      const { Text } = await ok(http.get(`${CASILLA}/api/v1/message/${mensaje.ID}`));
      const valor = patron.exec(Text)?.[1];
      if (valor && valor !== distintoDe) {
        hallado = valor;
        return;
      }
    }
    expect(hallado, `sin correo para ${para}`).not.toBe('');
  }).toPass({ timeout: 15_000, intervals: [100, 200, 300, 500] });
  await http.dispose();
  return hallado;
}
