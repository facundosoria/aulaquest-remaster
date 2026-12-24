-- Corregir una nota (challenges-notas/T2): cuántas veces se revisó un intento, lo que no se le pudo sacar, y el
-- historial de revisiones, que solo se inserta.

ALTER TABLE challenges_attempt ADD COLUMN revision integer NOT NULL DEFAULT 0;
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_revision_check CHECK (revision BETWEEN 0 AND 50);
-- Las monedas de este intento que no se recuperaron porque el alumno ya las había gastado: se restan del premio de
-- otro intento del mismo desafío.
ALTER TABLE challenges_attempt ADD COLUMN unrecovered_coins numeric(12,2) NOT NULL DEFAULT 0;
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_unrecovered_check CHECK (unrecovered_coins >= 0);

CREATE TABLE challenges_grade_revision (
    id                   uuid         PRIMARY KEY,
    organization_id      uuid         NOT NULL,
    -- El id que puso quien pidió el cambio: repetirlo no cambia dos veces.
    request_id           uuid         NOT NULL,
    attempt_id           uuid         NOT NULL REFERENCES challenges_attempt (id),
    number               integer      NOT NULL,
    kind                 varchar(20)  NOT NULL,
    reason               varchar(500) NOT NULL,
    score_before         numeric(5,2) NOT NULL,
    score_after          numeric(5,2) NOT NULL,
    passed_before        boolean      NOT NULL,
    passed_after         boolean      NOT NULL,
    xp_before            integer      NOT NULL,
    xp_after             integer      NOT NULL,
    coins_moved          numeric(12,2) NOT NULL,
    coins_not_recovered  numeric(12,2) NOT NULL,
    lives_moved          integer      NOT NULL,
    -- Lo que contestó el pedido, para contestar lo mismo si se repite.
    result_status        varchar(20)  NOT NULL,
    other_passed_attempt boolean      NOT NULL,
    created_by           uuid         NOT NULL,
    created_at           timestamptz  NOT NULL,
    CONSTRAINT challenges_grade_revision_request_key UNIQUE (organization_id, request_id),
    CONSTRAINT challenges_grade_revision_number_key UNIQUE (organization_id, attempt_id, number),
    CONSTRAINT challenges_grade_revision_number_check CHECK (number BETWEEN 1 AND 50),
    CONSTRAINT challenges_grade_revision_kind_check CHECK (kind IN ('CORRECTION', 'ANNULMENT')),
    CONSTRAINT challenges_grade_revision_reason_check CHECK (char_length(reason) BETWEEN 1 AND 500),
    CONSTRAINT challenges_grade_revision_score_check
        CHECK (score_before BETWEEN 0 AND 100 AND score_after BETWEEN 0 AND 100),
    CONSTRAINT challenges_grade_revision_amounts_check
        CHECK (xp_before >= 0 AND xp_after >= 0 AND coins_not_recovered >= 0 AND lives_moved BETWEEN -1 AND 1),
    CONSTRAINT challenges_grade_revision_status_check CHECK (result_status IN ('IN_PROGRESS', 'PASSED', 'FAILED'))
);

CREATE FUNCTION challenges_reject_revision_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'El historial de % no se cambia ni se borra', TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER challenges_grade_revision_immutable BEFORE UPDATE OR DELETE ON challenges_grade_revision
    FOR EACH ROW EXECUTE FUNCTION challenges_reject_revision_change();
