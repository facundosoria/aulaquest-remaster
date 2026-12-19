import { expect, request as nuevoContexto, test, type APIRequestContext } from '@playwright/test';
import { sesionDe } from '../roles';

/**
 * Criterio 21 de `docs/specs/theoretical/spec.md`, por la API: el docente de `demo` arma una cohorte con
 * el alumno validado, carga dos preguntas, crea un desafío teórico, lo compone y lo publica; el alumno abre
 * un intento, ve sus preguntas sin la clave, responde una bien y otra mal, entrega y saca 50; ve sus
 * monedas en `economy` y la revisión con la clave (`ON_PASS`, umbral 50).
 *
 * Crea su propia materia, cohorte e inscripción con nombres únicos: se puede correr muchas veces.
 */
test('el docente publica un desafío teórico y el alumno lo responde, cobra y ve la corrección', async ({ baseURL }) => {
  const docente = await nuevoContexto.newContext({ baseURL, storageState: sesionDe('docente') });
  const alumno = await nuevoContexto.newContext({ baseURL, storageState: sesionDe('alumno') });
  const unico = `${Date.now()}-${Math.floor(Math.random() * 1e6)}`;

  // La cohorte, con el alumno validado.
  const materia = await crear(docente, '/api/v1/courses/course-bases', { name: `Materia e2e ${unico}` });
  const inicio = new Date(Date.now() + 2 * 24 * 3600 * 1000);
  const fin = new Date(inicio.getTime() + 120 * 24 * 3600 * 1000);
  const cohorte = await crear(docente, '/api/v1/courses/cohorts', {
    courseBaseId: materia.id,
    startDate: inicio.toISOString().slice(0, 10),
    endDate: fin.toISOString().slice(0, 10),
  });
  const activada = await docente.post(`/api/v1/courses/cohorts/${cohorte.id}/activate`, { data: {} });
  expect(activada.status()).toBe(200);
  const inscripcion = await crear(alumno, '/api/v1/courses/enrollments', {
    invitationCode: (await activada.json()).invitationCode,
    studentNumber: `E2E-${unico}`.slice(0, 20),
  });
  expect((await docente.post(`/api/v1/courses/enrollments/${inscripcion.id}/approve`, { data: { reason: 'ok' } })).status())
    .toBe(200);

  // Dos preguntas, el desafío, la composición y la publicación.
  const banco = `/api/v1/theoretical/cohorts/${cohorte.id}/questions`;
  const verdadero = await crear(docente, banco, {
    type: 'TRUE_FALSE', statement: '¿El sol es una estrella?', payload: {}, answerKey: { value: true },
  });
  const corta = await crear(docente, banco, {
    type: 'SHORT_ANSWER', statement: '¿Qué hortaliza es naranja?', payload: {},
    answerKey: { accepted: ['zanahoria-e2e'], typoTolerance: false },
  });
  const desafio = await crear(docente, `/api/v1/challenges/cohorts/${cohorte.id}/challenges`, {
    kind: 'THEORETICAL', title: `Desafío e2e ${unico}`.slice(0, 100), difficulty: 'MEDIUM',
    approvalThreshold: 50, correctionRelease: 'ON_PASS',
  });
  const composicion = await docente.put(`/api/v1/theoretical/challenges/${desafio.id}/composition`, {
    data: {
      shuffleQuestions: false,
      entries: [{ questionId: verdadero.id, points: 50 }, { questionId: corta.id, points: 50 }],
      pools: [],
    },
  });
  expect(composicion.status()).toBe(200);
  expect((await docente.post(`/api/v1/challenges/challenges/${desafio.id}/publish`, { data: {} })).status()).toBe(200);

  // El alumno: sus monedas antes, el intento y sus preguntas sin la clave.
  const cuenta = `/api/v1/economy/cohorts/${cohorte.id}/accounts/me`;
  const antes = Number((await (await alumno.get(cuenta)).json()).balance);
  const intento = await crear(alumno, `/api/v1/challenges/challenges/${desafio.id}/attempts`, {});
  const preguntas = await alumno.get(`/api/v1/theoretical/attempts/${intento.id}/questions`);
  expect(preguntas.status()).toBe(200);
  expect(preguntas.headers()['cache-control']).toBe('no-store');
  const crudo = await preguntas.text();
  for (const clave of ['zanahoria-e2e', 'answerKey', 'accepted', '"value"']) {
    expect(crudo).not.toContain(clave);
  }
  const vistas: Array<{ position: number; type: string }> = JSON.parse(crudo);
  expect(vistas).toHaveLength(2);

  // Una bien (verdadero o falso) y otra mal (la corta), y entrega.
  for (const pregunta of vistas) {
    const respuesta = pregunta.type === 'TRUE_FALSE' ? { value: true } : { text: 'papa' };
    const guardada = await alumno.put(`/api/v1/theoretical/attempts/${intento.id}/answers/${pregunta.position}`,
      { data: { answer: respuesta } });
    expect(guardada.status()).toBe(200);
  }
  const entregado = await alumno.post(`/api/v1/challenges/attempts/${intento.id}/submit`, { data: {} });
  expect(entregado.status()).toBe(200);
  const corregido = await entregado.json();
  expect(corregido.score).toBe(50);
  expect(corregido.passed).toBe(true);
  expect(corregido.coinsAwarded).toBeGreaterThan(0);

  // Las monedas en economy y la revisión con la clave.
  expect(Number((await (await alumno.get(cuenta)).json()).balance)).toBe(antes + corregido.coinsAwarded);
  const revision = await (await alumno.get(`/api/v1/theoretical/attempts/${intento.id}/review`)).json();
  expect(revision.correctionVisible).toBe(true);
  expect(JSON.stringify(revision)).toContain('zanahoria-e2e');

  await docente.dispose();
  await alumno.dispose();
});

async function crear(cliente: APIRequestContext, ruta: string, cuerpo: object): Promise<{ id: string }> {
  const respuesta = await cliente.post(ruta, { data: cuerpo });
  expect(respuesta.status(), `${ruta}: ${await respuesta.text()}`).toBe(201);
  return respuesta.json();
}
