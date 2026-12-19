import path from 'node:path';

/** Los usuarios que crea el backend con el perfil `local`. Son datos inventados. */
export const ORGANIZACION = 'demo';
export const CLAVE = 'aulaquest-demo';

export const USUARIOS = {
  administrador: 'admin@demo.test',
  gestor: 'gestor@demo.test',
  docente: 'docente@demo.test',
  alumno: 'alumno@demo.test',
} as const;

export type Rol = keyof typeof USUARIOS;

export const ROLES = Object.keys(USUARIOS) as Rol[];

/** Dónde queda guardada la sesión de un rol. Para usarla: `test.use({ storageState: sesionDe('docente') })`. */
export function sesionDe(rol: Rol): string {
  return path.join(__dirname, '.auth', `${rol}.json`);
}
