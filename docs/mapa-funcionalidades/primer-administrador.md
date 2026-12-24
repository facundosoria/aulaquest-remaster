# Primer administrador

Crear una organización y su primer administrador en una instalación nueva. No tiene endpoint ni pantalla: es un
comando en el servidor. Tampoco recibe ni genera claves: la persona elige la suya con el enlace.

## Partes

- El comando: el jar de la aplicación con `--aulaquest.identity.first-admin.organization` y cuatro parámetros más.
  Cómo se corre, en PowerShell: [`backend/README.md`](../../backend/README.md#primer-administrador).
- La activación: `POST /api/v1/auth/activation`, la misma de las invitaciones (ver [`invitaciones.md`](invitaciones.md)).

## Cómo se llega

Con acceso al servidor y a las variables de entorno de la aplicación. Desde la web no se puede.

## Cómo se prueba

`docker compose up -d` en `backend/`, correr el comando contra esa base y leer el correo en `http://localhost:8025`.
Los tests son `PrimerAdministradorIT`, `FirstAdminCommandConfigTest` y `OrganizationNameTest`.

## Qué prueba que funciona

- Imprime qué hizo y el enlace, sale con código 0 y no queda ningún proceso. El enlace activa y se entra como
  administrador.
- Correrlo otra vez con el mismo correo da un enlace nuevo (el anterior da 400). Con otro correo, anula al pendiente y dice cuál.
- Con un administrador activo o suspendido sale con código 1 y no cambia nada.

## Cuidados

- Sale con 1 sin cambiar nada: organización suspendida, nombre distinto del que tiene ese nombre corto, nombre de otra
  organización, correo de una cuenta que no es de un administrador, o dominio fuera de `PAR-26`.
- El nombre de la organización: hasta 160 caracteres; letras, números, espacios y puntuación común, sin `@` ni nada con
  forma de dirección (`Organization`, `PLAN.md` §11 n.º 345).
- El enlace sale solo por la salida estándar, nunca por el log. Quien lo tiene elige la clave: no redirigir la salida a
  un archivo que quede.
- Solo lo activan los parámetros de la línea de comandos: variables de entorno y archivos de configuración no.
- Correrlo con el mismo jar y la misma configuración que la aplicación: migra la base y puede mandar correos
  pendientes.

## Recuperar a un administrador

Para un administrador **activo** que perdió su correo. Se corre como el anterior, con
`--aulaquest.identity.recover-admin.organization` y `--aulaquest.identity.recover-admin.email` (el que la cuenta tiene
hoy). Escribe un código en la salida (15 minutos, una vez; otro comando lo anula). Con él:
`POST /api/v1/auth/admin-recovery` con `{token, email, password}` (el correo nuevo y la clave). Se cierran sus sesiones
y se avisa al correo nuevo, al anterior y a los demás administradores. No tiene pantalla. Cómo mandar el pedido sin
dejar la clave en el historial: [`backend/README.md`](../../backend/README.md). Suspender, dar de baja o cambiar el rol
anulan el código.

- Quien tiene el código se queda con la cuenta: comprobar la identidad por otro medio antes de entregarlo.
- Los tests son `RecuperarAdministradorIT`, `ClaveQueCambiaIT` y `RecoverAdminCommandConfigTest`.
