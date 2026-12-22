-- Los desafíos prácticos: la conexión de la organización con GitHub y su flujo, el contenido de un desafío, el
-- espacio de trabajo de un intento y sus entregas. organization_id, challenge_id, attempt_id, cohort_id y los ids
-- de personas no llevan clave foránea (son de identity, courses y challenges). Ninguna columna guarda un token, un
-- secreto ni la salida de la corrida. Plan en docs/specs/practical/plan.md, "Datos".

CREATE TABLE practical_git_connection (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    provider         varchar(20)  NOT NULL,
    account_login    varchar(39)  NOT NULL,
    installation_id  bigint       NOT NULL,
    status           varchar(20)  NOT NULL,
    connected_by     uuid         NOT NULL,
    connected_at     timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    CONSTRAINT practical_git_connection_organization_key UNIQUE (organization_id),
    CONSTRAINT practical_git_connection_installation_key UNIQUE (installation_id),
    CONSTRAINT practical_git_connection_provider_check CHECK (provider IN ('GITHUB')),
    CONSTRAINT practical_git_connection_status_check CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT practical_git_connection_installation_check CHECK (installation_id > 0)
);

-- El flujo de conexión: del state solo queda su SHA-256. Sin filtro de organización, porque el callback de GitHub
-- no sabe de qué organización es hasta leer el state.
CREATE TABLE practical_git_install_flow (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    state_hash       char(64)     NOT NULL,
    requested_by     uuid         NOT NULL,
    expires_at       timestamptz  NOT NULL,
    -- Usado por el callback o anulado por un pedido nuevo: no vuelve a servir.
    consumed_at      timestamptz,
    CONSTRAINT practical_git_install_flow_state_key UNIQUE (state_hash)
);

-- Un solo flujo pendiente por organización, también con dos pedidos a la vez.
CREATE UNIQUE INDEX practical_git_install_flow_pending_key
    ON practical_git_install_flow (organization_id) WHERE consumed_at IS NULL;

CREATE TABLE practical_content (
    id                  uuid          PRIMARY KEY,
    organization_id     uuid          NOT NULL,
    challenge_id        uuid          NOT NULL,
    template_owner      varchar(39)   NOT NULL,
    template_name       varchar(100)  NOT NULL,
    profile             varchar(40)   NOT NULL,
    timeout_seconds     integer,
    memory_mb           integer,
    suites              jsonb         NOT NULL,
    verified_main_sha   char(40),
    verified_tests_sha  char(40),
    verified_at         timestamptz,
    frozen_main_sha     char(40),
    frozen_tests_sha    char(40),
    frozen_at           timestamptz,
    updated_by          uuid          NOT NULL,
    updated_at          timestamptz   NOT NULL,
    CONSTRAINT practical_content_challenge_key UNIQUE (organization_id, challenge_id),
    CONSTRAINT practical_content_suites_check CHECK (octet_length(suites::text) <= 262144),
    CONSTRAINT practical_content_verified_check CHECK (
        (verified_at IS NULL) = (verified_main_sha IS NULL) AND (verified_at IS NULL) = (verified_tests_sha IS NULL)),
    CONSTRAINT practical_content_frozen_check CHECK (
        (frozen_at IS NULL) = (frozen_main_sha IS NULL) AND (frozen_at IS NULL) = (frozen_tests_sha IS NULL))
);

CREATE TABLE practical_workspace (
    id                       uuid          PRIMARY KEY,
    organization_id          uuid          NOT NULL,
    attempt_id               uuid          NOT NULL,
    challenge_id             uuid          NOT NULL,
    cohort_id                uuid          NOT NULL,
    student_id               uuid          NOT NULL,
    status                   varchar(20)   NOT NULL,
    repo_owner               varchar(39)   NOT NULL,
    repo_name                varchar(100)  NOT NULL,
    head_sha                 char(40),
    provisioning_started_at  timestamptz,
    save_window_start        timestamptz,
    save_count               integer       NOT NULL,
    created_at               timestamptz   NOT NULL,
    updated_at               timestamptz   NOT NULL,
    CONSTRAINT practical_workspace_attempt_key UNIQUE (organization_id, attempt_id),
    CONSTRAINT practical_workspace_status_check CHECK (status IN ('PENDING', 'PROVISIONING', 'READY')),
    CONSTRAINT practical_workspace_provisioning_check
        CHECK (status <> 'PROVISIONING' OR provisioning_started_at IS NOT NULL),
    CONSTRAINT practical_workspace_head_check CHECK ((status = 'READY') = (head_sha IS NOT NULL)),
    CONSTRAINT practical_workspace_saves_check CHECK (save_count >= 0)
);

CREATE TABLE practical_submission (
    id               uuid          PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    attempt_id       uuid          NOT NULL,
    challenge_id     uuid          NOT NULL,
    student_id       uuid          NOT NULL,
    number           integer       NOT NULL,
    commit_sha       char(40),
    request_key      varchar(100),
    job_count        integer       NOT NULL,
    status           varchar(20)   NOT NULL,
    requested_by     varchar(20)   NOT NULL,
    score            numeric(5,2),
    outcome          varchar(20),
    reason           varchar(100),
    suite_points     jsonb,
    created_at       timestamptz   NOT NULL,
    updated_at       timestamptz   NOT NULL,
    graded_at        timestamptz,
    CONSTRAINT practical_submission_number_key UNIQUE (organization_id, attempt_id, number),
    CONSTRAINT practical_submission_request_key UNIQUE (organization_id, request_key),
    CONSTRAINT practical_submission_number_check CHECK (number BETWEEN 1 AND 5),
    CONSTRAINT practical_submission_job_count_check CHECK (job_count BETWEEN 0 AND 3),
    CONSTRAINT practical_submission_status_check CHECK (status IN ('QUEUED', 'GRADED', 'FAILED')),
    CONSTRAINT practical_submission_requested_by_check CHECK (requested_by IN ('STUDENT', 'EXPIRY')),
    CONSTRAINT practical_submission_outcome_check
        CHECK (outcome IN ('COMPLETED', 'TIMEOUT', 'MEMORY_LIMIT', 'REJECTED')),
    CONSTRAINT practical_submission_score_check CHECK (score BETWEEN 0 AND 100),
    -- Con nota y su hora si y solo si está corregida.
    CONSTRAINT practical_submission_graded_check CHECK (
        (status = 'GRADED') = (score IS NOT NULL) AND (status = 'GRADED') = (graded_at IS NOT NULL)),
    -- Sin commit, sin clave y sin trabajos solo cuando no se entregó nada.
    CONSTRAINT practical_submission_delivered_check CHECK (
        CASE WHEN commit_sha IS NULL
             THEN reason IS NOT DISTINCT FROM 'NOTHING_DELIVERED' AND request_key IS NULL AND job_count = 0
                  AND status = 'GRADED'
             ELSE request_key IS NOT NULL AND job_count >= 1
        END)
);

-- Una sola entrega en cola por intento.
CREATE UNIQUE INDEX practical_submission_queued_key
    ON practical_submission (organization_id, attempt_id) WHERE status = 'QUEUED';
-- La tarea de reconstrucción: las que están en cola hace rato y las que tienen nota.
CREATE INDEX practical_submission_status_idx ON practical_submission (status, updated_at);
