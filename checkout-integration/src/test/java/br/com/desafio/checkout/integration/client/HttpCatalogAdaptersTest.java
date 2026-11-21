package br.com.desafio.checkout.integration.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.integration.client.dto.PaymentMethodResponse;
import br.com.desafio.checkout.integration.client.dto.ProductResponse;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class HttpCatalogAdaptersTest {

  private final ProductsHttpClient productsClient = mock(ProductsHttpClient.class);
  private final PaymentMethodsHttpClient paymentMethodsClient =
      mock(PaymentMethodsHttpClient.class);

  private final HttpProductCatalog productCatalog =
      new HttpProductCatalog(productsClient, upstream("products"));
  private final HttpPaymentMethodCatalog paymentMethodCatalog =
      new HttpPaymentMethodCatalog(paymentMethodsClient, upstream("paymentMethods"));

  private static ResilientUpstream upstream(String name) {
    return new ResilientUpstream(name, CircuitBreaker.ofDefaults(name), new UpstreamRetrier());
  }

  @Test
  void productCatalogMapsTheUpstreamResponse() {
    when(productsClient.listProducts())
        .thenReturn(
            List.of(
                new ProductResponse(
                    "familia", "Família", "Plano Família", new BigDecimal("59.90"), "BRL")));

    assertThat(productCatalog.findAll())
        .containsExactly(
            new Product(
                new ProductSlug("familia"), "Família", "Plano Família", Money.of("59.90", "BRL")));
  }

  @Test
  void productCatalogTranslatesUpstreamFailures() {
    when(productsClient.listProducts()).thenThrow(new ResourceAccessException("timeout"));

    assertThatThrownBy(productCatalog::findAll)
        .isInstanceOf(ExternalServiceUnavailableException.class);
  }

  @Test
  void paymentMethodCatalogMapsTheUpstreamResponse() {
    when(paymentMethodsClient.listPaymentMethods())
        .thenReturn(List.of(new PaymentMethodResponse("Pix")));

    assertThat(paymentMethodCatalog.findAvailable()).containsExactly(new PaymentMethod("Pix"));
  }

  @Test
  void paymentMethodCatalogTranslatesInvalidResponses() {
    when(paymentMethodsClient.listPaymentMethods()).thenReturn(null);

    assertThatThrownBy(paymentMethodCatalog::findAvailable)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(InvalidUpstreamResponseException.class);
  }
}
