-- community: los foros de una cohorte, sus publicaciones, respuestas y comentarios, las etiquetas, los votos,
-- los reportes y el registro de moderación. Todas por organización (organization_id no lleva clave foránea:
-- la tabla de organizaciones es de identity). Sin tabla de comunidad: la comunidad es la cohorte y su estado se
-- le pregunta a courses en cada pedido. Las cohortes y las cuentas son solo un uuid (de courses y de identity).

-- Un foro. "slot" es el lugar fijo del foro entre los 50 que admite la cohorte: no cambia y no se reusa (un foro
-- no se borra, se archiva), y su único hace cumplir el tope aunque dos altas lleguen a la vez (la segunda
-- choca contra el mismo número y reintenta). "display_order" es el orden que elige el personal.
CREATE TABLE community_forum (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    cohort_id       uuid         NOT NULL,
    slot            smallint     NOT NULL,
    title           varchar(150) NOT NULL,
    description     varchar(400),
    display_order   integer      NOT NULL,
    archived        boolean      NOT NULL,
    created_by      uuid         NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    CONSTRAINT community_forum_slot_key UNIQUE (organization_id, cohort_id, slot),
    CONSTRAINT community_forum_slot_check CHECK (slot BETWEEN 0 AND 49),
    CONSTRAINT community_forum_title_check CHECK (char_length(title) >= 1),
    CONSTRAINT community_forum_order_check CHECK (display_order >= 0)
);

CREATE INDEX community_forum_listing_idx ON community_forum (organization_id, cohort_id, display_order, slot);

-- Una publicación (pregunta). El cuerpo es el Markdown tal como lo escribió el autor. "status" es abierta,
-- cerrada o bloqueada; "status_before_lock" es a cuál vuelve al desbloquearla (el viejo la devolvía al estado
-- que tenía antes del bloqueo). Oculta, borrada y validada por un docente son banderas aparte. Los contadores
-- se cambian con la fila bloqueada. "accepted_answer_id" es la respuesta aceptada (nula si no hay).
CREATE TABLE community_post (
    id                 uuid         PRIMARY KEY,
    organization_id    uuid         NOT NULL,
    cohort_id          uuid         NOT NULL,
    forum_id           uuid         NOT NULL REFERENCES community_forum (id),
    author_id          uuid         NOT NULL,
    title              varchar(255) NOT NULL,
    body               text         NOT NULL,
    status             varchar(10)  NOT NULL,
    status_before_lock varchar(10),
    hidden             boolean      NOT NULL,
    deleted            boolean      NOT NULL,
    validated          boolean      NOT NULL,
    accepted_answer_id uuid,
    score              integer      NOT NULL,
    answers_count      integer      NOT NULL,
    comments_count     integer      NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    last_activity_at   timestamptz  NOT NULL,
    CONSTRAINT community_post_title_check CHECK (char_length(title) BETWEEN 10 AND 255),
    CONSTRAINT community_post_body_check CHECK (char_length(body) BETWEEN 1 AND 30000),
    CONSTRAINT community_post_status_check CHECK (status IN ('OPEN', 'CLOSED', 'LOCKED')),
    CONSTRAINT community_post_before_lock_check
        CHECK ((status = 'LOCKED') = (status_before_lock IS NOT NULL)
               AND (status_before_lock IS NULL OR status_before_lock IN ('OPEN', 'CLOSED'))),
    CONSTRAINT community_post_answers_check CHECK (answers_count >= 0),
    CONSTRAINT community_post_comments_check CHECK (comments_count BETWEEN 0 AND 100)
);

-- El listado de un foro (lo último primero) y el de lo más votado.
CREATE INDEX community_post_forum_idx ON community_post (organization_id, cohort_id, forum_id, last_activity_at DESC, id DESC);
CREATE INDEX community_post_cohort_idx ON community_post (organization_id, cohort_id, last_activity_at DESC, id DESC);
CREATE INDEX community_post_score_idx ON community_post (organization_id, cohort_id, score DESC, last_activity_at DESC, id DESC);

CREATE TABLE community_answer (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    cohort_id       uuid        NOT NULL,
    post_id         uuid        NOT NULL REFERENCES community_post (id),
    author_id       uuid        NOT NULL,
    body            text        NOT NULL,
    hidden          boolean     NOT NULL,
    deleted         boolean     NOT NULL,
    validated       boolean     NOT NULL,
    score           integer     NOT NULL,
    comments_count  integer     NOT NULL,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT community_answer_body_check CHECK (char_length(body) BETWEEN 1 AND 30000),
    CONSTRAINT community_answer_comments_check CHECK (comments_count BETWEEN 0 AND 100)
);

-- Las respuestas de una publicación: la más votada primero.
CREATE INDEX community_answer_post_idx ON community_answer (organization_id, post_id, score DESC, created_at, id);

-- La respuesta aceptada es una de la propia publicación; se agrega acá porque las dos tablas se miran.
ALTER TABLE community_post ADD CONSTRAINT community_post_accepted_fk
    FOREIGN KEY (accepted_answer_id) REFERENCES community_answer (id);

