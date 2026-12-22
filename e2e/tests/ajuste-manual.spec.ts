import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { armarCurso, clientes, miCuenta, ok, rechaza, sinSesion } from '../apoyo/api';

/** `docs/mapa-funcionalidades/{ajuste-manual,cuenta-economia}.md` y `docs/specs/economy/spec.md`. */
const E = '/api/v1/economy/cohorts';

test('el docente da y quita monedas, anula, y cada uno ve solo lo que le toca', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_administrador', 'ajeno_alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno, c.alumno2);
  const alumno = (await miCuenta(c.alumno)).id;
  const docente = (await miCuenta(c.docente)).id;
  const ajustes = `${E}/${cohorte}/coin-grants`;
  const cuentas = `${E}/${cohorte}/accounts`;

  expect(await ok(c.alumno.get(`${cuentas}/me`))).toMatchObject({ balance: 0, status: expect.any(String) });
  expect(await ok(c.docente.get(`${ajustes}/concepts`))).toHaveLength(16);

  const pedido = { grantId: randomUUID(), operation: 'CREDIT', amount: 50, concept: 'CLASS_PARTICIPATION', studentIds: [alumno, docente] };
  const dado = await ok(c.docente.post(ajustes, { data: pedido }), 201);
  expect(dado.applied).toHaveLength(1);
  expect(dado.skipped).toEqual([expect.objectContaining({ studentId: docente, reason: 'SELF_GRANT' })]);
  expect((await ok(c.docente.post(ajustes, { data: pedido }), 200)).applied[0].entryId).toBe(dado.applied[0].entryId);
  await rechaza(c.docente.post(ajustes, { data: { ...pedido, amount: 60 } }), 409);
  for (const data of [
    { amount: 0 }, { amount: 1_000_000.01 }, { amount: 1.001 }, { studentIds: [] }, { concept: 'OTHER' }, { reason: 'sin OTHER' },
  ]) {
    await rechaza(c.docente.post(ajustes, { data: { ...pedido, grantId: randomUUID(), ...data } }), 400);
  }
  // Quitar más de lo que tiene no deja saldo negativo.
  const quitar = { grantId: randomUUID(), operation: 'DEBIT', amount: 80, concept: 'OTHER', reason: 'x', studentIds: [alumno] };
  expect((await rechaza(c.docente.post(ajustes, { data: quitar }), 409)).skipped[0].reason).toBe('INSUFFICIENT_FUNDS');

  for (const quien of [c.docente2, c.gestor, c.alumno]) {
    await rechaza(quien.get(`${ajustes}/concepts`), 403);
    await rechaza(quien.post(ajustes, { data: { ...pedido, grantId: randomUUID() } }), 403);
  }
  await rechaza(c.ajeno_docente.post(ajustes, { data: { ...pedido, grantId: randomUUID() } }), 404);
  await rechaza(c.ajeno_administrador.get(`${ajustes}/concepts`), 404);

  const movimientos = (await ok(c.alumno.get(`${cuentas}/me/coin-movements`))).items;
  expect(movimientos).toEqual([expect.objectContaining({ type: 'MANUAL_GRANT_CREDIT', amount: 50, voided: false })]);
  expect((await ok(c.alumno.get(`${cuentas}/me/life-movements`))).items[0].type).toBe('INITIAL_CREDIT');

  // El personal ve las cuentas; los movimientos ajenos, solo el administrador.
  const lista = (await ok(c.docente.get(cuentas))).items;
  expect(lista).toHaveLength(2);
  expect((await ok(c.docente.get(`${cuentas}/${alumno}`))).balance).toBe(50);
  for (const resto of ['coin-movements', 'life-movements', 'items']) {
    await ok(c.administrador.get(`${cuentas}/${alumno}/${resto}`));
    await rechaza(c.docente.get(`${cuentas}/${alumno}/${resto}`), 403);
    await rechaza(c.alumno2.get(`${cuentas}/${alumno}/${resto}`), 403);
    await rechaza(c.ajeno_administrador.get(`${cuentas}/${alumno}/${resto}`), 404);
  }
  await rechaza(c.alumno.get(cuentas), 403);
  await rechaza(c.alumno2.get(`${cuentas}/${alumno}`), 403);
  await rechaza(c.docente2.get(cuentas), 403);
  await rechaza(c.ajeno_docente.get(cuentas), 404);
  await rechaza(c.ajeno_docente.get(`${cuentas}/${alumno}`), 404);
  await rechaza(c.ajeno_alumno.get(`${cuentas}/me`), 404);

  const anular = `${ajustes}/entries/${dado.applied[0].entryId}/void`;
  await rechaza(c.docente2.post(anular, { data: { voidId: randomUUID() } }), 403);
  await rechaza(c.ajeno_docente.post(anular, { data: { voidId: randomUUID() } }), 404);
  const anulacion = { voidId: randomUUID(), reason: 'error' };
  await ok(c.docente.post(anular, { data: anulacion }), 201);
  await ok(c.docente.post(anular, { data: anulacion }), 200);
  await rechaza(c.docente.post(anular, { data: { voidId: randomUUID() } }), 409);
  expect((await ok(c.alumno.get(`${cuentas}/me`))).balance).toBe(0);
  await sinSesion(['get', `${ajustes}/concepts`], ['post', ajustes], ['post', anular], ['get', cuentas], ['get', `${cuentas}/me`],
    ['get', `${cuentas}/me/coin-movements`], ['get', `${cuentas}/me/life-movements`], ['get', `${cuentas}/me/items`],
    ['get', `${cuentas}/${alumno}`], ['get', `${cuentas}/${alumno}/coin-movements`], ['get', `${cuentas}/${alumno}/life-movements`],
    ['get', `${cuentas}/${alumno}/items`]);
});
