package br.com.desafio.checkout.mocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

class MocksAutoConfigurationTest {

  private final WebApplicationContextRunner runner =
      new WebApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(MocksAutoConfiguration.class));

  @Test
  void isDisabledByDefault() {
    runner.run(context -> {
      assertThat(context).doesNotHaveBean(ProductsMockController.class);
      assertThat(context).doesNotHaveBean(PaymentMethodsMockController.class);
    });
  }

  @Test
  void registersTheMockServicesWhenEnabled() {
    runner
        .withPropertyValues("mocks.enabled=true", "mocks.latency=50ms", "mocks.failure-rate=0.2")
        .run(context -> {
          assertThat(context).hasSingleBean(ProductsMockController.class);
          assertThat(context).hasSingleBean(PaymentMethodsMockController.class);
          assertThat(context.getBean(MocksProperties.class).failureRate()).isEqualTo(0.2);
        });
  }

  @Test
  void rejectsFailureRateOutsideZeroAndOne() {
    runner
        .withPropertyValues("mocks.enabled=true", "mocks.failure-rate=1.5")
        .run(context -> assertThat(context).hasFailed());
  }
}
