package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * Tabela {@code payment_attempt}. Não há coluna para PAN nem CVV: do cartão, só os últimos 4
 * dígitos. Implementa {@link Persistable} porque o id é atribuído pelo domínio: sem isso o Spring
 * Data faria um {@code merge} (SELECT + INSERT) em vez de um {@code persist}.
 */
@Entity
@Table(name = "payment_attempt")
class PaymentAttemptEntity implements Persistable<UUID> {

  @Id private UUID id;

  @Column(name = "cart_id", nullable = false, updatable = false)
  private UUID cartId;

  @Column(name = "method", nullable = false, length = 64, updatable = false)
  private String method;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16)
  private PaymentStatus status;

  @Column(name = "amount", nullable = false, precision = 10, scale = 2, updatable = false)
  private BigDecimal amount;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "currency", nullable = false, length = 3, updatable = false)
  private String currency;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "last_digits", length = 4, updatable = false)
  private String lastDigits;

  @Column(name = "pix_code", columnDefinition = "text")
  private String pixCode;

  @Enumerated(EnumType.STRING)
  @Column(name = "decline_reason", length = 32)
  private DeclineReason declineReason;

  @Column(name = "correlation_id", nullable = false, columnDefinition = "text", updatable = false)
  private String correlationId;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "processed_at")
  private Instant processedAt;

  @Transient private boolean isNew;

  protected PaymentAttemptEntity() {}

  PaymentAttemptEntity(
      UUID id,
      UUID cartId,
      String method,
      PaymentStatus status,
      BigDecimal amount,
      String currency,
      String lastDigits,
      String pixCode,
      DeclineReason declineReason,
      String correlationId,
      Instant createdAt,
      Instant processedAt) {
    this.id = id;
    this.cartId = cartId;
    this.method = method;
    this.status = status;
    this.amount = amount;
    this.currency = currency;
    this.lastDigits = lastDigits;
    this.pixCode = pixCode;
    this.declineReason = declineReason;
    this.correlationId = correlationId;
    this.createdAt = createdAt;
    this.processedAt = processedAt;
    this.isNew = true;
  }

  /** Copia o resultado (campos mutáveis) de uma tentativa já existente. */
  void applyResult(
      PaymentStatus newStatus,
      String newPixCode,
      DeclineReason newDeclineReason,
      Instant newProcessedAt) {
    this.status = newStatus;
    this.pixCode = newPixCode;
    this.declineReason = newDeclineReason;
    this.processedAt = newProcessedAt;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  UUID cartId() {
    return cartId;
  }

  String method() {
    return method;
  }

  PaymentStatus status() {
    return status;
  }

  BigDecimal amount() {
    return amount;
  }

  String currency() {
    return currency;
  }

  String lastDigits() {
    return lastDigits;
  }

  String pixCode() {
    return pixCode;
  }

  DeclineReason declineReason() {
    return declineReason;
  }

  String correlationId() {
    return correlationId;
  }

  Instant createdAt() {
    return createdAt;
  }

  Instant processedAt() {
    return processedAt;
  }
}
