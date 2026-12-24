# Identity-términos: aceptar los términos legales

**Estado: aprobada por el dueño (2026-12-24),** con las respuestas de "Preguntas para el dueño". Función n.º 6 de las que
faltan. Sigue a `docs/specs/identity-altas/` (decisión 4) y a `docs/specs/identity-cuentas/`.

Rutas del sistema viejo: `us/` es `services/users/src/main/java/ar/edu/utn/frc/tup/p4/usersservice/` y `us-mig/` es
`services/users/src/main/resources/db/migration/`.

**Esta spec no trae ningún texto legal.** El texto lo da el dueño. El sistema viejo tiene uno escrito en una migración
(`us-mig/V130__seed_terms_v1_0_0_final_text.sql`); no se copia: si es el que vale, lo carga un administrador.

## Problema

Hoy se crean y se activan cuentas sin que la persona acepte ninguna condición de uso, y no queda constancia de nada. El
sistema viejo lo pedía al activar la cuenta. Si la institución lo necesita, hay que tenerlo antes de abrir: después, a
quien ya entró hay que pedírselo igual.

## Qué hacía el viejo

**El texto y sus versiones**

- Una versión pasaba por borrador, programada, vigente y retirada; había una sola vigente y una sola programada
  (`us-mig/V107__terms_versions.sql`). Lo publicado no se borraba.
- El texto era **uno por rol y por idioma**, con un resumen de cambios por idioma; los cuatro roles eran obligatorios en
  el idioma base (`us/users/services/TermsVersionService.java:627-642`).
- Al programar se elegían dos fechas: desde cuándo rige y, **opcional**, desde cuándo es obligatoria para quien ya estaba
  (`us/users/entities/TermsVersion.java:118-133`). Entre dos versiones tenían que pasar 7 días, configurables
  (`us/users/services/TermsVersionService.java:257-263`). Una tarea por minuto la ponía vigente
  (`us/users/services/TermsVersionActivationJob.java:92-140`).
- Era un texto para toda la plataforma: al final el permiso de publicarlo quedó solo en el administrador de plataforma y
  se les sacó a las organizaciones (`us-mig/V217__legal_terms_platform_only.sql`).

**Aceptar**

- Al activar la cuenta o registrarse había que mandar la versión vigente; otra se rechazaba diciendo cuál era
  (`us/users/invitations/staff/StaffInvitationHandler.java:219-225`, `us/users/services/RegistrationService.java:349-358`).
- Quien ya estaba activo quedaba frenado, **solo en las rutas del servicio de usuarios**, si **nunca** había aceptado, o si la versión vigente ya era obligatoria y no era
  la que aceptó (`us/shared/gates/AccountGateInterceptor.java:119-134`).
- La primera de esas dos condiciones se miraba antes de saber si había un texto vigente: **sin ningún texto, quien nunca
  había aceptado quedaba frenado sin nada que aceptar**, también el primer administrador. Ese nacía con la versión vigente
  ya aceptada para que la consola no le contestara 403 (`us/users/cli/AdminBootstrap.java:150-158`); si no había ninguna,
  nacía en nulo.
- **El freno no llegaba a los intentos ni a ningún otro servicio.** El portal de entrada miraba el estado de la cuenta, la
  clave inicial y la bienvenida, no los términos
  (`services/api-gateway/src/main/java/ar/edu/utn/frc/tup/p4/apigateway/filters/AccountStateGuard.java:89-103`). La pantalla
  llevaba a aceptar (`frontend/app/src/app/core/guards/gates.guard.ts:74-76`), pero el servidor seguía aceptando guardar y
  entregar.
- Frenado, podía ver sus datos (`us/users/controllers/UserController.java`, `me`), salir y cambiar la clave
  (`us/auth/controllers/AuthPrivateController.java:153-157`), leer los términos, aceptar, rechazar y ver su historial
  (`us/users/controllers/LegalController.java:146-286`).
- También se podía aceptar por adelantado la versión programada, retirar la aceptación (cerraba la sesión y dejaba frenada
  la cuenta), y anotar que se rechazó (`us/users/services/UserService.java:809-819`, `:878-894`, `:931-939`).

