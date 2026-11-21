package br.com.desafio.checkout.integration.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data de {@link CartEntity}; uso exclusivo do {@link JpaCartRepository}. */
interface CartEntityRepository extends JpaRepository<CartEntity, UUID> {

  /**
   * Lock pessimista de escrita na linha do carrinho; exige transação ativa. No PostgreSQL o
   * Hibernate emite {@code SELECT ... FOR NO KEY UPDATE}: o mesmo lock de um {@code UPDATE} que não
   * muda a chave. Serializa outros {@code FOR [NO KEY] UPDATE} sobre o carrinho, mas não bloqueia o
   * {@code FOR KEY SHARE} da FK de {@code payment_attempt}.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from CartEntity c where c.id = :id")
  Optional<CartEntity> findByIdForUpdate(@Param("id") UUID id);
}
