-- Corregir una nota (challenges-notas/T3): uno de recuperación que quedó desaprobado puede seguir con la vida que dio,
-- si el alumno no tenía ninguna libre para sacarle. Deja de exigirse que el que la devolvió esté aprobado.

ALTER TABLE challenges_attempt DROP CONSTRAINT challenges_attempt_life_recovered_check;
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_life_recovered_check
    CHECK ((status = 'GRADED') = (life_recovered IS NOT NULL)
           AND (life_recovered IS NOT TRUE OR kind = 'RECOVERY'));
