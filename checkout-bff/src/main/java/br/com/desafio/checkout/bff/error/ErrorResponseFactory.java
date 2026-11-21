package br.com.desafio.checkout.bff.error;

import br.com.desafio.checkout.core.domain.CartId;
import java.util.Locale;
import java.util.Objects;
import org.springframework.context.MessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Monta o {@link ErrorResponse} a partir do catálogo e dos textos em pt-BR. O corpo só contém dados
 * do catálogo: nunca mensagens de exceção, nomes de classe ou stack traces.
 */
@Component
public class ErrorResponseFactory {

  /** Os textos voltados ao assinante existem apenas em pt-BR (PRD RF-37). */
  static final Locale LOCALE = Locale.forLanguageTag("pt-BR");

  private final MessageSource messageSource;

  public ErrorResponseFactory(MessageSource messageSource) {
    this.messageSource = Objects.requireNonNull(messageSource, "messageSource");
  }

  public ErrorResponse create(FrontendErrorCatalog entry, CartId cartId) {
    Objects.requireNonNull(entry, "entry");
    ErrorButton secondary =
        entry.hasSecondaryButton()
            ? new ErrorButton(text(entry.secondaryLabelKey()), text(entry.secondaryUrlKey()))
            : null;
    FrontendError frontendError =
        new FrontendError(
            entry.code(),
            text(entry.titleKey()),
            text(entry.descriptionKey()),
            new ErrorButton(text(entry.primaryLabelKey()), text(entry.primaryUrlKey())),
            secondary);
    return new ErrorResponse(
        entry.displayType(),
        entry.errorCode(),
        cartId == null ? null : cartId.toString(),
        frontendError);
  }

  public ResponseEntity<ErrorResponse> toResponseEntity(FrontendErrorCatalog entry, CartId cartId) {
    return ResponseEntity.status(entry.httpStatus()).body(create(entry, cartId));
  }

  private String text(String key) {
    return messageSource.getMessage(key, null, LOCALE);
  }
}
