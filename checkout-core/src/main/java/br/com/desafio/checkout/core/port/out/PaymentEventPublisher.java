package br.com.desafio.checkout.core.port.out;

/**
 * Publica o pedido de pagamento. A implementação deve gravar o evento na mesma transação do caso de
 * uso (outbox) e só entregá-lo depois do commit.
 */
public interface PaymentEventPublisher {

  void publish(PaymentRequested event);
}
