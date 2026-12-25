-- Si la fila quedó en cola porque la persona pidió su acceso: su reenvío se cuenta aparte del que hace el personal.
ALTER TABLE courses_roster_entry ADD COLUMN self_requested boolean NOT NULL DEFAULT false;