-- Un comentario de una publicación (answer_id nulo) o de una respuesta.
CREATE TABLE community_comment (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    cohort_id       uuid          NOT NULL,
    post_id         uuid          NOT NULL REFERENCES community_post (id),
    answer_id       uuid          REFERENCES community_answer (id),
    author_id       uuid          NOT NULL,
    body            varchar(1000) NOT NULL,
    hidden          boolean       NOT NULL,
    deleted         boolean       NOT NULL,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT community_comment_body_check CHECK (char_length(body) >= 1)
);

CREATE INDEX community_comment_post_idx ON community_comment (organization_id, post_id, created_at, id);
CREATE INDEX community_comment_answer_idx ON community_comment (organization_id, answer_id, created_at, id);

-- Las etiquetas de una cohorte: una por nombre normalizado ("name" ya es la clave: sin tildes, en minúsculas,
-- con guiones). El plan tenía "name" y "name_key"; guardaban lo mismo.
CREATE TABLE community_tag (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    cohort_id       uuid        NOT NULL,
    name            varchar(50) NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT community_tag_name_key UNIQUE (organization_id, cohort_id, name),
    CONSTRAINT community_tag_name_check CHECK (char_length(name) >= 1)
);

CREATE TABLE community_post_tag (
    organization_id uuid NOT NULL,
    post_id         uuid NOT NULL REFERENCES community_post (id),
    tag_id          uuid NOT NULL REFERENCES community_tag (id),
    PRIMARY KEY (post_id, tag_id)
);

CREATE INDEX community_post_tag_tag_idx ON community_post_tag (tag_id, post_id);

-- Un voto por persona sobre una publicación o una respuesta. Retirarlo borra la fila.
CREATE TABLE community_vote (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    target_type     varchar(10) NOT NULL,
    target_id       uuid        NOT NULL,
    voter_id        uuid        NOT NULL,
    value           smallint    NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT community_vote_voter_key UNIQUE (organization_id, target_type, target_id, voter_id),
    CONSTRAINT community_vote_type_check CHECK (target_type IN ('POST', 'ANSWER')),
    CONSTRAINT community_vote_value_check CHECK (value IN (1, -1))
);

-- Un reporte. "post_id" es la publicación de lo reportado (la misma si es una publicación): con ella el aviso
-- y el listado llegan al hilo. Un miembro no tiene dos pendientes sobre lo mismo.
CREATE TABLE community_report (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    cohort_id        uuid         NOT NULL,
    post_id          uuid         NOT NULL,
    target_type      varchar(10)  NOT NULL,
    target_id        uuid         NOT NULL,
    reporter_id      uuid         NOT NULL,
    reason           varchar(20)  NOT NULL,
    description      varchar(500),
    status           varchar(10)  NOT NULL,
    resolution_notes varchar(500),
    resolved_by      uuid,
    resolved_at      timestamptz,
    created_at       timestamptz  NOT NULL,
    CONSTRAINT community_report_type_check CHECK (target_type IN ('POST', 'ANSWER', 'COMMENT')),
    CONSTRAINT community_report_reason_check CHECK (reason IN ('SPAM', 'OFFENSIVE', 'INAPPROPRIATE', 'OTHER')),
    CONSTRAINT community_report_status_check CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
    CONSTRAINT community_report_other_check CHECK (reason <> 'OTHER' OR description IS NOT NULL),
    CONSTRAINT community_report_resolution_check
        CHECK ((status = 'PENDING' AND resolved_by IS NULL AND resolved_at IS NULL AND resolution_notes IS NULL)
               OR (status <> 'PENDING' AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL
                   AND resolution_notes IS NOT NULL))
);

-- Con este nombre lo busca la aplicación para responder 409 a un reporte pendiente repetido a la vez.
CREATE UNIQUE INDEX community_report_pending_key
    ON community_report (organization_id, reporter_id, target_type, target_id) WHERE status = 'PENDING';
CREATE INDEX community_report_listing_idx ON community_report (organization_id, cohort_id, status, created_at DESC, id DESC);

-- Cada acción de moderación: quién, cuándo, qué y el motivo. Validar y quitar la validación también se registran.
CREATE TABLE community_moderation_action (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    cohort_id       uuid         NOT NULL,
    post_id         uuid         NOT NULL,
    target_type     varchar(10)  NOT NULL,
    target_id       uuid         NOT NULL,
    action          varchar(10)  NOT NULL,
    reason          varchar(500),
    actor_id        uuid         NOT NULL,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT community_moderation_action_type_check CHECK (target_type IN ('POST', 'ANSWER', 'COMMENT')),
    CONSTRAINT community_moderation_action_action_check
        CHECK (action IN ('HIDE', 'RESTORE', 'CLOSE', 'REOPEN', 'LOCK', 'UNLOCK', 'VALIDATE', 'UNVALIDATE'))
);

CREATE INDEX community_moderation_action_listing_idx
    ON community_moderation_action (organization_id, cohort_id, created_at DESC, id DESC);
