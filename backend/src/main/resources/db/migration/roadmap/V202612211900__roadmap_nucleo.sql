-- roadmap: el camino de una cohorte (secciones y nodos, con sus reglas de desbloqueo) y la XP que le acreditan otros
-- módulos. Todas por organización (organization_id no lleva clave foránea: la tabla de organizaciones es de
-- identity). La cohorte, el desafío y el alumno son solo un uuid (de courses, challenges e identity). El estado del
-- alumno (aprobados, XP de desafíos, vidas) no se guarda: se le pregunta a challenges y a economy al leer.

-- Un camino por cohorte. Nace con la primera sección. Toda escritura de la estructura bloquea esta fila antes de leer
-- el resto: dos ediciones que juntas cerrarían un ciclo se esperan.
CREATE TABLE roadmap_roadmap (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    cohort_id       uuid        NOT NULL,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT roadmap_roadmap_cohort_key UNIQUE (organization_id, cohort_id)
);

-- Una sección. El nombre llega recortado y contado en caracteres (varchar cuenta caracteres). "rule" es la regla de
-- desbloqueo ya normalizada por RuleParser, o nula. El único (id, roadmap_id) es para que un nodo no cuelgue de una
-- sección de otro camino.
CREATE TABLE roadmap_section (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    roadmap_id      uuid        NOT NULL REFERENCES roadmap_roadmap (id),
    name            varchar(80) NOT NULL,
    position        integer     NOT NULL,
    available_from  timestamptz,
    rule            jsonb,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT roadmap_section_roadmap_key UNIQUE (id, roadmap_id),
    CONSTRAINT roadmap_section_name_check CHECK (char_length(name) BETWEEN 3 AND 80),
    CONSTRAINT roadmap_section_position_check CHECK (position BETWEEN 0 AND 999),
    CONSTRAINT roadmap_section_rule_check CHECK (rule IS NULL OR jsonb_typeof(rule) = 'object')
);

CREATE INDEX roadmap_section_roadmap_idx ON roadmap_section (roadmap_id);

-- Un nodo: de contenido (texto y enlace) o de desafío (además, el desafío de challenges). El tipo y el desafío no
-- cambian después de crearlo. Un desafío está en un solo nodo del camino. La política de vidas RECOVERY (se abre con
-- cero vidas y aprobarlo devuelve una) es solo de un nodo de desafío.
CREATE TABLE roadmap_node (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    roadmap_id      uuid          NOT NULL REFERENCES roadmap_roadmap (id),
    section_id      uuid          NOT NULL,
    type            varchar(10)   NOT NULL,
    title           varchar(80)   NOT NULL,
    description     text,
    resource_url    varchar(2000),
    challenge_id    uuid,
    lives_policy    varchar(10)   NOT NULL,
    position        integer       NOT NULL,
    available_from  timestamptz,
    rule            jsonb,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT roadmap_node_section_fkey FOREIGN KEY (section_id, roadmap_id)
        REFERENCES roadmap_section (id, roadmap_id),
    CONSTRAINT roadmap_node_type_check CHECK (type IN ('CONTENT', 'CHALLENGE')),
    CONSTRAINT roadmap_node_challenge_check CHECK ((type = 'CHALLENGE') = (challenge_id IS NOT NULL)),
    CONSTRAINT roadmap_node_lives_policy_check CHECK (lives_policy IN ('STANDARD', 'RECOVERY')),
    CONSTRAINT roadmap_node_recovery_check CHECK (lives_policy = 'STANDARD' OR type = 'CHALLENGE'),
    CONSTRAINT roadmap_node_title_check CHECK (char_length(title) BETWEEN 2 AND 80),
    CONSTRAINT roadmap_node_description_check CHECK (char_length(description) <= 2000),
    CONSTRAINT roadmap_node_position_check CHECK (position BETWEEN 0 AND 999),
    CONSTRAINT roadmap_node_rule_check CHECK (rule IS NULL OR jsonb_typeof(rule) = 'object')
);

CREATE UNIQUE INDEX roadmap_node_challenge_key ON roadmap_node (organization_id, roadmap_id, challenge_id)
    WHERE challenge_id IS NOT NULL;
CREATE INDEX roadmap_node_roadmap_idx ON roadmap_node (roadmap_id);
CREATE INDEX roadmap_node_section_idx ON roadmap_node (section_id);
CREATE INDEX roadmap_node_challenge_idx ON roadmap_node (organization_id, challenge_id) WHERE challenge_id IS NOT NULL;

-- La XP que acredita otro módulo por roadmap.spi.XpCredits (los cofres de market). Suma al nivel y no a las reglas.
-- Una vez por referencia: quien llama tiene bloqueada su referencia, y el único queda de respaldo. No se cambia ni se
-- borra.
CREATE TABLE roadmap_xp_credit (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    cohort_id       uuid        NOT NULL,
    student_id      uuid        NOT NULL,
    source          varchar(20) NOT NULL,
    reference_id    uuid        NOT NULL,
    xp              integer     NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT roadmap_xp_credit_reference_key UNIQUE (organization_id, source, reference_id),
    CONSTRAINT roadmap_xp_credit_source_check CHECK (source IN ('MARKET_CHEST')),
    CONSTRAINT roadmap_xp_credit_xp_check CHECK (xp BETWEEN 1 AND 1000000)
);

CREATE INDEX roadmap_xp_credit_student_idx ON roadmap_xp_credit (organization_id, cohort_id, student_id);
