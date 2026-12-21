-- La vida que devuelve aprobar un intento de recuperación (roadmap/T6): RECOVERY_CREDIT suma siempre una,
-- una vez por intento (economy_life_entry_reference_key con reference_id = el intento).
ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_type_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_type_check
    CHECK (type IN ('INITIAL_CREDIT', 'PURCHASE_CREDIT', 'CHALLENGE_DEBIT', 'RECOVERY_CREDIT'));
ALTER TABLE economy_life_entry DROP CONSTRAINT economy_life_entry_quantity_check;
ALTER TABLE economy_life_entry ADD CONSTRAINT economy_life_entry_quantity_check
    CHECK ((type = 'CHALLENGE_DEBIT' AND quantity = -1)
           OR (type = 'RECOVERY_CREDIT' AND quantity = 1)
           OR (type NOT IN ('CHALLENGE_DEBIT', 'RECOVERY_CREDIT') AND quantity > 0));
