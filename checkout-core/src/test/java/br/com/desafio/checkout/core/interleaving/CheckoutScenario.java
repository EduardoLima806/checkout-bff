package br.com.desafio.checkout.core.interleaving;

import br.com.desafio.checkout.core.Fixtures;
import br.com.desafio.checkout.core.application.ExpireStuckPaymentService;
import br.com.desafio.checkout.core.application.ProcessPaymentService;
import br.com.desafio.checkout.core.application.StartCheckoutService;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.interleaving.Execution.Run;
import br.com.desafio.checkout.core.interleaving.InMemoryDatabase.CartLock;
import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * O menor cenário em que a cobrança dupla aparece: um carrinho e um cliente que paga e depois paga
 * de novo (o segundo clique pode cair a qualquer momento, inclusive com o primeiro ainda em
 * processamento), uma varredura de tentativas presas e um único avanço do relógio, maior que o
 * prazo da varredura. Cada {@link PaymentRequested} confirmado ganha um consumidor próprio.
 *
 * <p>Os casos de uso são os reais. Só o que fica fora do {@code checkout-core} é imitado aqui: a
 * transação, o retry com DLQ do listener e o laço do {@code StuckPaymentSweeper}.
 *
 * @param maxDeliveries entregas de uma mensagem antes da DLQ, contando a primeira
 * @param maxLostResponses quantas respostas do provedor podem se perder
 */
record CheckoutScenario(int maxDeliveries, int maxLostResponses, CartLock cartLock) {

  private static final int PAYMENT_REQUESTS = 2;
  private static final Duration STUCK_AFTER = Duration.ofMinutes(2);
  private static final Duration CLOCK_JUMP = STUCK_AFTER.plusSeconds(1);
  private static final int SWEEP_BATCH = 100;

  /** Roda o cenário do zero, com as escolhas de {@code chooser}. */
  Run run(ToIntFunction<List<String>> chooser) {
    return new World().run(chooser);
  }

  private static final class ManualClock extends Clock {
    private Instant now = Fixtures.NOW;

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      throw new UnsupportedOperationException();
    }
  }

  /** Estado de uma única execução. */
  private final class World {
    private final Execution execution = new Execution();
    private final ManualClock clock = new ManualClock();
    private final InMemoryDatabase database =
        new InMemoryDatabase(execution, cartLock, this::spawnConsumer);
    private final LossyPaymentProvider provider =
        new LossyPaymentProvider(execution, clock, database::label, maxLostResponses);
    private final PaymentAttemptRepository attempts = database.attemptRepository();
    private final Set<PaymentAttemptId> deadLettered = new HashSet<>();

    private final StartCheckoutUseCase startCheckout =
        new StartCheckoutService(
            database.cartRepository(), attempts, database.eventPublisher(), clock);
    private final ProcessPaymentUseCase processPayment =
        new ProcessPaymentService(attempts, database.cartRepository(), provider);
    private final ExpireStuckPaymentUseCase expireStuckPayment =
        new ExpireStuckPaymentService(attempts, database.cartRepository(), clock);

    Run run(ToIntFunction<List<String>> chooser) {
      Cart cart = Fixtures.openCart();
      database.seed(cart);
      execution.spawn(
          "cliente",
          () -> {
            for (int i = 0; i < PAYMENT_REQUESTS; i++) {
              pay(cart.id());
            }
          });
      execution.spawn("relógio", this::advanceClock);
      execution.spawn("varredura", this::sweep);
      return execution.run(chooser, this::violation);
    }

    private void pay(CartId cartId) {
      StartCheckoutCommand command =
          new StartCheckoutCommand(cartId, Fixtures.PIX, Optional.empty(), SimulationHint.NONE);
      // O caso de uso lê o relógio antes do lock: o clique precisa ser um passo.
      execution.step("clicar em pagar");
      try {
        database.inTransaction(() -> startCheckout.start(command));
      } catch (RuntimeException e) {
        execution.note("pagamento rejeitado"); // o cliente recebe um erro e não insiste
      }
    }

    private void spawnConsumer(PaymentRequested event) {
      String attempt = database.label(event.toAttemptId());
      execution.note(attempt + " na fila");
      execution.spawn("consumidor " + attempt, () -> consume(event));
    }

    /** Como o container do listener: qualquer exceção repete a entrega; no limite, DLQ. */
    private void consume(PaymentRequested event) {
      for (int delivery = 1; delivery <= maxDeliveries; delivery++) {
        try {
          database.inTransaction(() -> {
            processPayment.process(event);
            return null;
          });
          return;
        } catch (RuntimeException e) {
          execution.note("entrega " + delivery + " de " + maxDeliveries + " falhou");
        }
      }
      deadLettered.add(event.toAttemptId());
      execution.note(database.label(event.toAttemptId()) + " na DLQ");
    }

    private void advanceClock() {
      execution.step("avançar " + CLOCK_JUMP.toSeconds() + "s");
      clock.advance(CLOCK_JUMP);
    }

    private void sweep() {
      execution.step("iniciar varredura");
      Instant cutoff = clock.instant().minus(STUCK_AFTER);
      for (PaymentAttempt stuck : attempts.findProcessingCreatedBefore(cutoff, SWEEP_BATCH)) {
        try {
          database.inTransaction(() -> expireStuckPayment.expire(stuck.id(), stuck.cartId()));
        } catch (RuntimeException e) {
          execution.note("expiração falhou"); // ficaria para a próxima varredura
        }
      }
    }

    /** No máximo uma cobrança por carrinho (o cenário só tem um). */
    private Optional<String> violation() {
      if (provider.charges().size() <= 1) {
        return Optional.empty();
      }
      List<String> charged =
          provider.charges().stream()
              .map(charge ->
                  database.label(charge.attemptId())
                      + (deadLettered.contains(charge.attemptId()) ? " (na DLQ)" : ""))
              .toList();
      return Optional.of("carrinho cobrado mais de uma vez: " + String.join(", ", charged));
    }
  }
}
