import { expect, test } from '@playwright/test';
import { armarCurso, clientes, ok, sql, unico } from '../apoyo/api';
import { personaNueva } from '../apoyo/personas';

/**
 * `docs/specs/chat-cifrado/`: el texto se lee por la API y en la base está cifrado. Con cuentas propias, porque el
 * tope de mensajes es por cuenta y `chat.spec.ts` usa las fijas.
 */
test('un mensaje se lee por la API y en la base está cifrado', async () => {
  const c = await clientes('administrador');
  const docente = await personaNueva(c.administrador, 'PROFESSOR');
  const alumno = await personaNueva(c.administrador, 'STUDENT');
  const { cohorte } = await armarCurso(docente.api, alumno.api);
  const sala = await ok(alumno.api.get(`/api/v1/chat/cohorts/${cohorte}/room`));
  const texto = unico('mensaje secreto');

  const mensaje = await ok(alumno.api.post(`/api/v1/chat/rooms/${sala.id}/messages`, { data: { body: texto } }), 201);

  const leidos = await ok(docente.api.get(`/api/v1/chat/rooms/${sala.id}/messages`));
  expect(leidos.map((m: any) => m.body)).toEqual([texto]);
  expect(
    sql(`select (body is null) || '|' || left(body_sealed, 3) || '|' || (strpos(body_sealed, '${texto}') = 0)
         from chat_message where id = '${mensaje.id}'`),
  ).toBe('true|v1:|true');
});
