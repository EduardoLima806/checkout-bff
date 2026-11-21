package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.CartId;

/** Consulta do status do checkout (polling). */
public interface CheckoutStatusQuery {

  /**
   * @throws br.com.desafio.checkout.core.domain.CheckoutException com {@code CART_NOT_FOUND},
   *     {@code CHECKOUT_NOT_STARTED} ou {@code PAYMENT_DECLINED} (última tentativa recusada)
   */
  CheckoutStatus get(CartId id);
}
