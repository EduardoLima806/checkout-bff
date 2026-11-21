package br.com.desafio.checkout.bff;

import br.com.desafio.checkout.bff.observability.CheckoutMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Métricas para os testes de fatia web ({@code @WebMvcTest}), que não sobem o Actuator: o {@code
 * CheckoutMetricsAdvice} entra na fatia e precisa do {@link CheckoutMetrics}.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(CheckoutMetrics.class)
public class MetricsTestConfiguration {

  @Bean
  MeterRegistry meterRegistry() {
    return new SimpleMeterRegistry();
  }
}
