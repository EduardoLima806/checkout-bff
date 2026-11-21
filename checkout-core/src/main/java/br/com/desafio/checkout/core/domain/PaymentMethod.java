package br.com.desafio.checkout.core.domain;

import java.util.Objects;

/** Meio de pagamento devolvido pelo serviço de meios de pagamento. */
public record PaymentMethod(String name) {

  public PaymentMethod {
    Objects.requireNonNull(name, "name");
    if (name.isBlank()) {
      throw new IllegalArgumentException("nome do meio de pagamento não pode ser vazio");
    }
  }
}
