import { expect, test } from '@playwright/test';
import { armarCurso, clientes, crear, miCuenta, ok, rechaza, sinSesion } from '../apoyo/api';

/** `docs/specs/courses-contenidos/spec.md`, primera entrega: secciones y enlaces. */
const BASE = '/api/v1/courses';

const titulos = (lista: { title: string }[]) => lista.map((x) => x.title);

test('secciones y enlaces: quién ve, quién escribe y qué se rechaza', async () => {
  const c = await clientes('docente', 'docente2', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno');
  const curso = await armarCurso(c.docente, c.alumno);
  await armarCurso(c.docente, c.alumno2);
  await crear(c.docente, `${BASE}/cohorts/${curso.cohorte}/professors`, {
    accountId: (await miCuenta(c.docente2)).id,
    role: 'PROFESSOR_READ_ONLY',
  });
  const lista = `${BASE}/cohorts/${curso.cohorte}/sections`;
  const uno = await crear(c.docente, lista, { title: 'Unidad 1' });
  const dos = await crear(c.docente, lista, { title: 'Unidad 2' });
  const seccion = `${BASE}/sections/${uno.id}`;
  const primero = await crear(c.docente, `${seccion}/links`, { title: 'Apunte', url: 'https://ejemplo.test/apunte' });
  await crear(c.docente, `${seccion}/links`, { title: 'Guía', url: 'https://ejemplo.test/guia' });
  const enlace = `${BASE}/contents/${primero.id}`;

  // Nace oculta: el alumno no la ve ni por su dirección; el de solo lectura sí.
  expect(await ok(c.alumno.get(lista))).toEqual([]);
  await rechaza(c.alumno.get(seccion), 404);
  expect(titulos(await ok(c.docente2.get(lista)))).toEqual(['Unidad 1', 'Unidad 2']);

  const mostrar = { title: 'Unidad 1', visible: true, version: 0 };
  await ok(c.docente.put(seccion, { data: mostrar }));
  await ok(c.docente.put(`${BASE}/sections/${dos.id}`, { data: { ...mostrar, title: 'Unidad 2' } }));
  const vistas = await ok(c.alumno.get(lista));
  expect(titulos(vistas)).toEqual(['Unidad 1', 'Unidad 2']);
  expect(titulos(vistas[0].contents)).toEqual(['Apunte', 'Guía']);

  // Versión vieja: 409 y no pisa.
  await rechaza(c.docente.put(seccion, { data: { ...mostrar, title: 'Pisada' } }), 409, 'conflict');
  await ok(c.docente.put(enlace, { data: { title: 'Apunte 2', url: primero.url, version: 0 } }));
  await rechaza(c.docente.put(enlace, { data: { title: 'Pisado', url: primero.url, version: 0 } }), 409, 'conflict');
  for (const url of ['javascript:alert(1)', 'https://ana:clave@ejemplo.test', 'https://ejemplo.test/a b']) {
    await rechaza(c.docente.post(`${seccion}/links`, { data: { title: 'Malo', url } }), 400, 'validation-error');
  }

  // Ni el alumno ni el de solo lectura escriben; el de otra cohorte no ve; el de otra organización no sabe que existe.
  const escrituras = (quien: typeof c.alumno) => [
    quien.post(lista, { data: { title: 'Intrusa' } }),
    quien.put(seccion, { data: { ...mostrar, version: 1 } }),
    quien.delete(seccion),
    quien.post(`${seccion}/links`, { data: { title: 'Intruso', url: primero.url } }),
    quien.put(enlace, { data: { title: 'Intruso', url: primero.url, version: 1 } }),
    quien.delete(enlace),
  ];
  for (const quien of [c.alumno, c.docente2, c.alumno2]) {
    for (const pedido of escrituras(quien)) await rechaza(pedido, 403, 'forbidden');
  }
  await rechaza(c.alumno2.get(lista), 403, 'forbidden');
  await rechaza(c.alumno2.get(seccion), 403, 'forbidden');
  for (const pedido of escrituras(c.ajeno_docente)) await rechaza(pedido, 404);
  await rechaza(c.ajeno_alumno.get(lista), 404);
  await rechaza(c.ajeno_alumno.get(seccion), 404);
  await sinSesion(['get', lista], ['post', lista], ['get', seccion], ['put', seccion], ['delete', seccion],
    ['post', `${seccion}/links`], ['put', enlace], ['delete', enlace]);

  await ok(c.docente.put(seccion, { data: { ...mostrar, visible: false, version: 1 } }));
  expect(titulos(await ok(c.alumno.get(lista)))).toEqual(['Unidad 2']);
  await rechaza(c.alumno.get(seccion), 404);

  await ok(c.docente.delete(enlace), 204);
  await rechaza(c.docente.delete(enlace), 404);
  expect(titulos((await ok(c.docente.get(seccion))).contents)).toEqual(['Guía']);
  await ok(c.docente.delete(seccion), 204);
  await rechaza(c.docente.get(seccion), 404);
  await crear(c.docente, lista, { title: 'Unidad 3' });
  expect(titulos(await ok(c.docente.get(lista)))).toEqual(['Unidad 2', 'Unidad 3']);
});

test('con la cohorte archivada el material se lee y no se cambia', async () => {
  const c = await clientes('docente');
  const { cohorte } = await armarCurso(c.docente);
  const lista = `${BASE}/cohorts/${cohorte}/sections`;
  const seccion = `${BASE}/sections/${(await crear(c.docente, lista, { title: 'Unidad' })).id}`;
  const url = 'https://ejemplo.test/x';
  const enlace = `${BASE}/contents/${(await crear(c.docente, `${seccion}/links`, { title: 'Enlace', url })).id}`;
  await ok(c.docente.post(`${BASE}/cohorts/${cohorte}/archive`));

  expect((await ok(c.docente.get(seccion))).contents).toHaveLength(1);
  for (const pedido of [
    c.docente.post(lista, { data: { title: 'Tarde' } }),
    c.docente.put(seccion, { data: { title: 'Tarde', visible: true, version: 0 } }),
    c.docente.delete(seccion),
    c.docente.post(`${seccion}/links`, { data: { title: 'Tarde', url } }),
    c.docente.put(enlace, { data: { title: 'Tarde', url, version: 0 } }),
    c.docente.delete(enlace),
  ]) {
    await rechaza(pedido, 409, 'conflict');
  }
});
