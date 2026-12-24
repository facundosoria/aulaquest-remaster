# Tareas: chat cifrado

## T1 — El cifrado y sus claves

- **Depende de:** ninguna
- **Puede tocar:** `docs/specs/chat-cifrado/`, `chat/domain/port`, `chat/infrastructure`, `application*.yml` (main y test),
  `backend/README.md`, tests nuevos de `chat`
- **No puede tocar:** tests existentes, migraciones existentes
- **Riesgo:** alto (datos personales, arranque de la aplicación)
- **Qué hacer:** puerto `MessageSeal`, AES-256-GCM, configuración y arranque que falla sin clave.
- **Listo cuando:** criterios 2 a 5 + `git gate` en verde.
- **Evidencia:** criterios 2 a 5 `comprobado` con `AesGcmMessageSealTest`. Rotura y test que cae: nonce fijo
  (`..._dos_veces`), sin datos autenticados (`con_otro_contexto_o_tocado_no_se_abre`), escribir con otra clave que la
  activa (`el_mensaje_mas_largo...`), aceptar claves de texto fuera de `local`
  (`una_clave_de_texto_solo_vale_en_local_y_en_los_tests`). Arranque real sin perfil, sin claves y con la de
  desarrollo: no arranca, nombra `aulaquest.chat.encryption.keys` y la clave no sale en el log. Gate de `00c09af7`
  verde (424 s).

## T2 — Los mensajes se guardan cifrados

- **Depende de:** T1
- **Puede tocar:** `chat/domain`, `chat/application`, `db/migration/chat` (nueva), tests nuevos de `chat`,
  `docs/mapa-funcionalidades/chat.md`, `docs/specs/chat/spec.md` (solo la referencia), `docs/remaster/PLAN.md` §11
- **No puede tocar:** tests existentes, migraciones existentes, contrato HTTP
- **Riesgo:** alto (migración de datos)
- **Qué hacer:** columna `body_sealed`, cifrar al insertar y descifrar al cargar.
- **Listo cuando:** criterios 1, 2, 4, 6 y 7 + `git gate` en verde + la app en `local` con `curl` y la fila en la base.
- **Evidencia:** criterios 1, 2, 4, 6 y 7 `comprobado` con `CifradoChatIT` y `MessageSealingTest`. Rotura y test que
  cae: guardar en claro (`en_la_base_no_queda_el_texto...`), atar solo el número (`un_valor_copiado...`,
  `una_fila_movida...`), devolver el valor guardado al fallar (`..._no_disponible...`), comparar el reintento con el
  aviso (`una_clave_que_no_esta...`), columna de 2.000 (`el_mensaje_mas_largo...`), leer en claro siempre
  (`MessageSealingTest`). App en `local`: un mensaje mandado con `develop` se lee después de migrar; los nuevos quedan
  como `v1:dev:...` con `body` nulo; el valor de una fila copiado a otra llega como "[mensaje no disponible]" con 200.
  Correcciones de la revisión (criterio 8 y menores 5 y 6) `comprobado`: sin la línea, una por mensaje, sin métrica,
  sin la restricción de las columnas o sin la organización en el contexto cae un test de `CifradoChatIT`; sin el aviso
  de arranque, sin anotar la clave o si la revisión frenara el arranque, uno de `ClavesUsadasIT`. App en `local`
  reiniciada con otra clave: avisa `[dev]` al arrancar, la lectura deja una línea y `health` sigue `UP`.

## T3 — Cifrar los reportes y la moderación (antes de producción)

- **Depende de:** T2
- **Puede tocar:** `chat` y una migración nueva
- **Riesgo:** alto (datos personales, migración)
- **Qué hacer:** cifrar `chat_report.comment`, `chat_report.resolution_notes` y `chat_moderation_action.reason`, con
  cada valor atado a su fila y a su columna. Las notas al resolver se guardan dos veces (reporte y acción) y en el
  reporte se escriben en una actualización, no al insertar.
- **Listo cuando:** ninguno queda en claro, la API no cambia y `git gate` en verde.
- **Evidencia:** criterio 9 `comprobado` con `CifradoModeracionIT` y `ModerationSealingTest`. Cae un test al sacar del
  contexto la columna, la fila, el mensaje, la organización, quién reportó, quién resolvió (notas), quién moderó o qué hizo, al no cifrar las notas al actualizar o el motivo, al
  devolver el valor guardado, no avisar, leer en claro siempre, achicar la columna o sacar la restricción. Nada busca,
  ordena ni filtra por estas columnas, y ningún otro módulo guarda copia (`chat.spi` vacío, sin eventos). Las
  sentencias del README, ejecutadas contra la base de la app en `local`. `git gate` `comprobado`: las dos
  aserciones de `ModeracionChatIT` que leían `chat_moderation_action.reason` en claro ahora lo descifran, con permiso
  del dueño (`AGENTS.md`, "Cómo se trabaja" n.º 13).
- **Revisión, vuelta 1:** la rotura "devolver el valor guardado" figuraba como probada y en la primera corrida no se
  había aplicado. Repetida aparte: caen dos tests de `CifradoModeracionIT`.

## T4 — Ver el historial de moderación (pedida por el dueño)

- **Depende de:** T3
- **Puede tocar:** `chat`
- **Riesgo:** alto (permisos, texto sobre alumnos)
- **Qué hacer:** `GET /api/v1/chat/cohorts/{cohortId}/moderation-actions`: el registro de `chat_moderation_action` de
  las salas de la cohorte, del más nuevo al más viejo. Lo ve quien ya puede ver los reportes de esa cohorte, con las
  mismas reglas y los mismos errores; un alumno, nunca. Paginado, con el mismo tope de página que los reportes. De cada
  registro: la acción, cuándo, quién moderó, el mensaje, el reporte si lo hubo y el motivo o las notas. Un motivo que
  no se puede descifrar llega como "[mensaje no disponible]", sin impedir ver el resto.
- **Listo cuando:** los casos anteriores tienen test y `git gate` está en verde.
- **Evidencia:** criterio 10 `comprobado` con `HistorialModeracionIT` y `ModerationOpeningTest`. Cae un test al no exigir
  la moderación de la cohorte, no descifrar al cargar, leer en claro siempre, cambiar el orden, no avisar de un motivo
  ilegible, ocultarle el texto al moderador, no filtrar por sala o no mirar la sala del mensaje.
- **Pendiente:** índice por organización, sala y fecha en `chat_moderation_action` (pide migración).
