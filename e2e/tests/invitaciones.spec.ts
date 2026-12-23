import { expect, test, type APIRequestContext } from '@playwright/test';
import { NADIE, armarCurso, cliente, clientes, crear, inscribir, ok, rechaza, sinSesion, unico } from '../apoyo/api';
import { delCorreo } from '../apoyo/correo';
import { ORGANIZACION } from '../roles';

/** `docs/mapa-funcionalidades/invitaciones.md`, con correos de verdad en la casilla de desarrollo. */
const CLAVE_ELEGIDA = 'una clave elegida bien larga';
const ENLACE = new RegExp(`/o/${ORGANIZACION}/activate\\?token=([\\w-]{40,})`);

const invitar = (quien: APIRequestContext, email: string, role: string) =>
  quien.post('/api/v1/accounts/invitations', { data: { email, firstNames: 'Persona', lastNames: 'Nueva', role } });
const activar = (quien: APIRequestContext, token: string, password = CLAVE_ELEGIDA) =>
  quien.post('/api/v1/auth/activation', { data: { token, password } });
const entrar = (quien: APIRequestContext, email: string, password = CLAVE_ELEGIDA) =>
  quien.post('/api/v1/auth/login', { data: { organization: ORGANIZACION, email, password } });
const correoNuevo = () => `${unico('inv').replace(' ', '-')}@demo.test`;

for (const [role, estado] of [['ADMIN', 'ACTIVE'], ['GESTOR', 'ACTIVE'], ['PROFESSOR', 'ACTIVE'], ['STUDENT', 'PENDING_COURSE']]) {
  test(`invitar a ${role}: llega el correo, elige su clave y entra`, async () => {
    const admin = await cliente('administrador');
    const persona = await cliente();
    const email = correoNuevo();
    const respuesta = await invitar(admin, email, role);
    const cuenta = await ok(respuesta, 201);
    expect(cuenta).toMatchObject({ email, role, status: 'PENDING_EMAIL' });
    await rechaza(entrar(persona, email), 401, 'invalid-credentials');

    const token = await delCorreo(email, ENLACE);
    expect(await respuesta.text()).not.toContain(token);
    await rechaza(activar(persona, token, 'corta'), 400, 'validation-error');
    const activada = await activar(persona, token);
    await ok(activada, 204);
    expect(activada.headers()['set-cookie']).toBeUndefined();
    await rechaza(activar(persona, token), 400, 'invalid-link');

    expect((await ok(entrar(persona, email))).account).toMatchObject({ role, mustChangePassword: false });
    expect((await ok(persona.get('/api/v1/auth/me'))).account.email).toBe(email);
    expect((await ok(admin.get(`/api/v1/accounts/${cuenta.id}`))).status).toBe(estado);
  });
}

test('el alumno invitado queda activo cuando el docente le aprueba la inscripción, y sigue activo si lo retira', async () => {
  const c = await clientes('administrador', 'docente');
  const email = correoNuevo();
  const { id } = await ok(invitar(c.administrador, email, 'STUDENT'), 201);
  const estado = async () => (await ok(c.administrador.get(`/api/v1/accounts/${id}`))).status;
  const persona = await cliente();
  await ok(activar(persona, await delCorreo(email, ENLACE)), 204);
  await ok(entrar(persona, email));

  const curso = await armarCurso(c.docente);
  const rechazada = await crear(persona, '/api/v1/courses/enrollments', {
    invitationCode: curso.codigo, studentNumber: unico('L').replace(' ', '-'),
  });
  await ok(c.docente.post(`/api/v1/courses/enrollments/${rechazada.id}/reject`, { data: { reason: 'no' } }));
  expect(await estado()).toBe('PENDING_COURSE');

  const otro = await armarCurso(c.docente);
  const inscripcion = await inscribir(c.docente, persona, otro.codigo);
  expect(await estado()).toBe('ACTIVE');
  await ok(c.docente.post(`/api/v1/courses/enrollments/${inscripcion}/withdraw`, { data: { reason: 'se fue' } }));
  expect(await estado()).toBe('ACTIVE');
});

test('reenviar: sirve el enlace nuevo y no el anterior; el cuarto reenvío se frena', async () => {
  const admin = await cliente('administrador');
  const persona = await cliente();
  const email = correoNuevo();
  const { id } = await ok(invitar(admin, email, 'PROFESSOR'), 201);
  const primero = await delCorreo(email, ENLACE);
  const reenviar = () => admin.post(`/api/v1/accounts/${id}/invitation`);
  await ok(reenviar(), 204);
  const segundo = await delCorreo(email, ENLACE, primero);
  await rechaza(activar(persona, primero), 400, 'invalid-link');
  await ok(activar(persona, segundo), 204);
  await rechaza(reenviar(), 409);

  const otra = await ok(invitar(admin, correoNuevo(), 'STUDENT'), 201);
  for (let i = 0; i < 3; i++) {
    await ok(admin.post(`/api/v1/accounts/${otra.id}/invitation`), 204);
  }
  await rechaza(admin.post(`/api/v1/accounts/${otra.id}/invitation`), 429);
});

test('anular: el enlace deja de servir y el correo se puede invitar otra vez', async () => {
  const admin = await cliente('administrador');
  const persona = await cliente();
  const email = correoNuevo();
  const { id } = await ok(invitar(admin, email, 'STUDENT'), 201);
  const token = await delCorreo(email, ENLACE);
  await rechaza(invitar(admin, email, 'STUDENT'), 409);
  await ok(admin.delete(`/api/v1/accounts/${id}/invitation`), 204);
  await rechaza(activar(persona, token), 400, 'invalid-link');
  expect((await ok(admin.get(`/api/v1/accounts/${id}`))).status).toBe('DEACTIVATED');
  await rechaza(admin.delete(`/api/v1/accounts/${id}/invitation`), 409);

  await ok(invitar(admin, email, 'STUDENT'), 201);
  await ok(activar(persona, await delCorreo(email, ENLACE, token)), 204);
  await ok(entrar(persona, email));
});

test('quién puede invitar, reenviar y anular', async () => {
  const c = await clientes('administrador', 'gestor', 'docente', 'alumno', 'ajeno_administrador');
  const email = correoNuevo();
  const { id } = await ok(invitar(c.administrador, email, 'ADMIN'), 201);
  const ruta = `/api/v1/accounts/${id}/invitation`;
  await rechaza(invitar(c.gestor, correoNuevo(), 'ADMIN'), 403);
  for (const quien of [c.gestor, c.docente, c.alumno]) {
    await rechaza(quien.post(ruta), 403);
    await rechaza(quien.delete(ruta), 403);
  }
  for (const quien of [c.docente, c.alumno]) {
    await rechaza(invitar(quien, correoNuevo(), 'STUDENT'), 403);
  }
  await rechaza(c.ajeno_administrador.post(ruta), 404);
  await rechaza(c.ajeno_administrador.delete(ruta), 404);
  await rechaza(c.administrador.post(`/api/v1/accounts/${NADIE}/invitation`), 404);
  await ok(invitar(c.gestor, correoNuevo(), 'GESTOR'), 201);
  await rechaza(invitar(c.administrador, correoNuevo(), 'DUEÑO'), 400);
  await sinSesion(['post', '/api/v1/accounts/invitations'], ['post', ruta], ['delete', ruta]);
  await ok(c.administrador.delete(ruta), 204);
});
