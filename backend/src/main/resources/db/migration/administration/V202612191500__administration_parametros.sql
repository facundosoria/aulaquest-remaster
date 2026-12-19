-- Parámetros y ajustes de la organización. El catálogo (definiciones con su valor de fábrica) es de la
-- plataforma; cada organización guarda solo lo que cambió. Sin fila propia, vale el de fábrica.
-- organization_id no lleva clave foránea: la tabla de organizaciones es de identity, y un módulo no
-- ata sus tablas a las de otro.

CREATE TABLE administration_parameter_definition (
    key           varchar(20)  PRIMARY KEY,
    name          varchar(100) NOT NULL,
    description   text         NOT NULL,
    owner_module  varchar(30)  NOT NULL,
    kind          varchar(10)  NOT NULL,
    value_type    varchar(10)  NOT NULL,
    rules         jsonb        NOT NULL,
    default_value jsonb        NOT NULL,
    scope         varchar(20)  NOT NULL,
    status        varchar(20)  NOT NULL,
    CONSTRAINT administration_parameter_definition_kind_check CHECK (kind IN ('COURSE', 'SYSTEM')),
    CONSTRAINT administration_parameter_definition_value_type_check
        CHECK (value_type IN ('INTEGER', 'DECIMAL', 'BOOLEAN', 'TEXT', 'OBJECT', 'LIST')),
    CONSTRAINT administration_parameter_definition_scope_check CHECK (scope IN ('PLATFORM', 'ORGANIZATION')),
    CONSTRAINT administration_parameter_definition_status_check CHECK (status IN ('ACTIVE', 'DEPRECATED'))
);

-- El valor propio de una organización. value en NULL: lo volvió a fábrica (la versión sigue contando).
CREATE TABLE administration_parameter_value (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    key             varchar(20) NOT NULL REFERENCES administration_parameter_definition (key),
    value           jsonb,
    version         integer     NOT NULL,
    updated_by      uuid        NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT administration_parameter_value_key UNIQUE (organization_id, key),
    CONSTRAINT administration_parameter_value_version_check CHECK (version >= 2)
);

-- Un cambio por versión. La versión 1 (el valor de fábrica) no tiene fila.
CREATE TABLE administration_parameter_change (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    key             varchar(20)  NOT NULL REFERENCES administration_parameter_definition (key),
    version         integer      NOT NULL,
    value           jsonb        NOT NULL,
    previous_value  jsonb        NOT NULL,
    reason          varchar(500) NOT NULL,
    changed_by      uuid         NOT NULL,
    changed_at      timestamptz  NOT NULL,
    CONSTRAINT administration_parameter_change_version_key UNIQUE (organization_id, key, version),
    CONSTRAINT administration_parameter_change_version_check CHECK (version >= 2)
);

CREATE TABLE administration_setting_definition (
    key           varchar(20)  PRIMARY KEY,
    name          varchar(100) NOT NULL,
    description   text         NOT NULL,
    default_value jsonb        NOT NULL
);

CREATE TABLE administration_setting_value (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    key             varchar(20) NOT NULL REFERENCES administration_setting_definition (key),
    value           jsonb       NOT NULL,
    version         integer     NOT NULL,
    updated_by      uuid        NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT administration_setting_value_key UNIQUE (organization_id, key),
    CONSTRAINT administration_setting_value_version_check CHECK (version >= 2)
);

-- Catálogo de parámetros. Valores de fábrica de las migraciones V35, V43 y V166 de services/backoffice.
-- PAR-21 y PAR-25 no existían; PAR-23 sale (medía la demora de Kafka).
INSERT INTO administration_parameter_definition
    (key, name, description, owner_module, kind, value_type, rules, default_value, scope, status)
