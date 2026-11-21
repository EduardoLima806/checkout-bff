package br.com.desafio.checkout.integration.gateway;

import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import br.com.desafio.checkout.integration.observability.ObservedPaymentGateway;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import java.time.Clock;
import java.util.random.RandomGenerator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Adapter de {@link PaymentGateway}: a cobrança simulada, envolvida pelo {@link
 * ObservedPaymentGateway} (log da transição e métricas de resultado). O {@link Clock} vem da
 * aplicação, a mesma fonte de tempo dos casos de uso.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SimulatedGatewayProperties.class)
public class GatewayConfiguration {

  @Bean
  @ConditionalOnMissingBean(PaymentGateway.class)
  PaymentGateway paymentGateway(
      Clock clock,
      SimulatedGatewayProperties properties,
      PaymentAttemptRepository attempts,
      PaymentMetrics metrics) {
    SimulatedPaymentGateway simulated =
        new SimulatedPaymentGateway(
            clock,
            new PixCodeGenerator(),
            properties,
            RandomGenerator.getDefault(),
            duration -> Thread.sleep(duration));
    return new ObservedPaymentGateway(simulated, attempts, metrics);
  }
}
