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

-- La constancia de cada intento que pasó por recoverLife, una por intento, haya sumado la vida o no (en el máximo no
-- hay asiento): otra llamada con el mismo intento es repetida y no suma, y con otra cuenta es 409. Se lee y se escribe
-- con la cuenta bloqueada; el único (organization_id, attempt_id) es el respaldo si dos cuentas distintas llegan a la
-- vez con el mismo intento (challenges lo tiene bloqueado).
CREATE TABLE economy_life_recovery (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    account_id      uuid        NOT NULL REFERENCES economy_account (id),
    attempt_id      uuid        NOT NULL,
    life_entry_id   uuid        REFERENCES economy_life_entry (id),
    lives_after     integer     NOT NULL CHECK (lives_after >= 0),
    created_at      timestamptz NOT NULL,
    CONSTRAINT economy_life_recovery_attempt_key UNIQUE (organization_id, attempt_id)
);
