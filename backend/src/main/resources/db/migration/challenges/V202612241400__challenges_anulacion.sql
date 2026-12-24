-- Anular un intento corregido (challenges-notas/T4): una marca, con quién y cuándo. El motivo está en su revisión.

ALTER TABLE challenges_attempt ADD COLUMN annulled_at timestamptz;
ALTER TABLE challenges_attempt ADD COLUMN annulled_by uuid;
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_annulled_check
    CHECK ((annulled_at IS NULL) = (annulled_by IS NULL) AND (annulled_at IS NULL OR status = 'GRADED'));

-- El resultado cuenta los intentos usados: al anular el único queda en 0.
ALTER TABLE challenges_result DROP CONSTRAINT challenges_result_attempts_check;
ALTER TABLE challenges_result ADD CONSTRAINT challenges_result_attempts_check CHECK (attempts >= 0);
