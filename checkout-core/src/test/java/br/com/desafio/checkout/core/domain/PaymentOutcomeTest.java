package br.com.desafio.checkout.core.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class PaymentOutcomeTest {

  private static final Instant AT = Instant.parse("2026-11-20T12:00:01Z");

  @Test
  void factories() {
    assertThat(PaymentOutcome.approved(AT).isApproved()).isTrue();
    assertThat(PaymentOutcome.approvedPix("000201", AT).pixCode()).isEqualTo("000201");
    PaymentOutcome declined = PaymentOutcome.declined(DeclineReason.CARD_DECLINED, AT);
    assertThat(declined.isApproved()).isFalse();
    assertThat(declined.declineReason()).isEqualTo(DeclineReason.CARD_DECLINED);
  }

  @Test
  void rejectsInconsistentOutcomes() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new PaymentOutcome(PaymentStatus.PROCESSANDO, null, null, AT));
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> new PaymentOutcome(PaymentStatus.APROVADO, null, DeclineReason.TIMEOUT, AT));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new PaymentOutcome(PaymentStatus.RECUSADO, null, null, AT));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new PaymentOutcome(PaymentStatus.RECUSADO, "000201", DeclineReason.PIX_DECLINED, AT));
  }
}
