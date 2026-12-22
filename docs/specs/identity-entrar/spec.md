# Entrar: organización, cuenta, sesión y permisos

Primera spec del piloto de `identity` (`docs/remaster/PLAN.md` §10). La segunda es
`identity-segundo-factor`.

## Problema

El backend nuevo no tiene forma de autenticarse: la etapa 1 dejó toda ruta cerrada y ninguna
manera de abrirla. Sin eso ningún otro módulo puede tener un test de integración real, porque
todos necesitan un usuario, su organización y sus permisos.

En el sistema viejo eso vive en `services/users`, `libs/authz-starter` y el gateway, repartido
entre MySQL, Redis y Kafka.

## Qué se quiere lograr

Una persona entra con el nombre corto de su organización, su email y su clave; queda con una
sesión que se renueva sola y que puede cerrar; y cada endpoint sabe quién es, de qué organización
y qué puede hacer. Nadie ve ni toca datos de otra organización.

Los demás módulos reciben tres cosas listas para copiar: cómo declarar quién puede usar un
endpoint, cómo saber quién es el usuario, y cómo quedan aislados los datos por organización.

## Fuera de alcance

- Segundo factor, activación por correo, reseteo y cambio de clave, bloqueo por intentos: spec
  `identity-segundo-factor`.
- Cuentas de plataforma, alta y suspensión de organizaciones por HTTP.
- Invitaciones (de staff y de cohorte), registro propio, login con Google.
- Packs de permisos propios de cada organización, reemplazos y permisos sueltos por usuario. Acá
  los permisos salen del rol.
- Listado y cierre de sesiones desde la cuenta, dispositivos de confianza, perfil, términos
  legales, accesos de soporte.
- Front: no hay pantallas. Todo se prueba contra la API.

## Reglas de negocio (tomadas del sistema viejo)

- **Organización.** Nombre corto (`slug`) de 3 a 40 caracteres: minúsculas, dígitos y guion, sin
  empezar con guion; único y no cambia. Nombre de hasta 160, único. Estados: activa y suspendida.
- **Cuenta.** Pertenece a una sola organización. Nombres y apellidos de hasta 100 cada uno; email
  de hasta 255, guardado en minúsculas y sin espacios alrededor; único dentro de la organización
  entre las cuentas no desactivadas. Un rol: administrador, gestor, docente o alumno.
- **Estados de la cuenta.** Pendiente de email → activa, pendiente de curso o desactivada.
  Pendiente de curso → activa o desactivada. Activa → suspendida o desactivada. Suspendida →
  activa o desactivada. Desactivada es final y libera el email.
- **Quién puede entrar.** Cuentas activas y pendientes de curso, de una organización activa.
- **Clave.** Mínimo 12 caracteres, máximo 72 bytes, y no puede estar en la lista de claves
  comunes. Se guarda con BCrypt.
- **Sesión.** Token de acceso de 10 minutos y token de renovación de 7 días que se cambia en cada
  uso. Usar un token de renovación ya usado se acepta durante 30 segundos (dos pestañas a la vez);
  después es señal de robo y cierra la sesión.
- **Permisos.** `modulo.entidad.accion`. Ver cuentas: administrador y gestor. Crear cuentas:
  administrador.
- **Alta directa.** Un administrador crea otro administrador con una clave inicial: nace activo y
  obligado a cambiar la clave. Los demás roles nacen por invitación, que no es de esta spec.

## Criterios de aceptación

Cada uno se comprueba con un test o con un paso contra la API.

**Entrar y salir**

1. Dado un usuario activo de una organización activa, cuando entra con organización, email y
   clave correctos, entonces recibe 200 con sus datos, su organización y sus permisos, y dos
   cookies `HttpOnly`, `Secure` y `SameSite=Strict`: la de acceso y la de renovación.
