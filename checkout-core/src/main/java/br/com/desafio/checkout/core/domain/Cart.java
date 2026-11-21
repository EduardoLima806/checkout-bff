package br.com.desafio.checkout.core.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Carrinho criado no pré-checkout.
 *
 * <p>Transições: {@code OPEN → PROCESSING} ao iniciar o checkout, {@code PROCESSING → PAID} na
 * aprovação e {@code PROCESSING → OPEN} na recusa (permite nova tentativa). Qualquer outra
 * transição lança {@link IllegalStateException}.
 */
public final class Cart {

  private final CartId id;
  private final List<Product> items;
  private final List<String> allowedMethods;
  private final Money total;
  private final Instant createdAt;
  private final Instant expiresAt;
  private final long version;
  private CartStatus status;

  private Cart(
      CartId id,
      List<Product> items,
      List<String> allowedMethods,
      Money total,
      CartStatus status,
      Instant createdAt,
      Instant expiresAt,
      long version) {
    this.id = Objects.requireNonNull(id, "id");
    this.items = List.copyOf(Objects.requireNonNull(items, "items"));
    this.allowedMethods = List.copyOf(Objects.requireNonNull(allowedMethods, "allowedMethods"));
    this.total = Objects.requireNonNull(total, "total");
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    this.version = version;
    if (this.items.isEmpty()) {
      throw new IllegalArgumentException("carrinho precisa de ao menos um item");
    }
    if (!expiresAt.isAfter(createdAt)) {
      throw new IllegalArgumentException("expiresAt deve ser posterior a createdAt");
    }
  }

  /** Cria um carrinho novo ({@code OPEN}), com total calculado e expiração em {@code now + ttl}. */
  public static Cart create(
      CartId id, List<Product> items, List<String> allowedMethods, Instant now, Duration ttl) {
    Objects.requireNonNull(items, "items");
    Objects.requireNonNull(ttl, "ttl");
    if (items.isEmpty()) {
      throw new IllegalArgumentException("carrinho precisa de ao menos um item");
    }
    Money total =
        items.stream()
            .map(Product::price)
            .reduce(Money.zero(items.getFirst().price().currency()), Money::plus);
    return new Cart(id, items, allowedMethods, total, CartStatus.OPEN, now, now.plus(ttl), 0L);
  }

  /** Reconstrói um carrinho persistido (uso dos adapters de persistência). */
  public static Cart restore(
      CartId id,
      List<Product> items,
      List<String> allowedMethods,
      Money total,
      CartStatus status,
      Instant createdAt,
      Instant expiresAt,
      long version) {
    return new Cart(id, items, allowedMethods, total, status, createdAt, expiresAt, version);
  }

  public boolean isExpired(Instant now) {
    return !now.isBefore(expiresAt);
  }

  public boolean allows(String methodName) {
    return allowedMethods.contains(methodName);
  }

  /**
   * Garante que um novo checkout pode começar: o estado tem precedência sobre a expiração (um
   * carrinho pago continua pago mesmo depois de expirar).
   */
  public void ensureCheckoutCanStart(Instant now) {
    switch (status) {
      case PAID -> throw new CheckoutException(BusinessError.CART_ALREADY_PAID, id);
      case PROCESSING -> throw new CheckoutException(BusinessError.PAYMENT_IN_PROGRESS, id);
      case OPEN -> {
        if (isExpired(now)) {
          throw new CheckoutException(BusinessError.CART_EXPIRED, id);
        }
      }
    }
  }

  /** {@code OPEN → PROCESSING}. */
  public void startProcessing() {
    transition(CartStatus.OPEN, CartStatus.PROCESSING);
  }

  /** {@code PROCESSING → PAID}. */
  public void markPaid() {
    transition(CartStatus.PROCESSING, CartStatus.PAID);
  }

  /** {@code PROCESSING → OPEN}, após uma recusa. */
  public void reopen() {
    transition(CartStatus.PROCESSING, CartStatus.OPEN);
  }

  private void transition(CartStatus from, CartStatus to) {
    if (status != from) {
      throw new IllegalStateException(
          "transição inválida do carrinho " + id + ": " + status + " → " + to);
    }
    status = to;
  }

  public CartId id() {
    return id;
  }

  public List<Product> items() {
    return items;
  }

  public List<String> allowedMethods() {
    return allowedMethods;
  }

  public Money total() {
    return total;
  }

  public CartStatus status() {
    return status;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant expiresAt() {
    return expiresAt;
  }

  public long version() {
    return version;
  }
}
