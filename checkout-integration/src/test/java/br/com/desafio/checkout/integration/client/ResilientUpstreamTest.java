package br.com.desafio.checkout.integration.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/** Sem Spring: o retrier não é proxy aqui, então cada chamada é uma única tentativa. */
class ResilientUpstreamTest {

  private final CircuitBreaker circuitBreaker =
      CircuitBreaker.of(
          "products",
          CircuitBreakerConfig.custom()
              .slidingWindowSize(2)
              .minimumNumberOfCalls(2)
              .failureRateThreshold(50)
              .waitDurationInOpenState(Duration.ofMinutes(1))
              .build());

  private final ResilientUpstream upstream =
      new ResilientUpstream("products", circuitBreaker, new UpstreamRetrier());

  @Test
  void returnsTheResultOnSuccess() {
    assertThat(upstream.execute(() -> "ok")).isEqualTo("ok");
    assertThat(circuitBreaker.getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
  }

  @Test
  void translatesNetworkFailures() {
    assertThatThrownBy(() -> upstream.execute(failing(new ResourceAccessException("timeout"))))
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(ResourceAccessException.class)
        .extracting(e -> ((ExternalServiceUnavailableException) e).service())
        .isEqualTo("products");
  }

  @Test
  void translatesHttpErrors() {
    var serverError =
        HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "x", null, null, null);

    assertThatThrownBy(() -> upstream.execute(failing(serverError)))
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCause(serverError);
  }

  @Test
  void translatesContractViolations() {
    assertThatThrownBy(
            () -> upstream.execute(failing(new InvalidUpstreamResponseException("sem nome"))))
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(InvalidUpstreamResponseException.class);
  }

  @Test
  void opensTheCircuitAndFailsFastWithoutCallingTheService() {
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> upstream.execute(failing(new ResourceAccessException("down"))))
          .isInstanceOf(ExternalServiceUnavailableException.class);
    }
    assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

    var calls = new AtomicInteger();
    assertThatThrownBy(() -> upstream.execute(calls::incrementAndGet))
        .isInstanceOf(ExternalServiceUnavailableException.class)
        .hasCauseInstanceOf(CallNotPermittedException.class);
    assertThat(calls).hasValue(0);
  }

  @Test
  void doesNotTranslateUnexpectedProgrammingErrors() {
    assertThatThrownBy(() -> upstream.execute(failing(new IllegalStateException("bug"))))
        .isInstanceOf(IllegalStateException.class);
  }

  private static Supplier<Object> failing(RuntimeException exception) {
    return () -> {
      throw exception;
    };
  }
}
