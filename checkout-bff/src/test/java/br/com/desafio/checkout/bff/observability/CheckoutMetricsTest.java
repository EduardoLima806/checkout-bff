package br.com.desafio.checkout.bff.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class CheckoutMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final CheckoutMetrics metrics = new CheckoutMetrics(registry);

  @Test
  void countsPreCheckoutsByOutcome() {
    metrics.preCheckout(CheckoutMetrics.SUCCESS);
    metrics.preCheckout(CheckoutMetrics.SUCCESS);
    metrics.preCheckout("PRODUCT_NOT_FOUND");

    assertThat(preCheckouts("success")).isEqualTo(2);
    assertThat(preCheckouts("PRODUCT_NOT_FOUND")).isEqualTo(1);
  }

  @Test
  void countsErrorsByErrorCode() {
    metrics.error("CART_NOT_FOUND");
    metrics.error("CART_NOT_FOUND");
    metrics.error("SERVICE_UNAVAILABLE");

    assertThat(registry.get("checkout.errors").tag("errorCode", "CART_NOT_FOUND").counter().count())
        .isEqualTo(2);
    assertThat(
            registry
                .get("checkout.errors")
                .tag("errorCode", "SERVICE_UNAVAILABLE")
                .counter()
                .count())
        .isEqualTo(1);
  }

  private double preCheckouts(String outcome) {
    return registry.get("checkout.precheckout").tag("outcome", outcome).counter().count();
  }
}
