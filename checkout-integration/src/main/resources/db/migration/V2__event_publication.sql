-- Outbox transacional: registry de publicações de eventos do Spring Modulith (events-jdbc).
-- Cópia do schema v2 para PostgreSQL do Spring Modulith 2.1
-- (org/springframework/modulith/events/jdbc/schemas/v2/schema-postgresql.sql), versionado no Flyway
-- em vez da inicialização automática do Modulith (spring.modulith.events.jdbc.schema-initialization).
--
-- O StartCheckoutService grava aqui o PaymentRequested na mesma transação da tentativa; o Modulith
-- o externaliza para o RabbitMQ depois do commit e marca completion_date. Linhas sem completion_date
-- são republicadas no restart (spring.modulith.events.republish-outstanding-events-on-restart).
-- serialized_event nunca contém PAN nem CVV: o evento só carrega os últimos 4 dígitos (PRD RF-26).

CREATE TABLE event_publication (
    id                     uuid                     NOT NULL,
    listener_id            text                     NOT NULL,
    event_type             text                     NOT NULL,
    serialized_event       text                     NOT NULL,
    publication_date       timestamp with time zone NOT NULL,
    completion_date        timestamp with time zone,
    status                 text,
    completion_attempts    integer,
    last_resubmission_date timestamp with time zone,
    PRIMARY KEY (id)
);

CREATE INDEX event_publication_serialized_event_hash_idx
    ON event_publication USING hash (serialized_event);

CREATE INDEX event_publication_by_completion_date_idx
    ON event_publication (completion_date);
