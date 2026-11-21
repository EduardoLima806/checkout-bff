package br.com.desafio.checkout.integration.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Linha de {@code cart_item}: snapshot de um produto no carrinho. */
@Embeddable
class CartItemEmbeddable {

  @Column(name = "slug", nullable = false, length = 64)
  private String slug;

  @Column(name = "name", nullable = false, length = 128)
  private String name;

  @Column(name = "description", nullable = false, columnDefinition = "text")
  private String description;

  @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
  private BigDecimal unitPrice;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "currency", nullable = false, length = 3)
  private String currency;

  protected CartItemEmbeddable() {}

  CartItemEmbeddable(
      String slug, String name, String description, BigDecimal unitPrice, String currency) {
    this.slug = slug;
    this.name = name;
    this.description = description;
    this.unitPrice = unitPrice;
    this.currency = currency;
  }

  String slug() {
    return slug;
  }

  String name() {
    return name;
  }

  String description() {
    return description;
  }

  BigDecimal unitPrice() {
    return unitPrice;
  }

  String currency() {
    return currency;
  }
}
