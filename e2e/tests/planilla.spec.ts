import { expect, test } from '@playwright/test';
import { armarCurso, armarDesafio, clientes, ok, rechaza, rendir, sinSesion } from '../apoyo/api';

/** `docs/specs/challenges-notas/spec.md`: la planilla de la cohorte y la fila propia del alumno. */
test('la planilla: notas, nota final y quién la ve', async () => {
  const c = await clientes('docente', 'docente2', 'administrador', 'alumno', 'alumno2', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno, c.alumno2);
  const primero = await armarDesafio(c.docente, cohorte, { title: 'A', mandatory: true });
  await armarDesafio(c.docente, cohorte, { title: 'B', mandatory: true });
  await rendir(c.alumno, primero.id, true);
  const planilla = `/api/v1/challenges/cohorts/${cohorte}/grades`;

  const vista = await ok(c.docente.get(planilla));
  expect(vista.challenges.map((d: { title: string }) => d.title)).toEqual(['A', 'B']);
  expect(vista.students.totalItems).toBe(2);
  expect(vista.students.items[0]).toMatchObject({ finalScore: 100, finalGradeStatus: 'IN_PROGRESS' });
  expect(vista.students.items[0].cells.map((x: { status: string }) => x.status)).toEqual(['PASSED', 'NOT_STARTED']);
  expect(vista.students.items[1]).toMatchObject({ finalScore: null, finalGradeStatus: 'NOT_STARTED' });
  expect((await ok(c.administrador.get(planilla))).students.totalItems).toBe(2);

  const mia = await ok(c.alumno.get(`${planilla}/me`));
  expect(mia).toMatchObject({ finalScore: 100, finalGradeStatus: 'IN_PROGRESS' });
  expect(await ok(c.alumno2.get(`${planilla}/me`))).toMatchObject({ finalGradeStatus: 'NOT_STARTED' });

  await rechaza(c.alumno.get(planilla), 403);
  await rechaza(c.docente2.get(planilla), 403);
  await rechaza(c.ajeno_docente.get(planilla), 404);
  await rechaza(c.docente.get(`${planilla}?size=101`), 400);
  await sinSesion(['get', planilla], ['get', `${planilla}/me`]);
});
