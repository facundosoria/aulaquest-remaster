-- La cola de corrección: el trabajo (de una organización), su entrada en la cola de toda la instalación y el
-- candado de la cola. organization_id no lleva clave foránea (la tabla de organizaciones es de identity) y
-- student_id es solo un uuid (es de identity). Plan en docs/specs/grading/plan.md, "Datos".

-- Un pedido de corrección y, al terminar, su resultado crudo. No se purga (grading-retencion).
CREATE TABLE grading_job (
    id               uuid          PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    requester        varchar(30)   NOT NULL,
    request_key      varchar(100)  NOT NULL,
    -- SHA-256 en hexadecimal de todos los datos del pedido: la misma clave con otros datos es 409.
    request_hash     varchar(64)   NOT NULL,
    student_id       uuid,
    profile          varchar(40)   NOT NULL,
    timeout_seconds  integer       NOT NULL,
    memory_mb        integer       NOT NULL,
    source_ref       varchar(500)  NOT NULL,
    tests_ref        varchar(500)  NOT NULL,
    -- Texto y no jsonb: grading solo comprueba que sea un objeto y se lo pasa al worker tal como llegó. jsonb
    -- lo reescribe (espacios, orden de las claves) y su texto puede pasar el tope que se midió al encolar.
    run_plan         text          NOT NULL,
    status           varchar(20)   NOT NULL,
    outcome          varchar(20),
    reason           varchar(100),
    suites           jsonb,
    stdout           text,
    stderr           text,
    duration_ms      integer,
    -- SHA-256 del resultado que mandó el worker: el mismo otra vez es 200 sin cambios; otro, 409. Nulo si lo
    -- cerró el monolito (SOURCE_TOO_LARGE) o si no terminó.
    result_hash      varchar(64),
    worker_id        varchar(100),
    attempts         integer       NOT NULL,
    queued_at        timestamptz   NOT NULL,
    started_at       timestamptz,
    finished_at      timestamptz,
    CONSTRAINT grading_job_request_key UNIQUE (organization_id, requester, request_key),
    CONSTRAINT grading_job_status_check CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'INFRA_FAILED')),
    CONSTRAINT grading_job_outcome_check CHECK (outcome IN ('COMPLETED', 'TIMEOUT', 'MEMORY_LIMIT', 'REJECTED')),
    CONSTRAINT grading_job_done_has_outcome_check CHECK ((status = 'DONE') = (outcome IS NOT NULL)),
    CONSTRAINT grading_job_reason_check CHECK (reason IS NULL OR outcome = 'REJECTED'),
    CONSTRAINT grading_job_finished_check CHECK ((status IN ('DONE', 'INFRA_FAILED')) = (finished_at IS NOT NULL)),
    CONSTRAINT grading_job_queued_check CHECK (status <> 'QUEUED' OR started_at IS NULL),
    CONSTRAINT grading_job_started_check CHECK (status = 'QUEUED' OR started_at IS NOT NULL),
    CONSTRAINT grading_job_attempts_check CHECK (attempts BETWEEN 0 AND 2),
    CONSTRAINT grading_job_limits_check CHECK (timeout_seconds > 0 AND memory_mb > 0),
    CONSTRAINT grading_job_run_plan_check CHECK (octet_length(run_plan) <= 262144),
    CONSTRAINT grading_job_stdout_check CHECK (octet_length(stdout) <= 65536),
    CONSTRAINT grading_job_stderr_check CHECK (octet_length(stderr) <= 65536),
    CONSTRAINT grading_job_duration_check CHECK (duration_ms BETWEEN 0 AND 86400000)
);

-- El listado del administrador: los de su organización por estado, del más viejo al más nuevo.
CREATE INDEX grading_job_status_idx ON grading_job (organization_id, status, queued_at, id);

-- La entrada del trabajo en la cola de toda la instalación: el worker sirve a todas las organizaciones.
-- QUEUED espera worker; RUNNING lo tiene uno, con su lease; CLOSED terminó y queda para reconocer el lease
-- del resultado que se repite. lease_hash es el SHA-256 del lease; el lease no se guarda.
CREATE TABLE grading_queue_entry (
    job_id            uuid          PRIMARY KEY REFERENCES grading_job (id),
    organization_id   uuid          NOT NULL,
    student_id        uuid,
    profile           varchar(40)   NOT NULL,
    status            varchar(20)   NOT NULL,
    queued_at         timestamptz   NOT NULL,
    lease_hash        varchar(64),
    lease_expires_at  timestamptz,
    worker_id         varchar(100),
    attempts          integer       NOT NULL,
    closed_at         timestamptz,
    CONSTRAINT grading_queue_entry_status_check CHECK (status IN ('QUEUED', 'RUNNING', 'CLOSED')),
    CONSTRAINT grading_queue_entry_queued_check
        CHECK (status <> 'QUEUED' OR (lease_hash IS NULL AND lease_expires_at IS NULL AND worker_id IS NULL)),
    CONSTRAINT grading_queue_entry_running_check
        CHECK (status <> 'RUNNING' OR (lease_hash IS NOT NULL AND lease_expires_at IS NOT NULL AND worker_id IS NOT NULL)),
    CONSTRAINT grading_queue_entry_closed_check CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL)),
    CONSTRAINT grading_queue_entry_closed_lease_check CHECK (status <> 'CLOSED' OR lease_expires_at IS NULL),
    CONSTRAINT grading_queue_entry_attempts_check CHECK (attempts BETWEEN 0 AND 2)
);

-- Repartir: el más viejo en cola de unos perfiles.
CREATE INDEX grading_queue_entry_claim_idx ON grading_queue_entry (status, profile, queued_at, job_id);
-- Vencer leases.
CREATE INDEX grading_queue_entry_lease_idx ON grading_queue_entry (status, lease_expires_at);
-- El cupo del alumno: sus trabajos sin terminar.
CREATE INDEX grading_queue_entry_student_idx ON grading_queue_entry (organization_id, student_id, status);

-- El candado de la cola: encolar y repartir lo toman (SELECT … FOR UPDATE) antes de contar o de elegir.
CREATE TABLE grading_queue_lock (
    id  smallint  PRIMARY KEY,
    CONSTRAINT grading_queue_lock_single_check CHECK (id = 1)
);

INSERT INTO grading_queue_lock (id) VALUES (1);
