package br.com.desafio.checkout.bff.precheckout;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Corpo do {@code POST /operations/pre-checkout} (contrato do desafio): {@code {"products":
 * [{"slug": "premium"}]}}.
 *
 * <p>Lista vazia, item nulo, slug vazio ou repetido resultam em {@code INVALID_REQUEST} (PRD
 * RF-07).
 */
public record PreCheckoutRequest(
    @NotEmpty @UniqueSlugs List<@NotNull @Valid ProductItem> products) {

  /**
   * @param slug identificador do plano, sem espaços (um {@code " premium "} seria {@code
   *     PRODUCT_NOT_FOUND} enganoso); o limite acompanha a coluna {@code cart_item.slug}
   */
  public record ProductItem(@NotBlank @Size(max = 64) @Pattern(regexp = "\\S+") String slug) {}
}
