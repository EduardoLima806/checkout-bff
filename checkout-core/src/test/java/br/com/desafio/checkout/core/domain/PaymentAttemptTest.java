package br.com.desafio.checkout.core.domain;

import static br.com.desafio.checkout.core.Fixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;

class PaymentAttemptTest {

  private static final Money AMOUNT = Money.of("39.90", "BRL");

  private static PaymentAttempt cardAttempt() {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(), CartId.newId(), "Cartão de Crédito", AMOUNT, "4242", "corr", NOW);
  }

  @Test
  void startsProcessing() {
    PaymentAttempt attempt = cardAttempt();

    assertThat(attempt.status()).isEqualTo(PaymentStatus.PROCESSANDO);
    assertThat(attempt.method()).isEqualTo("Cartão de Crédito");
    assertThat(attempt.amount()).isEqualTo(AMOUNT);
    assertThat(attempt.lastDigits()).contains("4242");
    assertThat(attempt.pixCode()).isEmpty();
    assertThat(attempt.declineReason()).isEmpty();
    assertThat(attempt.processedAt()).isEmpty();
    assertThat(attempt.correlationId()).isEqualTo("corr");
    assertThat(attempt.createdAt()).isEqualTo(NOW);
  }

  @Test
  void approvesPix() {
    PaymentAttempt attempt =
        PaymentAttempt.start(
            PaymentAttemptId.newId(), CartId.newId(), "Pix", AMOUNT, null, "corr", NOW);

    attempt.finish(PaymentOutcome.approvedPix("000201", NOW.plusSeconds(1)));

    assertThat(attempt.status()).isEqualTo(PaymentStatus.APROVADO);
    assertThat(attempt.lastDigits()).isEmpty();
    assertThat(attempt.pixCode()).contains("000201");
    assertThat(attempt.processedAt()).contains(NOW.plusSeconds(1));
  }

  @Test
  void declinesCard() {
    PaymentAttempt attempt = cardAttempt();

    attempt.finish(PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW.plusSeconds(1)));

    assertThat(attempt.status()).isEqualTo(PaymentStatus.RECUSADO);
    assertThat(attempt.declineReason()).contains(DeclineReason.CARD_DECLINED);
  }

  @Test
  void finalizedAttemptCannotChange() {
    PaymentAttempt attempt = cardAttempt();
    attempt.finish(PaymentOutcome.approved(NOW));

    assertThatIllegalStateException()
        .isThrownBy(
            () -> attempt.finish(PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW)));
    assertThat(attempt.status()).isEqualTo(PaymentStatus.APROVADO);
  }

  @Test
  void restoreKeepsPersistedState() {
    PaymentAttemptId id = PaymentAttemptId.newId();
    CartId cartId = CartId.newId();

    PaymentAttempt attempt =
        PaymentAttempt.restore(
            id,
            cartId,
            "Pix",
            PaymentStatus.RECUSADO,
            AMOUNT,
            null,
            null,
            DeclineReason.PIX_DECLINED,
            "corr",
            NOW,
            NOW.plusSeconds(1));

    assertThat(attempt.id()).isEqualTo(id);
    assertThat(attempt.cartId()).isEqualTo(cartId);
    assertThat(attempt.status()).isEqualTo(PaymentStatus.RECUSADO);
    assertThat(attempt.declineReason()).contains(DeclineReason.PIX_DECLINED);
    assertThatIllegalStateException()
        .isThrownBy(() -> attempt.finish(PaymentOutcome.approved(NOW)));
  }
}
