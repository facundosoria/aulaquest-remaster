-- chat-cifrado: los ids (nunca las claves) con los que la instalación escribió mensajes. Una fila por clave que
-- alguna vez estuvo activa: es lo que se lee al arrancar para avisar si falta una. No es de ninguna organización.
CREATE TABLE chat_key_use (
    key_id        varchar(32) PRIMARY KEY,
    first_used_at timestamptz NOT NULL
);
