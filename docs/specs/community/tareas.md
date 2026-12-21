# Tareas: foros, preguntas y moderación de la cohorte

Identificador para el gate: `community/T<n>`. T1 y T2 no dependen entre sí y pueden ir en paralelo.
De T3 en adelante van de a una: comparten `community/application` y `community/api`.

Dependencias con otras specs: ninguna hacia adelante (usa `courses.spi` e `identity.spi`, que ya
están). `notifications/T6` espera a T4 y T5 de esta spec (los eventos). `testsupport/PostgresTestConfiguration.java`
lo tocan varias specs de la ola B: cada tarea solo suma un `@Bean` y no cambia los que ya están.

Todas las tareas pueden, además, anotar en `docs/remaster/PLAN.md` §11 y §12 y en este archivo
(`AGENTS.md`, "Cómo se trabaja" n.º 2). Cada criterio de "Listo cuando" se entrega con el nombre del
test que lo cubre y al menos una rotura a propósito que ese test atrapa (`criterio-sin-test`,
`docs/fallos.md`).

## T1 — Reglas puras y el conversor de Markdown

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/community/domain/rules`, sus tests unitarios, `backend/pom.xml` (solo
  sumar commonmark-java y, con alcance `test`, jsoup)
- **No puede tocar:** el resto de `community` (T2 trabaja en paralelo en `domain` e `infrastructure`)
- **Qué hacer:** `CommunityMarkdown` (Markdown → HTML seguro y extracto de texto plano, plan
  "Enfoque"), `TagNames` (normalizar, clave, largo después de normalizar, sin repetir, hasta 5),
  `ContentLimits` (título, cuerpo, comentario, foro, descripción, motivo, notas, contando
  caracteres) y `VoteRules` (qué deja un voto nuevo sobre el que había: suma, retira, invierte).
- **Listo cuando:** criterios 12 a 14 y la parte pura del 4 (`CommunityMarkdownTest`,
  `TagNamesTest`, `ContentLimitsTest`, `VoteRulesTest`) + gate en verde (completo: toca el `pom`).
- **Evidencia:** nombres de los tests; la lista de formas de romper el criterio 12 con el resultado
  de cada una; los bordes: título 10 y 255 sí, 9 y 256 no; cuerpo 30.000 sí y 30.001 no (también con
  emojis, que cuentan uno); etiqueta de 50 después de normalizar sí, también en hangul y con `İ`, 51
  no. Rotura a propósito: comparar el esquema sin pasar a minúsculas (pasa `JaVaScRiPt:`) y quitar
  `escapeHtml` (pasa `<script>`).

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `CommunityMarkdown`, `TagNames`, `ContentLimits`, `VoteRules` en
  `community/domain/rules`; commonmark-java 0.33.0 (y jsoup solo para tests) en el `pom`.
  - Tests: criterio 12 → `CommunityMarkdownTest.ninguna_forma_de_romperlo_deja_contenido_activo` (36 formas; decía 23, lo vio la revisión,
    una por fila, todas las de la spec más variantes con sangría, mayúsculas, entidades y referencias) y
    `el_html_del_autor_se_muestra_como_texto`; 13 → `los_enlaces_permitidos_llevan_rel` y
    `un_enlace_fuera_de_la_lista_deja_solo_el_texto`; 14 →
    `el_extracto_de_un_cuerpo_de_30000_caracteres_es_texto_plano_de_hasta_200`; la parte pura del 4 →
    `ContentLimitsTest.el_titulo_de_una_publicacion_va_de_10_a_255`,
    `el_cuerpo_llega_a_30000_y_no_mas_tambien_con_emojis`, `TagNamesTest.cincuenta_silabas_hangul_pasan_y_cincuenta_y_una_no`,
    `cincuenta_con_i_mayuscula_con_punto_pasan_y_cincuenta_y_una_no`, `VoteRulesTest`.
  - Roturas (corridas): `escapeHtml(true)` → `false` falla 9 casos (`el_html_del_autor_se_muestra_como_texto` y
    8 de `ninguna_forma_de_romperlo…`); comparar el esquema sin `toLowerCase` → falla
    `el_esquema_se_compara_sin_mayusculas`.
  - Una sola salida: la regla de qué enlaces valen se escribe con el analizador de commonmark y una lista de
    esquemas permitidos (`http`, `https`, ruta `/…`); no hay expresiones regulares buscando lo prohibido.
  - Gate: verde, 136 s (completo: toca el `pom`).

## T2 — Datos y entities

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/community/domain` (menos `domain/rules`), `community/infrastructure`,
  `db/migration/community`, tests unitarios de las entities
