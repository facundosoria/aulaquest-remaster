-- challenges: el desafío, su versión congelada al publicar, el intento y el resultado de cada alumno en
-- cada desafío. Todas por organización. Sin claves foráneas a tablas de otros módulos (PLAN.md §11 n.º 47).

CREATE TABLE challenges_challenge (
    id                 uuid         PRIMARY KEY,
    organization_id    uuid         NOT NULL,
    cohort_id          uuid         NOT NULL,
    kind               varchar(20)  NOT NULL,
    status             varchar(20)  NOT NULL,
    -- varchar cuenta caracteres, no bytes: el código recorta y cuenta igual.
    title              varchar(100) NOT NULL,
    description        text,
    difficulty         varchar(20)  NOT NULL,
    mandatory          boolean      NOT NULL,
    retries            integer      NOT NULL,
    approval_threshold integer      NOT NULL,
    time_limit_minutes integer,
    due_at             timestamptz,
    coins              integer,
    xp                 integer,
    counted_attempt    varchar(20)  NOT NULL,
    correction_release varchar(20)  NOT NULL,
    created_by         uuid         NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    published_at       timestamptz,
    archived_at        timestamptz,
    CONSTRAINT challenges_challenge_kind_check CHECK (kind IN ('THEORETICAL')),
    CONSTRAINT challenges_challenge_status_check CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT challenges_challenge_title_check CHECK (char_length(title) BETWEEN 1 AND 100),
    CONSTRAINT challenges_challenge_description_check CHECK (char_length(description) <= 20000),
    CONSTRAINT challenges_challenge_difficulty_check CHECK (difficulty IN ('BASIC', 'MEDIUM', 'ADVANCED')),
    CONSTRAINT challenges_challenge_retries_check CHECK (retries >= 0),
    CONSTRAINT challenges_challenge_threshold_check CHECK (approval_threshold BETWEEN 0 AND 100),
    CONSTRAINT challenges_challenge_time_check CHECK (time_limit_minutes BETWEEN 1 AND 10080),
    CONSTRAINT challenges_challenge_coins_check CHECK (coins BETWEEN 0 AND 100000),
    CONSTRAINT challenges_challenge_xp_check CHECK (xp BETWEEN 0 AND 100000),
    CONSTRAINT challenges_challenge_counted_check CHECK (counted_attempt IN ('BEST', 'LAST', 'FIRST_PASSED')),
    CONSTRAINT challenges_challenge_release_check
        CHECK (correction_release IN ('ON_PASS', 'AFTER_DUE_DATE', 'NEVER')),
    CONSTRAINT challenges_challenge_published_check CHECK ((status = 'DRAFT') = (published_at IS NULL) OR status = 'ARCHIVED'),
    CONSTRAINT challenges_challenge_archived_check CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL))
);

CREATE INDEX challenges_challenge_cohort_idx ON challenges_challenge (cohort_id, created_at DESC, id DESC);

-- La configuración congelada al publicar. Hoy solo hay versión 1 (challenges-versiones suma las demás).
CREATE TABLE challenges_version (
    id                 uuid        PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    challenge_id       uuid        NOT NULL REFERENCES challenges_challenge (id),
    number             integer     NOT NULL,
    difficulty         varchar(20) NOT NULL,
    mandatory          boolean     NOT NULL,
    retries            integer     NOT NULL,
    approval_threshold integer     NOT NULL,
    time_limit_minutes integer,
    due_at             timestamptz,
    coins              integer,
    xp                 integer,
    counted_attempt    varchar(20) NOT NULL,
    correction_release varchar(20) NOT NULL,
    created_at         timestamptz NOT NULL,
    CONSTRAINT challenges_version_number_key UNIQUE (organization_id, challenge_id, number),
    CONSTRAINT challenges_version_number_check CHECK (number >= 1),
    CONSTRAINT challenges_version_difficulty_check CHECK (difficulty IN ('BASIC', 'MEDIUM', 'ADVANCED')),
    CONSTRAINT challenges_version_retries_check CHECK (retries >= 0),
    CONSTRAINT challenges_version_threshold_check CHECK (approval_threshold BETWEEN 0 AND 100),
    CONSTRAINT challenges_version_time_check CHECK (time_limit_minutes BETWEEN 1 AND 10080),
    CONSTRAINT challenges_version_coins_check CHECK (coins BETWEEN 0 AND 100000),
    CONSTRAINT challenges_version_xp_check CHECK (xp BETWEEN 0 AND 100000),
    CONSTRAINT challenges_version_counted_check CHECK (counted_attempt IN ('BEST', 'LAST', 'FIRST_PASSED')),
    CONSTRAINT challenges_version_release_check
        CHECK (correction_release IN ('ON_PASS', 'AFTER_DUE_DATE', 'NEVER'))
);

