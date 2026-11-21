package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Objetos de domínio para os testes de persistência. */
final class PersistenceFixtures {

  /** Truncado em microssegundos: a precisão do {@code timestamptz} do PostgreSQL. */
  static final Instant NOW = Instant.parse("2026-11-20T12:34:56.123456Z");

  static final Product BASICO =
      new Product(new ProductSlug("basico"), "Básico", "Plano Básico", Money.of("19.90", "BRL"));
  static final Product PREMIUM =
      new Product(new ProductSlug("premium"), "Premium", "Plano Premium", Money.of("39.90", "BRL"));
  static final List<String> METHODS = List.of("Cartão de Crédito", "Cartão de Débito", "Pix");

  private PersistenceFixtures() {}

  static Cart newCart() {
    return Cart.create(
        CartId.newId(), List.of(PREMIUM, BASICO), METHODS, NOW, Duration.ofMinutes(30));
  }

  static Cart restoredCart(CartStatus status, long version) {
    Cart cart = newCart();
    return Cart.restore(
        cart.id(),
        cart.items(),
        cart.allowedMethods(),
        cart.total(),
        status,
        cart.createdAt(),
        cart.expiresAt(),
        version);
  }

  static PaymentAttempt cardAttempt(CartId cartId) {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(),
        cartId,
        "Cartão de Crédito",
        Money.of("59.80", "BRL"),
        "4242",
        "corr-" + cartId,
        NOW.plus(1, ChronoUnit.SECONDS));
  }

  static PaymentAttempt pixAttempt(CartId cartId, Instant createdAt) {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(),
        cartId,
        "Pix",
        Money.of("59.80", "BRL"),
        null,
        "corr-pix-" + cartId,
        createdAt);
  }
}
