import { expect, test } from '@playwright/test';
import { NADIE, armarCurso, clientes, crear, enDias, inscribir, miCuenta, ok, rechaza, sinSesion, unico } from '../apoyo/api';

/** `docs/mapa-funcionalidades/{materias,cohortes,inscripcion}.md` y `docs/specs/courses/spec.md`. */
const BASE = '/api/v1/courses';

test('materia: alta, nombre repetido, edición, baja y quién puede', async () => {
  const c = await clientes('docente', 'alumno', 'gestor', 'administrador', 'ajeno_docente');
  const nombre = unico('Inglés');
  const materia = await crear(c.docente, `${BASE}/course-bases`, { name: nombre });
  expect(materia.active).toBe(true);
  // Mismo nombre sin tildes, mayúsculas, espacios ni guiones.
  await rechaza(c.gestor.post(`${BASE}/course-bases`, { data: { name: nombre.toUpperCase().replace('É', 'E').replace(' ', '_') } }),
    409, 'name-taken');

  const ruta = `${BASE}/course-bases/${materia.id}`;
  expect((await ok(c.administrador.put(ruta, { data: { name: nombre, shortDescription: 'Editada' } }))).shortDescription).toBe('Editada');
  expect((await ok(c.gestor.get(ruta))).name).toBe(nombre);
  await ok(c.docente.get(`${BASE}/course-bases?active=true`));
  expect((await ok(c.docente.post(`${ruta}/deactivate`))).active).toBe(false);
  // Desactivada: no admite cohortes.
  await rechaza(c.docente.post(`${BASE}/cohorts`, {
    data: { courseBaseId: materia.id, startDate: enDias(2).slice(0, 10), endDate: enDias(60).slice(0, 10) },
  }), 404);
  expect((await ok(c.docente.post(`${ruta}/activate`))).active).toBe(true);

  await rechaza(c.alumno.get(`${BASE}/course-bases`), 403);
  await rechaza(c.alumno.post(`${BASE}/course-bases`, { data: { name: unico() } }), 403);
  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(c.ajeno_docente.put(ruta, { data: { name: unico() } }), 404);
  await rechaza(c.ajeno_docente.post(`${ruta}/deactivate`), 404);
  await sinSesion(['get', `${BASE}/course-bases`], ['post', `${BASE}/course-bases`], ['get', ruta], ['put', ruta],
    ['post', `${ruta}/activate`], ['post', `${ruta}/deactivate`]);
});

