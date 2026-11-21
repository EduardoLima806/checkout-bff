package br.com.desafio.checkout.bff.config;

import br.com.desafio.checkout.core.application.CheckoutStatusService;
import br.com.desafio.checkout.core.application.ExpireStuckPaymentService;
import br.com.desafio.checkout.core.application.PreCheckoutService;
import br.com.desafio.checkout.core.application.ProcessPaymentService;
import br.com.desafio.checkout.core.application.StartCheckoutService;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registra os casos de uso do core (POJOs sem Spring) como beans, expostos pelas portas de entrada.
 * As portas de saída chegam por injeção, implementadas pelo {@code checkout-integration} em
 * runtime.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CheckoutProperties.class)
public class UseCaseConfiguration {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  PreCheckoutUseCase preCheckoutUseCase(
      ProductCatalog productCatalog,
      PaymentMethodCatalog paymentMethodCatalog,
      CartRepository cartRepository,
      Clock clock,
      CheckoutProperties properties) {
    return new PreCheckoutService(
        productCatalog, paymentMethodCatalog, cartRepository, clock, properties.cart().ttl());
  }

  @Bean
  StartCheckoutUseCase startCheckoutUseCase(
      CartRepository cartRepository,
      PaymentAttemptRepository attemptRepository,
      PaymentEventPublisher eventPublisher,
      Clock clock) {
    return new StartCheckoutService(cartRepository, attemptRepository, eventPublisher, clock);
  }

  @Bean
  ProcessPaymentUseCase processPaymentUseCase(
      PaymentAttemptRepository attemptRepository,
      CartRepository cartRepository,
      PaymentGateway paymentGateway) {
    return new ProcessPaymentService(attemptRepository, cartRepository, paymentGateway);
  }

  @Bean
  ExpireStuckPaymentUseCase expireStuckPaymentUseCase(
      PaymentAttemptRepository attemptRepository, CartRepository cartRepository, Clock clock) {
    return new ExpireStuckPaymentService(attemptRepository, cartRepository, clock);
  }

  @Bean
  CheckoutStatusQuery checkoutStatusQuery(
      CartRepository cartRepository, PaymentAttemptRepository attemptRepository) {
    return new CheckoutStatusService(cartRepository, attemptRepository);
  }
}
