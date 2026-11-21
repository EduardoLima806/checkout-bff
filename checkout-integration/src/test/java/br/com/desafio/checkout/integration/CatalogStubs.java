package br.com.desafio.checkout.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.matching.UrlPattern;

/** Respostas do upstream no mesmo formato do {@code external-mocks}. */
public final class CatalogStubs {

  public static final UrlPattern PRODUCTS = urlEqualTo("/products");
  public static final UrlPattern PAYMENT_METHODS = urlEqualTo("/payment-methods");

  public static final String PRODUCTS_JSON =
      """
      [
        {"slug":"basico","name":"Básico","description":"Plano Básico","price":19.90,"currency":"BRL"},
        {"slug":"premium","name":"Premium","description":"Plano Premium","price":39.90,"currency":"BRL"},
        {"slug":"familia","name":"Família","description":"Plano Família","price":59.90,"currency":"BRL"}
      ]
      """;

  public static final String PAYMENT_METHODS_JSON =
      """
      [{"name":"Cartão de Crédito"},{"name":"Cartão de Débito"},{"name":"Pix"}]
      """;

  private CatalogStubs() {}

  public static MappingBuilder productsOk() {
    return get(PRODUCTS).willReturn(okJson(PRODUCTS_JSON));
  }

  public static MappingBuilder paymentMethodsOk() {
    return get(PAYMENT_METHODS).willReturn(okJson(PAYMENT_METHODS_JSON));
  }
}
