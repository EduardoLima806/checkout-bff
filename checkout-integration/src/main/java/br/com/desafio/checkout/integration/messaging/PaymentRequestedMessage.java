package br.com.desafio.checkout.integration.messaging;

import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * Contrato da mensagem {@code payment.requested}: o mesmo JSON é gravado no registry do Spring
 * Modulith (outbox) e publicado no RabbitMQ.
 *
 * <p>Existe porque o {@code checkout-core} não depende do Spring e por isso não pode anotar o
 * {@link PaymentRequested} com {@link Externalized}. Também separa o formato da mensagem do record
 * do domínio. Do cartão, só os últimos 4 dígitos ({@code null} no Pix): nunca PAN nem CVV (PRD
 * RF-26).
 */
@Externalized(PaymentTopology.EXTERNALIZATION_TARGET)
public record PaymentRequestedMessage(
    UUID attemptId,
    UUID cartId,
    String method,
    BigDecimal amount,
    String currency,
    String lastDigits,
    SimulationHint hint,
    String correlationId) {

  public static PaymentRequestedMessage from(PaymentRequested event) {
    Objects.requireNonNull(event, "event");
    return new PaymentRequestedMessage(
        event.attemptId(),
        event.cartId(),
        event.method(),
        event.amount(),
        event.currency(),
        event.lastDigits(),
        event.hint(),
        event.correlationId());
  }

  /**
   * @throws NullPointerException se faltar um campo obrigatório (mensagem malformada)
   */
  public PaymentRequested toEvent() {
    return new PaymentRequested(
        attemptId, cartId, method, amount, currency, lastDigits, hint, correlationId);
  }
}
