# Cuentas: suspender, dar de baja, cambiar el rol, recuperar al administrador y corregir el nombre

Las rutas del sistema viejo son de `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/`.

## Problema

Una cuenta activa no se puede cortar ni cambiar de rol (`Account.suspend()` no lo llama nadie). Un administrador
que perdió su correo, sin otro administrador, se arregla a mano en la base. Un nombre mal cargado queda así.

## Qué se quiere lograr

Quien administra la organización suspende, reactiva, da de baja y cambia el rol de una cuenta, con efecto en el
acto. Quien opera el servidor devuelve el acceso a un administrador. Cada persona corrige su nombre.

## Reglas del sistema viejo

- **Dar de baja** (`users/services/UserService.java:593-701`): la piden administrador o gestor
  (`users/controllers/UserController.java:392`); el gestor solo sobre docentes y gestores (`:611`); nadie sobre sí
  mismo (`:615-624`); pide **para cualquier rol** el correo de la cuenta escrito a mano (`:629-633`), la clave de
  quien pide (`:634-636`) y un código de segundo factor nuevo y de un solo uso (`:672`), que se gasta al final, después
  de todo lo que puede rechazar; no deja la plataforma sin un administrador activo, contando con bloqueo
  (`:658-662`); la baja es lógica, no se borra nada (`UserController.java:366-368`), y cierra todas las sesiones
  (`UserService.java:693`).
- **Cambiar el rol** (`UserService.java:723-768`): el gestor solo mueve docentes y gestores entre esos dos roles
  (`:730-734`) y no cambia el suyo (`:736-738`); el último administrador no se degrada (`:740-744`); deja constancia
  del rol anterior, el nuevo y quién (`:749-752`) y cierra las sesiones (`:766`).
- **Suspender y reactivar** existe solo para cuentas de plataforma (`users/services/PlatformAccountService.java:133-167`):
  se suspende solo una activa, se reactiva solo una suspendida, las sesiones se cierran y no vuelven.
- **Recuperación de emergencia** (`auth/services/AdminEmergencyRecoveryService.java`): solo a un administrador que ya
  existe (`:93`), código de 15 minutos (`:24`), uno nuevo anula los anteriores (`:99`), un solo uso (`:149`),
  constancia al emitirlo (`:101`), al usarlo y al rechazarlo (`:156`, `:244-249`), aviso a otros al usarlo (`:156`), una
  cuenta suspendida no lo usa (`:139`). El comando pide el secreto de la instalación y escribir `VERIFIED`
  (`auth/cli/AdminEmergencyRecoveryRunner.java:46-55`).
- **Nombre propio:** el viejo **no** dejaba corregirlo. El perfil cambiaba ciudad, país, descripción y enlaces
  (`users/dto/UpdateUserProfileDetailsRequest.java:24-29`).

## Lo que la baja y el cambio de rol viejos hacían además

| Efecto viejo | Acá |
|---|---|
| La baja desvincula las cuentas de git de la persona (`users/services/UserService.java:675`) | No existe todavía: `practical` guarda la conexión de la organización, no una por persona. La tarea que la agregue la corta al dar de baja |
| La baja y el cambio de rol revocan los tokens de agente (`users/services/UserService.java:694` y `:767`) | No existe todavía: no hay tokens de agente en `backend/` |
| La baja revoca las designaciones de alumno moderador (`services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/users/services/AccountDeactivationService.java:53-57`) | Va a `community-moderadores` (`docs/specs/community/spec.md`), que todavía no existe: tiene que quitarlas al dar de baja o dejar de contarlas |

## Fuera de alcance

- Foto y portada. Pantallas. Endpoint para leer la constancia.
- Corregir el nombre de **otra** persona.
- Cerrar intentos, devolver vidas o dar de baja inscripciones de una cuenta cortada: no se borra ni se mueve nada.

## Criterios de aceptación

Cuentas (T1):

1. Un administrador suspende, reactiva y da de baja cuentas de su organización; el gestor, solo docentes y gestores;
   docente y alumno, nadie. Una cuenta de otra organización es 404.
2. La suspendida no entra, no renueva y sus sesiones dejan de servir en el acto; reactivarla no las devuelve.
3. Solo se suspende una cuenta activa y solo se reactiva una suspendida: lo demás, 409 sin cambios.
4. Nadie actúa sobre sí mismo (409).
5. Dos administradores que se cortan uno al otro a la vez: se cumple uno solo y queda un administrador activo.
6. Un login que se cruza con la suspensión no deja una sesión que reviva al reactivar.
7. Dar de baja pide la clave de quien lo hace y el correo de la cuenta; con segundo factor en la organización, además
   un código nuevo. Cinco claves equivocadas frenan. La cuenta queda `DEACTIVATED`, su correo libre, sin enlaces ni
   desafíos, y sus datos siguen.
8. Cada acción deja quién, a quién, qué y cuándo.
8 bis. Un gestor no reactiva a quien no suspendió un gestor (403). La baja y la confirmación de un enlace de clave a
   la vez no se traban: la segunda recibe la respuesta que corresponde.

Rol (T2):

9. El administrador cambia cualquier rol; el gestor, solo entre docente y gestor. Nadie cambia el suyo.
10. Las sesiones abiertas se cierran y los permisos anteriores no sirven más.
11. No se cambia el rol de quien da una cohorte sin archivar o tiene una inscripción pendiente o validada en una
    (409). Inscribir, asignar o deshacer un retiro, a la vez o después del cambio, no deja inscripto a quien dejó de
    ser alumno, ni dando una cohorte a quien pasó a alumno. Las cohortes archivadas no atan: la asignación de quien las
    daba queda guardada y no cuenta mientras sea alumno (`courses`, criterio 29).
12. No se cambia el rol de una cuenta pendiente de activar ni dada de baja.

Recuperación (T3):

13. Un comando del servidor, sin endpoint que lo emita, da un código de un solo uso de 15 minutos para un
    administrador activo de la organización; otro comando anula el anterior.
14. Con el código se elige correo y clave nuevos; se cierran las sesiones y se avisa al correo anterior y a los
    demás administradores. El código no queda en el log ni en la base en claro, y queda constancia de la emisión y del uso.
15. Usado, vencido, anulado, o de una cuenta que ya no es un administrador activo: el mismo 400. Suspender, dar de
    baja o cambiar el rol anulan el código pendiente.
15 bis. Quien entra con la clave anterior mientras se cambia (por recuperación, con sesión o con el enlace) no queda
    con una sesión: recibe el mismo 401 que con la clave incorrecta. Un desafío de antes del cambio no abre sesión.
    Al recuperar se anulan los desafíos y los enlaces de clave, y los avisos se guardan junto con el cambio.

Nombre (T4):

16. Cada persona corrige sus nombres y apellidos y nada más; se guardan normalizados (NFC, un solo espacio), con
    hasta 100 caracteres cada uno y la misma lista de caracteres que una cuenta nueva. Cada cambio deja quién, cuándo,
    antes y después; mandar el mismo nombre no deja nada. Un nombre repetido entre cuentas se acepta.

## Dudas abiertas (preguntas para el dueño, ninguna frena)

- ¿El gestor debe poder suspender alumnos? Hoy no, como el viejo con la baja.
- Un alumno suspendido con un intento abierto lo pierde al vencer, como si no hubiera venido (incluida la vida en juego). ¿Está bien?
