package br.com.desafio.checkout.bff.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Regras de checkout configuráveis ({@code checkout.*}). */
@Validated
@ConfigurationProperties(prefix = "checkout")
public record CheckoutProperties(
    @Valid @NotNull @DefaultValue Cart cart,
    @Valid @NotNull @DefaultValue Card card,
    @Valid @NotNull @DefaultValue Simulation simulation) {

  /**
   * @param ttl tempo de vida do carrinho criado no pré-checkout (PRD RF-08; padrão 30 min)
   */
  public record Cart(@NotNull @DefaultValue("30m") Duration ttl) {

    @AssertTrue(message = "checkout.cart.ttl deve ser positivo")
    public boolean isTtlPositive() {
      return ttl == null || (!ttl.isNegative() && !ttl.isZero());
    }
  }

  /**
   * @param luhnCheckEnabled exige que o número do cartão passe no algoritmo de Luhn (PRD RF-15;
   *     padrão {@code true}). Desligado, o cartão de exemplo do desafio ({@code 4111111111114242})
   *     é aceito.
   */
  public record Card(@DefaultValue("true") boolean luhnCheckEnabled) {}

  /**
   * @param enabled aceita o header {@code X-Payment-Simulation: DECLINE} (recusa determinística de
   *     Pix, PRD RF-24). Padrão {@code false}; ligado nos perfis {@code dev} e {@code docker}.
   */
  public record Simulation(@DefaultValue("false") boolean enabled) {}
}
