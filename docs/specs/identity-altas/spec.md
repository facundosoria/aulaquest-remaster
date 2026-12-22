# Altas: primer administrador, invitación y activación

Spec de `identity`, posterior a `identity-entrar` e `identity-segundo-factor`. **Riesgo alto**
(login y permisos): la aprueba el dueño antes de implementar.

Rutas abreviadas del sistema viejo: `us/` =
`services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/`, `us-res/` =
`services/users/src/main/resources/`, `course/` =
`services/course/src/main/java/ar/edu/utn/frc/tup/p4/`.

## Problema

El backend nuevo no puede crear cuentas fuera del perfil `local` y de los tests. `POST /accounts`
solo crea administradores y necesita que ya haya uno; las organizaciones no tienen cómo crearse
(`OrganizationService`); docentes, gestores y alumnos no tienen alta. No se puede usar en producción.

## Qué se quiere lograr

- Quien opera la instalación crea una organización y su primer administrador con un comando, sin
  ninguna clave de por medio.
- Un administrador o gestor invita por correo; la persona elige su clave con un enlace y queda con
  la cuenta activada.
- Una invitación se puede reenviar o anular.

## Fuera de alcance

- **Alta masiva (padrón).** No entra chica. Falta: la tabla del padrón por cohorte en `courses`, la
  lectura del CSV, el estado de cada invitación y sus rebotes, y que `enroll` deje validada la
  inscripción que coincide. Viejo: CSV de hasta 2000 filas
  (`course/services/studentRoster/StudentRosterCsvStructureValidator.java:43`), tope de alumnos
  activos (`course/services/courseCohort/CohortSettingsValidator.java:88`, 350), correos repetidos
  salteados e invitación al cargar
  (`course/services/studentRoster/StudentRosterProcessingService.java:136-161`); la coincidencia es
  por correo y después legajo, y no roba una fila de otro
  (`course/services/enrollment/RosterClaimResolver.java:76-91`). Cómo encaja: va en la spec
  `courses-padron-e-invitaciones` (`PLAN.md` §11 n.º 39). `courses` guarda el padrón, pide cada
  invitación por un `identity.spi` nuevo (la lógica de esta spec) y, en `EnrollmentService.enroll`,
  la inscripción pendiente nace validada si coincide.
- **Registro propio con código de cohorte.** El viejo lo tenía y exigía estar en el padrón
  (`us/users/services/RegistrationService.java:297-300`). Sin padrón sería abrir cuentas a
  cualquiera con el código. Vuelve con la spec del padrón.
- Términos legales al activar (el viejo los exige: `us/users/invitations/staff/StaffInvitationHandler.java:219-225`),
  foto, legajo en la cuenta (acá va por cohorte), packs de permisos, login con Google.
- Suspender, reactivar o desactivar cuentas **activas**, y suspender organizaciones.
- Cuentas de plataforma y recuperar una organización que perdió a su único administrador activo
  (el viejo tenía `us/users/cli/AdminRecoveryRunner.java`).
- Pantallas. Todo se prueba contra la API.

## Reglas de negocio

"*Viejo*" es lo que hacía el sistema anterior; "*Cambia*" es lo que acá es distinto.

### Primer administrador

- *Viejo:* al arrancar, si no había administrador de plataforma activo, creaba uno con la clave del
  entorno o una generada que escribía en el log (`us/users/cli/AdminBootstrap.java:133-182`); el de
  la organización semilla exigía la clave en el entorno (`us/users/cli/TupAdminBootstrap.java:89-104`).
  Las demás organizaciones las creaba la plataforma por HTTP con una invitación al primer
  administrador; el mismo nombre corto con otro nombre, o ya tener un administrador activo, era 409
  (`us/users/services/PlatformOrganizationService.java:108-134`).
- *Cambia:* un **comando** en el servidor, con nombre corto, nombre de la organización, correo,
  nombres y apellidos. Crea la organización si no existe y el administrador `PENDING_EMAIL`, manda
  la invitación, imprime el enlace en la salida estándar (nunca en el log) y termina el proceso. No
  hay endpoint, clave de fábrica ni clave en variables de entorno.
- **No sirve si ya hay uno:** si la organización tiene un administrador activo o suspendido, el
  comando falla sin cambiar nada. También falla si la organización está suspendida, si el nombre no
  coincide con el que tiene ese nombre corto, o si el correo es de una cuenta que no es de un
  administrador.
- Con un administrador pendiente y **sin** ninguno activo: el mismo correo recibe un enlace nuevo y
  el anterior muere; otro correo (hubo un error al escribirlo) anula al pendiente y crea el nuevo.

### Quién invita a quién

