import { expect, test } from '@playwright/test';
import { armarCurso, clientes, crear, miCuenta, ok, rechaza, sinSesion } from '../apoyo/api';

/** `docs/specs/courses-contenidos/`, recorrido de la primera entrega, con el orden. */
const BASE = '/api/v1/courses';

const titulos = (lista: { title: string }[]) => lista.map((x) => x.title);

test('el docente arma y ordena la materia; el alumno ve lo visible, en ese orden', async () => {
  const c = await clientes('docente', 'docente2', 'alumno', 'alumno2', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  await armarCurso(c.docente, c.alumno2);
  await crear(c.docente, `${BASE}/cohorts/${cohorte}/professors`, {
    accountId: (await miCuenta(c.docente2)).id,
    role: 'PROFESSOR_READ_ONLY',
  });
  const lista = `${BASE}/cohorts/${cohorte}/sections`;
  const teoria = await crear(c.docente, lista, { title: 'Teoría' });
  const practica = await crear(c.docente, lista, { title: 'Práctica' });
  const borrador = await crear(c.docente, lista, { title: 'Borrador' });
  const seccion = `${BASE}/sections/${teoria.id}`;
  const enlace = (title: string) =>
    crear(c.docente, `${seccion}/links`, { title, url: `https://ejemplo.test/${title}` });
  const apunte = await enlace('apunte');
  const video = await enlace('video');
  for (const s of [teoria, practica]) {
    await ok(c.docente.put(`${BASE}/sections/${s.id}`, { data: { title: s.title, visible: true, version: 0 } }));
  }
  expect(titulos(await ok(c.alumno.get(lista)))).toEqual(['Teoría', 'Práctica']);
  await rechaza(c.alumno.get(`${BASE}/sections/${borrador.id}`), 404);

  const ordenSecciones = `${lista}/order`;
  const ordenEnlaces = `${seccion}/contents/order`;
  const secciones = [borrador.id, practica.id, teoria.id];
  const enlaces = [video.id, apunte.id];

  // Quien no escribe no ordena.
  for (const quien of [c.alumno, c.alumno2, c.docente2]) {
    await rechaza(quien.put(ordenSecciones, { data: { ids: secciones } }), 403, 'forbidden');
    await rechaza(quien.put(ordenEnlaces, { data: { ids: enlaces } }), 403, 'forbidden');
  }
  await rechaza(c.ajeno_docente.put(ordenSecciones, { data: { ids: secciones } }), 404);
  await rechaza(c.ajeno_docente.put(ordenEnlaces, { data: { ids: enlaces } }), 404);
  await sinSesion(['put', ordenSecciones], ['put', ordenEnlaces]);
  // De menos, repetido o ajeno: 400 y nada cambia.
  for (const ids of [[practica.id, teoria.id], [teoria.id, teoria.id, borrador.id], [...secciones.slice(1), video.id]]) {
    await rechaza(c.docente.put(ordenSecciones, { data: { ids } }), 400, 'validation-error');
  }
  await rechaza(c.docente.put(ordenEnlaces, { data: { ids: [video.id] } }), 400, 'validation-error');
  expect(titulos(await ok(c.docente.get(lista)))).toEqual(['Teoría', 'Práctica', 'Borrador']);

  expect(titulos(await ok(c.docente.put(ordenSecciones, { data: { ids: secciones } })))).toEqual(
    ['Borrador', 'Práctica', 'Teoría']);
  await ok(c.docente.put(ordenEnlaces, { data: { ids: enlaces } }));
  const vistas = await ok(c.alumno.get(lista));
  expect(titulos(vistas)).toEqual(['Práctica', 'Teoría']);
  expect(titulos(vistas[1].contents)).toEqual(['video', 'apunte']);
  // Lo que se movió cambió de versión: quien lo tenía abierto recibe 409.
  await rechaza(c.docente.put(seccion, { data: { title: 'Pisada', visible: true, version: 1 } }), 409, 'conflict');
});

// Pide la app levantada con `AULAQUEST_FILES_DIR`. Se saltea solo si no se configuró ninguna carpeta.
test('el docente sube un archivo y quien cursa lo baja igual, como descarga', async () => {
  const c = await clientes('docente', 'alumno', 'alumno2', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const unidad = await crear(c.docente, `${BASE}/cohorts/${cohorte}/sections`, { title: 'Unidad' });
  await ok(c.docente.put(`${BASE}/sections/${unidad.id}`, { data: { title: 'Unidad', visible: true, version: 0 } }));
  const nombre = 'Guía de "Álgebra" (2º).pdf';
  const bytes = Buffer.from('%PDF-1.7 apunte de prueba');
  const subir = (quien: typeof c.docente, name: string, data: Buffer) =>
    quien.post(`${BASE}/sections/${unidad.id}/files?name=${encodeURIComponent(name)}&title=Apunte`, {
      headers: { 'content-type': 'application/octet-stream' },
      data,
    });
  const respuesta = await subir(c.docente, nombre, bytes);
  // Otro 503 (disco lleno, o la carpeta configurada que no está) es una falla, con el motivo del servidor.
  const motivo: string = respuesta.ok() ? '' : (await respuesta.json()).detail;
  test.skip(
    !process.env.AULAQUEST_FILES_DIR && motivo === 'Los archivos no están disponibles en este servidor.',
    'sin AULAQUEST_FILES_DIR: la app levantada no tiene carpeta de archivos',
  );
  expect(respuesta.status(), `la subida falló: ${motivo}`).toBe(201);
  const subido = await ok(respuesta, 201);
  const archivo = `${BASE}/contents/${subido.id}/file`;

  const bajada = await c.alumno.get(archivo);
  expect(bajada.status()).toBe(200);
  expect((await bajada.body()).equals(bytes)).toBe(true);
  expect(bajada.headers()['content-disposition']).toContain('attachment');
  expect(bajada.headers()['content-disposition']).toContain(`filename*=UTF-8''Gu%C3%ADa%20`);
  expect(bajada.headers()['x-content-type-options']).toBe('nosniff');
  expect(bajada.headers()['content-security-policy']).toBe("sandbox; default-src 'none'");
  expect((await ok(c.docente.get(`${BASE}/cohorts/${cohorte}/storage`))).usedBytes).toBe(bytes.length);

  await rechaza(c.alumno2.get(archivo), 403, 'forbidden');
  await rechaza(c.ajeno_docente.get(archivo), 404);
  await sinSesion(['get', archivo]);
  await rechaza(subir(c.alumno, 'a.pdf', bytes), 403, 'forbidden');
  await rechaza(subir(c.docente, 'apunte.pdf', Buffer.from('<html></html>')), 400, 'file-type-not-allowed');

  expect((await c.docente.delete(`${BASE}/contents/${subido.id}`)).status()).toBe(204);
  await rechaza(c.alumno.get(archivo), 404);
  expect((await ok(c.docente.get(`${BASE}/cohorts/${cohorte}/storage`))).usedBytes).toBe(0);
});

test('con la cohorte archivada no se ordena', async () => {
  const c = await clientes('docente');
  const { cohorte } = await armarCurso(c.docente);
  const lista = `${BASE}/cohorts/${cohorte}/sections`;
  const ids = [(await crear(c.docente, lista, { title: 'A' })).id, (await crear(c.docente, lista, { title: 'B' })).id];
  await ok(c.docente.post(`${BASE}/cohorts/${cohorte}/archive`));

  await rechaza(c.docente.put(`${lista}/order`, { data: { ids: [ids[1], ids[0]] } }), 409, 'conflict');
  await rechaza(c.docente.put(`${BASE}/sections/${ids[0]}/contents/order`, { data: { ids: [] } }), 409, 'conflict');
  expect(titulos(await ok(c.docente.get(lista)))).toEqual(['A', 'B']);
});
