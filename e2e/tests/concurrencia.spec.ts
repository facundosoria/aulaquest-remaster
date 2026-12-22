import { expect, test } from '@playwright/test';
import { armarCurso, clientes, crear, unico } from '../apoyo/api';

/**
 * Aprobar varias inscripciones a la vez: cada aprobación abre una cuenta después del commit, con la conexión del
 * pedido todavía tomada (`PLAN.md` §11 n.º 220). Con el pool mal medido, la aplicación entera dejaba de
 * responder 30 segundos.
 */
test('ocho aprobaciones a la vez se responden sin trabar la aplicación', async () => {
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
    c.docente.post(`/api/v1/courses/enrollments/${id}/approve`, { data: { reason: 'ok' } })));
  expect(respuestas.map((r) => r.status())).toEqual(Array(8).fill(200));
  expect(Date.now() - antes).toBeLessThan(10_000);
});
