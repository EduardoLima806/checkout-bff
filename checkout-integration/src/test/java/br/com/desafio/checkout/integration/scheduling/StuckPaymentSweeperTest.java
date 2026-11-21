package br.com.desafio.checkout.integration.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class StuckPaymentSweeperTest {

  private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @Mock private PaymentAttemptRepository attempts;
  @Mock private ExpireStuckPaymentUseCase expireStuckPayment;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  private StuckPaymentSweeper sweeper;

  @BeforeEach
  void setUp() {
    sweeper = sweeper(Duration.ofMinutes(2), 100);
  }

  @Test
  void looksForAttemptsOlderThanTheConfiguredAgeUsingTheClock() {
    sweeper(Duration.ofMinutes(5), 25).sweep();

    verify(attempts).findProcessingCreatedBefore(NOW.minus(Duration.ofMinutes(5)), 25);
  }

  @Test
  void defaultCutoffIsTwoMinutes() {
    sweeper.sweep();

    verify(attempts).findProcessingCreatedBefore(Instant.parse("2026-11-20T11:58:00Z"), 100);
  }

  @Test
  void expiresEachStuckAttempt(CapturedOutput output) {
    PaymentAttempt first = attempt(NOW.minusSeconds(300));
    PaymentAttempt second = attempt(NOW.minusSeconds(200));
    when(attempts.findProcessingCreatedBefore(any(), anyInt())).thenReturn(List.of(first, second));
    when(expireStuckPayment.expire(any(), any())).thenReturn(true);

    assertThat(sweeper.sweep()).isEqualTo(2);

    verify(expireStuckPayment).expire(first.id(), first.cartId());
    verify(expireStuckPayment).expire(second.id(), second.cartId());
    assertThat(output.getOut())
        .contains("RECUSADO(TIMEOUT)", first.id().toString(), second.cartId().toString());
  }

  @Test
  void expiredAttemptsAreCountedAsTimeoutDeclines() {
    PaymentAttempt stuck = attempt(NOW.minusSeconds(300));
    when(attempts.findProcessingCreatedBefore(any(), anyInt())).thenReturn(List.of(stuck));
    when(expireStuckPayment.expire(any(), any())).thenReturn(true);

    sweeper.sweep();

    assertThat(
            registry
                .get("checkout.payment.result")
                .tags("status", "RECUSADO", "reason", "TIMEOUT")
                .counter()
                .count())
        .isEqualTo(1);
    Timer duration = registry.get("checkout.payment.duration").timer();
    assertThat(duration.totalTime(TimeUnit.SECONDS)).isEqualTo(300);
  }

  @Test
  void attemptFinalizedMeanwhileIsNotCounted() {
    PaymentAttempt attempt = attempt(NOW.minusSeconds(300));
    when(attempts.findProcessingCreatedBefore(any(), anyInt())).thenReturn(List.of(attempt));
    when(expireStuckPayment.expire(attempt.id(), attempt.cartId())).thenReturn(false);

    assertThat(sweeper.sweep()).isZero();
    assertThat(registry.find("checkout.payment.result").counter()).isNull();
  }

  @Test
  void failureOnOneAttemptDoesNotStopTheBatch(CapturedOutput output) {
    PaymentAttempt broken = attempt(NOW.minusSeconds(300));
    PaymentAttempt fine = attempt(NOW.minusSeconds(250));
    when(attempts.findProcessingCreatedBefore(any(), anyInt())).thenReturn(List.of(broken, fine));
    when(expireStuckPayment.expire(broken.id(), broken.cartId()))
        .thenThrow(new IllegalStateException("banco fora"));
    when(expireStuckPayment.expire(fine.id(), fine.cartId())).thenReturn(true);

    assertThat(sweeper.sweep()).isEqualTo(1);

    assertThat(output.getAll()).contains("Falha ao expirar a tentativa " + broken.id());
  }

  @Test
  void nothingStuckDoesNothing() {
    when(attempts.findProcessingCreatedBefore(any(), anyInt())).thenReturn(List.of());

    assertThat(sweeper.sweep()).isZero();

    verify(expireStuckPayment, never()).expire(any(), any());
  }

  private StuckPaymentSweeper sweeper(Duration stuckAfter, int batchSize) {
    return new StuckPaymentSweeper(
        attempts,
        expireStuckPayment,
        CLOCK,
        new StuckPaymentSweeperProperties(true, Duration.ofSeconds(30), stuckAfter, batchSize),
        new PaymentMetrics(registry));
  }

  private static PaymentAttempt attempt(Instant createdAt) {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(),
        CartId.newId(),
        "Pix",
        Money.of("39.90", "BRL"),
        null,
        "corr",
        createdAt);
  }
}
