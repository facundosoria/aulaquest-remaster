import { expect, test } from '@playwright/test';
import { clientes, ok, rechaza, sinSesion } from '../apoyo/api';

/**
 * `docs/mapa-funcionalidades/{parametros,ajustes}.md` y `docs/specs/administration/spec.md`. Cambia cosas de
 * `demo2`, para no moverle el juego a las pruebas de `demo` que corren al mismo tiempo.
 */
const A = '/api/v1/administration';

test('parámetros: cambiar, historial, volver a fábrica, validar y quién puede', async () => {
  const c = await clientes('ajeno_administrador', 'ajeno_docente', 'ajeno_gestor', 'ajeno_alumno', 'administrador');
  const admin = c.ajeno_administrador;
  const ruta = `${A}/parameters/PAR-13`;
  // Por si una corrida anterior quedó a medias: sin valor propio da 409 y no importa.
  await admin.delete(ruta);
  const catalogo = await ok(admin.get(`${A}/parameters`));
  expect(catalogo).toHaveLength(24);
  expect((await ok(admin.get(`${A}/parameters?kind=COURSE`))).length).toBeLessThan(24);
  expect((await ok(admin.get(`${A}/parameters/course-defaults`))).length).toBeGreaterThan(0);
  const fabrica = await ok(admin.get(ruta));

  const cambiado = await ok(admin.put(ruta, { data: { value: 5, reason: 'e2e' } }));
  expect(cambiado).toMatchObject({ value: 5, version: fabrica.version + 1 });
  // La otra organización sigue con el suyo.
  expect((await ok(c.administrador.get(ruta))).value).toBe(fabrica.value);
  const historial = (await ok(admin.get(`${ruta}/history?size=1`))).items;
  expect(historial[0]).toMatchObject({ value: 5, previousValue: fabrica.value, reason: 'e2e', version: cambiado.version });
  await rechaza(admin.put(ruta, { data: { value: '5' } }), 400);
  expect((await ok(admin.post(`${ruta}/validate`, { data: { value: 'cinco' } }))).valid).toBe(false);
  expect((await ok(admin.post(`${ruta}/validate`, { data: { value: 4 } }))).valid).toBe(true);
  expect((await ok(admin.delete(ruta))).value).toBe(fabrica.value);
  await rechaza(admin.delete(ruta), 409);
  await rechaza(admin.put(`${A}/parameters/PAR-24`, { data: { value: 1 } }), 403);
  await rechaza(admin.delete(`${A}/parameters/PAR-24`), 403);
  await rechaza(admin.get(`${A}/parameters/PAR-21`), 404);

  await ok(c.ajeno_docente.get(`${A}/parameters`));
  await ok(c.ajeno_docente.get(ruta));
  await rechaza(c.ajeno_docente.put(ruta, { data: { value: 4 } }), 403);
  await rechaza(c.ajeno_docente.delete(ruta), 403);
  await rechaza(c.ajeno_docente.get(`${ruta}/history`), 403);
  for (const quien of [c.ajeno_gestor, c.ajeno_alumno]) {
    await rechaza(quien.get(`${A}/parameters`), 403);
    await rechaza(quien.get(ruta), 403);
    await rechaza(quien.put(ruta, { data: { value: 4 } }), 403);
  }
  await sinSesion(['get', `${A}/parameters`], ['get', ruta], ['put', ruta], ['delete', ruta], ['get', `${ruta}/history`],
    ['post', `${ruta}/validate`], ['get', `${A}/parameters/course-defaults`]);
});

test('ajustes: todos leen, solo el administrador cambia', async () => {
  const c = await clientes('ajeno_administrador', 'ajeno_docente', 'ajeno_gestor', 'ajeno_alumno', 'alumno');
  const ajustes = `${A}/settings`;
  const leidos = await ok(c.ajeno_alumno.get(ajustes));
  expect(leidos.map((s: any) => s.key)).toEqual(['SYS-01', 'SYS-02', 'SYS-03', 'SYS-04', 'SYS-05', 'SYS-07', 'SYS-08', 'SYS-09']);
  const antes = (await ok(c.alumno.get(ajustes))).find((s: any) => s.key === 'SYS-03');
  const ruta = `${ajustes}/SYS-03`;
  expect((await ok(c.ajeno_administrador.put(ruta, { data: { value: 'yyyy-MM-dd' } }))).value).toBe('yyyy-MM-dd');
  await rechaza(c.ajeno_administrador.put(ruta, { data: { value: 'HH:mm' } }), 400);
  expect((await ok(c.alumno.get(ajustes))).find((s: any) => s.key === 'SYS-03').value).toBe(antes.value);
  const svg = 'data:image/svg+xml;base64,' + Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"><script>1</script></svg>').toString('base64');
  await rechaza(c.ajeno_administrador.put(`${ajustes}/SYS-07`, { data: { value: svg } }), 400);
  await rechaza(c.ajeno_administrador.put(`${ajustes}/SYS-07`, { data: { value: 'data:image/png;base64,aG9sYQ==' } }), 400);
  await ok(c.ajeno_administrador.put(`${ajustes}/SYS-07`, { data: { value: null } }));
  for (const quien of [c.ajeno_docente, c.ajeno_gestor, c.ajeno_alumno]) {
    await rechaza(quien.put(ruta, { data: { value: 'yyyy-MM-dd' } }), 403);
  }
  await sinSesion(['get', ajustes], ['put', ruta]);
});
