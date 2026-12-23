import { expect, test, type APIRequestContext } from '@playwright/test';
import { armarCurso, clientes, crear, miCuenta, ok, rechaza, unico, type Json } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/correccion-manual.md`, por la API: la pregunta abierta, desde que el docente
 * compone hasta que el alumno ve su nota (criterio 18 de `docs/specs/theoretical-correccion/spec.md`).
 * Cada prueba arma su cohorte: no depende de otras ni del orden.
 */
const T = '/api/v1/theoretical';
const C = '/api/v1/challenges';
const RUBRICA = 'rubrica-e2e-que-el-alumno-no-ve';

/** Una automática y una abierta, 50 cada una; se aprueba con 70. El alumno responde y entrega. */
async function entregarConAbierta(docente: APIRequestContext, alumno: APIRequestContext, cohorte: string) {
  const banco = `${T}/cohorts/${cohorte}/questions`;
  const automatica = await crear(docente, banco, {
    type: 'TRUE_FALSE', statement: unico('¿El sol es una estrella?'), payload: {}, answerKey: { value: true },
  });
  const abierta = await crear(docente, banco, {
    type: 'OPEN_ANSWER', statement: unico('Explicalo'), payload: { instructions: 'Con tus palabras' },
    answerKey: { rubric: RUBRICA },
  });
  const desafio = await crear(docente, `${C}/cohorts/${cohorte}/challenges`, {
    kind: 'THEORETICAL', title: unico('Abierta'), difficulty: 'MEDIUM', approvalThreshold: 70, correctionRelease: 'ON_PASS',
  });
  await ok(docente.put(`${T}/challenges/${desafio.id}/composition`, {
    data: {
      shuffleQuestions: false,
      entries: [{ questionId: automatica.id, points: 50 }, { questionId: abierta.id, points: 50 }],
      pools: [],
    },
  }));
  await ok(docente.post(`${C}/challenges/${desafio.id}/publish`));

  const intento = await crear(alumno, `${C}/challenges/${desafio.id}/attempts`, {});
  await ok(alumno.put(`${T}/attempts/${intento.id}/answers/1`, { data: { answer: { value: true } } }));
  await ok(alumno.put(`${T}/attempts/${intento.id}/answers/2`, { data: { answer: { text: 'Porque genera luz' } } }));
  const entregado = await ok(alumno.post(`${C}/attempts/${intento.id}/submit`));
  return { desafio: desafio.id as string, intento: intento.id as string, entregado };
}

const pendientes = async (quien: APIRequestContext, cohorte: string): Promise<Json[]> =>
  (await ok(quien.get(`${T}/cohorts/${cohorte}/gradings`))).items;

const corregir = (quien: APIRequestContext, intento: string, points: number, feedback: string) =>
  quien.put(`${T}/attempts/${intento}/grading`, { data: { scores: [{ position: 2, points, feedback }] } });

/**
 * Los avisos se entregan después del commit y antes de contestar el pedido que publica (`ChallengeEvents`, sin
 * `@Async`): con todos los guardados contestados ya están los que iba a haber, así que se mira una vez.
 */
async function unSoloAvisoDeNota(alumno: APIRequestContext, intento: string) {
  const suyos = (await ok(alumno.get('/api/v1/notifications?size=100'))).items
    .filter((a: Json) => a.link === `/attempts/${intento}/review`);
  expect(suyos.map((a: Json) => a.kind)).toEqual(['ATTEMPT_GRADED']);
}

test('el alumno entrega una abierta, el docente la corrige y el alumno ve nota, monedas y devolución', async () => {
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const cuenta = `/api/v1/economy/cohorts/${cohorte}/accounts/me`;
  const antes = Number((await ok(c.alumno.get(cuenta))).balance);

  const { desafio, intento, entregado } = await entregarConAbierta(c.docente, c.alumno, cohorte);

  // En corrección: sin nota ni monedas, y la revisión sin nada del docente.
  expect(entregado).toMatchObject({ status: 'OPEN', gradingPending: true, score: null, coinsAwarded: null });
  const esperando = await (await c.alumno.get(`${T}/attempts/${intento}/review`)).text();
  expect(JSON.parse(esperando)).toMatchObject({ gradingPending: true, correctionVisible: false });
  for (const oculto of [RUBRICA, 'answerKey', 'earned', 'feedback']) {
    expect(esperando).not.toContain(oculto);
  }

  expect(await pendientes(c.docente, cohorte)).toEqual([expect.objectContaining({
    attemptId: intento, challengeId: desafio, openQuestions: 1, state: 'PENDING',
  })]);
  const delDocente = await (await c.docente.get(`${T}/attempts/${intento}/review`)).text();
  expect(delDocente).toContain(RUBRICA);
  expect(delDocente).toContain('Porque genera luz');
  expect((await ok(corregir(c.docente, intento, 40, 'Falta decir cómo la genera'))).outcome).toBe('GRADED');
  expect(await pendientes(c.docente, cohorte)).toEqual([]);
  // Repetir el mismo guardado no publica ni avisa otra vez.
  await ok(corregir(c.docente, intento, 40, 'Falta decir cómo la genera'));

  const corregido = await ok(c.alumno.get(`${C}/attempts/${intento}`));
  expect(corregido).toMatchObject({ status: 'GRADED', gradingPending: false, score: 90, passed: true });
  expect(corregido.coinsAwarded).toBeGreaterThan(0);
  expect(Number((await ok(c.alumno.get(cuenta))).balance)).toBe(antes + corregido.coinsAwarded);
  const revision = await (await c.alumno.get(`${T}/attempts/${intento}/review`)).text();
  expect(JSON.parse(revision).questions[1]).toMatchObject({ earned: 40, feedback: 'Falta decir cómo la genera' });
  expect(revision).not.toContain(RUBRICA);
  await unSoloAvisoDeNota(c.alumno, intento);
});

test('el gestor de la cohorte corrige, y el desaprobado ve la devolución sin los puntos', async () => {
  const c = await clientes('docente', 'gestor', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const { intento } = await entregarConAbierta(c.docente, c.alumno, cohorte);
  // Sin papel en la cohorte, el gestor no corrige.
  await rechaza(corregir(c.gestor, intento, 0, 'x'), 403, 'forbidden');
  await crear(c.docente, `/api/v1/courses/cohorts/${cohorte}/professors`, {
    accountId: (await miCuenta(c.gestor)).id, role: 'GESTOR',
  });

  expect((await ok(corregir(c.gestor, intento, 0, 'Repasá la fusión'))).outcome).toBe('GRADED');

  // Repetir es 200 y otro contenido, 409, también para otro docente.
  await ok(corregir(c.docente, intento, 0, 'Repasá la fusión'));
  await rechaza(corregir(c.docente, intento, 1, 'Repasá la fusión'), 409, 'conflict');
  expect(await ok(c.alumno.get(`${C}/attempts/${intento}`))).toMatchObject({ score: 50, passed: false, coinsAwarded: 0 });
  const revision = await (await c.alumno.get(`${T}/attempts/${intento}/review`)).text();
  expect(JSON.parse(revision).questions[1].feedback).toBe('Repasá la fusión');
  for (const oculto of [RUBRICA, 'answerKey', 'earned']) {
    expect(revision).not.toContain(oculto);
  }
  await unSoloAvisoDeNota(c.alumno, intento);
});
