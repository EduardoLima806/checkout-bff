package br.com.desafio.checkout.core.application;

import static br.com.desafio.checkout.core.Fixtures.CREDIT;
import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PIX;
import static br.com.desafio.checkout.core.Fixtures.PREMIUM;
import static br.com.desafio.checkout.core.Fixtures.openCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProcessPaymentServiceTest {

  @Mock private PaymentAttemptRepository attemptRepository;
  @Mock private CartRepository cartRepository;
  @Mock private PaymentGateway paymentGateway;

  private ProcessPaymentService service;
  private Cart cart;
  private PaymentAttempt attempt;

  @BeforeEach
  void setUp() {
    service = new ProcessPaymentService(attemptRepository, cartRepository, paymentGateway);
    cart = openCart();
    cart.startProcessing();
  }

  private PaymentRequested givenProcessingAttempt(String method, String lastDigits) {
    attempt =
        PaymentAttempt.start(
            PaymentAttemptId.newId(), cart.id(), method, cart.total(), lastDigits, "corr", NOW);
    // lenient: no cenário de carrinho inexistente o serviço para antes de consultar a tentativa
    lenient().when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.of(attempt));
    when(cartRepository.findByIdForUpdate(cart.id())).thenReturn(Optional.of(cart));
    return new PaymentRequested(
        attempt.id().value(),
        cart.id().value(),
        method,
        cart.total().amount(),
        "BRL",
        lastDigits,
        SimulationHint.NONE,
        "corr");
  }

  @Test
  void approvalMarksCartPaid() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    PaymentOutcome outcome = PaymentOutcome.approved(NOW.plusSeconds(1));
    when(paymentGateway.charge(any())).thenReturn(outcome);
    when(attemptRepository.finalizeIfProcessing(attempt.id(), outcome)).thenReturn(true);

    service.process(event);

    ArgumentCaptor<PaymentCharge> charge = ArgumentCaptor.forClass(PaymentCharge.class);
    verify(paymentGateway).charge(charge.capture());
    assertThat(charge.getValue())
        .isEqualTo(
            new PaymentCharge(
                attempt.id(), cart.id(), CREDIT, PREMIUM.price(), "4242", SimulationHint.NONE));
    assertThat(cart.status()).isEqualTo(CartStatus.PAID);
    verify(cartRepository).save(cart);
  }

  @Test
  void declineReopensCart() {
    PaymentRequested event = givenProcessingAttempt(PIX, null);
    PaymentOutcome outcome = PaymentOutcome.declined(DeclineReason.PIX_DECLINED, NOW);
    when(paymentGateway.charge(any())).thenReturn(outcome);
    when(attemptRepository.finalizeIfProcessing(attempt.id(), outcome)).thenReturn(true);

    service.process(event);

    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
    verify(cartRepository).save(cart);
  }

  @Test
  void alreadyFinalizedAttemptIsNotChargedAgain() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    attempt.finish(PaymentOutcome.approved(NOW));

    service.process(event);

    verifyNoInteractions(paymentGateway);
    verify(cartRepository, never()).save(any());
    verify(attemptRepository, never()).finalizeIfProcessing(any(), any());
  }

  @Test
  void eventForOlderAttemptIsIgnored() {
    PaymentRequested stale =
        new PaymentRequested(
            PaymentAttemptId.newId().value(),
            cart.id().value(),
            CREDIT,
            cart.total().amount(),
            "BRL",
            "0002",
            SimulationHint.NONE,
            "corr");
    givenProcessingAttempt(PIX, null);

    service.process(stale);

    verifyNoInteractions(paymentGateway);
    verify(cartRepository, never()).save(any());
  }

  @Test
  void eventWithoutAttemptIsIgnored() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    when(attemptRepository.findLatestByCart(cart.id())).thenReturn(Optional.empty());

    service.process(event);

    verifyNoInteractions(paymentGateway);
    verify(cartRepository, never()).save(any());
  }

  @Test
  void concurrentRedeliveryLosingFinalizeDoesNothing() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    PaymentOutcome outcome = PaymentOutcome.approved(NOW);
    when(paymentGateway.charge(any())).thenReturn(outcome);
    when(attemptRepository.finalizeIfProcessing(attempt.id(), outcome)).thenReturn(false);

    service.process(event);

    verify(cartRepository, never()).save(any());
    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
  }

  @Test
  void missingCartIsAnInconsistencyAndNothingIsCharged() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    when(cartRepository.findByIdForUpdate(cart.id())).thenReturn(Optional.empty());

    assertThatIllegalStateException().isThrownBy(() -> service.process(event));
    verifyNoInteractions(paymentGateway);
  }

  @Test
  void locksCartBeforeCheckingAttemptAndCharging() {
    PaymentRequested event = givenProcessingAttempt(CREDIT, "4242");
    PaymentOutcome outcome = PaymentOutcome.approved(NOW);
    when(paymentGateway.charge(any())).thenReturn(outcome);
    when(attemptRepository.finalizeIfProcessing(attempt.id(), outcome)).thenReturn(true);

    service.process(event);

    InOrder order = inOrder(cartRepository, attemptRepository, paymentGateway);
    order.verify(cartRepository).findByIdForUpdate(cart.id());
    order.verify(attemptRepository).findLatestByCart(cart.id());
    order.verify(paymentGateway).charge(any());
    order.verify(attemptRepository).finalizeIfProcessing(attempt.id(), outcome);
    order.verify(cartRepository).save(cart);
  }
}
