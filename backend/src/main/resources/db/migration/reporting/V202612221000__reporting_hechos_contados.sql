-- Los hechos que ya sumaron en la actividad de un alumno, para que el mismo evento entregado dos veces
-- no sume dos. reference_id es el intento (un intento corregido) o el asiento (vidas agotadas): son de
-- challenges y de economy, así que son solo un uuid.
CREATE TABLE reporting_counted_fact (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    kind            varchar(30) NOT NULL,
    reference_id    uuid        NOT NULL,
    cohort_id       uuid        NOT NULL,
    account_id      uuid        NOT NULL,
    counted_at      timestamptz NOT NULL,
    CONSTRAINT reporting_counted_fact_kind_check CHECK (kind IN ('ATTEMPT_GRADED', 'LIVES_EXHAUSTED')),
    CONSTRAINT reporting_counted_fact_key UNIQUE (organization_id, kind, reference_id)
);
