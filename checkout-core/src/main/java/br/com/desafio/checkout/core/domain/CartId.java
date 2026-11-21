package br.com.desafio.checkout.core.domain;

import java.util.Objects;
import java.util.UUID;

/** Identificador do carrinho. */
public record CartId(UUID value) {

  public CartId {
    Objects.requireNonNull(value, "value");
  }

  public static CartId newId() {
    return new CartId(UUID.randomUUID());
  }

  public static CartId of(String value) {
    return new CartId(UUID.fromString(value));
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
