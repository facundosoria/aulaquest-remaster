# Tareas: segundo factor y recuperación

Las hace un solo agente, en orden. Identificador para el gate: `identity-segundo-factor/T<n>`.

T1 a T4 se escribieron de corrido y se verificaron juntas: el gate corrió una vez para las cuatro
(`identity-segundo-factor/T4`, verde, 34 s) y otra al cerrar T5.

## T1 — Correo

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/platform/spi/mail`, `platform/infrastructure/mail`, `testsupport`,
  `backend/pom.xml`, `backend/compose.yaml`, `application*.yml`
- **No puede tocar:** `identity`
- **Qué hacer:** puerto `MailSender`, adaptador SMTP que manda aparte del pedido, correos en
  memoria para los tests, Mailpit en `compose.yaml`.
- **Listo cuando:** gate verde y un correo de prueba visible en Mailpit.
- **Evidencia:** el correo en la API de Mailpit (`GET http://localhost:8025/api/v1/messages`).
- **Entregado:** `platform.spi.mail` (`Mail`, `MailSender`), `SmtpMailSender`, `SentMails` para los
  tests y el servicio `mailpit`. El correo de prueba se vio en Mailpit (detalle en T5).

## T2 — Contador de intentos y bloqueo del login

- **Depende de:** ninguna
- **Puede tocar:** `backend/**/identity/**`, `db/migration/identity`, `platform/spi/error`,
  `platform/api/error`, tests de `identity` y de `platform`
- **Qué hacer:** regla pura del contador, su tabla, tipo `too-many-attempts` con `Retry-After`, y
  el login contando intentos.
- **Listo cuando:** criterios 7 a 10 + gate verde.
- **Evidencia:** `AttemptCounterTest` y `BloqueoIT`.
- **Entregado:** `AttemptCounterTest` (15) y `BloqueoIT` (4): pasan. Rotura a propósito: sin
  contar los intentos en el login fallan los cuatro de `BloqueoIT`.
- **Cambió respecto del plan:** el bloqueo que crece quedó solo para el login. Para los códigos y
  los pedidos de recuperación, que son un cupo, el que se pasa espera a que termine la ventana:
  con el bloqueo de 30 segundos el `Retry-After` prometía un reintento que volvía a fallar.

## T3 — Segundo factor por correo

- **Depende de:** T1 y T2
- **Puede tocar:** `backend/**/identity/**`, `db/migration/identity`, `testsupport`,
  `application*.yml`, tests de `identity`
- **Qué hacer:** desafío, interruptor general y por organización, login con dos resultados,
  verificar y reenviar.
- **Listo cuando:** criterios 1 a 6 + gate verde.
- **Evidencia:** `SegundoFactorIT` y `LoginChallengeTest`; la suite de la spec anterior sigue verde.
- **Entregado:** `SegundoFactorIT` (6) y `LoginChallengeTest` (15): pasan; `SesionIT`, `CuentasIT`
  y `AislamientoIT` siguen verdes sin tocarlos. Roturas a propósito, cada una atrapada por un
  test: no mirar el estado de la cuenta al verificar el código, y no contar los códigos reenviados.

## T4 — Recuperar y cambiar la clave

- **Depende de:** T1 y T2
- **Puede tocar:** `backend/**/identity/**`, `db/migration/identity`, `platform/spi/security`,
  `platform/infrastructure/security`, `platform/infrastructure/time`, tests de `identity`, de
  `platform` y de `architecture`
- **Qué hacer:** enlace de un solo uso, pedir y confirmar la recuperación, cambio con sesión, marca
  de clave inicial hecha cumplir en `platform`, aviso por correo, purga diaria.
- **Listo cuando:** criterios 11 a 18 y 20 + gate verde.
- **Evidencia:** `RecuperarClaveIT`, `CambiarClaveIT` y `OneTimeTokenTest`.
- **Entregado:** `RecuperarClaveIT` (7), `CambiarClaveIT` (4), `PurgaIT` (1) y `OneTimeTokenTest`
  (2): pasan. Roturas a propósito, cada una atrapada: no cerrar las sesiones al cambiar la clave,
  no anular el enlace anterior al pedir otro, y no marcar el enlace como usado.
