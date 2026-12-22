import { expect, test } from '@playwright/test';
import { NADIE, armarCurso, armarDesafio, clientes, crear, enDias, inscribir, miCuenta, ok, rechaza, rendir, sinSesion, unico } from '../apoyo/api';

/** `docs/mapa-funcionalidades/{camino,progreso-roadmap}.md` y `docs/specs/roadmap/spec.md`. */
const R = '/api/v1/roadmap';

test('camino: secciones, nodos, reglas sin ciclos y quién lo arma', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'ajeno_docente');
  const { cohorte } = await armarCurso(c.docente, c.alumno);
  const vista = `${R}/cohorts/${cohorte}/roadmap`;
  const secciones = `${vista}/sections`;
  expect((await ok(c.docente.get(vista))).sections).toEqual([]);
  await rechaza(c.docente.post(secciones, { data: { name: 'ab', position: 0 } }), 400);
  const uno = await crear(c.docente, secciones, { name: 'Unidad 1', position: 0 });
  const dos = await crear(c.gestor, secciones, { name: 'Unidad 2', position: 1 });
  const nodos = `${R}/sections/${uno.id}/nodes`;
  const contenido = { type: 'CONTENT', title: 'Apunte', description: 'x', resourceUrl: 'https://ejemplo.test/a', position: 0 };
  await rechaza(c.docente.post(nodos, { data: { ...contenido, resourceUrl: 'javascript:alert(1)' } }), 400);
  const apunte = await crear(c.docente, nodos, contenido);
  const desafio = await armarDesafio(c.docente, cohorte);
  const reto = { type: 'CHALLENGE', challengeId: desafio.id, title: 'Reto', livesPolicy: 'STANDARD', position: 1 };
  const nodo = await crear(c.administrador, nodos, reto);
  await rechaza(c.docente.post(`${R}/sections/${dos.id}/nodes`, { data: reto }), 409, 'challenge-already-in-roadmap');
  const otra = await armarCurso(c.docente);
  const ajeno = await armarDesafio(c.docente, otra.cohorte);
  await rechaza(c.docente.post(nodos, { data: { ...reto, challengeId: ajeno.id, position: 2 } }), 400);
  await rechaza(c.docente.post(nodos, { data: { ...reto, challengeId: NADIE, position: 2 } }), 400);

  // La sección 2 pide la 1; que la 1 pida la 2 cierra un ciclo.
  const pide = (id: string) => ({ op: 'AND', operands: [{ section: id }] });
  await ok(c.docente.put(`${R}/sections/${dos.id}`, { data: { name: 'Unidad 2', position: 1, rule: pide(uno.id) } }));
  await rechaza(c.docente.put(`${R}/sections/${uno.id}`, { data: { name: 'Unidad 1', position: 0, rule: pide(dos.id) } }), 409, 'rule-cycle');
  await rechaza(c.docente.put(`${R}/sections/${uno.id}`, {
    data: { name: 'Unidad 1', position: 0, rule: { op: 'AND', operands: [{ node: apunte.id }] } },
  }), 400);
  await rechaza(c.docente.delete(`${R}/sections/${uno.id}`), 409);
  expect((await ok(c.docente.put(`${R}/nodes/${apunte.id}`, { data: { ...contenido, title: 'Apunte 2', sectionId: dos.id } }))).title)
    .toBe('Apunte 2');

  for (const quien of [c.docente2, c.alumno]) {
    await rechaza(quien.post(secciones, { data: { name: 'Otra', position: 2 } }), 403);
    await rechaza(quien.put(`${R}/sections/${dos.id}`, { data: { name: 'Otra', position: 1 } }), 403);
    await rechaza(quien.delete(`${R}/sections/${dos.id}`), 403);
    await rechaza(quien.post(nodos, { data: contenido }), 403);
    await rechaza(quien.put(`${R}/nodes/${nodo.id}`, { data: reto }), 403);
    await rechaza(quien.delete(`${R}/nodes/${nodo.id}`), 403);
  }
  await rechaza(c.docente2.get(vista), 403);
  await rechaza(c.ajeno_docente.get(vista), 404);
  await rechaza(c.ajeno_docente.post(secciones, { data: { name: 'Otra', position: 2 } }), 404);
  await rechaza(c.ajeno_docente.put(`${R}/sections/${uno.id}`, { data: { name: 'Otra', position: 0 } }), 404);
  await rechaza(c.ajeno_docente.post(nodos, { data: contenido }), 404);
  await rechaza(c.ajeno_docente.delete(`${R}/nodes/${nodo.id}`), 404);

  await ok(c.docente.delete(`${R}/nodes/${apunte.id}`), 204);
  await ok(c.docente.delete(`${R}/sections/${dos.id}`), 204);
  expect((await ok(c.docente.get(vista))).sections).toHaveLength(1);
  await sinSesion(['get', vista], ['post', secciones], ['put', `${R}/sections/${uno.id}`], ['delete', `${R}/sections/${uno.id}`],
    ['post', nodos], ['put', `${R}/nodes/${nodo.id}`], ['delete', `${R}/nodes/${nodo.id}`]);
});

