import { expect, test, type APIRequestContext } from '@playwright/test';
import { cliente, ok, rechaza, sql, unico } from '../apoyo/api';
import { delCorreo } from '../apoyo/correo';
import { CLAVE } from '../roles';

/**
 * `docs/mapa-funcionalidades/terminos.md`. Todo pasa en una organización propia: publicar en `demo` dejaría a los demás
 * recorridos con términos por aceptar. El vencimiento del plazo lo cubren los tests del backend.
 */
const AUTH = '/api/v1/auth';

/** Una organización nueva con un administrador y un docente que ya activaron su cuenta. */
function organizacionPropia() {
  const slug = unico('terminos').replace(' ', '-');
  const administrador = `administrador@${slug}.test`;
  const docente = `docente@${slug}.test`;
  sql(`with o as (
         insert into identity_organization (id, slug, name, status, email_second_factor, created_at, version)
         values (gen_random_uuid(), '${slug}', '${slug}', 'ACTIVE', false, now(), 0) returning id)
       insert into identity_account (id, organization_id, email, first_names, last_names, role, status, password_hash,
                                     must_change_password, created_at, version)
       select gen_random_uuid(), o.id, c.email, 'Persona', 'Prueba', c.role, 'ACTIVE', a.password_hash, false, now(), 0
       from o, (values ('${administrador}', 'ADMIN'), ('${docente}', 'PROFESSOR')) as c(email, role),
            identity_account a join identity_organization d on d.id = a.organization_id
       where d.slug = 'demo' and a.email = 'alumno@demo.test'`);
  return { slug, administrador, docente };
}

async function sesion(organization: string, email: string, password = CLAVE): Promise<APIRequestContext> {
  const quien = await cliente();
  await ok(quien.post(`${AUTH}/login`, { data: { organization, email, password } }));
  return quien;
}

async function publicar(administrador: APIRequestContext, content: string, summary?: string) {
  const borrador = await ok(administrador.put('/api/v1/terms/draft', { data: { content, summary } }));
  return ok(
    administrador.post('/api/v1/terms/versions', {
      data: { draftId: borrador.id, draftRevision: borrador.revision, accept: true },
    }),
    201,
  );
}

const faltante = async (quien: APIRequestContext) => (await ok(quien.get(`${AUTH}/me`))).terms;
const aceptar = (quien: APIRequestContext, version: number) => quien.post(`${AUTH}/terms/acceptances`, { data: { version } });
const aceptadas = async (quien: APIRequestContext) =>
  (await ok(quien.get(`${AUTH}/terms/acceptances`))).items.map((a: { version: number }) => a.version);

test('publicar, activar aceptando y que quien ya estaba vea lo que le falta y lo acepte', async () => {
  const { slug, administrador, docente } = organizacionPropia();
  const admin = await sesion(slug, administrador);
  const yaEstaba = await sesion(slug, docente);
  const anonimo = await cliente();
  const vigente = () => ok(anonimo.get(`${AUTH}/terms?organization=${slug}`));

  expect(await vigente()).toEqual({ version: null });
  expect(await faltante(yaEstaba)).toBeUndefined();

  expect((await publicar(admin, 'Texto de prueba')).version).toBe(1);
  expect(await vigente()).toMatchObject({ version: 1, content: 'Texto de prueba' });
  expect(await faltante(admin)).toBeUndefined();
  expect(await faltante(yaEstaba)).toMatchObject({ version: 1, blocking: false });
  await ok(yaEstaba.get('/api/v1/notifications'));

  // Quien activa ahora acepta en ese paso: sin el número el enlace no se gasta.
  const nueva = `nueva@${slug}.test`;
  await ok(
    admin.post('/api/v1/accounts/invitations', {
      data: { email: nueva, firstNames: 'Persona', lastNames: 'Nueva', role: 'PROFESSOR' },
    }),
    201,
  );
  const token = await delCorreo(nueva, /activate\?token=([\w-]+)/);
  const activar = (termsVersion?: number) =>
    anonimo.post(`${AUTH}/activation`, { data: { token, password: 'una clave nueva y larga', termsVersion } });
  expect(await rechaza(activar(), 409, 'terms-outdated')).toMatchObject({ currentVersion: 1 });
  await ok(activar(1), 204);
  const recien = await sesion(slug, nueva, 'una clave nueva y larga');
  expect(await faltante(recien)).toBeUndefined();
  expect(await aceptadas(recien)).toEqual([1]);

  await ok(aceptar(yaEstaba, 1), 204);
  expect(await faltante(yaEstaba)).toBeUndefined();

  expect((await publicar(admin, 'Texto de prueba dos', 'Cambia el dos')).version).toBe(2);
  expect(await faltante(yaEstaba)).toMatchObject({ version: 2, blocking: false });
  await rechaza(aceptar(yaEstaba, 1), 409, 'terms-outdated');
  await ok(aceptar(yaEstaba, 2), 204);
  expect(await aceptadas(yaEstaba)).toEqual([2, 1]);
  const versiones = (await ok(admin.get('/api/v1/terms/versions'))).items;
  expect(versiones.map((v: { version: number; accepted: number; missing: number }) => [v.version, v.accepted, v.missing]))
    .toEqual([[2, 2, 1], [1, 3, 0]]);
});
