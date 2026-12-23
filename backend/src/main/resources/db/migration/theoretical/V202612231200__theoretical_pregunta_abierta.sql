-- La respuesta abierta (OPEN_ANSWER) entra al banco. La versión no tiene CHECK de tipo.
ALTER TABLE theoretical_question DROP CONSTRAINT theoretical_question_type_check;
ALTER TABLE theoretical_question ADD CONSTRAINT theoretical_question_type_check CHECK (type IN
    ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER', 'NUMERIC', 'MATCHING', 'ORDERING', 'OPEN_ANSWER'));
