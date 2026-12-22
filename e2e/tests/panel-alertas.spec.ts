import { expect, test } from '@playwright/test';
import { NADIE, armarCurso, armarDesafio, clientes, ok, rechaza, rendir, sinSesion, sql } from '../apoyo/api';

/** `docs/mapa-funcionalidades/{panel-docente,alertas}.md` y `docs/specs/reporting/spec.md`. */
const P = '/api/v1/reporting';

test('panel del docente: alumnos, riesgo y quién lo ve', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_administrador', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno, c.alumno2);
  const panel = `${P}/cohorts/${cohorte}/panel`;
  const visto = await ok(c.docente.get(panel));
  expect(visto.students).toHaveLength(2);
  expect(visto.students[0]).toMatchObject({ riskLevel: 'GREEN', riskFactors: ['INSUFFICIENT_SAMPLE'], lastActivityAt: null });
  expect(visto.riskDistribution).toMatchObject({ GREEN: 2, YELLOW: 0, RED: 0 });
  await ok(c.administrador.get(panel));
  for (const quien of [c.docente2, c.gestor, c.alumno]) {
    await rechaza(quien.get(panel), 403);
  }
  await rechaza(c.ajeno_administrador.get(panel), 404);
  await rechaza(c.ajeno_docente.get(panel), 404);
  await rechaza(c.docente.get(`${P}/cohorts/${NADIE}/panel`), 404);
  await sinSesion(['get', panel]);
});

test('el panel muestra los intentos del alumno', async () => {
  // Falta conocida: `reporting` todavía no escucha los intentos (`panel-docente.md`, "Partes").
  test.fail(true, 'reporting todavía no escucha AttemptGraded: el panel dice que nadie hizo nada');
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const desafio = await armarDesafio(c.docente, cohorte);
  await rendir(c.alumno, desafio.id, true);
  const { students } = await ok(c.docente.get(`${P}/cohorts/${cohorte}/panel`));
  expect(students[0].lastActivityAt).not.toBeNull();
});

test('umbrales y alertas: abrir, no duplicar, cerrar y quién puede', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'ajeno_administrador');
  const { cohorte, inscripciones } = await armarCurso(c.docente, c.alumno);
  const umbrales = `${P}/alert-thresholds`;
  const datos = { indicator: 'HIGH_RISK_STUDENTS_RATE', cohortId: cohorte, maxValue: 0 };
  for (const malo of [{ maxValue: undefined }, { maxValue: 120 }, { minValue: 5, maxValue: 1 }, { durationMinutes: 10 }, { durationMinutes: 15.5 }]) {
    await rechaza(c.administrador.post(umbrales, { data: { ...datos, ...malo } }), 400);
  }
  const umbral = await ok(c.administrador.post(umbrales, { data: datos }), 201);
  const ruta = `${umbrales}/${umbral.id}`;
  await rechaza(c.administrador.post(umbrales, { data: datos }), 409);
  await ok(c.administrador.get(ruta));
  expect(JSON.stringify(await ok(c.administrador.get(umbrales)))).toContain(umbral.id);

  // El alumno queda inactivo hace 11 días: sin actividad sale en rojo. La API no deja fechar hacia atrás.
  sql(`update courses_enrollment set enrolled_at = now() - interval '11 days' where id = '${inscripciones[0]}'`);
  expect((await ok(c.docente.get(`${P}/cohorts/${cohorte}/panel`))).students[0].riskLevel).toBe('RED');
  const alertas = `${P}/alerts`;
  const activas = async (quien = c.administrador) =>
    (await ok(quien.get(`${alertas}?status=ACTIVE&cohortId=${cohorte}`))).items as any[];
  await ok(c.administrador.post(`${alertas}/evaluate`));
  await ok(c.administrador.post(`${alertas}/evaluate`));
  const abiertas = await activas();
  expect(abiertas).toHaveLength(1);
  expect(abiertas[0]).toMatchObject({ status: 'ACTIVE', currentValue: 100 });
  expect(await activas(c.docente)).toHaveLength(1);
  await rechaza(c.docente2.get(`${alertas}?cohortId=${cohorte}`), 403);
  expect((await ok(c.docente2.get(`${alertas}?size=100`))).items.map((a: any) => a.id)).not.toContain(abiertas[0].id);

  const resolver = `${alertas}/${abiertas[0].id}/resolve`;
  for (const quien of [c.docente, c.gestor, c.alumno]) {
    await rechaza(quien.get(umbrales), 403);
    await rechaza(quien.post(umbrales, { data: datos }), 403);
    await rechaza(quien.get(ruta), 403);
    await rechaza(quien.put(ruta, { data: { maxValue: 50 } }), 403);
    await rechaza(quien.delete(ruta), 403);
    await rechaza(quien.post(`${alertas}/evaluate`), 403);
    await rechaza(quien.post(resolver), 403);
  }
  await rechaza(c.gestor.get(alertas), 403);
  await rechaza(c.alumno.get(alertas), 403);
  await rechaza(c.ajeno_administrador.get(ruta), 404);
  await rechaza(c.ajeno_administrador.put(ruta, { data: { maxValue: 50 } }), 404);
  await rechaza(c.ajeno_administrador.delete(ruta), 404);
  await rechaza(c.ajeno_administrador.post(resolver), 404);
  await rechaza(c.ajeno_administrador.post(umbrales, { data: datos }), 404);

  const cerrada = await ok(c.administrador.post(resolver));
  expect(cerrada).toMatchObject({ status: 'RESOLVED' });
  expect((await ok(c.administrador.post(resolver))).resolvedAt).toBe(cerrada.resolvedAt);
  expect((await ok(c.administrador.put(ruta, { data: { maxValue: 60, enabled: false } })))).toMatchObject({
    enabled: false, cohortId: cohorte, maxValue: 60,
  });
  await ok(c.administrador.delete(ruta), 204);
  await rechaza(c.administrador.get(ruta), 404);
  await sinSesion(['get', umbrales], ['post', umbrales], ['get', ruta], ['put', ruta], ['delete', ruta], ['get', alertas],
    ['post', `${alertas}/evaluate`], ['post', resolver]);
});
