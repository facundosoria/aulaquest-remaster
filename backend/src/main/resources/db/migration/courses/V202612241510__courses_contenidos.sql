-- Los contenidos de una sección del material. Hoy solo enlaces: las columnas de los archivos llegan con la segunda
-- entrega (docs/specs/courses-contenidos).
CREATE TABLE courses_content (
    id              uuid PRIMARY KEY,
    version         integer NOT NULL,
    organization_id uuid NOT NULL,
    cohort_id       uuid NOT NULL REFERENCES courses_cohort (id),
    section_id      uuid NOT NULL REFERENCES courses_section (id),
    kind            varchar(10) NOT NULL CHECK (kind IN ('LINK', 'FILE')),
    title           varchar(200) NOT NULL,
    description     varchar(2000),
    position        integer NOT NULL CHECK (position >= 0),
    url             varchar(2048),
    created_at      timestamptz NOT NULL,
    created_by      uuid NOT NULL,
    updated_at      timestamptz NOT NULL,
    updated_by      uuid NOT NULL,
    CHECK (kind <> 'LINK' OR url IS NOT NULL)
);

CREATE INDEX courses_content_cohort_idx ON courses_content (organization_id, cohort_id, position, id);
CREATE INDEX courses_content_section_idx ON courses_content (organization_id, section_id, position, id);
