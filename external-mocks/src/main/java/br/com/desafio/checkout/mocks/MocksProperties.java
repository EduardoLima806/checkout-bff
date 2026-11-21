package br.com.desafio.checkout.mocks;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuração dos serviços externos simulados.
 *
 * @param enabled liga os endpoints {@code /mock/**}
 * @param latency atraso artificial aplicado a cada resposta
 * @param failureRate probabilidade (0 a 1) de responder {@code 503}
 */
@Validated
@ConfigurationProperties(prefix = "mocks")
public record MocksProperties(
    @DefaultValue("false") boolean enabled,
    @NotNull @DefaultValue("0ms") Duration latency,
    @DecimalMin("0.0") @DecimalMax("1.0") @DefaultValue("0.0") double failureRate) {}
