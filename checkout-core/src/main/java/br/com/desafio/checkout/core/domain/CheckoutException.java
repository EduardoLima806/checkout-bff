package br.com.desafio.checkout.core.domain;

import java.util.Objects;
import java.util.Optional;

/** Violação de uma regra de negócio do checkout. */
public class CheckoutException extends RuntimeException {

  private final BusinessError error;
  private final transient CartId cartId;

  public CheckoutException(BusinessError error, CartId cartId) {
    super(error.name() + (cartId == null ? "" : " (cartId=" + cartId + ")"));
    this.error = Objects.requireNonNull(error, "error");
    this.cartId = cartId;
  }

  public CheckoutException(BusinessError error) {
    this(error, null);
  }

  public BusinessError error() {
    return error;
  }

  public Optional<CartId> cartId() {
    return Optional.ofNullable(cartId);
  }
}