- **No puede tocar:** `domain/rules` (T1), `api`, `application`, `spi`
- **Qué hacer:** la migración con las nueve tablas del plan, sus `CHECK`, únicos e índices; las
  entities con `@TenantId`; `Post` sabe cerrarse, reabrirse, bloquearse, desbloquearse, ocultarse y
  aceptar una respuesta; los puertos en `domain/port`, con publicación y respuesta bloqueadas
  (`PESSIMISTIC_WRITE`).
- **Listo cuando:** `PostTest` en verde; la aplicación arranca sobre la base vacía (Hibernate valida
  el esquema); las reglas de arquitectura pasan + gate en verde.
- **Evidencia:** nombres de los tests; `\d community_post` en la base local; rotura a propósito:
  sacar `@TenantId` de una entity (falla `DataOwnershipTest`).

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `V202612192600__community_nucleo.sql` (las nueve tablas, `CHECK`
  de largos y estados, único `community_report_pending_key`, índices del listado); entities `Forum`, `Post`,
  `Answer`, `Comment`, `Tag`, `PostTag`, `Vote`, `Report`, `ModerationAction`, todas con `@TenantId`; puertos
  en `domain/port` y repositorios `Community*Repository`; `CommunityRowLocking` bloquea con una consulta
  `@Lock` y relee con `refresh`.
  - Tests: `PostTest` (12); la aplicación arranca sobre la base vacía (Hibernate valida el esquema) y las
    reglas de arquitectura pasan. `\d community_post` guardado en
    `D:\dev-cache\tmp\community\d-community_post.txt` (19 columnas, `CHECK` de título 10–255, cuerpo 1–30.000,
    comentarios 0–100; tres índices).
  - Rotura: sacar `@TenantId` de `Post` → falla `DataOwnershipTest.toda_entity_es_de_una_organizacion_o_se_declara_global`.
  - Gate: verde, 136 s.

## T3 — Acceso, permisos y foros

- **Depende de:** T1, T2
- **Puede tocar:** `backend/**/community/**` (menos `spi`), `platform/spi/error/ProblemType.java`
  (solo una sección community nueva), tests de `community`
- **No puede tocar:** otros módulos (`courses` e `identity` se usan por su `spi` sin cambiarlos)
- **Qué hacer:** `CommunityAccess` (plan, "Enfoque"), `CommunityPermissions` y su
  `PermissionGrants`, los tres tipos de error, `GET /cohorts/{cohortId}` y los endpoints de foros.
- **Listo cuando:** criterios 1 a 3 + la parte de foros del 21 + gate en verde.
- **Evidencia:** resultado de `ComunidadIT` y `CommunityAccessTest` (la tabla "Quién puede qué" con
  los permisos reales de cada rol y cada papel); con `curl` contra la app levantada en `local`: el
  docente de `demo` crea un foro, el alumno validado ve la comunidad, un alumno pendiente recibe 403,
  una cohorte en borrador da 404.

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `CommunityPermissions`, `CommunityAccess`, `CommunityPermissionGrants`,
  `CommunityService`, `ForumService`, `CommunityController`, `ForumController` y la sección `community` de
  `ProblemType` (`community-read-only`, `post-not-open`, …).
  - Tests: criterio 1 → `ComunidadIT.el_alumno_validado_ve_su_comunidad_como_miembro`,
    `un_alumno_pendiente_o_retirado_recibe_403`, `CommunityAccessTest`; 2 →
    `ComunidadIT.una_cohorte_en_borrador_o_dada_de_baja_no_tiene_comunidad`; 3 →
    `el_docente_crea_un_foro_y_el_alumno_no`, `el_foro_51_de_la_cohorte_es_409`,
    `el_titulo_del_foro_llega_a_150_caracteres`, `dos_altas_que_llegan_a_la_vez_con_un_solo_lugar_dejan_pasar_una`
    (carrera con hilos); la parte de foros del 21 → `AislamientoComunidadIT`.
  - Roturas (corridas): quitar `requireWritable` al crear un foro → falla
    `con_la_cohorte_archivada_los_foros_no_se_cambian_y_se_siguen_viendo`; que el administrador entre como
    solo lectura en vez de moderador → falla `el_administrador_y_el_gestor_de_la_organizacion_entran_a_cualquier_cohorte`;
    subir el tope de 50 foros → fallan `el_foro_51_de_la_cohorte_es_409`, `un_foro_archivado_sigue_contando_para_el_tope`
    y `dos_altas_que_llegan_a_la_vez_con_un_solo_lugar_dejan_pasar_una`.
  - Gate: verde, 144 s.

