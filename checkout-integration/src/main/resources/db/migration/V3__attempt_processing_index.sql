-- Varredura de tentativas presas em PROCESSANDO (StuckPaymentSweeper, techspec → Known Risks):
-- índice parcial só com as tentativas em andamento, ordenadas pela criação. Fica pequeno (as
-- finalizadas saem dele) e evita varrer toda a payment_attempt a cada execução do job.
CREATE INDEX ix_attempt_processing_created
    ON payment_attempt (created_at)
    WHERE status = 'PROCESSANDO';
