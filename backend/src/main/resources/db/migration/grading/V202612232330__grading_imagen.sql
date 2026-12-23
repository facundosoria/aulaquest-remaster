-- La imagen en la que corrió el trabajo, si el worker la dijo (grading-confianza/T1). Solo expande: sin valor inicial.
ALTER TABLE grading_job ADD COLUMN image varchar(71);