test('progreso: la regla cierra el desafío hasta aprobar el anterior, y suma XP', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'alumno2', 'ajeno_docente', 'ajeno_alumno');
  const curso = await armarCurso(c.docente, c.alumno);
  const { cohorte } = curso;
  const a = await armarDesafio(c.docente, cohorte);
  const b = await armarDesafio(c.docente, cohorte);
  const futuro = await armarDesafio(c.docente, cohorte);
  const seccion = await crear(c.docente, `${R}/cohorts/${cohorte}/roadmap/sections`, { name: 'Unidad 1', position: 0 });
  const nodo = (challengeId: string, position: number, extra: object = {}) =>
    crear(c.docente, `${R}/sections/${seccion.id}/nodes`, { type: 'CHALLENGE', challengeId, title: unico('Nodo'), position, ...extra });
  const na = await nodo(a.id, 0);
  await nodo(b.id, 1, { rule: { op: 'AND', operands: [{ node: na.id }] } });
  await nodo(futuro.id, 2, { availableFrom: enDias(30) });

  const abrir = (d: string) => c.alumno.post(`/api/v1/challenges/challenges/${d}/attempts`);
  expect((await rechaza(abrir(b.id), 409, 'challenge-locked')).reason).toBe('RULE_NOT_MET');
  expect((await rechaza(abrir(futuro.id), 409, 'challenge-locked')).reason).toBe('NOT_YET_OPEN');
  const mio = `${R}/cohorts/${cohorte}/roadmap/me`;
  const estados = (v: any) => v.sections[0].nodes.map((n: any) => n.state ?? n.status);
  const antes = await ok(c.alumno.get(mio));
  expect(estados(antes)).toEqual(['AVAILABLE', 'LOCKED', 'NOT_YET_OPEN']);
  expect(antes.xp.total).toBe(0);
  await rendir(c.alumno, a.id, true);
  const despues = await ok(c.alumno.get(mio));
  expect(estados(despues)).toEqual(['PASSED', 'AVAILABLE', 'NOT_YET_OPEN']);
  expect(despues.xp.challenges).toBeGreaterThan(0);
  expect((await abrir(b.id)).status()).toBe(201);

  const alumno = await miCuenta(c.alumno);
  const delAlumno = `${R}/cohorts/${cohorte}/roadmap/students/${alumno.id}`;
  expect((await ok(c.docente.get(delAlumno))).xp.total).toBe(despues.xp.total);
  await ok(c.administrador.get(delAlumno));
  for (const quien of [c.gestor, c.docente2, c.alumno2]) {
    await rechaza(quien.get(delAlumno), 403);
  }
  await rechaza(c.alumno2.get(mio), 403);
  await rechaza(c.ajeno_docente.get(delAlumno), 404);
  await rechaza(c.ajeno_alumno.get(mio), 404);
  // Alumno de otra cohorte y uno retirado.
  await armarCurso(c.docente, c.alumno2);
  await rechaza(c.alumno2.get(mio), 403);
  await ok(c.docente.post(`/api/v1/courses/enrollments/${curso.inscripciones[0]}/withdraw`, { data: { reason: 'x' } }));
  await rechaza(c.alumno.get(mio), 403);
  await inscribir(c.docente, c.alumno, curso.codigo);
  await ok(c.alumno.get(mio));
  await sinSesion(['get', mio], ['get', delAlumno]);
});
