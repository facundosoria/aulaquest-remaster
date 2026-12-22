import { expect, test } from '@playwright/test';
import { armarCurso, armarDesafio, clientes, crear, ok, rechaza, rendir } from '../apoyo/api';

/** `docs/mapa-funcionalidades/recuperacion-vidas.md` y criterios 21 a 23 de `docs/specs/roadmap/spec.md`. */
test('con cero vidas se abre la recuperación y aprobarla devuelve una, sin monedas ni XP', async () => {
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const cuenta = `/api/v1/economy/cohorts/${cohorte}/accounts/me`;
  const perder = await armarDesafio(c.docente, cohorte, { retries: 0 });
  const recuperar = await armarDesafio(c.docente, cohorte);
  const seccion = await crear(c.docente, `/api/v1/roadmap/cohorts/${cohorte}/roadmap/sections`, { name: 'Unidad 1', position: 0 });
  await crear(c.docente, `/api/v1/roadmap/sections/${seccion.id}/nodes`, {
    type: 'CHALLENGE', challengeId: recuperar.id, title: 'Recuperación', position: 0, livesPolicy: 'RECOVERY',
  });
  const abrir = () => c.alumno.post(`/api/v1/challenges/challenges/${recuperar.id}/attempts`);
  expect((await rechaza(abrir(), 409, 'challenge-locked')).reason).toBe('LIVES_AVAILABLE');

  // El primer intento es gratis; cada uno de los siguientes, desaprobado, gasta una vida.
  const vidas = (await ok(c.alumno.get(cuenta))).lives;
  await rendir(c.alumno, perder.id, false);
  for (let i = 0; i < vidas; i++) {
    expect((await rendir(c.alumno, perder.id, false)).lifeLost).toBe(true);
  }
  const sinVidas = await ok(c.alumno.get(cuenta));
  expect(sinVidas.lives).toBe(0);
  await rechaza(c.alumno.post(`/api/v1/challenges/challenges/${perder.id}/attempts`), 409, 'no-lives-left');

  const intento = await ok(abrir(), 201);
  expect(intento).toMatchObject({ lifeAtStake: false, attemptKind: 'RECOVERY' });
  await ok(c.alumno.put(`/api/v1/theoretical/attempts/${intento.id}/answers/1`, { data: { answer: { value: true } } }));
  expect(await ok(c.alumno.post(`/api/v1/challenges/attempts/${intento.id}/submit`)))
    .toMatchObject({ passed: true, coinsAwarded: 0, xpAwarded: 0, lifeRecovered: true });
  expect(await ok(c.alumno.get(cuenta))).toMatchObject({ lives: 1, balance: sinVidas.balance });

  // El libro de vidas lo cuenta, y el personal con permiso también lo ve.
  const movimientos = (await ok(c.alumno.get(`${cuenta}/life-movements?size=100`))).items;
  expect(JSON.stringify(movimientos[0])).toContain('RECOVERY_CREDIT');
  expect((await rechaza(abrir(), 409, 'challenge-locked')).reason).toBe('LIVES_AVAILABLE');
});
