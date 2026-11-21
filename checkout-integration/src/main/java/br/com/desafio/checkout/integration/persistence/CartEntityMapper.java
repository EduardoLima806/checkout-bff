package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.math.BigDecimal;
import java.util.Currency;

/** Converte {@link Cart} ↔ {@link CartEntity}. As entidades nunca saem deste pacote. */
final class CartEntityMapper {

  private CartEntityMapper() {}

  /**
   * Entidade nova (ainda não persistida). A versão fica {@code null}: quem a atribui é o Hibernate
   * no INSERT.
   */
  static CartEntity toNewEntity(Cart cart) {
    return new CartEntity(
        cart.id().value(),
        cart.status(),
        cart.total().amount(),
        cart.total().currencyCode(),
        cart.createdAt(),
        cart.expiresAt(),
        cart.items().stream().map(CartEntityMapper::toItem).toList(),
        cart.allowedMethods());
  }

  static Cart toDomain(CartEntity entity) {
    return Cart.restore(
        new CartId(entity.id()),
        entity.items().stream().map(CartEntityMapper::toProduct).toList(),
        entity.allowedMethods(),
        money(entity.totalAmount(), entity.currency()),
        entity.status(),
        entity.createdAt(),
        entity.expiresAt(),
        entity.version() == null ? 0L : entity.version());
  }

  private static CartItemEmbeddable toItem(Product product) {
    return new CartItemEmbeddable(
        product.slug().value(),
        product.name(),
        product.description(),
        product.price().amount(),
        product.price().currencyCode());
  }

  private static Product toProduct(CartItemEmbeddable item) {
    return new Product(
        new ProductSlug(item.slug()),
        item.name(),
        item.description(),
        money(item.unitPrice(), item.currency()));
  }

  static Money money(BigDecimal amount, String currencyCode) {
    return new Money(amount, Currency.getInstance(currencyCode.strip()));
  }
}