- **Se amplió lo que puede tocar:** `platform/infrastructure/time`, por `SchedulingConfig` (prende
  las tareas programadas, para la purga diaria). Es la misma clase de fallo que `ClockConfig` en
  la spec anterior (`docs/fallos.md`, `fuera-de-alcance`); esta vez la vio el mismo agente antes
  de la revisión.

## T5 — Mapa y prueba en local

- **Depende de:** T3 y T4
- **Puede tocar:** `docs/mapa-funcionalidades`, `backend/README.md`, `AGENTS.md`, `e2e/tests`,
  `application*.yml`
- **Qué hacer:** archivos del mapa; recorrer en local la recuperación de clave con Mailpit y el
  segundo factor prendido por variable de entorno.
- **Listo cuando:** criterio 19 + gate verde.
- **Evidencia:** los `curl` y el correo leído de Mailpit.
- **Entregado:** `segundo-factor.md` y `clave.md` en el mapa. Con el backend local y el segundo
  factor prendido por variable de entorno: login 202 sin cookies, código de seis dígitos leído de
  Mailpit, `verify` 200 con las dos cookies, `me` 200; pedido de recuperación 204 (también para un
  email sin cuenta, que no recibe nada), enlace `http://localhost:4200/o/demo/reset?token=…` leído
  de Mailpit, confirmar 204, la sesión anterior 401, el mismo token otra vez 400, la clave vieja
  401.
- **Lo que encontró la prueba en local y ningún test veía:** cada correo tardaba 20 segundos en
  llegar. JavaMail averiguaba el nombre de la máquina dos veces por correo (para presentarse al
  servidor y para el `Message-ID`), y en Windows cada vez son unos 10 segundos. Quedó fijado en la
  configuración, junto con tres esperas máximas de SMTP. Ahora llega en menos de 2 segundos.
- **Se amplió lo que puede tocar:** `application*.yml` por ese arreglo, y `e2e/tests` por
  `correo.spec.ts`, que pide un enlace y lo lee de Mailpit: es la única prueba automática del
  adaptador SMTP. Playwright: 10 pruebas pasan en 2,3 s.

## Después de la revisión

Revisó otro agente (Opus, esfuerzo alto) siguiendo `docs/revision.md`: gate verde, el flujo
probado contra la app con Mailpit, carreras sin errores, y siete hallazgos. Están en
`docs/fallos.md` y corregidos; cada corrección se comprobó rompiendo el código a propósito (siete
roturas, siete atrapadas):

1. **El hash del código se invertía en menos de un segundo.** Un SHA-256 sin clave de seis
   dígitos se recupera probando el millón. Ahora el código y la clave de los contadores (el email)
   se guardan con HMAC-SHA256 (`KeyedHasher`), con una clave sacada de `AULAQUEST_JWT_SECRET`.
   `KeyedHasherTest`, y `SegundoFactorIT` mira en la base que no quede el SHA-256 pelado.
2. **Se podían probar cuatro veces más códigos que en el sistema viejo.** Cada login traía cinco
   errores nuevos. Ahora la cuenta tiene cinco códigos equivocados por hora entre todos sus
   desafíos (`AttemptLimit.SECOND_FACTOR_FAILURE`), y gastados, cada desafío nuevo muere al primer
   error, como el viejo. Entrar con el código correcto los devuelve. Dos tests nuevos en
   `SegundoFactorIT`; `spec.md` y `PLAN.md` §11 (n.º 12) dicen lo que quedó.
3. **El criterio 3 no probaba un código equivocado con el desafío abierto.** `SegundoFactorIT`
   ahora manda el primero antes de vencer el desafío y compara el mismo `detail`.
4. **Nada probaba que la purga estuviera programada** (criterio 20). `PurgaIT` mira que haya una
   tarea `0 30 3 * * *` de `IdentityHousekeepingJob.purge`.
5. **Nada probaba que el segundo factor estuviera prendido por defecto.** `IdentitySettingsTest`
   lo comprueba sin propiedades y con el `application.yml` tal como se entrega.
