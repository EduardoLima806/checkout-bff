package br.com.desafio.checkout.integration.config;

import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import br.com.desafio.checkout.integration.cache.CachingPaymentMethodCatalog;
import br.com.desafio.checkout.integration.cache.CachingProductCatalog;
import br.com.desafio.checkout.integration.client.ClientsProperties;
import br.com.desafio.checkout.integration.client.HttpPaymentMethodCatalog;
import br.com.desafio.checkout.integration.client.HttpProductCatalog;
import br.com.desafio.checkout.integration.client.PaymentMethodsHttpClient;
import br.com.desafio.checkout.integration.client.ProductsHttpClient;
import br.com.desafio.checkout.integration.client.ResilientUpstream;
import br.com.desafio.checkout.integration.client.UpstreamRetrier;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.http.HttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Clientes HTTP dos serviços de produtos e meios de pagamento e os adapters das portas {@link
 * ProductCatalog} e {@link PaymentMethodCatalog}. Cada porta é exposta como um único bean: o
 * decorator de cache envolvendo o adapter HTTP resiliente.
 */
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
@EnableConfigurationProperties(ClientsProperties.class)
public class CatalogClientsConfiguration {

  public static final String PRODUCTS = "products";
  public static final String PAYMENT_METHODS = "paymentMethods";

  private static final Logger log = LoggerFactory.getLogger(CatalogClientsConfiguration.class);

  @Bean
  @ConditionalOnMissingBean
  CircuitBreakerRegistry circuitBreakerRegistry(ClientsProperties properties) {
    ClientsProperties.CircuitBreaker settings = properties.circuitBreaker();
    return CircuitBreakerRegistry.of(
        CircuitBreakerConfig.custom()
            .failureRateThreshold(settings.failureRateThreshold())
            .slidingWindowSize(settings.slidingWindowSize())
            .minimumNumberOfCalls(settings.minimumNumberOfCalls())
            .waitDurationInOpenState(settings.waitDurationInOpenState())
            .permittedNumberOfCallsInHalfOpenState(settings.permittedCallsInHalfOpenState())
            .build());
  }

  @Bean
  UpstreamRetrier upstreamRetrier() {
    return new UpstreamRetrier();
  }

  @Bean
  ProductsHttpClient productsHttpClient(
      RestClient.Builder restClientBuilder, ClientsProperties properties) {
    return httpServiceClient(restClientBuilder, properties.products(), ProductsHttpClient.class);
  }

  @Bean
  PaymentMethodsHttpClient paymentMethodsHttpClient(
      RestClient.Builder restClientBuilder, ClientsProperties properties) {
    return httpServiceClient(
        restClientBuilder, properties.paymentMethods(), PaymentMethodsHttpClient.class);
  }

  @Bean
  ProductCatalog productCatalog(
      ProductsHttpClient client, CircuitBreakerRegistry registry, UpstreamRetrier retrier) {
    var upstream = new ResilientUpstream(PRODUCTS, circuitBreaker(registry, PRODUCTS), retrier);
    return new CachingProductCatalog(new HttpProductCatalog(client, upstream));
  }

  @Bean
  PaymentMethodCatalog paymentMethodCatalog(
      PaymentMethodsHttpClient client, CircuitBreakerRegistry registry, UpstreamRetrier retrier) {
    var upstream =
        new ResilientUpstream(PAYMENT_METHODS, circuitBreaker(registry, PAYMENT_METHODS), retrier);
    return new CachingPaymentMethodCatalog(new HttpPaymentMethodCatalog(client, upstream));
  }

  private static <T> T httpServiceClient(
      RestClient.Builder builder, ClientsProperties.Endpoint endpoint, Class<T> type) {
    var requestFactory =
        ClientHttpRequestFactoryBuilder.jdk()
            .withHttpClientCustomizer(client -> client.version(HttpClient.Version.HTTP_1_1))
            .build(
                HttpClientSettings.defaults()
                    .withTimeouts(endpoint.connectTimeout(), endpoint.readTimeout()));
    RestClient restClient =
        builder
            .clone()
            .baseUrl(endpoint.baseUrl().toString())
            .requestFactory(requestFactory)
            .build();
    return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
        .build()
        .createClient(type);
  }

  private static CircuitBreaker circuitBreaker(CircuitBreakerRegistry registry, String name) {
    CircuitBreaker circuitBreaker = registry.circuitBreaker(name);
    circuitBreaker
        .getEventPublisher()
        .onStateTransition(event -> {
          if (event.getStateTransition().getToState() == CircuitBreaker.State.OPEN) {
            log.warn("Circuit breaker do serviço '{}' abriu", name);
          } else {
            log.info("Circuit breaker do serviço '{}': {}", name, event.getStateTransition());
          }
        });
    return circuitBreaker;
  }
}
