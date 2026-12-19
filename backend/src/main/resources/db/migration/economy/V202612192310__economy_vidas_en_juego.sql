-- Vidas en juego y premio de un desafío: una reserva de vida por intento, el contador de reservadas
-- en la cuenta, y los asientos CHALLENGE_CREDIT (monedas del premio) y CHALLENGE_DEBIT (la vida que
-- se pierde al desaprobar). La primera migración no se edita.

-- Las reservadas son vidas que todavía no se perdieron: nunca más que las vidas.
ALTER TABLE economy_account ADD COLUMN reserved_lives integer NOT NULL DEFAULT 0;
ALTER TABLE economy_account ADD CONSTRAINT economy_account_reserved_check
    CHECK (reserved_lives >= 0 AND reserved_lives <= lives);

ALTER TABLE economy_coin_entry DROP CONSTRAINT economy_coin_entry_type_check;
ALTER TABLE economy_coin_entry ADD CONSTRAINT economy_coin_entry_type_check
    CHECK (type IN ('MANUAL_GRANT_CREDIT', 'MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT', 'REVERSAL', 'CHALLENGE_CREDIT'));
ALTER TABLE economy_coin_entry DROP CONSTRAINT economy_coin_entry_sign_check;
ALTER TABLE economy_coin_entry ADD CONSTRAINT economy_coin_entry_sign_check
    CHECK ((type IN ('MANUAL_GRANT_CREDIT', 'CHALLENGE_CREDIT') AND amount > 0)
           OR (type IN ('MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT') AND amount < 0)
           OR type = 'REVERSAL');

-- CHALLENGE_DEBIT es el único que resta, y resta una.
ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_type_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_type_check
    CHECK (type IN ('INITIAL_CREDIT', 'PURCHASE_CREDIT', 'CHALLENGE_DEBIT'));
ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_quantity_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_quantity_check
    CHECK ((type = 'CHALLENGE_DEBIT' AND quantity = -1) OR (type <> 'CHALLENGE_DEBIT' AND quantity > 0));

-- Una vida en juego por intento. Se cumple con un CHALLENGE_DEBIT (desaprobado) o se libera sin
-- asiento (aprobado, cancelado o cuenta cerrada).
CREATE TABLE economy_life_hold (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    account_id      uuid        NOT NULL REFERENCES economy_account (id),
    attempt_id      uuid        NOT NULL,
    status          varchar(20) NOT NULL,
    release_reason  varchar(20),
    entry_id        uuid        REFERENCES economy_life_entry (id),
    created_at      timestamptz NOT NULL,
    resolved_at     timestamptz,
    CONSTRAINT economy_life_hold_attempt_key UNIQUE (attempt_id),
    CONSTRAINT economy_life_hold_status_check CHECK (status IN ('PENDING', 'COMMITTED', 'RELEASED')),
    CONSTRAINT economy_life_hold_reason_check
        CHECK (release_reason IS NULL OR release_reason IN ('PASSED', 'CANCELLED', 'ACCOUNT_CLOSED')),
    CONSTRAINT economy_life_hold_released_check CHECK ((status = 'RELEASED') = (release_reason IS NOT NULL)),
    CONSTRAINT economy_life_hold_committed_check CHECK ((status = 'COMMITTED') = (entry_id IS NOT NULL)),
    CONSTRAINT economy_life_hold_resolved_check CHECK ((status = 'PENDING') = (resolved_at IS NULL))
);

-- Las pendientes de una cuenta: las que libera cerrarla.
CREATE INDEX economy_life_hold_pending_idx ON economy_life_hold (account_id) WHERE status = 'PENDING';
