package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.in.CheckoutStatus;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import java.util.Objects;

/** Status do checkout para o polling do frontend (PRD RF-28 a RF-33). */
public class CheckoutStatusService implements CheckoutStatusQuery {

  private final CartRepository cartRepository;
  private final PaymentAttemptRepository attemptRepository;

  public CheckoutStatusService(
      CartRepository cartRepository, PaymentAttemptRepository attemptRepository) {
    this.cartRepository = Objects.requireNonNull(cartRepository, "cartRepository");
    this.attemptRepository = Objects.requireNonNull(attemptRepository, "attemptRepository");
  }

  @Override
  public CheckoutStatus get(CartId id) {
    Objects.requireNonNull(id, "id");
    Cart cart =
        cartRepository
            .findById(id)
            .orElseThrow(() -> new CheckoutException(BusinessError.CART_NOT_FOUND, id));
    PaymentAttempt attempt =
        attemptRepository
            .findLatestByCart(id)
            .orElseThrow(() -> new CheckoutException(BusinessError.CHECKOUT_NOT_STARTED, id));
    if (attempt.status() == PaymentStatus.RECUSADO) {
      throw new CheckoutException(BusinessError.PAYMENT_DECLINED, id);
    }
    return new CheckoutStatus(cart, attempt);
  }
}
