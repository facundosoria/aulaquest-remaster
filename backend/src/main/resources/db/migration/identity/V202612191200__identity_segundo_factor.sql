-- Segundo factor y recuperación: lo que en el sistema viejo vivía en Redis con vencimiento.
-- Acá vence por fecha y lo borra la purga diaria de identity.

-- Nulo: la organización sigue lo que diga la instalación.
ALTER TABLE identity_organization ADD COLUMN email_second_factor boolean;

CREATE TABLE identity_attempt_counter (
    id                uuid        PRIMARY KEY,
    version           integer     NOT NULL,
    organization_id   uuid        NOT NULL REFERENCES identity_organization (id),
    bucket            varchar(30) NOT NULL,
    -- SHA-256 de la clave por la que se cuenta (el email): no quedan emails de gente sin cuenta.
    key_hash          varchar(64) NOT NULL,
    window_started_at timestamptz,
    attempts          integer     NOT NULL,
    strikes           integer     NOT NULL,
    last_strike_at    timestamptz,
    locked_until      timestamptz,
    updated_at        timestamptz NOT NULL,
    CONSTRAINT identity_attempt_counter_key UNIQUE (organization_id, bucket, key_hash)
);

CREATE INDEX identity_attempt_counter_updated_idx ON identity_attempt_counter (updated_at);

CREATE TABLE identity_login_challenge (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity_organization (id),
    account_id      uuid        NOT NULL REFERENCES identity_account (id),
    -- SHA-256 del código de seis dígitos.
    code_hash       varchar(64) NOT NULL,
    failed_attempts integer     NOT NULL,
    created_at      timestamptz NOT NULL,
    expires_at      timestamptz NOT NULL,
    consumed_at     timestamptz
);

CREATE INDEX identity_login_challenge_account_idx ON identity_login_challenge (account_id);
CREATE INDEX identity_login_challenge_expires_idx ON identity_login_challenge (expires_at);

CREATE TABLE identity_one_time_token (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity_organization (id),
    account_id      uuid        NOT NULL REFERENCES identity_account (id),
    purpose         varchar(20) NOT NULL,
    token_hash      varchar(64) NOT NULL,
    created_at      timestamptz NOT NULL,
    expires_at      timestamptz NOT NULL,
    used_at         timestamptz,
    CONSTRAINT identity_one_time_token_hash_key UNIQUE (token_hash)
);

CREATE INDEX identity_one_time_token_account_idx ON identity_one_time_token (account_id, purpose);
CREATE INDEX identity_one_time_token_expires_idx ON identity_one_time_token (expires_at);

-- La purga borra las sesiones vencidas por esta columna.
CREATE INDEX identity_session_expires_idx ON identity_session (expires_at);
