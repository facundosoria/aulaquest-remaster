import { expect, test } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { armarCurso, cliente, clientes, miCuenta, ok, rechaza, sql, unico } from '../apoyo/api';
import { delCorreo } from '../apoyo/correo';
import { CLAVE_PROPIA, entrar, personaNueva } from '../apoyo/personas';
import { ORGANIZACION } from '../roles';

/** `docs/specs/identity-cuentas/spec.md`. Cada prueba corta o cambia solo cuentas que ella misma crea. */
const cuenta = (id: string) => `/api/v1/accounts/${id}`;
const YO = '/api/v1/auth/me';

test('suspender corta la sesión en el acto y reactivar deja volver a entrar', async () => {
  const c = await clientes('administrador', 'gestor');
  const docente = await personaNueva(c.administrador, 'PROFESSOR');
  await ok(docente.api.get(YO));

  await ok(c.administrador.post(`${cuenta(docente.id)}/suspension`), 204);
  await rechaza(docente.api.get(YO), 401);
  await rechaza(docente.api.post('/api/v1/auth/refresh'), 401);
  const otraVez = await cliente();
  await rechaza(entrar(otraVez, docente.email), 403, 'account-suspended');
  // La suspendió un administrador: el gestor no la levanta.
  await rechaza(c.gestor.delete(`${cuenta(docente.id)}/suspension`), 403, 'forbidden');

  await ok(c.administrador.delete(`${cuenta(docente.id)}/suspension`), 204);
  await rechaza(docente.api.get(YO), 401);
  await ok(entrar(otraVez, docente.email));
  await ok(otraVez.get(YO));

  // La que puso un gestor sí la levanta un gestor.
  await ok(c.gestor.post(`${cuenta(docente.id)}/suspension`), 204);
  await ok(c.gestor.delete(`${cuenta(docente.id)}/suspension`), 204);
});

test('cambiar el rol cierra la sesión y los permisos nuevos valen al volver a entrar', async () => {
  const c = await clientes('administrador');
  const persona = await personaNueva(c.administrador, 'PROFESSOR');
  await rechaza(persona.api.get('/api/v1/accounts'), 403);

  await ok(c.administrador.put(`${cuenta(persona.id)}/role`, { data: { role: 'GESTOR' } }));
  await rechaza(persona.api.get(YO), 401);
  await ok(entrar(persona.api, persona.email));
  expect((await miCuenta(persona.api)).role).toBe('GESTOR');
  await ok(persona.api.get('/api/v1/accounts'));
});

test('con una cohorte sin archivar o una inscripción no se cambia el rol', async () => {
  const c = await clientes('administrador');
  const docente = await personaNueva(c.administrador, 'PROFESSOR');
  const alumno = await personaNueva(c.administrador, 'STUDENT');
  const curso = await armarCurso(docente.api, alumno.api);
  const cambiar = (id: string, role: string) => c.administrador.put(`${cuenta(id)}/role`, { data: { role } });

  await rechaza(cambiar(docente.id, 'GESTOR'), 409, 'conflict');
  await rechaza(cambiar(alumno.id, 'PROFESSOR'), 409, 'conflict');
  // Rechazado no toca nada: las sesiones siguen.
  await ok(docente.api.get(YO));
  await ok(alumno.api.get(YO));

  await ok(docente.api.post(`/api/v1/courses/enrollments/${curso.inscripciones[0]}/withdraw`, { data: { reason: 'Se va' } }));
  await ok(cambiar(alumno.id, 'PROFESSOR'));
});

test('cada persona corrige su nombre y queda la constancia', async () => {
  const c = await clientes('administrador');
  const persona = await personaNueva(c.administrador, 'STUDENT');
  const apellido = unico('Apellido');

  await ok(persona.api.patch(YO, { data: { firstNames: '  María    José ', lastNames: apellido } }));

  expect(await miCuenta(persona.api)).toMatchObject({ firstNames: 'María José', lastNames: apellido, role: 'STUDENT' });
  // No hay endpoint que lea la constancia.
  expect(
    sql(`select action || '|' || (actor_id = account_id) || '|' || previous_value || '|' || new_value
         from identity_account_change where account_id = '${persona.id}'`),
  ).toBe(`NAME_CHANGED|true|Persona Nueva|María José ${apellido}`);
});

/**
 * El comando tal como está en `backend/README.md`. En Windows es el bloque de PowerShell, cambiando solo la
 * organización y el correo; en otro sistema, el mismo `java -jar` con los mismos parámetros.
 */
function comandoDeRecuperacion(backend: string, email: string): string {
  // La configuración local de la aplicación; los parámetros del comando quedan como en el README.
  const opciones = { cwd: backend, encoding: 'utf8' as const, env: { ...process.env, SPRING_PROFILES_ACTIVE: 'local' } };
  if (process.platform === 'win32') {
    const bloque = [...readFileSync(path.join(backend, 'README.md'), 'utf8').matchAll(/```powershell\r?\n([\s\S]*?)```/g)]
      .map((hallado) => hallado[1])
      .find((texto) => texto.includes('recover-admin.organization'))!;
    const comando = bloque.replace('escuela-demo', ORGANIZACION).replace('el-que-tiene-hoy@escuela.test', email);
    return execFileSync('powershell', ['-NoProfile', '-Command', comando], opciones);
  }
  const jar = readdirSync(path.join(backend, 'target')).find((nombre) => /^aulaquest-backend-.*\.jar$/.test(nombre))!;
  return execFileSync('java', ['-jar', path.join('target', jar),
    `--aulaquest.identity.recover-admin.organization=${ORGANIZACION}`,
    `--aulaquest.identity.recover-admin.email=${email}`], opciones);
}

test('el comando del servidor le devuelve el acceso a un administrador', async () => {
  const backend = path.join(__dirname, '..', '..', 'backend');
  const objetivo = path.join(backend, 'target');
  test.skip(
    !existsSync(objetivo) || !readdirSync(objetivo).some((nombre) => /^aulaquest-backend-.*\.jar$/.test(nombre)),
    'Falta el jar: cd backend && ./mvnw package -DskipTests',
  );
  test.setTimeout(120_000);
  const c = await clientes('administrador');
  const perdido = await personaNueva(c.administrador, 'ADMIN');

  const salida = comandoDeRecuperacion(backend, perdido.email).split(/\r?\n/);
  const aviso = salida.findIndex((linea) => linea.endsWith('sirve una vez:'));
  expect(aviso, 'el comando no emitió un código').toBeGreaterThanOrEqual(0);
  const token = salida[aviso + 1].trim();

  const nuevo = `${unico('rec').replace(' ', '-')}@demo.test`;
  const clave = 'otra clave elegida con ñ';
  const anonimo = await cliente();
  const canjear = () => anonimo.post('/api/v1/auth/admin-recovery', { data: { token, email: nuevo, password: clave } });
  await ok(canjear(), 204);

  await rechaza(canjear(), 400, 'invalid-link');
  await rechaza(perdido.api.get(YO), 401);
  await rechaza(entrar(anonimo, perdido.email, CLAVE_PROPIA), 401, 'invalid-credentials');
  expect((await ok(entrar(anonimo, nuevo, clave))).account).toMatchObject({ id: perdido.id, role: 'ADMIN' });
  await delCorreo(perdido.email, /(Se recuperó el acceso)/);
  await delCorreo(nuevo, /(Se recuperó el acceso)/);
});
