package br.com.desafio.checkout.integration.observability;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentMethodType;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Métricas de negócio do pagamento assíncrono (techspec → Monitoring and Observability):
 *
 * <ul>
 *   <li>{@code checkout_payment_requested_total{method}}: checkouts aceitos (evento gravado no
 *       outbox e transação confirmada);
 *   <li>{@code checkout_payment_result_total{method,status,reason}}: tentativas finalizadas;
 *   <li>{@code checkout_payment_duration_seconds{method,status}}: do pedido (criação da tentativa)
 *       até a finalização, com histograma e SLO de 5 s (PRD → Objectives).
 * </ul>
 *
 * <p>A tag {@code method} é o tipo do meio ({@code CREDIT_CARD}, {@code DEBIT_CARD}, {@code PIX}),
 * nunca o texto exibido: cardinalidade fixa e sem acentos nos rótulos.
 */
public class PaymentMetrics {

  static final String REQUESTED = "checkout.payment.requested";
  static final String RESULT = "checkout.payment.result";
  static final String DURATION = "checkout.payment.duration";

  /** {@code reason} de um pagamento aprovado. */
  static final String NO_REASON = "NONE";

  static final String UNKNOWN_METHOD = "UNKNOWN";

  /** SLO do PRD: pagamento finalizado em até 5 s. */
  static final Duration PAYMENT_SLO = Duration.ofSeconds(5);

  private final MeterRegistry registry;

  public PaymentMetrics(MeterRegistry registry) {
    this.registry = Objects.requireNonNull(registry, "registry");
  }

  public void paymentRequested(String method) {
    Counter.builder(REQUESTED)
        .description("Checkouts aceitos, com o pagamento enviado ao processamento assíncrono")
        .tag("method", methodTag(method))
        .register(registry)
        .increment();
  }

  /**
   * @param reason motivo da recusa; {@code null} na aprovação
   * @param elapsed tempo do pedido até a finalização; {@code null} quando desconhecido (a duração
   *     não é registrada, para não distorcer o histograma)
   */
  public void paymentFinished(
      String method,
      PaymentStatus status,
      @Nullable DeclineReason reason,
      @Nullable Duration elapsed) {
    Objects.requireNonNull(status, "status");
    String methodTag = methodTag(method);
    Counter.builder(RESULT)
        .description("Pagamentos finalizados (aprovados ou recusados)")
        .tag("method", methodTag)
        .tag("status", status.name())
        .tag("reason", reason == null ? NO_REASON : reason.name())
        .register(registry)
        .increment();
    if (elapsed == null) {
      return;
    }
    Timer.builder(DURATION)
        .description("Tempo do pedido de checkout até a finalização do pagamento")
        .tag("method", methodTag)
        .tag("status", status.name())
        .publishPercentileHistogram()
        .serviceLevelObjectives(PAYMENT_SLO)
        .register(registry)
        .record(elapsed.isNegative() ? Duration.ZERO : elapsed);
  }

  static String methodTag(String method) {
    return PaymentMethodType.fromName(method).map(Enum::name).orElse(UNKNOWN_METHOD);
  }
}
