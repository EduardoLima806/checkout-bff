package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.Objects;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientException;

/**
 * Política de resiliência de um serviço externo: circuit breaker por fora e retry por dentro. Cada
 * chamada lógica (já com retries) conta uma vez no circuit breaker; com o circuito aberto, a
 * chamada falha na hora, sem tocar a rede.
 *
 * <p>Qualquer falha de rede, HTTP ou de contrato vira {@link ExternalServiceUnavailableException}.
 */
public final class ResilientUpstream {

  private static final Logger log = LoggerFactory.getLogger(ResilientUpstream.class);

  private final String service;
  private final CircuitBreaker circuitBreaker;
  private final UpstreamRetrier retrier;

  public ResilientUpstream(String service, CircuitBreaker circuitBreaker, UpstreamRetrier retrier) {
    this.service = Objects.requireNonNull(service, "service");
    this.circuitBreaker = Objects.requireNonNull(circuitBreaker, "circuitBreaker");
    this.retrier = Objects.requireNonNull(retrier, "retrier");
  }

  public <T> T execute(Supplier<T> call) {
    try {
      return circuitBreaker.executeSupplier(() -> retrier.call(call));
    } catch (CallNotPermittedException e) {
      log.warn("Circuit breaker aberto para o serviço '{}': chamada rejeitada", service);
      throw new ExternalServiceUnavailableException(service, e);
    } catch (RestClientException | InvalidUpstreamResponseException e) {
      log.warn("Serviço '{}' indisponível após as tentativas: {}", service, e.getMessage());
      throw new ExternalServiceUnavailableException(service, e);
    }
  }
}
