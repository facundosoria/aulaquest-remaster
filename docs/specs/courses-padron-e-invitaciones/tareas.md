# Tareas: padrón, invitaciones y registro

**Preguntas 2, 4 y 5 decididas el 2026-12-24.** Identificador para el gate: `courses-padron-e-invitaciones/T<n>`. Cada tarea es un
pull request de unas 400 líneas con sus tests.

T1 y T2 no dependen de la pregunta 6: a T2 le alcanza con la primera parte de T3.

Orden: T1 y T3 (en paralelo) → T2 → T8 y T5. Con eso ya sirve sin correos (lista, y quien está queda validado). T4 y T6
esperan a T2; T7 a todas. **T2 va después de `courses-contenidos/T1`**: las dos tocan `CoursesPermissions` y
`CoursesPermissionGrants`. La fecha de cada migración tiene que ser posterior a la última de `develop` al juntar (hoy
`V202612240100`).

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo. Cada
criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que ya existen.
Los correos de los tests son de `example.com`.

## T1 — Leer el archivo

- **Depende de:** ninguna
- **Puede tocar:** `courses/domain/rules` y sus tests
- **No puede tocar:** el resto
- **Riesgo:** medio, entrada de afuera
- **Qué hacer:** `RosterCsv`: bytes → filas y errores, con las reglas de la tabla que son del archivo:
  separador, codificación, comillas, topes, fórmulas, caracteres de control, legajo y repetidas.
- **Listo cuando:** criterios 1 a 4 y 19 en lo que no toca la base ni `identity` + gate en verde.
- **Evidencia:** `RosterCsvTest`; roturas: partir por renglón sin mirar comillas, aceptar `=`, dejar pasar un
  carácter nulo.
- **Tamaño estimado:** 350 líneas.
- **Evidencia entregada (2026-12-24), `RosterCsvTest` (43 casos, `./mvnw test -Drapido=courses`):** comprobado lo del
  archivo de los criterios 1 a 4 y 19; que entre en la base y lo que contesta `identity` (correo, nombres, dominio,
  "Juan (h)", largos de 100 y 255) queda para T2 y T3. `RosterCsv.read(bytes, comprobación)`: T2 le pasa
  `problemsWith`.

  | Rotura | Test que falla |
  |---|---|
  | Cortar la fila en el salto de línea de adentro de las comillas | `un_nulo_un_control_o_un_salto_de_linea_...` |
  | Aceptar `=` | `una_celda_que_empieza_como_formula_...` |
  | Dejar pasar un nulo | `un_nulo_un_control_...` |
  | Sacar el tope de bytes; subir el de filas en 1 | `pasar_de_256_KB_...`; `entran_1000_filas_...` |
  | No componer (NFC); subir el tope del legajo en 1 | `la_cuenta_se_comprueba_...`; `el_legajo_de_30_...` |
  | Reservar el correo de una fila rechazada | `una_fila_rechazada_no_le_saca_el_lugar_...` |

## T2 — La lista: importar y ver

- **Depende de:** T1, la primera parte de T3, `courses-contenidos/T1`
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** `EnrollmentService`, otros módulos
- **Riesgo:** alto, datos personales y migración
- **Qué hacer:** tabla, importar (cada fila pasa por `StudentInvitations.problemsWith`), listar, permiso.
- **Listo cuando:** criterios 2 a 7 y 19 + probado con la app levantada + gate en verde.
- **Evidencia:** `PadronIT`; roturas: contar los 350 sin bloquear la cohorte, no preguntarle a `identity`.
- **Tamaño estimado:** 380 líneas.
- **Evidencia entregada (2026-12-24), `PadronIT`** (decisiones: `PLAN.md` §11 n.º 760 a 763):

  | Criterio | Test | Rotura que lo hace fallar |
  |---|---|---|
  | 2 | `entran_las_filas_buenas_...` | No preguntarle a `identity` |
  | 4 y 19 | `lo_que_identity_rechaza_...` | No preguntarle a `identity` |
  | 3 y el tope de 256 KB de la ruta | `el_archivo_que_no_se_entiende_...` | De lo que lee el archivo, en `RosterCsvTest` (T1) |
  | 5 | `la_lista_llega_a_350_...` | Contar sin bloquear la cohorte |
  | 6 | `subirlo_dos_veces_...` | Guardar en el ensayo; no mirar lo que ya está |
  | 7 | `carga_quien_resuelve_...`, `una_cohorte_que_se_archiva_...` | Dejar cargar a quien solo lee; no bloquear la cohorte |
  | Datos personales fuera del log | `ni_el_correo_ni_el_nombre_...` | — |

  Falta para que entre: el parche de `CohortAccessTest` (suma `courses.roster.write`), que espera al dueño.
  `ACTIVATED` en el listado queda para T4, que es la que deja filas `INVITED`.

