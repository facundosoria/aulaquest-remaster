import { expect, test } from '@playwright/test';
import { armarCurso, clientes, crear, unico } from '../apoyo/api';

/**
 * Aprobar varias inscripciones a la vez agota el pool de conexiones: cada aprobación retiene dos (la del
 * pedido y la del oyente de `economy`) y pide una tercera. Con cinco o más, las diez del pool quedan tomadas
 * y la aplicación entera deja de responder 30 segundos; los oyentes fallan y las cuentas no se abren.
 *
 * Corre sola y al final (proyecto `al-final`), porque mientras dura no responde nada.
 */
test('ocho aprobaciones a la vez se responden sin trabar la aplicación', async () => {
  // `economy/plan.md`, "Riesgos", da por hecho que "con el pool por defecto (10) no se nota".
  test.fail(true, 'El oyente de StudentEnrolled agota el pool de conexiones: 30 segundos sin responder');
  test.setTimeout(100_000);
  const c = await clientes('docente', 'alumno');
  const pendientes: string[] = [];
  for (let i = 0; i < 8; i++) {
    const { codigo } = await armarCurso(c.docente);
    const inscripcion = await crear(c.alumno, '/api/v1/courses/enrollments', {
      invitationCode: codigo, studentNumber: unico('L').replace(' ', '-'),
    });
    pendientes.push(inscripcion.id);
  }
  const antes = Date.now();
  const respuestas = await Promise.all(pendientes.map((id) =>
    c.docente.post(`/api/v1/courses/enrollments/${id}/approve`, { data: { reason: 'ok' }, timeout: 90_000 })));
  expect(respuestas.map((r) => r.status())).toEqual(Array(8).fill(200));
  expect(Date.now() - antes).toBeLessThan(10_000);
});
