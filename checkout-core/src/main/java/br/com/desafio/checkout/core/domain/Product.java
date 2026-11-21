package br.com.desafio.checkout.core.domain;

import java.util.Objects;

/** Plano do catálogo; também é o snapshot gravado como item do carrinho. */
public record Product(ProductSlug slug, String name, String description, Money price) {

  public Product {
    Objects.requireNonNull(slug, "slug");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(description, "description");
    Objects.requireNonNull(price, "price");
  }
}
