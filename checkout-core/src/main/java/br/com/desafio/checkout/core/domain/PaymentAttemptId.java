package br.com.desafio.checkout.core.domain;

import java.util.Objects;
import java.util.UUID;

/** Identificador de uma tentativa de pagamento. */
public record PaymentAttemptId(UUID value) {

  public PaymentAttemptId {
    Objects.requireNonNull(value, "value");
  }

  public static PaymentAttemptId newId() {
    return new PaymentAttemptId(UUID.randomUUID());
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
