package br.com.desafio.checkout.integration.gateway;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Gateway de pagamento simulado ({@code checkout.payment.gateway.*}).
 *
 * @param minLatency menor latência simulada de uma cobrança
 * @param maxLatency maior latência simulada; a de cada cobrança é sorteada entre os dois limites
 */
@Validated
@ConfigurationProperties(prefix = "checkout.payment.gateway")
public record SimulatedGatewayProperties(
    @NotNull @DurationMin(millis = 0) @DefaultValue("300ms") Duration minLatency,
    @NotNull @DurationMin(millis = 0) @DefaultValue("800ms") Duration maxLatency) {

  @AssertTrue(message = "max-latency não pode ser menor que min-latency")
  public boolean isLatencyRangeValid() {
    return minLatency == null || maxLatency == null || maxLatency.compareTo(minLatency) >= 0;
  }
}
