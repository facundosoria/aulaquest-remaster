-- Núcleo de market: las plantillas de la plataforma, las ofertas de cada cohorte y las compras.
-- Las ofertas y las compras son de una organización; organization_id no lleva clave foránea (la
-- tabla de organizaciones es de identity), y las cohortes, los alumnos, los asientos y los ítems
-- son solo un uuid: son de courses, identity y economy.

-- Las plantillas son de la plataforma, no de una organización: vienen sembradas acá y no tienen
-- endpoint para crearlas (services/market/src/main/resources/db/migration/V1__baseline.sql:48-77).
CREATE TABLE market_template (
    id                       uuid         PRIMARY KEY,
    template_key             varchar(50)  NOT NULL,
    item_type                varchar(20)  NOT NULL,
    name                     varchar(150) NOT NULL,
    description              varchar(500),
    default_price            integer      NOT NULL,
    default_uses             integer,
    default_duration_minutes integer,
    default_multiplier       numeric(4,2),
    default_challenge_scope  varchar(20),
    default_usable_in_exams  boolean,
    default_consumption_rule varchar(30),
    default_lives_granted    integer,
    CONSTRAINT market_template_key UNIQUE (template_key),
    CONSTRAINT market_template_type_check CHECK (item_type IN ('SHIELD', 'BOOST_XP', 'BOOST_COINS', 'LIFE')),
    CONSTRAINT market_template_price_check CHECK (default_price BETWEEN 1 AND 999999)
);

-- Una oferta de la tienda de una cohorte. Copia el tipo y la mecánica de su plantilla; el tipo y la
-- plantilla no cambian después. Sin límite de stock, total y disponible van nulos; con límite, lo
-- disponible es siempre el total menos lo vendido.
CREATE TABLE market_offer (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    cohort_id        uuid         NOT NULL,
    template_key     varchar(50)  NOT NULL REFERENCES market_template (template_key),
    item_type        varchar(20)  NOT NULL,
    name             varchar(50)  NOT NULL,
    description      varchar(500),
    price            integer      NOT NULL,
    total_stock      integer,
    available_stock  integer,
    units_sold       integer      NOT NULL,
    active           boolean      NOT NULL,
    expires_at       timestamptz,
    uses             integer,
    duration_minutes integer,
    multiplier       numeric(4,2),
    challenge_scope  varchar(20),
    usable_in_exams  boolean,
    consumption_rule varchar(30),
    lives_granted    integer,
    created_at       timestamptz  NOT NULL,
    created_by       uuid         NOT NULL,
    updated_at       timestamptz  NOT NULL,
    updated_by       uuid         NOT NULL,
    CONSTRAINT market_offer_type_check CHECK (item_type IN ('SHIELD', 'BOOST_XP', 'BOOST_COINS', 'LIFE')),
    CONSTRAINT market_offer_price_check CHECK (price BETWEEN 1 AND 999999),
    CONSTRAINT market_offer_total_stock_check CHECK (total_stock IS NULL OR total_stock BETWEEN 1 AND 500),
    CONSTRAINT market_offer_sold_check CHECK (units_sold >= 0),
    -- La red de la compra: con la oferta bloqueada el código no vende sin stock, y si lo hiciera, esto lo frena.
    CONSTRAINT market_offer_available_check
        CHECK ((total_stock IS NULL AND available_stock IS NULL)
               OR (total_stock IS NOT NULL AND available_stock >= 0 AND available_stock = total_stock - units_sold)),
    CONSTRAINT market_offer_uses_check CHECK (uses IS NULL OR uses BETWEEN 1 AND 99),
    CONSTRAINT market_offer_duration_check CHECK (duration_minutes IS NULL OR duration_minutes BETWEEN 1 AND 20160),
    CONSTRAINT market_offer_multiplier_check CHECK (multiplier IS NULL OR multiplier BETWEEN 1.10 AND 10.00),
    CONSTRAINT market_offer_lives_check CHECK (lives_granted IS NULL OR lives_granted BETWEEN 1 AND 10),
    CONSTRAINT market_offer_scope_check
        CHECK (challenge_scope IS NULL OR challenge_scope IN ('ALL', 'THEORETICAL_ONLY', 'PRACTICAL_ONLY')),
    CONSTRAINT market_offer_consumption_check
        CHECK (consumption_rule IS NULL OR consumption_rule IN ('ALWAYS_CONSUME', 'CONSUME_ON_PASS_ONLY')),
    -- La mecánica, por tipo: la vida solo con vidas; el escudo con cargas; el multiplicador con su
    -- multiplicador y o evaluaciones o duración.
    CONSTRAINT market_offer_mechanics_check
        CHECK ((item_type = 'LIFE' AND lives_granted IS NOT NULL AND uses IS NULL AND duration_minutes IS NULL
                AND multiplier IS NULL AND challenge_scope IS NULL AND usable_in_exams IS NULL
                AND consumption_rule IS NULL)
               OR (item_type = 'SHIELD' AND uses IS NOT NULL AND duration_minutes IS NULL AND multiplier IS NULL
                AND challenge_scope IS NOT NULL AND usable_in_exams IS NOT NULL AND consumption_rule IS NULL
                AND lives_granted IS NULL)
               OR (item_type IN ('BOOST_XP', 'BOOST_COINS') AND multiplier IS NOT NULL
                AND (uses IS NULL) <> (duration_minutes IS NULL) AND challenge_scope IS NOT NULL
                AND usable_in_exams IS NOT NULL AND lives_granted IS NULL))
);

