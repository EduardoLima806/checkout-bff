package br.com.desafio.checkout.mocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class FailureSimulatorTest {

  private static MocksProperties properties(Duration latency, double failureRate) {
    return new MocksProperties(true, latency, failureRate);
  }

  @Test
  void neverFailsWithZeroRate() {
    var simulator = new FailureSimulator(properties(Duration.ZERO, 0.0), () -> 0.0);

    assertThat(simulator.delayAndDecideFailure()).isFalse();
  }

  @Test
  void alwaysFailsWithRateOne() {
    var simulator = new FailureSimulator(properties(Duration.ZERO, 1.0));

    for (int i = 0; i < 20; i++) {
      assertThat(simulator.delayAndDecideFailure()).isTrue();
    }
  }

  @Test
  void failsOnlyWhenTheDrawIsBelowTheRate() {
    var mocks = properties(Duration.ZERO, 0.5);

    assertThat(new FailureSimulator(mocks, () -> 0.49).delayAndDecideFailure()).isTrue();
    assertThat(new FailureSimulator(mocks, () -> 0.50).delayAndDecideFailure()).isFalse();
  }

  @Test
  void appliesTheConfiguredLatency() {
    var simulator = new FailureSimulator(properties(Duration.ofMillis(120), 0.0));

    long start = System.nanoTime();
    simulator.delayAndDecideFailure();

    assertThat(Duration.ofNanos(System.nanoTime() - start))
        .isGreaterThanOrEqualTo(Duration.ofMillis(120));
  }

  @Test
  void preservesTheInterruptFlagWhenInterruptedDuringLatency() {
    var simulator = new FailureSimulator(properties(Duration.ofSeconds(5), 0.0));

    Thread.currentThread().interrupt();
    long start = System.nanoTime();
    boolean failed = simulator.delayAndDecideFailure();

    assertThat(Thread.interrupted()).isTrue();
    assertThat(failed).isFalse();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
  }
}
