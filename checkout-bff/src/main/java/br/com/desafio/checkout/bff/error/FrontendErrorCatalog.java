package br.com.desafio.checkout.bff.error;

import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Catálogo de erros exibíveis pelo frontend (PRD RF-37). O nome da constante é o {@code errorCode}
 * do contrato. Os textos ficam em {@code messages_pt_BR.properties}, nas chaves {@code
 * error.<ERROR_CODE>.<campo>}.
 *
 * <p>{@code SERVICE_UNAVAILABLE} e {@code UNEXPECTED_ERROR} usam 5xx de propósito (PRD RF-38).
 */
public enum FrontendErrorCatalog {
  INVALID_REQUEST(HttpStatus.BAD_REQUEST, DisplayType.INTERVENTION, "P-1000", false),
  PAYMENT_DECLINED(HttpStatus.UNPROCESSABLE_CONTENT, DisplayType.BLOCK, "P-1001", true),
  PRODUCT_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT, DisplayType.BLOCK, "P-2001", false),
  CART_NOT_FOUND(HttpStatus.NOT_FOUND, DisplayType.BLOCK, "P-2002", false),
  CART_EXPIRED(HttpStatus.GONE, DisplayType.BLOCK, "P-2003", false),
  PAYMENT_METHOD_NOT_ALLOWED(
      HttpStatus.UNPROCESSABLE_CONTENT, DisplayType.INTERVENTION, "P-2004", false),
  INVALID_CARD_DATA(HttpStatus.UNPROCESSABLE_CONTENT, DisplayType.INTERVENTION, "P-2005", true),
  CART_ALREADY_PAID(HttpStatus.CONFLICT, DisplayType.BLOCK, "P-2006", false),
  PAYMENT_IN_PROGRESS(HttpStatus.CONFLICT, DisplayType.INTERVENTION, "P-2007", false),
  CHECKOUT_NOT_STARTED(HttpStatus.CONFLICT, DisplayType.INTERVENTION, "P-2008", false),
  SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, DisplayType.BLOCK, "P-9001", false),
  UNEXPECTED_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, DisplayType.BLOCK, "P-9999", true);

  private final HttpStatus httpStatus;
  private final DisplayType displayType;
  private final String code;
  private final boolean hasSecondaryButton;

  FrontendErrorCatalog(
      HttpStatus httpStatus, DisplayType displayType, String code, boolean hasSecondaryButton) {
    this.httpStatus = httpStatus;
    this.displayType = displayType;
    this.code = code;
    this.hasSecondaryButton = hasSecondaryButton;
  }

  public HttpStatus httpStatus() {
    return httpStatus;
  }

  public DisplayType displayType() {
    return displayType;
  }

  /** Código exibível ({@code P-xxxx}). */
  public String code() {
    return code;
  }

  public String errorCode() {
    return name();
  }

  public boolean hasSecondaryButton() {
    return hasSecondaryButton;
  }

  public String titleKey() {
    return key("title");
  }

  public String descriptionKey() {
    return key("description");
  }

  public String primaryLabelKey() {
    return key("primary-button.label");
  }

  public String primaryUrlKey() {
    return key("primary-button.url");
  }

  public String secondaryLabelKey() {
    return key("secondary-button.label");
  }

  public String secondaryUrlKey() {
    return key("secondary-button.url");
  }

  /** Todas as chaves de mensagem que esta entrada usa. */
  public List<String> messageKeys() {
    List<String> keys = new ArrayList<>();
    keys.add(titleKey());
    keys.add(descriptionKey());
    keys.add(primaryLabelKey());
    keys.add(primaryUrlKey());
    if (hasSecondaryButton) {
      keys.add(secondaryLabelKey());
      keys.add(secondaryUrlKey());
    }
    return List.copyOf(keys);
  }

  private String key(String field) {
    return "error." + name() + "." + field;
  }
}
