import { expect, test, type APIRequestContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { NADIE, armarCurso, clientes, miCuenta, ok, rechaza, sinSesion } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/chat.md` y `docs/specs/chat/spec.md`. Es el único archivo que escribe mensajes:
 * el tope de 10 cada 5 segundos es por cuenta. Por eso el tope se prueba con la cuenta del alumno de `demo2`.
 */
const M = '/api/v1/chat';

const decir = (quien: APIRequestContext, sala: string, body: string, clientMessageId?: string) =>
  quien.post(`${M}/rooms/${sala}/messages`, { data: { body, clientMessageId } });

test('sala de la cohorte: mensajes, no leídos, reportes y moderación', async () => {
  const c = await clientes('docente', 'docente2', 'administrador', 'alumno', 'alumno2', 'ajeno_administrador', 'ajeno_alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const sala = await ok(c.alumno.get(`${M}/cohorts/${cohorte}/room`));
  expect(sala.canWrite).toBe(true);
  const ruta = `${M}/rooms/${sala.id}`;
  await rechaza(c.alumno2.get(`${M}/cohorts/${cohorte}/room`), 403);
  await rechaza(c.alumno2.get(`${ruta}/messages`), 403);
  await rechaza(c.docente2.get(ruta), 403);

  const propio = randomUUID();
  const mensaje = await ok(decir(c.alumno, sala.id, '<b>hola</b>', propio), 201);
  expect(mensaje.body).toBe('<b>hola</b>');
  expect((await ok(decir(c.alumno, sala.id, '<b>hola</b>', propio), 200)).id).toBe(mensaje.id);
  await rechaza(decir(c.alumno, sala.id, 'otro', propio), 409);
  await rechaza(decir(c.alumno, sala.id, '   '), 400);
  await rechaza(decir(c.alumno, sala.id, 'a‮b'), 400);
  await rechaza(decir(c.alumno, sala.id, 'x'.repeat(2001)), 400);
  await rechaza(decir(c.administrador, sala.id, 'no soy miembro'), 403);

  const leidos = await ok(c.docente.get(`${ruta}/messages?after=0`));
  expect(leidos.map((m: any) => m.id)).toEqual([mensaje.id]);
  await rechaza(c.docente.get(`${ruta}/messages?limit=101`), 400);
  await ok(c.docente.get(ruta));
  expect((await ok(c.docente.get(`${M}/rooms?size=100`))).items.map((s: any) => s.id)).toContain(sala.id);
  const sinLeer = async () => (await ok(c.docente.get(`${M}/unread`))).rooms.find((s: any) => s.roomId === sala.id)?.unread ?? 0;
  expect(await sinLeer()).toBe(1);
  const marcado = await c.docente.post(`${ruta}/read`, { data: { seq: mensaje.seq } });
  expect([200, 204], await marcado.text()).toContain(marcado.status());
  expect(await sinLeer()).toBe(0);
  await rechaza(c.docente.post(`${ruta}/read`, { data: { seq: mensaje.seq + 50 } }), 400);

  const reporte = `${M}/messages/${mensaje.id}/reports`;
  await rechaza(c.alumno.post(reporte, { data: { reason: 'SPAM' } }), 409);
  await rechaza(c.docente.post(reporte, { data: { reason: 'OTHER' } }), 400);
  const denuncia = await ok(c.docente.post(reporte, { data: { reason: 'SPAM' } }), 201);
  await rechaza(c.docente.post(reporte, { data: { reason: 'SPAM' } }), 409);
  const reportes = `${M}/cohorts/${cohorte}/reports`;
  expect((await ok(c.docente.get(reportes))).items.map((r: any) => r.id)).toEqual([denuncia.id]);
  const ocultar = `${M}/messages/${mensaje.id}/hide`;
  for (const quien of [c.alumno, c.docente2]) {
    await rechaza(quien.get(reportes), 403);
    await rechaza(quien.post(ocultar, { data: { reason: 'x' } }), 403);
    await rechaza(quien.post(`${M}/messages/${mensaje.id}/restore`), 403);
    await rechaza(quien.post(`${M}/reports/${denuncia.id}/resolve`, { data: { status: 'RESOLVED', notes: 'x' } }), 403);
  }
  await ok(c.administrador.get(reportes));
  await ok(c.docente.post(ocultar, { data: { reason: 'Fuera de tema' } }));
  const comoAutor = await ok(c.alumno.get(`${ruta}/messages`));
  expect(comoAutor[0]).toMatchObject({ hidden: true, body: '<b>hola</b>' });
  await ok(c.docente.post(`${M}/messages/${mensaje.id}/restore`));
  await rechaza(c.docente.post(`${M}/reports/${denuncia.id}/resolve`, { data: { status: 'RESOLVED' } }), 400);
  await ok(c.docente.post(`${M}/reports/${denuncia.id}/resolve`, { data: { status: 'DISMISSED', notes: 'ok' } }));

  await rechaza(c.ajeno_alumno.get(`${M}/cohorts/${cohorte}/room`), 404);
  await rechaza(c.ajeno_administrador.get(ruta), 404);
  await rechaza(c.ajeno_administrador.get(`${ruta}/messages`), 404);
  await rechaza(decir(c.ajeno_alumno, sala.id, 'x'), 404);
  await rechaza(c.ajeno_alumno.post(reporte, { data: { reason: 'SPAM' } }), 404);
  await rechaza(c.ajeno_administrador.get(reportes), 404);
  await rechaza(c.ajeno_administrador.post(ocultar, { data: { reason: 'x' } }), 404);
  await rechaza(c.ajeno_administrador.post(`${M}/reports/${denuncia.id}/resolve`, { data: { status: 'RESOLVED', notes: 'x' } }), 404);
  await sinSesion(['get', `${M}/cohorts/${cohorte}/room`], ['get', ruta], ['get', `${M}/rooms`], ['get', `${M}/unread`],
    ['get', `${ruta}/messages`], ['post', `${ruta}/messages`], ['post', `${ruta}/read`], ['post', reporte], ['get', reportes],
    ['post', ocultar], ['post', `${M}/messages/${mensaje.id}/restore`], ['post', `${M}/reports/${denuncia.id}/resolve`]);
});

test('directos y bloqueo entre dos alumnos', async () => {
  const c = await clientes('docente', 'alumno', 'alumno2', 'administrador', 'ajeno_alumno');
  await armarCurso(c.docente, c.alumno, c.alumno2);
  const yo = (await miCuenta(c.alumno)).id;
  const otro = (await miCuenta(c.alumno2)).id;
  // Por si una corrida anterior quedó a medias.
  await c.alumno.delete(`${M}/blocks/${otro}`);
  await c.alumno2.delete(`${M}/blocks/${yo}`);

  await rechaza(c.alumno.post(`${M}/directs`, { data: { peerId: yo } }), 400);
  await rechaza(c.alumno.post(`${M}/directs`, { data: { peerId: NADIE } }), 404);
  await rechaza(c.ajeno_alumno.post(`${M}/directs`, { data: { peerId: yo } }), 404);
  const abierto = await c.alumno.post(`${M}/directs`, { data: { peerId: otro } });
  expect([200, 201], await abierto.text()).toContain(abierto.status());
  const directo = await abierto.json();
  expect((await ok(c.alumno2.post(`${M}/directs`, { data: { peerId: yo } }), 200)).id).toBe(directo.id);
  const mensaje = await ok(decir(c.alumno, directo.id, 'hola en privado'), 201);
  await rechaza(c.alumno2.post(`${M}/messages/${mensaje.id}/reports`, { data: { reason: 'SPAM' } }), 404);
  for (const quien of [c.docente, c.administrador, c.ajeno_alumno]) {
    await rechaza(quien.get(`${M}/rooms/${directo.id}`), 404);
    await rechaza(quien.get(`${M}/rooms/${directo.id}/messages`), 404);
  }

  await ok(c.alumno.put(`${M}/blocks/${otro}`), 204);
  await ok(c.alumno.put(`${M}/blocks/${otro}`), 204);
  expect(JSON.stringify(await ok(c.alumno.get(`${M}/blocks`)))).toContain(otro);
  for (const quien of [c.alumno, c.alumno2]) {
    await rechaza(decir(quien, directo.id, 'x'), 409, 'chat-read-only');
  }
  expect((await ok(c.alumno2.get(`${M}/rooms/${directo.id}`)))).toMatchObject({ canWrite: false, readOnlyReason: 'BLOCKED' });
  await ok(c.alumno.delete(`${M}/blocks/${otro}`), 204);
  await ok(decir(c.alumno2, directo.id, 'de vuelta'), 201);
  await sinSesion(['post', `${M}/directs`], ['get', `${M}/blocks`], ['put', `${M}/blocks/${otro}`], ['delete', `${M}/blocks/${otro}`]);
});

test('el undécimo mensaje en cinco segundos se frena, y la cohorte archivada es de solo lectura', async () => {
  const c = await clientes('ajeno_docente', 'ajeno_alumno');
  const curso = await armarCurso(c.ajeno_docente, c.ajeno_alumno);
  const sala = await ok(c.ajeno_alumno.get(`${M}/cohorts/${curso.cohorte}/room`));
  const respuestas = await Promise.all(Array.from({ length: 11 }, (_, i) => decir(c.ajeno_alumno, sala.id, `m${i}`)));
  const estados = respuestas.map((r) => r.status());
  // Si la corrida anterior fue hace menos de cinco segundos, ya había mensajes contados.
  expect(estados.filter((e) => e === 201).length).toBeLessThanOrEqual(10);
  const frenada = respuestas.find((r) => r.status() === 429)!;
  expect(frenada, estados.join()).toBeDefined();
  expect(frenada.headers()['retry-after']).toBeTruthy();

  await ok(c.ajeno_docente.put(`/api/v1/courses/cohorts/${curso.cohorte}/final-statuses`, {
    data: { items: [{ enrollmentId: curso.inscripciones[0], status: 'REGULAR' }] },
  }));
  await ok(c.ajeno_docente.post(`/api/v1/courses/cohorts/${curso.cohorte}/archive`));
  expect(await ok(c.ajeno_alumno.get(`${M}/rooms/${sala.id}`))).toMatchObject({ canWrite: false, readOnlyReason: 'COHORT_ARCHIVED' });
});
