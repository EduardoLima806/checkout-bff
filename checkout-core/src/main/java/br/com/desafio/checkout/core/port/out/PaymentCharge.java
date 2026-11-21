package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.SimulationHint;
import java.util.Objects;

/**
 * Pedido de cobrança enviado ao {@link PaymentGateway}.
 *
 * @param lastDigits últimos 4 dígitos do cartão, ou {@code null} para Pix
 */
public record PaymentCharge(
    PaymentAttemptId attemptId,
    CartId cartId,
    String method,
    Money amount,
    String lastDigits,
    SimulationHint hint) {

  public PaymentCharge {
    Objects.requireNonNull(attemptId, "attemptId");
    Objects.requireNonNull(cartId, "cartId");
    Objects.requireNonNull(method, "method");
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(hint, "hint");
  }
}
