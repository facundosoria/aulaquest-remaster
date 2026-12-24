# Tareas: cuentas

Ramas encadenadas sobre `develop`. Todas de riesgo alto (login, sesiones, permisos): las lee la persona entera.

## T1 — Suspender, reactivar y dar de baja

- **Depende de:** ninguna
- **Puede tocar:** `backend/.../identity`, sus tests y migración; `docs/specs/identity-cuentas/`, el mapa, `PLAN.md` §11.
- **No puede tocar:** otros módulos.
- **Riesgo:** alto.
- **Qué hacer:** contratos de estado y la constancia.
- **Listo cuando:** criterios 1 a 8 y `git gate` en verde.
- **Evidencia:** `comprobado`. `EstadoDeCuentaIT` (entre paréntesis, la rotura que lo hace fallar):

  | Criterio | Test | Rotura |
  |---|---|---|
  | 1 | `cada_rol_llega_solo_adonde_le_toca_y_nadie_a_si_mismo` | el gestor alcanza alumnos |
  | 2 | `suspender_corta_las_sesiones_y_reactivar_no_las_devuelve` | no cerrar las sesiones |
  | 3 | `una_cuenta_sin_activar_no_se_reactiva_ni_se_suspende_ni_se_da_de_baja` | reactivar sin mirar el estado |
  | 4 | `cada_rol_llega_solo_adonde_le_toca_y_nadie_a_si_mismo` | dejar actuar sobre uno mismo |
  | 5 | `dos_administradores_que_se_suspenden_a_la_vez_dejan_uno_activo` | no bloquear las cuentas |
  | 6 | `un_login_que_se_cruza_con_la_suspension_no_deja_una_sesion`, `un_codigo_que_se_cruza_...` | abrir la sesión sin bloquear la cuenta (login; código) |
  | 7 | `dar_de_baja_pide_la_clave_y_el_correo_...`, `cinco_claves_equivocadas_...`, `con_segundo_factor_...` | sin clave; sin correo; sin freno; sin código; código de otra cuenta; sin borrar enlaces |
  | 8 | los dos de suspender y dar de baja | no guardar la constancia |
  | 7 | `un_desafio_creado_antes_de_suspender_no_sirve_al_reactivar` | cortar sin borrar los desafíos |
  | 8 bis | `un_gestor_solo_reactiva_a_quien_suspendio_un_gestor` | el gestor reactiva a cualquiera; contar la primera suspensión |
  | 8 bis | `la_baja_y_la_confirmacion_de_un_enlace_de_clave_a_la_vez_no_se_traban` | tomar el enlace antes que la cuenta |

  A mano en `local` con `curl`: gestor sobre alumno 403; a sí mismo 409; suspender 204, `/me` 401 y login 403
  `account-suspended`; reactivar 204 y la sesión vieja 401; baja con clave mala 401, con la buena 204 y login 401; tres
  filas en `identity_account_change`.

## T2 — Cambiar el rol

- **Depende de:** T1
- **Puede tocar:** lo de T1 y, en `courses`, la respuesta a `RoleCommitments` y el bloqueo al inscribir y asignar.
- **No puede tocar:** el resto.
- **Riesgo:** alto.
- **Qué hacer:** contrato del rol.
- **Listo cuando:** criterios 9 a 12 y `git gate` en verde.
- **Evidencia:** `comprobado`. `CambiarRolIT` (la rotura que lo hace fallar):

  | Criterio | Test | Rotura |
  |---|---|---|
  | 9 | `el_gestor_solo_mueve_...` | el gestor alcanza cualquier rol |
  | 10 | `cambiar_el_rol_cierra_las_sesiones_...` | no cerrar; cerrar también con el mismo rol; sin constancia |
  | 11 | `quien_da_una_cohorte_o_esta_inscripto_...`, `inscribirse_a_la_vez_...`, `asignar_un_docente_a_la_vez_...` | ignorar cohortes; ignorar inscripciones; inscribir o asignar sin tomar la cuenta |
  | 12 | `un_alumno_sin_curso_...` | cambiar una sin activar; dejar pendiente de curso a quien deja de ser alumno |

  A mano en `local` con `curl`: gestor que hace administrador 403; sesión vieja del que cambia de rol 401 y al entrar puede listar; docente con cohorte y alumno inscripto 409 con su motivo.

