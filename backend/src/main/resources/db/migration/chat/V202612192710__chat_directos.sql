-- Directos y bloqueo (chat/T4).

-- Una fila por cuenta que bloqueó alguna vez. No guarda nada: es la fila que se toma (FOR UPDATE) para que dos
-- altas o bajas de bloqueos de la misma cuenta se ordenen y el tope de 500 no se pase por una carrera. Sin ella no
-- hay fila que bloquear la primera vez (cero bloqueos).
CREATE TABLE chat_block_owner (
    account_id      uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    created_at      timestamptz NOT NULL
);

-- "Quién me bloqueó" (el directo se escribe si ninguna de las dos bloqueó a la otra). La búsqueda por quien
-- bloquea ya la cubre el único (organization_id, blocker_id, blocked_id).
CREATE INDEX chat_block_blocked_idx ON chat_block (organization_id, blocked_id);