## T8 — Agregar y borrar de a uno

- **Depende de:** T2
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** `EnrollmentService`, otros módulos
- **Riesgo:** medio, datos personales
- **Qué hacer:** `POST` y `DELETE` de una fila, con las mismas reglas y el mismo tope que importar.
- **Listo cuando:** criterios 5, 7 y 19 de a uno; borrar una fila usada es 409 + gate en verde.
- **Evidencia:** `PadronDeAUnoIT`; rotura: borrar una ya usada.
- **Tamaño estimado:** 180 líneas.
- **Evidencia entregada (2026-12-24), `PadronDeAUnoIT`** (decisiones: `PLAN.md` §11 n.º 764 a 766):

  | Criterio | Test | Rotura que lo hace fallar |
  |---|---|---|
  | 19 de a uno | `entra_normalizada_y_lo_que_no_sirve_...` | No pasar por las reglas del archivo |
  | 5 de a uno | `la_lista_llega_a_350_...` | Contar uno menos |
  | 7 de a uno | `agrega_y_borra_solo_quien_carga_...` | De los permisos, en `PadronIT` (T2) |
  | Borrar una usada es 409 | `borra_una_fila_sin_usar_...`, `una_fila_que_se_usa_...` | No mirar si está usada; borrar sin tomar la cohorte |

De la revisión: los dominios permitidos se consultan una vez por archivo (`StudentInvitations.check`,
`PadronIT.los_dominios_permitidos_se_consultan_una_vez_por_archivo`) y `RosterCsv.Row` como texto no lleva datos de la
persona (`RosterCsvTest.una_fila_escrita_como_texto_no_lleva_datos_de_la_persona`).

## T3 — `identity` invita alumnos para otro módulo

- **Depende de:** ninguna
- **Puede tocar:** `identity/spi`, `InvitationService`, `identity/domain` (exponer las reglas de `Account` sin cambiarlas,
  `AccountManagementPolicy`, la consulta de bajas por correo en `domain/port`), sus tests, `invitaciones.md` y `cuentas.md`
  del mapa
- **No puede tocar:** `courses`, qué acepta `Account`, la matriz de quién invita a quién (`InvitationPolicy`)
- **Riesgo:** alto; lectura completa
- **Qué hacer:** `StudentInvitations` como en `plan.md`: `problemsWith` con las reglas de `Account`, sin copiarlas, e
  `invite`. Van en dos pull requests:
  1. `StudentInvitations`: es lo que esperan T2, T4 y T6;
  2. quién vuelve a invitar a una dada de baja. **Es un cambio de lo que hace `develop`**, decidido por el agente el 2026-12-24 con la opción recomendada, a confirmar por el dueño
     (pregunta 6). No espera esa respuesta; si es que no, se deshace este pull request solo y lo demás queda igual.
- **Listo cuando:** la segunda parte, el criterio 22, con un docente y un alumno. La primera, las cinco respuestas, lo de `identity` del criterio 21, dos invitaciones a la vez y un solo enlace
  vivo + gate en verde.
- **Evidencia:** `InvitacionDeAlumnosIT`, `ReglasDeAlumnoTest`; roturas: no borrar el enlace anterior, no mirar las dadas
  de baja, confundir una invitación anulada con una baja. De la segunda, `VolverAInvitarIT`; rotura: dejar que el gestor
  invite a una que dio de baja un administrador.
- **Tamaño estimado:** 340 líneas la primera y 150 la segunda.

