package br.com.desafio.checkout.core.application;

import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PIX;
import static br.com.desafio.checkout.core.Fixtures.openCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.port.in.CheckoutStatus;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CheckoutStatusServiceTest {

  @Mock private CartRepository cartRepository;
  @Mock private PaymentAttemptRepository attemptRepository;

  private CheckoutStatusService service;
  private Cart cart;

  @BeforeEach
  void setUp() {
    service = new CheckoutStatusService(cartRepository, attemptRepository);
    cart = openCart();
  }

  private PaymentAttempt attempt() {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(), cart.id(), PIX, cart.total(), null, "corr", NOW);
  }

  private void assertError(CartId id, BusinessError expected) {
    assertThatThrownBy(() -> service.get(id))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            ex -> {
              assertThat(ex.error()).isEqualTo(expected);
              assertThat(ex.cartId()).contains(id);
            });
  }

  @Test
  void processingReturnsCartAndAttempt() {
    PaymentAttempt attempt = attempt();
    when(cartRepository.findById(cart.id())).thenReturn(Optional.of(cart));
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.of(attempt));

    assertThat(service.get(cart.id())).isEqualTo(new CheckoutStatus(cart, attempt));
  }

  @Test
  void approvedReturnsCartAndAttempt() {
    PaymentAttempt attempt = attempt();
    attempt.finish(PaymentOutcome.approvedPix("000201", NOW));
    when(cartRepository.findById(cart.id())).thenReturn(Optional.of(cart));
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.of(attempt));

    CheckoutStatus status = service.get(cart.id());

    assertThat(status.attempt().pixCode()).contains("000201");
  }

  @Test
  void declinedIsPaymentDeclined() {
    PaymentAttempt attempt = attempt();
    attempt.finish(PaymentOutcome.declined(DeclineReason.PIX_DECLINED, NOW));
    when(cartRepository.findById(cart.id())).thenReturn(Optional.of(cart));
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.of(attempt));

    assertError(cart.id(), BusinessError.PAYMENT_DECLINED);
  }

  @Test
  void unknownCartIsCartNotFound() {
    CartId id = CartId.newId();
    when(cartRepository.findById(id)).thenReturn(Optional.empty());

    assertError(id, BusinessError.CART_NOT_FOUND);
    verifyNoInteractions(attemptRepository);
  }

  @Test
  void cartWithoutAttemptIsCheckoutNotStarted() {
    when(cartRepository.findById(cart.id())).thenReturn(Optional.of(cart));
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.empty());

    assertError(cart.id(), BusinessError.CHECKOUT_NOT_STARTED);
  }
}
