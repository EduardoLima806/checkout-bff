package br.com.desafio.checkout.integration.config;

import static br.com.desafio.checkout.integration.CatalogStubs.PRODUCTS;
import static br.com.desafio.checkout.integration.CatalogStubs.productsOk;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.port.out.ProductCatalog;
import br.com.desafio.checkout.integration.CatalogIntegrationTestApplication;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** Redis parado no meio da execução: o catálogo continua respondendo, direto do upstream. */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@DirtiesContext
@SpringBootTest(
    classes = CatalogIntegrationTestApplication.class,
    properties = {"spring.data.redis.timeout=500ms", "spring.data.redis.connect-timeout=500ms"})
class CatalogCacheRedisDownIT {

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

  @Test
  void keepsWorkingWithoutCacheAndLogsAWarningWhenRedisStops(CapturedOutput output) {
    UPSTREAM.stubFor(productsOk());
    assertThat(productCatalog.findAll()).hasSize(3);
    assertThat(productCatalog.findAll()).hasSize(3);
    UPSTREAM.verify(1, getRequestedFor(PRODUCTS));

    REDIS.stop();

    long start = System.nanoTime();
    assertThat(productCatalog.findAll()).hasSize(3);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    UPSTREAM.verify(2, getRequestedFor(PRODUCTS));
    assertThat(output.getOut())
        .contains("WARN")
        // Com @Cacheable(sync = true), falha na leitura dispensa a escrita: o método é chamado
        // direto.
        .contains("Falha na leitura do cache 'products' (chave 'all'); seguindo sem cache");
  }
}
