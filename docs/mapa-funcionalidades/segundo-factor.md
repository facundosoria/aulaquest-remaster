# Segundo factor por correo

Después de la clave, quien entra confirma con un código de seis dígitos que le llega por correo.

## Partes

- Entrar y quedar esperando el código: `POST /api/v1/auth/login` responde 202 en vez de 200.
- Terminar de entrar con el código: `POST /api/v1/auth/2fa/verify` con `{challengeId, code}`.
- Pedir otro código: `POST /api/v1/auth/2fa/resend` con `{challengeId}`.

## Cómo se llega

Solo backend, sin pantalla. Los tres endpoints son públicos.

Está prendido salvo que se apague: `aulaquest.identity.second-factor.email-enabled`. En el perfil
`local` y en los tests está **apagado**, para entrar con un solo pedido. Una organización puede
forzarlo o apagarlo para sí misma con la columna `identity_organization.email_second_factor`
(nula = lo que diga la instalación); todavía no hay endpoint para cambiarla.

## Cómo se prueba

Levantar la app con el segundo factor prendido (desde `backend/`):

```
docker compose up -d
AULAQUEST_IDENTITY_SECONDFACTOR_EMAILENABLED=true ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

```
curl -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"organization":"demo","email":"alumno@demo.test","password":"aulaquest-demo"}'
# 202 {"challengeId":"…","maskedEmail":"a***@demo.test","expiresAt":"…"}
```

El código está en el correo, en la casilla de desarrollo: `http://localhost:8025` (o
`GET http://localhost:8025/api/v1/messages`).

```
curl -c cookies.txt -X POST http://localhost:8080/api/v1/auth/2fa/verify \
  -H 'Content-Type: application/json' -d '{"challengeId":"…","code":"123456"}'
```

El test que la recorre entera es `SegundoFactorIT` (`./mvnw verify -Dmodulo=identity`). Usa
`organizations.createWithSecondFactor()` y lee el código con `SentMails.lastCodeTo(email)`.

## Qué prueba que funciona

- El login responde 202 sin cookies y llega un correo "Tu código para entrar a AulaQuest".
- `verify` con ese código responde lo mismo que un login sin segundo factor: 200, los datos de la
  cuenta y las dos cookies. El mismo código, una segunda vez, responde 400.
- En `identity_login_challenge` queda una fila por login pendiente, con el hash con clave (HMAC)
  del código: sin la clave de la instalación no se recupera probando el millón de valores.

## Cuidados

- Código equivocado, vencido, ya usado y desafío que no existe responden el mismo 400
  (`invalid-code`). Es a propósito.
- El código vale 5 minutos. Con cinco códigos equivocados el desafío muere aunque después llegue
  el correcto: hay que volver a entrar con la clave.
- Además la cuenta tiene 5 códigos equivocados por hora, sumando todos sus desafíos: volver a
  entrar no trae errores nuevos. Gastados, cada desafío nuevo muere al primer error. Entrar con el
  código correcto los devuelve. Para destrabar a mano en local: borrar la fila
  `SECOND_FACTOR_FAILURE` de `identity_attempt_counter` o esperar la hora.
- Se mandan como mucho 5 códigos cada 15 minutos por cuenta, contando el del login. El sexto
  responde 429 (`too-many-attempts`), también en el login.
- Con la clave equivocada o la cuenta suspendida no se manda ningún correo.
- El correo sale aparte del pedido: llega un instante después de la respuesta. Antes de salir queda guardado en la
  bandeja de salida (`platform_mail_outbox`, en `platform`): si el servidor de correo falla se reintenta con esperas de
  10 s, 30 s, 1, 2, 4 y 8 minutos, la última cortada a los 15 minutos de creado (lo que dura el enlace de la clave).
  Con el servidor caído, los intentos van a los 0 s, 10 s, 40 s, 1:40, 3:40, 7:40 y 15:00; si el de los 15:00 falla,
  se descarta, con una línea en el log sin la dirección. Un correo mandado se borra de la tabla en el acto. Para verlo en `local`: apagar Mailpit, pedir
  el código y mirar `select attempts, next_attempt_at from platform_mail_outbox`; al prenderlo, el reintento lo entrega.
