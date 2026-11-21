package br.com.desafio.checkout.integration.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SimulatedPaymentGatewayTest {

  private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  private static final String CREDIT = "Cartão de Crédito";
  private static final String DEBIT = "Cartão de Débito";
  private static final String PIX = "Pix";
  private static final Money AMOUNT = Money.of("39.90", "BRL");

  private final List<Duration> sleeps = new ArrayList<>();
  private final PixCodeGenerator pixCodes = new PixCodeGenerator();

  @AfterEach
  void clearInterruptFlag() {
    Thread.interrupted();
  }

  // ---------------------------------------------------------------- regras (RF-22 a RF-24)

  @ParameterizedTest
  @ValueSource(strings = {CREDIT, DEBIT})
  void cardEndingIn0002IsDeclined(String method) {
    PaymentOutcome outcome = gateway().charge(charge(method, "0002", SimulationHint.NONE));

    assertThat(outcome).isEqualTo(PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW));
  }

  @ParameterizedTest
  @ValueSource(strings = {"4242", "0001", "0020", "2000", "1002"})
  void otherCardsAreApproved(String lastDigits) {
    PaymentOutcome outcome = gateway().charge(charge(CREDIT, lastDigits, SimulationHint.NONE));

    assertThat(outcome).isEqualTo(PaymentOutcome.approved(NOW));
    assertThat(outcome.pixCode()).isNull();
  }

  @Test
  void declineHintDoesNotAffectCards() {
    PaymentOutcome outcome = gateway().charge(charge(DEBIT, "4242", SimulationHint.DECLINE));

    assertThat(outcome.status()).isEqualTo(PaymentStatus.APROVADO);
  }

  @Test
  void pixIsApprovedWithAPixCodeByDefault() {
    PaymentCharge charge = charge(PIX, null, SimulationHint.NONE);

    PaymentOutcome outcome = gateway().charge(charge);

    assertThat(outcome.status()).isEqualTo(PaymentStatus.APROVADO);
    assertThat(outcome.processedAt()).isEqualTo(NOW);
    assertThat(outcome.declineReason()).isNull();
    assertThat(outcome.pixCode()).isEqualTo(pixCodes.generate(charge.attemptId(), AMOUNT));
  }

  @Test
  void pixWithTheDeclineHintIsDeclined() {
    PaymentOutcome outcome = gateway().charge(charge(PIX, null, SimulationHint.DECLINE));

    assertThat(outcome).isEqualTo(PaymentOutcome.declined(DeclineReason.PIX_DECLINED, NOW));
  }

  @Test
  void methodNameIsMatchedIgnoringAccentsAndCase() {
    PaymentOutcome outcome =
        gateway().charge(charge("cartao de credito", "0002", SimulationHint.NONE));

    assertThat(outcome.declineReason()).isEqualTo(DeclineReason.CARD_DECLINED);
  }

  // ---------------------------------------------------------------- defeitos

  @Test
  void unknownMethodIsRejectedWithoutWaiting() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> gateway().charge(charge("Boleto", null, SimulationHint.NONE)))
        .withMessageContaining("Boleto");
    assertThat(sleeps).isEmpty();
  }

  @Test
  void cardWithoutLastDigitsIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> gateway().charge(charge(CREDIT, null, SimulationHint.NONE)));
  }

  // ---------------------------------------------------------------- latência

  @Test
  void latencyIsDrawnWithinTheConfiguredRange() {
    RandomGenerator random = new FixedRandom(250);
    SimulatedPaymentGateway gateway =
        gateway(Duration.ofMillis(300), Duration.ofMillis(800), random);

    gateway.charge(charge(CREDIT, "4242", SimulationHint.NONE));

    assertThat(sleeps).containsExactly(Duration.ofMillis(550));
    assertThat(((FixedRandom) random).bound).isEqualTo(501L);
  }

  @Test
  void fixedLatencyDoesNotDrawARandomNumber() {
    FixedRandom random = new FixedRandom(0);

    gateway(Duration.ofMillis(400), Duration.ofMillis(400), random)
        .charge(charge(CREDIT, "4242", SimulationHint.NONE));

    assertThat(sleeps).containsExactly(Duration.ofMillis(400));
    assertThat(random.bound).isNull();
  }

  @Test
  void zeroLatencyDoesNotSleep() {
    gateway(Duration.ZERO, Duration.ZERO, new FixedRandom(0))
        .charge(charge(PIX, null, SimulationHint.NONE));

    assertThat(sleeps).isEmpty();
  }

  @Test
  void interruptionDuringLatencyKeepsTheInterruptFlag() {
    SimulatedPaymentGateway gateway =
        new SimulatedPaymentGateway(
            CLOCK,
            pixCodes,
            new SimulatedGatewayProperties(Duration.ofMillis(1), Duration.ofMillis(1)),
            new FixedRandom(0),
            duration -> {
              throw new InterruptedException("desligando");
            });

    assertThatIllegalStateException()
        .isThrownBy(() -> gateway.charge(charge(CREDIT, "4242", SimulationHint.NONE)));
    assertThat(Thread.currentThread().isInterrupted()).isTrue();
  }

  // ---------------------------------------------------------------- apoio

  private SimulatedPaymentGateway gateway() {
    return gateway(Duration.ZERO, Duration.ZERO, new FixedRandom(0));
  }

  private SimulatedPaymentGateway gateway(Duration min, Duration max, RandomGenerator random) {
    return new SimulatedPaymentGateway(
        CLOCK, pixCodes, new SimulatedGatewayProperties(min, max), random, sleeps::add);
  }

  private static PaymentCharge charge(String method, String lastDigits, SimulationHint hint) {
    return new PaymentCharge(
        PaymentAttemptId.newId(), CartId.newId(), method, AMOUNT, lastDigits, hint);
  }

  /** Devolve sempre o mesmo valor e registra o limite pedido. */
  private static final class FixedRandom implements RandomGenerator {

    private final long value;
    private Long bound;

    FixedRandom(long value) {
      this.value = value;
    }

    @Override
    public long nextLong() {
      return value;
    }

    @Override
    public long nextLong(long bound) {
      this.bound = bound;
      return value;
    }
  }
}
