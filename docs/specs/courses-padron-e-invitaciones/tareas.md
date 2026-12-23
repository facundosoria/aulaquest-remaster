# Tareas: padrón, invitaciones y registro

**Propuesta, sin aprobar.** Identificador para el gate: `courses-padron-e-invitaciones/T<n>`. Cada tarea es un
pull request de unas 400 líneas con sus tests.

Orden: T1 → T2 → T5 ya sirve sin correos (lista, y quien está queda validado). T3 no depende de nada. T4 espera a
T2 y T3; T6 a T2 y T3; T7 a todas.

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo. Cada
criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que ya existen.
Los correos de los tests son de `example.com`.

## T1 — Leer el archivo

- **Depende de:** ninguna
- **Puede tocar:** `courses/domain/rules` y sus tests
- **No puede tocar:** el resto
- **Riesgo:** medio, entrada de afuera
- **Qué hacer:** `RosterCsv`: bytes → filas y errores, con todas las reglas de la tabla menos dominio y lista.
- **Listo cuando:** criterios 1 a 4 en lo que no toca la base + gate en verde.
- **Evidencia:** `RosterCsvTest`; roturas: partir por renglón sin mirar comillas, aceptar `=`.
- **Tamaño estimado:** 350 líneas.

## T2 — La lista

- **Depende de:** T1
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** `EnrollmentService`, otros módulos
- **Riesgo:** alto, datos personales y migración
- **Qué hacer:** tabla, importar, listar, agregar y borrar de a uno, permiso.
- **Listo cuando:** criterios 2 a 7 + probado con la app levantada + gate en verde.
- **Evidencia:** `PadronIT`; rotura: contar los 350 sin bloquear la cohorte.
- **Tamaño estimado:** 500 líneas. Si pasa, agregar y borrar de a uno van aparte.

## T3 — `identity` invita alumnos para otro módulo

- **Depende de:** ninguna
- **Puede tocar:** `identity/spi`, `InvitationService`, sus tests
- **No puede tocar:** `courses`, la matriz de quién invita a quién
- **Riesgo:** alto; lectura completa
- **Qué hacer:** `StudentInvitations` como en `plan.md`.
- **Listo cuando:** las cuatro respuestas, dos invitaciones a la vez y un solo enlace vivo + gate en verde.
- **Evidencia:** `InvitacionDeAlumnosIT`; rotura: no borrar el enlace anterior.
- **Tamaño estimado:** 250 líneas.

## T4 — Mandar las invitaciones de a poco

- **Depende de:** T2, T3
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** `platform`, `identity`
- **Riesgo:** alto, manda correos a personas
- **Qué hacer:** encolar y la tarea por minuto, organización por organización.
- **Listo cuando:** criterios 8 a 11 + gate en verde.
- **Evidencia:** `InvitarPadronIT`; roturas: marcar la fila en otra transacción que la cuenta, sacar el tope.
- **Tamaño estimado:** 350 líneas.

## T5 — Quien está en la lista queda validado

- **Depende de:** T2
- **Puede tocar:** `courses` (`EnrollmentService`, `Enrollment`, migración del `CHECK`), sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** alto, da acceso al curso
- **Qué hacer:** la coincidencia por correo en `enroll` y `GET enrollments/available`.
- **Listo cuando:** criterios 15 a 18 + gate en verde.
- **Evidencia:** `InscripcionConPadronIT`; roturas: validar por legajo, no mirar si la fila está usada.
- **Tamaño estimado:** 350 líneas.

## T6 — El registro con código

- **Depende de:** T2, T3
- **Puede tocar:** `identity` (`api`, `application`, `spi`, `AttemptLimit`), `courses` (el que implementa el
  puerto), sus tests, mapa
- **No puede tocar:** el login, `platform`
- **Riesgo:** alto, endpoint público; lectura completa
- **Qué hacer:** `POST /auth/registration` como en `plan.md`.
- **Listo cuando:** criterios 12, 13 y 14 + gate en verde.
- **Evidencia:** `RegistroPropioIT`, que compara estado, cuerpo y encabezados de todos los casos; roturas: buscar
  antes de contestar, contar solo los que están en la lista.
- **Tamaño estimado:** 380 líneas.

## T7 — De punta a punta

- **Depende de:** T4, T5, T6
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** bajo
- **Qué hacer:** subir la lista, invitar, activar, confirmar; y lo mismo entrando por el código.
- **Listo cuando:** el recorrido pasa contra la app levantada + gate en verde.
- **Evidencia:** `e2e/tests/padron-y-registro.spec.ts`.
- **Tamaño estimado:** 200 líneas.
