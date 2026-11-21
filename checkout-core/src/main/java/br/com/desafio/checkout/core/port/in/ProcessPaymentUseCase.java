package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.port.out.PaymentRequested;

/** Processa (de forma idempotente) um pedido de pagamento recebido da fila. */
public interface ProcessPaymentUseCase {

  void process(PaymentRequested event);
}
