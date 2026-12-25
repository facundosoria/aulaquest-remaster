import { expect, test, type APIRequestContext } from '@playwright/test';
import { armarCurso, cliente, clientes, ok, rechaza, sinSesion, unico } from '../apoyo/api';
import { delCorreo } from '../apoyo/correo';
import { personaNueva } from '../apoyo/personas';
import { ORGANIZACION, USUARIOS } from '../roles';

/**
 * `docs/mapa-funcionalidades/padron.md`: de la lista del docente al alumno validado, invitando y entrando por el
 * código. Los correos son inventados y van a la casilla de desarrollo.
 */
const BASE = '/api/v1/courses/cohorts';
const ENCABEZADO = 'email,first_names,last_names,student_number\n';
const CLAVE_ELEGIDA = 'una clave elegida bien larga';
const ENLACE = new RegExp(`/o/${ORGANIZACION}/activate\\?token=([\\w-]{40,})`);
const AVISO = /(Figurás en la lista de)/;

const correoNuevo = (nombre: string) => `${nombre}.${unico('p').replace(' ', '')}@example.com`;
const subir = (docente: APIRequestContext, cohorte: string, filas: string) =>
  docente.post(`${BASE}/${cohorte}/roster/import`, {
    data: Buffer.from(ENCABEZADO + filas), headers: { 'Content-Type': 'text/csv' },
  });
const fila = async (docente: APIRequestContext, cohorte: string, email: string) =>
  (await ok(docente.get(`${BASE}/${cohorte}/roster?size=100`))).items.find((una: any) => una.email === email);
/** La tarea corre cada 5 segundos. */
const esperarEstado = (docente: APIRequestContext, cohorte: string, email: string, estado: string) =>
  expect.poll(async () => (await fila(docente, cohorte, email)).status, { timeout: 20_000 }).toBe(estado);
const registrar = (quien: APIRequestContext, invitationCode: string, email: string) =>
  quien.post('/api/v1/auth/registration', { data: { organization: ORGANIZACION, invitationCode, email } });

/** Activa con el enlace del correo, entra y confirma la cohorte que lo espera. */
async function activarYConfirmar(docente: APIRequestContext, cohorte: string, codigo: string, email: string,
  legajo: string) {
  const persona = await cliente();
  const token = await delCorreo(email, ENLACE);
  await ok(persona.post('/api/v1/auth/activation', { data: { token, password: CLAVE_ELEGIDA } }), 204);
  await ok(persona.post('/api/v1/auth/login', {
    data: { organization: ORGANIZACION, email, password: CLAVE_ELEGIDA },
  }));
  expect((await fila(docente, cohorte, email)).status).toBe('ACTIVATED');

  const esperan = await ok(persona.get('/api/v1/courses/enrollments/available'));
  expect(esperan).toEqual([expect.objectContaining({ cohortId: cohorte, invitationCode: codigo })]);
  const inscripcion = await ok(persona.post('/api/v1/courses/enrollments', { data: { invitationCode: codigo } }), 201);
  expect(inscripcion).toMatchObject({ status: 'VALIDATED', type: 'ROSTER', studentNumber: legajo });
  expect((await fila(docente, cohorte, email)).status).toBe('ENROLLED');
  expect((await ok(persona.get('/api/v1/auth/me'))).account.email).toBe(email);
  await persona.dispose();
}

test('subir la lista, invitar, activar y confirmar', async () => {
  const c = await clientes('docente', 'alumno', 'administrador');
  // Uno por corrida: el aviso tiene tope por persona y la casilla guarda los de antes.
  const conCuenta = await personaNueva(c.administrador, 'STUDENT');
  const curso = await armarCurso(c.docente);
  const invitar = () => c.docente.post(`${BASE}/${curso.cohorte}/roster/invitations`);
  const nueva = correoNuevo('invitada');
  const legajo = unico('L').replace(' ', '-');
  const archivo = `${nueva},Ana,Invitada,${legajo}\n`
    + `${conCuenta.email},Alumno,Activo,\n`
    + `${USUARIOS.docente},Docente,Listado,\n`;
  expect(await ok(subir(c.docente, curso.cohorte, archivo))).toMatchObject({ added: 3, rejected: 0 });
  await sinSesion(['post', `${BASE}/${curso.cohorte}/roster/invitations`]);
  await rechaza(c.alumno.post(`${BASE}/${curso.cohorte}/roster/invitations`), 403);

  expect(await ok(invitar(), 202)).toEqual({ queued: 3 });
  expect(await ok(invitar(), 202)).toEqual({ queued: 0 });
  await esperarEstado(c.docente, curso.cohorte, nueva, 'INVITED');
  await esperarEstado(c.docente, curso.cohorte, USUARIOS.docente, 'CANNOT_INVITE');
  // El alumno que ya tiene cuenta recibe el aviso, y se lo muestra como activado.
  await esperarEstado(c.docente, curso.cohorte, conCuenta.email, 'ACTIVATED');
  await delCorreo(conCuenta.email, AVISO);
  await rechaza(c.docente.get(`${BASE}/${curso.cohorte}/roster?status=ACTIVATED`), 400);

  await activarYConfirmar(c.docente, curso.cohorte, curso.codigo, nueva, legajo);
});

test('entrar por el código: registrarse, activar y confirmar', async () => {
  const c = await clientes('docente');
  const curso = await armarCurso(c.docente);
  const anonimo = await cliente();
  const listada = correoNuevo('listada');
  const afuera = correoNuevo('afuera');
  const legajo = unico('L').replace(' ', '-');
  await ok(subir(c.docente, curso.cohorte, `${listada},Beto,Listado,${legajo}\n`));

  // La misma respuesta esté o no, y con un código que no existe.
  const respuestas = [
    await registrar(anonimo, curso.codigo, afuera),
    await registrar(anonimo, 'NOEXISTE22', listada),
    await registrar(anonimo, curso.codigo, listada.toUpperCase()),
  ];
  for (const respuesta of respuestas) {
    expect(respuesta.status()).toBe(202);
    expect(await respuesta.text()).toBe('');
  }
  await esperarEstado(c.docente, curso.cohorte, listada, 'INVITED');
  await delCorreo(listada, ENLACE);
  const casilla = process.env.AULAQUEST_MAILPIT_URL ?? 'http://localhost:8025';
  expect((await ok(anonimo.get(`${casilla}/api/v1/search`, { params: { query: `to:${afuera}` } }))).messages)
    .toHaveLength(0);

  // Ya pidió dos veces con ese correo: entra una más y la cuarta se frena.
  await ok(registrar(anonimo, 'NOEXISTE22', listada), 202);
  await rechaza(registrar(anonimo, curso.codigo, listada), 429);
  await rechaza(anonimo.post('/api/v1/auth/registration', {
    data: { organization: 'no-existe', invitationCode: curso.codigo, email: afuera },
  }), 404);
  await rechaza(anonimo.post('/api/v1/auth/registration', { data: {} }), 400);

  await activarYConfirmar(c.docente, curso.cohorte, curso.codigo, listada, legajo);
  await anonimo.dispose();
});