**Primera parte, comprobada el 2026-12-24.** Cada rotura se hizo a propósito y el test falló.

| Qué | Test (`InvitacionDeAlumnosIT`, salvo indicado) | Rotura |
|---|---|---|
| `INVITED` con cuenta nueva y enlace que sirve; después `ALREADY_ACTIVE` | `un_correo_sin_cuenta_crea_un_alumno_pendiente_con_un_enlace_que_sirve` | — |
| Pendiente: enlace nuevo, un solo enlace vivo, 3 cada 15 minutos (criterio 11) | `a_una_pendiente_le_cambia_el_enlace_hasta_tres_veces_cada_15_minutos` | No borrar el enlace anterior; no contar el cupo |
| `NOT_A_STUDENT` y suspendida `BLOCKED`, sin correo | `cada_cuenta_que_ya_existe_tiene_su_respuesta_y_ninguna_recibe_correo` | — |
| Criterio 21: dada de baja y anulada, por organización | `una_baja_no_vuelve_y_una_invitacion_anulada_si` | No mirar las bajas; tomar una anulada como baja |
| Criterio 19 en `identity`; `INVALID`, sin transacción, organización suspendida | `ReglasDeAlumnoTest`, `no_invita_con_datos_invalidos_sin_transaccion_ni_en_una_organizacion_suspendida` | No mirar el dominio |
| Dos invitaciones a la vez | `dos_invitaciones_a_la_vez_dejan_una_cuenta_y_un_solo_enlace` | No tomar la organización |
| Baja confirmada mientras se espera la cuenta | `una_baja_que_se_confirma_mientras_espera_la_deja_afuera` | No mirar el estado después del bloqueo |
| Un primer reenvío a mano a la vez: falla sin mandar nada y volver a llamar da `INVITED` (revisión, H1) | `un_primer_reenvio_a_la_vez_hace_fallar_invite_y_alcanza_con_volver_a_llamar` | No contar el cupo |

La revisión probó además estas roturas, y un test las atrapa: no mirar el rol; no mirar la suspensión; crear con rol
docente; que el gestor nunca pueda volver a invitar.

**Segunda parte, comprobada el 2026-12-24.** Decidido por el agente, a confirmar por el dueño (pregunta 6).

| Qué (criterio 22) | Test (`VolverAInvitarIT`) | Rotura |
|---|---|---|
| Docente dado de baja por un gestor: otro gestor lo invita | `a_un_docente_que_dio_de_baja_un_gestor_lo_vuelve_a_invitar_otro_gestor` | — |
| Docente y alumno dados de baja por un administrador: 409 al gestor | `a_quien_dio_de_baja_un_administrador_solo_lo_invita_un_administrador` | Dejar que el gestor invite igual |
| Sin actor, o quien la dio ya no es gestor | `sin_saber_quien_la_dio_o_si_ya_no_es_gestor_decide_un_administrador` | Permitir cuando no hay actor |
| Vale la última baja; una anulada no es baja | `vale_la_ultima_baja_y_anular_una_invitacion_no_es_una_baja` | Tomar la primera baja |

## T3c — `identity` dice qué alumnos ya activaron

- **Depende de:** ninguna
- **Puede tocar:** `identity/spi/AccountDirectory`, su implementación, una consulta de solo lectura en
  `identity/domain/port`, sus tests, `invitaciones.md` del mapa
- **No puede tocar:** `courses`, nada que escriba en `identity`
- **Riesgo:** alto, datos de cuentas; lectura completa
- **Qué hacer:** `activatedStudents(correos)` en la organización del hilo. Es lo que necesita el listado de la lista para
  mostrar `ACTIVATED` (criterio de `plan.md`, "Contratos"); T4 lo usa y sigue sin tocar `identity`.
- **Listo cuando:**
  - a. Devuelve los alumnos que ya activaron (sin curso, activos y suspendidos), sin mirar mayúsculas ni espacios, y
    escritos como llegaron.
  - b. No devuelve, ni distingue entre sí: sin cuenta, sin activar, personal de cualquier rol, dada de baja y de otra
    organización.
  - c. Con 350 correos contesta; con 351 falla. Vacío o con nulos, sin error.
  - d. Sin organización en el hilo, falla.
