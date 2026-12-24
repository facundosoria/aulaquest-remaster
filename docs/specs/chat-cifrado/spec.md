# Chat: el texto de los mensajes, cifrado en la base

Es el `chat-cifrado` que la spec del chat deja para antes de producción (`docs/specs/chat/spec.md`, "Fuera de
alcance" n.º 1). Ruta del sistema viejo: `cht/` es
`services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/chat/`.

## Problema

El remaster guarda el texto de los mensajes en claro (`chat_message.body`): quien lee la base, una copia de seguridad o
un volcado lee las conversaciones, también los directos, que por la aplicación no lee nadie más que sus dos cuentas.

Lo que hacía el viejo:

- AES-256-GCM, con el valor guardado `enc:v1:{clave}:{base64(nonce|cifrado|etiqueta)}` (`cht/message/crypto/MessageCipher.java:38`, `:47`).
- Claves `id:base64` por entorno y una activa para escribir; sin la activa no arranca (`MessageCipher.java:80-88`,
  `services/notifications/notificaciones/src/main/resources/application.yml:333-339`).
- El valor atado a su mensaje: id y canal como datos autenticados (`cht/message/crypto/MessageContentEncryption.java:79-81`).
- Lo que no se puede descifrar se lee "[mensaje no disponible]" y no rompe la consulta (`MessageContentEncryption.java:36`, `:107-124`).
- Cada fallo se anotaba con el id y la causa y se contaba en `chat.encryption.decrypt.failures`
  (`MessageContentEncryption.java:27`, `:55-56`, `:115-118`).
- Un valor sin el prefijo es texto de antes y se devuelve como está (`MessageCipher.java:35-36`).
- Al arrancar reescribía lo que no estuviera con la clave activa (`cht/message/crypto/MessageEncryptionBackfill.java:89`).

## Qué se quiere lograr

Lo que se guarda de un mensaje es ilegible sin la clave de la instalación, y un valor tocado o cambiado de lugar se
nota. La API del chat no cambia.

## Qué se cifra y qué no

| Dato | Decisión |
|---|---|
| `chat_message.body` | **Se cifra.** Es el único lugar donde queda el texto de un mensaje |
| Comentario del reporte, notas de la resolución y motivo de moderación (`chat_report.comment`, `resolution_notes`, `chat_moderation_action.reason`) | **Se cifran** (T3), cada uno atado a su organización, columna, fila y mensaje. Son texto libre sobre alumnos y pueden citar el mensaje. El viejo cifraba el contenido del mensaje (`MessageContentEncryption.java:97`); estos es de más |
| Vistas previas, avisos, eventos | No hay: la lista de salas no trae texto y `chat.spi` está vacío |
| Auditoría de moderación | Guarda acción, motivo, actor e ids; nunca el texto |
| Logs | En INFO, los de la aplicación no llevan el texto ni la clave: un descifrado fallido anota ids y motivos. **Con `org.springframework.web` en DEBUG sí sale el texto** que se manda (`Read ... to [SendMessageRequest[..., body=...]]`, y lo mismo el comentario, las notas y el motivo), como antes del cifrado: no se prende en producción |
| `client_message_id` | No: es un identificador del cliente, no texto del mensaje |

## Qué se pierde y qué no protege

- **Se pierde** buscar o filtrar por texto desde la base (consultas, índices, soporte con SQL). Hoy ningún endpoint
  busca texto; una búsqueda futura se hace en la aplicación, descifrando.
- **El motivo de ocultar ya no se ve con SQL.** `chat_moderation_action.reason` es su única copia; se ve con el
  historial de moderación (criterio 10).
- **No protege** de quien tiene el servidor, la memoria del proceso, las variables de entorno o la clave; ni de quien
  usa la API con una sesión que puede leer la sala.
- **No protege quién puede leer.** Quien escribe en la base puede cambiar las dos cuentas de un directo
  (`chat_room.account_low` y `account_high`) por otra, y esa cuenta lee el texto descifrado por la API. Lo mismo vale
  para cualquier dato que decide el acceso.
- **No oculta** quién escribió a quién, cuándo, cuántas veces ni el largo aproximado del texto.
- Quien puede escribir en la base puede **borrar** filas, ocultarlas o mostrarlas (`hidden`), cambiar la hora
  (`sent_at`) o volver a poner un valor anterior de la misma fila; el cifrado no lo detecta. No puede descifrar el
  valor mirando la base, inventar un texto ni mover uno de fila sin que se note.
- **Volver atrás el código cuesta caro.** El anterior arranca igual sobre la base migrada: los mensajes cifrados le
  llegan con `body` nulo (que en el contrato es "oculto"), reintentar uno de ellos da 500 y lo nuevo se guarda **en
  claro**; al volver a subir, fuera de `local` eso queda como no disponible y no hay herramienta para recuperarlo. Lo
  mismo con las dos versiones andando a la vez. Con los reportes: el código anterior muestra vacíos los comentarios y
  las notas cifrados (parece que no hubo comentario) y guarda **en claro** las notas y los motivos nuevos.
- **Perder una clave** es perder para siempre lo escrito con ella.
- En un reporte, quien escribe en la base puede cambiar sin que se note: el **motivo elegido** (`chat_report.reason`),
  la **sala** y la **cohorte**, el estado y las horas. No entran en lo autenticado. Quién resolvió entra en las notas,
  no en el comentario, que se cifra antes de que alguien resuelva.
- La **sala** de un registro de moderación no está en lo cifrado. Quien escribe en la base puede cambiar a la vez la
  sala del registro y la de su mensaje, y el historial de esa otra cohorte muestra el motivo (el mensaje no: su sala sí
  entra en lo cifrado). Sumarla pide cambiar el formato de lo ya guardado.
- Con un nonce al azar, una clave sirve hasta 2^32 mensajes (NIST SP 800-38D): mucho antes se rota. Un id de clave no
  se reusa con otra clave.

## Cómo se entera el operador

- Cada transacción que encuentra mensajes ilegibles deja **una** línea de error, con la cantidad por motivo (falta la
  clave, y su id; no se autentica; sin cifrar) y hasta 10 ids de mensaje.
- La métrica `chat.encryption.decrypt.failures`, etiquetada por motivo. Hoy no se ve desde afuera: actuator solo
  publica `health`, que no cambia (un mensaje tocado no tiene que marcar caída a la aplicación).
- Al arrancar, un aviso si hubo escritura con una clave que ya no está configurada. Sale de `chat_key_use` (los ids de
  las claves que estuvieron activas), no de recorrer los mensajes: eso sería leer la tabla entera, de todas las
  organizaciones, con SQL nativo. Puede avisar de una clave que estuvo activa sin que se escribiera con ella.

## Fuera de alcance

- Reescribir lo ya guardado (en claro o con una clave anterior), como el backfill del viejo: el remaster arranca con la
  base vacía (`PLAN.md` §2). Sin eso, una clave no se puede retirar mientras queden mensajes suyos.
- Los mensajes al tutor (son de `ai`) y los reportes de `community`.
- Guardar las claves en un gestor de claves o leerlas de un archivo.

## Criterios de aceptación

1. Dado un mensaje enviado, entonces en la base su texto no está en claro, la API lo devuelve igual, y dos mensajes con
   el mismo texto se guardan distintos.
2. Dado un valor cifrado copiado a otra fila, sala u organización, o tocado, entonces no se descifra.
3. Dado un arranque sin claves, con una mal formada (que no sean 32 bytes en Base64), de ceros o sin la activa, o
   con la clave de desarrollo cuando los perfiles activos no son solo `local` o `test`, entonces la aplicación no
   arranca, y el error nombra la propiedad sin mostrar ningún valor, ni en parte.
4. Dada una clave nueva activa y la anterior todavía configurada, entonces lo anterior se sigue leyendo y lo nuevo se
   escribe con la nueva.
5. Dado el mensaje más largo (2.000 emojis) y el id de clave más largo (32), entonces el valor cifrado entra en la
   columna.
6. Dado un mensaje que no se puede descifrar, entonces la lista responde 200 con los demás, y ese llega como
   "[mensaje no disponible]", nunca el valor guardado.
7. Dado un mensaje, un comentario o unas notas guardados en claro antes de esta spec, entonces en `local` y `test` se
   leen igual; fuera de ellos, se leen como no disponibles (la fila no se borra ni se cambia).
8. Dada una lectura con mensajes ilegibles, entonces queda una línea con la cantidad y el motivo, sin texto ni clave,
   y sube la métrica; al arrancar sin una clave que se usó, queda un aviso con su id.
9. Dado un comentario, unas notas o un motivo, entonces no quedan en claro y la API no cambia; copiados a otra fila,
   columna, mensaje u organización, o cambiado quién reportó, quién moderó o qué hizo (y en las notas, quién resolvió), no se abren; el largo máximo (500) entra; y uno ilegible llega como "[mensaje no
   disponible]" sin impedir resolver el reporte.
10. Dado quien modera la cohorte, entonces ve el registro de moderación de su sala, de lo más nuevo a lo más viejo y
   paginado (hasta 100): acción, cuándo, quién, el mensaje, el reporte si lo hubo y el motivo o las notas. Un alumno, un
   docente de solo lectura o de otra cohorte reciben 403, y otra organización 404. Un motivo ilegible llega como
   "[mensaje no disponible]" sin impedir ver el resto, y deja la línea de log del criterio 8. Un registro cuyo mensaje
    no es de su sala no muestra el mensaje ni el motivo.

## Dudas abiertas

Ninguna que frene.

Respondida por el dueño (2026-12-24): quiere un endpoint para ver el historial de moderación del chat, con el motivo de
ocultar. Es la tarea T4 (`tareas.md`); no entra en T3.
