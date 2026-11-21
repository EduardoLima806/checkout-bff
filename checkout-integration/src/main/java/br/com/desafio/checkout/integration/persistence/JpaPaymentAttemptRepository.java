package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter JPA de {@link PaymentAttemptRepository}.
 *
 * <p>O índice único parcial {@value #ACTIVE_ATTEMPT_INDEX} é a última barreira contra cobrança
 * duplicada: o INSERT é enviado ao banco já no {@link #save} ({@code saveAndFlush}) para que a
 * violação seja traduzida aqui em {@code PAYMENT_IN_PROGRESS}, e não estoure só no commit.
 */
public class JpaPaymentAttemptRepository implements PaymentAttemptRepository {

  static final String ACTIVE_ATTEMPT_INDEX = "ux_attempt_active";
  private static final String UNIQUE_VIOLATION = "23505";

  private final PaymentAttemptEntityRepository attempts;

  JpaPaymentAttemptRepository(PaymentAttemptEntityRepository attempts) {
    this.attempts = Objects.requireNonNull(attempts, "attempts");
  }

  @Override
  @Transactional
  public PaymentAttempt save(PaymentAttempt attempt) {
    Objects.requireNonNull(attempt, "attempt");
    Optional<PaymentAttemptEntity> existing = attempts.findById(attempt.id().value());
    if (existing.isPresent()) {
      PaymentAttemptEntity updated = applyResult(existing.get(), attempt);
      return PaymentAttemptEntityMapper.toDomain(attempts.saveAndFlush(updated));
    }
    try {
      return PaymentAttemptEntityMapper.toDomain(
          attempts.saveAndFlush(PaymentAttemptEntityMapper.toNewEntity(attempt)));
    } catch (DataIntegrityViolationException e) {
      if (isActiveAttemptViolation(e)) {
        throw new CheckoutException(BusinessError.PAYMENT_IN_PROGRESS, attempt.cartId());
      }
      throw e;
    }
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PaymentAttempt> findLatestByCart(CartId id) {
    Objects.requireNonNull(id, "id");
    return attempts
        .findFirstByCartIdOrderByCreatedAtDescIdDesc(id.value())
        .map(PaymentAttemptEntityMapper::toDomain);
  }

  @Override
  @Transactional
  public boolean finalizeIfProcessing(PaymentAttemptId id, PaymentOutcome outcome) {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(outcome, "outcome");
    int updated =
        attempts.finalizeIf(
            id.value(),
            PaymentStatus.PROCESSANDO,
            outcome.status(),
            outcome.pixCode(),
            outcome.declineReason(),
            outcome.processedAt());
    return updated == 1;
  }

  @Override
  @Transactional(readOnly = true)
  public List<PaymentAttempt> findProcessingCreatedBefore(Instant cutoff, int limit) {
    Objects.requireNonNull(cutoff, "cutoff");
    if (limit < 1) {
      throw new IllegalArgumentException("limit deve ser positivo: " + limit);
    }
    return attempts
        .findByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
            PaymentStatus.PROCESSANDO, cutoff, Limit.of(limit))
        .stream()
        .map(PaymentAttemptEntityMapper::toDomain)
        .toList();
  }

  private static PaymentAttemptEntity applyResult(
      PaymentAttemptEntity existing, PaymentAttempt attempt) {
    existing.applyResult(
        attempt.status(),
        attempt.pixCode().orElse(null),
        attempt.declineReason().orElse(null),
        attempt.processedAt().orElse(null));
    return existing;
  }

  /**
   * Violação do {@value #ACTIVE_ATTEMPT_INDEX} em um INSERT. O Hibernate extrai o nome da
   * constraint da mensagem do PostgreSQL, que depende do idioma do servidor ({@code lc_messages}):
   * quando o nome vem, ele decide; quando vem {@code null}, vale o SQLState {@value
   * #UNIQUE_VIOLATION}. No INSERT de {@code payment_attempt} a única outra chave única é a PK, cuja
   * colisão o {@link #save} já descarta (consulta {@code findById} antes) e que, com UUID
   * aleatório, não ocorre na prática.
   */
  private static boolean isActiveAttemptViolation(DataIntegrityViolationException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && violation.getConstraintName() != null) {
        return ACTIVE_ATTEMPT_INDEX.equalsIgnoreCase(violation.getConstraintName());
      }
      if (cause instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
        return true;
      }
    }
    return false;
  }
}
