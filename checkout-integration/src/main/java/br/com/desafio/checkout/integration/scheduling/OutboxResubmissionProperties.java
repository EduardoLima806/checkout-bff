package br.com.desafio.checkout.integration.scheduling;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Reenvio periódico de publicações pendentes no outbox ({@code checkout.payment.outbox.*}).
 *
 * @param enabled liga o job (padrão {@code true})
 * @param interval intervalo entre execuções (padrão {@value #DEFAULT_INTERVAL})
 * @param olderThan idade mínima de uma publicação pendente para ser reenviada; evita reenviar o que
 *     ainda está sendo entregue
 */
@Validated
@ConfigurationProperties(prefix = "checkout.payment.outbox")
public record OutboxResubmissionProperties(
    @DefaultValue("true") boolean enabled,
    @NotNull @DurationMin(seconds = 1) @DefaultValue(DEFAULT_INTERVAL) Duration interval,
    @NotNull @DurationMin(seconds = 1) @DefaultValue("10s") Duration olderThan) {

  public static final String DEFAULT_INTERVAL = "15s";
}
