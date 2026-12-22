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

/** La segunda organización local: sirve para probar que no ve nada de `demo`. */
export const OTRA_ORGANIZACION = 'demo2';

/** Todas las cuentas locales con una sesión guardada. `ajeno_*` son las de `demo2`. */
export const CUENTAS = {
  administrador: { organizacion: ORGANIZACION, email: USUARIOS.administrador },
  gestor: { organizacion: ORGANIZACION, email: USUARIOS.gestor },
  docente: { organizacion: ORGANIZACION, email: USUARIOS.docente },
  alumno: { organizacion: ORGANIZACION, email: USUARIOS.alumno },
  docente2: { organizacion: ORGANIZACION, email: 'docente2@demo.test' },
  alumno2: { organizacion: ORGANIZACION, email: 'alumno2@demo.test' },
  ajeno_administrador: { organizacion: OTRA_ORGANIZACION, email: 'admin@demo2.test' },
  ajeno_gestor: { organizacion: OTRA_ORGANIZACION, email: 'gestor@demo2.test' },
  ajeno_docente: { organizacion: OTRA_ORGANIZACION, email: 'docente@demo2.test' },
  ajeno_alumno: { organizacion: OTRA_ORGANIZACION, email: 'alumno@demo2.test' },
} as const;

export type Cuenta = keyof typeof CUENTAS;

export const ROLES = Object.keys(USUARIOS) as Rol[];

/** Dónde queda guardada la sesión de un rol. Para usarla: `test.use({ storageState: sesionDe('docente') })`. */
export function sesionDe(cuenta: Cuenta): string {
  return path.join(__dirname, '.auth', `${cuenta}.json`);
}
