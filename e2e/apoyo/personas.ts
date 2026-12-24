import { type APIRequestContext } from '@playwright/test';
import { ORGANIZACION } from '../roles';
import { cliente, ok, unico } from './api';
import { delCorreo } from './correo';

/** Cuentas propias de una prueba: las fijas de `demo` las comparten las demás y no se cortan ni se cambian. */

export const CLAVE_PROPIA = 'una clave elegida bien larga';

export interface Persona {
  id: string;
  email: string;
  /** Su cliente, ya adentro. */
  api: APIRequestContext;
}

export const entrar = (quien: APIRequestContext, email: string, password = CLAVE_PROPIA) =>
  quien.post('/api/v1/auth/login', { data: { organization: ORGANIZACION, email, password } });

/** La invita quien se pasa (un administrador de `demo`), activa con el enlace del correo y entra. */
export async function personaNueva(administrador: APIRequestContext, role: string): Promise<Persona> {
  const email = `${unico('e2e').replace(' ', '-')}@demo.test`;
  const { id } = await ok(
    administrador.post('/api/v1/accounts/invitations', {
      data: { email, firstNames: 'Persona', lastNames: 'Nueva', role },
    }),
    201,
  );
  const token = await delCorreo(email, new RegExp(`/o/${ORGANIZACION}/activate\\?token=([\\w-]{40,})`));
  const api = await cliente();
  await ok(api.post('/api/v1/auth/activation', { data: { token, password: CLAVE_PROPIA } }), 204);
  await ok(entrar(api, email));
  return { id, email, api };
}
