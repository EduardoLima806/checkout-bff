package br.com.desafio.checkout.integration.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

class UpstreamHealthIndicatorTest {

  private final CircuitBreaker circuitBreaker = CircuitBreaker.ofDefaults("products");
  private final UpstreamHealthIndicator indicator = new UpstreamHealthIndicator(circuitBreaker);

  @Test
  void closedCircuitIsUp() {
    Health health = indicator.health();

    assertThat(health.getStatus()).isEqualTo(Status.UP);
    assertThat(health.getDetails()).containsEntry("circuitBreaker", "CLOSED");
  }

  @Test
  void openCircuitIsDown() {
    circuitBreaker.transitionToOpenState();

    Health health = indicator.health();

    assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    assertThat(health.getDetails()).containsEntry("circuitBreaker", "OPEN");
  }

  @Test
  void forcedOpenCircuitIsDown() {
    circuitBreaker.transitionToForcedOpenState();

    assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
  }

  @Test
  void halfOpenCircuitIsStillUpWhileTheServiceIsRetested() {
    circuitBreaker.transitionToOpenState();
    circuitBreaker.transitionToHalfOpenState();

    assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
  }
}