2. Dado un email que no existe o una clave equivocada, cuando intenta entrar, entonces recibe el
   mismo 401 (`invalid-credentials`) en los dos casos y ninguna cookie. Un cuerpo con un carácter
   nulo (U+0000) es 400 antes de buscar la cuenta, exista o no (`PLAN.md` §11 n.º 221).
3. Dada una organización que no existe o está suspendida, cuando alguien intenta entrar, entonces
   recibe el mismo 404 en los dos casos.
4. Dada una cuenta suspendida o pendiente de email, cuando entra con la clave correcta, entonces
   recibe 403 con un tipo que dice cuál es el caso; con la clave equivocada recibe el 401 de
   siempre (no se revela el estado).
5. Dado un usuario con sesión, cuando pide `GET /api/v1/auth/me`, entonces recibe sus datos, su
   organización y sus permisos. Sin sesión recibe 401.
6. Dado un usuario con sesión, cuando renueva, entonces recibe cookies nuevas y el token de
   renovación anterior deja de servir pasados 30 segundos.
7. Dado un token de renovación ya usado hace más de 30 segundos, cuando alguien lo presenta,
   entonces recibe 401 (`session-closed`) y la sesión queda cerrada también para el token vigente.
8. Dado un usuario con sesión, cuando sale, entonces las cookies se borran y ni el token de acceso
   ni el de renovación vuelven a servir.
9. Dada una cuenta que se suspende o una organización que se suspende, cuando llega un pedido con
   una sesión abierta antes, entonces recibe 401.

**Permisos**

10. Dado un alumno con sesión, cuando pide el listado de cuentas, entonces recibe 403.
11. Dado un gestor, cuando pide el listado, entonces lo recibe; cuando intenta crear una cuenta,
    recibe 403.
12. Dado un endpoint que no declara quién puede usarlo, entonces el build falla.

**Aislamiento entre organizaciones**

13. Dadas dos organizaciones con un usuario del mismo email, cuando cada uno entra con su
    organización, entonces cada uno recibe su propia cuenta.
14. Dado un administrador de la organización A, cuando lista cuentas, entonces solo ve las de A;
    cuando pide por id una cuenta de B, recibe 404.
15. Dada una entity nueva sin dueño declarado (ni por organización ni global), entonces el build
    falla. Lo mismo con una consulta en SQL nativo dentro de un módulo y con una tabla que no
    lleva el prefijo de su módulo.

**Cuentas**

16. Dado un administrador, cuando crea una cuenta con email, nombres y clave válidos, entonces la
    cuenta nace como administrador activo que debe cambiar la clave, y puede entrar.
17. Dado un email que ya existe en la organización, una clave corta o una clave común, cuando el
    administrador crea la cuenta, entonces recibe 409 en el primer caso y 400 en los otros.

**Protección de las cookies**

18. Dado un pedido que modifica (POST, PUT, PATCH, DELETE) con un encabezado `Origin` que no está
    en la lista permitida, entonces recibe 403 aunque traiga cookies válidas. Sin `Origin` (un
    cliente que no es navegador) o con uno permitido, pasa.

**Para trabajar en local**

19. Dado el perfil `local`, cuando arranca la aplicación sobre una base vacía, entonces existen la
    organización `demo` y un usuario por rol (administrador, gestor, docente y alumno), y cada uno
    puede entrar. En cualquier otro perfil no se crea nada.
20. Dado el backend local levantado, cuando se corre la preparación de Playwright, entonces queda
    una sesión guardada por rol y un test que usa cada una sin volver a entrar.

## Dudas abiertas

Ninguna que cambie el diseño. Resueltas:

- **Aislamiento:** un prototipo comparó el filtro automático de Hibernate (`@TenantId`) con el
  filtro a mano. El automático aísla listados, búsquedas por id y JPQL, y sin organización no se
  ve nada. Lo único que se le escapa es el SQL nativo: se prohíbe con una regla.
- **El pedido nombra tres roles de prueba** (administrador, docente, alumno) y el sistema tiene
  cuatro. Se crea también el gestor; si no se quiere, se saca.
