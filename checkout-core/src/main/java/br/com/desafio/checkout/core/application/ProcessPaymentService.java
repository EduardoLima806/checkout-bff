package br.com.desafio.checkout.core.application;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import jakarta.transaction.Transactional;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Objects;

/**
 * Processa um {@link PaymentRequested} de forma idempotente (PRD RF-22 a RF-25, RF-27).
 *
 * <p>O carrinho é travado ({@code SELECT ... FOR UPDATE}) antes de tudo; com isso, uma tentativa
 * que já não está {@code PROCESSANDO} não volta ao gateway, mesmo com entregas concorrentes (sem
 * cobrança duplicada). A finalização usa {@link PaymentAttemptRepository#finalizeIfProcessing}: se
 * outra entrega já finalizou a tentativa, nada mais é alterado. Na aprovação o carrinho vai a
 * {@code PAID}; na recusa volta a {@code OPEN} e aceita nova tentativa.
 */
public class ProcessPaymentService implements ProcessPaymentUseCase {

  private static final Logger LOG = System.getLogger(ProcessPaymentService.class.getName());

  private final PaymentGateway paymentGateway;
  private final PaymentFinalizer finalizer;

  public ProcessPaymentService(
      PaymentAttemptRepository attemptRepository,
      CartRepository cartRepository,
      PaymentGateway paymentGateway) {
    this.paymentGateway = Objects.requireNonNull(paymentGateway, "paymentGateway");
    this.finalizer = new PaymentFinalizer(attemptRepository, cartRepository);
  }

  @Override
  @Transactional
  public void process(PaymentRequested event) {
    Objects.requireNonNull(event, "event");
    PaymentAttemptId attemptId = event.toAttemptId();
    CartId cartId = event.toCartId();

    // Entregas concorrentes do mesmo evento são serializadas no lock: só a primeira chega ao
    // gateway.
    Cart cart = finalizer.lockCart(cartId, attemptId);
    if (!finalizer.isPending(cartId, attemptId)) {
      LOG.log(Level.INFO, "Tentativa {0} já finalizada; evento reprocessado ignorado", attemptId);
      return;
    }

    PaymentOutcome outcome =
        paymentGateway.charge(
            new PaymentCharge(
                attemptId,
                cartId,
                event.method(),
                event.toMoney(),
                event.lastDigits(),
                event.hint()));

    if (!finalizer.finish(cart, attemptId, outcome)) {
      LOG.log(Level.INFO, "Tentativa {0} finalizada por outra entrega; ignorando", attemptId);
    }
  }
}
