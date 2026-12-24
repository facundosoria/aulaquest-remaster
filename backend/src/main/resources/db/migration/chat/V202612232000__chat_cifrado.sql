-- chat-cifrado: el texto de un mensaje se guarda cifrado en "body_sealed" (v1:{clave}:{base64}, lo hace la aplicación).
-- "body" queda solo para lo que una base de desarrollo guardó antes; una de las dos, y solo una, tiene valor.
-- 10.740 es el mensaje más largo (2.000 caracteres de 4 bytes) cifrado con un id de clave de 32.
ALTER TABLE chat_message ADD COLUMN body_sealed varchar(10740);
ALTER TABLE chat_message ALTER COLUMN body DROP NOT NULL;
ALTER TABLE chat_message ADD CONSTRAINT chat_message_text_check CHECK ((body IS NULL) <> (body_sealed IS NULL));