- *Viejo (personal):* administrador invita administrador, gestor y docente; gestor invita gestor y
  docente (`us/users/invitations/staff/StaffInvitationPolicy.java:14-16`, `:57-59`; igual por
  configuración, `us-res/application.properties:150`); piden el permiso de invitaciones los dos
  roles (`us/users/controllers/StaffInvitationAdminController.java:53`, `:68`). Los alumnos entraban
  por padrón y código.
- *Cambia:* también se invita alumnos, porque no hay padrón.

| Quien invita | Puede invitar |
|---|---|
| Administrador | administrador, gestor, docente, alumno |
| Gestor | gestor, docente, alumno |
| Docente, alumno | nadie |

- Permiso nuevo: `identity.accounts.invite` (administrador y gestor). Además la tabla de arriba
  (rol de quien invita contra rol invitado) se revisa en un solo punto para invitar, reenviar y
  anular. Fuera de la organización propia no se ve nada (404).
- `POST /accounts` (administrador con clave inicial) queda como está. *Viejo:* igual
  (`us/users/services/UserService.java:978-1008`).

### Dominios de correo

- *Viejo:* si la organización tiene dominios permitidos, el correo tiene que ser de uno, comparado
  en minúsculas y sin la `@`; lista vacía = cualquiera
  (`us/users/InstitutionalEmailPolicy.java:40-46`). Se revisaba al invitar, al primer administrador
  (`us/users/services/WhitelistService.java:290`), al registrarse
  (`us/users/services/RegistrationService.java:287`) y **otra vez al activar**
  (`us/users/invitations/staff/StaffInvitationHandler.java:269-271`).
- Se copia: al invitar, en el comando, al reenviar y al activar, con el parámetro `PAR-26` de
  `administration`. El correo de una invitación lleva exactamente una `@`.

### Invitación y activación

- La cuenta nace al invitar, en `PENDING_EMAIL`, con una clave que nadie conoce. *Viejo:* el
  personal tenía una invitación aparte y la cuenta nacía al verificar un código
  (`StaffInvitationHandler.java:296-305`).
- El enlace lleva un token de 32 bytes al azar, **vale 7 días**, sirve **una vez** y en la base
  queda solo su hash. Abre el front: `{front}/o/{slug}/activate?token=…` (un antivirus que visita
  enlaces no lo gasta). *Viejo:* 7 días el personal
  (`us/config/StaffInvitationProperties.java:18`, `:34`), 24 h la activación del alumno
  (`us/users/services/RegistrationService.java:70`), hash y un solo enlace vivo (`:398-407`),
  enlace al front (`:420-425`). *Cambia:* sale el segundo código por correo
  (`StaffInvitationHandler.java:240-241`): el enlace ya llega solo a esa casilla.
- Al activar, la persona elige su clave (misma política que siempre). Si no la cumple, o el dominio
  ya no está permitido, el enlace no se gasta. Alumno → pendiente de curso; el resto → activa. No
  deja sesión abierta: después entra normal. *Viejo:* solo activa una cuenta pendiente de email;
  usado, vencido, inventado o de otra cosa responden lo mismo (`RegistrationService.java:488-490`).
- Organización suspendida: el enlace no sirve. *Viejo:* exigía organización activa
  (`us/users/controllers/RegistrationController.java:136`).
- **Reenvío:** por quien puede invitar ese rol (`us/users/services/WhitelistService.java:772-790`);
  solo de una cuenta pendiente; anula el enlace anterior; 3 cada 15 minutos por cuenta
  (`us-res/application.properties:200-201`).
- **Reenvío por la persona:** es "olvidé mi clave". Si la cuenta está pendiente recibe la
  invitación de nuevo en vez del enlace de clave. Responde el mismo 204 exista o no, con el mismo
  límite de 3 cada 15 minutos. *Viejo:* respuesta constante y correo solo a pendientes
  (`RegistrationService.java:588-599`).
- **Anular:** la cuenta pendiente pasa a desactivada (libera el correo) y sus enlaces dejan de
  servir (`WhitelistService.java:747-758`, misma regla de rol). Sirve también para un correo mal
  escrito.
- **Correo repetido** (cuenta no desactivada en la organización): 409. Si es pendiente, el detalle
  dice que se reenvíe. No revela nada nuevo: quien invita ya lista las cuentas. En otra organización
  es otra cuenta. *Viejo:* `WhitelistService.java:256-259`.
- **Si el correo no sale:** la bandeja de `platform` reintenta 15 minutos y lo descarta. La cuenta
  queda pendiente, se ve así en el listado y se reenvía.

## Entradas y topes

| Entrada | Tope | Columna |
|---|---|---|
| correo | 255, en minúsculas y sin espacios, una sola `@` | `identity_account.email` varchar(255) |
| nombres, apellidos | 100 cada uno | varchar(100) |
| rol | uno de los cuatro, por nombre | varchar(20) |
| nombre corto | 3 a 40, `[a-z0-9-]` | varchar(40) |
| nombre de organización | 160 | varchar(160) |
| token | 100 en el pedido | se guarda el hash, varchar(64) |
| clave | 12 caracteres a 72 bytes | hash, varchar(72) |

