package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.Objects;

/**
 * Expira uma tentativa presa em {@code PROCESSANDO} (techspec → Known Risks): {@code
 * RECUSADO(TIMEOUT)} e carrinho de volta a {@code OPEN}.
 *
 * <p>Usa o mesmo lock e o mesmo {@code UPDATE} condicional do processamento: se o evento chegar
 * depois, a tentativa já não está pendente e é ignorada; se o processamento terminar antes, é a
 * expiração que não altera nada.
 */
public class ExpireStuckPaymentService implements ExpireStuckPaymentUseCase {

  private final PaymentFinalizer finalizer;
  private final Clock clock;

  public ExpireStuckPaymentService(
      PaymentAttemptRepository attemptRepository, CartRepository cartRepository, Clock clock) {
    this.finalizer = new PaymentFinalizer(attemptRepository, cartRepository);
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  @Transactional
  public boolean expire(PaymentAttemptId attemptId, CartId cartId) {
    Objects.requireNonNull(attemptId, "attemptId");
    Objects.requireNonNull(cartId, "cartId");
    Cart cart = finalizer.lockCart(cartId, attemptId);
    if (!finalizer.isPending(cartId, attemptId)) {
      return false;
    }
    return finalizer.finish(
        cart, attemptId, PaymentOutcome.declined(DeclineReason.TIMEOUT, clock.instant()));
  }
}
