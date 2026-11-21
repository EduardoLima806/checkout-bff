package br.com.desafio.checkout.bff.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Métricas de negócio da camada web (techspec → Monitoring and Observability). As métricas do
 * pagamento assíncrono ficam nos adapters do {@code checkout-integration}; o core não conhece
 * Micrometer.
 *
 * <ul>
 *   <li>{@code checkout_precheckout_total{outcome}}: {@code success} ou o {@code errorCode};
 *   <li>{@code checkout_errors_total{errorCode}}: toda resposta {@code frontendError}.
 * </ul>
 *
 * <p>As tags só recebem valores do catálogo de erros: cardinalidade fixa.
 */
@Component
public class CheckoutMetrics {

  public static final String SUCCESS = "success";

  static final String PRE_CHECKOUT = "checkout.precheckout";
  static final String ERRORS = "checkout.errors";

  private final MeterRegistry registry;

  public CheckoutMetrics(MeterRegistry registry) {
    this.registry = Objects.requireNonNull(registry, "registry");
  }

  public void preCheckout(String outcome) {
    Counter.builder(PRE_CHECKOUT)
        .description("Pré-checkouts por resultado (success ou errorCode)")
        .tag("outcome", Objects.requireNonNull(outcome, "outcome"))
        .register(registry)
        .increment();
  }

  public void error(String errorCode) {
    Counter.builder(ERRORS)
        .description("Respostas de erro (frontendError) por errorCode")
        .tag("errorCode", Objects.requireNonNull(errorCode, "errorCode"))
        .register(registry)
        .increment();
  }
}