Al juntar la reinscripción de `courses` (ya en `develop`): `CambiarRolIT.no_se_deshace_el_retiro_de_quien_dejo_de_ser_alumno_tampoco_a_la_vez`,
que falla sin la llamada en `reactivate`.

## T3 — Devolverle el acceso a un administrador

- **Depende de:** T1
- **Puede tocar:** lo de T1 y `backend/README.md`.
- **No puede tocar:** otros módulos.
- **Riesgo:** alto.
- **Qué hacer:** el comando y el endpoint que usa el código.
- **Listo cuando:** criterios 13 a 15 y `git gate` en verde.
- **Evidencia:** `comprobado`. `RecuperarAdministradorIT` y `RecoverAdminCommandConfigTest` (la rotura que los hace
  fallar):

  | Criterio | Test | Rotura |
  |---|---|---|
  | 13 | `solo_un_administrador_activo_...`, `un_codigo_nuevo_anula_...` | dar código a cualquiera; no anular el anterior; que dure horas |
  | 14 | `el_codigo_solo_sale_por_la_salida_...` | código al log; no cerrar sesiones; sin avisos; sin constancia |
  | 15 | los anteriores, `lo_rechazado_no_gasta_...`, `un_enlace_de_otra_cosa_...`, `un_codigo_que_vence_mientras_...` | no gastar el código; aceptar otro propósito; hora antes del bloqueo; sin dominio; correo ocupado |

  A mano en `local`: el comando sale con 0 y el código no está en el log de la app; usarlo 204 y repetirlo 400; la sesión anterior 401 y se entra con lo nuevo; dos filas en `identity_account_change` y el aviso en Mailpit a los dos correos.

Vuelta 1 de la revisión (criterios 15 y 15 bis). Cada rotura se corrió y su test falló:

| Test | Rotura |
|---|---|
| `ClaveQueCambiaIT.un_intento_...` (recuperación × entrar, crear y completar el desafío y cambiar la clave con sesión; cambio con sesión; enlace) | no mirar la huella; crear o completar el desafío sin mirarla; cambiar la clave con sesión sin mirarla |
| `ClaveQueCambiaIT.un_login_entre_cerrar_las_sesiones_y_confirmar_el_cambio_no_deja_sesion` | cambiar la clave, con sesión o con el enlace, sin tomar la cuenta |
| `ClaveQueCambiaIT.quien_cambio_su_clave_no_termina_una_baja_con_la_anterior` | la baja no vuelve a mirar la clave |
| `ClaveQueCambiaIT.un_enlace_de_clave_pedido_...` | no mirar que el correo siga siendo ese |
| `RecuperarAdministradorIT.recuperar_anula_los_enlaces_de_clave_y_los_desafios_que_habia` | dejar los desafíos; dejar los enlaces |
| `RecuperarAdministradorIT.si_el_aviso_no_se_puede_guardar_la_recuperacion_no_queda` | avisar después del commit |
| `RecuperarAdministradorIT.un_codigo_de_antes_de_cortar_la_cuenta_o_cambiarle_el_rol_no_vuelve_a_servir` | cortar o cambiar el rol sin anular el código |
| `RecuperarAdministradorIT.el_codigo_solo_sale_...` | la constancia sin los correos |

## T4 — Corregir el nombre propio

- **Depende de:** ninguna
- **Puede tocar:** lo de T1.
- **No puede tocar:** otros módulos.
- **Riesgo:** alto (está en `identity`).
- **Qué hacer:** contrato del nombre.
- **Listo cuando:** criterio 16 y `git gate` en verde.
- **Evidencia:** `comprobado`. `CorregirNombreIT`:

  | Criterio | Test | Rotura |
  |---|---|---|
  | 16 | `cambia_solo_el_nombre_propio_...`, `el_tope_se_mide_normalizado_...` | sin NFC; sin juntar espacios; sin validar; sin tope de entrada |
  | 16 | `cada_cambio_de_nombre_deja_constancia_y_repetirlo_no` (vuelta 1 de la revisión) | no guardar la constancia; guardarla aunque no cambie |

  A mano en `local` con `curl`: un nombre descompuesto y con espacios de más queda compuesto y con uno solo, el `role`
  mandado de más no cambia nada, y 101 caracteres dan 400.
