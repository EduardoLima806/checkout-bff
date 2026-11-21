package br.com.desafio.checkout.bff.precheckout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.precheckout.CartResponse.PaymentMethodResponse;
import br.com.desafio.checkout.bff.precheckout.CartResponse.ProductResponse;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreCheckoutMapperTest {

  static final CartId CART_ID = CartId.of("3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f");

  static final Product PREMIUM =
      new Product(
          new ProductSlug("premium"),
          "Plano Premium",
          "Assinatura mensal com catálogo completo",
          Money.of("39.90", "BRL"));

  static final Product BASICO =
      new Product(new ProductSlug("basico"), "Básico", "Plano Básico", Money.of("19.90", "BRL"));

  static final List<String> METHODS = List.of("Cartão de Crédito", "Cartão de Débito", "Pix");

  static Cart cart(Product... products) {
    return Cart.create(
        CART_ID,
        List.of(products),
        METHODS,
        Instant.parse("2026-11-20T12:00:00Z"),
        Duration.ofMinutes(30));
  }

  @Test
  void slugsKeepTheRequestOrder() {
    PreCheckoutRequest request =
        new PreCheckoutRequest(
            List.of(
                new PreCheckoutRequest.ProductItem("premium"),
                new PreCheckoutRequest.ProductItem("basico")));

    assertThat(PreCheckoutMapper.toSlugs(request))
        .containsExactly(new ProductSlug("premium"), new ProductSlug("basico"));
  }

  @Test
  void cartBecomesTheChallengeResponse() {
    CartResponse response = PreCheckoutMapper.toResponse(cart(PREMIUM, BASICO));

    assertThat(response)
        .isEqualTo(
            new CartResponse(
                CART_ID.value(),
                List.of(
                    new ProductResponse(
                        "premium",
                        "Plano Premium",
                        "Assinatura mensal com catálogo completo",
                        new BigDecimal("39.90"),
                        "BRL"),
                    new ProductResponse(
                        "basico", "Básico", "Plano Básico", new BigDecimal("19.90"), "BRL")),
                List.of(
                    new PaymentMethodResponse("Cartão de Crédito"),
                    new PaymentMethodResponse("Cartão de Débito"),
                    new PaymentMethodResponse("Pix"))));
  }

  @Test
  void priceKeepsTwoDecimalPlaces() {
    CartResponse response = PreCheckoutMapper.toResponse(cart(PREMIUM));

    assertThat(response.products().getFirst().price()).hasToString("39.90");
  }
}