## T4 — Publicaciones, respuestas, comentarios, votos y aceptar

- **Depende de:** T3
- **Puede tocar:** `backend/**/community/**`, `testsupport/PostgresTestConfiguration.java` (solo para
  registrar el oyente de prueba de `community.spi.event`), tests de `community`
- **No puede tocar:** otros módulos, `ProblemType`
- **Qué hacer:** los endpoints de publicaciones, respuestas, comentarios, votos, aceptar y
  etiquetas del plan, con los bloqueos de fila de "Enfoque"; el listado con sus tres pestañas y el
  extracto; `bodyHtml` por `CommunityMarkdown` en cada respuesta; los eventos `AnswerPosted`,
  `CommentPosted` y `AnswerAccepted` y el `package-info` de `community.spi.event`.
- **Listo cuando:** criterios 4 a 11 + la parte de publicaciones del 21 + gate en verde.
- **Evidencia:** resultado de `PublicacionesIT` y `VotosIT`; la salida de la carrera del criterio
  10 (puntaje 2); el tiempo del listado con 1.000 publicaciones y de un hilo con 100 respuestas de
  30.000 caracteres (anotarlo en "Riesgos" del plan). Con `curl` contra `demo`: un alumno pregunta
  con `[a](javascript:alert(1))` en el cuerpo, otro responde, el primero acepta; el `bodyHtml` no
  tiene el enlace. Roturas a propósito: votar sin bloquear la respuesta (el 10 pierde un voto) y
  dejar votar lo propio (el 9 falla).

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `PostService`, `AnswerService`, `CommentService`, `VoteService`,
  `ThreadGuards`, `ThreadViews`, `ContentLocks`, `CommunityFeed` (listado con Criteria), controllers de
  publicaciones, respuestas y comentarios; eventos `AnswerPosted`, `CommentPosted`, `AnswerAccepted` y el
  `package-info` de `community.spi.event`.
  - Tests: criterio 4 → `PublicacionesIT.los_bordes_de_la_pregunta_son_400`, `una_etiqueta_se_mide_despues_de_normalizar`,
    `una_etiqueta_repetida_cuenta_una_vez_y_se_cuenta_por_cohorte`,
    `dos_publicaciones_con_la_misma_etiqueta_nueva_a_la_vez_se_publican`; 5 →
    `el_hilo_muestra_la_respuesta_con_su_comentario_y_se_publican_los_eventos`; 6 →
    `una_publicacion_cerrada_no_recibe_respuestas_pero_si_comentarios_y_votos`,
    `una_publicacion_bloqueada_no_recibe_respuestas_comentarios_ni_votos`; 7 →
    `el_comentario_101_de_una_publicacion_es_409`, `el_comentario_101_de_una_respuesta_es_409_y_cada_una_tiene_su_tope`,
    `dos_comentarios_a_la_vez_con_un_solo_lugar_dejan_pasar_uno`; 8 →
    `el_autor_edita_y_borra_su_respuesta_y_su_comentario_y_los_demas_reciben_403`,
    `lo_borrado_no_aparece_en_el_listado_ni_en_el_hilo`; 9 → `VotosIT.votar_una_respuesta_ajena_la_sube_la_retira_y_la_invierte`,
    `votar_lo_propio_es_409`, `el_voto_es_1_o_menos_1`; 10 →
    `VotosIT.muchos_votos_a_la_vez_sobre_una_respuesta_y_una_publicacion_no_pierden_ninguno` (`dos_votos_a_la_vez…`
    se sacó después de la revisión: era el mismo caso con dos votantes en vez de ocho); 11 →
    `VotosIT.quien_pregunto_acepta_una_respuesta_ajena_y_se_publica_el_evento`,
    `aceptar_otra_reemplaza_a_la_anterior_y_aceptar_la_misma_la_quita_sin_avisar`,
    `aceptar_la_propia_es_409_y_otro_alumno_o_un_docente_reciben_403`; 12 a 14 → los de T2 más
    `PublicacionesIT.el_extracto_del_listado_es_texto_plano_de_hasta_200_caracteres`; la parte de
    publicaciones del 21 → `AislamientoComunidadIT.las_publicaciones_de_otra_organizacion_no_se_ven_ni_se_escriben`.
  - Hora y valores compartidos después del bloqueo: `HoraDespuesDelBloqueoComunidadIT` (15 casos, con
    transacciones reales: respuesta, comentario, voto, aceptación, edición y alta de publicación contra el
    bloqueo de la publicación, de la respuesta, del foro y de la cohorte).
  - Roturas (corridas): bloquear sin releer (`refresh`) → fallan 8 casos de `HoraDespuesDelBloqueoComunidadIT`; tomar la
    hora de la respuesta antes del bloqueo → fallan
    `la_hora_de_una_respuesta_es_de_despues_de_esperar_la_publicacion` y `…_la_cohorte`; votar sin bloquear la
    respuesta → fallan los dos de carrera del criterio 10; votar lo propio sin pedir
    `requireNotOwn` → falla `votar_lo_propio_es_409`; ignorar el foro archivado → fallan 2 de `PublicacionesIT`.
  - Gate: verde, 167 s.

