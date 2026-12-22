import { expect, test } from '@playwright/test';
import { armarCurso, armarDesafio, clientes, crear, enDias, inscribir, ok, rechaza, rendir, sinSesion, sql, unico } from '../apoyo/api';

/**
 * Lo que `desafio-teorico.spec.ts` no recorre: banco, composición, edición y archivo, vida en juego,
 * resultados y quién puede. `docs/specs/challenges/spec.md` y `docs/specs/theoretical/spec.md`.
 */
const T = '/api/v1/theoretical';
const C = '/api/v1/challenges';

test('banco de preguntas: versiones, borrado y quién ve la clave', async () => {
  const c = await clientes('docente', 'docente2', 'administrador', 'alumno', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const banco = `${T}/cohorts/${cohorte}/questions`;
  const cuerpo = { type: 'SHORT_ANSWER', statement: unico('Pregunta'), payload: {}, answerKey: { accepted: ['mate'], typoTolerance: false } };
  const pregunta = await crear(c.docente, banco, cuerpo);
  expect(pregunta.versionNumber).toBe(1);
  await rechaza(c.docente.post(banco, { data: { ...cuerpo, payload: { correct: 'mate' } } }), 400);
  const ruta = `${T}/questions/${pregunta.id}`;
  expect((await ok(c.docente.put(ruta, { data: { ...cuerpo, statement: 'Editada' } }))).versionNumber).toBe(2);
  expect((await ok(c.docente.get(ruta))).statement).toBe('Editada');
  expect((await ok(c.docente.get(`${banco}?type=SHORT_ANSWER`))).items).toHaveLength(1);

  for (const quien of [c.administrador, c.alumno, c.docente2]) {
    await rechaza(quien.get(banco), 403);
    await rechaza(quien.get(ruta), 403);
    await rechaza(quien.post(banco, { data: cuerpo }), 403);
  }
  await rechaza(c.ajeno_docente.get(banco), 404);
  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(c.ajeno_docente.put(ruta, { data: cuerpo }), 404);
  await rechaza(c.ajeno_docente.delete(ruta), 404);

  await ok(c.docente.delete(ruta), 204);
  expect((await ok(c.docente.get(banco))).items).toHaveLength(0);
  await sinSesion(['get', banco], ['post', banco], ['get', ruta], ['put', ruta], ['delete', ruta]);
});

test('desafío: borrador, edición, publicación, archivo y lo que ve cada uno', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const lista = `${C}/cohorts/${cohorte}/challenges`;
  const base = { kind: 'THEORETICAL', title: unico('Desafío'), difficulty: 'MEDIUM' };
  const desafio = await crear(c.docente, lista, base);
  expect(desafio).toMatchObject({ status: 'DRAFT', retries: 0, approvalThreshold: 60, countedAttempt: 'BEST', correctionRelease: 'ON_PASS' });
  await rechaza(c.docente.post(lista, { data: { ...base, title: 'x'.repeat(101) } }), 400);
  await rechaza(c.docente.post(lista, { data: { ...base, dueAt: enDias(-1) } }), 400);
  const ruta = `${C}/challenges/${desafio.id}`;
  await rechaza(c.alumno.get(ruta), 404);
  expect((await ok(c.alumno.get(lista))).items).toHaveLength(0);
  await rechaza(c.docente.post(`${ruta}/publish`), 409, 'content-not-ready');
  expect((await ok(c.docente.patch(ruta, { data: { description: 'Editado' } }))).description).toBe('Editado');

  for (const quien of [c.docente2, c.gestor, c.alumno]) {
    await rechaza(quien.post(lista, { data: base }), 403);
    await rechaza(quien.patch(ruta, { data: {} }), 403);
    await rechaza(quien.post(`${ruta}/publish`), 403);
    await rechaza(quien.post(`${ruta}/archive`), 403);
  }
  await rechaza(c.docente2.get(lista), 403);
  await rechaza(c.alumno2.get(lista), 403);

  const pregunta = await crear(c.docente, `${T}/cohorts/${cohorte}/questions`, {
    type: 'TRUE_FALSE', statement: 'Si', payload: {}, answerKey: { value: true },
  });
  const composicion = `${T}/challenges/${desafio.id}/composition`;
  const entradas = (puntos: number) => ({ shuffleQuestions: false, entries: [{ questionId: pregunta.id, points: puntos }], pools: [] });
  await rechaza(c.docente.put(composicion, { data: entradas(99) }), 400);
  await rechaza(c.administrador.put(composicion, { data: entradas(100) }), 403);
  await ok(c.docente.put(composicion, { data: entradas(100) }));
  expect((await ok(c.administrador.get(composicion))).frozen).toBe(false);
  await rechaza(c.alumno.get(composicion), 403);
  await rechaza(c.docente2.get(composicion), 403);
  await rechaza(c.ajeno_docente.get(composicion), 404);
  await rechaza(c.ajeno_docente.put(composicion, { data: entradas(100) }), 404);
  expect((await ok(c.docente.post(`${ruta}/publish`))).status).toBe('PUBLISHED');
  await rechaza(c.docente.patch(ruta, { data: { title: 'no' } }), 409);
  await rechaza(c.docente.put(composicion, { data: entradas(100) }), 409);
  expect((await ok(c.docente.get(composicion))).frozen).toBe(true);
  expect((await ok(c.alumno.get(lista))).items.map((i: any) => i.id)).toEqual([desafio.id]);
  expect((await ok(c.alumno.get(ruta))).status).toBe('PUBLISHED');
  expect((await ok(c.docente.get(ruta))).versionNumber).toBe(1);

  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(c.ajeno_docente.post(`${ruta}/archive`), 404);
  await rechaza(c.ajeno_alumno.post(`${ruta}/attempts`), 404);
  await rechaza(c.alumno2.post(`${ruta}/attempts`), 403);

  // Con un intento abierto no se archiva ni se archiva la cohorte.
  const intento = await ok(c.alumno.post(`${ruta}/attempts`), 201);
  await rechaza(c.docente.post(`${ruta}/archive`), 409);
  const bloqueo = await rechaza(c.docente.post(`/api/v1/courses/cohorts/${cohorte}/archive`), 409, 'cohort-archive-blocked');
  expect(JSON.stringify(bloqueo)).toMatch(/OPEN_CHALLENGE_ATTEMPTS|MISSING_FINAL_STATUS/);
  await ok(c.alumno.post(`${C}/attempts/${intento.id}/submit`));
  expect((await ok(c.docente.post(`${ruta}/archive`))).status).toBe('ARCHIVED');
  await rechaza(c.alumno.post(`${ruta}/attempts`), 409, 'challenge-not-open');
  await sinSesion(['get', lista], ['post', lista], ['get', ruta], ['patch', ruta], ['post', `${ruta}/publish`],
    ['post', `${ruta}/archive`], ['post', `${ruta}/attempts`], ['get', composicion], ['put', composicion]);
});