-- Las ofertas de una cohorte, la más nueva primero.
CREATE INDEX market_offer_listing_idx ON market_offer (organization_id, cohort_id, created_at DESC, id DESC);

-- Una compra confirmada. Una compra que no pasa no deja fila. El precio y el nombre quedan como
-- estaban al comprar. La fila se inserta al principio de la compra, para que la clave de
-- idempotencia choque antes del cobro, y el asiento y el ítem se completan en la misma transacción:
-- nadie la ve sin ellos.
CREATE TABLE market_order (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL,
    cohort_id       uuid         NOT NULL,
    student_id      uuid         NOT NULL,
    offer_id        uuid         NOT NULL REFERENCES market_offer (id),
    idempotency_key varchar(100) NOT NULL,
    offer_name      varchar(50)  NOT NULL,
    item_type       varchar(20)  NOT NULL,
    quantity        integer      NOT NULL,
    price           integer      NOT NULL,
    status          varchar(20)  NOT NULL,
    coin_entry_id   uuid,
    item_id         uuid,
    created_at      timestamptz  NOT NULL,
    -- Con este nombre lo busca la compra para responder una clave repetida a la vez.
    CONSTRAINT market_order_idempotency_key UNIQUE (organization_id, student_id, idempotency_key),
    CONSTRAINT market_order_type_check CHECK (item_type IN ('SHIELD', 'BOOST_XP', 'BOOST_COINS', 'LIFE')),
    CONSTRAINT market_order_status_check CHECK (status IN ('CONFIRMED')),
    CONSTRAINT market_order_quantity_check CHECK (quantity = 1),
    CONSTRAINT market_order_price_check CHECK (price BETWEEN 1 AND 999999),
    CONSTRAINT market_order_item_check CHECK (item_type <> 'LIFE' OR item_id IS NULL)
);

-- Las compras de un alumno, la más nueva primero.
CREATE INDEX market_order_listing_idx ON market_order (organization_id, student_id, created_at DESC, id DESC);

-- Las cuatro plantillas del núcleo, con los valores del viejo
-- (services/market/src/main/resources/db/migration/V1__baseline.sql:156-182). El viejo no decía en
-- qué desafíos valen los multiplicadores ni si valen en exámenes: van todos y sí, como sus ofertas de
-- ejemplo (services/market/src/main/java/ar/edu/utn/frc/tup/p4/configs/CatalogDataInitializer.java:101, :121-122).
INSERT INTO market_template (id, template_key, item_type, name, description, default_price, default_uses,
                             default_challenge_scope, default_usable_in_exams)
VALUES (gen_random_uuid(), 'tpl-shield-base', 'SHIELD', 'Escudo Base',
        'Protege al alumno cuando falla un desafío: cada carga absorbe un intento fallido sin que pierda una vida.',
        350, 2, 'PRACTICAL_ONLY', true);

INSERT INTO market_template (id, template_key, item_type, name, description, default_price, default_duration_minutes,
                             default_multiplier, default_challenge_scope, default_usable_in_exams)
VALUES (gen_random_uuid(), 'tpl-boost-xp', 'BOOST_XP', 'Elixir de Sabiduría (XP)',
        'Multiplica la experiencia (XP) que gana el alumno al aprobar desafíos, durante un tiempo o por una cantidad de evaluaciones.',
        400, 120, 1.50, 'ALL', true);

INSERT INTO market_template (id, template_key, item_type, name, description, default_price, default_uses,
                             default_multiplier, default_challenge_scope, default_usable_in_exams,
                             default_consumption_rule)
VALUES (gen_random_uuid(), 'tpl-boost-coins', 'BOOST_COINS', 'Imán de Monedas',
        'Multiplica las monedas que gana el alumno al aprobar desafíos, durante un tiempo o por una cantidad de evaluaciones.',
        300, 3, 2.00, 'ALL', true, 'CONSUME_ON_PASS_ONLY');

INSERT INTO market_template (id, template_key, item_type, name, description, default_price, default_lives_granted)
VALUES (gen_random_uuid(), 'tpl-life-potion', 'LIFE', 'Poción de Vida Base',
        'Le devuelve vidas al alumno para que pueda seguir intentando los desafíos del curso.',
        500, 1);
