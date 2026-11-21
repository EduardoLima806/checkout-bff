package br.com.desafio.checkout.core.application;

import static br.com.desafio.checkout.core.Fixtures.CLOCK;
import static br.com.desafio.checkout.core.Fixtures.CREDIT;
import static br.com.desafio.checkout.core.Fixtures.DEBIT;
import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PIX;
import static br.com.desafio.checkout.core.Fixtures.PREMIUM;
import static br.com.desafio.checkout.core.Fixtures.TTL;
import static br.com.desafio.checkout.core.Fixtures.cart;
import static br.com.desafio.checkout.core.Fixtures.openCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StartCheckoutServiceTest {

  private static final Optional<CardSnapshot> CARD =
      Optional.of(new CardSnapshot("Maria Silva", "4242"));

  @Mock private CartRepository cartRepository;
  @Mock private PaymentAttemptRepository attemptRepository;
  @Mock private PaymentEventPublisher eventPublisher;

  private StartCheckoutService service;

  @BeforeEach
  void setUp() {
    service = new StartCheckoutService(cartRepository, attemptRepository, eventPublisher, CLOCK);
  }

  private void givenCart(Cart cart) {
    when(cartRepository.findByIdForUpdate(cart.id())).thenReturn(Optional.of(cart));
  }

  private void givenSavesSucceed() {
    when(attemptRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
  }

  private void assertRejected(StartCheckoutCommand cmd, BusinessError expected) {
    assertThatThrownBy(() -> service.start(cmd))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            ex -> {
              assertThat(ex.error()).isEqualTo(expected);
              assertThat(ex.cartId()).contains(cmd.cartId());
            });
    verifyNoInteractions(attemptRepository, eventPublisher);
  }

  @Test
  void startsCardPaymentAndPublishesEventWithoutSensitiveData() {
    Cart cart = openCart();
    givenCart(cart);
    givenSavesSucceed();

    PaymentAttempt attempt =
        service.start(
            new StartCheckoutCommand(cart.id(), CREDIT, CARD, SimulationHint.NONE, "corr-1"));

    assertThat(attempt.status()).isEqualTo(PaymentStatus.PROCESSANDO);
    assertThat(attempt.cartId()).isEqualTo(cart.id());
    assertThat(attempt.method()).isEqualTo(CREDIT);
    assertThat(attempt.amount()).isEqualTo(PREMIUM.price());
    assertThat(attempt.lastDigits()).contains("4242");
    assertThat(attempt.createdAt()).isEqualTo(NOW);
    assertThat(attempt.correlationId()).isEqualTo("corr-1");
    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
    verify(cartRepository).save(cart);

    ArgumentCaptor<PaymentRequested> event = ArgumentCaptor.forClass(PaymentRequested.class);
    verify(eventPublisher).publish(event.capture());
    assertThat(event.getValue())
        .isEqualTo(
            new PaymentRequested(
                attempt.id().value(),
                cart.id().value(),
                CREDIT,
                PREMIUM.price().amount(),
                "BRL",
                "4242",
                SimulationHint.NONE,
                "corr-1"));
  }

  @Test
  void startsPixPaymentWithHintAndDefaultCorrelationId() {
    Cart cart = openCart();
    givenCart(cart);
    givenSavesSucceed();

    PaymentAttempt attempt =
        service.start(
            new StartCheckoutCommand(cart.id(), PIX, Optional.empty(), SimulationHint.DECLINE));

    assertThat(attempt.lastDigits()).isEmpty();
    assertThat(attempt.correlationId()).isEqualTo(attempt.id().toString());
    ArgumentCaptor<PaymentRequested> event = ArgumentCaptor.forClass(PaymentRequested.class);
    verify(eventPublisher).publish(event.capture());
    assertThat(event.getValue().lastDigits()).isNull();
    assertThat(event.getValue().hint()).isEqualTo(SimulationHint.DECLINE);
    assertThat(event.getValue().toMoney()).isEqualTo(PREMIUM.price());
    assertThat(event.getValue().toAttemptId()).isEqualTo(attempt.id());
    assertThat(event.getValue().toCartId()).isEqualTo(cart.id());
  }

  @Test
  void debitCardIsAccepted() {
    Cart cart = openCart();
    givenCart(cart);
    givenSavesSucceed();

    PaymentAttempt attempt =
        service.start(new StartCheckoutCommand(cart.id(), DEBIT, CARD, SimulationHint.NONE));

    assertThat(attempt.method()).isEqualTo(DEBIT);
  }

  @Test
  void retryAfterDeclineOnReopenedCartIsAccepted() {
    Cart cart = openCart();
    cart.startProcessing();
    cart.reopen();
    givenCart(cart);
    givenSavesSucceed();

    service.start(new StartCheckoutCommand(cart.id(), PIX, Optional.empty(), SimulationHint.NONE));

    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
  }

  @Test
  void unknownCartIsCartNotFound() {
    CartId cartId = CartId.newId();
    when(cartRepository.findByIdForUpdate(cartId)).thenReturn(Optional.empty());

    assertRejected(
        new StartCheckoutCommand(cartId, PIX, Optional.empty(), SimulationHint.NONE),
        BusinessError.CART_NOT_FOUND);
  }

  @Test
  void expiredCartIsCartExpired() {
    Cart cart = cart(CartStatus.OPEN, NOW);
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), PIX, Optional.empty(), SimulationHint.NONE),
        BusinessError.CART_EXPIRED);
  }

  @Test
  void processingCartIsPaymentInProgress() {
    Cart cart = cart(CartStatus.PROCESSING, NOW.plus(TTL));
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), PIX, Optional.empty(), SimulationHint.NONE),
        BusinessError.PAYMENT_IN_PROGRESS);
  }

  @Test
  void paidCartIsCartAlreadyPaid() {
    Cart cart = cart(CartStatus.PAID, NOW.plus(TTL));
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), CREDIT, CARD, SimulationHint.NONE),
        BusinessError.CART_ALREADY_PAID);
  }

  @Test
  void methodOutsideAllowedListIsNotAllowed() {
    Cart cart = Cart.create(CartId.newId(), List.of(PREMIUM), List.of(PIX), NOW, TTL);
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), CREDIT, CARD, SimulationHint.NONE),
        BusinessError.PAYMENT_METHOD_NOT_ALLOWED);
    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
  }

  @Test
  void allowedButUnsupportedMethodIsNotAllowed() {
    Cart cart = Cart.create(CartId.newId(), List.of(PREMIUM), List.of("Boleto"), NOW, TTL);
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), "Boleto", Optional.empty(), SimulationHint.NONE),
        BusinessError.PAYMENT_METHOD_NOT_ALLOWED);
  }

  @Test
  void pixWithCardIsInvalidRequest() {
    Cart cart = openCart();
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), PIX, CARD, SimulationHint.NONE),
        BusinessError.INVALID_REQUEST);
    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
  }

  @ParameterizedTest
  @ValueSource(strings = {CREDIT, DEBIT})
  void cardMethodWithoutCardIsInvalidCardData(String method) {
    Cart cart = openCart();
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(cart.id(), method, Optional.empty(), SimulationHint.NONE),
        BusinessError.INVALID_CARD_DATA);
  }

  @Test
  void malformedCardSnapshotIsInvalidCardData() {
    Cart cart = openCart();
    givenCart(cart);

    assertRejected(
        new StartCheckoutCommand(
            cart.id(), CREDIT, Optional.of(new CardSnapshot(" ", "4242")), SimulationHint.NONE),
        BusinessError.INVALID_CARD_DATA);
  }

  @Test
  void expiredClockAfterCreationBlocksNewStart() {
    Cart cart = openCart();
    givenCart(cart);
    var later =
        new StartCheckoutService(
            cartRepository,
            attemptRepository,
            eventPublisher,
            Clock.fixed(NOW.plus(TTL), ZoneOffset.UTC));

    assertThatThrownBy(() ->
            later.start(
                new StartCheckoutCommand(cart.id(), PIX, Optional.empty(), SimulationHint.NONE)))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.CART_EXPIRED);
  }
}