**La constancia:** una fila por hecho, que no se editaba: quién, qué versión, si aceptó o retiró, y cuándo
(`us-mig/V111__terms_acceptances.sql`). No guardaba la dirección IP. Aparte, un registro de lo que hacían los
administradores con las versiones (`us-mig/V127__terms_audit_log.sql`).

**Los avisos:** uno en la campana a cada cuenta activa cuando una versión se programaba, se cancelaba, se publicaba y
**llegaba a su fecha obligatoria**
(`services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/notifications/terms/TermsEventTypes.java`).

## Qué se quiere lograr

- Un administrador carga el texto que le da la institución, lo revisa y lo publica.
- Quien activa su cuenta acepta el texto vigente en ese paso.
- Quien ya estaba tiene unos días para aceptarlo. Pasado el plazo, entra pero no puede usar nada más hasta aceptar.
- Queda constancia de quién aceptó qué texto y cuándo, y ese texto se puede volver a leer siempre.
- Publicar un texto nunca deja a la institución sin nadie que pueda administrarla.

### Mientras no hay ningún texto

Nada cambia: se activa y se usa todo como hoy, sin freno ni aviso. Pedir los términos contesta que no hay. **No se muestra
un texto de relleno.** *Cambia:* el viejo frenaba a quien nunca había aceptado aunque no hubiera texto.

### Quién publica y qué se publica

| Regla | Valor |
|---|---|
| De quién es el texto | De cada organización. Lo publica su administrador, nadie más |
| Cuántos textos | Uno por versión, igual para todos los roles, en español (pregunta 1) |
| Formato | Texto simple, hasta 100.000 caracteres, sin caracteres de control salvo saltos de línea y tabulaciones. La pantalla lo muestra como texto: no se interpreta HTML |
| Resumen de cambios | Hasta 1.000 caracteres, opcional en la primera versión y obligatorio desde la segunda |
| Número | 1, 2, 3… lo pone el sistema |
| Borrador | Uno por organización, lo ven y cambian solo los administradores |
| Publicado | No se edita ni se borra. Para corregirlo se publica otra versión |
| Plazo para quien ya estaba | De 7 a 90 días, 15 si no se dice nada (pregunta 2) |

*Cambia respecto del viejo:* no hay fecha futura de vigencia (se publica cuando corresponde), ni espera mínima entre
versiones: un error se corrige publicando otra enseguida. El plazo es obligatorio; el viejo permitía no poner ninguno.

### En qué momento se acepta

| Quién | Cuándo |
|---|---|
| Quien activa su cuenta (invitado, por la lista del curso o primer administrador) | En ese paso, junto con la clave. Es la versión más nueva, aunque esté en plazo. Sin aceptar no se activa, y el enlace sigue sirviendo |
| Quien ya tiene la cuenta activada | Desde que se publica puede aceptar. Vencido el plazo, tiene que hacerlo para seguir |
| Un administrador creado con clave inicial | Cambia la clave primero y después acepta, si el plazo venció |
| Suspendido que se reactiva, o quien vuelve después de meses | Al entrar, si le falta |
| El administrador que publica | En el mismo pedido de publicar |

**Cuándo falta aceptar.** Se miran las versiones posteriores a la última que la persona aceptó (todas, si no aceptó
ninguna). Si hay alguna, le falta aceptar, y **la fecha que vale es la más cercana de ellas**: esa se le muestra, y vencida
esa queda frenada. Así, publicar la 3 no perdona a quien nunca aceptó la 2. Se acepta siempre la última, no una por una.

### Qué sigue andando sin aceptar

Entrar, renovar la sesión y salir; ver los datos propios (dicen que falta aceptar); cambiar la clave; leer los términos;
aceptar; y ver las aceptaciones propias. **Todo lo demás que pide sesión contesta 403 `terms-not-accepted`**, también para
el administrador. Un endpoint nuevo nace frenado: el que tiene que andar lo dice.

*Cambia:* el freno del viejo alcanzaba solo al servicio de usuarios; acá alcanza a toda la aplicación.

