package br.com.desafio.checkout.integration.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.integration.client.dto.PaymentMethodResponse;
import br.com.desafio.checkout.integration.client.dto.ProductResponse;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class UpstreamCatalogMapperTest {

  private static ProductResponse premium() {
    return new ProductResponse(
        "premium", "Premium", "Plano Premium", new BigDecimal("39.90"), "BRL");
  }

  @Test
  void mapsProductsKeepingOrderAndMoneyScale() {
    var basico =
        new ProductResponse("basico", "Básico", "Plano Básico", new BigDecimal("19.9"), "BRL");

    List<Product> products = UpstreamCatalogMapper.toProducts(List.of(basico, premium()));

    assertThat(products)
        .containsExactly(
            new Product(
                new ProductSlug("basico"), "Básico", "Plano Básico", Money.of("19.90", "BRL")),
            new Product(
                new ProductSlug("premium"), "Premium", "Plano Premium", Money.of("39.90", "BRL")));
  }

  @Test
  void mapsPaymentMethods() {
    List<PaymentMethod> methods =
        UpstreamCatalogMapper.toPaymentMethods(
            List.of(
                new PaymentMethodResponse("Cartão de Crédito"), new PaymentMethodResponse("Pix")));

    assertThat(methods)
        .containsExactly(new PaymentMethod("Cartão de Crédito"), new PaymentMethod("Pix"));
  }

  @Test
  void mapsEmptyLists() {
    assertThat(UpstreamCatalogMapper.toProducts(List.of())).isEmpty();
    assertThat(UpstreamCatalogMapper.toPaymentMethods(List.of())).isEmpty();
  }

  @Test
  void rejectsNullBodies() {
    assertThatThrownBy(() -> UpstreamCatalogMapper.toProducts(null))
        .isInstanceOf(InvalidUpstreamResponseException.class);
    assertThatThrownBy(() -> UpstreamCatalogMapper.toPaymentMethods(null))
        .isInstanceOf(InvalidUpstreamResponseException.class);
  }

  static List<ProductResponse> invalidProducts() {
    var price = new BigDecimal("39.90");
    return Arrays.asList(
        null,
        new ProductResponse(null, "Premium", "d", price, "BRL"),
        new ProductResponse("premium", null, "d", price, "BRL"),
        new ProductResponse("premium", "Premium", null, price, "BRL"),
        new ProductResponse("premium", "Premium", "d", null, "BRL"),
        new ProductResponse("premium", "Premium", "d", price, null),
        new ProductResponse(" ", "Premium", "d", price, "BRL"),
        new ProductResponse("premium", "Premium", "d", price, "XYZ"),
        new ProductResponse("premium", "Premium", "d", new BigDecimal("39.901"), "BRL"),
        new ProductResponse("premium", "Premium", "d", new BigDecimal("-1"), "BRL"));
  }

  @ParameterizedTest
  @MethodSource("invalidProducts")
  void rejectsProductsOutsideTheContract(ProductResponse response) {
    assertThatThrownBy(() -> UpstreamCatalogMapper.toProduct(response))
        .isInstanceOf(InvalidUpstreamResponseException.class);
  }

  @Test
  void rejectsPaymentMethodsOutsideTheContract() {
    assertThatThrownBy(() -> UpstreamCatalogMapper.toPaymentMethod(null))
        .isInstanceOf(InvalidUpstreamResponseException.class);
    assertThatThrownBy(() -> UpstreamCatalogMapper.toPaymentMethod(new PaymentMethodResponse(null)))
        .isInstanceOf(InvalidUpstreamResponseException.class);
    assertThatThrownBy(() -> UpstreamCatalogMapper.toPaymentMethod(new PaymentMethodResponse("  ")))
        .isInstanceOf(InvalidUpstreamResponseException.class)
        .hasCauseInstanceOf(IllegalArgumentException.class);
  }
}
