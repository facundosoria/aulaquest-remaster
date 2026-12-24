-- Ajuste de la vida al corregir una nota (challenges-notas/T10): los dos asientos del libro de vidas, la vida
-- movida en la constancia del ajuste y el motivo ALREADY_PASSED de una reserva que no se cobra.

ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_type_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_type_check
    CHECK (type IN ('INITIAL_CREDIT', 'PURCHASE_CREDIT', 'CHALLENGE_DEBIT', 'RECOVERY_CREDIT',
                    'CHALLENGE_ADJUST_CREDIT', 'CHALLENGE_ADJUST_DEBIT'));
ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_quantity_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_quantity_check
    CHECK ((type IN ('CHALLENGE_DEBIT', 'CHALLENGE_ADJUST_DEBIT') AND quantity = -1)
           OR (type IN ('RECOVERY_CREDIT', 'CHALLENGE_ADJUST_CREDIT') AND quantity = 1)
           OR (type IN ('INITIAL_CREDIT', 'PURCHASE_CREDIT') AND quantity > 0));

ALTER TABLE economy_life_hold DROP CONSTRAINT economy_life_hold_reason_check;
ALTER TABLE economy_life_hold ADD CONSTRAINT economy_life_hold_reason_check
    CHECK (release_reason IS NULL
           OR release_reason IN ('PASSED', 'CANCELLED', 'ACCOUNT_CLOSED', 'ALREADY_PASSED'));

ALTER TABLE economy_settlement_adjustment ADD COLUMN lives_moved integer NOT NULL DEFAULT 0;
ALTER TABLE economy_settlement_adjustment ADD COLUMN life_entry_id uuid REFERENCES economy_life_entry (id);
ALTER TABLE economy_settlement_adjustment ADD CONSTRAINT economy_settlement_adjustment_lives_check
    CHECK (lives_moved BETWEEN -1 AND 1 AND (lives_moved = 0) = (life_entry_id IS NULL));
