import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { armarCurso, cliente, clientes, enDias, miCuenta, ok, rechaza, unico } from '../apoyo/api';

/**
 * Entradas que PostgreSQL no puede guardar: un carácter NUL (`\u0000`) o una fecha fuera de su rango. La
 * aplicación no las revisa, la base las rechaza y el manejador de errores lo traduce como si fuera un choque
 * de datos: 409, a veces con un mensaje falso. Cada caso está en `test.fail()` para que avise al arreglarse.
 */
const NUL = 'a\u0000b';
const MOTIVO = 'Responde 409 (violación de integridad en la base) a una entrada inválida';

test('entrar con un email con NUL es credencial inválida', async () => {
  // `identity-entrar/spec.md:66`: un email que no existe recibe 401. Sin sesión, cualquiera lo dispara.
  test.fail(true, MOTIVO);
  const anonimo = await cliente();
  await rechaza(anonimo.post('/api/v1/auth/login', { data: { organization: 'demo', email: `${randomUUID()}${NUL}`, password: 'x' } }), 401);
});

test('una materia con NUL en el nombre es un 400', async () => {
  // `AGENTS.md` regla 8 y `materias.md`: 409 es solo para un nombre repetido.
  test.fail(true, MOTIVO);
  const c = await clientes('docente');
  await rechaza(c.docente.post('/api/v1/courses/course-bases', { data: { name: `${unico()}${NUL}` } }), 400);
});

test('un ajuste con NUL en el motivo es un 400, no "ese id ya se usó"', async () => {
  // `ajuste-manual.md`, "Topes"; el 409 es solo para el mismo `grantId` con otros datos.
  test.fail(true, MOTIVO);
  const c = await clientes('docente', 'alumno');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  await rechaza(c.docente.post(`/api/v1/economy/cohorts/${cohorte}/coin-grants`, {
    data: {
      grantId: randomUUID(), operation: 'CREDIT', amount: 1, concept: 'OTHER', reason: NUL,
      studentIds: [(await miCuenta(c.alumno)).id],
    },
  }), 400);
});

test('una cohorte que termina en el año 999999999 es un 400', async () => {
  // `courses/spec.md:157`: las fechas inválidas de una cohorte reciben 400.
  test.fail(true, MOTIVO);
  const c = await clientes('docente');
  const materia = await ok(c.docente.post('/api/v1/courses/course-bases', { data: { name: unico() } }), 201);
  const respuesta = await c.docente.post('/api/v1/courses/cohorts', {
    data: { courseBaseId: materia.id, startDate: enDias(2).slice(0, 10), endDate: '+999999999-12-31' },
  });
  expect(respuesta.status(), await respuesta.text()).toBe(400);
});
