-- Núcleo de identity: organizaciones, cuentas, sesiones y tokens de renovación.

CREATE TABLE identity_organization (
    id         uuid         PRIMARY KEY,
    version    integer      NOT NULL,
    slug       varchar(40)  NOT NULL,
    name       varchar(160) NOT NULL,
    status     varchar(20)  NOT NULL,
    created_at timestamptz  NOT NULL,
    CONSTRAINT identity_organization_slug_key UNIQUE (slug),
    CONSTRAINT identity_organization_name_key UNIQUE (name),
    CONSTRAINT identity_organization_slug_format CHECK (slug ~ '^[a-z0-9][a-z0-9-]{2,39}$'),
    CONSTRAINT identity_organization_status_check CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE identity_account (
    id                   uuid         PRIMARY KEY,
    version              integer      NOT NULL,
    organization_id      uuid         NOT NULL REFERENCES identity_organization (id),
    email                varchar(255) NOT NULL,
    first_names          varchar(100) NOT NULL,
    last_names           varchar(100) NOT NULL,
    role                 varchar(20)  NOT NULL,
    status               varchar(20)  NOT NULL,
    password_hash        varchar(72)  NOT NULL,
    must_change_password boolean      NOT NULL,
    created_at           timestamptz  NOT NULL,
    deactivated_at       timestamptz,
    CONSTRAINT identity_account_role_check CHECK (role IN ('ADMIN', 'GESTOR', 'PROFESSOR', 'STUDENT')),
    CONSTRAINT identity_account_status_check
        CHECK (status IN ('PENDING_EMAIL', 'PENDING_COURSE', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED')),
    CONSTRAINT identity_account_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT identity_account_deactivated_check CHECK ((status = 'DEACTIVATED') = (deactivated_at IS NOT NULL))
);

-- Una cuenta desactivada libera su email: la unicidad vale solo entre las que siguen vivas.
CREATE UNIQUE INDEX identity_account_email_key ON identity_account (organization_id, email)
    WHERE deactivated_at IS NULL;

-- Listado de cuentas de una organización, en el orden en que se muestra.
CREATE INDEX identity_account_listing_idx ON identity_account (organization_id, last_names, first_names, id);

CREATE TABLE identity_session (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity_organization (id),
    account_id      uuid        NOT NULL REFERENCES identity_account (id),
    created_at      timestamptz NOT NULL,
    refreshed_at    timestamptz NOT NULL,
    expires_at      timestamptz NOT NULL,
    revoked_at      timestamptz,
    revoked_reason  varchar(20),
    CONSTRAINT identity_session_revoked_check CHECK ((revoked_at IS NULL) = (revoked_reason IS NULL))
);

CREATE INDEX identity_session_account_idx ON identity_session (account_id);

CREATE TABLE identity_refresh_token (
    id         uuid        PRIMARY KEY,
    session_id uuid        NOT NULL REFERENCES identity_session (id) ON DELETE CASCADE,
    -- SHA-256 en hexadecimal. El token en claro no se guarda.
    token_hash varchar(64) NOT NULL,
    created_at timestamptz NOT NULL,
    used_at    timestamptz,
    CONSTRAINT identity_refresh_token_hash_key UNIQUE (token_hash)
);

CREATE INDEX identity_refresh_token_session_idx ON identity_refresh_token (session_id);
