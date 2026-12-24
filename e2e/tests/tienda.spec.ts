import { expect, test } from '@playwright/test';
import { NADIE, armarCurso, armarDesafio, clientes, crear, darMonedas, enDias, miCuenta, ok, rechaza, rendir, sinSesion, unico } from '../apoyo/api';

/** `docs/mapa-funcionalidades/{ofertas,compra,inventario}.md` y `docs/specs/market/spec.md`. */
const M = '/api/v1/market';

test('el docente publica y edita ofertas; el alumno compra y lo ve en su inventario', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno', 'ajeno_administrador');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const alumno = (await miCuenta(c.alumno)).id;
  const ofertas = `${M}/cohorts/${cohorte}/offers`;
  const tienda = `${M}/cohorts/${cohorte}/store`;
  const ordenes = `${M}/cohorts/${cohorte}/orders`;

  expect((await ok(c.docente.get(`${M}/templates`))).map((t: any) => t.key)).toContain('tpl-shield-base');
  await rechaza(c.alumno.get(`${M}/templates`), 403);
  // Hoy solo se vende la vida: los demás tipos todavía no tienen efecto (criterio 16).
  for (const templateKey of ['tpl-shield-base', 'tpl-boost-xp', 'tpl-boost-coins']) {
    expect((await rechaza(c.docente.post(ofertas, { data: { templateKey, name: 'Sin efecto', price: 1 } }), 409)).reason).toBe('NO_EFFECT_YET');
  }
  const datos = { templateKey: 'tpl-life-potion', name: 'Vida', price: 350, totalStock: 2 };
  for (const malo of [{ price: 0 }, { price: 349.99 }, { price: '350' }, { totalStock: 501 }, { name: 'x'.repeat(51) }, { uses: 1 }, { expiresAt: enDias(-1) }]) {
    await rechaza(c.docente.post(ofertas, { data: { ...datos, ...malo } }), 400);
  }
  const oferta = await crear(c.docente, ofertas, datos);
  expect(oferta).toMatchObject({ itemType: 'LIFE', livesGranted: 1, sellable: true, availableStock: 2, unitsSold: 0 });
  const pocion = await crear(c.administrador, ofertas, { templateKey: 'tpl-life-potion', name: 'Poción', price: 10 });
  const ruta = `${ofertas}/${oferta.id}`;
  await ok(c.docente.get(ofertas));
  await ok(c.docente.get(ruta));
  for (const quien of [c.docente2, c.gestor, c.alumno]) {
    await rechaza(quien.post(ofertas, { data: datos }), 403);
    await rechaza(quien.patch(ruta, { data: { price: 1 } }), 403);
    await rechaza(quien.get(ofertas), 403);
  }
  await rechaza(c.ajeno_docente.get(ofertas), 404);
  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(c.ajeno_docente.patch(ruta, { data: { price: 1 } }), 404);

  expect((await ok(c.alumno.get(tienda))).items).toHaveLength(2);
  await ok(c.alumno.get(`${tienda}/${oferta.id}`));
  await ok(c.administrador.get(tienda));
  for (const quien of [c.docente, c.gestor, c.alumno2]) {
    await rechaza(quien.get(tienda), 403);
    await rechaza(quien.post(ordenes, { data: { offerId: oferta.id, idempotencyKey: 'k' } }), 403);
  }
  await rechaza(c.ajeno_alumno.get(tienda), 404);
  await rechaza(c.ajeno_alumno.post(ordenes, { data: { offerId: oferta.id, idempotencyKey: 'k' } }), 404);

  // Sin monedas no compra; con monedas, una vez por clave.
  // La clave es única por alumno, no por cohorte: tiene que ser distinta en cada corrida.
  const corrida = unico('k');
  const comprar = (offerId: string, clave: string) =>
    c.alumno.post(ordenes, { data: { offerId, idempotencyKey: `${corrida} ${clave}` } });
  await rechaza(comprar(oferta.id, 'c1'), 409, 'insufficient-funds');
  await darMonedas(c.docente, cohorte, [alumno], 800);
  // Las vidas ya están en el máximo: la poción se rechaza y no se cobra. Se pierden dos (el primer intento es gratis).
  await rechaza(comprar(pocion.id, 'c2'), 409, 'life-cap-reached');
  const cuenta = `/api/v1/economy/cohorts/${cohorte}/accounts/me`;
  const perder = await armarDesafio(c.docente, cohorte, { retries: 0 });
  for (let i = 0; i < 3; i++) await rendir(c.alumno, perder.id, false);
  const vidas = (await ok(c.alumno.get(cuenta))).lives;
  const compra = await ok(comprar(oferta.id, 'c1'), 201);
  expect(compra).toMatchObject({ price: 350, status: 'CONFIRMED', quantity: 1 });
  expect((await ok(comprar(oferta.id, 'c1'), 200)).id).toBe(compra.id);
  await rechaza(comprar(pocion.id, 'c1'), 409);
  expect(await ok(c.alumno.get(cuenta))).toMatchObject({ balance: 450, lives: vidas + 1 });
  // La vida no es un ítem del inventario.
  expect((await ok(c.alumno.get(`${cuenta}/items`))).items).toEqual([]);
  expect(await ok(c.docente.get(ruta))).toMatchObject({ availableStock: 1, unitsSold: 1 });
  await rechaza(c.docente.patch(ruta, { data: { totalStock: 0 } }), 400);

  const mias = `${M}/orders/me`;
  expect((await ok(c.alumno.get(`${mias}?cohortId=${cohorte}`))).items.map((o: any) => o.id)).toEqual([compra.id]);
  await ok(c.alumno.get(`${mias}/${compra.id}`));
  await rechaza(c.alumno2.get(`${mias}/${compra.id}`), 404);
  await rechaza(c.ajeno_alumno.get(`${mias}/${compra.id}`), 404);
  await rechaza(c.alumno.get(`${mias}/${NADIE}`), 404);
  await rechaza(c.docente.get(mias), 403);

  // Agotada, desactivada y de otra cohorte.
  await ok(comprar(oferta.id, 'c3'), 201);
  expect((await rechaza(comprar(oferta.id, 'c4'), 409, 'offer-unavailable')).reason).toBe('SOLD_OUT');
  expect((await ok(c.alumno.get(`${tienda}/${oferta.id}`)))).toMatchObject({ purchasable: false, unavailableReason: 'SOLD_OUT' });
  await ok(c.docente.patch(ruta, { data: { totalStock: 5, active: false } }));
  expect((await rechaza(comprar(oferta.id, 'c5'), 409, 'offer-unavailable')).reason).toBe('INACTIVE');
  const hermana = await armarCurso(c.docente, c.alumno);
  await rechaza(c.alumno.post(`${M}/cohorts/${hermana.cohorte}/orders`, { data: { offerId: pocion.id, idempotencyKey: `${corrida} c6` } }), 404);
  await sinSesion(['get', `${M}/templates`], ['get', ofertas], ['post', ofertas], ['get', ruta], ['patch', ruta], ['get', tienda],
    ['get', `${tienda}/${oferta.id}`], ['post', ordenes], ['get', mias], ['get', `${mias}/${compra.id}`]);
  await rechaza(c.ajeno_administrador.get(tienda), 404);
});
