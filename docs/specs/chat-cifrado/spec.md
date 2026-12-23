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
- Un valor sin el prefijo es texto de antes y se devuelve como está (`MessageCipher.java:35-36`).
- Al arrancar reescribía lo que no estuviera con la clave activa (`cht/message/crypto/MessageEncryptionBackfill.java:89`).

## Qué se quiere lograr

Lo que se guarda de un mensaje es ilegible sin la clave de la instalación, y un valor tocado o cambiado de lugar se
nota. La API del chat no cambia.

## Qué se cifra y qué no

| Dato | Decisión |
|---|---|
| `chat_message.body` | **Se cifra.** Es el único lugar donde queda el texto de un mensaje |
| Comentario del reporte, notas de la resolución y motivo de ocultar (`chat_report.comment`, `resolution_notes`, `chat_moderation_action.reason`) | No. No copian el mensaje (apuntan a él por id): son lo que escribe quien reporta o modera. Puede citar el mensaje a mano: pregunta para el dueño. El viejo cifraba el contenido del mensaje (`MessageContentEncryption.java:97`) |
| Vistas previas, avisos, eventos | No hay: la lista de salas no trae texto y `chat.spi` está vacío |
| Auditoría de moderación | Guarda acción, motivo, actor e ids; nunca el texto |
| Logs | No llevan el texto ni la clave: un descifrado fallido anota solo el id del mensaje |
| `client_message_id` | No: es un identificador del cliente, no texto del mensaje |

## Qué se pierde y qué no protege

- **Se pierde** buscar o filtrar por texto desde la base (consultas, índices, soporte con SQL). Hoy ningún endpoint
  busca texto; una búsqueda futura se hace en la aplicación, descifrando.
- **No protege** de quien tiene el servidor, la memoria del proceso, las variables de entorno o la clave; ni de quien
  usa la API con una sesión que puede leer la sala.
- **No oculta** quién escribió a quién, cuándo, cuántas veces ni el largo aproximado del texto.
- Quien puede escribir en la base puede **borrar** filas, ocultarlas o volver a poner un valor anterior de la misma
  fila; el cifrado no lo detecta. No puede leer, inventar ni mover un mensaje sin que se note.
- **Perder una clave** es perder para siempre lo escrito con ella.
- Con un nonce al azar, una clave sirve hasta 2^32 mensajes (NIST SP 800-38D): mucho antes se rota. Un id de clave no
  se reusa con otra clave.

## Fuera de alcance

- Reescribir lo ya guardado (en claro o con una clave anterior), como el backfill del viejo: el remaster arranca con la
  base vacía (`PLAN.md` §2). Sin eso, una clave no se puede retirar mientras queden mensajes suyos.
- Cifrar los reportes y la moderación; los mensajes al tutor (son de `ai`).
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
7. Dado un mensaje guardado en claro antes de esta spec, entonces en `local` y `test` se lee igual; fuera de ellos, se
   lee como no disponible.

## Dudas abiertas

Ninguna que frene.
