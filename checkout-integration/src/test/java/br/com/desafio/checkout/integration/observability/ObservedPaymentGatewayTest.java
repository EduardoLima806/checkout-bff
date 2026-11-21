package br.com.desafio.checkout.integration.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(OutputCaptureExtension.class)
class ObservedPaymentGatewayTest {

  private static final Instant CREATED = Instant.parse("2026-11-20T12:00:00Z");
  private static final Instant PROCESSED = CREATED.plusMillis(1500);
  private static final Money AMOUNT =
      new Money(new BigDecimal("39.90"), Currency.getInstance("BRL"));

  private final PaymentGateway delegate = mock(PaymentGateway.class);
  private final PaymentAttemptRepository attempts = mock(PaymentAttemptRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final ObservedPaymentGateway gateway =
      new ObservedPaymentGateway(delegate, attempts, new PaymentMetrics(registry));

  private final PaymentAttempt attempt =
      PaymentAttempt.start(
          PaymentAttemptId.newId(),
          CartId.newId(),
          "Cartão de Crédito",
          AMOUNT,
          "4242",
          "corr-1",
          CREATED);
  private final PaymentCharge charge =
      new PaymentCharge(
          attempt.id(), attempt.cartId(), attempt.method(), AMOUNT, "4242", SimulationHint.NONE);

  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void approvalIsLoggedAndMeasuredFromTheAttemptCreation(CapturedOutput output) {
    when(attempts.findLatestByCart(attempt.cartId())).thenReturn(Optional.of(attempt));
    PaymentOutcome approved = PaymentOutcome.approved(PROCESSED);
    when(delegate.charge(charge)).thenReturn(approved);

    assertThat(gateway.charge(charge)).isSameAs(approved);

    assertThat(output.getOut()).contains("Pagamento aprovado", attempt.id().toString());
    assertThat(
            registry
                .get("checkout.payment.result")
                .tags("method", "CREDIT_CARD", "status", "APROVADO", "reason", "NONE")
                .counter()
                .count())
        .isEqualTo(1);
    assertThat(registry.get("checkout.payment.duration").timer().totalTime(TimeUnit.MILLISECONDS))
        .isEqualTo(1500);
  }

  @Test
  void declineIsLoggedWithTheReason(CapturedOutput output) {
    when(attempts.findLatestByCart(attempt.cartId())).thenReturn(Optional.of(attempt));
    when(delegate.charge(charge))
        .thenReturn(PaymentOutcome.declined(DeclineReason.CARD_DECLINED, PROCESSED));

    gateway.charge(charge);

    assertThat(output.getOut()).contains("Pagamento recusado", "CARD_DECLINED");
    assertThat(registry.get("checkout.payment.result").tag("reason", "CARD_DECLINED").counter())
        .isNotNull();
  }

  @Test
  void nothingIsRecordedBeforeTheCommit() {
    when(attempts.findLatestByCart(attempt.cartId())).thenReturn(Optional.of(attempt));
    when(delegate.charge(charge)).thenReturn(PaymentOutcome.approved(PROCESSED));
    TransactionSynchronizationManager.initSynchronization();

    gateway.charge(charge);

    assertThat(registry.find("checkout.payment.result").counter()).isNull();
    List<TransactionSynchronization> synchronizations =
        TransactionSynchronizationManager.getSynchronizations();
    synchronizations.forEach(TransactionSynchronization::afterCommit);
    assertThat(registry.get("checkout.payment.result").counter().count()).isEqualTo(1);
  }

  @Test
  void unknownAttemptStillCountsTheResultButNotTheDuration() {
    when(attempts.findLatestByCart(attempt.cartId())).thenReturn(Optional.empty());
    when(delegate.charge(charge)).thenReturn(PaymentOutcome.approved(PROCESSED));

    gateway.charge(charge);

    assertThat(registry.get("checkout.payment.result").counter().count()).isEqualTo(1);
    assertThat(registry.find("checkout.payment.duration").timer()).isNull();
  }
}
