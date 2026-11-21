package br.com.desafio.checkout.bff.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;

/**
 * Corpo único de toda resposta de erro do BFF (PRD RF-34 a RF-36). {@code cartId} é omitido quando
 * o erro não está associado a um carrinho.
 *
 * <p>Não usa {@code ProblemDetail} (RFC 9457) de propósito: o desafio exige o objeto {@code
 * frontendError} neste formato (techspec → Conformance with Standard Skills).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
    DisplayType displayType, String errorCode, String cartId, FrontendError frontendError) {

  public ErrorResponse {
    Objects.requireNonNull(displayType, "displayType");
    Objects.requireNonNull(errorCode, "errorCode");
    Objects.requireNonNull(frontendError, "frontendError");
  }
}
