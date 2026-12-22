-- chat: la sala de cada cohorte, los directos entre dos cuentas, los mensajes, lo leído, los bloqueos y la moderación
-- de la sala. Todas por organización (organization_id no lleva clave foránea: la tabla de organizaciones es de
-- identity). Las cohortes y las cuentas son solo un uuid (de courses y de identity): quién es miembro de una sala se le
-- pregunta a courses en cada pedido, así que no hay tabla de miembros.

-- Una sala. En una de cohorte, cohort_id; en un directo, el par ordenado (account_low menor que account_high, en el
-- orden de uuid de PostgreSQL, que es el que usa PairKey). "last_seq" es el número del último mensaje: se sube con la
-- fila bloqueada, así que los números salen sin saltos y en el orden en que se confirman los mensajes. Los únicos
-- parciales hacen que dos pedidos a la vez de la misma sala dejen una sola.
CREATE TABLE chat_room (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    kind            varchar(10) NOT NULL,
    cohort_id       uuid,
    account_low     uuid,
    account_high    uuid,
    last_seq        bigint      NOT NULL,
    last_message_at timestamptz,
    created_at      timestamptz NOT NULL,
    CONSTRAINT chat_room_kind_check CHECK (kind IN ('COHORT', 'DIRECT')),
    CONSTRAINT chat_room_shape_check CHECK (
        (kind = 'COHORT' AND cohort_id IS NOT NULL AND account_low IS NULL AND account_high IS NULL)
        OR (kind = 'DIRECT' AND cohort_id IS NULL AND account_low IS NOT NULL AND account_high IS NOT NULL
            AND account_low < account_high)),
    CONSTRAINT chat_room_last_seq_check CHECK (last_seq >= 0)
);

CREATE UNIQUE INDEX chat_room_cohort_key ON chat_room (organization_id, cohort_id) WHERE kind = 'COHORT';
CREATE UNIQUE INDEX chat_room_direct_key ON chat_room (organization_id, account_low, account_high) WHERE kind = 'DIRECT';
-- Mis directos: la cuenta puede ser cualquiera de los dos lados del par.
CREATE INDEX chat_room_low_idx ON chat_room (organization_id, account_low) WHERE kind = 'DIRECT';
CREATE INDEX chat_room_high_idx ON chat_room (organization_id, account_high) WHERE kind = 'DIRECT';

-- Un mensaje. El texto no cambia nunca; lo único que cambia es "hidden". El texto llega normalizado (NFC) y
-- char_length cuenta lo mismo que MessageText. El id propio es único por sala y autor, y solo si se mandó uno.
CREATE TABLE chat_message (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL,
    room_id           uuid          NOT NULL REFERENCES chat_room (id),
    seq               bigint        NOT NULL,
    author_id         uuid          NOT NULL,
    body              varchar(2000) NOT NULL,
    client_message_id varchar(80),
    hidden            boolean       NOT NULL,
    sent_at           timestamptz   NOT NULL,
    CONSTRAINT chat_message_body_check CHECK (char_length(body) BETWEEN 1 AND 2000),
    CONSTRAINT chat_message_seq_check CHECK (seq >= 1),
    CONSTRAINT chat_message_client_id_check CHECK (client_message_id IS NULL OR char_length(client_message_id) >= 1)
);

CREATE UNIQUE INDEX chat_message_seq_key ON chat_message (room_id, seq);
CREATE UNIQUE INDEX chat_message_client_id_key ON chat_message (organization_id, room_id, author_id, client_message_id)
    WHERE client_message_id IS NOT NULL;
-- El tope de envío: los últimos mensajes de una cuenta.
CREATE INDEX chat_message_author_idx ON chat_message (organization_id, author_id, sent_at DESC);

-- Hasta qué mensaje leyó cada cuenta de cada sala. Un número, no un recibo por mensaje.
CREATE TABLE chat_read_state (
    room_id         uuid        NOT NULL REFERENCES chat_room (id),
    account_id      uuid        NOT NULL,
    organization_id uuid        NOT NULL,
    last_read_seq   bigint      NOT NULL,
    updated_at      timestamptz NOT NULL,
    PRIMARY KEY (room_id, account_id),
    CONSTRAINT chat_read_state_seq_check CHECK (last_read_seq >= 0)
);

CREATE INDEX chat_read_state_account_idx ON chat_read_state (organization_id, account_id);

-- Quién bloqueó a quién. Dirigido; el único es por organización.
CREATE TABLE chat_block (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    blocker_id      uuid        NOT NULL,
    blocked_id      uuid        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT chat_block_key UNIQUE (organization_id, blocker_id, blocked_id),
    CONSTRAINT chat_block_self_check CHECK (blocker_id <> blocked_id)
);

-- El reporte de un mensaje de la sala de una cohorte. Un miembro no tiene dos pendientes sobre el mismo mensaje.
CREATE TABLE chat_report (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    room_id          uuid         NOT NULL REFERENCES chat_room (id),
    cohort_id        uuid         NOT NULL,
    message_id       uuid         NOT NULL REFERENCES chat_message (id),
    reporter_id      uuid         NOT NULL,
    reason           varchar(20)  NOT NULL,
    comment          varchar(500),
    status           varchar(10)  NOT NULL,
    resolution_notes varchar(500),
    resolved_by      uuid,
    resolved_at      timestamptz,
    created_at       timestamptz  NOT NULL,
    CONSTRAINT chat_report_reason_check CHECK (reason IN ('SPAM', 'OFFENSIVE', 'INAPPROPRIATE', 'OTHER')),
    CONSTRAINT chat_report_other_check CHECK (reason <> 'OTHER' OR (comment IS NOT NULL AND char_length(comment) >= 1)),
    CONSTRAINT chat_report_status_check CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
    CONSTRAINT chat_report_resolution_check CHECK (
        (status = 'PENDING' AND resolved_by IS NULL AND resolved_at IS NULL AND resolution_notes IS NULL)
        OR (status <> 'PENDING' AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL AND resolution_notes IS NOT NULL))
);

CREATE UNIQUE INDEX chat_report_pending_key ON chat_report (organization_id, reporter_id, message_id)
    WHERE status = 'PENDING';
-- El listado de una cohorte por estado, lo último primero.
CREATE INDEX chat_report_cohort_idx ON chat_report (organization_id, cohort_id, status, created_at DESC, id DESC);
CREATE INDEX chat_report_message_idx ON chat_report (message_id);

-- Lo que hizo cada moderador: solo se agrega. "report_id" es el reporte de las resoluciones; "reason" es el motivo
-- de ocultar o las notas de la resolución.
CREATE TABLE chat_moderation_action (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    room_id         uuid         NOT NULL REFERENCES chat_room (id),
    message_id      uuid         NOT NULL REFERENCES chat_message (id),
    report_id       uuid         REFERENCES chat_report (id),
    action          varchar(20)  NOT NULL,
    reason          varchar(500),
    actor_id        uuid         NOT NULL,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT chat_moderation_action_check CHECK (action IN ('HIDE', 'RESTORE', 'RESOLVE_REPORT', 'DISMISS_REPORT')),
    CONSTRAINT chat_moderation_report_check CHECK ((action IN ('RESOLVE_REPORT', 'DISMISS_REPORT')) = (report_id IS NOT NULL))
);

CREATE INDEX chat_moderation_action_message_idx ON chat_moderation_action (organization_id, message_id, created_at);
