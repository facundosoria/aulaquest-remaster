-- Quien está en la lista queda validado al confirmar, sin aprobación a mano.
ALTER TABLE courses_enrollment DROP CONSTRAINT courses_enrollment_type_check;
ALTER TABLE courses_enrollment ADD CONSTRAINT courses_enrollment_type_check
    CHECK (type IN ('INVITATION_CODE', 'MANUAL_TEACHER', 'ROSTER'));

-- En qué listas está un correo.
CREATE INDEX courses_roster_entry_email_idx ON courses_roster_entry (organization_id, email);
