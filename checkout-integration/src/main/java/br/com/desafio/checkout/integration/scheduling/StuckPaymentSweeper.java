package br.com.desafio.checkout.integration.scheduling;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Job que encerra tentativas presas em {@code PROCESSANDO} (techspec → Known Risks). Uma mensagem
 * que acabou na DLQ deixaria a tentativa assim para sempre, com o frontend em polling e o carrinho
 * bloqueado. Depois de {@code stuck-after}, a tentativa vira {@code RECUSADO(TIMEOUT)} e o carrinho
 * volta a {@code OPEN}.
 *
 * <p>Cada tentativa é expirada em sua própria transação ({@link ExpireStuckPaymentUseCase}), sob o
 * mesmo lock do processamento: se o evento ainda chegar, ele encontra a tentativa finalizada e é
 * ignorado. Uma falha não interrompe o lote: a tentativa é retomada na próxima execução.
 */
public class StuckPaymentSweeper {

  private static final Logger LOG = LoggerFactory.getLogger(StuckPaymentSweeper.class);

  private final PaymentAttemptRepository attempts;
  private final ExpireStuckPaymentUseCase expireStuckPayment;
  private final Clock clock;
  private final Duration stuckAfter;
  private final int batchSize;
  private final PaymentMetrics metrics;

  public StuckPaymentSweeper(
      PaymentAttemptRepository attempts,
      ExpireStuckPaymentUseCase expireStuckPayment,
      Clock clock,
      StuckPaymentSweeperProperties properties,
      PaymentMetrics metrics) {
    this.attempts = Objects.requireNonNull(attempts, "attempts");
    this.expireStuckPayment = Objects.requireNonNull(expireStuckPayment, "expireStuckPayment");
    this.clock = Objects.requireNonNull(clock, "clock");
    Objects.requireNonNull(properties, "properties");
    this.stuckAfter = properties.stuckAfter();
    this.batchSize = properties.batchSize();
    this.metrics = Objects.requireNonNull(metrics, "metrics");
  }

  /**
   * @return número de tentativas expiradas nesta execução
   */
  @Scheduled(
      fixedDelayString =
          "${checkout.payment.sweeper.interval:"
              + StuckPaymentSweeperProperties.DEFAULT_INTERVAL
              + "}",
      initialDelayString =
          "${checkout.payment.sweeper.interval:"
              + StuckPaymentSweeperProperties.DEFAULT_INTERVAL
              + "}")
  public int sweep() {
    Instant cutoff = clock.instant().minus(stuckAfter);
    List<PaymentAttempt> stuck = attempts.findProcessingCreatedBefore(cutoff, batchSize);
    int expired = 0;
    for (PaymentAttempt attempt : stuck) {
      if (expire(attempt)) {
        expired++;
      }
    }
    return expired;
  }

  private boolean expire(PaymentAttempt attempt) {
    try {
      boolean expired = expireStuckPayment.expire(attempt.id(), attempt.cartId());
      if (expired) {
        LOG.warn(
            "Tentativa {} do carrinho {} em PROCESSANDO desde {}: RECUSADO(TIMEOUT)",
            attempt.id(),
            attempt.cartId(),
            attempt.createdAt());
        metrics.paymentFinished(
            attempt.method(),
            PaymentStatus.RECUSADO,
            DeclineReason.TIMEOUT,
            Duration.between(attempt.createdAt(), clock.instant()));
      }
      return expired;
    } catch (RuntimeException e) {
      LOG.error(
          "Falha ao expirar a tentativa {} do carrinho {}; nova tentativa na próxima execução",
          attempt.id(),
          attempt.cartId(),
          e);
      return false;
    }
  }
}