- **Evidencia:** `CuentasActivadasIT`; roturas: no filtrar por rol, contar las pendientes, sacar el tope.
- **Tamaño estimado:** 120 líneas.
- **Evidencia entregada (2026-12-24), `CuentasActivadasIT`** (decisiones: `PLAN.md` §11 n.º 767 a 769):

  | Criterio | Test | Rotura que lo hace fallar |
  |---|---|---|
  | a | `solo_los_alumnos_que_activaron_...` | No filtrar por rol |
  | b | `solo_los_alumnos_que_activaron_...` | Contar las pendientes; no filtrar por rol |
  | c | `se_preguntan_hasta_350_...` | Sacar el tope |
  | d | `se_preguntan_hasta_350_...` | — |

## T4 — Mandar las invitaciones de a poco

- **Depende de:** T2, T3, T3c (el listado muestra `ACTIVATED` con `AccountDirectory.activatedStudents`)
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** `platform`, `identity`
- **Riesgo:** alto, manda correos a personas
- **Qué hacer:** encolar y la tarea por minuto, con el tope de 20 para toda la instalación y una transacción por fila.
- **Listo cuando:** criterios 8 a 11, 20 y 21 + gate en verde.
- **Evidencia:** `InvitarPadronIT`; roturas: marcar `INVITED` en otra transacción que la cuenta, contar el tope por
  organización, dejar en cola una fila que falló.
- **Reintento (revisión de T3, H1):** ante el 409 o la `DataIntegrityViolationException` de `StudentInvitations.invite`,
  reintentar **una vez** en una transacción nueva antes de marcar la fila, con su test.
- **`ACTIVATED` (revisión de T3c):** solo se pregunta por las filas `INVITED`. En una `CANNOT_INVITE` no se muestra:
  "no se puede invitar" junto con "activó" delataría que la cuenta está suspendida. Con su test.
- **Ya inscriptos (revisión de T5):** al encolar y otra vez al enviar, saltear a quien ya tiene una inscripción en esa
  cohorte, activa o retirada: aprobar a mano no marca la fila. No hay búsqueda de cuentas por correo y T4 no toca
  `identity`: se llega desde las inscripciones de la cohorte con `AccountDirectory.findAll` y se compara el correo. Con
  su test.
- **La fila bloqueada (revisión de T5):** la tarea de envío toma la fila sin la cohorte, así que T4 lleva su propio test
  de una confirmación y un envío a la vez sobre la misma fila.
- **Tamaño estimado:** 350 líneas.
- **Evidencia entregada (2026-12-24), `InvitarPadronIT`** (decisiones: `PLAN.md` §11 n.º 820 a 828). Cada rotura se
  hizo a propósito y el test falló:

  | Criterio | Test | Rotura que lo hace fallar |
  |---|---|---|
  | 8 | `el_boton_encola_...`, `encola_quien_puede_...` | Volver a encolar una fila que ya está en cola |
  | 9, el tope | `salen_veinte_por_minuto_...`, `lo_que_otra_instancia_...`, `dos_instancias_a_la_vez_...` | Contar el tope por organización |
  | 9, sin dos invitaciones | `lo_que_falla_al_marcar_...`, `si_la_base_se_cae_...` | Marcar `INVITED` en otra transacción que la cuenta |
  | 10 | `cada_correo_recibe_lo_que_corresponde_...` | Dejar en cola una fila que falló |
  | 11 | `volver_a_invitar_..._tiene_tope`, `borrar_y_volver_a_cargar_...`, `los_avisos_de_una_persona_...` | Contar el aviso por fila; no limpiar la ventana vencida |
  | 20 | `veinte_filas_que_fallan_...` | Dejar en cola una fila que falló |
  | 21 | `con_la_cuenta_suspendida_...` | Dejar en cola una fila que falló |
  | Reintento | `ante_una_invitacion_a_mano_...`, `ante_un_choque_de_datos_...` | No reintentar |
  | `ACTIVATED` | `activada_se_muestra_solo_en_las_invitadas_...` | Preguntar por todas las filas |
  | Ya inscriptos | `quien_ya_tiene_inscripcion_..._no_se_encola_ni_se_invita` | No saltear al encolar; no saltear al enviar |
  | La fila bloqueada | `mientras_el_alumno_confirma_...`, `una_confirmacion_que_llega_...` | — |
  | n.º 827 | `si_la_cohorte_se_archiva_...`, `con_la_inscripcion_cerrada_o_llena_...` | Invitar con la inscripción cerrada |
  | n.º 822 | `lo_que_no_manda_correo_...` | Gastar lugar sin correo; marcar enviada sin correo |
  | n.º 823 | `una_falla_pasajera_...`, `una_fila_que_siempre_cae_...` | Sin reintento ni cola; cortar en la primera caída; no cortar nunca |
  | Borrar espera a la tarea | `borrar_una_fila_espera_...` | Borrar sin bloquear la fila |
  | Tope de avisos, por organización y 15 minutos | `los_avisos_se_cuentan_por_organizacion`, `el_contador_de_avisos_no_se_limpia_antes_...` | Contar solo por correo; limpiar a los 5 minutos |
  | La invitada sigue invitada; el motivo se va al inscribirse | `con_la_inscripcion_cerrada_la_ya_invitada_...` | Pasarla a `NOT_INVITED`; no limpiar al usar la fila |
  | Motivo con el tope gastado | `con_el_tope_gastado_el_docente_ve_...` | Sacar la fila de la cola sin motivo |

