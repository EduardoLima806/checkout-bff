package br.com.desafio.checkout.integration.observability;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class PaymentMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final PaymentMetrics metrics = new PaymentMetrics(registry);

  @Test
  void countsRequestsByMethodType() {
    metrics.paymentRequested("Cartão de Crédito");
    metrics.paymentRequested("Cartão de Crédito");
    metrics.paymentRequested("Pix");

    assertThat(requested("CREDIT_CARD")).isEqualTo(2);
    assertThat(requested("PIX")).isEqualTo(1);
  }

  @Test
  void unknownMethodIsTaggedAsUnknown() {
    metrics.paymentRequested("Boleto");
    metrics.paymentRequested(null);

    assertThat(requested("UNKNOWN")).isEqualTo(2);
  }

  @Test
  void approvalIsCountedWithoutReasonAndTimed() {
    metrics.paymentFinished("Pix", PaymentStatus.APROVADO, null, Duration.ofMillis(1200));

    assertThat(
            registry
                .get("checkout.payment.result")
                .tags("method", "PIX", "status", "APROVADO", "reason", "NONE")
                .counter()
                .count())
        .isEqualTo(1);
    Timer timer =
        registry
            .get("checkout.payment.duration")
            .tags("method", "PIX", "status", "APROVADO")
            .timer();
    assertThat(timer.count()).isEqualTo(1);
    assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(1200);
  }

  @Test
  void declineCarriesTheReason() {
    metrics.paymentFinished(
        "Cartão de Débito",
        PaymentStatus.RECUSADO,
        DeclineReason.CARD_DECLINED,
        Duration.ofMillis(500));

    assertThat(
            registry
                .get("checkout.payment.result")
                .tags("method", "DEBIT_CARD", "status", "RECUSADO", "reason", "CARD_DECLINED")
                .counter()
                .count())
        .isEqualTo(1);
  }

  @Test
  void unknownDurationIsNotTimed() {
    metrics.paymentFinished("Pix", PaymentStatus.APROVADO, null, null);

    assertThat(registry.get("checkout.payment.result").counter().count()).isEqualTo(1);
    assertThat(registry.find("checkout.payment.duration").timer()).isNull();
  }

  @Test
  void negativeDurationIsRecordedAsZero() {
    metrics.paymentFinished("Pix", PaymentStatus.APROVADO, null, Duration.ofSeconds(-1));

    assertThat(registry.get("checkout.payment.duration").timer().totalTime(TimeUnit.SECONDS))
        .isZero();
  }

  private double requested(String method) {
    return registry.get("checkout.payment.requested").tag("method", method).counter().count();
  }
}
