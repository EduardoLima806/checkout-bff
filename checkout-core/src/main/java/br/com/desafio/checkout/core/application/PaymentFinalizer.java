package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import java.util.Objects;

/**
 * Passos comuns a quem finaliza uma tentativa (processamento do evento e varredura de tentativas
 * presas). Deve ser usado dentro da transação do caso de uso, nesta ordem: {@link #lockCart},
 * {@link #isPending} e {@link #finish}. O lock do carrinho vem primeiro (mesma ordem do {@code
 * StartCheckoutService}), o que serializa finalizações concorrentes da mesma tentativa.
 */
final class PaymentFinalizer {

  private final PaymentAttemptRepository attemptRepository;
  private final CartRepository cartRepository;

  PaymentFinalizer(PaymentAttemptRepository attemptRepository, CartRepository cartRepository) {
    this.attemptRepository = Objects.requireNonNull(attemptRepository, "attemptRepository");
    this.cartRepository = Objects.requireNonNull(cartRepository, "cartRepository");
  }

  /**
   * Trava o carrinho da tentativa ({@code SELECT ... FOR UPDATE}).
   *
   * @throws IllegalStateException se o carrinho não existir (tentativa órfã: defeito, não regra)
   */
  Cart lockCart(CartId cartId, PaymentAttemptId attemptId) {
    return cartRepository
        .findByIdForUpdate(cartId)
        .orElseThrow(() ->
            new IllegalStateException(
                "carrinho " + cartId + " da tentativa " + attemptId + " não existe"));
  }

  /** A tentativa ainda é a mais recente do carrinho e está {@code PROCESSANDO}. */
  boolean isPending(CartId cartId, PaymentAttemptId attemptId) {
    return attemptRepository
        .findLatestByCart(cartId)
        .filter(attempt -> attempt.id().equals(attemptId))
        .map(attempt -> attempt.status() == PaymentStatus.PROCESSANDO)
        .orElse(false);
  }

  /**
   * Grava o resultado (só se a tentativa ainda estiver {@code PROCESSANDO}) e leva o carrinho a
   * {@code PAID} (aprovação) ou de volta a {@code OPEN} (recusa).
   *
   * @return {@code false} se outra finalização chegou antes; nada é alterado nesse caso
   */
  boolean finish(Cart cart, PaymentAttemptId attemptId, PaymentOutcome outcome) {
    if (!attemptRepository.finalizeIfProcessing(attemptId, outcome)) {
      return false;
    }
    if (outcome.isApproved()) {
      cart.markPaid();
    } else {
      cart.reopen();
    }
    cartRepository.save(cart);
    return true;
  }
}
