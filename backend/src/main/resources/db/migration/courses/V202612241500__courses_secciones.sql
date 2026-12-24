-- Las secciones del material de una cohorte. Un solo nivel; nacen ocultas.
CREATE TABLE courses_section (
    id              uuid          PRIMARY KEY,
    version         integer       NOT NULL,
    organization_id uuid          NOT NULL,
    cohort_id       uuid          NOT NULL REFERENCES courses_cohort (id),
    title           varchar(200)  NOT NULL,
    description     varchar(2000),
    position        integer       NOT NULL,
    visible         boolean       NOT NULL,
    created_at      timestamptz   NOT NULL,
    created_by      uuid          NOT NULL,
    updated_at      timestamptz   NOT NULL,
    updated_by      uuid          NOT NULL,
    CONSTRAINT courses_section_position_check CHECK (position >= 0)
);

CREATE INDEX courses_section_cohort_idx ON courses_section (organization_id, cohort_id, position, id);
