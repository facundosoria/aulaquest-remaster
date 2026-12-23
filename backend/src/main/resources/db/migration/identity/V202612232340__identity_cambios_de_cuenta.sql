-- La constancia de quién le hizo qué a una cuenta. Solo se inserta.
CREATE TABLE identity_account_change (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL REFERENCES identity_organization (id),
    -- Nulo: lo hizo quien opera el servidor, con un comando.
    actor_id        uuid         REFERENCES identity_account (id),
    account_id      uuid         NOT NULL REFERENCES identity_account (id),
    action          varchar(30)  NOT NULL,
    previous_value  varchar(255),
    new_value       varchar(255),
    created_at      timestamptz  NOT NULL
);

CREATE INDEX identity_account_change_account_idx ON identity_account_change (organization_id, account_id, created_at);
