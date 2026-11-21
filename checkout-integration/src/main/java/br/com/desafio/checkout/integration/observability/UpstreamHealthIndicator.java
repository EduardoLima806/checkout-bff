package br.com.desafio.checkout.integration.observability;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.Objects;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Saúde de um serviço externo pelo estado do seu circuit breaker, sem chamar a rede: circuito
 * aberto significa que as últimas chamadas falharam e que o pré-checkout responde {@code
 * SERVICE_UNAVAILABLE} (sem cache quente). Meio-aberto ainda é {@code UP}: o serviço está sendo
 * testado de novo.
 */
public class UpstreamHealthIndicator implements HealthIndicator {

  private final CircuitBreaker circuitBreaker;

  public UpstreamHealthIndicator(CircuitBreaker circuitBreaker) {
    this.circuitBreaker = Objects.requireNonNull(circuitBreaker, "circuitBreaker");
  }

  @Override
  public Health health() {
    CircuitBreaker.State state = circuitBreaker.getState();
    Health.Builder builder =
        switch (state) {
          case OPEN, FORCED_OPEN -> Health.down();
          default -> Health.up();
        };
    return builder
        .withDetail("circuitBreaker", state.name())
        .withDetail("failureRate", circuitBreaker.getMetrics().getFailureRate())
        .build();
  }
}
