package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.PaymentAttempt;

/** Checkout: valida o pedido e inicia o pagamento assíncrono. */
public interface StartCheckoutUseCase {

  PaymentAttempt start(StartCheckoutCommand cmd);
}
