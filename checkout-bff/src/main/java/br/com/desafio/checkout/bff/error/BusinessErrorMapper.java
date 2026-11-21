package br.com.desafio.checkout.bff.error;

import br.com.desafio.checkout.core.domain.BusinessError;

/**
 * Traduz o {@link BusinessError} do core (sem HTTP) para o catálogo do frontend. O {@code switch} é
 * exaustivo e sem {@code default}: um novo {@code BusinessError} sem mapeamento não compila.
 */
public final class BusinessErrorMapper {

  private BusinessErrorMapper() {}

  public static FrontendErrorCatalog toCatalog(BusinessError error) {
    return switch (error) {
      case INVALID_REQUEST -> FrontendErrorCatalog.INVALID_REQUEST;
      case PAYMENT_DECLINED -> FrontendErrorCatalog.PAYMENT_DECLINED;
      case PRODUCT_NOT_FOUND -> FrontendErrorCatalog.PRODUCT_NOT_FOUND;
      case CART_NOT_FOUND -> FrontendErrorCatalog.CART_NOT_FOUND;
      case CART_EXPIRED -> FrontendErrorCatalog.CART_EXPIRED;
      case PAYMENT_METHOD_NOT_ALLOWED -> FrontendErrorCatalog.PAYMENT_METHOD_NOT_ALLOWED;
      case INVALID_CARD_DATA -> FrontendErrorCatalog.INVALID_CARD_DATA;
      case CART_ALREADY_PAID -> FrontendErrorCatalog.CART_ALREADY_PAID;
      case PAYMENT_IN_PROGRESS -> FrontendErrorCatalog.PAYMENT_IN_PROGRESS;
      case CHECKOUT_NOT_STARTED -> FrontendErrorCatalog.CHECKOUT_NOT_STARTED;
    };
  }
}
