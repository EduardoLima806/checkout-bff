package br.com.desafio.checkout.integration.client;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Clientes dos serviços externos de produtos e meios de pagamento.
 *
 * @param products serviço de produtos
 * @param paymentMethods serviço de meios de pagamento
 * @param retry retry aplicado a timeouts e 5xx
 * @param circuitBreaker circuit breaker por serviço
 */
@Validated
@ConfigurationProperties(prefix = "clients")
public record ClientsProperties(
    @Valid @NotNull Endpoint products,
    @Valid @NotNull Endpoint paymentMethods,
    @Valid @NotNull @DefaultValue Retry retry,
    @Valid @NotNull @DefaultValue CircuitBreaker circuitBreaker) {

  /**
   * @param baseUrl URL base do serviço (ex.: {@code http://localhost:8080/mock})
   * @param connectTimeout tempo máximo para abrir a conexão
   * @param readTimeout tempo máximo de espera pela resposta
   */
  public record Endpoint(
      @NotNull URI baseUrl,
      @NotNull @DurationMin(millis = 1) @DefaultValue("500ms") Duration connectTimeout,
      @NotNull @DurationMin(millis = 1) @DefaultValue("1500ms") Duration readTimeout) {}

  /**
   * Lido pelo {@code @Retryable} de {@link UpstreamRetrier} via placeholders; o record valida os
   * valores e documenta os padrões.
   *
   * @param maxRetries novas tentativas após a primeira (1 = 2 tentativas no total)
   * @param delay espera entre as tentativas
   */
  public record Retry(
      @Min(0) @DefaultValue(DEFAULT_MAX_RETRIES) long maxRetries,
      @NotNull @DurationMin(millis = 0) @DefaultValue(DEFAULT_DELAY) Duration delay) {

    public static final String DEFAULT_MAX_RETRIES = "1";
    public static final String DEFAULT_DELAY = "100ms";
  }

  /**
   * Parâmetros do circuit breaker (Resilience4j), aplicados a cada serviço separadamente.
   *
   * @param failureRateThreshold percentual de falhas que abre o circuito
   * @param slidingWindowSize número de chamadas avaliadas
   * @param minimumNumberOfCalls chamadas mínimas antes de calcular a taxa de falha
   * @param waitDurationInOpenState tempo aberto antes de testar o serviço de novo
   * @param permittedCallsInHalfOpenState chamadas de teste no estado meio-aberto
   */
  public record CircuitBreaker(
      @DecimalMin("1") @DecimalMax("100") @DefaultValue("50") float failureRateThreshold,
      @Min(1) @DefaultValue("10") int slidingWindowSize,
      @Min(1) @DefaultValue("5") int minimumNumberOfCalls,
      @NotNull @DurationMin(millis = 1) @DefaultValue("10s") Duration waitDurationInOpenState,
      @Min(1) @DefaultValue("2") int permittedCallsInHalfOpenState) {}
}