## T5 — Moderación, sello docente y reportes

- **Depende de:** T4
- **Puede tocar:** `backend/**/community/**`, tests de `community`
- **No puede tocar:** otros módulos, `ProblemType`, `testsupport/PostgresTestConfiguration.java`
- **Qué hacer:** los endpoints de moderación, validación, reportes y registro de moderación del plan;
  lo oculto fuera de los listados y visible para su autor y los moderadores; los eventos
  `ContentValidated`, `ContentHidden`, `ReportCreated` y `ReportResolved`.
- **Listo cuando:** criterios 15 a 20 + gate en verde.
- **Evidencia:** resultado de `ModeracionIT`, `ReportesIT` y `SoloLecturaIT`; con `curl` contra
  `demo`: un alumno reporta, el docente ve el reporte, oculta el contenido con motivo y resuelve el
  reporte; el autor ve su contenido marcado como oculto y otro alumno ya no lo ve; el docente de solo
  lectura recibe 403 al moderar. Roturas a propósito: dejar moderar al docente de solo lectura (el 16
  falla) y mostrar lo oculto en el listado al autor (el 15 falla).

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `ModerationService`, `ReportService`, `ModerationDetails`,
  `ModerationController`, `ReportController`; los eventos `ContentValidated`, `ContentHidden`, `ReportCreated`,
  `ReportResolved` (con `ReportOutcome`) en `community.spi.event`; `RowLocks.lockReports` y los puertos de reportes
  y registro.
  - Tests: criterio 15 → `ModeracionIT.el_docente_oculta_una_respuesta_la_ve_su_autor_marcada_y_restaurarla_la_muestra`,
    `ocultar_pide_motivo_de_hasta_500_y_restaurar_no_lo_pide`,
    `una_publicacion_oculta_sale_del_listado_y_del_hilo_menos_para_su_autor_y_el_personal`,
    `un_comentario_oculto_sale_del_hilo_menos_para_su_autor_y_el_personal`; 16 →
    `ModeracionIT.modera_el_personal_con_papel_y_el_administrador_y_el_gestor_de_la_organizacion`,
    `quien_no_es_de_la_comunidad_no_modera`; 17 →
    `ReportesIT.reportar_un_comentario_con_OTHER_pide_descripcion_y_repetirlo_es_409`,
    `cada_miembro_tiene_un_reporte_pendiente_por_cosa_y_resuelto_vuelve_a_poder_reportar`,
    `la_descripcion_del_reporte_llega_a_500_caracteres`, `no_se_reporta_lo_que_quien_reporta_no_puede_abrir`;
    18 → `ReportesIT.resolver_con_notas_publica_el_evento_y_pide_notas`, `la_lista_de_reportes_es_de_quien_modera`,
    `resolver_uno_cierra_los_demas_pendientes_sobre_lo_mismo`; 19 →
    `ModeracionIT.el_docente_valida_una_respuesta_y_la_publicacion_y_el_sello_se_publica_una_vez`; 20 →
    `SoloLecturaIT` (3 casos: el alumno no escribe y lee, nada se modera y el registro se lee, el foro archivado no
    frena la moderación); el registro de moderación →
    `ModeracionIT.el_registro_lo_ve_quien_modera_y_el_docente_de_solo_lectura`; cerrar, bloquear y desbloquear →
    `ModeracionIT.cerrar_reabrir_bloquear_y_desbloquear_siguen_las_reglas_del_viejo`.
  - Operaciones idempotentes, con su carrera (una fila, un evento, el segundo pedido no deja nada):
    `ReportesIT.dos_reportes_iguales_a_la_vez_dejan_uno_solo` y
    `dos_resoluciones_de_reportes_distintos_de_lo_mismo_no_se_traban` (8 rondas: el orden de los bloqueos); ocultar,
    validar y resolver lo mismo dos veces, con los casos de transacción retenida de abajo
    (`una_moderacion_que_espera_la_publicacion_mientras_se_oculta_es_409`,
    `un_sello_que_espera_la_respuesta_mientras_otro_la_valida_no_deja_otra_linea`,
    `una_resolucion_que_espera_el_reporte_mientras_lo_resuelve_otro_es_409`). Después de la revisión se sacaron
    `ModeracionIT.dos_ocultar_a_la_vez…`, `dos_validaciones_a_la_vez…` y `ReportesIT.dos_resoluciones_del_mismo_reporte_a_la_vez…`:
    probaban con hilos lo mismo que esos tres, que son deterministas.
  - Hora y valores compartidos después del bloqueo (`HoraDespuesDelBloqueoComunidadIT`, 9 casos nuevos):
    `una_moderacion_que_espera_la_publicacion_mientras_se_oculta_es_409`,
    `cerrar_que_espera_la_publicacion_mientras_se_bloquea_es_409`, `la_hora_de_una_moderacion_es_de_despues_de_esperar`,
    `una_moderacion_que_espera_mientras_se_borra_lo_moderado_es_404`,
    `un_sello_que_espera_la_respuesta_mientras_otro_la_valida_no_deja_otra_linea`,
    `un_reporte_que_espera_la_cohorte_mientras_se_archiva_es_409`, `la_hora_de_un_reporte_es_de_despues_de_esperar_la_cohorte`,
    `una_resolucion_que_espera_el_reporte_mientras_lo_resuelve_otro_es_409`,
    `la_hora_de_una_resolucion_es_de_despues_de_esperar_el_reporte`.
  - Roturas (corridas): dejar moderar al docente de solo lectura → falla
    `modera_el_personal_con_papel_y_el_administrador_y_el_gestor_de_la_organizacion` (el 16); mostrar lo oculto solo
    al personal en el listado → falla `una_publicacion_oculta_sale_del_listado_y_del_hilo_menos_para_su_autor_y_el_personal` (el 15);
    tomar la hora antes del bloqueo → falla `la_hora_de_una_moderacion_es_de_despues_de_esperar`; no releer el
    reporte → falla `una_resolucion_que_espera_el_reporte_mientras_lo_resuelve_otro_es_409`; no cerrar los demás
    pendientes → fallan `resolver_uno_cierra_los_demas_pendientes_sobre_lo_mismo` y
    `dos_resoluciones_de_reportes_distintos_de_lo_mismo_no_se_traban`; el sello siempre "cambia" → fallan
    `dos_validaciones_a_la_vez_dejan_una_sola_linea_y_un_solo_evento` (ya no está; ver arriba) y
    `el_docente_valida_una_respuesta_y_la_publicacion_y_el_sello_se_publica_una_vez`, y también
    `un_sello_que_espera_la_respuesta_mientras_otro_la_valida_no_deja_otra_linea` (corrido otra vez después de la
    revisión); ocultar sin pedir motivo → falla
    `ocultar_pide_motivo_de_hasta_500_y_restaurar_no_lo_pide`; moderar sin pedir la cohorte activa → falla
    `SoloLecturaIT.con_la_cohorte_archivada_nada_se_modera_y_el_registro_y_los_reportes_se_leen`; reportar sin
    mirar que la publicación se vea → falla `no_se_reporta_lo_que_quien_reporta_no_puede_abrir`; volver no único el
    índice `community_report_pending_key` → falla `dos_reportes_iguales_a_la_vez_dejan_uno_solo`.
    **Sin falla, a propósito:** sacar la pregunta previa `existsBy…` o el `catch` del único en `ReportService.report`
    no rompe ningún test, cada uno por separado, porque el otro y el manejador global (`GlobalExceptionHandler`, 409
    para cualquier violación de integridad) dan el mismo 409: lo que protege es el índice, y esa rotura sí falla.
  - Cambios contra el plan y contra el viejo: ver `plan.md`, "Diferencias" (T5).
  - Gate: verde, 187 s (backend completo 178 s).

