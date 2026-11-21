package br.com.desafio.checkout.integration.observability;

import br.com.desafio.checkout.integration.config.CatalogClientsConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.health.contributor.CompositeHealthContributor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Observabilidade dos adapters (techspec → Monitoring and Observability). O core não conhece
 * Micrometer nem Actuator: métricas e health ficam aqui, nos adapters.
 *
 * <ul>
 *   <li>{@link PaymentMetrics}: pedidos, resultados e duração do pagamento;
 *   <li>{@link OutboxPendingMetrics}: gauge {@code checkout_outbox_pending};
 *   <li>{@code resilience4j_circuitbreaker_*}: estado e chamadas de cada circuit breaker;
 *   <li>health {@code upstreams} ({@code products}, {@code paymentMethods}): {@code DOWN} com o
 *       circuit breaker aberto;
 *   <li>propagação do contexto de tracing para o executor assíncrono, onde o Spring Modulith
 *       externaliza o outbox: o trace do {@code POST /checkout} continua no RabbitMQ e no listener.
 * </ul>
 *
 * <p>Os {@link MeterBinder} são registrados pelo Actuator no {@code MeterRegistry} da aplicação.
 */
@Configuration(proxyBeanMethods = false)
public class ObservabilityConfiguration {

  /**
   * Sem {@code MeterRegistry} na aplicação (ex.: um teste sem Actuator), as métricas vão para um
   * registry composto vazio, que descarta as medições.
   */
  @Bean
  PaymentMetrics paymentMetrics(ObjectProvider<MeterRegistry> registry) {
    return new PaymentMetrics(registry.getIfAvailable(CompositeMeterRegistry::new));
  }

  /**
   * Aplicado pelo Boot ao executor da aplicação ({@code @Async}), que o Spring Modulith usa para
   * externalizar o evento depois do commit. Sem ele, a publicação no RabbitMQ começaria um trace
   * novo, desligado da requisição HTTP.
   */
  @Bean
  @ConditionalOnMissingBean(TaskDecorator.class)
  ContextPropagatingTaskDecorator contextPropagatingTaskDecorator() {
    return new ContextPropagatingTaskDecorator();
  }

  @Bean
  OutboxPendingMetrics outboxPendingMetrics(DataSource dataSource) {
    return new OutboxPendingMetrics(new JdbcTemplate(dataSource));
  }

  @Bean
  MeterBinder circuitBreakerMetrics(CircuitBreakerRegistry registry) {
    return TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry);
  }

  /** Componente {@code upstreams} do {@code /actuator/health}. */
  @Bean
  CompositeHealthContributor upstreamsHealthContributor(CircuitBreakerRegistry registry) {
    return CompositeHealthContributor.fromMap(
        Map.of(
            CatalogClientsConfiguration.PRODUCTS,
            new UpstreamHealthIndicator(
                registry.circuitBreaker(CatalogClientsConfiguration.PRODUCTS)),
            CatalogClientsConfiguration.PAYMENT_METHODS,
            new UpstreamHealthIndicator(
                registry.circuitBreaker(CatalogClientsConfiguration.PAYMENT_METHODS))));
  }
}
