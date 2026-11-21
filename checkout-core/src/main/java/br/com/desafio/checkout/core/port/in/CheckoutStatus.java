package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import java.util.Objects;

/** Carrinho e sua última tentativa de pagamento ({@code PROCESSANDO} ou {@code APROVADO}). */
public record CheckoutStatus(Cart cart, PaymentAttempt attempt) {

  public CheckoutStatus {
    Objects.requireNonNull(cart, "cart");
    Objects.requireNonNull(attempt, "attempt");
  }
}
