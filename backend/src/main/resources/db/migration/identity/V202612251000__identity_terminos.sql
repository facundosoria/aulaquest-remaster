-- Los términos legales de cada organización: un borrador que cambia, las versiones publicadas y quién aceptó cuál.
-- Lo publicado y las aceptaciones solo se insertan.
CREATE TABLE identity_terms_draft (
    id              uuid          PRIMARY KEY,
    revision        integer       NOT NULL,
    organization_id uuid          NOT NULL REFERENCES identity_organization (id),
    content         text          NOT NULL,
    summary         varchar(1000),
    updated_by      uuid          NOT NULL REFERENCES identity_account (id),
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT identity_terms_draft_organization_key UNIQUE (organization_id),
    CONSTRAINT identity_terms_draft_content_check CHECK (char_length(content) BETWEEN 1 AND 100000)
);

CREATE TABLE identity_terms_version (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL REFERENCES identity_organization (id),
    number          integer       NOT NULL,
    content         text          NOT NULL,
    content_sha256  char(64)      NOT NULL,
    summary         varchar(1000),
    published_by    uuid          NOT NULL REFERENCES identity_account (id),
    published_at    timestamptz   NOT NULL,
    required_from   timestamptz   NOT NULL,
    CONSTRAINT identity_terms_version_number_key UNIQUE (organization_id, number),
    CONSTRAINT identity_terms_version_number_check CHECK (number >= 1),
    -- En horas: con días, un cambio de horario de la zona de la sesión mueve la cuenta.
    CONSTRAINT identity_terms_version_grace_check CHECK (required_from >= published_at + interval '168 hours'),
    CONSTRAINT identity_terms_version_content_check CHECK (char_length(content) BETWEEN 1 AND 100000)
);

CREATE TABLE identity_terms_acceptance (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity_organization (id),
    account_id      uuid        NOT NULL REFERENCES identity_account (id),
    version_id      uuid        NOT NULL REFERENCES identity_terms_version (id),
    number          integer     NOT NULL,
    step            varchar(20) NOT NULL,
    accepted_at     timestamptz NOT NULL,
    CONSTRAINT identity_terms_acceptance_account_key UNIQUE (account_id, number),
    CONSTRAINT identity_terms_acceptance_step_check CHECK (step IN ('ACTIVATION', 'SESSION', 'PUBLICATION'))
);
