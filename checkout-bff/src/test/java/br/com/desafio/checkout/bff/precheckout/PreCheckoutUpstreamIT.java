package br.com.desafio.checkout.bff.precheckout;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.TestcontainersConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.matching.UrlPattern;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Pré-checkout com os serviços externos substituídos por WireMock: indisponibilidade do upstream
 * vira {@code 503 SERVICE_UNAVAILABLE} no contrato de erro, e o cache Redis evita chamadas
 * repetidas (PRD RF-09, RF-36).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PreCheckoutUpstreamIT {

  private static final UrlPattern PRODUCTS = urlEqualTo("/products");
  private static final UrlPattern PAYMENT_METHODS = urlEqualTo("/payment-methods");

  private static final String PRODUCTS_JSON =
      """
      [
        {"slug":"basico","name":"Básico","description":"Plano Básico","price":19.90,"currency":"BRL"},
        {"slug":"premium","name":"Premium","description":"Plano Premium","price":39.90,"currency":"BRL"},
        {"slug":"familia","name":"Família","description":"Plano Família","price":59.90,"currency":"BRL"}
      ]
      """;

  private static final String PAYMENT_METHODS_JSON =
      """
      [{"name":"Cartão de Crédito"},{"name":"Cartão de Débito"},{"name":"Pix"}]
      """;

  @RegisterExtension
  static final WireMockExtension UPSTREAM =
      WireMockExtension.newInstance()
          .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
          .build();

  @DynamicPropertySource
  static void upstreamUrls(DynamicPropertyRegistry registry) {
    // Endereço exato em que o WireMock escuta: as asserções de contagem garantem que a requisição
    // chegou nele, e não em outro processo na mesma porta.
    registry.add("clients.products.base-url", PreCheckoutUpstreamIT::upstreamUrl);
    registry.add("clients.payment-methods.base-url", PreCheckoutUpstreamIT::upstreamUrl);
  }

  private static String upstreamUrl() {
    return "http://127.0.0.1:" + UPSTREAM.getPort();
  }

  @Value("${local.server.port}")
  int port;

  @Autowired DataSource dataSource;
  @Autowired CacheManager cacheManager;
  @Autowired CircuitBreakerRegistry circuitBreakers;

  private PreCheckoutApi api;

  @BeforeEach
  void setUp() {
    api = new PreCheckoutApi(port, dataSource);
    circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).invalidate());
  }

  @Test
  void productsServiceDownIsServiceUnavailableAndCreatesNoCart() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(serviceUnavailable()));
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(okJson(PAYMENT_METHODS_JSON)));
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium");

    assertServiceUnavailable(response);
    assertThat(api.cartCount()).isEqualTo(before);
    UPSTREAM.verify(2, getRequestedFor(PRODUCTS)); // 1 tentativa + 1 retry (5xx)
  }

  @Test
  void paymentMethodsServiceDownIsServiceUnavailableAndCreatesNoCart() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(okJson(PRODUCTS_JSON)));
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(serviceUnavailable()));
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium");

    assertServiceUnavailable(response);
    assertThat(api.cartCount()).isEqualTo(before);
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
    UPSTREAM.verify(2, getRequestedFor(PAYMENT_METHODS));
  }

  @Test
  void slowUpstreamTimesOutAsServiceUnavailableAndCreatesNoCart() {
    // Leitura de 1,5 s (padrão) < 2 s de atraso: timeout na tentativa e no retry
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(okJson(PRODUCTS_JSON).withFixedDelay(2_000)));
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(okJson(PAYMENT_METHODS_JSON)));
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium");

    assertServiceUnavailable(response);
    assertThat(api.cartCount()).isEqualTo(before);
    UPSTREAM.verify(2, getRequestedFor(PRODUCTS));
  }

  @Test
  void secondCallIsServedFromTheCache() {
    stubCatalogsOk();

    PreCheckoutApi.Response first = api.preCheckoutSlugs("premium");
    PreCheckoutApi.Response second = api.preCheckoutSlugs("basico", "familia");

    assertThat(first.status()).as(first.body()).isEqualTo(201);
    assertThat(second.status()).as(second.body()).isEqualTo(201);
    assertThat(second.cartId()).isNotEqualTo(first.cartId());
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
    UPSTREAM.verify(1, getRequestedFor(PAYMENT_METHODS));
  }

  @Test
  void warmCacheKeepsThePreCheckoutWorkingWhileTheUpstreamIsDown() {
    stubCatalogsOk();
    PreCheckoutApi.Response warmUp = api.preCheckoutSlugs("premium");
    assertThat(warmUp.status()).as(warmUp.body()).isEqualTo(201);
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(serviceUnavailable()));
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(serviceUnavailable()));

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium");

    assertThat(response.status()).as(response.body()).isEqualTo(201);
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
    UPSTREAM.verify(1, getRequestedFor(PAYMENT_METHODS));
  }

  private static void stubCatalogsOk() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(okJson(PRODUCTS_JSON)));
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(okJson(PAYMENT_METHODS_JSON)));
  }

  private static void assertServiceUnavailable(PreCheckoutApi.Response response) {
    assertThat(response.status()).as(response.body()).isEqualTo(503);
    assertThat(response.json().get("errorCode").asString()).isEqualTo("SERVICE_UNAVAILABLE");
    assertThat(response.json().get("displayType").asString()).isEqualTo("BLOCK");
    assertThat(response.json().get("frontendError").get("code").asString()).isEqualTo("P-9001");
    ErrorResponseSchema.assertValid(response.body());
    ErrorResponseSchema.assertNoInternalDetails(response.body());
  }
}