test('cohorte: borrador, activación, código propio, docentes, baja y quién puede', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'administrador', 'alumno', 'ajeno_docente', 'ajeno_alumno');
  const materia = await crear(c.docente, `${BASE}/course-bases`, { name: unico('Materia') });
  const fechas = { startDate: enDias(2).slice(0, 10), endDate: enDias(120).slice(0, 10) };
  await rechaza(c.docente.post(`${BASE}/cohorts`, {
    data: { courseBaseId: materia.id, startDate: enDias(-3).slice(0, 10), endDate: fechas.endDate },
  }), 400);
  const creada = await crear(c.docente, `${BASE}/cohorts`, { courseBaseId: materia.id, ...fechas });
  expect(creada.status).toBe('DRAFT');
  expect(creada.invitationCode).toBeFalsy();
  // Un desafiliado a la materia no puede desactivarla mientras haya cohortes.
  await rechaza(c.docente.post(`${BASE}/course-bases/${materia.id}/deactivate`), 409);
  const ruta = `${BASE}/cohorts/${creada.id}`;

  // Otro docente, sin papel: ni la ve ni la toca. El gestor la activa pero no la edita.
  await rechaza(c.docente2.get(ruta), 403);
  await rechaza(c.docente2.post(`${ruta}/activate`), 403);
  await rechaza(c.docente2.patch(ruta, { data: { displayName: unico() } }), 403);
  await rechaza(c.gestor.patch(ruta, { data: {} }), 403);
  const activa = await ok(c.gestor.post(`${ruta}/activate`));
  expect(activa.status).toBe('ACTIVE');
  await rechaza(c.docente.post(`${ruta}/activate`), 409);

  const nombre = unico('Comisión');
  expect((await ok(c.docente.patch(ruta, { data: { displayName: nombre } }))).displayName).toBe(nombre);
  const nuevo = await ok(c.docente.post(`${ruta}/invitation-code`));
  expect(nuevo.invitationCode).toMatch(/^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{10}$/);
  const propio = unico('cod').replace(' ', '-');
  expect((await ok(c.docente.put(`${ruta}/invitation-code`, { data: { code: propio } }))).invitationCode).toBe(propio.toUpperCase());
  await rechaza(c.docente.put(`${ruta}/invitation-code`, { data: { code: 'ñandú' } }), 400);
  await rechaza(c.gestor.put(`${ruta}/invitation-code`, { data: { code: 'OTRO' } }), 403);
  const hermana = await armarCurso(c.docente);
  await rechaza(c.docente.put(`${BASE}/cohorts/${hermana.cohorte}/invitation-code`, { data: { code: propio } }), 409);

  // Docentes.
  const yo = await miCuenta(c.docente);
  const otro = await miCuenta(c.docente2);
  const ajeno = await miCuenta(c.ajeno_docente);
  await rechaza(c.docente.post(`${ruta}/professors`, { data: { accountId: ajeno.id, role: 'PROFESSOR' } }), 400);
  await rechaza(c.docente.delete(`${ruta}/professors/${yo.id}`), 409);
  const sumado = await c.docente.post(`${ruta}/professors`, { data: { accountId: otro.id, role: 'PROFESSOR_READ_ONLY' } });
  expect([200, 201], await sumado.text()).toContain(sumado.status());
  expect(JSON.stringify(await ok(c.docente.get(`${ruta}/professors`)))).toContain(otro.id);
  // Solo lectura: ve, no edita.
  await ok(c.docente2.get(ruta));
  await rechaza(c.docente2.patch(ruta, { data: { displayName: unico() } }), 403);
  await ok(c.docente.patch(`${ruta}/professors/${otro.id}`, { data: { role: 'PROFESSOR' } }));
  const quitado = await c.docente.delete(`${ruta}/professors/${otro.id}`);
  expect([200, 204], await quitado.text()).toContain(quitado.status());
  await rechaza(c.docente2.get(ruta), 403);

  // Listado: cada uno ve lo suyo.
  const de = async (quien: keyof typeof c) =>
    (await ok(c[quien].get(`${BASE}/cohorts?courseBaseId=${materia.id}&size=100`))).items.map((i: any) => i.id);
  expect(await de('docente')).toContain(creada.id);
  expect(await de('administrador')).toContain(creada.id);
  expect(await de('docente2')).toEqual([]);

  // Otra organización: ni la ve, ni inscribe a nadie con su código.
  await rechaza(c.ajeno_docente.get(ruta), 404);
  await rechaza(c.ajeno_docente.patch(ruta, { data: {} }), 404);
  await rechaza(c.ajeno_docente.post(`${ruta}/archive`), 404);
  await rechaza(c.ajeno_docente.get(`${ruta}/professors`), 404);
  await rechaza(c.ajeno_alumno.post(`${BASE}/enrollments`, { data: { invitationCode: propio, studentNumber: '1' } }), 404);
  await rechaza(c.alumno.get(ruta), 403);
  await rechaza(c.alumno.post(`${BASE}/cohorts`, { data: { courseBaseId: materia.id, ...fechas } }), 403);

  // Baja lógica.
  const baja = await c.docente.delete(ruta);
  expect([200, 204], await baja.text()).toContain(baja.status());
  await rechaza(c.docente.get(ruta), 404);
  const docentes = `${ruta}/professors`;
  await sinSesion(['get', `${BASE}/cohorts`], ['post', `${BASE}/cohorts`], ['get', ruta], ['patch', ruta], ['delete', ruta],
    ['post', `${ruta}/activate`], ['post', `${ruta}/archive`], ['post', `${ruta}/invitation-code`],
    ['put', `${ruta}/invitation-code`], ['get', docentes], ['post', docentes], ['patch', `${docentes}/${otro.id}`],
    ['delete', `${docentes}/${otro.id}`]);
});

