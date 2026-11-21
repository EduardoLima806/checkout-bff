package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;

/**
 * Encerra uma tentativa que ficou presa em {@code PROCESSANDO} (ex.: mensagem perdida na DLQ),
 * marcando-a como {@code RECUSADO(TIMEOUT)} e reabrindo o carrinho para nova tentativa.
 */
public interface ExpireStuckPaymentUseCase {

  /**
   * @return {@code true} se esta chamada expirou a tentativa; {@code false} se ela já tinha sido
   *     finalizada (pelo processamento ou por outra varredura) ou não é mais a mais recente
   */
  boolean expire(PaymentAttemptId attemptId, CartId cartId);
}
