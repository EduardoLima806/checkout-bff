package br.com.desafio.checkout.integration.messaging;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Mensageria do pagamento ({@code checkout.payment.messaging.*}).
 *
 * @param maxAttempts tentativas de processamento de uma mensagem, contando a primeira; depois vai
 *     para a DLQ
 * @param initialInterval espera antes da segunda tentativa
 * @param multiplier fator de crescimento da espera entre tentativas
 * @param maxInterval teto da espera entre tentativas
 * @param confirmTimeout prazo para o broker confirmar (publisher confirm) uma publicação
 */
@Validated
@ConfigurationProperties(prefix = "checkout.payment.messaging")
public record PaymentMessagingProperties(
    @Min(1) @DefaultValue("3") int maxAttempts,
    @NotNull @DurationMin(millis = 0) @DefaultValue("200ms") Duration initialInterval,
    @DecimalMin("1.0") @DefaultValue("2.0") double multiplier,
    @NotNull @DurationMin(millis = 0) @DefaultValue("2s") Duration maxInterval,
    @NotNull @DurationMin(millis = 1) @DefaultValue("5s") Duration confirmTimeout) {

  @AssertTrue(message = "max-interval não pode ser menor que initial-interval")
  public boolean isMaxIntervalConsistent() {
    return initialInterval == null
        || maxInterval == null
        || maxInterval.compareTo(initialInterval) >= 0;
  }
}
