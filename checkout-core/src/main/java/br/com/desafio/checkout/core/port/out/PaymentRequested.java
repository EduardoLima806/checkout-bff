package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.SimulationHint;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento que pede o processamento assíncrono de uma tentativa. Só tipos simples, para serialização
 * direta. Nunca contém PAN nem CVV: apenas {@code lastDigits} ({@code null} para Pix).
 */
public record PaymentRequested(
    UUID attemptId,
    UUID cartId,
    String method,
    BigDecimal amount,
    String currency,
    String lastDigits,
    SimulationHint hint,
    String correlationId) {

  public PaymentRequested {
    Objects.requireNonNull(attemptId, "attemptId");
    Objects.requireNonNull(cartId, "cartId");
    Objects.requireNonNull(method, "method");
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(currency, "currency");
    Objects.requireNonNull(hint, "hint");
    Objects.requireNonNull(correlationId, "correlationId");
  }

  public PaymentAttemptId toAttemptId() {
    return new PaymentAttemptId(attemptId);
  }

  public CartId toCartId() {
    return new CartId(cartId);
  }

  public Money toMoney() {
    return new Money(amount, Currency.getInstance(currency));
  }
}
