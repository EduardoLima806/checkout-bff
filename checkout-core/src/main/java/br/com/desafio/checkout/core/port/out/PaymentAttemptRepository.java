package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistência de tentativas de pagamento. */
public interface PaymentAttemptRepository {

  PaymentAttempt save(PaymentAttempt attempt);

  Optional<PaymentAttempt> findLatestByCart(CartId id);

  /**
   * Finaliza a tentativa somente se ela ainda estiver {@code PROCESSANDO} ({@code UPDATE ... WHERE
   * status = 'PROCESSANDO'}).
   *
   * @return {@code true} se esta chamada finalizou a tentativa; {@code false} se ela já estava
   *     finalizada (reprocessamento)
   */
  boolean finalizeIfProcessing(PaymentAttemptId id, PaymentOutcome outcome);

  /**
   * Tentativas ainda {@code PROCESSANDO} criadas antes de {@code cutoff}, das mais antigas para as
   * mais novas (varredura de tentativas presas).
   *
   * @param limit número máximo de tentativas devolvidas (positivo)
   */
  List<PaymentAttempt> findProcessingCreatedBefore(Instant cutoff, int limit);
}
