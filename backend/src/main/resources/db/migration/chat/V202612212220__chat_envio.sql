-- El tope de envío exacto (corrección de la revisión de chat, hallazgo 3).

-- Una fila por cuenta que mandó algún mensaje. No guarda nada: es la fila que se toma (FOR UPDATE) al mandar, después
-- de la sala y de la cohorte, para que dos envíos a la vez de la misma cuenta, aunque sean en salas distintas, cuenten
-- sus mensajes de los últimos 5 segundos de a uno y el tope de 10 no se pase. Como chat_block_owner: sin ella no hay
-- fila que bloquear la primera vez.
CREATE TABLE chat_sender (
    account_id      uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    created_at      timestamptz NOT NULL
);
