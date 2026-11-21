package br.com.desafio.checkout.bff.precheckout;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.util.List;

/** Conversão entre os DTOs do pré-checkout e o core. Não contém regra de negócio. */
final class PreCheckoutMapper {

  private PreCheckoutMapper() {}

  /** Slugs na ordem enviada; o request já foi validado pelo Bean Validation. */
  static List<ProductSlug> toSlugs(PreCheckoutRequest request) {
    return request.products().stream().map(item -> new ProductSlug(item.slug())).toList();
  }

  static CartResponse toResponse(Cart cart) {
    return new CartResponse(
        cart.id().value(),
        cart.items().stream().map(PreCheckoutMapper::toProduct).toList(),
        cart.allowedMethods().stream().map(CartResponse.PaymentMethodResponse::new).toList());
  }

  private static CartResponse.ProductResponse toProduct(Product product) {
    return new CartResponse.ProductResponse(
        product.slug().value(),
        product.name(),
        product.description(),
        product.price().amount(),
        product.price().currencyCode());
  }
}
