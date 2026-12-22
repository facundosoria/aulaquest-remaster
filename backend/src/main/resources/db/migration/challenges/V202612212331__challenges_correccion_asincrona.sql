-- La corrección asíncrona (practical/T1): un contenido puede contestar "todavía no" al entregar o vencer un intento.

-- El desafío práctico se configura igual que el teórico.
ALTER TABLE challenges_challenge DROP CONSTRAINT challenges_challenge_kind_check;
ALTER TABLE challenges_challenge ADD CONSTRAINT challenges_challenge_kind_check
    CHECK (kind IN ('THEORETICAL', 'PRACTICAL'));

-- Un intento en corrección sigue abierto: cuándo se pidió la corrección y quién lo iba a cerrar (el alumno al
-- entregar, o su hora). Las dos juntas, y solo mientras está abierto: al cerrarlo quedan vacías y closed_by
-- lleva lo anotado.
ALTER TABLE challenges_attempt ADD COLUMN grading_requested_at timestamptz;
ALTER TABLE challenges_attempt ADD COLUMN grading_requested_by varchar(20);
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_grading_check
    CHECK ((grading_requested_at IS NULL) = (grading_requested_by IS NULL)
           AND (grading_requested_at IS NULL OR status = 'OPEN')
           AND grading_requested_by IN ('STUDENT', 'EXPIRY'));

