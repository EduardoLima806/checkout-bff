-- Schema inicial do checkout (techspec → "Data Models").
-- Por construção, não existe coluna para o número completo do cartão (PAN) nem para o CVV:
-- de um cartão, só os últimos 4 dígitos são persistidos (PRD RF-25, PCI-DSS, LGPD).
-- Migrations aplicadas nunca são editadas: qualquer mudança entra em uma nova versão.

CREATE TABLE cart (
    id           uuid          PRIMARY KEY,
    status       varchar(16)   NOT NULL CONSTRAINT ck_cart_status
                                   CHECK (status IN ('OPEN', 'PROCESSING', 'PAID')),
    total_amount numeric(10,2) NOT NULL CONSTRAINT ck_cart_total CHECK (total_amount >= 0),
    currency     char(3)       NOT NULL,
    created_at   timestamptz   NOT NULL,
    expires_at   timestamptz   NOT NULL,
    version      bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_cart_expiry CHECK (expires_at > created_at)
);

-- Snapshot dos produtos no momento do pré-checkout (sem quantidade: cada plano entra uma vez).
CREATE TABLE cart_item (
    cart_id     uuid          NOT NULL REFERENCES cart (id) ON DELETE CASCADE,
    position    integer       NOT NULL,
    slug        varchar(64)   NOT NULL,
    name        varchar(128)  NOT NULL,
    description text          NOT NULL,
    unit_price  numeric(10,2) NOT NULL CONSTRAINT ck_cart_item_price CHECK (unit_price >= 0),
    currency    char(3)       NOT NULL,
    PRIMARY KEY (cart_id, position),
    CONSTRAINT ux_cart_item_slug UNIQUE (cart_id, slug)
);

-- Snapshot dos meios de pagamento devolvidos no pré-checkout (validação do checkout, RF-12).
CREATE TABLE cart_payment_method (
    cart_id  uuid        NOT NULL REFERENCES cart (id) ON DELETE CASCADE,
    position integer     NOT NULL,
    name     varchar(64) NOT NULL,
    PRIMARY KEY (cart_id, position)
);

CREATE TABLE payment_attempt (
    id             uuid          PRIMARY KEY,
    cart_id        uuid          NOT NULL REFERENCES cart (id),
    method         varchar(64)   NOT NULL,
    status         varchar(16)   NOT NULL CONSTRAINT ck_attempt_status
                                     CHECK (status IN ('PROCESSANDO', 'APROVADO', 'RECUSADO')),
    amount         numeric(10,2) NOT NULL CONSTRAINT ck_attempt_amount CHECK (amount >= 0),
    currency       char(3)       NOT NULL,
    last_digits    char(4)       NULL CONSTRAINT ck_attempt_last_digits
                                     CHECK (last_digits ~ '^[0-9]{4}$'),
    pix_code       text          NULL,
    decline_reason varchar(32)   NULL,
    correlation_id text          NOT NULL, -- vem de header do cliente: sem limite arbitrário
    created_at     timestamptz   NOT NULL,
    processed_at   timestamptz   NULL,
    CONSTRAINT ck_attempt_final_state CHECK (
        (status = 'PROCESSANDO' AND processed_at IS NULL AND decline_reason IS NULL AND pix_code IS NULL)
        OR (status = 'APROVADO' AND processed_at IS NOT NULL AND decline_reason IS NULL)
        OR (status = 'RECUSADO' AND processed_at IS NOT NULL AND decline_reason IS NOT NULL
            AND pix_code IS NULL)
    )
);

-- Consulta da tentativa mais recente do carrinho (polling e processamento).
CREATE INDEX ix_attempt_cart_created ON payment_attempt (cart_id, created_at DESC);

-- Garantia final contra cobrança duplicada (RF-17): no máximo uma tentativa ativa ou aprovada
-- por carrinho. Recusadas não contam, para permitir nova tentativa no mesmo carrinho (RF-20).
CREATE UNIQUE INDEX ux_attempt_active ON payment_attempt (cart_id)
    WHERE status IN ('PROCESSANDO', 'APROVADO');
