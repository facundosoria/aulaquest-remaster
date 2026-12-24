-- La huella de la clave con la que se pidió el desafío: si la clave cambió, el desafío no abre sesión. Nula en los
-- que estaban abiertos al migrar, que se rechazan: viven cinco minutos.
ALTER TABLE identity_login_challenge ADD COLUMN password_fingerprint varchar(64);
