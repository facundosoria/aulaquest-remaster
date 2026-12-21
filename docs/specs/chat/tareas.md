# Tareas: la sala de la cohorte y los mensajes directos

Identificador para el gate: `chat/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo. De T3
en adelante van de a una: comparten `chat/application` y `chat/api`.

Dependencias con otras specs: T3 espera a `notifications/T1` (`cohortsWhereStudent` y `staff` en
`courses.spi`). Ninguna otra spec espera a esta.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/chat/domain/rules`, sus tests unitarios
- **No puede tocar:** el resto de `chat` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `MessageText` (normaliza y acepta por categorías Unicode, `spec.md` "Mensaje"; el
  largo en caracteres después de normalizar), `PairKey` (el par ordenado de un directo; rechaza el
  mismo id dos veces), `SendLimit` (10 en 5 s: con la cuenta de los últimos 5 s, si pasa y cuánto
  falta) y `ChatAccessRules` (lee, escribe o nada según el tipo de sala, el estado de la cohorte, el
  papel o la inscripción, la cohorte activa en común y el bloqueo).
- **Listo cuando:** criterios 4 y 5 en su parte pura + `ChatAccessRulesTest` con la tabla "Quién
  puede qué" + gate en verde.
- **Evidencia:** nombres de los tests y los bordes: 2.000 sí y 2.001 no con letras, emojis (un
  carácter cada uno) y sílabas hangul; `\r\n` queda `\n`; U+0000, U+0007, U+202E, U+2066, U+200B,
  U+E000 y un sustituto suelto no; U+200D en un emoji compuesto, una tilde combinada y `<script>` sí.
  Rotura a propósito: aceptar toda la categoría de formato (pasa U+202E) y contar en unidades UTF-16
  (2.000 emojis no pasan).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/chat/domain` (menos `domain/rules`), `chat/infrastructure`,
  `db/migration/chat`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, `spi`
- **Qué hacer:** la migración con las seis tablas del plan, sus `CHECK`, únicos parciales e índices;
  las entities con `@TenantId`; `Room` sabe dar el número siguiente; los puertos en `domain/port`,
  con la sala bloqueada (`PESSIMISTIC_WRITE`) y los mensajes por `(room_id, seq)` en los dos
  sentidos.
- **Listo cuando:** `RoomTest` en verde; la aplicación arranca sobre la base vacía (Hibernate valida
  el esquema); las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d chat_message` en la base local; rotura a propósito: sacar
  `@TenantId` de una entity (falla `DataOwnershipTest`).

## T3 — Sala de la cohorte, mensajes y no leídos

- **Depende de:** T1, T2, `notifications/T1`
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), `platform/spi/error/ProblemType.java` (solo una
  sección chat nueva), tests de `chat`
- **No puede tocar:** otros módulos (`courses` e `identity` se usan por su `spi` sin cambiarlos)
- **Qué hacer:** `ChatAccess` (plan, "Enfoque"), `ChatPermissions` y su `PermissionGrants`, los dos
  tipos de error; `GET /rooms` (solo salas de cohorte por ahora), `GET /cohorts/{cohortId}/room`,
  `GET /rooms/{roomId}`, mensajes (mandar bajo bloqueo de la sala, listar por `after` y `before`),
  leído y `GET /unread`; el límite de envío.
- **Listo cuando:** criterios 1 a 10 (la parte de directos del 10 queda para T4) + la parte de salas
  del 19 + gate en verde.
- **Evidencia:** resultado de `SalaCohorteIT`, `MensajesIT` y `NoLeidosIT`; la salida de la carrera
  del 7 (números seguidos, nadie se saltea uno) y de 20 hilos escribiendo en la misma sala (tiempo
  por mensaje); con `curl` contra la app levantada en `local`: el alumno de `demo` abre la sala de su
  cohorte, manda un mensaje con `<b>hola</b>` (vuelve igual), el docente lo lee con `after` y lo
  marca leído, el contador baja; el mensaje 11 en 5 s da 429. Medir un pedido de `after` con 500
  mensajes en la sala y anotarlo en "Riesgos". Roturas a propósito: tomar el número sin bloquear la
  sala (el 7 repite o saltea un número) y no preguntar a `courses` si el alumno sigue validado (el 2
  falla).

## T4 — Directos y bloqueo

- **Depende de:** T3
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), tests de `chat`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** `POST /directs`, los directos en `GET /rooms` y en `/unread`, la regla de escritura
  con cohorte activa en común y bloqueo; `GET`, `PUT` y `DELETE /blocks` (hasta 500 por cuenta).
- **Listo cuando:** criterios 10 a 14 + la parte de directos del 19 + gate en verde.
- **Evidencia:** resultado de `DirectosIT`; con `curl` contra `demo`: dos alumnos de la cohorte
  abren un directo y se escriben; uno bloquea al otro y el siguiente mensaje da 409; el docente
  retira a uno de la cohorte y el directo queda de solo lectura; el administrador recibe 404 al pedir
  el directo. Rotura a propósito: mirar el bloqueo en un solo sentido (el 13 falla) y aceptar una
  cohorte archivada como "en común" (el 12 falla).

