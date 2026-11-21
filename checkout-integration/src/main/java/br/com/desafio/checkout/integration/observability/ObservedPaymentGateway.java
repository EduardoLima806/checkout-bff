package br.com.desafio.checkout.integration.observability;

import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decorator do {@link PaymentGateway} que registra o resultado da cobrança: log {@code INFO} da
 * transição (aprovado ou recusado) e as métricas de resultado e de duração.
 *
 * <p>O {@code ProcessPaymentService} só chama o gateway para uma tentativa ainda {@code
 * PROCESSANDO}, com o carrinho travado. O registro acontece depois do commit: um rollback (que leva
 * a um novo processamento da mensagem) não conta duas vezes. A duração vai da criação da tentativa
 * (o {@code POST /checkout}) até o {@code processedAt} do resultado.
 */
public class ObservedPaymentGateway implements PaymentGateway {

  private static final Logger LOG = LoggerFactory.getLogger(ObservedPaymentGateway.class);

  private final PaymentGateway delegate;
  private final PaymentAttemptRepository attempts;
  private final PaymentMetrics metrics;

  public ObservedPaymentGateway(
      PaymentGateway delegate, PaymentAttemptRepository attempts, PaymentMetrics metrics) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
    this.attempts = Objects.requireNonNull(attempts, "attempts");
    this.metrics = Objects.requireNonNull(metrics, "metrics");
  }

  @Override
  public PaymentOutcome charge(PaymentCharge charge) {
    Objects.requireNonNull(charge, "charge");
    Instant requestedAt = requestedAt(charge);
    PaymentOutcome outcome = delegate.charge(charge);
    AfterCommit.run(() -> record(charge, outcome, requestedAt));
    return outcome;
  }

  private @Nullable Instant requestedAt(PaymentCharge charge) {
    return attempts
        .findLatestByCart(charge.cartId())
        .filter(attempt -> attempt.id().equals(charge.attemptId()))
        .map(PaymentAttempt::createdAt)
        .orElse(null);
  }

  private void record(PaymentCharge charge, PaymentOutcome outcome, @Nullable Instant requestedAt) {
    if (outcome.isApproved()) {
      LOG.info(
          "Pagamento aprovado: tentativa {} do carrinho {} ({})",
          charge.attemptId(),
          charge.cartId(),
          charge.method());
    } else {
      LOG.info(
          "Pagamento recusado: tentativa {} do carrinho {} ({}, motivo {})",
          charge.attemptId(),
          charge.cartId(),
          charge.method(),
          outcome.declineReason());
    }
    Duration elapsed =
        requestedAt == null ? null : Duration.between(requestedAt, outcome.processedAt());
    metrics.paymentFinished(charge.method(), outcome.status(), outcome.declineReason(), elapsed);
  }
}