El propósito `ACTIVATION` entra en `purpose` varchar(20). No hay tablas ni migraciones nuevas.

## Criterios de aceptación

| n.º | Criterio | Test |
|---|---|---|
| 1 | La matriz de la tabla, las 16 combinaciones | `InvitationMatrixTest` |
| 2 | Un administrador invita un docente: 201, cuenta `PENDING_EMAIL`, correo con el enlace al front; en la base queda el hash del token y no el token | `InvitacionesIT` |
| 3 | Docente y alumno reciben 403 al invitar; el gestor que invita un administrador, 403 | `InvitacionesIT` |
| 4 | Correo que ya existe, 409 sin correo nuevo; el mismo en otra organización, 201 | `InvitacionesIT` |
| 5 | Con `PAR-26` cargado, otro dominio es 400; correo con dos `@`, 400; nombre de 101, 400; de 100 y correo de 255, 201 | `InvitacionesIT` |
| 6 | Dos invitaciones a la vez al mismo correo: una 201 y la otra 409, una sola cuenta y un solo enlace | `InvitacionesIT` (hilos) |
| 7 | Antes de activar, entrar con cualquier clave es 401 `invalid-credentials` | `ActivacionIT` |
| 8 | Activar con clave válida: 204, entra; personal queda `ACTIVE`, alumno `PENDING_COURSE` | `ActivacionIT` |
| 9 | Token usado, vencido, inventado, de recuperación de clave, o de una organización suspendida: el mismo 400 `invalid-link` | `ActivacionIT` |
| 10 | Clave que no cumple, o dominio que dejó de estar permitido: 400 y el enlace sigue sirviendo | `ActivacionIT` |
| 11 | El mismo enlace dos veces a la vez: un 204 y un 400 | `ActivacionIT` (hilos) |
| 12 | Un enlace que vence mientras espera la fila no sirve | `ActivacionIT` (fila tomada por otra transacción) |
| 13 | Reenviar: 204, correo nuevo, el enlace anterior 400; la cuarta vez en 15 minutos, 429; cuenta ya activa, 409; de otra organización, 404; gestor sobre un administrador, 403 | `ReenvioIT` |
| 14 | Anular: 204, el enlace 400, el correo queda libre; sobre una cuenta activa, 409; misma regla de rol y organización | `ReenvioIT` |
| 15 | "Olvidé mi clave" de una cuenta pendiente manda la invitación y responde 204, igual que para un correo que no existe; el cuarto pedido es 429 | `ReenvioIT` |
| 16 | Reenviar contra activar, y anular contra activar, a la vez: o queda activada o queda anulada o con el enlace nuevo, nunca dos enlaces vivos ni una desactivada que entra | `ReenvioIT` (hilos) |
| 17 | El alta del primer administrador crea organización, cuenta pendiente y enlace; el enlace activa y entra como administrador | `PrimerAdministradorIT` |
| 18 | Con un administrador activo o suspendido, organización suspendida, otro nombre o correo de un no administrador: falla y no cambia nada | `PrimerAdministradorIT` |
| 19 | Repetir con el mismo correo anula el enlace anterior; con otro, anula al pendiente | `PrimerAdministradorIT` |
| 20 | Dos altas a la vez de la misma organización nueva: una organización, un administrador no desactivado y un enlace vivo | `PrimerAdministradorIT` (hilos) |
| 21 | El comando real imprime el enlace, no lo escribe en el log y termina el proceso; sin sus parámetros la aplicación arranca como siempre | A mano en `local` (evidencia de T4) |

## Para decidir por el dueño

1. **¿El comando imprime el enlace o solo lo manda por correo?** Recomiendo imprimirlo: sirve
   aunque el correo todavía no ande, y quien corre el comando ya tiene la base en la mano. A cambio,
   no prueba que la casilla sea de esa persona.
2. **¿El gestor invita alumnos? ¿El docente?** Recomiendo gestor sí, docente no (el docente entra
   con el padrón, por su cohorte).
3. **¿Alcanza para producción invitar alumnos de a uno** (se puede automatizar contra la API)?
   Recomiendo que sí para el primer uso chico, y hacer `courses-padron-e-invitaciones` antes de
   abrir a una cohorte grande.
4. **¿Términos legales antes de producción?** El viejo no dejaba crear cuentas sin aceptarlos.
   Recomiendo decidirlo ahora y, si hacen falta, especificarlos aparte antes de abrir.
5. **¿7 días para todas las invitaciones?** Recomiendo que sí (el viejo daba 24 h al alumno que se
   registraba solo, que acá no existe).

## Dudas abiertas

Las de arriba. Ninguna cambia las tareas T1 a T4 salvo la 2 (una fila de la tabla).
