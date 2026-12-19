-- Núcleo de economy: la cuenta de cada alumno en cada cohorte, los dos libros (monedas y vidas), los
-- ajustes manuales y el inventario. Todo es de una organización; organization_id no lleva clave
-- foránea (la tabla de organizaciones es de identity), y las cohortes, los alumnos, las inscripciones
-- y las órdenes son solo un uuid: son de courses, identity y market.

-- Una cuenta por alumno y cohorte. El saldo y las vidas son la suma de sus libros, y nunca son
-- negativos: lo frena el código y, además, la base.
CREATE TABLE economy_account (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    cohort_id       uuid          NOT NULL,
    student_id      uuid          NOT NULL,
    -- La inscripción que la abrió o reabrió; nula si la abrió el primer uso, que no la conoce.
    enrollment_id   uuid,
    balance         numeric(12,2) NOT NULL,
    lives           integer       NOT NULL,
    status          varchar(20)   NOT NULL,
    closed_at       timestamptz,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT economy_account_key UNIQUE (cohort_id, student_id),
    CONSTRAINT economy_account_balance_check CHECK (balance >= 0 AND balance <= 9999999999.99),
    CONSTRAINT economy_account_lives_check CHECK (lives >= 0),
    CONSTRAINT economy_account_status_check CHECK (status IN ('OPEN', 'UNENROLLED', 'ARCHIVED')),
    CONSTRAINT economy_account_closed_check CHECK ((status = 'OPEN') = (closed_at IS NULL))
);

-- Las cuentas de una cohorte, la más nueva primero.
CREATE INDEX economy_account_listing_idx ON economy_account (organization_id, cohort_id, created_at DESC, id DESC);

-- El libro de monedas. Cada asiento deja el saldo que quedó; ninguno se edita ni se borra.
CREATE TABLE economy_coin_entry (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    account_id      uuid          NOT NULL REFERENCES economy_account (id),
    type            varchar(30)   NOT NULL,
    amount          numeric(12,2) NOT NULL,
    balance_after   numeric(12,2) NOT NULL,
    -- Lo que causó el asiento: el ajuste, la compra, la anulación. Con el tipo, no se repite.
    reference_id    uuid          NOT NULL,
    reversal_of     uuid          REFERENCES economy_coin_entry (id),
    actor_id        uuid,
    description     varchar(100),
    created_at      timestamptz   NOT NULL,
    CONSTRAINT economy_coin_entry_reference_key UNIQUE (account_id, type, reference_id),
    -- Un asiento se anula una sola vez.
    CONSTRAINT economy_coin_entry_reversal_key UNIQUE (reversal_of),
    CONSTRAINT economy_coin_entry_amount_check CHECK (amount <> 0),
    CONSTRAINT economy_coin_entry_balance_check CHECK (balance_after >= 0 AND balance_after <= 9999999999.99),
    CONSTRAINT economy_coin_entry_type_check
        CHECK (type IN ('MANUAL_GRANT_CREDIT', 'MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT', 'REVERSAL')),
    CONSTRAINT economy_coin_entry_sign_check
        CHECK ((type = 'MANUAL_GRANT_CREDIT' AND amount > 0)
               OR (type IN ('MANUAL_GRANT_DEBIT', 'PURCHASE_DEBIT') AND amount < 0)
               OR type = 'REVERSAL'),
    CONSTRAINT economy_coin_entry_reversal_check CHECK ((type = 'REVERSAL') = (reversal_of IS NOT NULL))
);

-- Los movimientos de una cuenta, el más nuevo primero.
CREATE INDEX economy_coin_entry_listing_idx ON economy_coin_entry (account_id, created_at DESC, id DESC);

-- El libro de vidas, con las mismas reglas.
CREATE TABLE economy_life_entry (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    account_id      uuid        NOT NULL REFERENCES economy_account (id),
    type            varchar(30) NOT NULL,
    quantity        integer     NOT NULL,
    lives_after     integer     NOT NULL,
    reference_id    uuid        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT economy_life_entry_reference_key UNIQUE (account_id, type, reference_id),
    CONSTRAINT economy_life_entry_type_check CHECK (type IN ('INITIAL_CREDIT', 'PURCHASE_CREDIT')),
    CONSTRAINT economy_life_entry_quantity_check CHECK (quantity > 0),
    CONSTRAINT economy_life_entry_lives_check CHECK (lives_after >= 0)
);

