import { expect, test, type APIRequestContext } from '@playwright/test';
import { NADIE, armarCurso, clientes, ok, rechaza, sinSesion, sql, unico } from '../apoyo/api';

/** `docs/mapa-funcionalidades/padron.md`: la lista de una cohorte, de punta a punta. Los correos son inventados. */
const BASE = '/api/v1/courses/cohorts';
const ENCABEZADO = 'email,first_names,last_names,student_number\n';

test('lista: importar, ver, agregar, borrar y los rechazos', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'alumno', 'ajeno_docente', 'ajeno_administrador');
  const curso = await armarCurso(c.docente);
  const ruta = `${BASE}/${curso.cohorte}/roster`;
  const marca = unico('p').replace(' ', '');
  const correo = (nombre: string) => `${nombre}.${marca}@example.com`;
  const importar = (quien: APIRequestContext, archivo: string, ensayo = false, tipo = 'text/csv') =>
    quien.post(`${ruta}/import?dryRun=${ensayo}`, { data: Buffer.from(archivo), headers: { 'Content-Type': tipo } });
  const ver = async (consulta = '') => ok(c.docente.get(`${ruta}${consulta}`));

  const archivo = ENCABEZADO
    + `${correo('ana')},Ana,Zárate,${marca}-1\n`
    + `${correo('beto').toUpperCase()},Beto,Acosta,\n`
    + `sinarroba,Mal,Correo,\n`
    + `${correo('ana')},Otra,Vez,\n`
    + `${correo('carla')},=CMD(),Paz,\n`;
  const ensayo = await ok(importar(c.docente, archivo, true));
  expect(ensayo).toMatchObject({ rows: 5, added: 2, duplicated: 1, rejected: 2 });
  expect(ensayo.errors).toEqual([
    { row: 4, field: 'email', code: 'invalid_email' },
    { row: 5, field: 'email', code: 'DUPLICATE' },
    { row: 6, field: 'first_names', code: 'FORMULA' },
  ]);
  expect((await ver()).items).toHaveLength(0);

  expect(await ok(importar(c.docente, archivo))).toEqual(ensayo);
  expect((await ok(importar(c.docente, archivo))).added).toBe(0);
  const lista = await ver();
  // Por apellido.
  expect(lista.items.map((fila: any) => fila.email)).toEqual([correo('beto'), correo('ana')]);
  expect(lista.items[1]).toMatchObject({ firstNames: 'Ana', studentNumber: `${marca}-1`, status: 'NOT_INVITED' });
  expect((await ver('?page=1&size=1')).items.map((fila: any) => fila.email)).toEqual([correo('ana')]);
  expect((await ver('?status=ENROLLED')).items).toHaveLength(0);

  // De a uno.
  const nueva = { email: correo('dario').toUpperCase(), firstNames: ' Darío ', lastNames: 'Paz' };
  const dario = await ok(c.docente.post(ruta, { data: nueva }), 201);
  expect(dario).toMatchObject({ email: correo('dario'), firstNames: 'Darío', status: 'NOT_INVITED' });
  await rechaza(c.docente.post(ruta, { data: nueva }), 409);
  await rechaza(c.docente.post(ruta, {
    data: { email: correo('elsa'), firstNames: 'Elsa', lastNames: 'Paz', studentNumber: `${marca}-1` },
  }), 409);
  const mala = await rechaza(c.docente.post(ruta, { data: { email: 'sinarroba', firstNames: '', lastNames: 'Paz' } }),
    400, 'validation-error');
  expect(mala.errors.map((error: any) => error.field)).toContain('first_names');
  await ok(c.docente.delete(`${ruta}/${dario.id}`), 204);
  await rechaza(c.docente.delete(`${ruta}/${dario.id}`), 404);
  await rechaza(c.docente.delete(`${ruta}/${NADIE}`), 404);
  expect((await ver()).items).toHaveLength(2);
  // Una fila usada no se borra. La inscripción todavía no la marca, así que se prepara por SQL.
  const usada = lista.items[0].id;
  sql(`update courses_roster_entry set status = 'ENROLLED' where id = '${usada}'`);
  await rechaza(c.docente.delete(`${ruta}/${usada}`), 409);
  expect((await ver('?status=ENROLLED')).items.map((fila: any) => fila.id)).toEqual([usada]);

  // El archivo que no se toma.
  await rechaza(importar(c.docente, 'email,first_names\n'), 400);
  await rechaza(importar(c.docente, ENCABEZADO), 400);
  await rechaza(importar(c.docente, ENCABEZADO + ' '.repeat(256 * 1024)), 413);
  await rechaza(importar(c.docente, archivo, false, 'application/x-www-form-urlencoded'), 415);

  // Quién puede.
  for (const quien of [c.alumno, c.docente2, c.gestor]) {
    await rechaza(importar(quien, archivo), 403);
    await rechaza(quien.post(ruta, { data: nueva }), 403);
    await rechaza(quien.delete(`${ruta}/${usada}`), 403);
  }
  await rechaza(c.alumno.get(ruta), 403);
  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(importar(c.ajeno_docente, archivo), 404);
  await rechaza(c.ajeno_administrador.delete(`${ruta}/${usada}`), 404);
  await sinSesion(['get', ruta], ['post', ruta], ['post', `${ruta}/import`], ['delete', `${ruta}/${usada}`]);

  // Archivada: se ve y no cambia.
  await ok(c.docente.post(`${BASE}/${curso.cohorte}/archive`));
  await rechaza(importar(c.docente, archivo), 409);
  await rechaza(c.docente.post(ruta, { data: nueva }), 409);
  await rechaza(c.docente.delete(`${ruta}/${usada}`), 409);
  expect((await ver()).items).toHaveLength(2);
});
