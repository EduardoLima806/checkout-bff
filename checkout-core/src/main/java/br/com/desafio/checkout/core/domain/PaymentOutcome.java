package br.com.desafio.checkout.core.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Resultado final de uma cobrança. {@code pixCode} só existe em Pix aprovado e {@code
 * declineReason} só em recusa.
 */
public record PaymentOutcome(
    PaymentStatus status, String pixCode, DeclineReason declineReason, Instant processedAt) {

  public PaymentOutcome {
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(processedAt, "processedAt");
    if (!status.isFinal()) {
      throw new IllegalArgumentException("resultado de pagamento precisa ser final: " + status);
    }
    if (status == PaymentStatus.APROVADO && declineReason != null) {
      throw new IllegalArgumentException("pagamento aprovado não tem motivo de recusa");
    }
    if (status == PaymentStatus.RECUSADO && (declineReason == null || pixCode != null)) {
      throw new IllegalArgumentException("recusa exige motivo e não tem código Pix");
    }
  }

  public static PaymentOutcome approved(Instant processedAt) {
    return new PaymentOutcome(PaymentStatus.APROVADO, null, null, processedAt);
  }

  public static PaymentOutcome approvedPix(String pixCode, Instant processedAt) {
    return new PaymentOutcome(
        PaymentStatus.APROVADO, Objects.requireNonNull(pixCode, "pixCode"), null, processedAt);
  }

  public static PaymentOutcome declined(DeclineReason reason, Instant processedAt) {
    return new PaymentOutcome(PaymentStatus.RECUSADO, null, reason, processedAt);
  }

  public boolean isApproved() {
    return status == PaymentStatus.APROVADO;
  }
}
