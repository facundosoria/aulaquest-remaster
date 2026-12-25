-- Cuántos avisos se le mandaron a un correo en la ventana, por organización: va aparte de la lista para que borrar y
-- volver a cargar la fila no lo reinicie. Guarda una huella, no el correo, y se borra al vencer la ventana.
CREATE TABLE courses_invitation_notice (
    key_hash          varchar(64)  PRIMARY KEY,
    version           bigint       NOT NULL,
    window_started_at timestamptz  NOT NULL,
    sent              integer      NOT NULL
);

-- Por qué no salió la última invitación pedida: la inscripción está cerrada o llena.
ALTER TABLE courses_roster_entry ADD COLUMN not_sent_reason varchar(20);
