import { expect, test } from '@playwright/test';
import { armarCurso, clientes, crear, ok, rechaza, sinSesion } from '../apoyo/api';

/** `docs/mapa-funcionalidades/comunidad.md` y `docs/specs/community/spec.md`. */
const M = '/api/v1/community';

async function armar() {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno', 'ajeno_administrador');
  const curso = await armarCurso(c.docente, c.alumno, c.alumno2);
  const comunidad = `${M}/cohorts/${curso.cohorte}`;
  const foro = await crear(c.docente, `${comunidad}/forums`, { title: 'Dudas' });
  const post = await crear(c.alumno, `${M}/forums/${foro.id}/posts`, {
    title: 'Una pregunta de prueba', body: 'Como [va](javascript:alert(1)) <script>alert(1)</script>?', tags: ['java'],
  });
  return { c, curso, comunidad, foro: foro.id as string, post };
}

test('foros, preguntas, respuestas, comentarios, votos y respuesta aceptada', async () => {
  const { c, comunidad, foro, post } = await armar();
  const p = `${M}/posts/${post.id}`;
  expect(await ok(c.alumno.get(comunidad))).toMatchObject({ myRole: 'MEMBER', readOnly: false });
  expect(post.bodyHtml).not.toMatch(/href="javascript|<script/i);
  await rechaza(c.alumno.post(`${comunidad}/forums`, { data: { title: 'No' } }), 403);
  await rechaza(c.docente.post(`${comunidad}/forums`, { data: { title: 'x'.repeat(151) } }), 400);
  const segundo = await crear(c.gestor, `${comunidad}/forums`, { title: 'Otro' });
  await ok(c.docente.patch(`${M}/forums/${segundo.id}`, { data: { title: 'Otro, editado' } }));
  const orden = await c.docente.put(`${comunidad}/forums/order`, { data: { forumIds: [segundo.id, foro] } });
  expect([200, 204], await orden.text()).toContain(orden.status());
  expect((await ok(c.alumno.get(`${comunidad}/forums`))).map((f: any) => f.id)).toEqual([segundo.id, foro]);

  await rechaza(c.alumno.post(`${M}/forums/${foro}/posts`, { data: { title: 'corto', body: 'x' } }), 400);
  expect((await ok(c.alumno2.get(`${comunidad}/posts?forumId=${foro}&tag=java&tab=UNANSWERED`))).items).toHaveLength(1);
  expect(JSON.stringify(await ok(c.alumno.get(`${comunidad}/tags`)))).toContain('java');

  await rechaza(c.alumno2.patch(p, { data: { title: 'Otro título largo', body: 'x', tags: [] } }), 403);
  await rechaza(c.docente.delete(p), 403);
  await ok(c.alumno.patch(p, { data: { title: 'Pregunta editada', body: 'Nuevo cuerpo', tags: ['java'] } }));

  const respuesta = await crear(c.alumno2, `${p}/answers`, { body: 'Así.' });
  const r = `${M}/answers/${respuesta.id}`;
  await ok(c.alumno2.patch(r, { data: { body: 'Así, editado.' } }));
  await rechaza(c.alumno.patch(r, { data: { body: 'no' } }), 403);
  const c1 = await crear(c.alumno, `${r}/comments`, { body: 'Gracias' });
  const c2 = await crear(c.alumno2, `${p}/comments`, { body: 'De nada' });
  await rechaza(c.alumno2.patch(`${M}/comments/${c1.id}`, { data: { body: 'no' } }), 403);
  await ok(c.alumno.patch(`${M}/comments/${c1.id}`, { data: { body: 'Muchas gracias' } }));
  expect((await ok(c.alumno.get(`${p}/answers`))).items).toHaveLength(1);
  await ok(c.alumno.get(p));

  await rechaza(c.alumno2.put(`${r}/vote`, { data: { value: 1 } }), 409);
  expect((await ok(c.alumno.put(`${r}/vote`, { data: { value: 1 } }))).score).toBe(1);
  expect((await ok(c.alumno.put(`${r}/vote`, { data: { value: 1 } }))).score).toBe(0);
  expect((await ok(c.alumno2.put(`${p}/vote`, { data: { value: -1 } }))).score).toBe(-1);
  await rechaza(c.alumno2.post(`${r}/accept`), 403);
  await ok(c.alumno.post(`${r}/accept`));

  await ok(c.alumno.delete(`${M}/comments/${c1.id}`), 204);
  await ok(c.alumno2.delete(`${M}/comments/${c2.id}`), 204);
  await ok(c.alumno2.delete(r), 204);
  await ok(c.alumno.delete(p), 204);
  await rechaza(c.alumno.get(p), 404);
  await ok(c.docente.post(`${M}/forums/${segundo.id}/archive`));
  await rechaza(c.alumno.post(`${M}/forums/${segundo.id}/posts`, { data: { title: 'Una pregunta de prueba', body: 'x' } }), 409);
});

test('reportes, moderación, sello docente, registro y cohorte archivada', async () => {
  const { c, curso, comunidad, foro, post } = await armar();
  const p = `${M}/posts/${post.id}`;
  const respuesta = await crear(c.gestor, `${p}/answers`, { body: 'Respuesta' });
  const r = `${M}/answers/${respuesta.id}`;
  const comentario = await crear(c.alumno2, `${p}/comments`, { body: 'Comentario' });
  const com = `${M}/comments/${comentario.id}`;

  await rechaza(c.alumno.post(`${com}/reports`, { data: { reason: 'OTHER' } }), 400);
  await crear(c.alumno, `${com}/reports`, { reason: 'OTHER', description: 'Motivo' });
  await rechaza(c.alumno.post(`${com}/reports`, { data: { reason: 'SPAM' } }), 409);
  await crear(c.alumno2, `${p}/reports`, { reason: 'SPAM' });
  const reporte = await crear(c.alumno, `${r}/reports`, { reason: 'SPAM' });
  expect(reporte.status).toBe('PENDING');
  expect((await ok(c.docente.get(`${comunidad}/reports`))).items).toHaveLength(3);
  for (const quien of [c.alumno, c.docente2]) {
    await rechaza(quien.get(`${comunidad}/reports`), 403);
    await rechaza(quien.post(`${M}/reports/${reporte.id}/resolve`, { data: { status: 'RESOLVED', notes: 'x' } }), 403);
    for (const cosa of [p, r, com]) {
      await rechaza(quien.post(`${cosa}/moderation`, { data: { action: 'HIDE', reason: 'x' } }), 403);
    }
    await rechaza(quien.post(`${r}/validation`), 403);
    await rechaza(quien.delete(`${p}/validation`), 403);
  }

  await rechaza(c.docente.post(`${r}/moderation`, { data: { action: 'HIDE' } }), 400);
  await ok(c.docente.post(`${r}/moderation`, { data: { action: 'HIDE', reason: 'Fuera de tema' } }));
  expect((await ok(c.alumno2.get(`${p}/answers`))).items).toHaveLength(0);
  expect((await ok(c.gestor.get(`${p}/answers`))).items[0].hidden).toBe(true);
  await ok(c.administrador.post(`${r}/moderation`, { data: { action: 'RESTORE' } }));
  await ok(c.gestor.post(`${com}/moderation`, { data: { action: 'HIDE', reason: 'x' } }));
  await ok(c.docente.post(`${p}/moderation`, { data: { action: 'LOCK', reason: 'x' } }));
  await rechaza(c.alumno2.put(`${r}/vote`, { data: { value: 1 } }), 409, 'post-not-open');
  await rechaza(c.alumno2.post(`${p}/answers`, { data: { body: 'x' } }), 409);
  await rechaza(c.alumno.patch(p, { data: { title: 'Otro título largo', body: 'x', tags: [] } }), 409);
  await ok(c.docente.post(`${p}/moderation`, { data: { action: 'UNLOCK' } }));
  expect((await ok(c.docente.post(`${r}/validation`))).validated).toBe(true);
  await ok(c.docente.post(`${p}/validation`));
  await ok(c.docente.delete(`${r}/validation`));
  await ok(c.docente.delete(`${p}/validation`));
  await rechaza(c.docente.post(`${M}/reports/${reporte.id}/resolve`, { data: { status: 'RESOLVED' } }), 400);
  expect((await ok(c.docente.post(`${M}/reports/${reporte.id}/resolve`, { data: { status: 'RESOLVED', notes: 'Listo' } }))).status)
    .toBe('RESOLVED');
  expect((await ok(c.administrador.get(`${comunidad}/moderation-actions?size=50`))).items.length).toBeGreaterThan(4);
  await rechaza(c.alumno.get(`${comunidad}/moderation-actions`), 403);

  // Otra organización: todo es 404.
  for (const ruta of [comunidad, `${comunidad}/forums`, `${comunidad}/posts`, `${comunidad}/tags`, `${comunidad}/reports`, `${comunidad}/moderation-actions`, p, `${p}/answers`]) {
    await rechaza(c.ajeno_administrador.get(ruta), 404);
  }
  for (const cosa of [p, r, com]) {
    await rechaza(c.ajeno_alumno.post(`${cosa}/reports`, { data: { reason: 'SPAM' } }), 404);
    await rechaza(c.ajeno_docente.post(`${cosa}/moderation`, { data: { action: 'HIDE', reason: 'x' } }), 404);
  }
  await rechaza(c.ajeno_docente.post(`${r}/validation`), 404);
  await rechaza(c.ajeno_alumno.put(`${p}/vote`, { data: { value: 1 } }), 404);
  await rechaza(c.ajeno_docente.post(`${M}/reports/${reporte.id}/resolve`, { data: { status: 'RESOLVED', notes: 'x' } }), 404);

  // Otra cohorte: alumno pendiente o sin lugar, 403; borrador, 404.
  const sinAlumnos = await armarCurso(c.docente);
  await rechaza(c.alumno.get(`${M}/cohorts/${sinAlumnos.cohorte}`), 403);

  // Archivada: se lee, no se escribe.
  await ok(c.docente.put(`/api/v1/courses/cohorts/${curso.cohorte}/final-statuses`, {
    data: { items: curso.inscripciones.map((enrollmentId) => ({ enrollmentId, status: 'REGULAR' })) },
  }));
  await ok(c.docente.post(`/api/v1/courses/cohorts/${curso.cohorte}/archive`));
  await ok(c.alumno.get(p));
  await ok(c.docente.get(`${comunidad}/reports?status=PENDING`));
  await rechaza(c.alumno.post(`${p}/answers`, { data: { body: 'x' } }), 409, 'community-read-only');
  await rechaza(c.alumno2.put(`${r}/vote`, { data: { value: 1 } }), 409, 'community-read-only');
  await rechaza(c.docente.post(`${r}/moderation`, { data: { action: 'HIDE', reason: 'x' } }), 409, 'community-read-only');
  await sinSesion(['get', comunidad], ['get', `${comunidad}/forums`], ['post', `${comunidad}/forums`], ['get', `${comunidad}/posts`],
    ['get', p], ['patch', p], ['delete', p], ['put', `${p}/vote`], ['post', `${p}/answers`], ['post', `${r}/accept`],
    ['post', `${p}/moderation`], ['get', `${comunidad}/reports`], ['post', `${com}/reports`], ['post', `${r}/validation`]);
  await sinSesion(['patch', r], ['delete', r], ['post', `${r}/comments`], ['post', `${r}/moderation`], ['post', `${r}/reports`],
    ['delete', `${r}/validation`], ['put', `${r}/vote`], ['get', `${p}/answers`], ['post', `${p}/comments`],
    ['post', `${p}/reports`], ['post', `${p}/validation`], ['delete', `${p}/validation`], ['patch', com], ['delete', com],
    ['post', `${com}/moderation`], ['put', `${comunidad}/forums/order`], ['get', `${comunidad}/moderation-actions`],
    ['get', `${comunidad}/tags`], ['patch', `${M}/forums/${foro}`], ['post', `${M}/forums/${foro}/archive`],
    ['post', `${M}/forums/${foro}/posts`], ['post', `${M}/reports/${reporte.id}/resolve`]);
});
