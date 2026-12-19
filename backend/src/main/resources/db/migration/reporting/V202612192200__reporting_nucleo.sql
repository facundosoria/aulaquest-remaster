-- Núcleo de reporting: la actividad de cada alumno en una cohorte, los umbrales, las alertas y la
-- ventana que cuenta la duración de un umbral. Todo es de una organización; organization_id no lleva
-- clave foránea (la tabla de organizaciones es de identity), y las cohortes y las cuentas son solo un
-- uuid: son de courses e identity.

-- Lo que hizo un alumno en una cohorte. La cargan los eventos de los desafíos y las vidas.
CREATE TABLE reporting_student_activity (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL,
    cohort_id         uuid        NOT NULL,
    account_id        uuid        NOT NULL,
    attempts          integer     NOT NULL,
    challenges_passed integer     NOT NULL,
    challenges_failed integer     NOT NULL,
    lives_exhausted   integer     NOT NULL,
    last_activity_at  timestamptz NOT NULL,
    updated_at        timestamptz NOT NULL,
    -- Una fila por alumno y cohorte. El índice sirve también para leer la cohorte entera.
    CONSTRAINT reporting_student_activity_key UNIQUE (organization_id, cohort_id, account_id),
    CONSTRAINT reporting_student_activity_counters_check
        CHECK (attempts >= 0 AND challenges_passed >= 0 AND challenges_failed >= 0 AND lives_exhausted >= 0)
);

-- Un rango para un indicador, de una cohorte o (cohort_id nulo) de todas las activas. Borrar es
-- lógico: deleted_at.
CREATE TABLE reporting_alert_threshold (
    id               uuid          PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    indicator        varchar(40)   NOT NULL,
    cohort_id        uuid,
    min_value        numeric(10,2),
    max_value        numeric(10,2),
    enabled          boolean       NOT NULL,
    duration_minutes integer,
    created_at       timestamptz   NOT NULL,
    updated_at       timestamptz   NOT NULL,
    deleted_at       timestamptz,
    CONSTRAINT reporting_alert_threshold_indicator_check
        CHECK (indicator IN ('FAILURE_RATE', 'INACTIVITY_DAYS', 'HIGH_RISK_STUDENTS_RATE', 'DROPOUT_RATE')),
    CONSTRAINT reporting_alert_threshold_bounds_check CHECK (min_value IS NOT NULL OR max_value IS NOT NULL),
    CONSTRAINT reporting_alert_threshold_non_negative_check
        CHECK ((min_value IS NULL OR min_value >= 0) AND (max_value IS NULL OR max_value >= 0)),
    CONSTRAINT reporting_alert_threshold_min_le_max_check
        CHECK (min_value IS NULL OR max_value IS NULL OR min_value <= max_value),
    CONSTRAINT reporting_alert_threshold_duration_check
        CHECK (duration_minutes IS NULL
               OR (duration_minutes BETWEEN 15 AND 525600 AND duration_minutes % 15 = 0))
);

-- No hay dos umbrales vivos del mismo indicador para la misma cohorte, ni dos para todas.
CREATE UNIQUE INDEX reporting_alert_threshold_live_key
    ON reporting_alert_threshold (organization_id, indicator, cohort_id) NULLS NOT DISTINCT
    WHERE deleted_at IS NULL;

-- Un indicador de una cohorte fuera del rango de un umbral.
CREATE TABLE reporting_alert (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    threshold_id    uuid          NOT NULL REFERENCES reporting_alert_threshold (id),
    indicator       varchar(40)   NOT NULL,
    cohort_id       uuid          NOT NULL,
    current_value   numeric(10,2) NOT NULL,
    status          varchar(20)   NOT NULL,
    triggered_at    timestamptz   NOT NULL,
    resolved_at     timestamptz,
    details         varchar(500)  NOT NULL,
    CONSTRAINT reporting_alert_status_check CHECK (status IN ('ACTIVE', 'RESOLVED')),
    CONSTRAINT reporting_alert_resolved_check CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL))
);

-- Como mucho una abierta por umbral y cohorte.
CREATE UNIQUE INDEX reporting_alert_open_key ON reporting_alert (threshold_id, cohort_id) WHERE status = 'ACTIVE';
-- El listado: la más nueva primero, de toda la organización o de unas cohortes.
CREATE INDEX reporting_alert_listing_idx ON reporting_alert (organization_id, triggered_at DESC, id DESC);
CREATE INDEX reporting_alert_cohort_idx ON reporting_alert (organization_id, cohort_id);

-- Desde cuándo el indicador de una cohorte está fuera del rango de un umbral con duración. Se borra
-- cuando vuelve al rango; threshold_updated_at es la versión del umbral con que empezó a contar.
CREATE TABLE reporting_alert_breach (
    id                   uuid        PRIMARY KEY,
    organization_id      uuid        NOT NULL,
    threshold_id         uuid        NOT NULL REFERENCES reporting_alert_threshold (id),
    cohort_id            uuid        NOT NULL,
    breach_since         timestamptz NOT NULL,
    threshold_updated_at timestamptz NOT NULL,
    CONSTRAINT reporting_alert_breach_key UNIQUE (threshold_id, cohort_id)
);
