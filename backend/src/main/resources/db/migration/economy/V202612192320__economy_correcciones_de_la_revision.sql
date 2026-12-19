-- Correcciones de la revisión de economy. Las migraciones anteriores no se editan.

-- La cuenta de un alumno retirado que después se archiva queda archivada, pero él ya no la ve: el
-- viejo pedía que la cuenta estuviera activa al archivar
-- (GatewayCourseAuthorizationAdapter.java:144-152). Solo una archivada puede llevarlo.
ALTER TABLE economy_account ADD COLUMN withdrawn_at_archive boolean NOT NULL DEFAULT false;
ALTER TABLE economy_account ADD CONSTRAINT economy_account_withdrawn_at_archive_check
    CHECK (NOT withdrawn_at_archive OR status = 'ARCHIVED');

-- El id de un ajuste lo pone quien lo pide: es único dentro de su organización, no en toda la base.
-- Así una organización no sabe si otra ya usó un id.
ALTER TABLE economy_coin_grant DROP CONSTRAINT economy_coin_grant_pkey;
ALTER TABLE economy_coin_grant ADD CONSTRAINT economy_coin_grant_pkey PRIMARY KEY (organization_id, id);

-- Lo mismo con el intento de un desafío: una reserva por intento dentro de la organización.
ALTER TABLE economy_life_hold DROP CONSTRAINT economy_life_hold_attempt_key;
ALTER TABLE economy_life_hold ADD CONSTRAINT economy_life_hold_attempt_key UNIQUE (organization_id, attempt_id);

-- Constancia de cada liquidación de un intento, aunque no haya movido nada (desaprobado sin vida en
-- juego, aprobado sin premio, premio cortado en el máximo): la segunda liquidación la encuentra acá y
-- devuelve lo mismo. Lleva el asiento que dejó, si dejó uno.
CREATE TABLE economy_settlement (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    account_id      uuid        NOT NULL REFERENCES economy_account (id),
    attempt_id      uuid        NOT NULL,
    passed          boolean     NOT NULL,
    coin_entry_id   uuid        REFERENCES economy_coin_entry (id),
    life_entry_id   uuid        REFERENCES economy_life_entry (id),
    created_at      timestamptz NOT NULL,
    CONSTRAINT economy_settlement_attempt_key UNIQUE (organization_id, attempt_id),
    -- Aprobado puede dejar monedas y nunca pierde una vida; desaprobado, al revés.
    CONSTRAINT economy_settlement_entries_check
        CHECK ((passed AND life_entry_id IS NULL) OR (NOT passed AND coin_entry_id IS NULL))
);
