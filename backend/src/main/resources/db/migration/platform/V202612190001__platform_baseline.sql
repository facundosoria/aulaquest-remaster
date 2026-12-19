-- Línea de base. La aplicación se prueba contra PostgreSQL 18: una versión anterior se rechaza acá
-- y no en la primera consulta que use algo que no existe.
DO $$
BEGIN
    IF current_setting('server_version_num')::int < 180000 THEN
        RAISE EXCEPTION 'AulaQuest requiere PostgreSQL 18 o superior (servidor: %)',
            current_setting('server_version');
    END IF;
END
$$;