## T6 — Aislamiento, mapa y cierre

- **Depende de:** T5
- **Puede tocar:** tests de `community`, `docs/mapa-funcionalidades` (archivo nuevo `comunidad.md` y
  su fila en el `README`)
- **No puede tocar:** código de producción (si hace falta, se avisa y se anota acá)
- **Qué hacer:** `AislamientoComunidadIT` completo con dos organizaciones (criterio 21); la entrada
  del mapa: foros, preguntas, votos, moderación, reportes, qué es de solo lectura y cómo se prueba en
  `local`.
- **Listo cuando:** criterio 21 + todos los anteriores siguen en verde + `git gate` en verde con el
  backend completo.
- **Evidencia:** resultado de `AislamientoComunidadIT`; el tiempo de `./mvnw verify -Dmodulo=community`
  y del gate completo; rotura a propósito: sacar `@TenantId` de `Post` (fallan `DataOwnershipTest` y
  el 21).

- **Entregado** (sonnet-5.5-alto, 2026-12-21): `AislamientoComunidadIT` completo (3 casos); `docs/mapa-funcionalidades/comunidad.md` y su
  fila en el `README`. Sin código de producción en T6.
  - Tests: criterio 21 → `AislamientoComunidadIT.la_comunidad_y_los_foros_de_otra_organizacion_no_se_ven_ni_se_cambian`
    (T3), `las_publicaciones_de_otra_organizacion_no_se_ven_ni_se_escriben` (T4) y
    `la_moderacion_el_sello_y_los_reportes_de_otra_organizacion_no_se_ven_ni_se_resuelven` (T6): 404 para el
    administrador, el gestor, el docente y el alumno de la otra organización, y lo ajeno queda como estaba (ni
    oculto, ni validado, ni línea en el registro, el reporte sigue pendiente).
  - Rotura: sacar `@TenantId` de `Post` → falla `DataOwnershipTest.toda_entity_es_de_una_organizacion_o_se_declara_global`
    y fallan dos casos de `AislamientoComunidadIT`; **estos dos fallan al armar (409 al guardar la publicación,
    porque nadie rellena `organization_id`), no en la comprobación de aislamiento**: el que atrapa la pérdida del
    filtro es `DataOwnershipTest`.
  - Tiempos: `./mvnw verify -Dmodulo=community` 85 s (184 unitarios + 117 de integración); `git gate` completo 179 s.
  - Las tareas que quedan en otras specs siguen valiendo: `notifications/T6` usa `contentId`, `moderationActionId` y
    `reportId` de los eventos, que están. Sí cambia lo que recibe: `ReportResolved` sale una vez por cada reporte que
    cierra una resolución (ver `plan.md`, "Diferencias", T5), y `ContentValidated` solo al dar el sello.
  - Gate: verde, 179 s.

