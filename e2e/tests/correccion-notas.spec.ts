import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { armarCurso, armarDesafio, clientes, ok, rechaza, rendir, sinSesion } from '../apoyo/api';

/** `docs/specs/challenges-notas/spec.md`: corregir una nota, con vista previa, y su historial. */
const C = '/api/v1/challenges';

test('corregir una nota: vista previa, corrección, historial y quién puede', async () => {
  const c = await clientes('docente', 'docente2', 'administrador', 'alumno', 'alumno2', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno, c.alumno2);
  const desafio = await armarDesafio(c.docente, cohorte, { coins: 100 });
  const intento = await rendir(c.alumno, desafio.id, false);
  expect(intento.passed).toBe(false);
  const correcciones = `${C}/attempts/${intento.id}/corrections`;
  const revisiones = `${C}/attempts/${intento.id}/revisions`;
  const pedido = { id: randomUUID(), expectedRevision: 0, score: 80, reason: 'La consigna admitía las dos' };
  const saldo = async () => (await ok(c.alumno.get(`/api/v1/economy/cohorts/${cohorte}/accounts/me`))).balance;

  const previa = await ok(c.docente.post(`${correcciones}?preview=true`, { data: pedido }));
  expect(previa).toMatchObject({ revision: 1, coinsMoved: 100, resultStatus: 'PASSED', after: { score: 80, passed: true } });
  expect(await saldo()).toBe(0);
  expect(await ok(c.alumno.get(revisiones))).toEqual([]);

  expect(await ok(c.docente.post(correcciones, { data: pedido }))).toEqual(previa);
  expect(await saldo()).toBe(100);
  expect(await ok(c.docente.post(correcciones, { data: pedido }))).toEqual(previa);
  expect(await saldo()).toBe(100);
  expect((await ok(c.alumno.get(`${C}/attempts/${intento.id}`))).score).toBe(80);

  const deAlumno = await ok(c.alumno.get(revisiones));
  expect(deAlumno).toHaveLength(1);
  expect(deAlumno[0]).toMatchObject({ revision: 1, reason: pedido.reason, coinsMoved: 100, before: { passed: false } });
  expect(Object.keys(deAlumno[0])).not.toContain('createdBy');
  const delDocente = await ok(c.docente.get(revisiones));
  expect(delDocente[0]).toHaveProperty('createdBy');

  await rechaza(c.docente.post(correcciones, { data: { ...pedido, id: randomUUID(), score: 10 } }), 409);
  await rechaza(c.docente.post(correcciones, { data: { ...pedido, id: randomUUID(), expectedRevision: 1, score: 101 } }), 400);
  await rechaza(c.docente.post(correcciones, { data: {} }), 400);
  await rechaza(c.alumno.post(correcciones, { data: pedido }), 403);
  await rechaza(c.administrador.post(correcciones, { data: pedido }), 403);
  await rechaza(c.docente2.post(correcciones, { data: pedido }), 404);
  await rechaza(c.alumno2.get(revisiones), 404);
  await rechaza(c.ajeno_docente.get(revisiones), 404);
  await sinSesion(['post', correcciones], ['get', revisiones]);
});

test('anular un intento: vista previa, anulación y abrir otro', async () => {
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const desafio = await armarDesafio(c.docente, cohorte, { coins: 100 });
  const intento = await rendir(c.alumno, desafio.id, true);
  const anulacion = `${C}/attempts/${intento.id}/annulment`;
  const pedido = { id: randomUUID(), expectedRevision: 0, reason: 'Se entregó por error' };
  const saldo = async () => (await ok(c.alumno.get(`/api/v1/economy/cohorts/${cohorte}/accounts/me`))).balance;

  const previa = await ok(c.docente.post(`${anulacion}?preview=true`, { data: pedido }));
  expect(previa).toMatchObject({ coinsMoved: -100, resultStatus: 'IN_PROGRESS' });
  expect(await saldo()).toBe(100);

  expect(await ok(c.docente.post(anulacion, { data: pedido }))).toEqual(previa);
  expect(await saldo()).toBe(0);
  expect((await ok(c.alumno.get(`${C}/attempts/${intento.id}`))).annulledAt).toBeTruthy();
  await rechaza(c.docente.post(anulacion, { data: { ...pedido, id: randomUUID(), expectedRevision: 1 } }), 409);
  await rechaza(c.alumno.post(anulacion, { data: pedido }), 403);
  await sinSesion(['post', anulacion]);

  const otro = await rendir(c.alumno, desafio.id, true);
  expect(otro).toMatchObject({ number: 2, lifeAtStake: false, coinsAwarded: 100 });
  expect(await saldo()).toBe(100);
});