6. **El log guardaba la dirección de un correo que no salió.** Ahora guarda solo la clase del
   error. `SmtpMailSenderTest`. Además una cuenta nueva ya no acepta un email con espacios
   adentro (nunca habría recibido su código): `AccountTest`.
7. **`docs/remaster/PLAN.md` no estaba en ningún "puede tocar".** Lo pidió la coordinación (las
   decisiones van a §11 y las mediciones a §12), pero no quedó escrito acá. Queda dicho ahora:
   las cinco tareas tocaron `PLAN.md` §11 y §12. `LoginChallengeTest` tenía 15 tests, no 16; con
   el de esta revisión son 16.

De sus dudas se cerró una más: fuera de `local` el correo exige STARTTLS (`application.yml`). Las
demás quedaron en `PLAN.md` §11: cambiar la clave con sesión sigue sin límite de intentos, como el
sistema viejo (n.º 26); y los demás puntos (tiempos del pedido de enlace, filas por emails
inventados, la prueba e2e que se saltea con 429, dos logins a la vez) en el n.º 27.

**Se amplió lo que puede tocar** para estas correcciones: `platform/infrastructure/mail` y sus
tests (hallazgo 6), y `backend/README.md` (variables nuevas).

## Después del barrido de `challenges` (2026-12-21)

La revisión de `challenges` encontró tres lugares que decidían con la hora tomada antes de bloquear
la fila (`carrera-sin-bloqueo`, `docs/fallos.md`). Ahora la hora se toma después del bloqueo, y el
bloqueo relee la fila (`identity.domain.port.RowLocks`, `IdentityRowLocking`). Tests, en
`identity.HoraDespuesDelBloqueoIT`; los cuatro fallan con el código anterior:

- **T2, criterios 7 y 8** (`AttemptGuard`): `un_login_que_espera_el_contador_mientras_termina_el_bloqueo_entra`
  (antes, 429).
- **T3, criterios 2 a 4** (`SecondFactorService.verify` y `resend`):
  `un_codigo_que_vence_mientras_el_pedido_espera_el_desafio_no_deja_entrar` (antes, 200) y
  `un_desafio_que_vence_mientras_el_pedido_espera_no_se_renueva` (antes, 200 y cinco minutos más).
- **T4, criterio 13** (`PasswordService.confirmReset`):
  `un_enlace_que_vence_mientras_el_pedido_espera_el_token_no_sirve` (antes, 204 y la clave cambiada).
  Contra la app (`local`, una cuenta de prueba que después se borró): con el token tomado en `psql` y
  vencido mientras el pedido esperaba, 400 `invalid-link`, el token sin usar y la clave vieja sigue
  entrando.

## Después de la revisión de la hora después del bloqueo (2026-12-21)

La revisión encontró tres lugares que sellaban con la hora tomada antes de un `UPDATE` o un `DELETE`
que puede esperar una fila (`carrera-sin-bloqueo`, `docs/fallos.md`). No cambiaba ninguna decisión:
solo la hora guardada. Tests nuevos en `identity.SellosDespuesDelBloqueoIT`; los tres fallan con el
código anterior y pasan con el arreglo:

- **T3, criterio 2** (`SecondFactorService.challenge`): el desafío nuevo toma la hora después de borrar
  el anterior. `un_desafio_nuevo_que_espera_al_anterior_vence_a_los_cinco_minutos_de_despues` (antes,
  vencía cinco minutos después de la hora de antes de esperar).
- **T4, criterios 13 y 16** (`PasswordService.confirmReset` y `change`): las sesiones abiertas de la
  cuenta se bloquean en orden de id (`RowLocks.lockOpenSessionsOf`, que las relee) antes de tomar la
  hora con la que se cierran.
  `confirmar_el_recupero_mientras_otro_tiene_una_sesion_la_cierra_con_la_hora_de_despues` y
  `cambiar_la_clave_mientras_otro_tiene_una_sesion_la_cierra_con_la_hora_de_despues`.
- **Orden de los bloqueos:** el recupero sigue tomando el enlace, después las sesiones (antes las tomaba
  el `UPDATE` de `revokeAllOf`; ahora el `SELECT … FOR UPDATE`, sobre las mismas filas) y la cuenta al
  confirmar. No aparece ningún orden nuevo.
