import { expect, request as playwright, type APIRequestContext, type APIResponse } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { sesionDe, type Cuenta } from '../roles';

/** Lo que comparten los recorridos: clientes por cuenta, comprobaciones y los datos que arman. */

const BASE = process.env.AULAQUEST_URL ?? 'http://localhost:8080';

export type Json = any;

/** Un nombre que no se repite entre corridas. */
export const unico = (prefijo = 'e2e') => `${prefijo} ${randomUUID().slice(0, 8)}`;

export const NADIE = '00000000-0000-4000-8000-000000000000';

export function cliente(cuenta?: Cuenta): Promise<APIRequestContext> {
  return playwright.newContext({
    baseURL: BASE,
    storageState: cuenta ? sesionDe(cuenta) : { cookies: [], origins: [] },
  });
}

export async function clientes<const C extends Cuenta>(...cuentas: C[]): Promise<Record<C, APIRequestContext>> {
  const pares = await Promise.all(cuentas.map(async (cuenta) => [cuenta, await cliente(cuenta)] as const));
  return Object.fromEntries(pares) as Record<C, APIRequestContext>;
}

/** Comprueba el estado y devuelve el cuerpo (o `undefined` si viene vacío). */
export async function ok(respuesta: APIResponse | Promise<APIResponse>, estado = 200): Promise<Json> {
  const r = await respuesta;
  const texto = await r.text();
  expect(r.status(), `${r.url()}\n${texto}`).toBe(estado);
  return texto ? JSON.parse(texto) : undefined;
}

/** Un rechazo: el estado y, si se dice, el tipo de problema. */
export async function rechaza(respuesta: APIResponse | Promise<APIResponse>, estado: number, tipo?: string): Promise<Json> {
  const cuerpo = await ok(respuesta, estado);
  if (tipo) {
    expect(cuerpo?.type).toBe(`urn:aulaquest:problem:${tipo}`);
  }
  return cuerpo;
}

export const crear = (quien: APIRequestContext, ruta: string, data: object) => ok(quien.post(ruta, { data }), 201);

export const miCuenta = async (quien: APIRequestContext): Promise<Json> => (await ok(quien.get('/api/v1/auth/me'))).account;

export function enDias(dias: number): string {
  return new Date(Date.now() + dias * 24 * 3600 * 1000).toISOString();
}

export interface Curso {
  materia: string;
  cohorte: string;
  codigo: string;
  /** Ids de inscripción, en el orden de los alumnos pedidos. */
  inscripciones: string[];
}

/** Una materia y una cohorte activa del docente, con los alumnos ya validados. */
export async function armarCurso(docente: APIRequestContext, ...alumnos: APIRequestContext[]): Promise<Curso> {
  const materia = await crear(docente, '/api/v1/courses/course-bases', { name: unico('Materia') });
  const cohorte = await crear(docente, '/api/v1/courses/cohorts', {
    courseBaseId: materia.id,
    startDate: enDias(2).slice(0, 10),
    endDate: enDias(120).slice(0, 10),
  });
  const { invitationCode } = await ok(docente.post(`/api/v1/courses/cohorts/${cohorte.id}/activate`));
  const inscripciones: string[] = [];
  for (const alumno of alumnos) {
    inscripciones.push(await inscribir(docente, alumno, invitationCode));
  }
  return { materia: materia.id, cohorte: cohorte.id, codigo: invitationCode, inscripciones };
}

export async function inscribir(docente: APIRequestContext, alumno: APIRequestContext, codigo: string): Promise<string> {
  const inscripcion = await crear(alumno, '/api/v1/courses/enrollments', {
    invitationCode: codigo,
    studentNumber: unico('L').replace(' ', '-'),
  });
  await ok(docente.post(`/api/v1/courses/enrollments/${inscripcion.id}/approve`, { data: { reason: 'ok' } }));
  return inscripcion.id;
}

export interface Desafio {
  id: string;
  pregunta: string;
}

/** Un desafío teórico de una sola pregunta (verdadero o falso: `true`), publicado salvo que se diga que no. */
export async function armarDesafio(
  docente: APIRequestContext,
  cohorte: string,
  extra: object = {},
  publicar = true,
): Promise<Desafio> {
  const pregunta = await crear(docente, `/api/v1/theoretical/cohorts/${cohorte}/questions`, {
    type: 'TRUE_FALSE', statement: unico('Pregunta'), payload: {}, answerKey: { value: true },
  });
  const desafio = await crear(docente, `/api/v1/challenges/cohorts/${cohorte}/challenges`, {
    kind: 'THEORETICAL', title: unico('Desafío'), difficulty: 'MEDIUM', approvalThreshold: 50, ...extra,
  });
  await ok(docente.put(`/api/v1/theoretical/challenges/${desafio.id}/composition`, {
    data: { shuffleQuestions: false, entries: [{ questionId: pregunta.id, points: 100 }], pools: [] },
  }));
  if (publicar) {
    await ok(docente.post(`/api/v1/challenges/challenges/${desafio.id}/publish`));
  }
  return { id: desafio.id, pregunta: pregunta.id };
}

/** Abre un intento, responde bien o no responde, y entrega. */
export async function rendir(alumno: APIRequestContext, desafio: string, aprobar: boolean): Promise<Json> {
  const abierto = await alumno.post(`/api/v1/challenges/challenges/${desafio}/attempts`);
  expect([200, 201], await abierto.text()).toContain(abierto.status());
  const intento = await abierto.json();
  if (aprobar) {
    await ok(alumno.put(`/api/v1/theoretical/attempts/${intento.id}/answers/1`, { data: { answer: { value: true } } }));
  }
  return ok(alumno.post(`/api/v1/challenges/attempts/${intento.id}/submit`));
}

export async function darMonedas(docente: APIRequestContext, cohorte: string, alumnos: string[], monto: number) {
  return crear(docente, `/api/v1/economy/cohorts/${cohorte}/coin-grants`, {
    grantId: randomUUID(), operation: 'CREDIT', amount: monto, concept: 'CLASS_PARTICIPATION', studentIds: alumnos,
  });
}

/**
 * SQL directo a la base local, para lo que la API todavía no puede armar (prender el segundo factor de una
 * organización, envejecer una inscripción). Usa `docker exec` sobre el contenedor de PostgreSQL.
 */
export function sql(consulta: string): string {
  const contenedor = process.env.AULAQUEST_PG_CONTAINER ?? 'aulaquest-postgres';
  return execFileSync(
    'docker',
    ['exec', contenedor, 'psql', '-U', 'aulaquest', '-d', 'aulaquest_local', '-v', 'ON_ERROR_STOP=1', '-qtAc', consulta],
    { encoding: 'utf8' },
  ).trim();
}

/** Todos los rechazos de una ruta a quien no tiene sesión. */
export async function sinSesion(...pedidos: Array<['get' | 'post' | 'put' | 'patch' | 'delete', string]>) {
  const anonimo = await cliente();
  for (const [metodo, ruta] of pedidos) {
    await rechaza(anonimo[metodo](ruta, metodo === 'get' || metodo === 'delete' ? {} : { data: {} }), 401);
  }
  await anonimo.dispose();
}
