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

## T8 — Agregar y borrar de a uno

- **Depende de:** T2
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** `EnrollmentService`, otros módulos
- **Riesgo:** medio, datos personales
- **Qué hacer:** `POST` y `DELETE` de una fila, con las mismas reglas y el mismo tope que importar.
- **Listo cuando:** criterios 5, 7 y 19 de a uno; borrar una fila usada es 409 + gate en verde.
- **Evidencia:** `PadronDeAUnoIT`; rotura: borrar una ya usada.
- **Tamaño estimado:** 180 líneas.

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

## T4 — Mandar las invitaciones de a poco

- **Depende de:** T2, T3
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** `platform`, `identity`
- **Riesgo:** alto, manda correos a personas
- **Qué hacer:** encolar y la tarea por minuto, con el tope de 20 para toda la instalación y una transacción por fila.
- **Listo cuando:** criterios 8 a 11, 20 y 21 + gate en verde.
- **Evidencia:** `InvitarPadronIT`; roturas: marcar `INVITED` en otra transacción que la cuenta, contar el tope por
  organización, dejar en cola una fila que falló.
- **Tamaño estimado:** 350 líneas.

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
- **Tamaño estimado:** 380 líneas.

## T7 — De punta a punta

- **Depende de:** T4, T5, T6, T8
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** bajo
- **Qué hacer:** subir la lista, invitar, activar, confirmar; y lo mismo entrando por el código.
- **Listo cuando:** el recorrido pasa contra la app levantada + gate en verde.
- **Evidencia:** `e2e/tests/padron-y-registro.spec.ts`.
- **Tamaño estimado:** 200 líneas.