## Después de la revisión independiente (2026-12-21)

Corrector: opus-5.5-alto. Informe en `D:\dev-cache\tmp\corr-3\informe.md`. Cada test se escribió primero y se vio
fallar con el código de antes (`antes-a1.log`, `antes-a1a2.log`, `antes-b1.log` en esa carpeta).

- **A1, bloqueante** (`carrera-sin-bloqueo`): editar, ordenar y archivar un foro no lo bloqueaban y guardaban la
  fila entera; una edición o un orden a la vez que un archivo lo desarchivaba. Ahora `ForumService` toma el foro
  `FOR UPDATE` y lo relee (`RowLocks.lockForum`), u ordena con todos los de la cohorte bloqueados en el orden de
  su id (`RowLocks.lockForumsOf`); después la cohorte y la hora (orden de `RowLocks`, `plan.md` "Riesgos").
  - Tests, con transacciones reales: `HoraDespuesDelBloqueoComunidadIT.editar_un_foro_a_la_vez_que_se_archiva_no_lo_desarchiva`
    y `reordenar_los_foros_a_la_vez_que_se_archiva_uno_no_lo_desarchiva`. Fallaban los dos con
    "el segundo pedido no pisa el archivo: expecting true but was false"; también fallaba la hora del archivo
    (de antes de esperar). Pasan.
  - Contra la app (`s8.py` de la revisión): antes `archived = f` y publicar 201; ahora `archived = t` en las dos
    variantes y publicar 409.
  - El resto de `community`: cada escritura de publicación, respuesta, comentario, voto, moderación y reporte ya
    pasaba por `ContentLocks` o `lockReports` (bloqueo y `refresh`); lo que se guarda sin bloqueo propio es
    nuevo (una etiqueta, un voto, un reporte, una línea del registro) o se guarda bajo el bloqueo de lo que lo
    contiene. No había otra.