test('intentos: reintento sin vida, vida en juego, resultados y aislamiento', async () => {
  const c = await clientes('docente', 'docente2', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno');
  const curso = await armarCurso(c.docente, c.alumno);
  await inscribir(c.docente, c.alumno2, curso.codigo);
  const desafio = await armarDesafio(c.docente, curso.cohorte);
  const ruta = `${C}/challenges/${desafio.id}`;
  const cuenta = `/api/v1/economy/cohorts/${curso.cohorte}/accounts/me`;

  const primero = await ok(c.alumno.post(`${ruta}/attempts`), 201);
  expect(primero.lifeAtStake).toBe(false);
  expect((await ok(c.alumno.post(`${ruta}/attempts`), 200)).id).toBe(primero.id);
  const intento = `${C}/attempts/${primero.id}`;
  const revision = `${T}/attempts/${primero.id}/review`;
  await rechaza(c.alumno.get(revision), 409);
  // El intento es del dueño: los demás no lo ven ni lo tocan.
  for (const quien of [c.alumno2, c.ajeno_alumno]) {
    await rechaza(quien.get(intento), 404);
    await rechaza(quien.post(`${intento}/submit`), 404);
    await rechaza(quien.get(`${T}/attempts/${primero.id}/questions`), 404);
    await rechaza(quien.put(`${T}/attempts/${primero.id}/answers/1`, { data: { answer: { value: true } } }), 404);
    await rechaza(quien.get(revision), 404);
  }
  await ok(c.docente.get(intento));
  await rechaza(c.docente2.get(intento), 404);
  await rechaza(c.docente.post(`${intento}/submit`), 403);
  await rechaza(c.alumno.put(`${T}/attempts/${primero.id}/answers/1`, { data: { answer: { value: 'true' } } }), 400);

  const fallado = await ok(c.alumno.post(`${intento}/submit`));
  expect(fallado).toMatchObject({ score: 0, passed: false, coinsAwarded: 0, lifeLost: false });
  expect(await ok(c.alumno.post(`${intento}/submit`))).toMatchObject({ score: 0, passed: false });
  await rechaza(c.alumno.put(`${T}/attempts/${primero.id}/answers/1`, { data: { answer: { value: true } } }), 409, 'attempt-closed');
  // ON_PASS: desaprobado, el alumno no ve la clave; el docente sí.
  const propia = await ok(c.alumno.get(revision));
  expect(propia.correctionVisible).toBe(false);
  expect(JSON.stringify(propia)).not.toMatch(/"value":true/);
  expect(JSON.stringify(await ok(c.docente.get(revision)))).toMatch(/"value":true/);
  await ok(c.administrador.get(revision));
  await rechaza(c.docente2.get(revision), 403);
  await rechaza(c.ajeno_docente.get(revision), 404);

  // El segundo intento (retries 0) pone una vida en juego, y desaprobarlo la pierde.
  const antes = await ok(c.alumno.get(cuenta));
  const segundo = await ok(c.alumno.post(`${ruta}/attempts`), 201);
  expect(segundo.lifeAtStake).toBe(true);
  expect((await ok(c.alumno.get(cuenta))).reservedLives).toBe(1);
  expect((await ok(c.alumno.post(`${C}/attempts/${segundo.id}/submit`))).lifeLost).toBe(true);
  expect(await ok(c.alumno.get(cuenta))).toMatchObject({ lives: antes.lives - 1, reservedLives: 0 });
  expect((await rendir(c.alumno, desafio.id, true)).passed).toBe(true);

  expect((await ok(c.alumno.get(`${ruta}/attempts/me`))).items ?? await ok(c.alumno.get(`${ruta}/attempts/me`))).toHaveLength(3);
  const resultados = (await ok(c.docente.get(`${ruta}/results`))).items;
  expect(resultados).toHaveLength(1);
  expect(resultados[0]).toMatchObject({ status: 'PASSED', attempts: 3, countedScore: 100 });
  expect(resultados[0].studentNumber).toBeTruthy();
  const propios = await ok(c.alumno.get(`${C}/cohorts/${curso.cohorte}/results/me`));
  expect(JSON.stringify(propios)).toContain(desafio.id);
  expect((await ok(c.alumno2.get(`${ruta}/attempts/me`))).items ?? []).toHaveLength(0);
  await rechaza(c.alumno.get(`${ruta}/results`), 403);
  await rechaza(c.docente2.get(`${ruta}/results`), 403);
  await rechaza(c.ajeno_docente.get(`${ruta}/results`), 404);
  await rechaza(c.ajeno_alumno.get(`${C}/cohorts/${curso.cohorte}/results/me`), 404);
  await sinSesion(['get', intento], ['post', `${intento}/submit`], ['get', `${ruta}/attempts/me`], ['get', `${ruta}/results`],
    ['get', `${C}/cohorts/${curso.cohorte}/results/me`], ['get', revision], ['get', `${T}/attempts/${primero.id}/questions`],
    ['put', `${T}/attempts/${primero.id}/answers/1`]);
});

test('un intento vencido no admite respuestas y queda cerrado por vencimiento', async () => {
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const desafio = await armarDesafio(c.docente, cohorte, { timeLimitMinutes: 1 });
  const intento = await ok(c.alumno.post(`${C}/challenges/${desafio.id}/attempts`), 201);
  expect(intento.expiresAt).toBeTruthy();
  // En vez de esperar un minuto, se vence el intento en la base.
  sql(`update challenges_attempt set expires_at = now() - interval '1 second' where id = '${intento.id}'`);
  await rechaza(c.alumno.put(`${T}/attempts/${intento.id}/answers/1`, { data: { answer: { value: true } } }), 409, 'attempt-closed');
  const cerrado = await ok(c.alumno.post(`${C}/attempts/${intento.id}/submit`));
  expect(cerrado).toMatchObject({ score: 0, passed: false, closedBy: 'EXPIRY' });
});
