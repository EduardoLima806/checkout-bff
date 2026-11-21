package br.com.desafio.checkout.core;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/** Dados de teste compartilhados. */
public final class Fixtures {

  public static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
  public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  public static final Duration TTL = Duration.ofMinutes(30);

  public static final String CREDIT = "Cartão de Crédito";
  public static final String DEBIT = "Cartão de Débito";
  public static final String PIX = "Pix";
  public static final List<String> ALL_METHODS = List.of(CREDIT, DEBIT, PIX);

  public static final Product BASICO = product("basico", "Básico", "19.90");
  public static final Product PREMIUM = product("premium", "Premium", "39.90");
  public static final Product FAMILIA = product("familia", "Família", "59.90");

  private Fixtures() {}

  public static Product product(String slug, String name, String price) {
    return new Product(new ProductSlug(slug), name, "Plano " + name, Money.of(price, "BRL"));
  }

  public static Cart openCart() {
    return Cart.create(CartId.newId(), List.of(PREMIUM), ALL_METHODS, NOW, TTL);
  }

  public static Cart cart(CartStatus status, Instant expiresAt) {
    return Cart.restore(
        CartId.newId(),
        List.of(PREMIUM),
        ALL_METHODS,
        PREMIUM.price(),
        status,
        NOW.minus(TTL),
        expiresAt,
        3L);
  }
}
