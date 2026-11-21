package br.com.desafio.checkout.integration.config;

import static br.com.desafio.checkout.integration.CatalogStubs.PAYMENT_METHODS;
import static br.com.desafio.checkout.integration.CatalogStubs.PRODUCTS;
import static br.com.desafio.checkout.integration.CatalogStubs.paymentMethodsOk;
import static br.com.desafio.checkout.integration.CatalogStubs.productsOk;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import br.com.desafio.checkout.integration.CatalogIntegrationTestApplication;
import br.com.desafio.checkout.integration.client.InvalidUpstreamResponseException;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Clientes HTTP reais contra um upstream WireMock, com Redis real. Timeouts e retry usam os padrões
 * de produção (conexão 500 ms, leitura 1,5 s, 1 retry após 100 ms); só o circuit breaker é reduzido
 * para abrir em 3 chamadas.
 */
@Testcontainers
@SpringBootTest(
    classes = CatalogIntegrationTestApplication.class,
    properties = {
      "clients.circuit-breaker.sliding-window-size=3",
      "clients.circuit-breaker.minimum-number-of-calls=3",
      "clients.circuit-breaker.wait-duration-in-open-state=1m",
      "spring.data.redis.timeout=500ms"
    })
class CatalogClientsIT {

  @Container
  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:8-alpine")).withExposedPorts(6379);

  @RegisterExtension
  static final WireMockExtension UPSTREAM =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void upstreamUrls(DynamicPropertyRegistry registry) {
    registry.add("clients.products.base-url", UPSTREAM::baseUrl);
    registry.add("clients.payment-methods.base-url", UPSTREAM::baseUrl);
  }

  @Autowired ProductCatalog productCatalog;
  @Autowired PaymentMethodCatalog paymentMethodCatalog;
  @Autowired CircuitBreakerRegistry circuitBreakers;
  @Autowired CacheManager cacheManager;
  @Autowired StringRedisTemplate redis;

  @BeforeEach
  void reset() {
    UPSTREAM.resetAll();
    circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).invalidate());
  }

  @Test
  void fetchesAndMapsTheProductCatalog() {
    UPSTREAM.stubFor(productsOk());

    assertThat(productCatalog.findAll())
        .containsExactly(
            new Product(
                new ProductSlug("basico"), "Básico", "Plano Básico", Money.of("19.90", "BRL")),
            new Product(
                new ProductSlug("premium"), "Premium", "Plano Premium", Money.of("39.90", "BRL")),
            new Product(
                new ProductSlug("familia"), "Família", "Plano Família", Money.of("59.90", "BRL")));
  }

  @Test
  void fetchesAndMapsThePaymentMethods() {
    UPSTREAM.stubFor(paymentMethodsOk());

    assertThat(paymentMethodCatalog.findAvailable())
        .containsExactly(
            new PaymentMethod("Cartão de Crédito"),
            new PaymentMethod("Cartão de Débito"),
            new PaymentMethod("Pix"));
  }

  @Test
  void repeatedCallsHitTheUpstreamOnceAndAreStoredInRedis() {
    UPSTREAM.stubFor(productsOk());
    UPSTREAM.stubFor(paymentMethodsOk());

    var first = productCatalog.findAll();
    var second = productCatalog.findAll();
    paymentMethodCatalog.findAvailable();
    paymentMethodCatalog.findAvailable();

    assertThat(second).isEqualTo(first);
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
    UPSTREAM.verify(1, getRequestedFor(PAYMENT_METHODS));
    assertThat(redis.hasKey("products::all")).isTrue();
    assertThat(redis.hasKey("paymentMethods::all")).isTrue();
    assertThat(redis.getExpire("products::all")).isPositive().isLessThanOrEqualTo(600);
  }

  @Test
  void slowUpstreamTimesOutRetriesOnceAndFailsWithinTheBudget() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(okJson("[]").withFixedDelay(2_000)));

    long start = System.nanoTime();
    assertThatThrownBy(productCatalog::findAll)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(ResourceAccessException.class);
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertThat(elapsed).isBetween(Duration.ofMillis(3_000), Duration.ofMillis(4_000));
    UPSTREAM.verify(2, getRequestedFor(PRODUCTS));
  }

  @Test
  void serverErrorsAreRetriedOnce() {
    UPSTREAM.stubFor(get(PAYMENT_METHODS).willReturn(serviceUnavailable()));

    assertThatThrownBy(paymentMethodCatalog::findAvailable)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(HttpServerErrorException.class);

    UPSTREAM.verify(2, getRequestedFor(PAYMENT_METHODS));
  }

  @Test
  void transientServerErrorRecoversOnRetry() {
    UPSTREAM.stubFor(
        get(PRODUCTS)
            .inScenario("flaky")
            .whenScenarioStateIs("Started")
            .willReturn(serverError())
            .willSetStateTo("recovered"));
    UPSTREAM.stubFor(
        get(PRODUCTS)
            .inScenario("flaky")
            .whenScenarioStateIs("recovered")
            .willReturn(okJson(br.com.desafio.checkout.integration.CatalogStubs.PRODUCTS_JSON)));

    assertThat(productCatalog.findAll()).hasSize(3);
    UPSTREAM.verify(2, getRequestedFor(PRODUCTS));
  }

  @Test
  void clientErrorsAreNotRetried() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(status(404)));

    assertThatThrownBy(productCatalog::findAll)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(HttpClientErrorException.class);

    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
  }

  @Test
  void responsesOutsideTheContractAreRejectedAndNotCached() {
    UPSTREAM.stubFor(
        get(PRODUCTS)
            .willReturn(
                okJson(
                    "[{\"slug\":\"x\",\"name\":\"X\",\"description\":\"d\",\"price\":1.00,"
                        + "\"currency\":\"XYZ\"}]")));

    assertThatThrownBy(productCatalog::findAll)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(InvalidUpstreamResponseException.class);

    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
    assertThat(redis.hasKey("products::all")).isFalse();
  }

  @Test
  void circuitBreakerOpensAfterConsecutiveFailuresAndFailsFast() {
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(aResponse().withStatus(500)));
    for (int i = 0; i < 3; i++) {
      assertThatThrownBy(productCatalog::findAll)
          .isInstanceOf(ExternalServiceUnavailableException.class);
    }
    assertThat(circuitBreakers.circuitBreaker("products").getState())
        .isEqualTo(CircuitBreaker.State.OPEN);
    UPSTREAM.resetRequests();

    long start = System.nanoTime();
    assertThatThrownBy(productCatalog::findAll)
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(CallNotPermittedException.class);

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(200));
    UPSTREAM.verify(0, getRequestedFor(PRODUCTS));
    assertThat(circuitBreakers.circuitBreaker("paymentMethods").getState())
        .isEqualTo(CircuitBreaker.State.CLOSED);
  }

  @Test
  void warmCacheKeepsServingWhileTheUpstreamIsDown() {
    UPSTREAM.stubFor(productsOk());
    productCatalog.findAll();
    UPSTREAM.stubFor(get(PRODUCTS).willReturn(serviceUnavailable()));

    assertThat(productCatalog.findAll()).hasSize(3);
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));
  }
}