## T5 — Moderación de la sala

- **Depende de:** T4
- **Puede tocar:** `backend/**/chat/**` (menos `spi`), tests de `chat`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** reportar un mensaje de la sala de cohorte, listar los reportes de una cohorte,
  resolver o descartar, ocultar y restaurar un mensaje, el registro de cada acción; lo oculto sin
  texto para quien no modera ni es el autor, y fuera de los no leídos.
- **Listo cuando:** criterios 15 a 18 + gate en verde.
- **Evidencia:** resultado de `ModeracionChatIT`; con `curl` contra `demo`: un alumno reporta un
  mensaje, el docente lo ve, lo oculta con motivo y resuelve el reporte; otro alumno recibe el mensaje
  con `body: null`; el docente de solo lectura recibe 403. Rotura a propósito: devolver el texto de un
  oculto a un alumno (el 16 falla) y dejar moderar al docente de solo lectura (el 17 falla).

## T6 — Aislamiento, mapa y cierre

- **Depende de:** T5
- **Puede tocar:** tests de `chat`, `docs/mapa-funcionalidades` (archivo nuevo `chat.md` y su fila en
  el `README`)
- **No puede tocar:** código de producción (si hace falta, se avisa y se anota acá)
- **Qué hacer:** `AislamientoChatIT` completo con dos organizaciones (criterio 19); la entrada del
  mapa: sala de la cohorte, directos, bloqueo, no leídos, moderación, qué es de solo lectura y cómo
  se prueba en `local`.
- **Listo cuando:** criterio 19 + todos los anteriores siguen en verde + `git gate` en verde con el
  backend completo.
- **Evidencia:** resultado de `AislamientoChatIT`; el tiempo de `./mvnw verify -Dmodulo=chat` y del
  gate completo; rotura a propósito: sacar `@TenantId` de `ChatMessage` (fallan `DataOwnershipTest`
  y el 19).

## Resultado de las tareas

Lo que cada tarea entregó, con el test de cada criterio y la rotura a propósito que ese test atrapa.

### T1 — Reglas puras (hecha)

| Criterio o regla | Test | Rotura a propósito que lo atrapa |
|---|---|---|
| 4 (parte pura): 2.000 pasan y 2.001 no, con letras, emojis y hangul | `MessageTextTest.el_largo_se_cuenta_en_caracteres`, `los_emojis_cuentan_uno_aunque_ocupen_dos_unidades_utf16` | Contar `text.length()` (unidades UTF-16): fallan los dos con "tiene como mucho 2000 caracteres" |
| 4: el largo es el de después de normalizar | `el_largo_se_cuenta_despues_de_normalizar`, `un_caracter_que_nfc_alarga_cuenta_por_lo_que_se_guarda` | Contar antes de normalizar |
| 4: vacío o solo espacios, 400 | `vacio_o_solo_espacios_es_400`, `solo_marcas_no_es_un_mensaje` | Quitar la comprobación de "algo escrito" |
| 5 (parte pura): control, `U+202E`, `U+200B`, uso privado y sustituto suelto, 400 | `MessageTextTest.rechaza_lo_que_no_esta_en_la_lista` (25 formas), `el_texto_con_un_caracter_prohibido_se_rechaza_en_cualquier_lugar`, y el barrido `ningun_caracter_de_control_formato_privado_o_sin_asignar_esta_en_la_lista` sobre todo Unicode | Aceptar la categoría de formato entera: fallan 11 casos (pasa `U+202E`, `U+200B`, `U+2066`…) y el barrido |
| 5: `<script>`, emoji con `U+200D`, tilde combinada y `data:text/html,…` pasan igual | `MessageTextTest.acepta_y_devuelve_igual_como_texto` | Rechazar `<` o `data:` |
| `\r\n` y `\r` quedan `\n`; NFC | `los_saltos_de_linea_quedan_como_n`, `pasa_a_nfc_y_no_recorta` | — |
| El unificador solo une | `el_unificador_solo_vale_entre_dos_caracteres_que_no_son_espacio` | Aceptar `U+200D` siempre |
| 11 (parte pura): el par ordenado, en cualquier orden; el mismo id dos veces, 400 | `PairKeyTest` | Ordenar con `UUID.compareTo` (con signo): fallan `el_menor_va_primero_como_ordena_postgresql` y `un_par_desordenado_o_repetido_no_se_construye` |
| 8 (parte pura): 10 en 5 s | `SendLimitTest` | Cambiar `< MAX` por `<= MAX`: fallan tres |
| Topes de id propio, motivo, comentario y notas en el largo máximo | `ChatLimitsTest` | — |
| "Quién puede qué" (1 a 3, 11 a 14, 17 en su parte pura) | `ChatAccessRulesTest` (estado de la cohorte × papel, y el directo según cohorte en común y bloqueo) | Dejar moderar a todo el personal (también al de solo lectura): fallan dos |

Decisiones que la spec no daba: `plan.md`, "Decisiones al implementar". Corregida en `plan.md` una afirmación
falsa de la spec ("NFC nunca alarga": `U+0958` pasa a dos caracteres).