## T5 — Quien está en la lista queda validado

- **Depende de:** T2
- **Puede tocar:** `courses` (`EnrollmentService`, `Enrollment`, migración del `CHECK`), sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto, da acceso al curso
- **Qué hacer:** la coincidencia por correo en `enroll` y `GET enrollments/available`.
- **Listo cuando:** criterios 15 a 18 + gate en verde.
- **Evidencia:** `InscripcionConPadronIT`; roturas: validar por legajo, no mirar si la fila está usada, no publicar
  `StudentEnrolled`, sacar `requireStillStudent`.
- **Tamaño estimado:** 350 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 780 a 783). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test (`InscripcionConPadronIT`) | Rotura |
|---|---|---|
| 15 | `ve_la_cohorte_que_lo_espera_...`, `sin_legajo_en_la_lista_...` | No publicar `StudentEnrolled`; que mande el legajo escrito |
| 16 | `fuera_de_la_lista_queda_pendiente_aunque_coincida_el_legajo` | Validar por legajo |
| 17 | `una_fila_usada_..._no_se_validan_solos`, `con_la_cohorte_llena_...` | No mirar si la fila está usada; no mirar el retiro |
| n.º 782 | `con_una_inscripcion_pendiente_o_aprobada_...`, `si_el_legajo_de_la_lista_...` | Ofrecer con inscripción; ofrecer con el legajo tomado |
| 18 | `dos_confirmaciones_a_la_vez_...`, `si_deja_de_ser_alumno_mientras_confirma_...` | Sacar `requireStillStudent` |

## T6 — El registro con código

- **Depende de:** T2, T3
- **Puede tocar:** `identity` (`api`, `application`, `spi`, `AttemptLimit`), `courses` (el que implementa el
  puerto), sus tests, mapa
- **No puede tocar:** el login, `platform`
- **Riesgo:** alto, endpoint público; lectura completa
- **Qué hacer:** `POST /auth/registration` como en `plan.md`.
- **Listo cuando:** criterios 12, 13 y 14, y 21 en el registro + gate en verde.
- **Evidencia:** `RegistroPropioIT`, que compara estado, cuerpo y encabezados de todos los casos; roturas: buscar
  antes de contestar, contar solo los que están en la lista, contestar otra cosa con la cola llena.
- **Reintento (revisión de T3, H1):** ante el 409 o la `DataIntegrityViolationException` de `StudentInvitations.invite`,
  reintentar **una vez** en una transacción nueva antes de dar el pedido por fallado, con su test.
