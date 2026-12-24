import { expect, test, type APIRequestContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { NADIE, cliente, clientes, crear, enDias, miCuenta, ok, rechaza, unico, type Json } from '../apoyo/api';
import { delCorreo } from '../apoyo/correo';
import { OTRA_ORGANIZACION } from '../roles';

/**
 * Una cursada entera, con los mismos datos de principio a fin y solo por la API.
 *
 * La cursada corre en `demo2` y el "de afuera" es `demo`: publicar términos legales no se puede deshacer y las otras
 * pruebas activan cuentas nuevas en `demo` sin decir qué versión aceptan. En `demo2` ninguna activa cuentas; las
 * cuentas fijas de `demo2` quedan dentro del plazo de 7 días (en una base que se reuse más de 7 días, vencería).
 *
 * Necesita la app con `AULAQUEST_FILES_DIR` puesta y ese disco con más del 10 % libre: si no, subir un archivo es 503.
 * En ese caso la prueba queda en rojo por la subida y sigue con lo demás, sin los pasos del archivo.
 */
const ORG = OTRA_ORGANIZACION;
const COURSES = '/api/v1/courses';
const CH = '/api/v1/challenges';
const TH = '/api/v1/theoretical';
const RM = '/api/v1/roadmap';
const ECO = '/api/v1/economy';
const MKT = '/api/v1/market';
const COM = '/api/v1/community';
const CHAT = '/api/v1/chat';
const REP = '/api/v1/reporting';
const CLAVE = 'una clave elegida bien larga';
const ENLACE = new RegExp(`/o/${ORG}/activate\\?token=([\\w-]{40,})`);

test('una cursada entera, de la materia al archivo', async () => {
  test.setTimeout(240_000);
  const d2 = await clientes('ajeno_administrador', 'ajeno_gestor', 'ajeno_docente');
  const admin = d2.ajeno_administrador;
  const gestor = d2.ajeno_gestor;
  const docente = d2.ajeno_docente;
  const fuera = await clientes('administrador', 'docente', 'alumno');

  const corrida = unico('c').split(' ')[1];
  const ids: string[] = [];
  const rutasPropias: string[] = [];

  /** Quien es de otra organización no ve nada: ni por dirección ni en sus listas. */
  const nadaDesdeAfuera = async () => {
    for (const [nombre, quien] of Object.entries(fuera)) {
      for (const ruta of rutasPropias) {
        const estado = (await quien.get(ruta)).status();
        if (estado === 403) {
          // Solo vale si es por falta de permiso: con un id que no existe tiene que contestar lo mismo.
          const sinNada = ruta.replace(/[0-9a-f]{8}-[0-9a-f-]{27}/g, NADIE);
          expect.soft((await quien.get(sinNada)).status(), `${nombre} ${ruta}: 403 que delata que existe`).toBe(403);
        } else {
          expect.soft(estado, `${nombre} de afuera en ${ruta}`).toBe(404);
        }
      }
      for (const lista of [`${COURSES}/cohorts?size=100`, `${COURSES}/course-bases?size=100`, `${CHAT}/rooms?size=100`,
        '/api/v1/notifications?size=100', `${REP}/alerts?size=100`, '/api/v1/accounts?size=100']) {
        const texto = await (await quien.get(lista)).text();
        for (const id of ids) expect.soft(texto, `${nombre} de afuera ve ${id} en ${lista}`).not.toContain(id);
      }
    }
  };

  // ---------------------------------------------------------------------------------------------------------------
  const { materia, cohorte, codigo } = await test.step('1. el gestor crea materia y cohorte y la activa', async () => {
    const materia = await crear(gestor, `${COURSES}/course-bases`, { name: `Materia cursada ${corrida}` });
    const cohorte = await crear(gestor, `${COURSES}/cohorts`, {
      courseBaseId: materia.id, startDate: enDias(2).slice(0, 10), endDate: enDias(120).slice(0, 10),
    });
    await crear(gestor, `${COURSES}/cohorts/${cohorte.id}/professors`, {
      accountId: (await miCuenta(docente)).id, role: 'PROFESSOR',
    });
    const activada = await ok(gestor.post(`${COURSES}/cohorts/${cohorte.id}/activate`));
    expect(activada).toMatchObject({ status: 'ACTIVE' });
    ids.push(materia.id, cohorte.id);
    rutasPropias.push(`${COURSES}/course-bases/${materia.id}`, `${COURSES}/cohorts/${cohorte.id}`);
    await nadaDesdeAfuera();
    return { materia: materia.id as string, cohorte: cohorte.id as string, codigo: activada.invitationCode as string };
  });
  expect(materia).toBeTruthy();

  const cursada = `${COURSES}/cohorts/${cohorte}`;
  const planilla = `${CH}/cohorts/${cohorte}/grades`;
  const camino = `${RM}/cohorts/${cohorte}/roadmap`;
  const panel = `${REP}/cohorts/${cohorte}/panel`;

  // Con bytes que no son texto: si la bajada los toca, se nota.
  const bytes = Buffer.concat([
    Buffer.from(`%PDF-1.4\n% ${corrida}\n`), Buffer.from(Array.from({ length: 4096 }, (_, i) => i % 256)),
    Buffer.from('\n%%EOF\n'),
  ]);

  const armado = await test.step('2. el docente arma material, desafíos y camino', async () => {
    const seccion = await crear(docente, `${cursada}/sections`, { title: 'Unidad 1' });
    const enlace = await crear(docente, `${COURSES}/sections/${seccion.id}/links`, { title: 'Apunte', url: 'https://ejemplo.test/apunte' });
    const subida = await docente.post(`${COURSES}/sections/${seccion.id}/files`, {
      params: { name: 'guia.pdf', title: 'Guía' }, data: bytes, headers: { 'Content-Type': 'application/octet-stream' },
    });
    expect.soft(subida.status(), `subir el archivo: ${await subida.text()}`).toBe(201);
    const archivo = subida.status() === 201 ? await subida.json() : undefined;
    if (archivo) expect(archivo).toMatchObject({ mediaType: 'application/pdf', size: bytes.length, fileName: 'guia.pdf' });
    await ok(docente.put(`${COURSES}/sections/${seccion.id}`, {
      data: { title: 'Unidad 1', visible: true, version: (await ok(docente.get(`${COURSES}/sections/${seccion.id}`))).version },
    }));

    const banco = `${TH}/cohorts/${cohorte}/questions`;
    const verdadero = (texto: string) => crear(docente, banco, {
      type: 'TRUE_FALSE', statement: `${texto} ${corrida}`, payload: {}, answerKey: { value: true },
    });
    const abierta = await crear(docente, banco, {
      type: 'OPEN_ANSWER', statement: `Explicalo ${corrida}`, payload: { instructions: 'Con tus palabras' },
      answerKey: { rubric: 'que nombre la causa' },
    });
    const desafio = async (titulo: string, extra: object, preguntas: [string, number][], publicar = true) => {
      const creado = await crear(docente, `${CH}/cohorts/${cohorte}/challenges`, {
        kind: 'THEORETICAL', title: `${titulo} ${corrida}`, difficulty: 'MEDIUM', ...extra,
      });
      await ok(docente.put(`${TH}/challenges/${creado.id}/composition`, {
        data: { shuffleQuestions: false, pools: [], entries: preguntas.map(([questionId, points]) => ({ questionId, points })) },
      }));
      if (publicar) await ok(docente.post(`${CH}/challenges/${creado.id}/publish`));
      return creado.id as string;
    };
    const a = await desafio('A', { mandatory: true, approvalThreshold: 60, retries: 0, coins: 400, xp: 200 },
      [[(await verdadero('Primera')).id, 100]]);
    const b = await desafio('B', { mandatory: true, approvalThreshold: 70, coins: 200, xp: 100 },
      [[(await verdadero('Segunda')).id, 50], [abierta.id, 50]]);
    // La de recuperación queda en borrador: se publica con los alumnos adentro, para ver su aviso.
    const r = await desafio('R', { mandatory: false, approvalThreshold: 60 },
      [[(await verdadero('Recuperar')).id, 100]], false);

    const unidad = await crear(docente, `${camino}/sections`, { name: 'Unidad 1', position: 0 });
    const nodos = `${RM}/sections/${unidad.id}/nodes`;
    const na = await crear(docente, nodos, { type: 'CHALLENGE', challengeId: a, title: 'Nodo A', position: 0 });
    await crear(docente, nodos, {
      type: 'CHALLENGE', challengeId: b, title: 'Nodo B', position: 1, rule: { op: 'AND', operands: [{ node: na.id }] },
    });
    ids.push(seccion.id, enlace.id, a, b, r);
    if (archivo) rutasPropias.push(`${COURSES}/contents/${archivo.id}/file`);
    rutasPropias.push(`${COURSES}/sections/${seccion.id}`,
      `${cursada}/sections`, `${CH}/challenges/${a}`, camino, planilla, panel);
    await nadaDesdeAfuera();
    return { seccion: seccion.id as string, enlace: enlace.id as string, archivo: archivo?.id as string | undefined, a, b, r, nodos };
  });
  const { a, b, r, archivo, enlace, seccion, nodos } = armado;

  // ---------------------------------------------------------------------------------------------------------------
  // Los términos van antes de que los alumnos activen: es el único freno que se puede provocar sin esperar 7 días.
  const version = await test.step('4a. el administrador publica los términos', async () => {
    const previo = await admin.get('/api/v1/terms/draft');
    const borrador = previo.status() === 200 ? await previo.json() : {};
    const guardado = await ok(admin.put('/api/v1/terms/draft', {
      data: { id: borrador.id, revision: borrador.revision, content: `Texto de prueba ${corrida}`, summary: 'Prueba' },
    }));
    const publicado = await ok(admin.post('/api/v1/terms/versions', {
      data: { draftId: guardado.id, draftRevision: guardado.revision, graceDays: 7, accept: true },
    }), 201);
    // Quien ya tenía cuenta lo tiene pendiente, sin freno todavía.
    expect((await ok(docente.get('/api/v1/auth/me'))).terms).toMatchObject({ version: publicado.version, blocking: false });
    await ok(docente.post('/api/v1/auth/terms/acceptances', { data: { version: publicado.version } }), 204);
    expect((await ok(docente.get('/api/v1/auth/me'))).terms ?? null).toBeNull();
    return publicado.version as number;
  });

  const [ana, beto] = [`ana.${corrida}@example.com`, `beto.${corrida}@example.com`];
  const legajos = [`L1-${corrida}`, `L2-${corrida}`];
  const filas = async () => (await ok(docente.get(`${cursada}/roster?size=100`))).items as Json[];
  const fila = async (email: string) => (await filas()).find((f) => f.email === email);

  const activarYEntrar = async (email: string, token: string) => {
    const persona = await cliente();
    // El freno: sin decir qué versión acepta, no activa; y el mismo enlace sirve después.
    await rechaza(persona.post('/api/v1/auth/activation', { data: { token, password: CLAVE } }), 409, 'terms-outdated');
    await ok(persona.post('/api/v1/auth/activation', { data: { token, password: CLAVE, termsVersion: version } }), 204);
    await ok(persona.post('/api/v1/auth/login', { data: { organization: ORG, email, password: CLAVE } }));
    const yo = await ok(persona.get('/api/v1/auth/me'));
    expect(yo.terms ?? null).toBeNull();
    expect((await ok(persona.get('/api/v1/auth/terms/acceptances'))).items).toHaveLength(1);
    const esperan = await ok(persona.get(`${COURSES}/enrollments/available`));
    expect(esperan).toEqual([expect.objectContaining({ cohortId: cohorte, invitationCode: codigo })]);
    const inscripcion = await ok(persona.post(`${COURSES}/enrollments`, { data: { invitationCode: codigo } }), 201);
    expect(inscripcion).toMatchObject({ status: 'VALIDATED', type: 'ROSTER' });
    ids.push(yo.account.id);
    return { api: persona, id: yo.account.id as string, inscripcion };
  };

  const { alumnaAna, alumnoBeto } = await test.step('3. lista, invitaciones en tanda y registro con el código', async () => {
    const csv = `email,first_names,last_names,student_number\n${ana},Ana,Aprueba,${legajos[0]}\n${beto},Beto,Recupera,${legajos[1]}\n`;
    const subida = await ok(docente.post(`${cursada}/roster/import`, {
      data: Buffer.from(csv), headers: { 'Content-Type': 'text/csv' },
    }));
    expect(subida).toMatchObject({ rows: 2, added: 2, rejected: 0 });
    expect(await ok(docente.post(`${cursada}/roster/invitations`), 202)).toEqual({ queued: 2 });
    const tokenAna = await delCorreo(ana, ENLACE);
    const tokenBetoInvitado = await delCorreo(beto, ENLACE);
    const alumnaAna = await activarYEntrar(ana, tokenAna);

    const anonimo = await cliente();
    const respuesta = await anonimo.post('/api/v1/auth/registration', {
      data: { organization: ORG, invitationCode: codigo, email: beto },
    });
    expect(respuesta.status()).toBe(202);
    const tokenBeto = await delCorreo(beto, ENLACE, tokenBetoInvitado);
    await rechaza(anonimo.post('/api/v1/auth/activation', {
      data: { token: tokenBetoInvitado, password: CLAVE, termsVersion: version },
    }), 400, 'invalid-link');
    const alumnoBeto = await activarYEntrar(beto, tokenBeto);

    expect(alumnaAna.inscripcion.studentNumber).toBe(legajos[0]);
    expect(alumnoBeto.inscripcion.studentNumber).toBe(legajos[1]);
    expect((await fila(ana)).status).toBe('ENROLLED');
    expect((await fila(beto)).status).toBe('ENROLLED');
    rutasPropias.push(`${cursada}/roster`, `${cursada}/enrollments`, `/api/v1/accounts/${alumnaAna.id}`);
    await nadaDesdeAfuera();
    return { alumnaAna, alumnoBeto };
  });
  const api = { ana: alumnaAna.api, beto: alumnoBeto.api };

  // ---------------------------------------------------------------------------------------------------------------
  const cuenta = (quien: APIRequestContext) => ok(quien.get(`${ECO}/cohorts/${cohorte}/accounts/me`));
  const saldoYVidas = async (quien: APIRequestContext) => {
    const c = await cuenta(quien);
    return [Number(c.balance), c.lives];
  };
  const progreso = async (quien: APIRequestContext) => {
    const v = await ok(quien.get(`${camino}/me`));
    const nodosVistos = v.sections.flatMap((s: Json) => s.nodes) as Json[];
    return {
      xp: v.xp.total as number,
      nivel: v.level.level as number,
      estados: Object.fromEntries(nodosVistos.map((n) => [n.title, n.state ?? n.status])),
    };
  };
  const abrir = (quien: APIRequestContext, desafio: string) => quien.post(`${CH}/challenges/${desafio}/attempts`);
  const rendir = async (quien: APIRequestContext, desafio: string, bien: boolean) => {
    const abierto = await abrir(quien, desafio);
    expect(abierto.status(), await abierto.text()).toBe(201);
    const intento = await abierto.json();
    await ok(quien.put(`${TH}/attempts/${intento.id}/answers/1`, { data: { answer: { value: bien } } }));
    return ok(quien.post(`${CH}/attempts/${intento.id}/submit`));
  };

  const intentos = await test.step('5 y 6. material, primer desafío, segundo nodo y números exactos', async () => {
    for (const quien of [api.ana, api.beto]) {
      const secciones = await ok(quien.get(`${cursada}/sections`));
      expect(secciones[0].contents.map((c: Json) => c.title)).toEqual(archivo ? ['Apunte', 'Guía'] : ['Apunte']);
      if (archivo) {
        const bajado = await quien.get(`${COURSES}/contents/${archivo}/file`);
        expect(bajado.status()).toBe(200);
        expect(bajado.headers()['content-disposition']).toContain('attachment');
        expect(Buffer.compare(await bajado.body(), bytes), 'los bytes bajados son los subidos').toBe(0);
      }
      expect(await saldoYVidas(quien)).toEqual([0, 3]);
      expect(await progreso(quien)).toEqual({ xp: 0, nivel: 1, estados: { 'Nodo A': 'AVAILABLE', 'Nodo B': 'LOCKED' } });
    }

    // Ana: falla (gratis), falla (pierde una vida) y aprueba.
    expect(await rendir(api.ana, a, false)).toMatchObject({ passed: false, lifeLost: false, coinsAwarded: 0 });
    expect(await rendir(api.ana, a, false)).toMatchObject({ passed: false, lifeLost: true });
    const aprobado = await rendir(api.ana, a, true);
    expect(aprobado).toMatchObject({ passed: true, score: 100, coinsAwarded: 400, xpAwarded: 200, lifeLost: false });
    expect(await saldoYVidas(api.ana)).toEqual([400, 2]);

    // Beto: falla las cuatro veces y se queda sin vidas.
    const deBeto: Json[] = [];
    for (const perdio of [false, true, true, true]) {
      const hecho = await rendir(api.beto, a, false);
      expect(hecho).toMatchObject({ passed: false, score: 0, coinsAwarded: 0, lifeLost: perdio });
      deBeto.push(hecho);
    }
    expect(await saldoYVidas(api.beto)).toEqual([0, 0]);
    await rechaza(abrir(api.beto, a), 409, 'no-lives-left');

    expect(await progreso(api.ana)).toEqual({ xp: 200, nivel: 1, estados: { 'Nodo A': 'PASSED', 'Nodo B': 'AVAILABLE' } });
    const sinPasar = await progreso(api.beto);
    expect(sinPasar).toMatchObject({ xp: 0, nivel: 1 });
    expect(sinPasar.estados['Nodo B']).toBe('LOCKED');
    expect((await rechaza(abrir(api.beto, b), 409, 'challenge-locked')).reason).toBe('RULE_NOT_MET');

    // La abierta: la de Ana queda en corrección y la corrige el docente.
    const abierto = await ok(abrir(api.ana, b), 201);
    await ok(api.ana.put(`${TH}/attempts/${abierto.id}/answers/1`, { data: { answer: { value: true } } }));
    await ok(api.ana.put(`${TH}/attempts/${abierto.id}/answers/2`, { data: { answer: { text: 'Porque sí hay causa' } } }));
    expect(await ok(api.ana.post(`${CH}/attempts/${abierto.id}/submit`)))
      .toMatchObject({ status: 'OPEN', gradingPending: true, score: null, coinsAwarded: null });
    expect(await saldoYVidas(api.ana)).toEqual([400, 2]);
    const pendientes = (await ok(docente.get(`${TH}/cohorts/${cohorte}/gradings`))).items;
    expect(pendientes).toEqual([expect.objectContaining({ attemptId: abierto.id, state: 'PENDING' })]);
    expect((await ok(docente.put(`${TH}/attempts/${abierto.id}/grading`, {
      data: { scores: [{ position: 2, points: 30, feedback: 'Bien, falta detalle' }] },
    }))).outcome).toBe('GRADED');
    expect(await ok(api.ana.get(`${CH}/attempts/${abierto.id}`)))
      .toMatchObject({ status: 'GRADED', score: 80, passed: true, coinsAwarded: 200, xpAwarded: 80 });
    expect(await saldoYVidas(api.ana)).toEqual([600, 2]);
    expect(await progreso(api.ana)).toEqual({ xp: 280, nivel: 2, estados: { 'Nodo A': 'PASSED', 'Nodo B': 'PASSED' } });

    // La recuperación: se publica ahora y entra al camino.
    await ok(docente.post(`${CH}/challenges/${r}/publish`));
    await crear(docente, nodos, {
      type: 'CHALLENGE', challengeId: r, title: 'Recuperación', position: 2, livesPolicy: 'RECOVERY',
    });
    expect((await rechaza(abrir(api.ana, r), 409, 'challenge-locked')).reason).toBe('LIVES_AVAILABLE');
    const recuperacion = await ok(abrir(api.beto, r), 201);
    expect(recuperacion).toMatchObject({ attemptKind: 'RECOVERY', lifeAtStake: false });
    await ok(api.beto.put(`${TH}/attempts/${recuperacion.id}/answers/1`, { data: { answer: { value: true } } }));
    expect(await ok(api.beto.post(`${CH}/attempts/${recuperacion.id}/submit`)))
      .toMatchObject({ passed: true, coinsAwarded: 0, xpAwarded: 0, lifeRecovered: true });
    expect(await saldoYVidas(api.beto)).toEqual([0, 1]);
    expect((await progreso(api.beto)).xp).toBe(0);

    ids.push(abierto.id, deBeto[3].id);
    rutasPropias.push(`${CH}/attempts/${abierto.id}`, `${TH}/attempts/${abierto.id}/review`,
      `${CH}/attempts/${deBeto[3].id}/revisions`, `${ECO}/cohorts/${cohorte}/accounts/${alumnaAna.id}`,
      `${camino}/students/${alumnaAna.id}`);
    await nadaDesdeAfuera();
    return { deBeto, abierta: abierto.id as string };
  });

  const oferta = await test.step('7. tienda y compra de una vida', async () => {
    const oferta = await crear(docente, `${MKT}/cohorts/${cohorte}/offers`, {
      templateKey: 'tpl-life-potion', name: `Vida ${corrida}`, price: 350, totalStock: 5,
    });
    const comprar = (quien: APIRequestContext, clave: string) => quien.post(`${MKT}/cohorts/${cohorte}/orders`, {
      data: { offerId: oferta.id, idempotencyKey: `${corrida}-${clave}` },
    });
    await rechaza(comprar(api.beto, 'beto'), 409, 'insufficient-funds');
    const compra = await ok(comprar(api.ana, 'ana'), 201);
    expect(compra).toMatchObject({ price: 350, status: 'CONFIRMED' });
    expect((await ok(comprar(api.ana, 'ana'), 200)).id).toBe(compra.id);
    expect(await saldoYVidas(api.ana)).toEqual([250, 3]);
    expect((await ok(api.ana.get(`${MKT}/orders/me?cohortId=${cohorte}`))).items.map((o: Json) => o.id)).toEqual([compra.id]);
    // Hoy lo único que se vende es la vida, porque los demás ítems todavía no tienen efecto: suma vidas (de 2 a 3,
    // arriba) y no es un ítem, así que el inventario queda vacío.
    expect((await ok(api.ana.get(`${ECO}/cohorts/${cohorte}/accounts/me/items`))).items).toEqual([]);
    ids.push(oferta.id, compra.id);
    rutasPropias.push(`${MKT}/cohorts/${cohorte}/offers/${oferta.id}`, `${MKT}/cohorts/${cohorte}/store`);
    await nadaDesdeAfuera();
    return oferta.id as string;
  });

  const avisos = async (quien: APIRequestContext) => (await ok(quien.get('/api/v1/notifications?size=100'))).items as Json[];

  const social = await test.step('8. chat, comunidad y campana', async () => {
    const sala = await ok(api.ana.get(`${CHAT}/cohorts/${cohorte}/room`));
    const mensaje = `Hola a todos ${corrida}`;
    await ok(api.ana.post(`${CHAT}/rooms/${sala.id}/messages`, { data: { body: mensaje } }), 201);
    for (const quien of [api.beto, docente]) {
      const sinLeer = await ok(quien.get(`${CHAT}/unread`));
      expect(sinLeer.rooms).toContainEqual({ roomId: sala.id, unread: 1 });
      expect((await ok(quien.get(`${CHAT}/rooms/${sala.id}/messages?after=0`))).map((m: Json) => m.body)).toEqual([mensaje]);
    }

    const foro = await crear(docente, `${COM}/cohorts/${cohorte}/forums`, { title: 'Dudas' });
    const pregunta = await crear(api.ana, `${COM}/forums/${foro.id}/posts`, { title: 'Una pregunta de la cursada', body: '¿Cuándo?' });
    await crear(docente, `${COM}/posts/${pregunta.id}/answers`, { body: 'El lunes.' });

    const deAna = await avisos(api.ana);
    const deBeto = await avisos(api.beto);
    const tipos = (lista: Json[]) => lista.map((x) => x.kind).sort();
    // Tres intentos de A, uno de B y la publicación de R; Beto, cuatro de A, la recuperación y la publicación de R.
    expect(tipos(deAna)).toEqual(['ATTEMPT_GRADED', 'ATTEMPT_GRADED', 'ATTEMPT_GRADED', 'ATTEMPT_GRADED',
      'CHALLENGE_PUBLISHED', 'COMMUNITY_ANSWER']);
    expect(tipos(deBeto)).toEqual(['ATTEMPT_GRADED', 'ATTEMPT_GRADED', 'ATTEMPT_GRADED', 'ATTEMPT_GRADED',
      'ATTEMPT_GRADED', 'CHALLENGE_PUBLISHED']);
    ids.push(sala.id, foro.id, pregunta.id);
    rutasPropias.push(`${CHAT}/rooms/${sala.id}`, `${CHAT}/rooms/${sala.id}/messages`, `${COM}/cohorts/${cohorte}`,
      `${COM}/posts/${pregunta.id}`);
    await nadaDesdeAfuera();
    return { sala: sala.id as string, foro: foro.id as string, pregunta: pregunta.id as string };
  });

  await test.step('9. panel, alertas, planilla y una corrección que arrastra todo', async () => {
    const delPanel = async (id: string) => (await ok(docente.get(panel))).students.find((s: Json) => s.accountId === id);
    const antes = await ok(docente.get(panel));
    expect(antes.students).toHaveLength(2);
    expect(Number(antes.approvalRate)).toBe(66.67);
    expect(await delPanel(alumnaAna.id)).toMatchObject({ attempts: 4, challengesPassed: 2, challengesFailed: 0, riskLevel: 'GREEN' });
    expect(await delPanel(alumnoBeto.id)).toMatchObject({ challengesPassed: 0, challengesFailed: 1, riskLevel: 'GREEN' });
    expect.soft((await delPanel(alumnoBeto.id)).livesExhausted, 'vidas agotadas de Beto en el panel').toBe(1);

    const umbral = await ok(admin.post(`${REP}/alert-thresholds`, {
      data: { indicator: 'FAILURE_RATE', cohortId: cohorte, maxValue: 0 },
    }), 201);
    await ok(admin.post(`${REP}/alerts/evaluate`));
    const alertas = async (estado: string) =>
      (await ok(docente.get(`${REP}/alerts?status=${estado}&cohortId=${cohorte}`))).items as Json[];
    const activas = await alertas('ACTIVE');
    expect(activas).toHaveLength(1);
    expect(Number(activas[0].currentValue)).toBe(33.33);

    const notas = async () => (await ok(docente.get(planilla))).students.items as Json[];
    const resumen = (f: Json) => ({
      nota: f.finalScore === null ? null : Number(f.finalScore), estado: f.finalGradeStatus,
      celdas: f.cells.map((c: Json) => [c.status, c.countedScore === null ? null : Number(c.countedScore)]),
    });
    const [filaAna, filaBeto] = await notas();
    expect(resumen(filaAna)).toEqual({ nota: 90, estado: 'APPROVED', celdas: [['PASSED', 100], ['PASSED', 80], ['NOT_STARTED', null]] });
    expect(resumen(filaBeto)).toEqual({ nota: 0, estado: 'IN_PROGRESS', celdas: [['FAILED', 0], ['NOT_STARTED', null], ['NOT_STARTED', null]] });

    const corregido = intentos.deBeto[3];
    const correcciones = `${CH}/attempts/${corregido.id}/corrections`;
    const pedido = { id: randomUUID(), expectedRevision: 0, score: 70, reason: 'La consigna admitía las dos' };
    const previa = await ok(docente.post(`${correcciones}?preview=true`, { data: pedido }));
    expect(previa).toMatchObject({ coinsMoved: 400, xpMoved: 140, livesMoved: 1, resultStatus: 'PASSED' });
    expect(await saldoYVidas(api.beto)).toEqual([0, 1]);
    expect(await ok(docente.post(correcciones, { data: pedido }))).toEqual(previa);

    expect(await saldoYVidas(api.beto)).toEqual([400, 2]);
    expect(await progreso(api.beto)).toMatchObject({ xp: 140, nivel: 1, estados: { 'Nodo A': 'PASSED', 'Nodo B': 'AVAILABLE' } });
    const [, despues] = await notas();
    expect(resumen(despues)).toEqual({ nota: 70, estado: 'IN_PROGRESS', celdas: [['PASSED', 70], ['NOT_STARTED', null], ['NOT_STARTED', null]] });
    expect(await ok(api.beto.get(`${planilla}/me`))).toMatchObject({ finalScore: 70 });
    expect(await delPanel(alumnoBeto.id)).toMatchObject({ challengesPassed: 1, challengesFailed: 0 });
    expect(Number((await ok(docente.get(panel))).approvalRate)).toBe(100);
    await ok(admin.post(`${REP}/alerts/evaluate`));
    expect(await alertas('ACTIVE')).toHaveLength(0);
    expect((await alertas('RESOLVED')).map((x) => x.id)).toEqual([activas[0].id]);
    expect((await avisos(api.beto)).filter((x) => x.kind === 'ATTEMPT_CORRECTED')).toHaveLength(1);

    ids.push(umbral.id, activas[0].id);
    rutasPropias.push(`${REP}/alert-thresholds/${umbral.id}`, `${planilla}/me`);
    await nadaDesdeAfuera();
  });

  await test.step('10. condición final, archivo y solo lectura', async () => {
    const bloqueada = await rechaza(docente.post(`${cursada}/archive`), 409, 'cohort-archive-blocked');
    expect(bloqueada).toMatchObject({ reason: 'MISSING_FINAL_STATUS', count: 2 });
    await ok(docente.put(`${cursada}/final-statuses`, {
      data: { items: [
        { enrollmentId: alumnaAna.inscripcion.id, status: 'PROMOTED' },
        { enrollmentId: alumnoBeto.inscripcion.id, status: 'REGULAR' },
      ] },
    }));
    expect((await ok(docente.get(planilla))).students.items.map((f: Json) => f.finalStatus)).toEqual(['PROMOTED', 'REGULAR']);
    expect(await ok(api.beto.get(`${planilla}/me`))).toMatchObject({ finalStatus: 'REGULAR', finalScore: 70 });
    expect(await ok(docente.post(`${cursada}/archive`))).toMatchObject({ status: 'ARCHIVED', invitationCode: null });

    const antes = { ana: await saldoYVidas(api.ana), beto: await saldoYVidas(api.beto) };
    const sec = await ok(docente.get(`${COURSES}/sections/${seccion}`));
    const escrituras: [string, () => Promise<import('@playwright/test').APIResponse>][] = [
      ['crear sección', () => docente.post(`${cursada}/sections`, { data: { title: 'Tarde' } })],
      ['editar sección', () => docente.put(`${COURSES}/sections/${seccion}`, { data: { title: 'Tarde', visible: true, version: sec.version } })],
      ['agregar enlace', () => docente.post(`${COURSES}/sections/${seccion}/links`, { data: { title: 'Tarde', url: 'https://ejemplo.test/t' } })],
      ['borrar contenido', () => docente.delete(`${COURSES}/contents/${archivo ?? enlace}`)],
      ['agregar a la lista', () => docente.post(`${cursada}/roster`, {
        data: { email: `tarde.${corrida}@example.com`, firstNames: 'Llega', lastNames: 'Tarde' },
      })],
      ['invitar de la lista', () => docente.post(`${cursada}/roster/invitations`)],
      ['cambiar condición final', () => docente.put(`${cursada}/final-statuses`, {
        data: { items: [{ enrollmentId: alumnoBeto.inscripcion.id, status: 'PROMOTED' }] },
      })],
      ['retirar alumno', () => docente.post(`${COURSES}/enrollments/${alumnoBeto.inscripcion.id}/withdraw`, { data: { reason: 'x' } })],
      ['crear pregunta', () => docente.post(`${TH}/cohorts/${cohorte}/questions`, {
        data: { type: 'TRUE_FALSE', statement: 'Tarde', payload: {}, answerKey: { value: true } },
      })],
      ['crear desafío', () => docente.post(`${CH}/cohorts/${cohorte}/challenges`, {
        data: { kind: 'THEORETICAL', title: 'Tarde', difficulty: 'MEDIUM' },
      })],
      ['editar desafío', () => docente.patch(`${CH}/challenges/${a}`, { data: { title: 'Tarde' } })],
      ['archivar desafío', () => docente.post(`${CH}/challenges/${r}/archive`)],
      ['abrir intento', () => abrir(api.beto, b)],
      ['corregir nota', () => docente.post(`${CH}/attempts/${intentos.abierta}/corrections`, {
        data: { id: randomUUID(), expectedRevision: 0, score: 10, reason: 'Tarde' },
      })],
      ['anular intento', () => docente.post(`${CH}/attempts/${intentos.abierta}/annulment`, {
        data: { id: randomUUID(), expectedRevision: 0, reason: 'Tarde' },
      })],
      ['crear sección del camino', () => docente.post(`${camino}/sections`, { data: { name: 'Tarde', position: 1 } })],
      ['dar monedas', () => docente.post(`${ECO}/cohorts/${cohorte}/coin-grants`, {
        data: { grantId: randomUUID(), operation: 'CREDIT', amount: 5, concept: 'CLASS_PARTICIPATION', studentIds: [alumnaAna.id] },
      })],
      ['publicar oferta', () => docente.post(`${MKT}/cohorts/${cohorte}/offers`, {
        data: { templateKey: 'tpl-life-potion', name: 'Tarde', price: 350 },
      })],
      ['editar oferta', () => docente.patch(`${MKT}/cohorts/${cohorte}/offers/${oferta}`, { data: { price: 400 } })],
      ['comprar', () => api.beto.post(`${MKT}/cohorts/${cohorte}/orders`, {
        data: { offerId: oferta, idempotencyKey: `${corrida}-tarde` },
      })],
      ['mensaje en el chat', () => api.ana.post(`${CHAT}/rooms/${social.sala}/messages`, { data: { body: 'Tarde' } })],
      ['preguntar en la comunidad', () => api.ana.post(`${COM}/forums/${social.foro}/posts`, {
        data: { title: 'Una pregunta que llega tarde', body: 'x' },
      })],
      ['responder en la comunidad', () => api.beto.post(`${COM}/posts/${social.pregunta}/answers`, { data: { body: 'x' } })],
    ];
    if (archivo) {
      escrituras.push(['subir archivo', () => docente.post(`${COURSES}/sections/${seccion}/files`, {
        params: { name: 'tarde.pdf', title: 'Tarde' }, data: bytes, headers: { 'Content-Type': 'application/octet-stream' },
      })]);
    }
    for (const [que, pedido] of escrituras) {
      const respuesta = await pedido();
      expect.soft(respuesta.status(), `archivada, ${que}: ${(await respuesta.text()).slice(0, 300)}`).toBe(409);
    }
    expect.soft({ ana: await saldoYVidas(api.ana), beto: await saldoYVidas(api.beto) }, 'los saldos no se mueven').toEqual(antes);

    // Y se sigue leyendo.
    for (const [quien, ruta] of [
      [docente, `${cursada}`], [docente, planilla], [docente, panel], [api.ana, `${cursada}/sections`],
      [api.ana, `${planilla}/me`], [api.ana, `${camino}/me`], [api.ana, `${CHAT}/rooms/${social.sala}/messages`],
      [api.ana, `${COM}/posts/${social.pregunta}`], [api.ana, `${MKT}/orders/me?cohortId=${cohorte}`],
      [api.ana, `${ECO}/cohorts/${cohorte}/accounts/me`],
    ] as const) {
      expect.soft((await quien.get(ruta)).status(), `archivada, leer ${ruta}`).toBe(200);
    }
    if (archivo) {
      expect.soft((await api.beto.get(`${COURSES}/contents/${archivo}/file`)).status(), 'archivada, bajar el archivo').toBe(200);
    }
    await nadaDesdeAfuera();
  });
});
