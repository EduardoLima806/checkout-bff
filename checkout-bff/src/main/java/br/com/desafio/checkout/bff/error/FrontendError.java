package br.com.desafio.checkout.bff.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;

/**
 * Conteúdo da tela de erro (PRD RF-34). {@code primaryButton} é obrigatório; {@code
 * secondaryButton} é omitido do JSON quando ausente.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FrontendError(
    String code,
    String title,
    String description,
    ErrorButton primaryButton,
    ErrorButton secondaryButton) {

  public FrontendError {
    Objects.requireNonNull(code, "code");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(description, "description");
    Objects.requireNonNull(primaryButton, "primaryButton");
  }
}
