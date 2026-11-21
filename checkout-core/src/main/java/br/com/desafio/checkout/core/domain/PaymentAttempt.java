package br.com.desafio.checkout.core.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Tentativa de pagamento de um carrinho. Nasce {@code PROCESSANDO} e termina uma única vez em
 * {@code APROVADO} ou {@code RECUSADO}; finalizar de novo lança {@link IllegalStateException}.
 */
public final class PaymentAttempt {

  private final PaymentAttemptId id;
  private final CartId cartId;
  private final String method;
  private final Money amount;
  private final String lastDigits;
  private final String correlationId;
  private final Instant createdAt;
  private PaymentStatus status;
  private String pixCode;
  private DeclineReason declineReason;
  private Instant processedAt;

  private PaymentAttempt(
      PaymentAttemptId id,
      CartId cartId,
      String method,
      PaymentStatus status,
      Money amount,
      String lastDigits,
      String pixCode,
      DeclineReason declineReason,
      String correlationId,
      Instant createdAt,
      Instant processedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.cartId = Objects.requireNonNull(cartId, "cartId");
    this.method = Objects.requireNonNull(method, "method");
    this.status = Objects.requireNonNull(status, "status");
    this.amount = Objects.requireNonNull(amount, "amount");
    this.lastDigits = lastDigits;
    this.pixCode = pixCode;
    this.declineReason = declineReason;
    this.correlationId = Objects.requireNonNull(correlationId, "correlationId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.processedAt = processedAt;
  }

  /**
   * Inicia uma tentativa {@code PROCESSANDO}.
   *
   * @param lastDigits últimos 4 dígitos do cartão, ou {@code null} para Pix
   */
  public static PaymentAttempt start(
      PaymentAttemptId id,
      CartId cartId,
      String method,
      Money amount,
      String lastDigits,
      String correlationId,
      Instant createdAt) {
    return new PaymentAttempt(
        id,
        cartId,
        method,
        PaymentStatus.PROCESSANDO,
        amount,
        lastDigits,
        null,
        null,
        correlationId,
        createdAt,
        null);
  }

  /** Reconstrói uma tentativa persistida (uso dos adapters de persistência). */
  public static PaymentAttempt restore(
      PaymentAttemptId id,
      CartId cartId,
      String method,
      PaymentStatus status,
      Money amount,
      String lastDigits,
      String pixCode,
      DeclineReason declineReason,
      String correlationId,
      Instant createdAt,
      Instant processedAt) {
    return new PaymentAttempt(
        id,
        cartId,
        method,
        status,
        amount,
        lastDigits,
        pixCode,
        declineReason,
        correlationId,
        createdAt,
        processedAt);
  }

  /** {@code PROCESSANDO → APROVADO | RECUSADO}. */
  public void finish(PaymentOutcome outcome) {
    Objects.requireNonNull(outcome, "outcome");
    if (status != PaymentStatus.PROCESSANDO) {
      throw new IllegalStateException(
          "tentativa " + id + " já finalizada como " + status + "; recebido " + outcome.status());
    }
    status = outcome.status();
    pixCode = outcome.pixCode();
    declineReason = outcome.declineReason();
    processedAt = outcome.processedAt();
  }

  public PaymentAttemptId id() {
    return id;
  }

  public CartId cartId() {
    return cartId;
  }

  public String method() {
    return method;
  }

  public PaymentStatus status() {
    return status;
  }

  public Money amount() {
    return amount;
  }

  public Optional<String> lastDigits() {
    return Optional.ofNullable(lastDigits);
  }

  public Optional<String> pixCode() {
    return Optional.ofNullable(pixCode);
  }

  public Optional<DeclineReason> declineReason() {
    return Optional.ofNullable(declineReason);
  }

  public String correlationId() {
    return correlationId;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Optional<Instant> processedAt() {
    return Optional.ofNullable(processedAt);
  }
}
