package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data de {@link PaymentAttemptEntity}; uso exclusivo do {@link
 * JpaPaymentAttemptRepository}.
 */
interface PaymentAttemptEntityRepository extends JpaRepository<PaymentAttemptEntity, UUID> {

  Optional<PaymentAttemptEntity> findFirstByCartIdOrderByCreatedAtDescIdDesc(UUID cartId);

  /** Usa o índice parcial {@code ix_attempt_processing_created} (V3). */
  List<PaymentAttemptEntity> findByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
      PaymentStatus status, Instant cutoff, Limit limit);

  /**
   * {@code UPDATE ... WHERE id = :id AND status = :expected}: só a primeira finalização altera a
   * linha. Limpa o contexto de persistência para que leituras seguintes na mesma transação não
   * vejam a tentativa antiga.
   *
   * @return número de linhas alteradas (0 ou 1)
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update PaymentAttemptEntity a
         set a.status = :status,
             a.pixCode = :pixCode,
             a.declineReason = :declineReason,
             a.processedAt = :processedAt
       where a.id = :id
         and a.status = :expected
      """)
  int finalizeIf(
      @Param("id") UUID id,
      @Param("expected") PaymentStatus expected,
      @Param("status") PaymentStatus status,
      @Param("pixCode") String pixCode,
      @Param("declineReason") DeclineReason declineReason,
      @Param("processedAt") Instant processedAt);
}