**El intento que ya estaba abierto se puede terminar.** El alumno frenado puede verlo, guardar sus respuestas y entregarlo,
**solo si es suyo y sigue abierto**, y nada más: ni empezar otro, ni ver los demás, ni la corrección, ni usar el tutor. El
reloj sigue corriendo, y frenarlo ahí le podía costar la nota y una vida. Entregado o vencido, queda frenado como cualquiera.
Un intento sin hora de cierre se puede seguir sin aceptar: es lo único que podrá hacer.

Los endpoints públicos no pasan por el freno, y está bien así: el corrector entra con su propia credencial, así que lo
entregado se sigue corrigiendo, y la vuelta de GitHub se autoriza con su propio código. Pedir la conexión con GitHub sí se
frena.

### Que nadie se quede afuera

1. Vencido el plazo, un administrador entra y acepta, como cualquiera: nunca necesita a otro.
2. Quien publica acepta en el mismo pedido y en la misma transacción. Si eso falla, no se publica.
3. El plazo mínimo es de 7 días: nadie queda frenado en el acto.
4. Recuperar a un administrador y crear el primero siguen siendo comandos del servidor y no pasan por el freno.
5. Si algo sale mal, quien opera el servidor puede **apagar la exigencia** con una variable y reiniciar. No borra versiones
   ni aceptaciones; al prenderla vuelve a regir.

### La constancia

Por cada aceptación: cuenta, versión, fecha y hora, y en qué paso (activar, con la sesión, o publicar). La versión guarda
el texto exacto, su huella, quién la publicó y cuándo. No se guarda la dirección IP, como en el viejo.

No se edita ni se borra, tampoco al dar de baja la cuenta. No tiene vencimiento: dura lo que dure la fila de la cuenta, que
hoy no se borra nunca (pregunta 3). Si después se hace la función de anonimizar, esa spec decide qué queda.

## Fuera de alcance

1. Escribir, corregir o traducir el texto. Varios idiomas y un texto por rol (pregunta 1).
2. Decir si la institución está obligada a tenerlo, y la edad de los alumnos: es de la institución.
3. Retirar la aceptación, y anotar que alguien la rechazó (pregunta 4).
4. Aceptar por adelantado: con el plazo no hace falta, se acepta desde que se publica.
5. Avisar por correo, y el segundo aviso del viejo al llegar la fecha obligatoria: en ese momento ya se lo dice cada
   pantalla. Programar y cancelar no existen acá.
6. Traer las aceptaciones del sistema viejo: eran de otro texto. Va con la migración de datos.
7. Anonimizar o descargar los datos de una persona.
8. El consentimiento de la aplicación de escritorio para prácticos (`clients/`): es otro texto y otro momento.
9. Las pantallas.

## Criterios de aceptación

**Sin texto**

1. Sin versiones publicadas, activar anda igual que hoy, nadie recibe `terms-not-accepted`, y leer los términos es 200 con
   la versión nula. Con solo un borrador, lo mismo: el borrador no lo ve nadie que no sea administrador.

**Publicar**

2. El administrador guarda un borrador, lo publica aceptándolo, y queda como versión 1 con el texto idéntico, también con
   saltos de línea, tildes y emojis. Otro rol, 403. Una organización no ve ni publica lo de otra.
3. Texto vacío, con un carácter de control o de más de 100.000 caracteres, resumen de más de 1.000 o faltante desde la segunda versión, plazo de 6 o
   91 días, o publicar sin aceptar: 400 y no se publica. Uno de 100.000 caracteres hangul entra.
4. Dos administradores que publican a la vez dejan una sola versión; el otro recibe 409. Publicar un borrador que cambió
   desde que se leyó: 409. Repetir el pedido: 409, sin una versión más. **Si Ana leyó un borrador, Bruno lo descartó y
   guardó otro, y Ana publica, es 409** y no sale el texto de Bruno; tampoco repitiendo un pedido viejo cuando ya hay otro
   borrador. Cambiarlo o descartarlo sigue la misma regla.
5. Una versión publicada no se puede cambiar ni borrar por ningún endpoint, y las anteriores se siguen leyendo.

**Activar**

