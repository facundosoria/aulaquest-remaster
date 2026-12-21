-- notifications: la campana. Un aviso es de una cuenta (la destinataria) y de su organización
-- (organization_id no lleva clave foránea: la tabla de organizaciones es de identity; recipient_id y cohort_id
-- son solo un uuid de identity y de courses). El texto es plano, sin HTML. "reference_id" es el hecho que lo
-- causó (el desafío, el intento, el asiento, la respuesta...): el único hace que un mismo hecho no dé dos
-- avisos a la misma cuenta, aunque el evento se publique dos veces. "link" es una ruta del front armada con ids
-- de una lista cerrada (NotificationLinks), nunca un texto que vino de afuera.
CREATE TABLE notifications_notification (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    recipient_id    uuid         NOT NULL,
    kind            varchar(40)  NOT NULL,
    reference_id    uuid         NOT NULL,
    cohort_id       uuid,
    title           varchar(120) NOT NULL,
    body            varchar(500) NOT NULL,
    link            varchar(300),
    created_at      timestamptz  NOT NULL,
    read_at         timestamptz,
    CONSTRAINT notifications_notification_reference_key UNIQUE (recipient_id, kind, reference_id),
    CONSTRAINT notifications_notification_title_check CHECK (char_length(title) >= 1),
    CONSTRAINT notifications_notification_body_check CHECK (char_length(body) >= 1)
);

-- La campana: los avisos de una cuenta del más nuevo al más viejo.
CREATE INDEX notifications_notification_inbox_idx ON notifications_notification (recipient_id, created_at DESC, id DESC);

-- El contador y "solo los no leídos": solo las filas sin leer.
CREATE INDEX notifications_notification_unread_idx ON notifications_notification (recipient_id) WHERE read_at IS NULL;

-- La tarea de retención: los leídos más viejos.
CREATE INDEX notifications_notification_read_idx ON notifications_notification (read_at) WHERE read_at IS NOT NULL;
