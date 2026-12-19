-- Núcleo de courses: materias, cohortes, sus docentes, inscripciones y retiros.
-- Todo es de una organización. organization_id no lleva clave foránea: la tabla de organizaciones es
-- de identity, y un módulo no ata sus tablas a las de otro. Por lo mismo, las cuentas (created_by,
-- account_id, withdrawn_by) son solo un uuid.

CREATE TABLE courses_course_base (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL,
    name              varchar(200)  NOT NULL,
    name_key          varchar(200)  NOT NULL,
    short_name        varchar(50),
    short_name_key    varchar(50),
    short_description varchar(255),
    long_description  varchar(4000),
    active            boolean       NOT NULL,
    created_at        timestamptz   NOT NULL,
    created_by        uuid          NOT NULL,
    updated_at        timestamptz   NOT NULL,
    updated_by        uuid          NOT NULL,
    CONSTRAINT courses_course_base_short_name_check CHECK ((short_name IS NULL) = (short_name_key IS NULL))
);

-- El nombre y el nombre corto no se repiten entre las materias activas (comparados por su clave).
CREATE UNIQUE INDEX courses_course_base_name_key ON courses_course_base (organization_id, name_key)
    WHERE active;
CREATE UNIQUE INDEX courses_course_base_short_name_key ON courses_course_base (organization_id, short_name_key)
    WHERE active AND short_name_key IS NOT NULL;
CREATE INDEX courses_course_base_listing_idx ON courses_course_base (organization_id, name, id);

CREATE TABLE courses_cohort (
    id                    uuid         PRIMARY KEY,
    version               integer      NOT NULL,
    organization_id       uuid         NOT NULL,
    course_base_id        uuid         NOT NULL REFERENCES courses_course_base (id),
    display_name          varchar(200),
    display_name_key      varchar(200),
    status                varchar(20)  NOT NULL,
    start_date            date         NOT NULL,
    end_date              date         NOT NULL,
    enrollment_start_date date,
    enrollment_deadline   date,
    max_students          integer,
    invitation_code       varchar(20),
    active                boolean      NOT NULL,
    created_at            timestamptz  NOT NULL,
    created_by            uuid         NOT NULL,
    updated_at            timestamptz  NOT NULL,
    updated_by            uuid         NOT NULL,
    CONSTRAINT courses_cohort_status_check CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    CONSTRAINT courses_cohort_dates_check CHECK (start_date < end_date),
    CONSTRAINT courses_cohort_enrollment_dates_check
        CHECK (enrollment_deadline IS NULL OR enrollment_start_date IS NULL OR enrollment_start_date <= enrollment_deadline),
    CONSTRAINT courses_cohort_enrollment_deadline_check CHECK (enrollment_deadline IS NULL OR enrollment_deadline <= end_date),
    CONSTRAINT courses_cohort_max_students_check CHECK (max_students IS NULL OR max_students >= 1),
    CONSTRAINT courses_cohort_display_name_check CHECK ((display_name IS NULL) = (display_name_key IS NULL)),
    CONSTRAINT courses_cohort_invitation_code_check CHECK (invitation_code ~ '^[A-Z0-9_-]{1,20}$')
);

-- El nombre visible no se repite entre las cohortes de la organización que no se dieron de baja,
-- archivadas incluidas: llevan el año y repetirlo confunde el historial.
CREATE UNIQUE INDEX courses_cohort_display_name_key ON courses_cohort (organization_id, display_name_key)
    WHERE active AND display_name_key IS NOT NULL;
-- El código es de una sola cohorte viva. Al archivar queda escrito pero libre: otra lo puede tomar.
CREATE UNIQUE INDEX courses_cohort_invitation_code_key ON courses_cohort (organization_id, invitation_code)
    WHERE active AND status <> 'ARCHIVED' AND invitation_code IS NOT NULL;
CREATE INDEX courses_cohort_course_base_idx ON courses_cohort (course_base_id, status);

CREATE TABLE courses_cohort_professor (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    cohort_id       uuid        NOT NULL REFERENCES courses_cohort (id),
    account_id      uuid        NOT NULL,
    role            varchar(30) NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT courses_cohort_professor_key UNIQUE (cohort_id, account_id),
    CONSTRAINT courses_cohort_professor_role_check CHECK (role IN ('GESTOR', 'PROFESSOR', 'PROFESSOR_READ_ONLY'))
);

-- Las cohortes que da una cuenta.
CREATE INDEX courses_cohort_professor_account_idx ON courses_cohort_professor (organization_id, account_id);

CREATE TABLE courses_enrollment (
    id              uuid         PRIMARY KEY,
    version         integer      NOT NULL,
    organization_id uuid         NOT NULL,
    cohort_id       uuid         NOT NULL REFERENCES courses_cohort (id),
    account_id      uuid         NOT NULL,
    student_number  varchar(30)  NOT NULL,
    type            varchar(30)  NOT NULL,
    status          varchar(20)  NOT NULL,
    decision_reason varchar(500),
    final_status    varchar(20),
    enrolled_at     timestamptz  NOT NULL,
    active          boolean      NOT NULL,
    updated_at      timestamptz  NOT NULL,
    updated_by      uuid         NOT NULL,
    CONSTRAINT courses_enrollment_type_check CHECK (type IN ('INVITATION_CODE', 'MANUAL_TEACHER')),
    CONSTRAINT courses_enrollment_status_check CHECK (status IN ('PENDING', 'VALIDATED', 'REJECTED')),
    CONSTRAINT courses_enrollment_final_status_check
        CHECK (final_status IS NULL OR (status = 'VALIDATED'
            AND final_status IN ('PROMOTED', 'REGULAR', 'NOT_REGULAR', 'DROPPED_OUT')))
);

-- Un alumno tiene una sola inscripción sin retirar por cohorte (también si se la rechazaron).
CREATE UNIQUE INDEX courses_enrollment_account_key ON courses_enrollment (cohort_id, account_id)
    WHERE active;
-- Un legajo es de un solo alumno de la cohorte entre los que ocupan lugar. Uno rechazado lo libera.
CREATE UNIQUE INDEX courses_enrollment_student_number_key ON courses_enrollment (cohort_id, student_number)
    WHERE active AND status IN ('PENDING', 'VALIDATED');
-- Mis inscripciones.
CREATE INDEX courses_enrollment_account_idx ON courses_enrollment (organization_id, account_id);

CREATE TABLE courses_enrollment_withdrawal (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    enrollment_id   uuid         NOT NULL REFERENCES courses_enrollment (id),
    reason          varchar(500) NOT NULL,
    withdrawn_by    uuid         NOT NULL,
    withdrawn_at    timestamptz  NOT NULL
);

CREATE INDEX courses_enrollment_withdrawal_enrollment_idx ON courses_enrollment_withdrawal (enrollment_id);