VALUES
    ('PAR-01', 'XP base por dificultad', 'XP base de un desafío según su dificultad.',
     'challenges', 'COURSE', 'OBJECT', '{"rule": "difficulty_xp", "base": ["easy", "medium", "hard"]}',
     '{"easy": 100, "medium": 250, "hard": 500}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-02', 'XP de desafíos personalizados', 'XP de un desafío personalizado según su complejidad.',
     'challenges', 'COURSE', 'OBJECT', '{"rule": "difficulty_xp", "base": ["low", "medium", "high"]}',
     '{"low": 10, "medium": 20, "high": 30}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-03', 'Monedas por desafío', 'Monedas por resolver un desafío obligatorio u opcional.',
     'challenges', 'COURSE', 'OBJECT', '{"rule": "catalog_amount"}',
     '{"mandatory": 100, "optional": 50}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-04', 'Variación por calidad y tiempo', 'Porcentaje de variación de la recompensa por calidad del código y tiempo.',
     'challenges', 'COURSE', 'INTEGER', '{"min": 0, "max": 100}', '15', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-05', 'Ajuste por uso de IA', 'Porcentaje de ajuste de la recompensa por uso de IA.',
     'challenges', 'COURSE', 'INTEGER', '{"min": 0, "max": 100}', '20', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-06', 'Precio de una vida', 'Precio en monedas de una vida.',
     'market', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 2147483647}', '300', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-07', 'Precio de equipamiento', 'Precios en monedas de los cosméticos del catálogo.',
     'market', 'SYSTEM', 'OBJECT', '{"rule": "catalog_amount"}',
     '{"avatarBorder": 150, "badgeGlow": 300, "titleColor": 500}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-08', 'XP para desbloquear', 'XP que se pide por defecto para desbloquear contenido.',
     'roadmap', 'COURSE', 'INTEGER', '{"min": 1, "max": 2147483647}', '500', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-09', 'Curva de niveles', 'XP necesaria para llegar a cada nivel.',
     'roadmap', 'COURSE', 'OBJECT', '{"rule": "level_curve"}',
     '{"level_1": 0, "level_2": 250, "level_3": 600, "level_4": 1100, "level_5": 1800, "level_6": 2800, "level_7": 4200, "level_8": 6000, "level_9": 8500, "level_10": 12000}',
     'ORGANIZATION', 'ACTIVE'),
    ('PAR-10', 'Muestreo de auditoría de IA', 'Porcentaje de respuestas de la IA que pasan a revisión humana.',
     'ai', 'SYSTEM', 'INTEGER', '{"min": 0, "max": 100}', '10', 'PLATFORM', 'ACTIVE'),
    ('PAR-11', 'Umbral anti-fuga', 'Porcentaje de similitud a partir del cual una respuesta se toma como fuga de la solución.',
     'challenges', 'SYSTEM', 'INTEGER', '{"min": 0, "max": 100}', '70', 'PLATFORM', 'ACTIVE'),
    ('PAR-12', 'Vidas iniciales y máximo', 'Vidas con las que empieza un alumno y cuántas puede tener.',
     'economy', 'COURSE', 'OBJECT', '{"rule": "lives"}', '{"initial_lives": 3, "max_lives": 3}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-13', 'Máximo de reintentos', 'Intentos que tiene un alumno para resolver un desafío.',
     'challenges', 'COURSE', 'INTEGER', '{"min": 1, "max": 2147483647}', '3', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-14', 'Tolerancia de calibración', 'Margen aceptable al calibrar a los evaluadores, en promedio y por dimensión.',
     'ai', 'SYSTEM', 'OBJECT', '{"rule": "tolerance"}', '{"average": 5, "dimension": 10}', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-15', 'Recalibración periódica', 'Cada cuánto, o ante qué evento, se recalibran los evaluadores.',
     'ai', 'SYSTEM', 'TEXT', '{"max_length": 255}', '"mensual"', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-16', 'Retención académica', 'Años que se guardan los registros académicos antes de archivarlos o anonimizarlos.',
     'identity', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 2147483647}', '5', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-17', 'Preaviso de retención', 'Días de anticipación con que se avisa una política de retención.',
     'identity', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 2147483647}', '90', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-18', 'Mínimo de respuestas de encuesta', 'Respuestas necesarias para mostrar los resultados de una encuesta.',
     'courses', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 2147483647}', '5', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-19', 'Penalidad por entrega tardía', 'Porcentaje que se descuenta de la recompensa por entregar tarde.',
     'practical', 'COURSE', 'INTEGER', '{"min": 0, "max": 100}', '30', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-20', 'Ventana de entrega tardía', 'Horas en las que todavía se acepta una entrega tardía, con penalidad.',
     'practical', 'COURSE', 'INTEGER', '{"min": 1, "max": 168}', '48', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-22', 'Desafíos personalizados por día', 'Desafíos personalizados que la IA puede generar por alumno y por día.',
     'ai', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 20}', '3', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-24', 'Vencimiento de sesión', 'Minutos de inactividad después de los cuales se cierra la sesión.',
     'identity', 'SYSTEM', 'INTEGER', '{"min": 1, "max": 2147483647}', '30', 'PLATFORM', 'ACTIVE'),
    ('PAR-26', 'Dominios de correo institucional', 'Dominios de correo aceptados al registrarse. Vacío: cualquiera.',
     'identity', 'SYSTEM', 'LIST', '{"rule": "email_domains"}', '[]', 'ORGANIZATION', 'ACTIVE'),
    ('PAR-27', 'Dispositivos de confianza', 'Dispositivos de confianza por usuario. 0 apaga la función.',
     'identity', 'SYSTEM', 'INTEGER', '{"min": 0, "max": 10}', '5', 'PLATFORM', 'ACTIVE');

-- Ajustes de la organización. SYS-06 sale (repetía PAR-26).
INSERT INTO administration_setting_definition (key, name, description, default_value)
VALUES
    ('SYS-01', 'Idioma', 'Idioma de la interfaz: es, en o pt.', '"es"'),
    ('SYS-02', 'Zona horaria', 'Zona horaria IANA con la que se muestran fechas y horas.', '"America/Argentina/Cordoba"'),
    ('SYS-03', 'Formato de fecha y hora', 'Patrón con el que se muestran fechas y horas.', '"dd/MM/yyyy HH:mm"'),
    ('SYS-04', 'Formato de números', 'Idioma y país con los que se muestran los números.', '"es-AR"'),
    ('SYS-05', 'Límites de los reportes', 'Días mínimos, por defecto y máximos del período de un reporte.',
     '{"min_days": 7, "default_days": 30, "max_days": 180}'),
    ('SYS-07', 'Logo', 'Logo de la organización: SVG, PNG o WebP de hasta 512 KB.', 'null'),
    ('SYS-08', 'Favicon', 'Ícono de la pestaña: SVG, PNG, WebP o ICO de hasta 512 KB.', 'null'),
    ('SYS-09', 'Gráfico por defecto', 'Tipo de gráfico de los reportes: donut, bar, bar-horizontal o table.', '"donut"');
