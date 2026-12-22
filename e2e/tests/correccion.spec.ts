import { expect, test } from '@playwright/test';
import { NADIE, cliente, clientes, ok, rechaza, sinSesion } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/correccion-automatica.md`. Por HTTP no se puede encolar (todavía no existe
 * `practical`): se recorren los perfiles, el listado y la puerta del API del worker.
 */
const G = '/api/v1/grading';
/** La misma que se le pasa a la app en `AULAQUEST_GRADING_WORKER_TOKEN`; inventada. */
const CREDENCIAL = process.env.AULAQUEST_GRADING_WORKER_TOKEN ?? '';

test('perfiles y trabajos: quién los ve', async () => {
  const c = await clientes('administrador', 'gestor', 'docente', 'alumno');
  for (const quien of [c.administrador, c.gestor, c.docente]) {
    const perfiles = await ok(quien.get(`${G}/profiles`));
    expect(JSON.stringify(perfiles)).toContain('java21-junit');
    expect(perfiles).toHaveLength(1);
  }
  await ok(c.administrador.get(`${G}/jobs?status=QUEUED&size=5`));
  await rechaza(c.administrador.get(`${G}/jobs?size=101`), 400);
  for (const quien of [c.gestor, c.docente, c.alumno]) {
    await rechaza(quien.get(`${G}/jobs`), 403);
  }
  await rechaza(c.alumno.get(`${G}/profiles`), 403);
  await sinSesion(['get', `${G}/profiles`], ['get', `${G}/jobs`]);
});

test('el API del worker no atiende sin su credencial, ni con la sesión de una persona', async () => {
  const c = await clientes('administrador');
  const anonimo = await cliente();
  const pedido = { workerId: 'e2e', profiles: ['java21-junit'] };
  for (const quien of [anonimo, c.administrador]) {
    await rechaza(quien.post(`${G}/worker/claims`, { data: pedido }), 401);
    await rechaza(quien.get(`${G}/worker/jobs/${NADIE}/source`), 401);
    await rechaza(quien.get(`${G}/worker/jobs/${NADIE}/tests`), 401);
    await rechaza(quien.post(`${G}/worker/jobs/${NADIE}/result`, { data: {} }), 401);
  }
  await rechaza(anonimo.post(`${G}/worker/claims`, { data: pedido, headers: { Authorization: `Bearer ${'x'.repeat(40)}` } }), 401);
});

test('con la credencial, la cola vacía da 204 y un lease inventado no ve nada', async () => {
  test.skip(!CREDENCIAL, 'Falta AULAQUEST_GRADING_WORKER_TOKEN, la misma con la que arrancó la app.');
  const worker = await cliente();
  const cabeceras = { Authorization: `Bearer ${CREDENCIAL}` };
  await ok(worker.post(`${G}/worker/claims`, { data: { workerId: 'e2e', profiles: ['dotnet10-mstest'] }, headers: cabeceras }), 204);
  const lease = { ...cabeceras, 'X-Grading-Lease': 'x'.repeat(43) };
  await rechaza(worker.get(`${G}/worker/jobs/${NADIE}/source`, { headers: lease }), 404);
  await rechaza(worker.get(`${G}/worker/jobs/${NADIE}/tests`, { headers: lease }), 404);
  await rechaza(worker.post(`${G}/worker/jobs/${NADIE}/result`, {
    headers: lease, data: { outcome: 'COMPLETED', suites: [], durationMs: 1 },
  }), 404);
});
