import { expect, test } from '@playwright/test';
import { createServer, type Server } from 'node:http';
import { armarCurso, armarDesafio, clientes, ok, rechaza, sinSesion, sql, type Json } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/ia.md`, con un proveedor de mentira que levanta esta prueba. La app tiene que haber
 * arrancado apuntando ahí:
 *
 *   AULAQUEST_AI_PROVIDER=openai-compatible  AULAQUEST_AI_BASE_URL=http://localhost:18099/v1
 *   AULAQUEST_AI_MODEL=modelo-de-mentira     AULAQUEST_AI_USD_PER_1K_TOKENS=0.01
 *   AULAQUEST_AI_API_KEY=<cualquiera, inventada>
 *
 * y las mismas variables se le pasan a Playwright. Sin ellas se saltea.
 */
const DIRECCION = process.env.AULAQUEST_AI_BASE_URL ?? '';
const LLAVE = process.env.AULAQUEST_AI_API_KEY ?? '';
const RESPUESTA = 'Mirá qué devuelve tu método con una lista vacía.';

const recibidos: Array<{ ruta?: string; autorizacion?: string; cuerpo: Json; texto: string }> = [];
let proveedor: Server | undefined;

test.skip(!DIRECCION.startsWith('http://localhost:') || !LLAVE, 'La app no arrancó con el proveedor de IA de mentira.');

test.beforeAll(async () => {
  proveedor = createServer((pedido, respuesta) => {
    let texto = '';
    pedido.on('data', (parte) => (texto += parte));
    pedido.on('end', () => {
      const cuerpo = JSON.parse(texto);
      recibidos.push({ ruta: pedido.url, autorizacion: pedido.headers.authorization, cuerpo, texto });
      const falla = cuerpo.messages.at(-1).content.includes('FALLA');
      respuesta.writeHead(falla ? 500 : 200, { 'Content-Type': 'application/json' });
      respuesta.end(JSON.stringify({
        choices: [{ message: { content: RESPUESTA }, finish_reason: 'stop' }],
        usage: { prompt_tokens: 120, completion_tokens: 15 },
      }));
    });
  });
  await new Promise<void>((listo) => proveedor!.listen(Number(new URL(DIRECCION).port), listo));
});

test.afterAll(() => {
  proveedor?.closeAllConnections();
  proveedor?.close();
});

test('tutor: apagado, prendido, cuenta el uso, y una falla del proveedor no gasta el cupo', async () => {
  const c = await clientes('administrador', 'docente', 'alumno', 'alumno2', 'ajeno_administrador');
  const curso = await armarCurso(c.docente, c.alumno, c.alumno2);
  const desafio = await armarDesafio(c.docente, curso.cohorte);
  const intento = await ok(c.alumno.post(`/api/v1/challenges/challenges/${desafio.id}/attempts`), 201);
  const ruta = `/api/v1/ai/tutor/attempts/${intento.id}/messages`;
  const preguntar = (message: string, quien = c.alumno) => quien.post(ruta, { data: { message } });
  const antes = await ok(c.administrador.get('/api/v1/ai/settings'));
  const ajustar = (enabled: boolean) => ok(c.administrador.put('/api/v1/ai/settings', {
    data: { enabled, tutorEnabled: enabled, limits: antes.limits },
  }));

  try {
    await ajustar(true);
    await rechaza(preguntar('¿Por qué falla?'), 409, 'tutor-not-available');
    // Publicar un práctico pide GitHub conectado: se cambia el tipo de este, que ya tiene un intento abierto.
    sql(`update challenges_challenge set kind = 'PRACTICAL' where id = '${desafio.id}'`);
    await ajustar(false);
    await rechaza(preguntar('¿Por qué falla?'), 403, 'ai-disabled');
    expect(recibidos).toHaveLength(0);
    await ajustar(true);

    const primera = await ok(preguntar('¿Por qué falla mi método?'));
    expect(primera.reply.text).toBe(RESPUESTA);
    const pedido = recibidos.at(-1)!;
    expect(pedido.ruta).toBe('/v1/chat/completions');
    expect(pedido.autorizacion).toBe(`Bearer ${LLAVE}`);
    expect(pedido.cuerpo.messages.at(-1).content).toContain('¿Por qué falla mi método?');
    // Al proveedor no le llega quién pregunta.
    for (const dato of ['alumno@demo.test', intento.id, curso.cohorte]) {
      expect(pedido.texto).not.toContain(dato);
    }

    await rechaza(preguntar('FALLA'), 503, 'ai-unavailable');
    const segunda = await ok(preguntar('¿Y con una lista vacía?'));
    expect(segunda.remainingInChallenge).toBe(primera.remainingInChallenge - 1);
    const conversacion = await ok(c.alumno.get(ruta));
    expect(conversacion.items.map((turno: Json) => turno.text)).toEqual(
      ['¿Por qué falla mi método?', RESPUESTA, '¿Y con una lista vacía?', RESPUESTA]);

    await rechaza(preguntar('hola', c.alumno2), 404);
    await rechaza(preguntar('hola', c.docente), 403);
    await rechaza(preguntar(''), 400);
    await rechaza(c.alumno.get('/api/v1/ai/settings'), 403);

    const hoy = new Date().toISOString().slice(0, 10);
    const uso = await ok(c.administrador.get(`/api/v1/ai/usage?from=${hoy}&to=${hoy}`));
    expect(JSON.stringify(uso)).not.toContain('lista vacía');
    expect((uso.items ?? uso).reduce((n: number, dia: Json) => n + dia.calls, 0)).toBeGreaterThanOrEqual(2);
    expect((await ok(c.ajeno_administrador.get('/api/v1/ai/settings'))).enabled).toBe(false);
    expect(JSON.stringify(await ok(c.administrador.get('/api/v1/ai/settings')))).not.toContain(LLAVE);
    await sinSesion(['get', ruta], ['post', ruta], ['get', '/api/v1/ai/settings']);
  } finally {
    await ok(c.administrador.put('/api/v1/ai/settings', {
      data: { enabled: antes.enabled, tutorEnabled: antes.tutorEnabled, limits: antes.limits },
    }));
  }
});
