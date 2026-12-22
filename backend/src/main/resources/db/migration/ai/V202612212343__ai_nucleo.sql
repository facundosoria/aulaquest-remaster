-- Núcleo de ai: los ajustes de cada organización, los contadores de cupo del día, el consumo y la
-- conversación del tutor. Todo es de una organización; organization_id no lleva clave foránea (la
-- tabla de organizaciones es de identity), y las cuentas, los intentos y los desafíos son solo un uuid.

-- Sin fila, la IA está apagada.
CREATE TABLE ai_org_settings (
    id                           uuid          PRIMARY KEY,
    organization_id              uuid          NOT NULL,
    enabled                      boolean       NOT NULL,
    tutor_enabled                boolean       NOT NULL,
    org_daily_calls              integer       NOT NULL,
    org_daily_tokens             bigint        NOT NULL,
    org_daily_cost_usd           numeric(10,2) NOT NULL,
    user_daily_calls             integer       NOT NULL,
    user_daily_tokens            bigint        NOT NULL,
    tutor_messages_per_challenge integer       NOT NULL,
    updated_by                   uuid          NOT NULL,
    updated_at                   timestamptz   NOT NULL,
    CONSTRAINT ai_org_settings_organization UNIQUE (organization_id),
    CONSTRAINT ai_org_settings_limits_check
        CHECK (org_daily_calls >= 0 AND org_daily_tokens >= 0 AND org_daily_cost_usd >= 0
               AND user_daily_calls >= 0 AND user_daily_tokens >= 0 AND tutor_messages_per_challenge >= 0)
);

-- Un contador por organización y día, y uno por usuario y día. Se cambian con la fila bloqueada.
CREATE TABLE ai_quota_counter (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL,
    day               date          NOT NULL,
    scope             varchar(10)   NOT NULL,
    account_id        uuid,
    calls             integer       NOT NULL,
    tokens            bigint        NOT NULL,
    cost_usd          numeric(12,6) NOT NULL,
    reserved_calls    integer       NOT NULL,
    reserved_tokens   bigint        NOT NULL,
    reserved_cost_usd numeric(12,6) NOT NULL,
    updated_at        timestamptz   NOT NULL,
    -- NULLS NOT DISTINCT: el contador de la organización no tiene cuenta y sigue siendo uno por día.
    CONSTRAINT ai_quota_counter_key UNIQUE NULLS NOT DISTINCT (organization_id, day, scope, account_id),
    CONSTRAINT ai_quota_counter_scope_check
        CHECK ((scope = 'ORG' AND account_id IS NULL) OR (scope = 'USER' AND account_id IS NOT NULL)),
    CONSTRAINT ai_quota_counter_amounts_check
        CHECK (calls >= 0 AND tokens >= 0 AND cost_usd >= 0
               AND reserved_calls >= 0 AND reserved_tokens >= 0 AND reserved_cost_usd >= 0)
);

-- El consumo: números y nada del pedido ni de la respuesta.
CREATE TABLE ai_usage (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    day             date          NOT NULL,
    function        varchar(40)   NOT NULL,
    account_id      uuid          NOT NULL,
    outcome         varchar(20)   NOT NULL,
    failure         varchar(20),
    attempts        integer       NOT NULL,
    input_tokens    integer       NOT NULL,
    output_tokens   integer       NOT NULL,
    cost_usd        numeric(12,6) NOT NULL,
    latency_ms      bigint        NOT NULL,
    provider        varchar(40)   NOT NULL,
    model           varchar(100),
    created_at      timestamptz   NOT NULL,
    CONSTRAINT ai_usage_outcome_check CHECK (outcome IN ('OK', 'FAILED', 'UNAVAILABLE')),
    CONSTRAINT ai_usage_failure_check CHECK (outcome <> 'OK' OR failure IS NULL),
    CONSTRAINT ai_usage_amounts_check
        CHECK (attempts >= 0 AND input_tokens >= 0 AND output_tokens >= 0 AND cost_usd >= 0 AND latency_ms >= 0)
);
CREATE INDEX ai_usage_day ON ai_usage (organization_id, day);

CREATE TABLE ai_tutor_message (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    attempt_id      uuid        NOT NULL,
    challenge_id    uuid        NOT NULL,
    student_id      uuid        NOT NULL,
    role            varchar(10) NOT NULL,
    text            text        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT ai_tutor_message_role_check CHECK (role IN ('STUDENT', 'TUTOR')),
    -- char_length cuenta caracteres, no bytes.
    CONSTRAINT ai_tutor_message_text_check CHECK (char_length(text) <= 8000)
);
CREATE INDEX ai_tutor_message_attempt ON ai_tutor_message (attempt_id, created_at);
CREATE INDEX ai_tutor_message_student ON ai_tutor_message (challenge_id, student_id);