- **Tamaño estimado:** 380 líneas.
- **Evidencia entregada (2026-12-24), `RegistroPropioIT`** (decisiones: `PLAN.md` §11 n.º 829 y 850 a 853):

  | Criterio | Test | Rotura que lo hace fallar |
  |---|---|---|
  | 12, la misma respuesta | `todos_los_casos_reciben_la_misma_respuesta` | Contestar otra cosa con la cola llena |
  | 12, antes de buscar | `la_respuesta_sale_antes_de_buscar_nada` | Buscar antes de contestar |
  | 13 | `quien_esta_en_la_lista_..._un_solo_enlace_...` | — |
  | 13 y 21 | `fuera_de_la_lista_suspendida_o_dada_de_baja_...` | De las cuentas, en `InvitarPadronIT` (T4) |
  | 14 | `el_cuarto_pedido_..._es_429_...` | Contar solo los que están en la lista |
  | Reintento y el log sin correo | `ante_un_choque_al_invitar_reintenta_...` | De la tarea de envío, en `InvitarPadronIT` |
  | n.º 852 | `quien_fue_retirado_de_la_cohorte_...` | No saltear a quien ya tiene inscripción |
  | n.º 855 | `registrarse_no_le_gasta_al_administrador_los_reenvios` | Un solo cupo para los dos |
  | 12, con la cola llena y estando en la lista | `todos_los_casos_reciben_la_misma_respuesta` | Buscar dentro del pedido con la cola llena |

  Además de lo que dice "Puede tocar", la cola se arma en `identity/infrastructure/IdentityConfig` y la fila de la
  lista suma la columna `self_requested`.

## T7 — De punta a punta

- **Depende de:** T4, T5, T6, T8
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** bajo
- **Qué hacer:** subir la lista, invitar, activar, confirmar; y lo mismo entrando por el código.
- **Listo cuando:** el recorrido pasa contra la app levantada + gate en verde.
- **Evidencia:** `e2e/tests/padron-y-registro.spec.ts`.
- **Tamaño estimado:** 200 líneas.
- **Evidencia entregada (2026-12-24):** `padron-y-registro.spec.ts`, 2 recorridos contra la app levantada con
  PostgreSQL y Mailpit (perfil `local`): subir, invitar, activar y confirmar; y registrarse con el código, activar y
  confirmar. La corrida completa de Playwright dio 79 en verde y 2 salteadas, sin errores en el log de la app. Como es
  `e2e`, no lleva rotura propia: cada regla tiene la suya en T4 a T6.

## T9 — Lugares del tope para el registro

Sale de la revisión de T6.

- **Depende de:** T4, T6
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** `identity`, `platform`
- **Riesgo:** alto, manda correos a personas
- **Qué hacer:** hoy el registro y los envíos del docente comparten los 20 por minuto en orden de llegada, y una lista
  de 350 demora unos 17 minutos a quien pide su acceso (y al revés: muchos pedidos demoran al docente). Reservar lugares:
  el registro primero, con hasta 5 de los 20; lo que el registro no use queda para el resto.
- **Listo cuando:** con una tanda grande en cola, un pedido de registro sale en el minuto siguiente; muchos pedidos de
  registro no toman más de 5 lugares si hay envíos del docente esperando; el total sigue siendo 20 + gate en verde.
- **Evidencia:** `InvitarPadronIT`; roturas: sin reserva, sin tope para el registro.
- **Tamaño estimado:** 150 líneas.
- **Estado (2026-12-25):** hecha, sin migración (§11 n.º 895).

  | Criterio | Estado | Test (`TopeDelRegistroIT`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | Con una tanda grande en cola, el registro sale en el minuto siguiente | comprobado | `con_una_tanda_grande_del_docente_...` | sin reserva |
  | No toma más de 5 lugares si hay envíos del docente esperando | comprobado | `muchos_pedidos_...`, `con_lugares_del_registro_tomados_...`, `dos_instancias_...` | sin tope para el registro |
  | Lo que no usa uno queda para el otro, y el total sigue en 20 | comprobado | `lo_que_el_registro_no_usa_...` | lo que sobra no pasa al docente |
  | El docente deja para el final los lugares del registro | comprobado | `el_docente_ocupa_...` | tomar desde el primer lugar |
