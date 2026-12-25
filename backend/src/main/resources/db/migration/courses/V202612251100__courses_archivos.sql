-- Los archivos como contenido (docs/specs/courses-contenidos). En disco va el file_id; el nombre original es un dato.
ALTER TABLE courses_content
    ADD COLUMN file_id    uuid,
    ADD COLUMN file_name  varchar(255),
    ADD COLUMN media_type varchar(100),
    ADD COLUMN size_bytes bigint CHECK (size_bytes > 0),
    ADD COLUMN sha256     char(64),
    ADD CONSTRAINT courses_content_shape CHECK (
        (kind = 'LINK' AND file_id IS NULL AND file_name IS NULL AND media_type IS NULL AND size_bytes IS NULL
            AND sha256 IS NULL)
        OR (kind = 'FILE' AND url IS NULL AND file_id IS NOT NULL AND file_name IS NOT NULL
            AND media_type IS NOT NULL AND size_bytes IS NOT NULL AND sha256 IS NOT NULL));

CREATE UNIQUE INDEX courses_content_file_idx ON courses_content (file_id);
