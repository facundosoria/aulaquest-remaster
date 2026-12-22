-- El tipo del intento (roadmap/T7): lo deciden las condiciones de apertura al abrirlo y no cambia.
ALTER TABLE challenges_attempt ADD COLUMN kind varchar(10) NOT NULL DEFAULT 'NORMAL';
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_kind_check CHECK (kind IN ('NORMAL', 'RECOVERY'));
-- Un intento de recuperación nunca pone una vida en juego, no paga monedas ni da XP.
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_recovery_check
    CHECK (kind <> 'RECOVERY' OR (NOT life_at_stake AND reward_coins = 0 AND reward_xp_max = 0
                                  AND coalesce(coins_awarded, 0) = 0 AND coalesce(xp_awarded, 0) = 0));

-- Si el intento corregido devolvió una vida: solo uno de recuperación aprobado. Los corregidos de antes, no.
ALTER TABLE challenges_attempt ADD COLUMN life_recovered boolean;
UPDATE challenges_attempt SET life_recovered = false WHERE status = 'GRADED';
ALTER TABLE challenges_attempt ADD CONSTRAINT challenges_attempt_life_recovered_check
    CHECK ((status = 'GRADED') = (life_recovered IS NOT NULL)
           AND (life_recovered IS NOT TRUE OR (kind = 'RECOVERY' AND passed)));
