-- Las claves con que se comparan los nombres (NameKeys) pasan a text.
-- La clave sale de descomponer el nombre (NFD) y sacarle las tildes. Una sílaba hangul se descompone
-- en hasta tres letras que no son tildes: un nombre válido de 200 caracteres daba una clave de hasta
-- 600, y la columna, del largo del nombre, la rechazaba. El largo del nombre lo sigue limitando su
-- propia columna.
ALTER TABLE courses_course_base ALTER COLUMN name_key TYPE text;
ALTER TABLE courses_course_base ALTER COLUMN short_name_key TYPE text;
ALTER TABLE courses_cohort ALTER COLUMN display_name_key TYPE text;
