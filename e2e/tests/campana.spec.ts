import { expect, test, type APIRequestContext } from '@playwright/test';
import { NADIE, armarCurso, armarDesafio, clientes, crear, darMonedas, miCuenta, ok, rechaza, rendir, sinSesion } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/campana.md`. Usa a `alumno2`: es el único archivo que marca todos como leídos,
 * así que no le pisa avisos a otra prueba.
 */
const N = '/api/v1/notifications';

const avisos = async (quien: APIRequestContext) => (await ok(quien.get(`${N}?size=100`))).items as any[];

test('los hechos de la cohorte llegan a la campana de cada uno, y se marcan leídos', async () => {
  const c = await clientes('docente', 'alumno2', 'alumno', 'ajeno_alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno2, c.alumno);
  const yo = (await miCuenta(c.alumno2)).id;
  const desafio = await armarDesafio(c.docente, cohorte);
  const corregido = await rendir(c.alumno2, desafio.id, true);
  await darMonedas(c.docente, cohorte, [yo], 5);
  const foro = await crear(c.docente, `/api/v1/community/cohorts/${cohorte}/forums`, { title: 'Dudas' });
  const post = await crear(c.alumno2, `/api/v1/community/forums/${foro.id}/posts`, { title: 'Una pregunta de prueba', body: 'x' });
  await crear(c.alumno, `/api/v1/community/posts/${post.id}/answers`, { body: 'y' });
  await crear(c.alumno, `/api/v1/community/posts/${post.id}/reports`, { reason: 'SPAM' });

  // Solo los de esta cohorte: otras pruebas, en paralelo, también le avisan cosas a `alumno2`.
  const deEsta = async () =>
    (await avisos(c.alumno2)).filter((a) => a.link?.includes(cohorte) || a.link === `/attempts/${corregido.id}/review`);
  const mios = await deEsta();
  expect(mios.map((a) => a.kind).sort())
    .toEqual(['ATTEMPT_GRADED', 'CHALLENGE_PUBLISHED', 'COINS_GRANTED', 'COMMUNITY_ANSWER']);
  for (const aviso of mios) {
    expect(aviso.readAt).toBeFalsy();
  }
  expect(mios.find((a) => a.kind === 'CHALLENGE_PUBLISHED').link).toBe(`/courses/${cohorte}/challenges/${desafio.id}`);
  expect((await avisos(c.docente)).some((a) => a.kind === 'COMMUNITY_REPORT')).toBe(true);

  const contar = async () => (await ok(c.alumno2.get(`${N}/unread-count`))).count;
  expect(await contar()).toBeGreaterThanOrEqual(4);
  const uno = mios[0];
  const leido = await ok(c.alumno2.post(`${N}/${uno.id}/read`));
  expect(leido.readAt).toBeTruthy();
  expect((await ok(c.alumno2.post(`${N}/${uno.id}/read`))).readAt).toBe(leido.readAt);
  for (const quien of [c.alumno, c.docente, c.ajeno_alumno]) {
    await rechaza(quien.post(`${N}/${mios[1].id}/read`), 404);
  }
  await rechaza(c.alumno2.post(`${N}/${NADIE}/read`), 404);
  expect((await ok(c.alumno2.get(`${N}?unreadOnly=true&size=100`))).items.map((a: any) => a.id)).not.toContain(uno.id);
  await rechaza(c.alumno2.get(`${N}?size=101`), 400);
  await rechaza(c.alumno2.get(`${N}?page=-1`), 400);
  expect((await ok(c.alumno2.post(`${N}/read-all`))).updated).toBeGreaterThanOrEqual(3);
  // Puede haber llegado otro aviso en el medio: los de esta prueba quedan todos leídos.
  expect((await deEsta()).every((a) => a.readAt)).toBe(true);
  expect((await deEsta()).find((a) => a.id === uno.id)?.readAt).toBe(leido.readAt);
  await sinSesion(['get', N], ['get', `${N}/unread-count`], ['post', `${N}/${uno.id}/read`], ['post', `${N}/read-all`]);
});