6. Con una versión publicada, activar mandando su número crea la cuenta activa y la constancia, juntas. Sin número o con
   uno viejo: 409 con el número vigente, la cuenta sigue pendiente y **el mismo enlace sirve después**.
7. Un enlace inventado, vencido o usado contesta lo mismo que hoy, se mande o no el número: no dice nada de los términos.
8. El primer administrador y el alumno invitado por la lista del curso pasan por la misma regla.

**Quien ya estaba**

9. Publicada con 15 días, una cuenta activa usa todo al día 14, y sus datos propios dicen qué versión le falta y desde
   cuándo es obligatoria. Al día 15 recibe 403 `terms-not-accepted`; acepta y el pedido siguiente anda, con la misma
   sesión.
10. Frenada, anda solo lo de la lista de "Qué sigue andando sin aceptar". Se recorren **todos** los endpoints con sesión que
    tiene la aplicación: los que no están exentos dan 403.
11. Aceptar una versión que no es la última: 409 con la vigente. Aceptar dos veces, también a la vez: una sola constancia y
    204 las dos.
12. Con la 2 vencida y la 3 en plazo: quien aceptó la 2 o la 3 sigue; quien aceptó solo la 1 está frenado. Con la 2
    obligatoria en 3 días y la 3 en 15, a quien aceptó solo la 1 se le muestra la versión 3 **con la fecha de 3 días**, y a
    quien aceptó la 2, con la de 15.
13. Con clave inicial por cambiar y los términos vencidos: primero se pide la clave, y nunca quedan los dos frenándose
    entre sí.

**Nadie afuera**

14. Vencido el plazo sin que nadie más haya aceptado: el que publicó administra, y otro administrador entra, acepta y
    administra, sin ayuda.
15. Si ese único administrador perdió la cuenta, el comando de recuperarlo anda, y él entra y acepta.
16. Con la exigencia apagada, nadie queda frenado y se activa sin aceptar; las versiones y constancias siguen; al prenderla
    rige de nuevo.

**Constancia y aviso**

17. Dar de baja una cuenta y la limpieza nocturna no borran sus aceptaciones ni el texto. Cada persona ve las suyas y puede
    leer el texto que aceptó.
18. El administrador ve, por versión, cuántas cuentas activadas aceptaron **esa o una posterior** y a cuántas les falta.
    Pendientes, suspendidas y dadas de baja no cuentan.
19. Al publicar, cada cuenta activada recibe un aviso en la campana, menos quien publicó; con el evento repetido, no hay
    dos. Si el aviso se pierde, el dato propio igual dice que falta.

**El intento abierto**

20. Con el plazo vencido y un intento propio abierto, el alumno lo ve, guarda una respuesta y lo entrega. No puede empezar
    otro, ni ver uno ajeno, uno suyo ya cerrado o en corrección, ni la revisión. Con el intento entregado, volver a guardar
    es 403 `terms-not-accepted`.

## Preguntas para el dueño

Ninguna frena el código. Sin el texto no se publica nada, y mientras tanto todo sigue como hoy.

**Respondidas por el dueño el 2026-12-24:** 1, un solo texto por organización, que carga su administrador; 2, 15 días;
3, la constancia se guarda mientras exista la cuenta; 4, no se puede retirar la aceptación desde la plataforma.

1. **¿Cuál es el texto, y es uno solo para todos?** Recomiendo uno solo, con una parte para docentes si hace falta. *Si no:*
   uno por rol, como el viejo; suma una tarea y hay que decidir qué pasa cuando alguien cambia de rol.
2. **¿Cuántos días tiene para aceptar quien ya usa la plataforma?** Recomiendo 15. *Si no:* se cambia al publicar, entre 7
   y 90.
3. **¿Cuánto tiempo se guarda quién aceptó?** Recomiendo mientras exista la cuenta, también dada de baja: es la prueba. *Si
   no:* la institución dice un plazo y se suma una limpieza.
4. **¿Una persona puede retirar su aceptación desde la plataforma?** Recomiendo que no: quien no está de acuerdo pide la baja
   al administrador. *Si no:* un botón que la deja frenada hasta aceptar de nuevo, como el viejo.
