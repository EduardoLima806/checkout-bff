package br.com.desafio.checkout.core.application;

import static br.com.desafio.checkout.core.Fixtures.CLOCK;
import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PIX;
import static br.com.desafio.checkout.core.Fixtures.openCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExpireStuckPaymentServiceTest {

  @Mock private PaymentAttemptRepository attemptRepository;
  @Mock private CartRepository cartRepository;

  private ExpireStuckPaymentService service;
  private Cart cart;
  private PaymentAttempt attempt;

  @BeforeEach
  void setUp() {
    service = new ExpireStuckPaymentService(attemptRepository, cartRepository, CLOCK);
    cart = openCart();
    cart.startProcessing();
    attempt =
        PaymentAttempt.start(
            PaymentAttemptId.newId(),
            cart.id(),
            PIX,
            cart.total(),
            null,
            "corr",
            NOW.minusSeconds(600));
  }

  @Test
  void stuckAttemptIsDeclinedWithTimeoutAndCartReopens() {
    givenLockedCartWithLatest(attempt);
    PaymentOutcome timeout = PaymentOutcome.declined(DeclineReason.TIMEOUT, NOW);
    when(attemptRepository.finalizeIfProcessing(attempt.id(), timeout)).thenReturn(true);

    assertThat(service.expire(attempt.id(), cart.id())).isTrue();

    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
    InOrder order = inOrder(cartRepository, attemptRepository);
    order.verify(cartRepository).findByIdForUpdate(cart.id());
    order.verify(attemptRepository).finalizeIfProcessing(attempt.id(), timeout);
    order.verify(cartRepository).save(cart);
  }

  @Test
  void attemptAlreadyFinalizedIsLeftAlone() {
    PaymentAttempt approved =
        PaymentAttempt.restore(
            attempt.id(),
            cart.id(),
            PIX,
            PaymentStatus.APROVADO,
            cart.total(),
            null,
            "000201",
            null,
            "corr",
            attempt.createdAt(),
            NOW.minusSeconds(590));
    givenLockedCartWithLatest(approved);

    assertThat(service.expire(attempt.id(), cart.id())).isFalse();

    verify(attemptRepository, never()).finalizeIfProcessing(any(), any());
    verify(cartRepository, never()).save(any());
  }

  @Test
  void attemptThatIsNoLongerTheLatestIsLeftAlone() {
    PaymentAttempt newer =
        PaymentAttempt.start(
            PaymentAttemptId.newId(), cart.id(), PIX, cart.total(), null, "corr-2", NOW);
    givenLockedCartWithLatest(newer);

    assertThat(service.expire(attempt.id(), cart.id())).isFalse();

    verify(attemptRepository, never()).finalizeIfProcessing(any(), any());
  }

  @Test
  void processingThatFinishesFirstWinsTheRace() {
    givenLockedCartWithLatest(attempt);
    when(attemptRepository.finalizeIfProcessing(any(), any())).thenReturn(false);

    assertThat(service.expire(attempt.id(), cart.id())).isFalse();

    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
    verify(cartRepository, never()).save(any());
  }

  @Test
  void missingCartIsADefect() {
    when(cartRepository.findByIdForUpdate(cart.id())).thenReturn(Optional.empty());

    assertThatIllegalStateException()
        .isThrownBy(() -> service.expire(attempt.id(), cart.id()))
        .withMessageContaining(attempt.id().toString());
  }

  @Test
  void argumentsAreRequired() {
    assertThatNullPointerException().isThrownBy(() -> service.expire(null, cart.id()));
    assertThatNullPointerException().isThrownBy(() -> service.expire(attempt.id(), null));
  }

  private void givenLockedCartWithLatest(PaymentAttempt latest) {
    when(cartRepository.findByIdForUpdate(cart.id())).thenReturn(Optional.of(cart));
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.of(latest));
  }
}
