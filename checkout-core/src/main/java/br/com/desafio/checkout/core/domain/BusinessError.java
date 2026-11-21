package br.com.desafio.checkout.core.domain;

/**
 * Erros de negócio do checkout. Não carregam HTTP nem textos: o BFF traduz cada valor pelo seu
 * catálogo de erros de frontend.
 */
public enum BusinessError {
  INVALID_REQUEST,
  PAYMENT_DECLINED,
  PRODUCT_NOT_FOUND,
  CART_NOT_FOUND,
  CART_EXPIRED,
  PAYMENT_METHOD_NOT_ALLOWED,
  INVALID_CARD_DATA,
  CART_ALREADY_PAID,
  PAYMENT_IN_PROGRESS,
  CHECKOUT_NOT_STARTED
}
