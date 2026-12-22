import { expect, test, type APIRequestContext } from '@playwright/test';
import { cliente, ok, rechaza, sinSesion, sql, unico } from '../apoyo/api';
import { CLAVE, ORGANIZACION, USUARIOS } from '../roles';

/**
 * `docs/mapa-funcionalidades/{iniciar-sesion,clave,segundo-factor}.md`. Cada prueba crea su propia cuenta:
 * nunca toca la clave de los usuarios fijos.
 */
const CASILLA = process.env.AULAQUEST_MAILPIT_URL ?? 'http://localhost:8025';
const AUTH = '/api/v1/auth';

async function cuentaNueva() {
  const admin = await cliente('administrador');
  const email = `${unico('clave').replace(' ', '-')}@demo.test`;
  const clave = 'clave inicial muy larga';
  await ok(admin.post('/api/v1/accounts', { data: { email, firstNames: 'P', lastNames: 'Clave', password: clave } }), 201);
  await admin.dispose();
  return { email, clave };
}

const entrar = (quien: APIRequestContext, email: string, password: string, organization = ORGANIZACION) =>
  quien.post(`${AUTH}/login`, { data: { organization, email, password } });

/** El texto del último correo a esa dirección que cumple el patrón. */
async function delCorreo(para: string, patron: RegExp, distintoDe?: string): Promise<string> {
  const http = await cliente();
  let hallado = '';
  await expect(async () => {
    const { messages } = await ok(http.get(`${CASILLA}/api/v1/search`, { params: { query: `to:${para}` } }));
    for (const mensaje of messages) {
      const { Text } = await ok(http.get(`${CASILLA}/api/v1/message/${mensaje.ID}`));
      const valor = patron.exec(Text)?.[1];
      if (valor && valor !== distintoDe) {
        hallado = valor;
        return;
      }
    }
    expect(hallado, `sin correo para ${para}`).not.toBe('');
  }).toPass({ timeout: 15_000, intervals: [100, 200, 300, 500] });
  await http.dispose();
  return hallado;
}

test('entrar, renovar, salir y la protección del origen', async () => {
  const yo = await cliente();
  await rechaza(entrar(yo, USUARIOS.alumno, 'x', 'no-existe'), 404);
  // Email nuevo cada vez: los intentos fallidos se cuentan por email y se acumulan entre corridas.
  await rechaza(entrar(yo, `${unico('nadie').replace(' ', '-')}@demo.test`, CLAVE), 401, 'invalid-credentials');
  const { email, clave } = await cuentaNueva();
  await rechaza(entrar(yo, email, 'equivocada'), 401, 'invalid-credentials');
  const respuesta = await entrar(yo, email, clave);
  await ok(respuesta);
  const galletas = respuesta.headersArray().filter((h) => h.name.toLowerCase() === 'set-cookie').map((h) => h.value);
  expect(galletas).toHaveLength(2);
  for (const galleta of galletas) {
    expect(galleta).toContain('HttpOnly');
    expect(galleta).toContain('SameSite=Strict');
  }
  await ok(yo.get(`${AUTH}/me`));
  await rechaza(yo.post(`${AUTH}/logout`, { headers: { Origin: 'http://ajeno.test' } }), 403);
  const renovada = await yo.post(`${AUTH}/refresh`);
  expect(renovada.status(), await renovada.text()).toBe(200);
  const viejas = await yo.storageState();
  const salida = await yo.post(`${AUTH}/logout`);
  expect([200, 204]).toContain(salida.status());
  const conViejas = await cliente();
  const cookies = viejas.cookies.map((c) => `${c.name}=${c.value}`).join('; ');
  await rechaza(conViejas.get(`${AUTH}/me`, { headers: { Cookie: cookies } }), 401);
  await rechaza(conViejas.post(`${AUTH}/refresh`, { headers: { Cookie: cookies } }), 401);
});

test('el sexto intento de entrar se bloquea, también con la clave correcta', async () => {
  const { email, clave } = await cuentaNueva();
  const yo = await cliente();
  for (let i = 0; i < 5; i++) {
    await rechaza(entrar(yo, email, 'equivocada'), 401);
  }
  const frenado = await entrar(yo, email, clave);
  expect((await rechaza(frenado, 429, 'too-many-attempts')).retryAfterSeconds).toBeGreaterThan(0);
  expect(frenado.headers()['retry-after']).toBeTruthy();
});

