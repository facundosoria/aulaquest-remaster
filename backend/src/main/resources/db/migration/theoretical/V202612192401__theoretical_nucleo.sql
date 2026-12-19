-- theoretical: el banco de preguntas de cada cohorte con sus versiones, la composición de cada desafío
-- teórico, las preguntas que recibió cada intento y las respuestas. Todas por organización. Sin claves
-- foráneas a tablas de otros módulos (PLAN.md §11 n.º 47): cohorte, desafío e intento son ids.

CREATE TABLE theoretical_question (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    cohort_id        uuid        NOT NULL,
    author_id        uuid        NOT NULL,
    type             varchar(20) NOT NULL,
    current_version  int         NOT NULL CHECK (current_version >= 1),
    deleted_at       timestamptz,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    CONSTRAINT theoretical_question_type_check CHECK (type IN
        ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER', 'NUMERIC', 'MATCHING', 'ORDERING'))
);

CREATE INDEX theoretical_question_bank_idx ON theoretical_question (organization_id, cohort_id, created_at DESC, id DESC)
    WHERE deleted_at IS NULL;

-- Una versión no cambia nunca: la composición y el intento apuntan a ella.
CREATE TABLE theoretical_question_version (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    question_id      uuid        NOT NULL REFERENCES theoretical_question (id),
    number           int         NOT NULL CHECK (number >= 1),
    type             varchar(20) NOT NULL,
    -- El código recorta y cuenta caracteres igual que char_length.
    statement        text        NOT NULL CHECK (char_length(statement) BETWEEN 1 AND 10000),
    -- jsonb no tiene tope propio: el tope (262.144 entre los dos) lo pone QuestionShapes antes de guardar.
    payload          jsonb       NOT NULL,
    answer_key       jsonb       NOT NULL,
    created_by       uuid        NOT NULL,
    created_at       timestamptz NOT NULL,
    CONSTRAINT theoretical_question_version_number_key UNIQUE (organization_id, question_id, number)
);

CREATE TABLE theoretical_composition (
    id                 uuid        PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    challenge_id       uuid        NOT NULL,
    cohort_id          uuid        NOT NULL,
    shuffle_questions  boolean     NOT NULL,
    frozen_at          timestamptz,
    updated_by         uuid        NOT NULL,
    updated_at         timestamptz NOT NULL,
    CONSTRAINT theoretical_composition_challenge_key UNIQUE (organization_id, challenge_id)
);

CREATE TABLE theoretical_composition_pool (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    composition_id   uuid        NOT NULL REFERENCES theoretical_composition (id),
    key              varchar(40) NOT NULL,
    draw_count       int         NOT NULL CHECK (draw_count >= 1),
    CONSTRAINT theoretical_composition_pool_key UNIQUE (organization_id, composition_id, key)
);

CREATE TABLE theoretical_composition_entry (
    id                   uuid         PRIMARY KEY,
    organization_id      uuid         NOT NULL,
    composition_id       uuid         NOT NULL REFERENCES theoretical_composition (id),
    position             int          NOT NULL CHECK (position >= 1),
    question_version_id  uuid         NOT NULL REFERENCES theoretical_question_version (id),
    points               numeric(5,2) NOT NULL CHECK (points > 0 AND points <= 100),
    pool_id              uuid         REFERENCES theoretical_composition_pool (id),
    CONSTRAINT theoretical_composition_entry_position_key UNIQUE (organization_id, composition_id, position),
    CONSTRAINT theoretical_composition_entry_version_key UNIQUE (organization_id, composition_id, question_version_id)
);

-- Lo que recibió cada intento al abrirse: qué versión, cuánto vale y el orden mostrado de emparejar y ordenar.
CREATE TABLE theoretical_attempt_question (
    id                   uuid         PRIMARY KEY,
    organization_id      uuid         NOT NULL,
    attempt_id           uuid         NOT NULL,
    position             int          NOT NULL CHECK (position >= 1),
    question_version_id  uuid         NOT NULL REFERENCES theoretical_question_version (id),
    points               numeric(5,2) NOT NULL CHECK (points > 0 AND points <= 100),
    display_order        jsonb,
    earned               numeric(6,2) CHECK (earned BETWEEN -100 AND 100),
    CONSTRAINT theoretical_attempt_question_position_key UNIQUE (organization_id, attempt_id, position)
);

-- Una respuesta por pregunta del intento; guardarla otra vez la reemplaza. Tope (5.000) en el código.
CREATE TABLE theoretical_answer (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    attempt_id       uuid        NOT NULL,
    position         int         NOT NULL CHECK (position >= 1),
    answer           jsonb       NOT NULL,
    saved_at         timestamptz NOT NULL,
    CONSTRAINT theoretical_answer_position_key UNIQUE (organization_id, attempt_id, position)
);
