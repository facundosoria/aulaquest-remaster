# Segundo factor y recuperación

Segunda spec del piloto de `identity` (`docs/remaster/PLAN.md` §10). Sigue a `identity-entrar`.

## Problema

Con la spec anterior se entra con email y clave y nada más. Falta lo que protege y lo que rescata
una cuenta: el código por correo al entrar, el freno a quien prueba claves, y la forma de recuperar
o cambiar una clave. En el sistema viejo todo eso se apoya en Redis y en el servicio de
notificaciones, que acá no existen.

## Qué se quiere lograr

- Quien entra confirma con un código de seis dígitos que le llega por correo, si el segundo factor
  está prendido.
- Quien prueba claves contra una cuenta queda frenado, cada vez por más tiempo.
- Quien olvidó la clave la recupera con un enlace que le llega por correo.
- Quien tiene sesión cambia su clave, y quien recibió una clave inicial no puede hacer otra cosa
  hasta cambiarla.
- Los demás módulos reciben una forma de mandar correo.

## Fuera de alcance

- **Activación de cuenta por correo.** En el núcleo ninguna cuenta nace pendiente de email (las
  crea un administrador, activas). Va con la spec de registro e invitaciones, que es la que crea
  cuentas pendientes. El enlace de un solo uso de esta spec ya sirve para eso.
- Dispositivos de confianza ("recordar este equipo"), TOTP con aplicación, buzón secundario, código
  de emergencia del administrador, login con Google.
- Plantillas de correo con diseño, asuntos por idioma y la bandeja de salida con reintentos: llegan
  con `notifications`. Acá los correos son texto.
- Bloqueo por IP: en el sistema viejo lo hacía el gateway.
- Cuentas de plataforma.

## Reglas de negocio (tomadas del sistema viejo, salvo donde dice "cambia")

**Segundo factor por correo**

- Se pide después de validar la clave y el estado de la cuenta, nunca antes.
- El código tiene seis dígitos, vale 5 minutos y sirve una sola vez.
- Cinco códigos equivocados matan el desafío: hay que volver a entrar.
- Además, como en el sistema viejo, una cuenta tiene cinco códigos equivocados por hora, sumando
  todos sus desafíos. Gastados, cada desafío nuevo aguanta un solo error. Entrar con el código
  correcto devuelve los cinco. (Al principio el contador era solo del desafío; la revisión mostró
  que así cada login traía cinco errores nuevos: unos cien códigos por hora en vez de veinticinco.)
- Código equivocado, vencido, ya usado o desafío desconocido responden lo mismo.
- Se puede pedir otro código para el mismo desafío. Se mandan como mucho 5 códigos cada 15 minutos
  por cuenta (contando el del login), para que quien robó una clave no inunde el buzón del dueño.
- En la base se guarda un hash con clave del código (HMAC), no el código. *Cambia:* antes iba en
  claro en Redis. Un hash sin clave de seis dígitos se invierte probando el millón de valores.
- **Interruptor:** una propiedad lo prende o lo apaga para toda la instalación. Prendido por
  defecto; apagado en el perfil `local` y en los tests. Una organización puede forzarlo o apagarlo
  por su cuenta (ver "Dudas abiertas").

**Bloqueo por intentos**

- Se cuentan los intentos de entrar por organización y email: 5 cada 15 minutos. El sexto bloquea.
- El bloqueo crece: 30 segundos, 1 minuto, 2 minutos… hasta 15 minutos. La cuenta de bloqueos se
  olvida 24 horas después del último.
- Bloqueado responde 429 y dice cuántos segundos faltan. Mientras dura, ni la clave correcta entra.
- Entrar bien (sin estar bloqueado) borra el contador y los bloqueos.
- Se cuenta también contra emails que no existen: si no, el bloqueo delataría cuáles existen.

**Clave olvidada**

- Pedir el enlace responde siempre lo mismo, exista o no el email.
- El enlace lleva un token de 32 bytes al azar, vale 15 minutos y sirve una vez. Pedir otro anula
  el anterior. En la base queda solo su hash.
- Lo recibe cualquier cuenta que no esté desactivada, también una suspendida: cambiar la clave no
  la habilita a entrar.
- La clave nueva cumple la política (12 caracteres, 72 bytes, no común). Si no la cumple, el
  enlace no se gasta.
- Al cambiarla se cierran todas las sesiones de la cuenta, se apaga la obligación de cambiar la
  clave y se le avisa por correo.
- Tres pedidos cada 15 minutos por organización y email.

**Cambio de clave con sesión**

