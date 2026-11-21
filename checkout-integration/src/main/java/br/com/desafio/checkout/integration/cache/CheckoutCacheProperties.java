package br.com.desafio.checkout.integration.cache;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Cache Redis dos catálogos de produtos e meios de pagamento (PRD RF-09).
 *
 * @param ttl tempo de vida das entradas
 */
@Validated
@ConfigurationProperties(prefix = "checkout.cache")
public record CheckoutCacheProperties(
    @NotNull @DurationMin(seconds = 1) @DefaultValue("10m") Duration ttl) {}
