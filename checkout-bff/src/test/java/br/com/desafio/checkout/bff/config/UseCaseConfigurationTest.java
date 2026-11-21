package br.com.desafio.checkout.bff.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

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
import java.time.Duration;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class UseCaseConfigurationTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(UseCaseConfiguration.class)
          .withBean(ProductCatalog.class, () -> mock(ProductCatalog.class))
          .withBean(PaymentMethodCatalog.class, () -> mock(PaymentMethodCatalog.class))
          .withBean(CartRepository.class, () -> mock(CartRepository.class))
          .withBean(PaymentAttemptRepository.class, () -> mock(PaymentAttemptRepository.class));

  private final ApplicationContextRunner withAllPorts =
      runner
          .withBean(PaymentEventPublisher.class, () -> mock(PaymentEventPublisher.class))
          .withBean(PaymentGateway.class, () -> mock(PaymentGateway.class));

  @Test
  void registersEveryUseCaseWhenAllPortsExist() {
    withAllPorts.run(context -> {
      assertThat(context).hasNotFailed();
      assertThat(context).hasSingleBean(PreCheckoutUseCase.class);
      assertThat(context).hasSingleBean(StartCheckoutUseCase.class);
      assertThat(context).hasSingleBean(ProcessPaymentUseCase.class);
      assertThat(context).hasSingleBean(CheckoutStatusQuery.class);
      assertThat(context).hasSingleBean(ExpireStuckPaymentUseCase.class);
      assertThat(context.getBean(StartCheckoutUseCase.class)).isNotNull();
      assertThat(context.getBean(ProcessPaymentUseCase.class)).isNotNull();
    });
  }

  @Test
  void clockIsUtc() {
    withAllPorts.run(
        context -> assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneOffset.UTC));
  }

  @Test
  void processPaymentIsEagerAndRequiresAPaymentGateway() {
    runner
        .withBean(PaymentEventPublisher.class, () -> mock(PaymentEventPublisher.class))
        .run(context ->
            assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining(PaymentGateway.class.getName()));
  }

  @Test
  void startCheckoutIsEagerAndRequiresAPaymentEventPublisher() {
    runner.run(context ->
        assertThat(context)
            .getFailure()
            .rootCause()
            .hasMessageContaining(PaymentEventPublisher.class.getName()));
  }

  @Test
  void cardAndSimulationFlagsHaveSafeDefaults() {
    withAllPorts.run(context -> {
      CheckoutProperties properties = context.getBean(CheckoutProperties.class);
      assertThat(properties.card().luhnCheckEnabled()).isTrue();
      assertThat(properties.simulation().enabled()).isFalse();
    });
  }

  @Test
  void cardAndSimulationFlagsAreConfigurable() {
    withAllPorts
        .withPropertyValues(
            "checkout.card.luhn-check-enabled=false", "checkout.simulation.enabled=true")
        .run(context -> {
          CheckoutProperties properties = context.getBean(CheckoutProperties.class);
          assertThat(properties.card().luhnCheckEnabled()).isFalse();
          assertThat(properties.simulation().enabled()).isTrue();
        });
  }

  @Test
  void cartTtlDefaultsToThirtyMinutes() {
    withAllPorts.run(context ->
        assertThat(context.getBean(CheckoutProperties.class).cart().ttl())
            .isEqualTo(Duration.ofMinutes(30)));
  }

  @Test
  void cartTtlIsConfigurable() {
    withAllPorts
        .withPropertyValues("checkout.cart.ttl=5m")
        .run(context ->
            assertThat(context.getBean(CheckoutProperties.class).cart().ttl())
                .isEqualTo(Duration.ofMinutes(5)));
  }

  @Test
  void nonPositiveCartTtlFailsAtStartup() {
    withAllPorts
        .withPropertyValues("checkout.cart.ttl=0s")
        .run(context -> assertThat(context).hasFailed());
  }
}
