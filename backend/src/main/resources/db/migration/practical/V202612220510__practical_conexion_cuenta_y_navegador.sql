-- La cuenta de GitHub se compara por su id numérico: el nombre se puede cambiar y lo puede tomar otra.
-- Hasta acá nada escribió una conexión (la tabla llega vacía): por eso la columna nace obligatoria.
ALTER TABLE practical_git_connection ADD COLUMN account_id bigint NOT NULL;
ALTER TABLE practical_git_connection
    ADD CONSTRAINT practical_git_connection_account_check CHECK (account_id > 0);

-- El flujo se ata al navegador que lo pidió: el SHA-256 de su cookie. Un flujo vive 15 minutos: los que haya se descartan.
DELETE FROM practical_git_install_flow;
ALTER TABLE practical_git_install_flow ADD COLUMN browser_hash char(64) NOT NULL;
-- Cuándo se desconectó mientras el flujo todavía podía terminar: entonces no conecta.
ALTER TABLE practical_git_install_flow ADD COLUMN revoked_at timestamptz;
