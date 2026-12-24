-- Cuándo se borró cada archivo: en el disco queda 7 días más (docs/specs/courses-contenidos).
CREATE TABLE courses_deleted_file (
    file_id         uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    cohort_id       uuid NOT NULL REFERENCES courses_cohort (id),
    deleted_at      timestamptz NOT NULL
);

CREATE INDEX courses_deleted_file_when_idx ON courses_deleted_file (deleted_at);
