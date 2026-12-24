-- Corregir la nota de un intento (challenges-notas/T1): lo que se suma o se saca de sus monedas, y la constancia
-- de cada revisión. Las migraciones anteriores no se editan.

ALTER TABLE economy_coin_entry DROP CONSTRAINT economy_coin_entry_type_check;
ALTER TABLE economy_coin_entry ADD CONSTRAINT economy_coin_entry_type_check
    CHECK (type IN ('MANUAL_GRANT_CREDIT', 'MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT', 'REVERSAL', 'CHALLENGE_CREDIT',
                    'CHALLENGE_ADJUST_CREDIT', 'CHALLENGE_ADJUST_DEBIT'));
ALTER TABLE economy_coin_entry DROP CONSTRAINT economy_coin_entry_sign_check;
ALTER TABLE economy_coin_entry ADD CONSTRAINT economy_coin_entry_sign_check
    CHECK ((type IN ('MANUAL_GRANT_CREDIT', 'CHALLENGE_CREDIT', 'CHALLENGE_ADJUST_CREDIT') AND amount > 0)
           OR (type IN ('MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT', 'CHALLENGE_ADJUST_DEBIT') AND amount < 0)
           OR type = 'REVERSAL');

-- Una por revisión, también cuando no movió nada. coins_kept es lo que el intento quedó teniendo pagado.
CREATE TABLE economy_settlement_adjustment (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    revision_id     uuid          NOT NULL,
    account_id      uuid          NOT NULL REFERENCES economy_account (id),
    attempt_id      uuid          NOT NULL,
    passed          boolean       NOT NULL,
    target_coins    numeric(12,2) NOT NULL,
    life_outcome    varchar(20)   NOT NULL,
    coins_moved     numeric(12,2) NOT NULL,
    coins_kept      numeric(12,2) NOT NULL,
    coin_entry_id   uuid          REFERENCES economy_coin_entry (id),
    created_at      timestamptz   NOT NULL,
    CONSTRAINT economy_settlement_adjustment_revision_key UNIQUE (organization_id, revision_id),
    CONSTRAINT economy_settlement_adjustment_target_check CHECK (target_coins >= 0 AND (passed OR target_coins = 0)),
    CONSTRAINT economy_settlement_adjustment_kept_check CHECK (coins_kept >= 0),
    CONSTRAINT economy_settlement_adjustment_entry_check CHECK ((coins_moved = 0) = (coin_entry_id IS NULL))
);

CREATE INDEX economy_settlement_adjustment_attempt_idx
    ON economy_settlement_adjustment (organization_id, attempt_id);