CREATE INDEX economy_life_entry_listing_idx ON economy_life_entry (account_id, created_at DESC, id DESC);

-- Un ajuste manual: el id lo pone quien lo pide, y repetirlo con los mismos datos devuelve lo mismo.
-- request_hash es el SHA-256 de los datos; skipped, a quién no se le aplicó y por qué: una línea
-- "<alumno> <motivo>" por alumno (hasta 200, el tope del ajuste).
CREATE TABLE economy_coin_grant (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    cohort_id       uuid          NOT NULL,
    operation       varchar(10)   NOT NULL,
    amount          numeric(12,2) NOT NULL,
    concept         varchar(30)   NOT NULL,
    reason          varchar(100),
    request_hash    varchar(64)   NOT NULL,
    skipped         text          NOT NULL,
    requested_by    uuid          NOT NULL,
    created_at      timestamptz   NOT NULL,
    CONSTRAINT economy_coin_grant_operation_check CHECK (operation IN ('CREDIT', 'DEBIT')),
    CONSTRAINT economy_coin_grant_amount_check CHECK (amount > 0 AND amount <= 1000000)
);

-- Lo que el alumno compró. Una orden crea un ítem en la cuenta, una sola vez.
CREATE TABLE economy_item (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    account_id       uuid         NOT NULL REFERENCES economy_account (id),
    order_id         uuid         NOT NULL,
    item_type        varchar(20)  NOT NULL,
    effect           varchar(30)  NOT NULL,
    name             varchar(50)  NOT NULL,
    uses             integer,
    remaining_uses   integer,
    duration_minutes integer,
    multiplier       numeric(4,2),
    challenge_scope  varchar(20)  NOT NULL,
    usable_in_exams  boolean      NOT NULL,
    consumption_rule varchar(30),
    status           varchar(20)  NOT NULL,
    acquired_at      timestamptz  NOT NULL,
    CONSTRAINT economy_item_order_key UNIQUE (account_id, order_id),
    CONSTRAINT economy_item_type_check CHECK (item_type IN ('SHIELD', 'BOOST_XP', 'BOOST_COINS')),
    CONSTRAINT economy_item_scope_check CHECK (challenge_scope IN ('ALL', 'THEORETICAL_ONLY', 'PRACTICAL_ONLY')),
    CONSTRAINT economy_item_consumption_check
        CHECK (consumption_rule IS NULL OR consumption_rule IN ('ALWAYS_CONSUME', 'CONSUME_ON_PASS_ONLY')),
    CONSTRAINT economy_item_status_check CHECK (status IN ('AVAILABLE')),
    -- O usos o duración: nunca los dos ni ninguno.
    CONSTRAINT economy_item_usage_check CHECK ((uses IS NULL) <> (duration_minutes IS NULL)),
    CONSTRAINT economy_item_remaining_check CHECK ((uses IS NULL) = (remaining_uses IS NULL)),
    CONSTRAINT economy_item_uses_check
        CHECK (uses IS NULL OR (uses BETWEEN 1 AND 99 AND remaining_uses BETWEEN 0 AND uses)),
    CONSTRAINT economy_item_duration_check CHECK (duration_minutes IS NULL OR duration_minutes BETWEEN 1 AND 20160),
    CONSTRAINT economy_item_multiplier_check CHECK (multiplier IS NULL OR multiplier BETWEEN 1.10 AND 10.00)
);

CREATE INDEX economy_item_listing_idx ON economy_item (account_id, acquired_at DESC, id DESC);

-- Ningún asiento se edita ni se borra, tampoco desde fuera de la aplicación.
CREATE FUNCTION economy_reject_ledger_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Los asientos de % no se cambian ni se borran', TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER economy_coin_entry_immutable BEFORE UPDATE OR DELETE ON economy_coin_entry
    FOR EACH ROW EXECUTE FUNCTION economy_reject_ledger_change();

CREATE TRIGGER economy_life_entry_immutable BEFORE UPDATE OR DELETE ON economy_life_entry
    FOR EACH ROW EXECUTE FUNCTION economy_reject_ledger_change();
