import { expect, test } from '@playwright/test';
import { NADIE, cliente, clientes, miCuenta, ok, rechaza, sinSesion, unico } from '../apoyo/api';
import { CUENTAS, type Cuenta } from '../roles';

/** `docs/mapa-funcionalidades/cuentas.md` y los usuarios locales (`LocalDemoData`). */
const ROL: Record<Cuenta, string> = {
  administrador: 'ADMIN', gestor: 'GESTOR', docente: 'PROFESSOR', alumno: 'STUDENT', docente2: 'PROFESSOR', alumno2: 'STUDENT',
  ajeno_administrador: 'ADMIN', ajeno_gestor: 'GESTOR', ajeno_docente: 'PROFESSOR', ajeno_alumno: 'STUDENT',
};

test('sin sesión responde la versión', async () => {
  const anonimo = await cliente();
  expect((await ok(anonimo.get('/api/v1/version'))).version).toBeTruthy();
});

test('cada cuenta local entra en su organización con su rol', async () => {
  for (const cuenta of Object.keys(CUENTAS) as Cuenta[]) {
    const quien = await cliente(cuenta);
    const yo = await ok(quien.get('/api/v1/auth/me'));
    expect(yo.account, cuenta).toMatchObject({ email: CUENTAS[cuenta].email, role: ROL[cuenta] });
    expect(yo.organization.slug, cuenta).toBe(CUENTAS[cuenta].organizacion);
    await quien.dispose();
  }
  // Una cuenta de una organización no entra por la otra. La cuenta es nueva: los intentos fallidos se
  // cuentan por email y con una fija se acumularían entre corridas.
  const admin = await cliente('administrador');
  const email = `${unico('solo').replace(' ', '-')}@demo.test`;
  const password = 'una clave bien larga';
  await ok(admin.post('/api/v1/accounts', { data: { email, firstNames: 'Solo', lastNames: 'Demo', password } }), 201);
  const anonimo = await cliente();
  await rechaza(anonimo.post('/api/v1/auth/login', { data: { organization: 'demo2', email, password } }), 401,
    'invalid-credentials');
});

test('cuentas: listar, ver, crear un administrador y quién puede', async () => {
  const c = await clientes('administrador', 'gestor', 'docente', 'alumno', 'ajeno_administrador');
  const email = `${unico('adm').replace(' ', '-')}@demo.test`;
  const nueva = { email, firstNames: 'Otra', lastNames: 'Admin', password: 'una clave bien larga' };
  const creada = await ok(c.administrador.post('/api/v1/accounts', { data: nueva }), 201);
  expect(creada).toMatchObject({ role: 'ADMIN', status: 'ACTIVE', mustChangePassword: true });
  await rechaza(c.administrador.post('/api/v1/accounts', { data: nueva }), 409);
  await rechaza(c.administrador.post('/api/v1/accounts', { data: { ...nueva, email: `b-${email}`, password: 'corta' } }), 400);

  const ruta = `/api/v1/accounts/${creada.id}`;
  expect((await ok(c.gestor.get(ruta))).email).toBe(email);
  const pagina = await ok(c.gestor.get('/api/v1/accounts?page=0&size=2'));
  expect(pagina.items).toHaveLength(2);
  expect(pagina.totalItems).toBeGreaterThanOrEqual(7);
  await rechaza(c.administrador.get('/api/v1/accounts?size=101'), 400);
  await rechaza(c.gestor.post('/api/v1/accounts', { data: nueva }), 403);
  for (const quien of [c.docente, c.alumno]) {
    await rechaza(quien.get('/api/v1/accounts'), 403);
    await rechaza(quien.get(ruta), 403);
    await rechaza(quien.post('/api/v1/accounts', { data: nueva }), 403);
  }
  await rechaza(c.ajeno_administrador.get(ruta), 404);
  await rechaza(c.administrador.get(`/api/v1/accounts/${NADIE}`), 404);
  const delOtro = (await ok(c.ajeno_administrador.get('/api/v1/accounts?size=100'))).items;
  expect(delOtro.map((a: any) => a.email)).not.toContain((await miCuenta(c.alumno)).email);
  await sinSesion(['get', '/api/v1/accounts'], ['get', ruta], ['post', '/api/v1/accounts']);
});
