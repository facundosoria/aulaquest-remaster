-- La lista (padrón) de una cohorte: quiénes se esperan. Tiene datos personales: nombre, correo y legajo.
CREATE TABLE courses_roster_entry (
    id              uuid         PRIMARY KEY,
    version         integer      NOT NULL,
    organization_id uuid         NOT NULL,
    cohort_id       uuid         NOT NULL REFERENCES courses_cohort (id),
    email           varchar(255) NOT NULL,
    first_names     varchar(100) NOT NULL,
    last_names      varchar(100) NOT NULL,
    student_number  varchar(30),
    status          varchar(20)  NOT NULL,
    queued_at       timestamptz,
    invited_at      timestamptz,
    -- La cuenta que usó la fila para quedar inscripta.
    account_id      uuid,
    created_by      uuid         NOT NULL,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT courses_roster_entry_status_check
        CHECK (status IN ('NOT_INVITED', 'QUEUED', 'INVITED', 'CANNOT_INVITE', 'ENROLLED')),
    CONSTRAINT courses_roster_entry_email_key UNIQUE (cohort_id, email)
);

CREATE UNIQUE INDEX courses_roster_entry_student_number_key ON courses_roster_entry (cohort_id, student_number)
    WHERE student_number IS NOT NULL;
CREATE INDEX courses_roster_entry_listing_idx ON courses_roster_entry (organization_id, cohort_id, last_names,
    first_names, email);
-- Lo que espera ser invitado, de todas las organizaciones, por orden de llegada.
CREATE INDEX courses_roster_entry_queue_idx ON courses_roster_entry (queued_at) WHERE status = 'QUEUED';