test('inscripción: pendiente, aprobación, rechazo, retiro, condición final y archivo', async () => {
  const c = await clientes('docente', 'docente2', 'gestor', 'alumno', 'alumno2', 'ajeno_docente');
  const curso = await armarCurso(c.docente);
  const ruta = `${BASE}/cohorts/${curso.cohorte}`;
  const pedir = (quien: 'alumno' | 'alumno2', legajo: string, codigo = curso.codigo) =>
    c[quien].post(`${BASE}/enrollments`, { data: { invitationCode: codigo, studentNumber: legajo } });

  await rechaza(pedir('alumno', 'A-1', 'NOEXISTE99'), 404);
  const primera = await ok(pedir('alumno', 'A-1'), 201);
  expect(primera.status).toBe('PENDING');
  await rechaza(pedir('alumno', 'A-9'), 409);
  await rechaza(pedir('alumno2', 'A-1'), 409);
  const segunda = await ok(pedir('alumno2', 'A-2'), 201);
  const propias = await ok(c.alumno.get(`${BASE}/enrollments/me`));
  expect(JSON.stringify(propias)).toContain(primera.id);

  // Pendiente: todavía no es alumno.
  await rechaza(c.alumno.get(ruta), 403);
  await rechaza(c.alumno.get(`${ruta}/enrollments`), 403);
  await rechaza(c.alumno.post(`${BASE}/enrollments/${primera.id}/approve`, { data: { reason: 'yo' } }), 403);
  await rechaza(c.docente2.post(`${BASE}/enrollments/${primera.id}/approve`, { data: { reason: 'x' } }), 403);
  await rechaza(c.gestor.get(`${ruta}/enrollments`), 403);
  await rechaza(c.ajeno_docente.post(`${BASE}/enrollments/${primera.id}/approve`, { data: { reason: 'x' } }), 404);
  await rechaza(c.ajeno_docente.get(`${ruta}/enrollments`), 404);
  await rechaza(c.docente.post(`${ruta}/archive`), 409, 'cohort-archive-blocked');

  await rechaza(c.docente.post(`${BASE}/enrollments/${primera.id}/approve`, { data: {} }), 400);
  const aprobada = await ok(c.docente.post(`${BASE}/enrollments/${primera.id}/approve`, { data: { reason: 'Legajo' } }));
  expect(aprobada.status).toBe('VALIDATED');
  await rechaza(c.docente.post(`${BASE}/enrollments/${primera.id}/approve`, { data: { reason: 'Legajo' } }), 409);
  expect((await ok(c.alumno.get(ruta))).myRole).toBe('STUDENT');
  await ok(c.docente.post(`${BASE}/enrollments/${segunda.id}/reject`, { data: { reason: 'No es' } }));
  // Rechazado no se vuelve a inscribir.
  await rechaza(pedir('alumno2', 'A-3'), 409);
  expect((await ok(c.docente.get(`${ruta}/enrollments?status=VALIDATED`))).items).toHaveLength(1);

  await rechaza(c.docente.post(`${ruta}/archive`), 409, 'cohort-archive-blocked');
  const condicion = { items: [{ enrollmentId: primera.id, status: 'PROMOTED' }] };
  await rechaza(c.docente2.put(`${ruta}/final-statuses`, { data: condicion }), 403);
  await rechaza(c.alumno.put(`${ruta}/final-statuses`, { data: condicion }), 403);
  await rechaza(c.docente.put(`${ruta}/final-statuses`, { data: { items: [{ enrollmentId: segunda.id, status: 'REGULAR' }] } }), 409);
  await ok(c.docente.put(`${ruta}/final-statuses`, { data: condicion }));
  const archivada = await ok(c.docente.post(`${ruta}/archive`));
  expect(archivada.status).toBe('ARCHIVED');
  expect(archivada.invitationCode).toBeFalsy();
  // El código viejo ya no sirve (`cohortes.md`, "Qué prueba que funciona").
  await rechaza(pedir('alumno2', 'A-4'), 409, 'cohort-not-open');
  await rechaza(c.docente.put(`${ruta}/final-statuses`, { data: condicion }), 409);

  // Retiro, en otra cohorte: después sí puede volver a inscribirse.
  const otro = await armarCurso(c.docente, c.alumno2);
  const retirada = await ok(c.docente.post(`${BASE}/enrollments/${otro.inscripciones[0]}/withdraw`, { data: { reason: 'Baja' } }));
  expect(retirada.active).toBe(false);
  await rechaza(c.alumno2.get(`${BASE}/cohorts/${otro.cohorte}`), 403);
  await inscribir(c.docente, c.alumno2, otro.codigo);
  await rechaza(c.docente.post(`${BASE}/enrollments/${NADIE}/withdraw`, { data: { reason: 'x' } }), 404);
  await sinSesion(['post', `${BASE}/enrollments`], ['get', `${BASE}/enrollments/me`], ['get', `${ruta}/enrollments`], ['put', `${ruta}/final-statuses`],
    ['post', `${BASE}/enrollments/${primera.id}/approve`], ['post', `${BASE}/enrollments/${primera.id}/reject`],
    ['post', `${BASE}/enrollments/${primera.id}/withdraw`]);
});
