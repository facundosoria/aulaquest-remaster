-- El tope de envío de las invitaciones, para toda la instalación: 20 lugares, y cada correo ocupa uno un minuto.
CREATE TABLE courses_invitation_slot (
    slot    integer     PRIMARY KEY,
    used_at timestamptz
);
INSERT INTO courses_invitation_slot (slot) SELECT generate_series(1, 20);
