package br.com.desafio.checkout.integration.scheduling;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Varredura de tentativas presas em {@code PROCESSANDO} ({@code checkout.payment.sweeper.*}).
 *
 * @param enabled liga o job (padrão {@code true})
 * @param interval intervalo entre execuções, lido pelo {@code @Scheduled} do {@link
 *     StuckPaymentSweeper} (padrão {@value #DEFAULT_INTERVAL})
 * @param stuckAfter idade a partir da qual uma tentativa {@code PROCESSANDO} é considerada presa
 *     (padrão 2 min, techspec → Known Risks)
 * @param batchSize máximo de tentativas expiradas por execução
 */
@Validated
@ConfigurationProperties(prefix = "checkout.payment.sweeper")
public record StuckPaymentSweeperProperties(
    @DefaultValue("true") boolean enabled,
    @NotNull @DurationMin(seconds = 1) @DefaultValue(DEFAULT_INTERVAL) Duration interval,
    @NotNull @DurationMin(seconds = 1) @DefaultValue("2m") Duration stuckAfter,
    @Min(1) @Max(1000) @DefaultValue("100") int batchSize) {

  public static final String DEFAULT_INTERVAL = "30s";
}
