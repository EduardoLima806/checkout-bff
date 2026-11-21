package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentMethodType;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Valida o checkout e inicia o pagamento (PRD RF-10 a RF-17, RF-20). Em uma única transação: lock
 * do carrinho, criação da tentativa {@code PROCESSANDO}, carrinho em {@code PROCESSING} e registro
 * do evento {@link PaymentRequested}.
 */
public class StartCheckoutService implements StartCheckoutUseCase {

  private final CartRepository cartRepository;
  private final PaymentAttemptRepository attemptRepository;
  private final PaymentEventPublisher eventPublisher;
  private final Clock clock;

  public StartCheckoutService(
      CartRepository cartRepository,
      PaymentAttemptRepository attemptRepository,
      PaymentEventPublisher eventPublisher,
      Clock clock) {
    this.cartRepository = Objects.requireNonNull(cartRepository, "cartRepository");
    this.attemptRepository = Objects.requireNonNull(attemptRepository, "attemptRepository");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  @Transactional
  public PaymentAttempt start(StartCheckoutCommand cmd) {
    Objects.requireNonNull(cmd, "cmd");
    Instant now = clock.instant();

    Cart cart =
        cartRepository
            .findByIdForUpdate(cmd.cartId())
            .orElseThrow(() -> new CheckoutException(BusinessError.CART_NOT_FOUND, cmd.cartId()));
    cart.ensureCheckoutCanStart(now);

    PaymentMethodType type = resolveAllowedMethod(cart, cmd.methodName());
    String lastDigits = validateCard(cart, type, cmd);

    cart.startProcessing();
    PaymentAttemptId attemptId = PaymentAttemptId.newId();
    String correlationId =
        cmd.correlationId() == null || cmd.correlationId().isBlank()
            ? attemptId.toString()
            : cmd.correlationId();
    PaymentAttempt attempt =
        PaymentAttempt.start(
            attemptId, cart.id(), cmd.methodName(), cart.total(), lastDigits, correlationId, now);

    PaymentAttempt saved = attemptRepository.save(attempt);
    cartRepository.save(cart);
    eventPublisher.publish(
        new PaymentRequested(
            saved.id().value(),
            cart.id().value(),
            saved.method(),
            saved.amount().amount(),
            saved.amount().currencyCode(),
            lastDigits,
            cmd.hint(),
            correlationId));
    return saved;
  }

  private static PaymentMethodType resolveAllowedMethod(Cart cart, String methodName) {
    if (!cart.allows(methodName)) {
      throw new CheckoutException(BusinessError.PAYMENT_METHOD_NOT_ALLOWED, cart.id());
    }
    return PaymentMethodType.fromName(methodName)
        .orElseThrow(
            () -> new CheckoutException(BusinessError.PAYMENT_METHOD_NOT_ALLOWED, cart.id()));
  }

  /** Retorna os últimos 4 dígitos (ou {@code null} para Pix). */
  private static String validateCard(Cart cart, PaymentMethodType type, StartCheckoutCommand cmd) {
    if (!type.requiresCard()) {
      if (cmd.card().isPresent()) {
        throw new CheckoutException(BusinessError.INVALID_REQUEST, cart.id());
      }
      return null;
    }
    CardSnapshot card =
        cmd.card()
            .filter(CardSnapshot::isValid)
            .orElseThrow(() -> new CheckoutException(BusinessError.INVALID_CARD_DATA, cart.id()));
    return card.lastDigits();
  }
}