- **A2** (`carrera-sin-bloqueo`): la spec dice que con la cohorte archivada toda escritura es 409, así que se
  corrigió el código. `CommunityAccess.resolveForWrite` toma la cohorte para compartir también para el personal,
  con `courses.spi.CohortMemberships.confirmOpen` (spi nuevo, autorizado por el coordinador; `PLAN.md` §11
  n.º 183). Si la cohorte ya estaba archivada al leerla, no cambia nada (el servicio decide 403 o 409, como
  antes).
  - Tests: `HoraDespuesDelBloqueoComunidadIT.un_voto_del_personal_que_espera_la_cohorte_mientras_se_archiva_es_409`
    y `un_foro_que_espera_la_cohorte_mientras_se_archiva_no_se_crea` (fallaban: el pedido no esperaba la
    cohorte); `courses.ConfirmarAbiertaIT` (3 casos).
  - Contra la app (`s7.py` de la revisión): antes el archivo no esperaba el voto del docente (0,0 s) y el voto
    confirmaba después; ahora espera 3,1 s, igual que con el alumno, y el voto queda antes del archivo.
- **A3** (`comentario-que-miente`): el código cumple la spec (votar y aceptar alternan, criterios 9 y 11); se
  corrigió el mapa (`comunidad.md`, "Cuidados"), que decía que dos votos iguales a la vez dejan una fila. El test
  que fija lo que hace el código ya existía:
  `VotosIT.el_mismo_voto_pedido_dos_veces_a_la_vez_deja_el_puntaje_igual_a_la_suma_de_los_votos`.
- **B1** (enum por su número): ver `docs/specs/market/tareas.md`. Contra la app: moderar con `"action": 0`,
  `"0"` o `1` y reportar con `"reason": 0` dan 400 `validation-error`; con `"HIDE"`, 200.
- **Tiempo** (`PLAN.md` §6, sin probar lo mismo dos veces): se sacaron cuatro tests de hilos que repetían un caso
  determinista de transacción retenida (`VotosIT.dos_votos_a_la_vez…`, `ModeracionIT.dos_ocultar_a_la_vez…`,
  `dos_validaciones_a_la_vez…`, `ReportesIT.dos_resoluciones_del_mismo_reporte_a_la_vez…`), y los cinco casos de
  la hora de `HoraDespuesDelBloqueoComunidadIT` retienen la fila 50 ms y no 2 s (con la hora tomada antes del
  bloqueo, los cinco siguen fallando: `mut-hora.log`; sin el `dos_validaciones…`, el sello que siempre
  "cambia" lo atrapa `un_sello_que_espera…`: `mut-sello.log`). `HoraDespuesDelBloqueoComunidadIT` pasó de
  16,5 s (24 casos) a 7,0 s (28 casos); el tiempo dentro de los tests de `community`, de 49 s a 42 s (236 tests).
  `./mvnw verify -Dmodulo=community`: 75 s de reloj (74 s en la revisión: lo que se ahorró se va en el arranque y
  en los casos nuevos).
- Gate: `git gate --agente=opus-5.5-alto --tarea=community/T6`, verde, 176 s ("backend completo" 166 s).
- Las tareas que quedan siguen valiendo. `market` tiene el mismo hueco que A2 (publicar o editar una oferta
  contra el archivo de la cohorte) y podría usar `confirmOpen`; no se tocó.
