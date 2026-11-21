package br.com.desafio.checkout.bff.checkout;

import br.com.desafio.checkout.bff.MetricsTestConfiguration;
import br.com.desafio.checkout.bff.config.CheckoutProperties;
import br.com.desafio.checkout.bff.error.ErrorResponseFactory;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * O que o {@code @WebMvcTest} do checkout precisa além do controller: propriedades {@code
 * checkout.*}, o {@link Clock} (injetado no {@code FutureExpiryValidator}) e a fábrica de erros.
 */
@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(CheckoutProperties.class)
@Import({ErrorResponseFactory.class, MetricsTestConfiguration.class})
class CheckoutWebTestConfiguration {

  @Bean
  Clock clock() {
    return CheckoutFixtures.CLOCK;
  }
}
