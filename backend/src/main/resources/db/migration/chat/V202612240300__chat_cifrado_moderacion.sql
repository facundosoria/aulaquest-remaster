-- chat-cifrado T3: el comentario del reporte, las notas de la resolución y el motivo de moderación se guardan cifrados
-- en las columnas "_sealed". Las de antes quedan solo para lo que una base de desarrollo ya guardó: de cada par, a lo
-- sumo una tiene valor. 2.740 es un texto de 500 caracteres de 4 bytes cifrado con un id de clave de 32.
ALTER TABLE chat_report ADD COLUMN comment_sealed varchar(2740);
ALTER TABLE chat_report ADD COLUMN resolution_notes_sealed varchar(2740);
ALTER TABLE chat_report DROP CONSTRAINT chat_report_other_check;
ALTER TABLE chat_report DROP CONSTRAINT chat_report_resolution_check;
ALTER TABLE chat_report ADD CONSTRAINT chat_report_comment_check CHECK (num_nonnulls(comment, comment_sealed) <= 1);
ALTER TABLE chat_report ADD CONSTRAINT chat_report_other_check CHECK (reason <> 'OTHER'
    OR comment_sealed IS NOT NULL OR (comment IS NOT NULL AND char_length(comment) >= 1));
ALTER TABLE chat_report ADD CONSTRAINT chat_report_resolution_check CHECK (
    (status = 'PENDING' AND resolved_by IS NULL AND resolved_at IS NULL
        AND num_nonnulls(resolution_notes, resolution_notes_sealed) = 0)
    OR (status <> 'PENDING' AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL
        AND num_nonnulls(resolution_notes, resolution_notes_sealed) = 1));

ALTER TABLE chat_moderation_action ADD COLUMN reason_sealed varchar(2740);
ALTER TABLE chat_moderation_action ADD CONSTRAINT chat_moderation_reason_check
    CHECK (num_nonnulls(reason, reason_sealed) <= 1);
