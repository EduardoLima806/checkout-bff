package br.com.desafio.checkout.mocks;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Serviços externos simulados (produtos e meios de pagamento). Só são registrados quando {@code
 * mocks.enabled=true}; o BFF os consome por HTTP real, como faria com serviços de terceiros.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "mocks", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(MocksProperties.class)
public class MocksAutoConfiguration {

  @Bean
  FailureSimulator mockFailureSimulator(MocksProperties properties) {
    return new FailureSimulator(properties);
  }

  @Bean
  ProductsMockController productsMockController(FailureSimulator mockFailureSimulator) {
    return new ProductsMockController(mockFailureSimulator);
  }

  @Bean
  PaymentMethodsMockController paymentMethodsMockController(FailureSimulator mockFailureSimulator) {
    return new PaymentMethodsMockController(mockFailureSimulator);
  }
}
