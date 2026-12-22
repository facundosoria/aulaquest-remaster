-- platform: la bandeja de salida del correo. Es un correo en tránsito de cualquier módulo, no un dato de una
-- organización (sin organization_id). Un correo que sale se borra en el acto; uno que no sale se reintenta y
-- se borra a los 15 minutos de creado (expires_at). "attempts" cuenta los intentos hechos; "next_attempt_at"
-- es cuándo se puede volver a tomar: mientras alguien lo manda, es la reserva de 60 s que impide que otro
-- lo mande a la vez.
CREATE TABLE platform_mail_outbox (
    id              uuid         PRIMARY KEY,
    recipient       varchar(320) NOT NULL,
    subject         varchar(200) NOT NULL,
    body            text         NOT NULL,
    created_at      timestamptz  NOT NULL,
    expires_at      timestamptz  NOT NULL,
    attempts        integer      NOT NULL,
    next_attempt_at timestamptz  NOT NULL,
    CONSTRAINT platform_mail_outbox_attempts_check CHECK (attempts >= 0),
    CONSTRAINT platform_mail_outbox_expiry_check CHECK (expires_at > created_at),
    CONSTRAINT platform_mail_outbox_body_check CHECK (char_length(body) BETWEEN 1 AND 20000)
);

CREATE INDEX platform_mail_outbox_due_idx ON platform_mail_outbox (next_attempt_at);