test('clave inicial, cambio de clave y recuperación por correo', async () => {
  const { email, clave } = await cuentaNueva();
  const yo = await cliente();
  expect((await ok(entrar(yo, email, clave))).account.mustChangePassword).toBe(true);
  // Con la clave inicial solo puede ver quién es, cambiarla y salir.
  await ok(yo.get(`${AUTH}/me`));
  await rechaza(yo.get('/api/v1/accounts'), 403, 'password-change-required');
  const cambiar = (currentPassword: string, newPassword: string) =>
    yo.post(`${AUTH}/password/change`, { data: { currentPassword, newPassword } });
  await rechaza(cambiar('equivocada', 'otra clave bien larga'), 401, 'invalid-credentials');
  await rechaza(cambiar(clave, clave), 400);
  await rechaza(cambiar(clave, 'corta'), 400);
  await ok(cambiar(clave, 'segunda clave bien larga'), 204);
  await rechaza(yo.get(`${AUTH}/me`), 401);
  await ok(entrar(yo, email, 'segunda clave bien larga'));
  await ok(yo.get('/api/v1/accounts'));

  const anonimo = await cliente();
  await ok(anonimo.post(`${AUTH}/password/reset`, { data: { organization: ORGANIZACION, email } }), 204);
  await ok(anonimo.post(`${AUTH}/password/reset`, { data: { organization: ORGANIZACION, email: `no-${email}` } }), 204);
  const token = await delCorreo(email, /reset\?token=([\w-]+)/);
  const confirmar = (newPassword: string, t = token) =>
    anonimo.post(`${AUTH}/password/reset/confirm`, { data: { token: t, newPassword } });
  await rechaza(confirmar('corta'), 400);
  await ok(confirmar('tercera clave bien larga'), 204);
  await rechaza(confirmar('cuarta clave bien larga'), 400, 'invalid-link');
  await rechaza(confirmar('cuarta clave bien larga', 'inventado'), 400, 'invalid-link');
  await rechaza(yo.get(`${AUTH}/me`), 401);
  await rechaza(entrar(anonimo, email, 'segunda clave bien larga'), 401);
  await ok(entrar(anonimo, email, 'tercera clave bien larga'));
  await sinSesion(['post', `${AUTH}/password/change`]);
});

test('segundo factor: código por correo, reenvío y código equivocado', async () => {
  // La API no deja prenderlo por organización: se arma una propia por SQL, así `demo` queda como estaba.
  const slug = unico('2fa').replace(' ', '-');
  const email = `${slug}@demo.test`;
  sql(`with o as (
         insert into identity_organization (id, slug, name, status, email_second_factor, created_at, version)
         values (gen_random_uuid(), '${slug}', '${slug}', 'ACTIVE', true, now(), 0) returning id)
       insert into identity_account (id, organization_id, email, first_names, last_names, role, status, password_hash,
                                     must_change_password, created_at, version)
       select gen_random_uuid(), o.id, '${email}', 'Segundo', 'Factor', 'STUDENT', 'ACTIVE', a.password_hash, false, now(), 0
       from o, identity_account a join identity_organization d on d.id = a.organization_id
       where d.slug = 'demo' and a.email = 'alumno@demo.test'`);
  const yo = await cliente();
  const pedido = await entrar(yo, email, CLAVE, slug);
  const desafio = await ok(pedido, 202);
  expect(desafio.maskedEmail).toContain('***@demo.test');
  expect(pedido.headersArray().some((h) => h.name.toLowerCase() === 'set-cookie')).toBe(false);
  const patron = /\b(\d{6})\b/;
  const primero = await delCorreo(email, patron);
  const verificar = (code: string) => yo.post(`${AUTH}/2fa/verify`, { data: { challengeId: desafio.challengeId, code } });
  await rechaza(verificar(primero === '000000' ? '000001' : '000000'), 400, 'invalid-code');
  const reenvio = await yo.post(`${AUTH}/2fa/resend`, { data: { challengeId: desafio.challengeId } });
  expect([200, 202, 204], await reenvio.text()).toContain(reenvio.status());
  const segundo = await delCorreo(email, patron, primero);
  await rechaza(verificar(primero), 400, 'invalid-code');
  expect((await ok(verificar(segundo))).account.email).toBe(email);
  await ok(yo.get(`${AUTH}/me`));
  await rechaza(verificar(segundo), 400, 'invalid-code');

  // Con cinco códigos equivocados el desafío muere, aunque después llegue el correcto.
  const otro = await ok(entrar(yo, email, CLAVE, slug), 202);
  const tercero = await delCorreo(email, patron, segundo);
  const probar = (code: string) => yo.post(`${AUTH}/2fa/verify`, { data: { challengeId: otro.challengeId, code } });
  for (let i = 0; i < 5; i++) {
    await rechaza(probar(tercero === '000000' ? '000001' : '000000'), 400, 'invalid-code');
  }
  await rechaza(probar(tercero), 400, 'invalid-code');
});