- Pide la clave actual. La nueva no puede ser la misma y cumple la política.
- Cierra todas las sesiones, también la actual: hay que volver a entrar. Se avisa por correo.
- **Clave inicial:** una cuenta marcada para cambiar la clave solo puede ver quién es, cambiar la
  clave y salir. Cualquier otro pedido responde 403 con un tipo propio.

**Correo**

- Mandar un correo no frena ni hace fallar la operación que lo pide: sale aparte. Así una
  respuesta no tarda distinto según exista o no la cuenta.
- En `local` los correos van a una casilla de desarrollo que se ve en el navegador.
- Fuera de `local`, el correo sale cifrado (STARTTLS) o no sale: lleva códigos y enlaces para
  entrar. El log de un correo que no salió no guarda la dirección.

## Criterios de aceptación

**Segundo factor**

1. Dada una organización con el segundo factor prendido, cuando un usuario entra con email y clave
   correctos, entonces recibe 202 con el id del desafío y su email enmascarado, ninguna cookie, y
   le llega un correo con un código de seis dígitos.
2. Dado ese desafío, cuando manda el código correcto, entonces recibe lo mismo que un login sin
   segundo factor: 200, sus datos y las dos cookies. El código no sirve una segunda vez.
3. Dado un código equivocado, vencido o un desafío que no existe, entonces recibe el mismo 400
   (`invalid-code`). Al quinto código equivocado el desafío deja de servir aunque después mande el
   correcto.
4. Dado un desafío abierto, cuando pide otro código, entonces le llega uno nuevo y el anterior deja
   de servir. Al pedir el sexto código en 15 minutos recibe 429.
5. Dado el segundo factor apagado (perfil `local` y tests), cuando entra, entonces recibe la sesión
   directa, como en la spec anterior.
6. Dada una clave equivocada o una cuenta suspendida, entonces no se manda ningún correo.

**Bloqueo**

7. Dados cinco intentos de entrar con la clave equivocada, cuando llega el sexto, entonces recibe
   429 (`too-many-attempts`) con los segundos que faltan, también si la clave es la correcta.
8. Pasado el bloqueo, cuando entra con la clave correcta, entonces entra y el contador vuelve a
   cero.
9. Dado un email que no existe, entonces el sexto intento también recibe 429.
10. Cada bloqueo dura el doble que el anterior, con tope de 15 minutos; 24 horas sin bloqueos y
    vuelve a 30 segundos.

**Clave olvidada**

11. Dado un email, exista o no en la organización, cuando pide recuperar la clave, entonces recibe
    el mismo 204. Si existe, le llega un correo con un enlace.
12. Dado el token del enlace, cuando manda una clave nueva válida, entonces puede entrar con la
    nueva y no con la vieja, sus sesiones abiertas dejan de servir y le llega un aviso.
13. Dado un token usado, vencido, inventado o anulado por un pedido posterior, entonces recibe el
    mismo 400 (`invalid-link`).
14. Dada una clave nueva que no cumple la política, entonces recibe 400 y el mismo enlace sigue
    sirviendo.
15. Al cuarto pedido en 15 minutos para el mismo email recibe 429.

**Cambio de clave**

16. Dado un usuario con sesión, cuando cambia la clave con la actual correcta, entonces recibe 204,
    las cookies se borran, sus sesiones dejan de servir y entra con la nueva.
17. Dada la clave actual equivocada recibe 401 (`invalid-credentials`); dada una nueva igual a la
    actual o que no cumple la política, 400. En ningún caso se cierra la sesión.
18. Dada una cuenta que debe cambiar la clave, cuando pide cualquier endpoint que no sea "quién
    soy", cambiar la clave o salir, entonces recibe 403 (`password-change-required`). Después de
    cambiarla y volver a entrar, pasa.

**Correo y datos**

19. Dado el perfil `local`, cuando se pide recuperar la clave de un usuario de `demo`, entonces el
    correo aparece en la casilla de desarrollo.
20. Los desafíos, enlaces y contadores vencidos se borran solos: no quedan filas para siempre.

## Dudas abiertas

Ninguna que frene. Resueltas por la opción más conservadora y anotadas en `PLAN.md` §11 para que
el dueño las revise:

- **El segundo factor se puede forzar o apagar por organización** (un dato de la organización, sin
  endpoint todavía). Hizo falta para probar el flujo con el interruptor general apagado en los
  tests sin arrancar Spring una segunda vez. En producción todas quedan "según la instalación".
- **La activación por correo sale de esta spec** (ver "Fuera de alcance").
- **El login responde 202 cuando falta el código**, en vez del 200 con otros campos del sistema
  viejo: así el 200 siempre significa "ya entraste".
- **Los correos salen por SMTP directo** hasta que exista `notifications`.
