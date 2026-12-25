import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { armarCurso, armarDesafio, clientes, ok, rendir } from '../apoyo/api';

/** `docs/specs/challenges-notas/spec.md`, criterio 22: de la planilla a corregir, con la condición ya cargada. */
test('planilla, condición final y corrección', async () => {
  const c = await clientes('docente', 'alumno');
  const { cohorte, inscripciones } = await armarCurso(c.docente, c.alumno);
  const desafio = await armarDesafio(c.docente, cohorte, { mandatory: true });
  await rendir(c.alumno, desafio.id, true);
  const planilla = `/api/v1/challenges/cohorts/${cohorte}/grades`;

  const antes = (await ok(c.docente.get(planilla))).students.items[0];
  expect(antes).toMatchObject({ finalScore: 100, finalGradeStatus: 'APPROVED', finalStatus: null });
  await ok(c.docente.put(`/api/v1/courses/cohorts/${cohorte}/final-statuses`, {
    data: { items: [{ enrollmentId: inscripciones[0], status: 'PROMOTED' }] },
  }));

  const intento = antes.cells[0].attemptId;
  const pedido = { id: randomUUID(), expectedRevision: 0, score: 30, reason: 'Se revisó la entrega' };
  const hecho = await ok(c.docente.post(`/api/v1/challenges/attempts/${intento}/corrections`, { data: pedido }));
  expect(hecho).toMatchObject({ finalStatusLoaded: true, after: { score: 30, passed: false } });

  const despues = (await ok(c.docente.get(planilla))).students.items[0];
  expect(despues).toMatchObject({ finalScore: 30, finalGradeStatus: 'FAILED', finalStatus: 'PROMOTED' });
  expect(await ok(c.alumno.get(`${planilla}/me`))).toMatchObject({ finalStatus: 'PROMOTED', finalScore: 30 });
});
