-- La corrección manual: una fila por intento que tuvo que esperar al docente, y la devolución de cada pregunta.
CREATE TABLE theoretical_grading (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    attempt_id       uuid        NOT NULL,
    cohort_id        uuid        NOT NULL,
    challenge_id     uuid        NOT NULL,
    student_id       uuid        NOT NULL,
    submitted_at     timestamptz NOT NULL,
    open_questions   int         NOT NULL CHECK (open_questions >= 1),
    graded_by        uuid,
    graded_at        timestamptz,
    done_at          timestamptz,
    CONSTRAINT theoretical_grading_attempt_key UNIQUE (organization_id, attempt_id)
);

-- La lista de pendientes de una cohorte, del que se entregó primero al último.
CREATE INDEX theoretical_grading_pending_idx ON theoretical_grading (organization_id, cohort_id, submitted_at, id)
    WHERE done_at IS NULL;

ALTER TABLE theoretical_attempt_question ADD COLUMN feedback varchar(2000);
