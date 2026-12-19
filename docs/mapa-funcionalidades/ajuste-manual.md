# Ajuste manual de monedas

El docente da o quita monedas a uno o varios alumnos de su cohorte con un concepto de una lista, y
puede anular un ajuste suyo.

## Partes

- Conceptos: `GET /api/v1/economy/cohorts/{cohortId}/coin-grants/concepts` → `[{concept, label,
  operations}]` (16, los del sistema viejo; `OTHER` vale para dar y quitar y pide motivo).
- Ajuste: `POST .../coin-grants` con `{grantId, operation: CREDIT|DEBIT, amount, concept, reason,
  studentIds}`. Responde 201 con `{applied: [{studentId, entryId, balanceAfter}], skipped:
  [{studentId, reason}]}`. Cada alumno se aplica por separado; se saltean `SELF_GRANT` (quien lo
  hace), `ACCOUNT_NOT_FOUND`, `ACCOUNT_CLOSED` e `INSUFFICIENT_FUNDS`. Si nadie lo recibe, 409 con
  `skipped`. Si un saldo pasaría 9.999.999.999,99, 409 `balance-limit` y no se aplica a nadie.
- El mismo `grantId` con los mismos datos (los alumnos en cualquier orden) devuelve 200 con lo
  mismo y sin asientos nuevos; con otros datos, 409. El `grantId` es único dentro de la
  organización: otra organización puede usar el mismo sin enterarse.
- Anulación: `POST .../coin-grants/entries/{entryId}/void` con `{voidId, reason}` (motivo optativo,
  hasta 100). Deja un asiento `REVERSAL` opuesto que apunta al original (201). Un asiento se anula
  una vez (409); el mismo `voidId` devuelve la misma anulación (200). Si el alumno ya gastó las
  monedas, 409 `insufficient-funds`. Con la cohorte archivada, 409 aunque la cuenta siga abierta.
- Las cuentas se bloquean en orden de id: dos ajustes cruzados a la vez sobre los mismos alumnos
  no se traban. Cada asiento sale en `CoinsMoved` con `actorId` (quien lo hizo).

## Cómo se llega

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Quién | Permiso | Qué puede |
|---|---|---|
| Docente con papel `GESTOR` o `PROFESSOR` en la cohorte | `economy.grants.write` | Ajustar; anular los suyos |
| Administrador | `economy.grants.write` y `economy.grants.write-all` | Ajustar en cualquier cohorte de su organización; anular cualquiera |
| Docente de solo lectura o sin papel, gestor, alumno | — | 403 |

Topes (400 si se pasan): monto de 0,01 a 1.000.000 con hasta dos decimales; de 1 a 200 alumnos sin
repetir; motivo hasta 100 caracteres, solo con `OTHER` y obligatorio con él. Una cohorte archivada
responde 409, al ajustar y al anular.

Código: `backend/.../economy` (`GrantController`, `GrantService`, `Ledger`; las reglas en
`domain/rules`: `GrantConcept`, `GrantConcepts`, `GrantLimits`, `Coins`).

## Cómo se prueba

Como `docente@demo.test` (cookies en `docente.jar`), con un alumno aprobado en su cohorte (ver
[`cuenta-economia.md`](cuenta-economia.md)):

```
curl -b docente.jar -H 'Content-Type: application/json' \
  -d '{"grantId":"<uuid nuevo>","operation":"CREDIT","amount":50,"concept":"CLASS_PARTICIPATION","studentIds":["<alumno>"]}' \
  http://localhost:8080/api/v1/economy/cohorts/<cohorte>/coin-grants
curl -b docente.jar -H 'Content-Type: application/json' -d '{"voidId":"<uuid nuevo>"}' \
  http://localhost:8080/api/v1/economy/cohorts/<cohorte>/coin-grants/entries/<entryId>/void
```

Los tests que lo recorren son `AjustesIT`, `GrantConceptsTest`, `GrantLimitsTest` y `CoinsTest`:
desde `backend/`, `./mvnw verify -Dmodulo=economy`.

## Qué prueba que funciona

- El ajuste responde 201 y el alumno ve en `GET .../accounts/me/coin-movements` un
  `MANUAL_GRANT_CREDIT` de 50 con el texto "Participación en clase".
- Repetir el pedido da 200 con el mismo `entryId` y no hay un segundo asiento.
- La anulación responde 201 con un `REVERSAL` de -50 y el movimiento original pasa a `voided: true`.

## Cuidados

- `grantId` y `voidId` los genera quien llama: un reintento usa el mismo.
- Quitar más de lo que tiene no deja el saldo negativo: ese alumno se saltea.
- El gestor del sistema no ajusta aunque tenga papel en la cohorte (como en el viejo).
