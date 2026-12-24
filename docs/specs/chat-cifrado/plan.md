# Plan: chat cifrado

## Enfoque

`AES/GCM/NoPadding` del JDK, sin bibliotecas nuevas, con un nonce de 12 bytes al azar por mensaje y etiqueta de 128
bits. La entity `Message` cifra al insertar y descifra al cargar, por un oyente de JPA que usa un puerto del dominio
(`MessageSeal`); el resto del módulo sigue trabajando con el texto.

## Contratos

- HTTP: no cambia.
- Columna nueva `chat_message.body_sealed varchar(10740)`; `body` pasa a admitir nulo y queda solo para lo anterior.
  Exactamente una de las dos tiene valor.
- Valor: `v1:{idDeClave}:{base64(nonce | cifrado | etiqueta)}`.
- Datos autenticados: `chat_message|{organización}|{sala}|{id}|{número}|{autor}`.
- Variables: `AULAQUEST_CHAT_ENCRYPTION_KEYS` (`id:base64,...`, 32 bytes cada una; id de 1 a 32 letras, números o `-`)
  y `AULAQUEST_CHAT_ENCRYPTION_ACTIVE_KEY`.
- Clave de desarrollo: la de `application-local.yml` y `application-test.yml`. Sus 32 bytes son texto; se rechaza
  cualquier clave que sea texto UTF-8 (también una contraseña puesta como clave) salvo que haya perfiles activos y
  todos sean `local` o `test`. Una de ceros se rechaza siempre.

- T3: columnas `comment_sealed`, `resolution_notes_sealed` y `reason_sealed`, `varchar(2740)`; datos autenticados
  `chat_report.{columna}|{organización}|{reporte}|{mensaje}|{quién reportó}` (las notas suman `|{quién resolvió}`) y
  `chat_moderation_action.reason|{organización}|{registro}|{mensaje}|{quién moderó}|{acción}`.

## Qué se toca

| Parte | Cambio |
|---|---|
| `chat/domain/port`, `chat/infrastructure` | puerto, cifrado, configuración |
| `chat/domain`, `chat/application` | la entity guarda cifrado |
| `db/migration/chat` | una migración nueva |
| `application*.yml`, `backend/README.md` | las dos variables |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 2, 3, 4, 5 | `AesGcmMessageSealTest` (T1) |
| 1, 2, 4, 6, 7 | `CifradoChatIT`, `MessageSealingTest` (T2) |
| 8 | `CifradoChatIT`, `ClavesUsadasIT` (T2) |
| 9 | `CifradoModeracionIT`, `ModerationSealingTest` (T3) |
| 10 | `HistorialModeracionIT`, `ModerationOpeningTest` (T4) |

## Riesgos

- Un revert del código después de la migración no falla al arrancar: muestra los cifrados con `body` nulo, da 500 al
  reintentar uno y vuelve a guardar en claro (spec, "Qué se pierde y qué no protege"). Volver atrás de verdad pide una
  migración que devuelva el texto, con la clave.
- Una instalación que actualiza sin las variables no arranca (a propósito).
