# Plan: altas

## Enfoque

Todo en `identity`, con lo que ya hay: el estado `PENDING_EMAIL`, el enlace de un solo uso
(`identity_one_time_token`, propósito nuevo `ACTIVATION`), la bandeja de correo de `platform` y los
contadores de intentos. No hay tabla de invitaciones ni migraciones: la cuenta pendiente es la
invitación.

- **Clave que nadie conoce:** al arrancar se calcula un BCrypt de un secreto al azar y se usa en
  todas las cuentas pendientes. El login tarda lo mismo que con cualquier cuenta y siempre falla.
- **Primer administrador por comando.** La única forma que no deja una puerta abierta: no hay nada
  que llamar desde la red. *Descartado:* endpoint de "primera configuración" (queda abierto hasta
  que alguien lo toma, y lo toma cualquiera) y variables de entorno con clave, como el viejo (la
  clave queda en el entorno o en el log).
- **Cuenta al invitar** y no al activar: el listado muestra quién falta, el índice único evita dos
  invitaciones al mismo correo y no hace falta guardar datos a medio registrar. *Descartado:* tabla
  de invitaciones como el viejo.

## Contratos

### API (`/api/v1`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `POST /accounts/invitations` | `identity.accounts.invite` | `{email, firstNames, lastNames, role}` | 201 `AccountResponse` |
| `POST /accounts/{id}/invitation` | `identity.accounts.invite` | — | 204 (reenvía) |
| `DELETE /accounts/{id}/invitation` | `identity.accounts.invite` | — | 204 (anula) |
| `POST /auth/activation` | público | `{token, password}` | 204 |

`/auth/activation` queda bajo el tope por IP de `/api/v1/auth/**`. Errores con los tipos que ya
existen: `validation-error`, `forbidden`, `not-found`, `conflict`, `too-many-attempts`,
`invalid-link`.

### Comando

```
java -jar aulaquest.jar \
  --aulaquest.identity.first-admin.organization=<slug> --aulaquest.identity.first-admin.name=<nombre> \
  --aulaquest.identity.first-admin.email=<correo> \
  --aulaquest.identity.first-admin.first-names=<nombres> --aulaquest.identity.first-admin.last-names=<apellidos>
```

Un `ApplicationRunner` que existe solo con `…first-admin.organization` **en la línea de comandos**
(variables de entorno y archivos de configuración no cuentan, para ese parámetro ni para los otros
cuatro); llama al servicio, imprime el enlace con la salida estándar y cierra la aplicación (código
distinto de cero si falla). No abre el puerto HTTP, así no choca con la instancia en marcha. Si el
correo no sale antes de cerrar, queda en la bandeja y lo manda la aplicación en marcha.

### Transacciones y bloqueos

- Invitar: comprobar y guardar en una transacción con `saveAndFlush`; la violación del índice
  `identity_account_email_key` es 409. El correo se guarda en la misma transacción.
- Orden de bloqueos: **la cuenta y después el token**. Activar busca el token sin bloquear para
  saber la cuenta, calcula BCrypt fuera de la transacción y después bloquea cuenta y token, y toma
  la hora. Reenviar, anular y la recuperación de una pendiente bloquean la cuenta y miran su estado
  otra vez. Se suma `lockAccount` a `RowLocks` (bloquea y relee).
- Primer administrador: crear la organización en una transacción (si otro la creó, se sigue con la
  suya) y, con `TenantScope` puesto, otra que bloquea la fila de la organización y hace el resto.
  Si se cae entre las dos, repetir el comando lo completa.

### Entre módulos

`identity` pasa a usar `administration.spi.Parameters` (`PAR-26`). `administration` usa solo
`platform`: no hay ciclo. `identity.spi` no cambia en esta spec.

## Qué se toca

| Parte | Cambio |
|---|---|
| `identity` (`domain`, `application`, `api`, `infrastructure`) | Todo lo de arriba |
| Tests de `identity` | Los de la spec |
| `SessionIssuerTest`, `SesionIT` | Suman `identity.accounts.invite` a la lista exacta de permisos del administrador |
| `docs/mapa-funcionalidades` | `cuentas.md`, `clave.md`, archivo nuevo de altas |
| `backend/README.md` | El comando |

Orden de entrega: T1 deja invitar; T2 cierra el circuito; T3 reenvío y anulación; T4 el primer
administrador. Recién con T4 se puede instalar en limpio.

## Cómo se verifica

La tabla de criterios de `spec.md` dice el test de cada uno. Además, probar contra la app en
`local` con Mailpit (T2 y T4).

## Riesgos

- **El comando con sus parámetros dejados en la línea del servicio:** reemite el enlace en cada arranque y el
  proceso se cierra; con el administrador ya activo, falla. Se nota enseguida. Van solo en un comando aparte.
- **El enlace queda 15 minutos como mucho en claro en `platform_mail_outbox`**, como el de clave.
- **Una cuenta pendiente ocupa el correo** hasta que se anule: es a propósito y se ve en el listado.
- **Docente pendiente:** `courses` exige cuenta activa para asignarlo; hay que esperar a que active.
- **Alumno en `PENDING_COURSE`:** pasa a `ACTIVE` cuando se le aprueba una inscripción. `identity` no puede escuchar
  a `courses`: es `courses` quien llama a `identity.spi.CourseValidations` (`PLAN.md` §11 n.º 350 a 352).
