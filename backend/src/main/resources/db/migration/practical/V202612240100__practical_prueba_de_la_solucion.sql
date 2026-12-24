-- La prueba de la solución del docente (grading-confianza/plan.md, "practical: prueba de la solución"). Solo expande.
-- Las cantidades, la imagen y las horas de la corrida son siempre las del mismo trabajo.

CREATE TABLE practical_reference_run (
    id               uuid          PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    challenge_id     uuid          NOT NULL,
    purpose          varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL,
    main_sha         char(40)      NOT NULL,
    tests_sha        char(40)      NOT NULL,
    plan_hash        char(64)      NOT NULL,
    round            integer       NOT NULL,
    job_count        integer       NOT NULL,
    request_key      varchar(100)  NOT NULL,
    next_job_at      timestamptz,
    -- La clave del trabajo cuya corrida está anotada (outcome, imagen, suites y horas).
    run_key          varchar(100),
    image            varchar(71),
    suite_counts     jsonb,
    suites           jsonb,
    outcome          varchar(20),
    reason           varchar(100),
    requested_by     uuid,
    created_at       timestamptz   NOT NULL,
    run_started_at   timestamptz,
    run_finished_at  timestamptz,
    finished_at      timestamptz,
    CONSTRAINT practical_reference_run_content_fkey FOREIGN KEY (organization_id, challenge_id)
        REFERENCES practical_content (organization_id, challenge_id),
    CONSTRAINT practical_reference_run_request_key UNIQUE (organization_id, request_key),
    CONSTRAINT practical_reference_run_purpose_check CHECK (purpose IN ('PUBLISH', 'CONTROL')),
    CONSTRAINT practical_reference_run_status_check
        CHECK (status IN ('QUEUED', 'PASSED', 'NOT_PASSED', 'FAILED', 'SUPERSEDED')),
    -- La vuelta 3 es solo de una para publicar.
    CONSTRAINT practical_reference_run_round_check
        CHECK (round BETWEEN 1 AND CASE WHEN purpose = 'PUBLISH' THEN 3 ELSE 2 END),
    CONSTRAINT practical_reference_run_job_count_check CHECK (job_count BETWEEN 1 AND 3),
    CONSTRAINT practical_reference_run_requested_check CHECK (purpose <> 'PUBLISH' OR requested_by IS NOT NULL),
    CONSTRAINT practical_reference_run_outcome_check
        CHECK (outcome IN ('COMPLETED', 'TIMEOUT', 'MEMORY_LIMIT', 'REJECTED')),
    CONSTRAINT practical_reference_run_size_check
        CHECK (octet_length(suite_counts::text) <= 65536 AND octet_length(suites::text) <= 65536),
    CONSTRAINT practical_reference_run_times_check CHECK (
        (run_started_at IS NULL) = (run_finished_at IS NULL) AND run_finished_at >= run_started_at),
    CONSTRAINT practical_reference_run_finished_check CHECK (
        (status = 'QUEUED') = (finished_at IS NULL) AND (status = 'QUEUED' OR next_job_at IS NULL)),
    CONSTRAINT practical_reference_run_run_check CHECK (
        (run_key IS NULL) = (outcome IS NULL) AND (run_key IS NULL) = (run_started_at IS NULL)),
    -- Aprobada o desaprobada, solo por la corrida del trabajo vigente.
    CONSTRAINT practical_reference_run_verdict_check
        CHECK (status NOT IN ('PASSED', 'NOT_PASSED') OR run_key IS NOT DISTINCT FROM request_key),
    CONSTRAINT practical_reference_run_reason_check
        CHECK ((status IN ('NOT_PASSED', 'FAILED')) = (reason IS NOT NULL)),
    CONSTRAINT practical_reference_run_passed_check CHECK (
        status <> 'PASSED' OR (image IS NOT NULL AND suite_counts IS NOT NULL
            AND outcome IS NOT DISTINCT FROM 'COMPLETED' AND (purpose <> 'PUBLISH' OR round >= 2)))
);

-- Una sola en cola por desafío.
CREATE UNIQUE INDEX practical_reference_run_queued_key
    ON practical_reference_run (organization_id, challenge_id) WHERE status = 'QUEUED';
CREATE INDEX practical_reference_run_challenge_idx
    ON practical_reference_run (organization_id, challenge_id, created_at);
CREATE INDEX practical_reference_run_status_idx ON practical_reference_run (organization_id, status, created_at);
