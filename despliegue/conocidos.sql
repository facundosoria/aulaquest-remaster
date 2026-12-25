-- Los archivos que la base conoce: en uso o anotados como borrados. Lo usa docs/despliegue.md al restaurar.
-- Con otro módulo que guarde archivos, se suma acá.
SELECT file_id FROM courses_content WHERE file_id IS NOT NULL
UNION SELECT file_id FROM courses_deleted_file;
