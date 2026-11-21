package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Monta o carrinho a partir dos slugs (PRD RF-05 a RF-08). */
public class PreCheckoutService implements PreCheckoutUseCase {

  private final ProductCatalog productCatalog;
  private final PaymentMethodCatalog paymentMethodCatalog;
  private final CartRepository cartRepository;
  private final Clock clock;
  private final Duration cartTtl;

  public PreCheckoutService(
      ProductCatalog productCatalog,
      PaymentMethodCatalog paymentMethodCatalog,
      CartRepository cartRepository,
      Clock clock,
      Duration cartTtl) {
    this.productCatalog = Objects.requireNonNull(productCatalog, "productCatalog");
    this.paymentMethodCatalog =
        Objects.requireNonNull(paymentMethodCatalog, "paymentMethodCatalog");
    this.cartRepository = Objects.requireNonNull(cartRepository, "cartRepository");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.cartTtl = Objects.requireNonNull(cartTtl, "cartTtl");
    if (cartTtl.isNegative() || cartTtl.isZero()) {
      throw new IllegalArgumentException("TTL do carrinho deve ser positivo: " + cartTtl);
    }
  }

  /**
   * Sem {@code @Transactional} de propósito: as consultas aos catálogos podem ser HTTP (com retry)
   * e não devem segurar conexão de banco. A única escrita é um {@code save}, atômico no adapter.
   */
  @Override
  public Cart create(List<ProductSlug> slugs) {
    validate(slugs);

    Map<ProductSlug, Product> catalog =
        productCatalog.findAll().stream()
            .collect(Collectors.toMap(Product::slug, Function.identity(), (a, b) -> a));
    List<Product> items =
        slugs.stream()
            .map(slug -> {
              Product product = catalog.get(slug);
              if (product == null) {
                throw new CheckoutException(BusinessError.PRODUCT_NOT_FOUND);
              }
              return product;
            })
            .toList();

    List<String> methods =
        paymentMethodCatalog.findAvailable().stream().map(PaymentMethod::name).toList();

    Cart cart = Cart.create(CartId.newId(), items, methods, clock.instant(), cartTtl);
    return cartRepository.save(cart);
  }

  private static void validate(List<ProductSlug> slugs) {
    if (slugs == null || slugs.isEmpty() || slugs.contains(null)) {
      throw new CheckoutException(BusinessError.INVALID_REQUEST);
    }
    if (new HashSet<>(slugs).size() != slugs.size()) {
      throw new CheckoutException(BusinessError.INVALID_REQUEST);
    }
  }
}
