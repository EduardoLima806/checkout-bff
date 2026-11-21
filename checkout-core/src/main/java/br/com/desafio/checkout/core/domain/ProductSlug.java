package br.com.desafio.checkout.core.domain;

import java.util.Objects;

/** Slug de um plano (ex.: {@code premium}). */
public record ProductSlug(String value) {

  public ProductSlug {
    Objects.requireNonNull(value, "value");
    if (value.isBlank()) {
      throw new IllegalArgumentException("slug não pode ser vazio");
    }
  }

  @Override
  public String toString() {
    return value;
  }
}