CREATE TABLE challenges_attempt (
    id                 uuid         PRIMARY KEY,
    organization_id    uuid         NOT NULL,
    challenge_id       uuid         NOT NULL REFERENCES challenges_challenge (id),
    version_id         uuid         NOT NULL REFERENCES challenges_version (id),
    cohort_id          uuid         NOT NULL,
    student_id         uuid         NOT NULL,
    number             integer      NOT NULL,
    status             varchar(20)  NOT NULL,
    life_at_stake      boolean      NOT NULL,
    opened_at          timestamptz  NOT NULL,
    expires_at         timestamptz,
    closed_at          timestamptz,
    closed_by          varchar(20),
    score              numeric(5,2),
    passed             boolean,
    -- Congeladas al abrir, con PAR-03 y PAR-01 de ese momento.
    reward_coins       integer      NOT NULL,
    reward_xp_max      integer      NOT NULL,
    -- El alumno ya había aprobado al abrirlo: no paga ni pone vida.
    rewards_suppressed boolean      NOT NULL,
    coins_awarded      integer,
    xp_awarded         integer,
    life_lost          boolean,
    CONSTRAINT challenges_attempt_number_key UNIQUE (organization_id, challenge_id, student_id, number),
    CONSTRAINT challenges_attempt_number_check CHECK (number >= 1),
    CONSTRAINT challenges_attempt_status_check CHECK (status IN ('OPEN', 'GRADED', 'CANCELLED')),
    CONSTRAINT challenges_attempt_closed_by_check CHECK (closed_by IN ('STUDENT', 'EXPIRY')),
    CONSTRAINT challenges_attempt_score_check CHECK (score BETWEEN 0 AND 100),
    CONSTRAINT challenges_attempt_rewards_check CHECK (reward_coins >= 0 AND reward_xp_max >= 0),
    CONSTRAINT challenges_attempt_open_check CHECK (status <> 'OPEN' OR (closed_at IS NULL AND closed_by IS NULL
        AND score IS NULL AND passed IS NULL AND coins_awarded IS NULL AND xp_awarded IS NULL AND life_lost IS NULL)),
    CONSTRAINT challenges_attempt_graded_check CHECK (status <> 'GRADED' OR (closed_at IS NOT NULL
        AND closed_by IS NOT NULL AND score IS NOT NULL AND passed IS NOT NULL AND coins_awarded >= 0
        AND xp_awarded >= 0 AND life_lost IS NOT NULL)),
    CONSTRAINT challenges_attempt_cancelled_check CHECK (status <> 'CANCELLED' OR (closed_at IS NOT NULL
        AND closed_by IS NOT NULL AND score IS NULL AND passed IS NULL AND coins_awarded IS NULL
        AND xp_awarded IS NULL AND life_lost IS NULL))
);

-- Nunca dos abiertos del mismo alumno en el mismo desafío, como el viejo (ec-mig/V7:2-5).
CREATE UNIQUE INDEX challenges_attempt_open_key ON challenges_attempt (organization_id, challenge_id, student_id) WHERE status = 'OPEN';
-- Lo que recorre la tarea de vencimiento.
CREATE INDEX challenges_attempt_expiry_idx ON challenges_attempt (status, expires_at);
-- Lo que mira el archivo de una cohorte.
CREATE INDEX challenges_attempt_cohort_open_idx ON challenges_attempt (cohort_id) WHERE status = 'OPEN';

-- Uno por alumno y desafío. Es el cerrojo de todo lo que hace ese alumno en ese desafío.
CREATE TABLE challenges_result (
    id                 uuid         PRIMARY KEY,
    organization_id    uuid         NOT NULL,
    challenge_id       uuid         NOT NULL REFERENCES challenges_challenge (id),
    cohort_id          uuid         NOT NULL,
    student_id         uuid         NOT NULL,
    status             varchar(20)  NOT NULL,
    attempts           integer      NOT NULL,
    counted_attempt_id uuid         REFERENCES challenges_attempt (id),
    counted_score      numeric(5,2),
    first_passed_at    timestamptz,
    last_attempt_at    timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    CONSTRAINT challenges_result_student_key UNIQUE (organization_id, challenge_id, student_id),
    CONSTRAINT challenges_result_status_check CHECK (status IN ('IN_PROGRESS', 'PASSED', 'FAILED')),
    CONSTRAINT challenges_result_attempts_check CHECK (attempts >= 1),
    CONSTRAINT challenges_result_score_check CHECK (counted_score BETWEEN 0 AND 100),
    CONSTRAINT challenges_result_passed_check CHECK ((status = 'PASSED') = (first_passed_at IS NOT NULL))
);

CREATE INDEX challenges_result_cohort_student_idx ON challenges_result (cohort_id, student_id);
